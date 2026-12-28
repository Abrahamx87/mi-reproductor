package com.abraham.opsound.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Información de la versión más nueva publicada en GitHub. */
data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    /** Copia rápida del mismo APK en jsDelivr (si existe). */
    val mirrorUrl: String? = null,
    /** Huella SHA-256 del APK, para comprobar que llegó completo y sin cambios. */
    val sha256: String? = null,
)

/** Cómo va la descarga: bytes descargados, total y velocidad (bytes por segundo). */
data class DownloadProgress(val done: Long, val total: Long, val speed: Long) {
    val fraction: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
}

class UpdateException(message: String) : Exception(message)

object Updater {
    private const val REPO = "Abrahamx87/mi-reproductor"
    private const val LATEST_RELEASE = "https://api.github.com/repos/$REPO/releases/latest"

    fun installedVersionCode(context: Context): Long =
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode

    // Recordamos la última respuesta: si GitHub dice "no cambió" (304) no gasta nuestro límite de consultas.
    private var etag: String? = null
    private var lastJson: String? = null

    /** Quita del texto de la versión los comentarios ocultos y las líneas técnicas. */
    fun cleanNotes(body: String): String =
        body.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .filterNot { it.startsWith("Co-Authored-By:") || it.startsWith("Claude-Session:") }
            .joinToString("\n")
            .trim()

