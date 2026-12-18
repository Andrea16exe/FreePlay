package com.freeplay.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private fun fileName(ctx: Context, uri: Uri): String =
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }?.substringBeforeLast('.') ?: "Brano"

class AppVm(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    val pb = PlaybackManager(app)

    var clientId by mutableStateOf(store.clientId)
    var local by mutableStateOf(store.loadLocal())
    var playlists by mutableStateOf(store.loadPlaylists())

    var results by mutableStateOf<List<Track>>(emptyList())
    var loading by mutableStateOf(false)
    var searchError by mutableStateOf<String?>(null)

    var progress by mutableStateOf<String?>(null)
    var importError by mutableStateOf<String?>(null)
    var importSummary by mutableStateOf<String?>(null)
    var missing by mutableStateOf<List<String>>(emptyList())

    init {
        pb.connect()
    }

    override fun onCleared() {
        pb.release()
        super.onCleared()
    }

    fun saveClientId(v: String) {
        store.clientId = v
        clientId = v.trim()
    }

    fun loadPopular() {
        if (clientId.isBlank()) return
        viewModelScope.launch {
            loading = true
            searchError = null
            try {
                results = Jamendo.popular(clientId)
            } catch (e: Exception) {
                searchError = "Errore di rete: ${e.message}"
            }
            loading = false
        }
    }

    fun search(q: String) {
        if (q.isBlank()) {
            loadPopular()
            return
        }
        if (clientId.isBlank()) return
        viewModelScope.launch {
            loading = true
            searchError = null
            try {
                results = Jamendo.search(clientId, q.trim())
                if (results.isEmpty()) searchError = "Nessun risultato."
            } catch (e: Exception) {
                searchError = "Errore di rete: ${e.message}"
            }
            loading = false
        }
    }

    fun addLocal(uris: List<Uri>) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    try {
                        ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (e: Exception) {
                    }
                    val r = MediaMetadataRetriever()
                    try {
                        r.setDataSource(ctx, uri)
                        val title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                            ?.takeIf { it.isNotBlank() } ?: fileName(ctx, uri)
                        val artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                            ?: "Artista sconosciuto"
                        val album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: ""
                        val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 0L) / 1000
                        Track("lc:" + uri.toString().hashCode(), title, artist, album, uri.toString(), null, dur.toInt())
                    } catch (e: Exception) {
                        null
                    } finally {
                        r.release()
                    }
                }
            }
            local = (local + added).distinctBy { it.id }
            store.saveLocal(local)
        }
    }

    private fun persist(list: List<Playlist>) {
        playlists = list
        store.savePlaylists(list)
    }

    fun createPlaylist(name: String): String {
        val p = Playlist(UUID.randomUUID().toString(), name.trim().ifEmpty { "Nuova playlist" }, emptyList())
        persist(playlists + p)
        return p.id
    }

    fun addToPlaylist(id: String, t: Track) {
        persist(playlists.map {
            if (it.id == id && it.tracks.none { x -> x.id == t.id }) it.copy(tracks = it.tracks + t) else it
        })
    }

    fun removeFromPlaylist(id: String, t: Track) {
        persist(playlists.map {
            if (it.id == id) it.copy(tracks = it.tracks.filter { x -> x.id != t.id }) else it
        })
    }

    fun deletePlaylist(id: String) {
        persist(playlists.filter { it.id != id })
    }

    fun importCsv(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            importError = null
            importSummary = null
            missing = emptyList()
            try {
                val text = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalStateException("File non leggibile")
                }
                val name = withContext(Dispatchers.IO) { fileName(ctx, uri) }
                val res = Importer.run(text, name, clientId, local) { done, total ->
                    progress = "Cerco i brani… $done/$total"
                }
                progress = null
                persist(playlists + res.playlist)
                missing = res.missing
                val ok = res.playlist.tracks.size
                importSummary = "Trovati $ok brani su ${ok + res.missing.size}. Playlist «${res.playlist.name}» creata."
            } catch (e: Exception) {
                progress = null
                importError = e.message ?: "Importazione non riuscita."
            }
        }
    }
}
