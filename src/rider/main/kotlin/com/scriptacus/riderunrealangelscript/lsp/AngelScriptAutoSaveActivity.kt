package com.scriptacus.riderunrealangelscript.lsp

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.util.Disposer
import com.intellij.util.concurrency.AppExecutorUtil
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class AngelScriptAutoSaveActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
        val listener = AngelScriptAutoSaveListener(project)
        Disposer.register(project, listener)
        EditorFactory.getInstance().eventMulticaster.addDocumentListener(listener, listener)
    }

    private class AngelScriptAutoSaveListener(
        private val project: Project
    ) : DocumentListener, Disposable {
        private val pendingSaves = ConcurrentHashMap<Document, ScheduledFuture<*>>()

        override fun documentChanged(event: DocumentEvent) {
            val document = event.document
            val file = FileDocumentManager.getInstance().getFile(document) ?: return
            if (file.extension != "as" || !ProjectFileIndex.getInstance(project).isInContent(file)) {
                return
            }

            val futureReference = AtomicReference<ScheduledFuture<*>?>()
            val future = AppExecutorUtil.getAppScheduledExecutorService().schedule({
                ApplicationManager.getApplication().invokeLater({
                    val scheduledSave = futureReference.get() ?: return@invokeLater
                    if (pendingSaves.remove(document, scheduledSave) &&
                        !project.isDisposed &&
                        FileDocumentManager.getInstance().getFile(document)?.isValid == true &&
                        FileDocumentManager.getInstance().isDocumentUnsaved(document)
                    ) {
                        FileDocumentManager.getInstance().saveDocument(document)
                    }
                }, ModalityState.any())
            }, SAVE_DELAY_MS, TimeUnit.MILLISECONDS)
            futureReference.set(future)
            pendingSaves.put(document, future)?.cancel(false)
        }

        override fun dispose() {
            pendingSaves.values.forEach { it.cancel(false) }
            pendingSaves.clear()
        }

        private companion object {
            const val SAVE_DELAY_MS = 20L
        }
    }
}
