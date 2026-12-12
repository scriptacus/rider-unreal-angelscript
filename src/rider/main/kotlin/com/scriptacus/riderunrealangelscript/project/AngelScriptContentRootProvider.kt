package com.scriptacus.riderunrealangelscript.project

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectTopics
import com.intellij.openapi.roots.ModuleRootEvent
import com.intellij.openapi.roots.ModuleRootListener
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.vfs.*
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileCreateEvent
import com.intellij.openapi.vfs.newvfs.events.VFileDeleteEvent
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Automatically detects and registers AngelScript Script folders as module content roots.
 *
 * This ensures that Script folders (which follow Unreal Engine conventions) are indexed
 * and treated as first-class project source files, giving them proper search priority.
 *
 * Detection strategy:
 * 1. Find all .uproject files → check for <parent>/Script/
 * 2. Find all .uplugin files → check for <parent>/Script/
 *
 * Cache invalidation:
 * - Invalidates when .uproject/.uplugin files are added/deleted
 * - Invalidates when Script folders are created/deleted
 *
 * This catches:
 * - Project AngelScript code
 * - Project plugin AngelScript code
 * - Engine-level plugin AngelScript code
 *
 * Performance: Defers Script folder detection until indexing completes to avoid
 * querying FilenameIndex before it's ready.
 */
class AngelScriptContentRootProvider : ProjectActivity {
    private val LOG = Logger.getInstance(AngelScriptContentRootProvider::class.java)

    // Track content roots we've added to avoid redundant operations
    private val addedContentRoots = ConcurrentHashMap.newKeySet<String>()
    private val scheduledDetection = AtomicReference<ScheduledFuture<*>?>()

    override suspend fun execute(project: Project) {
        LOG.info("AngelScriptContentRootProvider initializing for project: ${project.name}")

        setupVfsListener(project)
        project.messageBus.connect().subscribe(
            ProjectTopics.PROJECT_ROOTS,
            object : ModuleRootListener {
                override fun rootsChanged(event: ModuleRootEvent) {
                    scheduleScriptFolderDetection(project)
                    scheduleRootModelReconciliation(project)
                }
            }
        )
        scheduleScriptFolderDetection(project)
        scheduleStartupReconciliation(project)
        LOG.info("AngelScriptContentRootProvider initialization complete")
    }

    private fun scheduleScriptFolderDetection(project: Project) {
        val future = com.intellij.util.concurrency.AppExecutorUtil.getAppScheduledExecutorService().schedule({
            submitDetection(project)
        }, DETECTION_DEBOUNCE_MS, TimeUnit.MILLISECONDS)

        scheduledDetection.getAndSet(future)?.cancel(false)
    }

    private fun scheduleStartupReconciliation(project: Project) {
        // Rider can finish rebuilding the Unreal project model after the first roots change.
        STARTUP_RECONCILIATION_DELAYS_MS.forEach { delay ->
            com.intellij.util.concurrency.AppExecutorUtil.getAppScheduledExecutorService().schedule({
                submitDetection(project)
            }, delay, TimeUnit.MILLISECONDS)
        }
    }

    private fun scheduleRootModelReconciliation(project: Project) {
        ROOT_MODEL_RECONCILIATION_DELAYS_MS.forEach { delay ->
            com.intellij.util.concurrency.AppExecutorUtil.getAppScheduledExecutorService().schedule({
                submitDetection(project)
            }, delay, TimeUnit.MILLISECONDS)
        }
    }

    private fun submitDetection(project: Project) {
        if (project.isDisposed) {
            return
        }

        com.intellij.openapi.application.ReadAction.nonBlocking<Unit> {
            detectAndRegisterScriptFolders(project)
        }
            .inSmartMode(project)
            .submit(com.intellij.util.concurrency.AppExecutorUtil.getAppExecutorService())
    }

    private fun detectAndRegisterScriptFolders(project: Project) {
        val startTime = System.currentTimeMillis()
        val scriptFolders = detectScriptFolders(project)
        val duration = System.currentTimeMillis() - startTime

        LOG.info("Detected ${scriptFolders.size} Script folders in ${duration}ms")

        if (scriptFolders.isEmpty()) {
            LOG.info("No AngelScript Script folders found")
            return
        }

        scriptFolders.forEach { folder ->
            LOG.info("  - ${folder.path}")
            val module = findModuleForFolder(project, folder)
            if (module == null) {
                LOG.warn("No module found in project, cannot add content root: ${folder.path}")
            } else {
                addContentRootIfNotExists(module, folder)
            }
        }
    }

    private fun detectScriptFolders(project: Project): List<VirtualFile> {
        return ScriptFolderDetector.detectScriptFolders(project)
    }

    private fun findModuleForFolder(project: Project, folder: VirtualFile): com.intellij.openapi.module.Module? {
        val modules = ModuleManager.getInstance(project).modules
            .filter { !it.name.contains("ReSharper") }

        return modules.mapNotNull { module ->
            val rootLength = ModuleRootManager.getInstance(module).contentRoots
                .filter { root -> root == folder || VfsUtilCore.isAncestor(root, folder, false) }
                .maxOfOrNull { it.path.length }
            rootLength?.let { module to it }
        }
            .maxByOrNull { it.second }
            ?.first
            ?: modules.firstOrNull()
    }

