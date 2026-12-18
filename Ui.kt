package com.freeplay.app

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

@Composable
fun FreePlayApp(vm: AppVm) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Scaffold(
        bottomBar = {
            Column {
                PlayerBar(vm.pb)
                NavigationBar {
                    val tabs = listOf(
                        "Cerca" to Icons.Default.Search,
                        "Libreria" to Icons.Default.LibraryMusic,
                        "Importa" to Icons.Default.FileUpload,
                        "Opzioni" to Icons.Default.Settings,
                    )
                    tabs.forEachIndexed { i, (label, icon) ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i },
                            icon = { Icon(icon, label) },
                            label = { Text(label, maxLines = 1) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> SearchScreen(vm)
                1 -> LibraryScreen(vm)
                2 -> ImportScreen(vm)
                else -> SettingsScreen(vm)
            }
        }
    }
}

@Composable
fun Cover(url: String?, size: Int) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(Icons.Default.LibraryMusic, null)
        }
    }
}

@Composable
fun PlayerBar(pb: PlaybackManager) {
    val t = pb.current ?: return
    LaunchedEffect(Unit) {
        while (true) {
            pb.tick()
            delay(500)
        }
    }
    var drag by remember { mutableStateOf<Float?>(null) }
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(t.image, 44)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { pb.toggleShuffle() }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Default.Shuffle, "Casuale",
                        tint = if (pb.shuffle) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                    )
                }
                IconButton(onClick = { pb.previous() }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.SkipPrevious, "Precedente")
                }
                IconButton(onClick = { pb.toggle() }, modifier = Modifier.size(40.dp)) {
                    Icon(if (pb.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pausa")
                }
                IconButton(onClick = { pb.next() }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.SkipNext, "Successivo")
                }
            }
            val dur = pb.durationMs.coerceAtLeast(1L).toFloat()
            Slider(
                value = (drag ?: pb.positionMs.toFloat()).coerceIn(0f, dur),
                onValueChange = { drag = it },
                onValueChangeFinished = {
                    drag?.let { pb.seekTo(it.toLong()) }
                    drag = null
                },
                valueRange = 0f..dur,
            )
        }
    }
}

@Composable
fun TrackRow(t: Track, onPlay: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(t.image, 48)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        actions()
    }
}

@Composable
fun Header(title: String, action: String, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun AddToPlaylistDialog(vm: AppVm, track: Track, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Aggiungi a playlist") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                vm.playlists.forEach { p ->
                    TextButton(onClick = {
                        vm.addToPlaylist(p.id, track)
                        onDismiss()
                    }) { Text(p.name) }
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("Nuova playlist") },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = newName.isNotBlank(),
                onClick = {
                    vm.addToPlaylist(vm.createPlaylist(newName), track)
                    onDismiss()
                },
            ) { Text("Crea e aggiungi") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
    )
}

@Composable
fun SearchScreen(vm: AppVm) {
    var q by rememberSaveable { mutableStateOf("") }
    var adding by remember { mutableStateOf<Track?>(null) }
    LaunchedEffect(vm.clientId) {
        if (vm.results.isEmpty()) vm.loadPopular()
    }
    val err = vm.searchError
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            singleLine = true,
            placeholder = { Text("Cerca brani o artisti") },
            trailingIcon = {
                IconButton(onClick = { vm.search(q) }) { Icon(Icons.Default.Search, "Cerca") }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search(q) }),
        )
        if (vm.clientId.isBlank()) {
            Text(
                "Per cercare musica inserisci il tuo Client ID Jamendo nella scheda Opzioni (è gratuito). " +
                    "Intanto puoi usare i file locali dalla Libreria.",
                modifier = Modifier.padding(16.dp),
            )
        } else {
            if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (err != null) Text(err, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(vm.results) { i, t ->
                    TrackRow(t, onPlay = { vm.pb.play(vm.results, i) }) {
                        IconButton(onClick = { adding = t }) { Icon(Icons.Default.Add, "Aggiungi a playlist") }
                    }
                }
            }
        }
    }
    adding?.let { AddToPlaylistDialog(vm, it) { adding = null } }
}

