package com.scriptacus.riderunrealangelscript.toolwindow.actions

import com.intellij.icons.AllIcons
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.SearchTextField
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextField
import com.scriptacus.riderunrealangelscript.services.AngelScriptApiService
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.Font
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.Insets
import java.io.IOException
import javax.swing.DefaultListCellRenderer
import javax.swing.DefaultListModel
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

class CreateAngelScriptClassDialog(
    private val project: Project,
    private val targetFolder: VirtualFile
) : DialogWrapper(project) {
    private val searchField = SearchTextField(true)
    private val parentClassField = JBTextField("AActor").apply { isEditable = false }
    private val classNameField = JBTextField("MyActor")
    private val parentClassHeading = JBLabel("Popular Unreal classes")
    private val parentClassModel = DefaultListModel<AngelScriptApiService.ParentClass>()
    private val parentClassList = JList(parentClassModel)
    private val previewLabel = JBLabel()
    private val parentClasses = linkedMapOf<String, AngelScriptApiService.ParentClass>().apply {
        AngelScriptClassTemplate.fallbackParentClasses.forEach { name ->
            put(name, AngelScriptApiService.ParentClass(name, ""))
        }
    }

    init {
        title = "New AngelScript Class"
        setOKButtonText("Create")
        isResizable = true
        parentClassList.selectionMode = javax.swing.ListSelectionModel.SINGLE_SELECTION
        parentClassList.cellRenderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(
                list: JList<*>?,
                value: Any?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean
            ): Component {
                val label = super.getListCellRendererComponent(
                    list,
                    value,
                    index,
                    isSelected,
                    cellHasFocus
                ) as JLabel
                label.icon = AllIcons.Nodes.Class
                val parentClass = value as? AngelScriptApiService.ParentClass
                label.text = if (parentClass?.supertype.isNullOrBlank()) {
                    parentClass?.name.orEmpty()
                } else {
                    "${parentClass?.name}  :  ${parentClass?.supertype}"
                }
                return label
            }
        }

        searchField.textEditor.emptyText.text = "Search Unreal classes"
        searchField.textEditor.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = refreshParentClasses()
            override fun removeUpdate(e: DocumentEvent?) = refreshParentClasses()
            override fun changedUpdate(e: DocumentEvent?) = refreshParentClasses()
        })
        parentClassList.addListSelectionListener { event ->
            if (!event.valueIsAdjusting) {
                parentClassList.selectedValue?.let { parentClassField.text = it.name }
            }
        }
        parentClassField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = refreshPreview()
            override fun removeUpdate(e: DocumentEvent?) = refreshPreview()
            override fun changedUpdate(e: DocumentEvent?) = refreshPreview()
        })
        classNameField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = refreshPreview()
            override fun removeUpdate(e: DocumentEvent?) = refreshPreview()
            override fun changedUpdate(e: DocumentEvent?) = refreshPreview()
        })

        refreshParentClasses()
        refreshPreview()
        init()

        project.getService(AngelScriptApiService::class.java).getParentClasses { loadedClasses ->
            if (loadedClasses.isNotEmpty() && !project.isDisposed) {
                ApplicationManager.getApplication().invokeLater {
                    parentClasses.clear()
                    loadedClasses
                        .asSequence()
                        .filter { AngelScriptClassTemplate.isValidParentClass(it.name) }
                        .forEach { parentClasses[it.name] = it }
                    refreshParentClasses()
                }
            }
        }
    }

    override fun createCenterPanel(): JComponent {
        val searchPanel = JPanel(BorderLayout(0, 6)).apply {
            add(parentClassHeading, BorderLayout.NORTH)
            add(searchField, BorderLayout.CENTER)
        }
        val classListPanel = JPanel(BorderLayout(0, 6)).apply {
            add(searchPanel, BorderLayout.NORTH)
            add(JBScrollPane(parentClassList), BorderLayout.CENTER)
        }

        val detailsPanel = JPanel(GridBagLayout())
        val constraints = GridBagConstraints().apply {
            gridx = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = Insets(0, 0, 8, 0)
        }
        addFormRow(detailsPanel, constraints, 0, "Class name", classNameField)
        addFormRow(detailsPanel, constraints, 1, "Parent class", parentClassField)
        constraints.gridy = 4
        detailsPanel.add(previewLabel, constraints)
        constraints.gridy = 5
        detailsPanel.add(
            JBLabel("The parent class determines the Unreal prefix: A for actors, U for UObject classes."),
            constraints
        )

        val header = JPanel(BorderLayout()).apply {
            val heading = JBLabel("Create an AngelScript class")
            heading.font = heading.font.deriveFont(Font.BOLD, heading.font.size2D + 2f)
            add(heading, BorderLayout.NORTH)
            add(JBLabel("Choose a parent class and name. The generated filename matches the class name."), BorderLayout.SOUTH)
        }
        return JPanel(BorderLayout(12, 12)).apply {
            preferredSize = Dimension(700, 390)
            add(header, BorderLayout.NORTH)
            classListPanel.preferredSize = Dimension(260, 320)
            add(classListPanel, BorderLayout.WEST)
            add(detailsPanel, BorderLayout.CENTER)
        }
    }

    override fun doValidate(): ValidationInfo? {
        val parentClass = parentClassField.text.trim()
        if (!AngelScriptClassTemplate.isValidParentClass(parentClass)) {
            return ValidationInfo("Select an inheritable Unreal class.", parentClassList)
        }
        if (parentClass !in parentClasses) {
            return ValidationInfo("Select an inheritable Unreal class from the list.", parentClassList)
        }

        val className = AngelScriptClassTemplate.className(classNameField.text, parentClass)
        if (className == null) {
            return ValidationInfo("Enter a valid class name using letters, numbers, and underscores.", classNameField)
        }

        if (targetFolder.findChild(AngelScriptClassTemplate.fileName(className)) != null) {
            return ValidationInfo("A file named ${AngelScriptClassTemplate.fileName(className)} already exists.", classNameField)
        }

        return null
    }

    override fun doOKAction() {
        val validationError = doValidate()
        if (validationError != null) {
            setErrorText(validationError.message, validationError.component)
            return
        }

        val parentClass = parentClassField.text.trim()
        val className = AngelScriptClassTemplate.className(classNameField.text, parentClass)
        if (className == null) {
            setErrorText("Enter a valid class name using letters, numbers, and underscores.", classNameField)
            return
        }
        val fileName = AngelScriptClassTemplate.fileName(className)
        var createdFile: VirtualFile? = null
        var creationError: IOException? = null

        WriteCommandAction.runWriteCommandAction(project) {
            try {
                val file = targetFolder.createChildData(this, fileName)
                file.getOutputStream(this).use { output ->
                    output.write(AngelScriptClassTemplate.source(className, parentClass).toByteArray(Charsets.UTF_8))
                }
                createdFile = file
            } catch (exception: IOException) {
                creationError = exception
            }
        }

        if (creationError != null) {
            Messages.showErrorDialog(
                project,
                "Failed to create AngelScript class: ${creationError?.message}",
                "Creation Failed"
            )
            return
        }

        val file = createdFile
        if (file == null) {
            Messages.showErrorDialog(project, "The AngelScript class file was not created.", "Creation Failed")
            return
        }

        FileEditorManager.getInstance(project).openFile(file, true)
        super.doOKAction()
    }

    private fun addFormRow(
        panel: JPanel,
        constraints: GridBagConstraints,
        row: Int,
        label: String,
        component: JComponent
    ) {
        constraints.gridy = row * 2
        constraints.anchor = GridBagConstraints.WEST
        constraints.weightx = 0.0
        panel.add(JBLabel("$label:"), constraints)

        constraints.gridy = row * 2 + 1
        constraints.anchor = GridBagConstraints.CENTER
        constraints.weightx = 1.0
        panel.add(component, constraints)
    }

    private fun refreshParentClasses() {
        val filter = searchField.text.trim()
        val matchingClasses = AngelScriptClassTemplate
            .visibleParentClasses(parentClasses.values, filter)
        parentClassHeading.text = if (filter.isEmpty()) {
            "Popular Unreal classes"
        } else {
            "Inheritable Unreal classes"
        }
        parentClassModel.clear()
        matchingClasses.forEach(parentClassModel::addElement)
        parentClassList.setSelectedValue(
            matchingClasses.firstOrNull { it.name == parentClassField.text.trim() },
            true
        )
    }

    private fun refreshPreview() {
        val parentClass = parentClassField.text.trim()
        val className = AngelScriptClassTemplate.className(classNameField.text, parentClass)
        previewLabel.text = if (className == null) {
            "Generated class: --"
        } else {
            "Generated class: $className     File: ${AngelScriptClassTemplate.fileName(className)}"
        }
    }

}