    private fun parseRelease(json: JSONObject): UpdateInfo? {
        val tag = json.optString("tag_name") // ejemplo: v1.0.3
        val code = tag.substringAfterLast('.').toLongOrNull() ?: return null
        val assets = json.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            if (asset.optString("name").endsWith(".apk")) {
                val body = json.optString("body")
                val mirror = Regex("""<!--\s*espejo:([0-9a-f]{40})\s*-->""").find(body)?.groupValues?.get(1)
                val sha = Regex("""<!--\s*sha256:([0-9a-f]{64})\s*-->""").find(body)?.groupValues?.get(1)
                return UpdateInfo(
                    versionCode = code,
                    versionName = tag.removePrefix("v"),
                    notes = cleanNotes(body),
                    apkUrl = asset.getString("browser_download_url"),
                    sizeBytes = asset.optLong("size"),
                    mirrorUrl = mirror?.let { "https://cdn.jsdelivr.net/gh/$REPO@$it/Opsound.apk" },
                    sha256 = sha,
                )
            }
        }
        return null
    }

    /** Regresa la versión nueva si es mayor que la instalada; si no, null. (Llamar fuera del hilo principal.) */
    fun checkForUpdate(context: Context): UpdateInfo? {
        val conn = (URL(LATEST_RELEASE).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            useCaches = false
            setRequestProperty("Accept", "application/vnd.github+json")
            etag?.let { setRequestProperty("If-None-Match", it) }
        }
        try {
            val body = when (conn.responseCode) {
                200 -> conn.inputStream.bufferedReader().use { it.readText() }.also {
                    etag = conn.getHeaderField("ETag")
                    lastJson = it
                }
                304 -> lastJson ?: return null
                else -> return null
            }
            val info = parseRelease(JSONObject(body)) ?: return null
            return info.takeIf { it.versionCode > installedVersionCode(context) }
        } finally {
            conn.disconnect()
        }
    }

    /** Novedades de una versión ya publicada (para "Qué hay de nuevo"). */
    fun notesFor(versionCode: Long): String? = runCatching {
        val conn = (URL("https://api.github.com/repos/$REPO/releases/tags/v1.0.$versionCode").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            if (conn.responseCode != 200) return null
            cleanNotes(JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optString("body"))
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    // ── Descarga

    private fun dir(context: Context) = File(context.cacheDir, "updates").apply { mkdirs() }
    private fun partFile(context: Context, info: UpdateInfo) = File(dir(context), "opsound-${info.versionCode}.part")
    private fun readyFile(context: Context, info: UpdateInfo) = File(dir(context), "opsound-${info.versionCode}.apk")

    /** Si la versión ya se descargó y verificó antes, regresa el archivo listo para instalar. */
    fun readyApk(context: Context, info: UpdateInfo): File? = readyFile(context, info).takeIf { it.exists() && it.length() > 0 }

    /** Borra descargas de versiones viejas para no ocupar espacio. */
    private fun cleanOld(context: Context, keep: Long) {
        dir(context).listFiles()?.forEach { f ->
            if (!f.name.startsWith("opsound-$keep.")) f.delete()
        }
        File(context.cacheDir, "opsound-update.apk").delete() // de versiones anteriores del actualizador
    }

    private class SlowDownload : Exception()
    private val lock = Any()

    /**
     * Descarga el APK, avisando el progreso. Primero intenta el servidor rápido (jsDelivr);
     * si va lento o falla, cambia solo a GitHub. Si se corta, continúa donde iba.
     * Al terminar comprueba la huella SHA-256. (Llamar fuera del hilo principal.)
     */
    fun download(context: Context, info: UpdateInfo, onProgress: (DownloadProgress) -> Unit): File { synchronized(lock) {
        // Solo una descarga a la vez (la de segundo plano y la de "Actualizar" no se pisan).
        readyApk(context, info)?.let { return it }
        cleanOld(context, info.versionCode)
        val part = partFile(context, info)
        val urls = listOfNotNull(info.mirrorUrl, info.apkUrl)
        var lastError: Exception? = null
        var downloaded = false
        run {
            // Hasta 8 intentos alternando servidores; cada intento continúa donde se quedó el anterior.
            for (attempt in 0 until 8) {
                val url = urls[attempt % urls.size]
                try {
                    downloadFrom(url, part, info.sizeBytes, abortIfSlow = attempt < 6 && urls.size > 1, onProgress = onProgress)
                    downloaded = true
                    break
                } catch (e: SlowDownload) {
                    // Se trabó o va lento: cambiamos de servidor al instante (lo ya bajado se aprovecha).
                } catch (e: Exception) {
                    lastError = e
                }
            }
        }
        if (!downloaded) throw lastError ?: UpdateException("No se pudo descargar la actualización")

        // Verificación de seguridad: que el archivo esté completo y sea exactamente el publicado.
        info.sha256?.let { expected ->
            val actual = sha256(part)
            if (!actual.equals(expected, ignoreCase = true)) {
                part.delete()
                throw UpdateException("El archivo llegó dañado y se descartó por seguridad. Intenta de nuevo.")
            }
        }
        val ready = readyFile(context, info)
        if (!part.renameTo(ready)) throw UpdateException("No se pudo preparar la actualización")
        return ready
    } }

    private fun downloadFrom(
        url: String,
        part: File,
        expectedSize: Long,
        abortIfSlow: Boolean,
        onProgress: (DownloadProgress) -> Unit,
    ) {
        // Reanudar: si ya hay un pedazo descargado, pedimos solo lo que falta.
        var already = if (part.exists()) part.length() else 0L
        if (expectedSize > 0 && already > expectedSize) { part.delete(); already = 0 } // algo raro: empezar de cero
        if (expectedSize > 0 && already == expectedSize) return // ya estaba completo
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", "Opsound")
            if (already > 0) setRequestProperty("Range", "bytes=$already-")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw UpdateException("El servidor respondió con error $code")
            val append = code == 206
            if (!append) already = 0 // el servidor no aceptó continuar: empezamos de cero
            val total = if (expectedSize > 0) expectedSize else already + conn.contentLengthLong.coerceAtLeast(0)
            val started = System.nanoTime()
            var lastReport = 0L
            var done = already
            // Vigilante: si pasan 3 s sin que llegue ni un byte, cortamos y reconectamos (no esperamos 20 s).
            val lastByte = java.util.concurrent.atomic.AtomicLong(System.nanoTime())
            val finished = java.util.concurrent.atomic.AtomicBoolean(false)
            val stalled = java.util.concurrent.atomic.AtomicBoolean(false)
            val watchdog = Thread {
                while (!finished.get()) {
                    try { Thread.sleep(500) } catch (_: InterruptedException) { break }
                    if (!finished.get() && System.nanoTime() - lastByte.get() > 3_000_000_000L) { stalled.set(true); conn.disconnect(); break }
                }
            }.apply { isDaemon = true; start() }
            // Velocidad de los últimos ~2 s (no el promedio desde el inicio).
            var windowStart = started
            var windowBytes = 0L
            var recentSpeed = 0L
            try {
                conn.inputStream.use { input ->
                    FileOutputStream(part, append).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            done += read
                            windowBytes += read
                            val now = System.nanoTime()
                            lastByte.set(now)
                            if (now - windowStart > 2_000_000_000L) {
                                recentSpeed = windowBytes * 1_000_000_000L / (now - windowStart)
                                windowStart = now; windowBytes = 0
                            }
                            if (now - lastReport > 80_000_000L) { // máximo ~12 veces por segundo
                                onProgress(DownloadProgress(done, total, recentSpeed))
                                lastReport = now
                            }
                            // Si tras 4 s va a menos de ~150 KB/s, este servidor está lento.
                            val elapsed = (now - started) / 1_000_000_000.0
                            if (abortIfSlow && elapsed > 4 && recentSpeed in 1 until 150_000) throw SlowDownload()
                        }
                    }
                }
            } catch (e: java.io.IOException) {
                if (stalled.get()) throw SlowDownload() else throw e
            } finally {
                finished.set(true)
                watchdog.interrupt()
            }
            if (expectedSize > 0 && done < expectedSize) throw UpdateException("La descarga quedó incompleta. Toca Reintentar y continuará donde se quedó.")
            onProgress(DownloadProgress(done, total, 0))
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                md.update(buffer, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // ── Instalación

    /**
     * Le pasa el APK al instalador de Android. Desde Android 12, si Opsound ya se instaló a sí misma
     * antes, se actualiza sin pedir confirmación. Guarda las novedades para "Qué hay de nuevo".
     */
    fun install(context: Context, apk: File, info: UpdateInfo? = null) {
        info?.let { WhatsNew.remember(context, it.versionCode, it.notes) }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("opsound.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, InstallResultReceiver::class.java)
            val pending = PendingIntent.getBroadcast(
                context,
                sessionId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }
}
