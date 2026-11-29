package com.abraham.opsound.update

import android.content.Context

/** Recuerda qué versión viste por última vez, para mostrar "Qué hay de nuevo" al actualizar. */
object WhatsNew {
    private fun prefs(context: Context) = context.getSharedPreferences("opsound_updates", Context.MODE_PRIVATE)

    /** Se llama justo antes de instalar: guarda las novedades de la versión que llega. */
    fun remember(context: Context, versionCode: Long, notes: String) {
        prefs(context).edit().putLong("notes_code", versionCode).putString("notes_text", notes).apply()
    }

    /** Si acabas de actualizar, regresa (versión, novedades guardadas o null). Si no, null. */
    fun pending(context: Context): Pair<Long, String?>? {
        val p = prefs(context)
        val installed = Updater.installedVersionCode(context)
        val lastSeen = p.getLong("last_seen", 0L)
        if (lastSeen == 0L) { // primera vez que se abre: nada que mostrar
            p.edit().putLong("last_seen", installed).apply()
            return null
        }
        if (installed <= lastSeen) return null
        val saved = if (p.getLong("notes_code", -1) == installed) p.getString("notes_text", null) else null
        return installed to saved
    }

    fun markSeen(context: Context) {
        prefs(context).edit().putLong("last_seen", Updater.installedVersionCode(context)).apply()
    }

    /** Para no avisar dos veces por notificación de la misma versión. */
    fun alreadyNotified(context: Context, versionCode: Long) = prefs(context).getLong("notified", 0L) >= versionCode
    fun markNotified(context: Context, versionCode: Long) {
        prefs(context).edit().putLong("notified", versionCode).apply()
    }
}
