package com.litefm

import android.content.*
import android.database.MatrixCursor
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import java.io.File

class ShareProvider : ContentProvider() {
    private fun file(u: Uri): File {
        val f = File(u.path!!).canonicalFile
        val root = Environment.getExternalStorageDirectory().canonicalPath + "/"
        if (!f.path.startsWith(root)) throw SecurityException()
        return f
    }
    override fun onCreate() = true
    override fun openFile(u: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY)
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
            val f = file(u); addRow(arrayOf<Any>(f.name, f.length()))
        }
    override fun getType(u: Uri): String? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
