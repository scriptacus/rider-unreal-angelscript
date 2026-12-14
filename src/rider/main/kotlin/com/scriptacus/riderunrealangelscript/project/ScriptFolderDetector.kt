package com.scriptacus.riderunrealangelscript.project

import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope

/**
 * Shared utility for efficiently detecting AngelScript Script folders in a project.
 *
 * Uses FilenameIndex for O(1) lookup of .uproject and .uplugin files instead of
 * recursive VFS traversal which is O(n) where n = total files in project.
 */
object ScriptFolderDetector {
    /**
     * Checks whether [directory] is a Script folder or one of its descendants.
     */
    fun isScriptFolderOrDescendant(directory: VirtualFile): Boolean {
        if (!directory.isDirectory) {
            return false
        }

        var ancestor: VirtualFile? = directory
        while (ancestor != null) {
            if (ancestor.name == "Script") {
                val scriptParent = ancestor.parent
                if (scriptParent?.children?.any {
                        !it.isDirectory && (it.extension == "uproject" || it.extension == "uplugin")
                    } == true
                ) {
                    return true
                }
            }
            ancestor = ancestor.parent
        }
        return false
    }

    /**
     * Finds all Script folders next to .uproject or .uplugin files.
     *
     * @param project The project to search
     * @return List of Script folder VirtualFiles
     */
    fun detectScriptFolders(project: Project): List<VirtualFile> {
        val scriptFolders = mutableSetOf<VirtualFile>()
        val scope = GlobalSearchScope.projectScope(project)
        val projectFiles = mutableSetOf<VirtualFile>()

        // Rider's solution model does not always index Unreal project descriptors.
        // Check the project root directly so its Script folder is still restored on startup.
        project.baseDir?.children
            ?.filter {
                !it.isDirectory &&
                    (it.extension.equals("uproject", ignoreCase = true) ||
                        it.extension.equals("uplugin", ignoreCase = true))
            }
            ?.let(projectFiles::addAll)

        // Find all .uproject files and check for Script folders
        projectFiles.addAll(FilenameIndex.getAllFilesByExt(project, "uproject", scope))
        projectFiles.addAll(FilenameIndex.getAllFilesByExt(project, "uplugin", scope))

        for (projectFile in projectFiles) {
            val scriptFolder = projectFile.parent?.findChild("Script")
            if (scriptFolder?.isDirectory == true) {
                scriptFolders.add(scriptFolder)
            }
        }

        return scriptFolders.toList()
    }
}