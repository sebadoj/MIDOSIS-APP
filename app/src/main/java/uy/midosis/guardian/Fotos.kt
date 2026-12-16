package uy.midosis.guardian

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/** Presta un archivo propio a la cámara (para dejar la foto) o a "Compartir". Solo con permiso puntual; no se puede recorrer. */
class Fotos : ContentProvider() {
    override fun onCreate() = true
    private fun archivo(u: Uri): File { val n = u.lastPathSegment ?: ""; if (!Regex("[A-Za-z0-9_.-]{1,80}").matches(n) || n.startsWith(".")) throw FileNotFoundException(); return File(carpeta(context!!), n) }
    override fun openFile(u: Uri, modo: String): ParcelFileDescriptor = ParcelFileDescriptor.open(archivo(u), ParcelFileDescriptor.parseMode(modo))
    override fun getType(u: Uri) = if (u.path!!.endsWith(".jpg")) "image/jpeg" else if (u.path!!.endsWith(".html")) "text/html" else "application/octet-stream"
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { val f = archivo(u); addRow(arrayOf<Any>(f.name, f.length())) }
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0

    companion object {
        fun carpeta(c: Context) = File(c.cacheDir, "prestados").apply { mkdirs() }
        fun nuevo(c: Context, nombre: String): Pair<File, Uri> {
            carpeta(c).listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L) it.delete() }
            val n = nombre.replace(Regex("[^A-Za-z0-9_.-]"), "_").trimStart('.').takeLast(80)
            return File(carpeta(c), n) to Uri.parse("content://${c.packageName}.fotos/$n")
        }
    }
}
