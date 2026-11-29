package com.abraham.opsound

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns

/**
 * Entrega canciones del celular a otra app (la página de ABRAHAM MUSIC IA en Chrome) cuando las eligen desde
 * Opsound ([PickerActivity]). No copia nada: abre el archivo original de la galería de música y lo pasa tal cual,
 * con su nombre de archivo real (la página usa el nombre como título y la extensión para saber el formato).
 *
 * content://com.abraham.opsound.audio/cancion/<id>/<nombre del archivo>
 */
class AudioShareProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?,
    ): Cursor? {
        val info = info(uri) ?: return null
        val columns = projection?.filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
            ?.toTypedArray()?.takeIf { it.isNotEmpty() }
            ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns, 1).apply {
            addRow(columns.map { if (it == OpenableColumns.DISPLAY_NAME) info.name else info.size })
        }
    }

    override fun getType(uri: Uri): String? = info(uri)?.mime

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw SecurityException("Opsound solo comparte para leer")
        val id = idDe(uri) ?: return null
        return context?.contentResolver?.openFileDescriptor(mediaUri(id), "r")
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private data class Info(val name: String, val size: Long, val mime: String)

    private fun info(uri: Uri): Info? {
        val id = idDe(uri) ?: return null
        val ctx = context ?: return null
        val columns = arrayOf(
            MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.MIME_TYPE,
        )
        ctx.contentResolver.query(mediaUri(id), columns, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return null
            return Info(
                name = c.getString(0)?.ifBlank { null } ?: uri.lastPathSegment ?: "cancion",
                size = c.getLong(1),
                mime = c.getString(2)?.ifBlank { null } ?: "audio/*",
            )
        }
        return null
    }

    companion object {
        private fun idDe(uri: Uri): Long? =
            uri.pathSegments.takeIf { it.size >= 2 && it[0] == "cancion" }?.get(1)?.toLongOrNull()

        private fun mediaUri(id: Long): Uri =
            ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

        /** La dirección que se le da a la otra app para esta canción. */
        fun uriDe(context: Context, song: Song): Uri {
            var nombre = "${song.id}"
            context.contentResolver.query(
                mediaUri(song.id), arrayOf(MediaStore.Audio.Media.DISPLAY_NAME), null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0)?.let { if (it.isNotBlank()) nombre = it } }
            return Uri.Builder()
                .scheme("content")
                .authority("${context.packageName}.audio")
                .appendPath("cancion")
                .appendPath(song.id.toString())
                .appendPath(nombre)
                .build()
        }
    }
}
