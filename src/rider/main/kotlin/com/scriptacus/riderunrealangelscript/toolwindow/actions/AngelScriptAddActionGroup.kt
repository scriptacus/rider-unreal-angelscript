package com.scriptacus.riderunrealangelscript.toolwindow.actions

import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.AnActionEvent
import com.scriptacus.riderunrealangelscript.project.ScriptFolderDetector

class AngelScriptAddActionGroup : DefaultActionGroup("Add", true) {
    override fun update(e: AnActionEvent) {
        val selectedFiles = e.getData(CommonDataKeys.VIRTUAL_FILE_ARRAY)
        val directory = if (selectedFiles != null) {
            selectedFiles.singleOrNull()
        } else {
            e.getData(CommonDataKeys.VIRTUAL_FILE)
        }
        e.presentation.isEnabledAndVisible =
            directory != null && ScriptFolderDetector.isScriptFolderOrDescendant(directory)
    }
}
