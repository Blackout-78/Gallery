package com.blackout.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.VerifiedUser
import kotlinx.coroutines.launch
import com.blackout.gallery.data.GalleryState
import com.blackout.gallery.data.OpenOrder
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.blackout.gallery.data.MediaItem
import com.blackout.gallery.data.Prefs
import com.blackout.gallery.data.Shortcuts

private sealed interface Screen {
    data class Viewer(val ids: List<Long>, val start: Long) : Screen
    data class AlbumView(val id: Long) : Screen
    data class Edit(val item: MediaItem) : Screen
    data class Enhance(val item: MediaItem) : Screen
    data object TrashView : Screen
    data object FoldersView : Screen
}

private fun MediaItem.entry() = com.blackout.gallery.data.OpenOrder.Entry(id, albumId, taken)

/** A photo another app asked Gallery to open. */
object OpenRequest {
    var id by mutableStateOf<Long?>(null)
}

/** An album a home-screen shortcut asked Gallery to open. */
object OpenAlbumRequest {
    var id by mutableStateOf<Long?>(null)
}

@Composable
fun GalleryRoot() {
    var tab by rememberSaveable { mutableStateOf(Prefs.startTab) }
    var stack by remember { mutableStateOf(listOf<Screen>()) }
    val selection = remember { Selection() }
    var photosQuery by rememberSaveable { mutableStateOf("") }
    var albumsQuery by rememberSaveable { mutableStateOf("") }
    var favQuery by rememberSaveable { mutableStateOf("") }
    var pickedAlbums by remember { mutableStateOf(emptySet<Long>()) }
    var askDeleteAlbums by remember { mutableStateOf(false) }
    var moveAlbums by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    fun push(s: Screen) { selection.clear(); stack = stack + s }
    fun pop() { selection.clear(); stack = stack.dropLast(1) }
    val open: (List<MediaItem>, MediaItem) -> Unit = { list, item -> push(Screen.Viewer(list.map { it.id }, item.id)) }

    // Open a photo sent from Camera or another app at once: look up just that one photo
    // instead of waiting for the whole list. A brand-new photo can take a moment to be listed.
    val wanted = OpenRequest.id
    androidx.compose.runtime.LaunchedEffect(wanted) {
        val id = wanted ?: return@LaunchedEffect
        var item = GalleryState.items.firstOrNull { it.id == id }
        var tries = 0
        while (item == null && tries++ < 10) {
            item = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { GalleryState.one(context, id) }
            if (item == null) kotlinx.coroutines.delay(150)
        }
        OpenRequest.id = null
        val found = item ?: return@LaunchedEffect
        GalleryState.include(found)
        selection.clear()
        stack = listOf(Screen.Viewer(OpenOrder.ids(found.entry(), GalleryState.items.map { it.entry() }), found.id))
    }
    // A home-screen album shortcut: go straight into that album.
    val wantedAlbum = OpenAlbumRequest.id
    androidx.compose.runtime.LaunchedEffect(wantedAlbum) {
        val id = wantedAlbum ?: return@LaunchedEffect
        OpenAlbumRequest.id = null
        selection.clear()
        stack = listOf(Screen.AlbumView(id))
    }
    // When the full list arrives, let the opened photo swipe through its album.
    androidx.compose.runtime.LaunchedEffect(GalleryState.loaded, GalleryState.items) {
        val top = stack.singleOrNull() as? Screen.Viewer ?: return@LaunchedEffect
        if (top.ids.size != 1) return@LaunchedEffect
        val item = GalleryState.items.firstOrNull { it.id == top.start } ?: return@LaunchedEffect
        val ids = OpenOrder.ids(item.entry(), GalleryState.items.map { it.entry() })
        if (ids.size > 1) stack = listOf(Screen.Viewer(ids, top.start))
    }

    BackHandler(enabled = selection.active || pickedAlbums.isNotEmpty() || stack.isNotEmpty()) {
        when {
            selection.active -> selection.clear()
            pickedAlbums.isNotEmpty() && stack.isEmpty() -> pickedAlbums = emptySet()
            else -> pop()
        }
    }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        when (val top = stack.lastOrNull()) {
            null -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val bottom = 16.dp
                    when (tab) {
                        "Albums" -> AlbumsTab(albumsQuery, { albumsQuery = it }, pickedAlbums, { pickedAlbums = it }, bottom, { push(Screen.AlbumView(it.id)) }, { push(Screen.TrashView) })
                        "Favorites" -> FavoritesTab(favQuery, { favQuery = it }, selection, bottom, open)
                        "Settings" -> SettingsScreen(bottom) { push(Screen.FoldersView) }
                        else -> PhotosTab(photosQuery, { photosQuery = it }, selection, bottom, open)
                    }
                }
                when {
                    selection.active -> SelectBottomBar(selection)
                    tab == "Albums" && pickedAlbums.isNotEmpty() -> Row(
                        Modifier.fillMaxWidth().background(C.Card).navigationBarsPadding().padding(top = 12.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                    ) {
                        BarAction(Icons.Outlined.VerifiedUser, "Clean info", tint = C.AccentInk) {
                            scope.launch {
                                if (Actions.clean(context, GalleryState.items.filter { it.albumId in pickedAlbums })) pickedAlbums = emptySet()
                            }
                        }
                        BarAction(Icons.Outlined.BlurOn, if (pickedAlbums.all { Prefs.isBlurred(it) }) "Unblur" else "Blur") {
                            Prefs.toggleBlur(pickedAlbums); pickedAlbums = emptySet()
                        }
                        if (pickedAlbums.size == 1) BarAction(Icons.Outlined.AddToHomeScreen, "Home screen") {
                            GalleryState.albums.firstOrNull { it.id == pickedAlbums.first() }?.let { Shortcuts.pinAlbum(context, it) }
                            pickedAlbums = emptySet()
                        }
                        BarAction(Icons.Outlined.CreateNewFolder, "Move") { moveAlbums = true }
                        BarAction(Icons.Outlined.Delete, "Delete", tint = C.Danger) { askDeleteAlbums = true }
                    }
                    else -> TabBar(tab) { selection.clear(); pickedAlbums = emptySet(); tab = it }
                }
            }
            is Screen.AlbumView -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f).fillMaxWidth()) { AlbumScreen(top.id, selection, ::pop, open) }
                if (selection.active) SelectBottomBar(selection)
            }
            is Screen.Viewer -> androidx.compose.runtime.key(top.ids) { ViewerScreen(top.ids, top.start, ::pop, { push(Screen.Enhance(it)) }) { push(Screen.Edit(it)) } }
            is Screen.Edit -> EditorScreen(top.item, ::pop) { push(Screen.Enhance(it)) }
            is Screen.Enhance -> EnhanceScreen(top.item, ::pop)
            Screen.TrashView -> Box(Modifier.fillMaxSize().statusBarsPadding()) { TrashScreen(::pop) }
            Screen.FoldersView -> Box(Modifier.fillMaxSize().statusBarsPadding()) { FoldersScreen(::pop) }
        }
        if (askDeleteAlbums) DeleteAlbumsDialog(pickedAlbums, onDone = { askDeleteAlbums = false; pickedAlbums = emptySet() }, onCancel = { askDeleteAlbums = false })
        if (moveAlbums) MoveDialog(GalleryState.items.filter { it.albumId in pickedAlbums },
            onDone = { moveAlbums = false; pickedAlbums = emptySet() }, onCancel = { moveAlbums = false })
        CleanDialogs()
    }
}
