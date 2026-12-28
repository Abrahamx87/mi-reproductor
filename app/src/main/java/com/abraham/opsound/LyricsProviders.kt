package com.abraham.opsound

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Una letra encontrada en internet y de dónde salió. */
data class FoundLyrics(val text: String, val source: String, val synced: Boolean, val wordLevel: Boolean)

/**
 * Varios proveedores GRATIS de letras sincronizadas (letra + tiempo de cada renglón, 2x1).
 * Se consultan todos a la vez y se queda la mejor:
 *  1. Apple Music (vía Zarz-LRC): tiempos por PALABRA, como en Apple Music.
 *  2. LRCLIB: base abierta de letras sincronizadas.
 *  3. NetEase Cloud Music: catálogo enorme, también música latina.
 *  4. Kugou: otro catálogo enorme con letras sincronizadas.
 */
object LyricsProviders {
    private const val UA = "Mozilla/5.0 (Linux; Android 15) Opsound"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String, headers: Map<String, String> = emptyMap()): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", UA)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn.disconnect()
        }
    }

    /** "Ella Baila Sola (Official)" → "ellabailasola" para comparar sin acentos ni signos. */
    private fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("""\(.*?\)|\[.*?]"""), "")
            .replace(Regex("[^a-z0-9\\p{L}]"), "")

    private fun sameTitle(a: String, b: String): Boolean {
        val x = norm(a); val y = norm(b)
        if (x.isEmpty() || y.isEmpty()) return false
        return x == y || x.contains(y) || y.contains(x)
    }

    private fun durationOk(songSec: Long, foundSec: Double): Boolean =
        songSec <= 0 || foundSec <= 0 || abs(foundSec - songSec) <= 6

    private data class Query(val title: String, val artist: String, val seconds: Long)

    private fun query(song: Song, clean: (String) -> String): Query {
        var title = clean(song.title)
        var artist = clean(song.artist).takeUnless { it.equals("Artista desconocido", true) || it.equals("<unknown>", true) }.orEmpty()
        // Archivos tipo "Artista - Canción" sin etiquetas.
        if (artist.isEmpty() && title.contains(" - ")) {
            artist = title.substringBefore(" - ").trim()
            title = title.substringAfter(" - ").trim()
        }
        return Query(title, artist, song.durationMs / 1000)
    }

    /** Quita renglones de créditos ("作词 : X", "Lyrics by: X", "Canción - Artista") que no son letra. */
    private fun stripCredits(lrc: String, title: String): String {
        val credit = Regex("""^(作词|作曲|编曲|制作|混音|词|曲|lyrics by|composed by|written by|producer|produced by|arranged by|letra|música)\s*[:：]""", RegexOption.IGNORE_CASE)
        return lrc.lineSequence().filterNot { line ->
            val text = line.replace(Regex("""\[[^]]*]"""), "").trim()
            credit.containsMatchIn(text) || (text.contains(" - ") && sameTitle(text.substringBefore(" - "), title))
        }.joinToString("\n")
    }

    private fun isSynced(text: String) = Regex("""^\[\d{1,2}:\d{2}""", RegexOption.MULTILINE).containsMatchIn(text)

    // ---------- 1. Apple Music (Zarz-LRC) ----------

    private fun appleMusic(q: Query): FoundLyrics? {
        val term = "${q.title} ${q.artist}".trim()
        val stores = listOf(Locale.getDefault().country.lowercase().ifBlank { "mx" }, "us").distinct()
        val track = stores.firstNotNullOfOrNull { country ->
            val body = get("https://itunes.apple.com/search?term=${enc(term)}&entity=song&limit=15&country=$country") ?: return@firstNotNullOfOrNull null
            val results = JSONObject(body).optJSONArray("results") ?: return@firstNotNullOfOrNull null
            (0 until results.length()).map { results.getJSONObject(it) }
                .filter { sameTitle(it.optString("trackName"), q.title) && durationOk(q.seconds, it.optLong("trackTimeMillis") / 1000.0) }
                .minByOrNull { abs(it.optLong("trackTimeMillis") / 1000 - q.seconds) }
        } ?: return null
        val body = get("https://api.zarz.moe/apple-music/lyrics?id=${track.optLong("trackId")}&v=2") ?: return null
        val json = JSONObject(body)
        val elrc = json.optString("elrc").takeIf { it.isNotBlank() && !json.isNull("elrc") }
        val lrc = json.optString("lrc").takeIf { it.isNotBlank() && !json.isNull("lrc") }
        return when {
            elrc != null -> FoundLyrics(mergeSyllables(elrc), "Apple Music", synced = true, wordLevel = true)
            lrc != null -> FoundLyrics(lrc, "Apple Music", synced = isSynced(lrc), wordLevel = false)
            else -> null
        }
    }

    /**
     * Apple marca sílabas ("<1.0>e<1.2>nough"); las juntamos en palabras completas
     * ("<1.0>enough") para que se iluminen palabra por palabra sin espacios raros.
     */
    private fun mergeSyllables(elrc: String): String {
        val chunk = Regex("""<(\d{1,2}:\d{2}(?:[.:]\d{1,3})?)>([^<]*)""")
        return elrc.lineSequence().joinToString("\n") { line ->
            val head = Regex("""^(\[[^]]*])+""").find(line)?.value ?: return@joinToString line
            val body = line.substring(head.length)
            val words = mutableListOf<Pair<String, StringBuilder>>()
            var glue = false
            chunk.findAll(body).forEach { m ->
                val text = m.groupValues[2]
                if (text.isBlank()) { glue = false; return@forEach }
                if (glue && words.isNotEmpty()) words.last().second.append(text.trimEnd())
                else words += m.groupValues[1] to StringBuilder(text.trim())
                glue = !text.endsWith(" ")
            }
            if (words.isEmpty()) line else head + words.joinToString(" ") { (t, w) -> "<$t>$w" }
        }
    }

    // ---------- 2. LRCLIB ----------

    private fun lrclib(q: Query): FoundLyrics? {
        fun pick(o: JSONObject): FoundLyrics? {
            if (o.optBoolean("instrumental")) return null
            val synced = o.optString("syncedLyrics").takeIf { !o.isNull("syncedLyrics") && it.isNotBlank() }
            val plain = o.optString("plainLyrics").takeIf { !o.isNull("plainLyrics") && it.isNotBlank() }
            return synced?.let { FoundLyrics(it, "LRCLIB", true, false) } ?: plain?.let { FoundLyrics(it, "LRCLIB", false, false) }
        }
        if (q.artist.isNotEmpty()) {
            get("https://lrclib.net/api/get?artist_name=${enc(q.artist)}&track_name=${enc(q.title)}&duration=${q.seconds}")
                ?.let { pick(JSONObject(it)) }?.takeIf { it.synced }?.let { return it }
        }
        val search = if (q.artist.isNotEmpty()) "track_name=${enc(q.title)}&artist_name=${enc(q.artist)}" else "q=${enc(q.title)}"
        val list = get("https://lrclib.net/api/search?$search")?.let { JSONArray(it) } ?: return null
        return (0 until list.length()).map { list.getJSONObject(it) }
            .filter { durationOk(q.seconds, it.optDouble("duration", 0.0)) }
            .sortedWith(compareByDescending<JSONObject> { !it.isNull("syncedLyrics") }.thenBy { abs(it.optDouble("duration", 0.0) - q.seconds) })
            .firstNotNullOfOrNull { pick(it) }
    }

    // ---------- 3. NetEase Cloud Music ----------

    private fun netease(q: Query): FoundLyrics? {
        val body = get("https://music.163.com/api/search/get?type=1&limit=10&s=${enc("${q.title} ${q.artist}".trim())}") ?: return null
        val songs = JSONObject(body).optJSONObject("result")?.optJSONArray("songs") ?: return null
        val candidates = (0 until songs.length()).map { songs.getJSONObject(it) }
            .filter { sameTitle(it.optString("name"), q.title) && durationOk(q.seconds, it.optLong("duration") / 1000.0) }
        for (s in candidates.take(3)) {
            val lyric = get("https://music.163.com/api/song/lyric?id=${s.optLong("id")}&lv=1")
                ?.let { JSONObject(it).optJSONObject("lrc")?.optString("lyric") }
                ?.let { stripCredits(it, q.title) }
                ?.takeIf { it.isNotBlank() && isSynced(it) } ?: continue
            return FoundLyrics(lyric, "NetEase", true, false)
        }
        return null
    }

    // ---------- 4. Kugou ----------

    private fun kugou(q: Query): FoundLyrics? {
        val body = get("https://mobilecdn.kugou.com/api/v3/search/song?format=json&page=1&pagesize=10&keyword=${enc("${q.title} ${q.artist}".trim())}") ?: return null
        val info = JSONObject(body).optJSONObject("data")?.optJSONArray("info") ?: return null
        val candidates = (0 until info.length()).map { info.getJSONObject(it) }
            .filter { sameTitle(it.optString("songname"), q.title) && durationOk(q.seconds, it.optDouble("duration", 0.0)) }
        for (s in candidates.take(3)) {
            val dur = s.optLong("duration") * 1000
            val cands = get("https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&hash=${s.optString("hash")}&duration=$dur")
                ?.let { JSONObject(it).optJSONArray("candidates") } ?: continue
            if (cands.length() == 0) continue
            val c = cands.getJSONObject(0)
            val content = get("https://lyrics.kugou.com/download?ver=1&client=pc&id=${c.optString("id")}&accesskey=${c.optString("accesskey")}&fmt=lrc&charset=utf8")
                ?.let { JSONObject(it).optString("content") }?.takeIf { it.isNotBlank() } ?: continue
            val lrc = stripCredits(String(Base64.decode(content, Base64.DEFAULT), Charsets.UTF_8), q.title)
            if (isSynced(lrc)) return FoundLyrics(lrc, "Kugou", true, false)
        }
        return null
    }

    /**
     * Pregunta a todos los proveedores al mismo tiempo y regresa la mejor letra:
     * primero palabra por palabra, luego sincronizada, y al final letra normal.
     * Lanza excepción solo si NINGÚN proveedor respondió (sin internet).
     */
    fun search(song: Song, clean: (String) -> String): FoundLyrics? {
        val q = query(song, clean)
        if (q.title.isBlank()) return null
        val providers: List<(Query) -> FoundLyrics?> = listOf(::appleMusic, ::lrclib, ::netease, ::kugou)
        val pool = Executors.newFixedThreadPool(providers.size)
        try {
            val futures = pool.invokeAll(providers.map { p -> Callable { runCatching { p(q) } } }, 25, TimeUnit.SECONDS)
            val results = futures.map { f -> runCatching { f.get() }.getOrElse { Result.failure(it) } }
            val found = results.mapNotNull { it.getOrNull() }
            if (found.isEmpty() && results.all { it.isFailure }) throw java.io.IOException("Sin conexión")
            // El orden de la lista ya es la prioridad entre proveedores del mismo nivel.
            return found.firstOrNull { it.wordLevel } ?: found.firstOrNull { it.synced } ?: found.firstOrNull()
        } finally {
            pool.shutdownNow()
        }
    }
}
