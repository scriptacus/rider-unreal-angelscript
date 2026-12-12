package com.scriptacus.riderunrealangelscript.toolwindow.actions

import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.scriptacus.riderunrealangelscript.project.ScriptFolderDetector

class AngelScriptAddActionGroup : DefaultActionGroup("Add", true) {
    override fun update(e: AnActionEvent) {
        val directory = e.getSelectedDirectory()
        e.presentation.isEnabledAndVisible =
            directory != null && ScriptFolderDetector.isScriptFolderOrDescendant(directory)
    }
}
