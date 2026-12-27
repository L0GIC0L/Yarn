package com.l0gic0l.materialaudiobook.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/** Writes into a folder the way the files app of a phone gives it out. */
@RunWith(RobolectricTestRunner::class)
class PhoneFolderTest {
    /** Speaks as a DocumentsProvider does. That class itself does not run under Robolectric, which asks it the way Android 7 did. */
    class Card : ContentProvider() {
        private fun file(uri: Uri) = File(DocumentsContract.getDocumentId(uri))
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor = MatrixCursor(projection!!).apply {
            val found = if (uri.lastPathSegment == "children") file(uri).listFiles().orEmpty().toList() else listOf(file(uri)).filter { it.exists() }
            for (f in found) addRow(columnNames.map { if (it == Document.COLUMN_DOCUMENT_ID) f.path else null })
        }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.parseMode(mode))
        @Suppress("DEPRECATION")
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            val uri = extras!!.getParcelable<Uri>("uri")!!
            return when (method) {
                "android:createDocument" -> {
                    val new = File(file(uri), extras.getString(Document.COLUMN_DISPLAY_NAME)!!).apply { if (extras.getString(Document.COLUMN_MIME_TYPE) == Document.MIME_TYPE_DIR) mkdir() else createNewFile() }
                    Bundle().apply { putParcelable("uri", DocumentsContract.buildDocumentUriUsingTree(uri, new.path)) }
                }
                "android:deleteDocument" -> Bundle().also { file(uri).deleteRecursively() }
                else -> throw UnsupportedOperationException(method)
            }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    }

    @Test fun `a book goes into its own folder and out again`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Robolectric.buildContentProvider(Card::class.java).create(ProviderInfo().apply { authority = "docs" })
        val root = Files.createTempDirectory("card").toFile()
        val tree = DocumentsContract.buildTreeDocumentUri("docs", root.path)
        val out = PhoneFolder(context)
        assertFalse(out.open(tree.toString()))
        context.contentResolver.takePersistableUriPermission(tree, 3)
        assertTrue(out.open(tree.toString()))

        val folder = out.make(tree.toString(), "Mary Shelley - Frankenstein: or, The \"Modern\" Prometheus?")
        val dir = root.listFiles()!!.single()
        assertEquals("Mary Shelley - Frankenstein or, The Modern Prometheus", dir.name)
        val sound = File.createTempFile("sound", ".mp3").apply { writeText("sound") }
        val copy = out.put(sound, folder, "01 Letter 1/4")
        assertEquals("sound", File(dir, "01 Letter 1 4.mp3").readText())
        assertEquals(setOf(copy), out.inside(folder))
        assertEquals("sound", context.contentResolver.openInputStream(Uri.parse(copy))!!.reader().readText())

        // What somebody else put there stays, and the folder with it.
        val note = File(dir, "note.txt").apply { writeText("mine") }
        out.delete(folder, listOf(copy))
        assertEquals(listOf(note), dir.listFiles()!!.toList())
        note.delete()
        out.delete(folder, emptyList())
        assertFalse(dir.exists())
    }
}
