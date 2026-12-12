package dev.roomy

import android.content.*
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.*

/** Private provider. An external viewer gets a temporary grant for one exact URI. */
class ViewerProvider : ContentProvider() {
    companion object {
        fun uri(path: String): Uri = Uri.Builder().scheme("content").authority("dev.roomy.viewer")
            .appendPath(path).build()

        fun resolve(root: File, request: Uri): File {
            val path = request.lastPathSegment ?: throw FileNotFoundException()
            if (uri(path) != request || path.startsWith('/') || '\u0000' in path) throw FileNotFoundException()
            val base = root.canonicalFile
            val file = File(base,path)
            if (file.canonicalFile != file || !file.path.startsWith(base.path + "/") ||
                !file.isFile || !file.canRead()) throw FileNotFoundException()
            return file
        }

        fun type(name: String) = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "*/*"

        internal fun intent(file: DiskFile) = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri(file.path), type(file.name))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    override fun onCreate() = true
    override fun getType(uri: Uri) = uri.lastPathSegment?.let { type(File(it).name) }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read only")
        return ParcelFileDescriptor.open(resolve(Scans.base,uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): MatrixCursor? {
        val file = try { resolve(Scans.base,uri) } catch (_: IOException) { return null }
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
        return MatrixCursor(cols).apply {
            val row = newRow()
            for (key in cols) row.add(when (key) {
                OpenableColumns.DISPLAY_NAME -> file.name
                OpenableColumns.SIZE -> file.length()
                else -> null
            })
        }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, sql: String?, args: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun delete(uri: Uri, sql: String?, args: Array<out String>?): Int =
        throw UnsupportedOperationException()
}