    private fun addContentRootIfNotExists(module: com.intellij.openapi.module.Module, folder: VirtualFile) {
        val existingEntries = ModuleRootManager.getInstance(module).contentEntries
        val containingEntry = existingEntries
            .filter { entry ->
                val root = entry.file
                root != null && (root == folder || VfsUtilCore.isAncestor(root, folder, false))
            }
            .maxByOrNull { it.file!!.path.length }

        if (containingEntry?.sourceFolders?.any { sourceFolder ->
                val sourceRoot = sourceFolder.file
                sourceRoot != null &&
                    (sourceRoot == folder || VfsUtilCore.isAncestor(sourceRoot, folder, false))
            } == true
        ) {
            addedContentRoots.add(folder.path)
            LOG.info("Script folder already covered by a source root: ${folder.path}")
            return
        }

        LOG.info("Registering Script folder as a source root: ${folder.path}")
        ApplicationManager.getApplication().invokeLater {
            ModuleRootModificationUtil.updateModel(module) { model ->
                val contentEntry = model.contentEntries
                    .filter { entry ->
                        val root = entry.file
                        root != null && (root == folder || VfsUtilCore.isAncestor(root, folder, false))
                    }
                    .maxByOrNull { it.file!!.path.length }
                    ?: model.addContentEntry(folder)

                val alreadyCovered = contentEntry.sourceFolders.any { sourceFolder ->
                    val sourceRoot = sourceFolder.file
                    sourceRoot != null &&
                        (sourceRoot == folder || VfsUtilCore.isAncestor(sourceRoot, folder, false))
                }
                if (!alreadyCovered) {
                    contentEntry.addSourceFolder(folder, false)
                }
            }
            addedContentRoots.add(folder.path)
            LOG.info("Script folder registered successfully: ${folder.path}")
        }
    }

    private fun removeContentRootIfExists(project: Project, folder: VirtualFile) {
        if (folder.path !in addedContentRoots) {
            return
        }

        val mainModule = findModuleForFolder(project, folder) ?: return

        LOG.info("Removing content root: ${folder.path}")
        ApplicationManager.getApplication().invokeLater {
            ModuleRootModificationUtil.updateModel(mainModule) { model ->
                model.contentEntries.toList().forEach { entry ->
                    if (entry.url == folder.url) {
                        model.removeContentEntry(entry)
                    } else {
                        entry.sourceFolders
                            .filter { it.file == folder }
                            .forEach(entry::removeSourceFolder)
                    }
                }
            }
            addedContentRoots.remove(folder.path)
            LOG.info("Content root removed successfully: ${folder.path}")
        }
    }

    private fun setupVfsListener(project: Project) {
        project.messageBus.connect().subscribe(
            VirtualFileManager.VFS_CHANGES,
            object : BulkFileListener {
                override fun after(events: List<VFileEvent>) {
                    // Filter events to this project only
                    val projectBasePath = project.basePath ?: return

                    var shouldRefresh = false

                    for (event in events) {
                        val file = event.file ?: continue

                        // Only process events in this project
                        if (!file.path.startsWith(projectBasePath)) {
                            continue
                        }

                        when (event) {
                            is VFileCreateEvent -> {
                                // Script folder created
                                if (file.isDirectory && file.name == "Script") {
                                    // Check if it's next to .uproject or .uplugin
                                    val parent = file.parent
                                    if (parent != null) {
                                        val hasProjectFile = parent.children.any {
                                            it.extension == "uproject" || it.extension == "uplugin"
                                        }
                                        if (hasProjectFile) {
                                            val module = findModuleForFolder(project, file)
                                            if (module != null) {
                                                addContentRootIfNotExists(module, file)
                                            }
                                        }
                                    }
                                }
                                // .uproject or .uplugin file created
                                else if (file.extension == "uproject" || file.extension == "uplugin") {
                                    val scriptFolder = file.parent?.findChild("Script")
                                    if (scriptFolder?.isDirectory == true) {
                                        val module = findModuleForFolder(project, scriptFolder)
                                        if (module != null) {
                                            addContentRootIfNotExists(module, scriptFolder)
                                        }
                                    }
                                }
                            }
                            is VFileDeleteEvent -> {
                                // Script folder deleted
                                if (file.name == "Script" && file.isDirectory) {
                                    removeContentRootIfExists(project, file)
                                }
                                // .uproject or .uplugin file deleted - trigger full refresh
                                else if (file.extension == "uproject" || file.extension == "uplugin") {
                                    shouldRefresh = true
                                }
                            }
                        }
                    }

                    // If a project file was deleted, we might need to remove orphaned content roots
                    if (shouldRefresh) {
                        LOG.info("Project file deleted, triggering refresh")
                        // For now, just log. In production, might want to clean up orphaned roots
                    }
                }
            }
        )
    }

    private companion object {
        const val DETECTION_DEBOUNCE_MS = 500L
        val STARTUP_RECONCILIATION_DELAYS_MS = listOf(1_000L, 2_500L, 5_000L, 10_000L, 20_000L)
        val ROOT_MODEL_RECONCILIATION_DELAYS_MS = listOf(1_000L, 3_000L, 7_000L)
    }
}