@Composable
fun LibraryScreen(vm: AppVm) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf<Track?>(null) }
    var creating by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) vm.addLocal(uris)
    }
    val open = vm.playlists.firstOrNull { it.id == openId }

    if (open != null) {
        BackHandler { openId = null }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { openId = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") }
                Text(
                    open.name,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    vm.deletePlaylist(open.id)
                    openId = null
                }) { Icon(Icons.Default.Delete, "Elimina playlist") }
            }
            if (open.tracks.isEmpty()) Text("Playlist vuota.", Modifier.padding(16.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(open.tracks) { i, t ->
                    TrackRow(t, onPlay = { vm.pb.play(open.tracks, i) }) {
                        IconButton(onClick = { vm.removeFromPlaylist(open.id, t) }) {
                            Icon(Icons.Default.Close, "Rimuovi")
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize()) {
            item { Header("Playlist", "Nuova") { creating = true } }
            if (vm.playlists.isEmpty()) {
                item {
                    Text(
                        "Nessuna playlist. Creane una o importala da Spotify (scheda Importa).",
                        Modifier.padding(16.dp),
                    )
                }
            }
            items(vm.playlists) { p ->
                ListItem(
                    headlineContent = { Text(p.name) },
                    supportingContent = { Text("${p.tracks.size} brani") },
                    modifier = Modifier.clickable { openId = p.id },
                )
            }
            item { Header("File locali", "Aggiungi") { picker.launch(arrayOf("audio/*")) } }
            if (vm.local.isEmpty()) {
                item { Text("Aggiungi i tuoi file musicali (MP3, FLAC, M4A...).", Modifier.padding(16.dp)) }
            }
            itemsIndexed(vm.local) { i, t ->
                TrackRow(t, onPlay = { vm.pb.play(vm.local, i) }) {
                    IconButton(onClick = { adding = t }) { Icon(Icons.Default.Add, "Aggiungi a playlist") }
                }
            }
        }
    }

    if (creating) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("Nuova playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Nome") },
                )
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    vm.createPlaylist(name)
                    creating = false
                }) { Text("Crea") }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Annulla") } },
        )
    }
    adding?.let { AddToPlaylistDialog(vm, it) { adding = null } }
}

@Composable
fun ImportScreen(vm: AppVm) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.importCsv(uri)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Column {
                Text("Importa da Spotify", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    "1. Esporta la playlist in CSV con un servizio esterno: exportify.net " +
                        "(gratuito, accedi con Spotify), TuneMyMusic o Soundiiz.\n\n" +
                        "2. Scegli qui il file CSV scaricato.\n\n" +
                        "3. FreePlay cerca ogni brano tra i tuoi file locali e nel catalogo Jamendo " +
                        "e crea la playlist. I brani non disponibili in questi cataloghi " +
                        "(la maggior parte della musica commerciale) vengono elencati sotto."
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = vm.progress == null) {
                    Text("Scegli il file CSV")
                }
                Spacer(Modifier.height(12.dp))
                vm.progress?.let { Text(it) }
                vm.importError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                vm.importSummary?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                if (vm.missing.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("Non trovati (${vm.missing.size}):", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        items(vm.missing) { Text("• $it", style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
fun SettingsScreen(vm: AppVm) {
    var id by remember { mutableStateOf(vm.clientId) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("Catalogo musicale", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "FreePlay riproduce musica libera tramite Jamendo, senza pubblicità. " +
                "Crea un'app gratuita su devportal.jamendo.com, copia il Client ID e incollalo qui."
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = id,
            onValueChange = { id = it },
            singleLine = true,
            label = { Text("Jamendo Client ID") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            vm.saveClientId(id)
            vm.loadPopular()
        }) { Text("Salva") }
        Spacer(Modifier.height(24.dp))
        Text(
            "Nessuna pubblicità, skip illimitati, riproduzione in background, " +
                "playlist salvate sul telefono.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
