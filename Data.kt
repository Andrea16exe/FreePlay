package com.freeplay.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val uri: String,
    val image: String?,
    val durationSec: Int,
)

data class Playlist(val id: String, val name: String, val tracks: List<Track>)

private fun Track.toJson(): JSONObject = JSONObject()
    .put("id", id).put("title", title).put("artist", artist).put("album", album)
    .put("uri", uri).put("image", image ?: "").put("dur", durationSec)

private fun JSONObject.toTrack() = Track(
    getString("id"), optString("title"), optString("artist"), optString("album"),
    getString("uri"), optString("image").ifEmpty { null }, optInt("dur"),
)

/** Salvataggio locale semplice (SharedPreferences + JSON). */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("freeplay", Context.MODE_PRIVATE)

    var clientId: String
        get() = prefs.getString("client_id", "") ?: ""
        set(v) {
            prefs.edit().putString("client_id", v.trim()).apply()
        }

    fun loadLocal(): List<Track> = readTracks(prefs.getString("local", "[]") ?: "[]")

    fun saveLocal(list: List<Track>) {
        prefs.edit().putString("local", writeTracks(list)).apply()
    }

    fun loadPlaylists(): List<Playlist> {
        val arr = JSONArray(prefs.getString("playlists", "[]") ?: "[]")
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Playlist(o.getString("id"), o.getString("name"), readTracks(o.getJSONArray("tracks").toString()))
        }
    }

    fun savePlaylists(list: List<Playlist>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().put("id", p.id).put("name", p.name)
                    .put("tracks", JSONArray(writeTracks(p.tracks)))
            )
        }
        prefs.edit().putString("playlists", arr.toString()).apply()
    }

    private fun readTracks(s: String): List<Track> {
        val arr = JSONArray(s)
        return (0 until arr.length()).map { arr.getJSONObject(it).toTrack() }
    }

    private fun writeTracks(list: List<Track>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        return arr.toString()
    }
}

/** Catalogo di musica libera (licenze Creative Commons) tramite l'API gratuita di Jamendo. */
object Jamendo {
    private const val BASE = "https://api.jamendo.com/v3.0/tracks/"

    suspend fun search(clientId: String, query: String, limit: Int = 30): List<Track> =
        fetch(clientId, "&limit=$limit&search=" + URLEncoder.encode(query, "UTF-8"))

    suspend fun popular(clientId: String, limit: Int = 30): List<Track> =
        fetch(clientId, "&limit=$limit&order=popularity_week")

    private suspend fun fetch(clientId: String, extra: String): List<Track> = withContext(Dispatchers.IO) {
        val url = BASE + "?client_id=" + URLEncoder.encode(clientId, "UTF-8") +
            "&format=json&audioformat=mp32&imagesize=200" + extra
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        try {
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            parse(body)
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(json: String): List<Track> {
        val arr = JSONObject(json).getJSONArray("results")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val audio = o.optString("audio")
            if (audio.isEmpty()) null else Track(
                "jm:" + o.getString("id"),
                o.optString("name"),
                o.optString("artist_name"),
                o.optString("album_name"),
                audio,
                o.optString("image").ifEmpty { null },
                o.optInt("duration"),
            )
        }
    }
}

fun parseCsv(text: String, delim: Char = ','): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val sb = StringBuilder()
    var inQuotes = false
    val t = text.removePrefix("\uFEFF")
    var i = 0
    while (i < t.length) {
        val ch = t[i]
        if (inQuotes) {
            if (ch == '"') {
                if (i + 1 < t.length && t[i + 1] == '"') {
                    sb.append('"')
                    i++
                } else {
                    inQuotes = false
                }
            } else {
                sb.append(ch)
            }
        } else if (ch == '"') {
            inQuotes = true
        } else if (ch == delim) {
            row.add(sb.toString())
            sb.setLength(0)
        } else if (ch == '\n') {
            row.add(sb.toString())
            sb.setLength(0)
            rows.add(row)
            row = mutableListOf()
        } else if (ch != '\r') {
            sb.append(ch)
        }
        i++
    }
    if (sb.isNotEmpty() || row.isNotEmpty()) {
        row.add(sb.toString())
        rows.add(row)
    }
    return rows
}

/**
 * Importa una playlist da un CSV esportato da servizi esterni
 * (Exportify, TuneMyMusic, Soundiiz...) e abbina ogni brano a file locali o al catalogo Jamendo.
 */
object Importer {
    class Result(val playlist: Playlist, val missing: List<String>)

    private val TITLE_COLS = setOf("track name", "title", "song", "song name", "track", "name", "titolo")
    private val noise = Regex("\\(.*?\\)|\\[.*?\\]|\\s-\\s.*$")
    private val punct = Regex("[^\\p{L}\\p{N} ]")
    private val spaces = Regex("\\s+")

    private fun norm(s: String): String =
        punct.replace(noise.replace(s.lowercase(), ""), "").replace(spaces, " ").trim()

    private fun isMatch(t: Track, title: String, artist: String): Boolean {
        val a = norm(t.title)
        val b = norm(title)
        if (a.isEmpty() || b.isEmpty()) return false
        val titleOk = a == b || (minOf(a.length, b.length) > 4 && (a.contains(b) || b.contains(a)))
        val x = norm(artist)
        val y = norm(t.artist)
        val artistOk = x.isEmpty() || y.isEmpty() || x.contains(y) || y.contains(x)
        return titleOk && artistOk
    }

    private suspend fun findOnline(clientId: String, title: String, artist: String): Track? {
        if (clientId.isBlank()) return null
        for (q in listOf("$title $artist".trim(), title)) {
            val res = try {
                Jamendo.search(clientId, q, 20)
            } catch (e: Exception) {
                emptyList()
            }
            res.firstOrNull { isMatch(it, title, artist) }?.let { return it }
        }
        return null
    }

    suspend fun run(
        csv: String,
        name: String,
        clientId: String,
        local: List<Track>,
        onProgress: (Int, Int) -> Unit,
    ): Result {
        val firstLine = csv.lineSequence().firstOrNull().orEmpty()
        val delim = if (firstLine.count { it == ';' } > firstLine.count { it == ',' }) ';' else ','
        val rows = parseCsv(csv, delim).filter { r -> r.any { it.isNotBlank() } }
        require(rows.size > 1) { "File vuoto o non valido." }
        val header = rows[0].map { it.trim().lowercase() }
        val ti = header.indexOfFirst { it in TITLE_COLS }
        val ai = header.indexOfFirst { it.startsWith("artist") }
        require(ti >= 0) {
            "Non trovo la colonna del titolo (es. Track Name o Title). Il file è un CSV esportato da Exportify, TuneMyMusic o Soundiiz?"
        }
        val items = rows.drop(1).mapNotNull { r ->
            val title = r.getOrNull(ti)?.trim().orEmpty()
            val artist = if (ai >= 0) r.getOrNull(ai).orEmpty().split(';').first().trim() else ""
            if (title.isEmpty()) null else title to artist
        }

        val found = mutableListOf<Track>()
        val missing = mutableListOf<String>()
        items.forEachIndexed { i, item ->
            val title = item.first
            val artist = item.second
            onProgress(i + 1, items.size)
            val hit = local.firstOrNull { isMatch(it, title, artist) } ?: findOnline(clientId, title, artist)
            if (hit != null) {
                found.add(hit)
            } else {
                missing.add(if (artist.isEmpty()) title else "$artist – $title")
            }
            delay(100)
        }
        return Result(Playlist(UUID.randomUUID().toString(), name, found.distinctBy { it.id }), missing)
    }
}
