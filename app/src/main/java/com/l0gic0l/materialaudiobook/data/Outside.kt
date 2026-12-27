package com.l0gic0l.materialaudiobook.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import java.io.File
import java.io.IOException

/** A folder outside the app that downloads go to when the person chose one. Everything in it goes by its content:// address. */
interface Outside {
    /** What is in [folder] now; empty when it is gone or out of reach. */
    fun inside(folder: String): Set<String>
    /** Deletes [files] of ours, and [folder] too when nothing else is left in it. */
    fun delete(folder: String, files: List<String>)

    object None : Outside {
        override fun inside(folder: String) = emptySet<String>()
        override fun delete(folder: String, files: List<String>) = Unit
    }
}

class PhoneFolder(private val context: Context) : Outside {
    private val resolver get() = context.contentResolver

    override fun inside(folder: String): Set<String> = runCatching {
        val dir = folder.toUri()
        resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(dir, DocumentsContract.getDocumentId(dir)), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { c ->
            buildSet { while (c.moveToNext()) add(DocumentsContract.buildDocumentUriUsingTree(dir, c.getString(0)).toString()) }
        }
    }.getOrNull().orEmpty()

    override fun delete(folder: String, files: List<String>) {
        for (f in files) runCatching { DocumentsContract.deleteDocument(resolver, f.toUri()) }
        // Deleting a folder takes all that is in it along, also what is not ours. A folder that can't be read is left alone.
        val dir = folder.toUri()
        val empty = runCatching { resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(dir, DocumentsContract.getDocumentId(dir)), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.count == 0 } }.getOrNull()
        if (empty == true) runCatching { DocumentsContract.deleteDocument(resolver, dir) }
    }

    /** Whether the app may still write to [tree]. */
    fun open(tree: String): Boolean = resolver.persistedUriPermissions.any { it.uri.toString() == tree && it.isWritePermission && it.isReadPermission } && runCatching {
        val uri = tree.toUri()
        resolver.query(DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.count > 0 }
    }.getOrNull() == true

    /** A new folder called [name] in [tree]. */
    fun make(tree: String, name: String): String {
        val uri = tree.toUri()
        return DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)), Document.MIME_TYPE_DIR, clean(name))?.toString() ?: throw IOException("No folder")
    }

    /** Copies [file] into [folder] under [name], without its ending. */
    fun put(file: File, folder: String, name: String): String {
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
        val to = DocumentsContract.createDocument(resolver, folder.toUri(), type, "${clean(name)}.${file.extension}") ?: throw IOException("No file")
        try {
            (resolver.openOutputStream(to) ?: throw IOException("No file")).use { out -> file.inputStream().use { it.copyTo(out) } }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, to) }
            throw e
        }
        return to.toString()
    }

    /** The files right inside [tree], by their names. */
    private fun named(tree: String): Map<String, Uri> {
        val uri = tree.toUri()
        return resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)), arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(1).orEmpty(), DocumentsContract.buildDocumentUriUsingTree(uri, c.getString(0))) }
        }.orEmpty()
    }

    /** Writes [bytes] into the file [name] right inside [tree], over what it had. */
    fun write(tree: String, name: String, type: String, bytes: ByteArray) {
        val uri = tree.toUri()
        val to = named(tree)[name] ?: DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)), type, name) ?: throw IOException("No file")
        (resolver.openOutputStream(to, "wt") ?: throw IOException("No file")).use { it.write(bytes) }
    }

    /** Deletes all but the newest [keep] of the files in [tree] that are called [start] and a date. */
    fun prune(tree: String, start: String, keep: Int) {
        val ours = named(tree).filterKeys { Regex(Regex.escape(start) + "\\d{4}-\\d{2}-\\d{2}\\.\\w+").matches(it) }
        for (old in ours.keys.sortedDescending().drop(keep)) runCatching { DocumentsContract.deleteDocument(resolver, ours.getValue(old)) }
    }

    companion object {
        /** [name] without what cards and other computers do not take in the name of a file. */
        internal fun clean(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+"), " ").replace(Regex("\\s+"), " ").trim(' ', '.').take(80).trim(' ', '.').ifEmpty { "Audiobook" }

        /** What people know the folder [tree] by. */
        fun nameOf(tree: String): String = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(tree)).substringAfterLast(':').ifEmpty { null } }.getOrNull() ?: "The chosen folder"
    }
}

/** Asks for a folder, beginning with those of the phone's own storage, which Android 8 and 9 otherwise hide. */
class PickFolder : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent =
        super.createIntent(context, input ?: DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:")).putExtra("android.content.extra.SHOW_ADVANCED", true)
}
