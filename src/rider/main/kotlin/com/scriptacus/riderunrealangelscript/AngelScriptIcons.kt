package com.scriptacus.riderunrealangelscript

import com.intellij.openapi.util.IconLoader

/**
 * Icon definitions for the AngelScript plugin.
 */
object AngelScriptIcons {
    /**
     * AngelScript Unreal icons.
     * Same icons as used by the VSCode extension.
     */
    @JvmField
    val ToolWindow = IconLoader.getIcon("/icons/angelscript_unreal.png", AngelScriptIcons::class.java)

    @JvmField
    val ProjectWindow = IconLoader.getIcon("/icons/project-icon-dark-theme.svg", AngelScriptIcons::class.java)

    @JvmField
    val FileIcon = IconLoader.getIcon("/icons/file-icon-dark-theme.svg", AngelScriptIcons::class.java)

    @JvmField
    val NewClassFile = IconLoader.getIcon("/icons/new-angelscript-class.svg", AngelScriptIcons::class.java)
}