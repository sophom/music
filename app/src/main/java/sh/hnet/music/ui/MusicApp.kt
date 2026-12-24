@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package sh.hnet.music.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.text.htmlEncode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import sh.hnet.music.MusicApplication
import sh.hnet.music.R
import sh.hnet.music.about.WhatsNew
import sh.hnet.music.data.LibraryTrack
import sh.hnet.music.library.Albums
import sh.hnet.music.playback.PlaybackProblem
import sh.hnet.music.ui.components.LocalBottomOverlay
import sh.hnet.music.ui.components.TrackNavigation
import sh.hnet.music.ui.components.formatCount
import sh.hnet.music.ui.library.AddRequest
import sh.hnet.music.ui.library.AlbumScreen
import sh.hnet.music.ui.library.ArtistScreen
import sh.hnet.music.ui.library.ArtistTracksScreen
import sh.hnet.music.ui.library.BrowseViewModel
import sh.hnet.music.ui.library.GenreAlbumsScreen
import sh.hnet.music.ui.library.GenreScreen
import sh.hnet.music.ui.library.GenreTracksScreen
import sh.hnet.music.ui.library.LibraryScreen
import sh.hnet.music.ui.library.LibraryView
import sh.hnet.music.ui.library.LocalAddToPlaylist
import sh.hnet.music.ui.library.LocalStarring
import sh.hnet.music.ui.library.PlaylistActionsHost
import sh.hnet.music.ui.library.PlaylistScreen
import sh.hnet.music.ui.library.Starring
import sh.hnet.music.ui.player.BarContent
import sh.hnet.music.ui.player.BarPlace
import sh.hnet.music.ui.player.MiniPlayer
import sh.hnet.music.ui.player.NowPlayingScreen
import sh.hnet.music.ui.player.OutputPathScreen
import sh.hnet.music.ui.player.PlayerViewModel
import sh.hnet.music.ui.player.QueueSheet
import sh.hnet.music.ui.player.TrackDetailsScreen
import sh.hnet.music.ui.player.rememberPlayerMotion
import sh.hnet.music.ui.search.SearchScreen
import sh.hnet.music.ui.search.SearchViewModel
import sh.hnet.music.ui.settings.AboutScreen
import sh.hnet.music.ui.settings.AppLicenseScreen
import sh.hnet.music.ui.settings.BackupScreen
import sh.hnet.music.ui.settings.DeviceScreen
import sh.hnet.music.ui.settings.EqualizerScreen
import sh.hnet.music.ui.settings.FolderScreen
import sh.hnet.music.ui.settings.LanguageScreen
import sh.hnet.music.ui.settings.LibraryMessage
import sh.hnet.music.ui.settings.LibraryMessages
import sh.hnet.music.ui.settings.LibrarySettingsScreen
import sh.hnet.music.ui.settings.LibraryViewModel
import sh.hnet.music.ui.settings.LibraryViewsScreen
import sh.hnet.music.ui.settings.LicensesScreen
import sh.hnet.music.ui.settings.OutputScreen
import sh.hnet.music.ui.settings.PlaybackSettingsScreen
import sh.hnet.music.ui.settings.ResetScreen
import sh.hnet.music.ui.settings.SettingsRootScreen
import sh.hnet.music.ui.settings.WhatsNewScreen

/** The app's shell: one back stack per navigation bar destination, the bottom block, snackbars. */
@Composable
fun MusicApp(openNowPlaying: Int = 0, openPlaylist: Pair<Int, Long> = 0 to -1L) {
    val app = LocalContext.current.applicationContext as MusicApplication
    val library: LibraryViewModel = viewModel { LibraryViewModel(app) }
    val browse: BrowseViewModel = viewModel { BrowseViewModel(app) }
    // The lists sort and name their sections in the app's language, also after it was changed (the model outlives the activity)
    val listLocaleTag = stringResource(R.string.app_locale)
    LaunchedEffect(listLocaleTag) { browse.setListLocale(Locale.forLanguageTag(listLocaleTag)) }
    val playerModel: PlayerViewModel = viewModel { PlayerViewModel(app) }
    val search: SearchViewModel = viewModel { SearchViewModel(app) }
    val playerState by playerModel.state.collectAsStateWithLifecycle()
    val currentTrack by playerModel.current.collectAsStateWithLifecycle()
    val currentDetails by playerModel.details.collectAsStateWithLifecycle()
    val currentGain by playerModel.gain.collectAsStateWithLifecycle()
    val summary by library.summary.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(Tab.LIBRARY) }
    val stacks: Map<Tab, NavBackStack<NavKey>> = Tab.entries.associateWith { rememberNavBackStack(it.root) }
    // Kept here, outside the tab's content, so a tab's pages keep their state while another tab shows
    val decorators = Tab.entries.associateWith { rememberSaveableStateHolderNavEntryDecorator<NavKey>() }
    val stack = stacks.getValue(tab)

    // A destination's root goes back to Library, Library's root leaves the app (§3.1)
    BackHandler(enabled = tab != Tab.LIBRARY && stack.size == 1) { tab = Tab.LIBRARY }

    // Now playing: an overlay opened from the mini player; its transition can be driven by
    // predictive back and by a downward drag, so it is seekable
    val scope = rememberCoroutineScope()
    val nowPlaying = remember { SeekableTransitionState(false) }
    val nowPlayingTransition = rememberTransition(nowPlaying, label = "nowPlaying")
    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    // The equalizer over now playing, from the output page's Equalizer step or a device's page
    var equalizerOpen by rememberSaveable { mutableStateOf(false) }
    // Opened from a device's page rather than the output page
    var equalizerForDevice by rememberSaveable { mutableStateOf(false) }
    // A settings page shown over now playing: "output" or "playback" (from a chip), PLAYBACK_AT_DSD (the output page's DSD step), DEVICE_PAGE + key
    var settingsOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    // The output details over now playing, from the volume bar (SPEC-output-and-grid §A4, a page as the equalizer's)
    var outputOpen by rememberSaveable { mutableStateOf(false) }
    // A device's page opened from the output details: Back returns there, not to the Output page
    var deviceFromPlayer by rememberSaveable { mutableStateOf(false) }
    // Add to playlist and Save as playlist, shown over everything (SPEC-playlists §7, §8)
    var addRequest by remember { mutableStateOf<AddRequest?>(null) }
    var queueToSave by remember { mutableStateOf<List<LibraryTrack>?>(null) }
    val queue by playerModel.queue.collectAsStateWithLifecycle()
    val tracksByUri by playerModel.tracks.collectAsStateWithLifecycle()
    val hasQueue = playerState.queueSize > 0
    fun openNowPlaying() = scope.launch { nowPlaying.animateTo(true) }
    fun closeNowPlaying() = scope.launch { detailsOpen = false; equalizerOpen = false; settingsOpen = null; queueOpen = false; outputOpen = false; nowPlaying.animateTo(false) }
    // Asked for by the notification or a widget. From a widget the process may only just have started, with
    // the queue still being restored: the request waits a moment for it rather than being dropped
    val hasQueueNow by rememberUpdatedState(hasQueue)
    LaunchedEffect(openNowPlaying) {
        if (openNowPlaying > 0 && withTimeoutOrNull(OPEN_WAIT_MS) { snapshotFlow { hasQueueNow }.first { it } } != null) nowPlaying.animateTo(true)
    }
    LaunchedEffect(hasQueue) { if (!hasQueue) nowPlaying.snapTo(false) }
    // The pages over now playing go with it: closed by an emptied queue, or not open after the activity was made again
    // (they are saved, now playing isn't), they would otherwise be back the next time it opens
    LaunchedEffect(Unit) {
        snapshotFlow { nowPlaying.currentState || nowPlaying.targetState }.collect { open ->
            if (!open) {
                detailsOpen = false
                equalizerOpen = false
                settingsOpen = null
                queueOpen = false
                outputOpen = false
            }
        }
    }
    val dragHeight = with(LocalDensity.current) { 600.dp.toPx() }
    var dragged by remember { mutableFloatStateOf(0f) }
    // Swipe down on the top bar or the cover closes now playing, following the finger
    val dragToClose = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragStart = { dragged = 0f },
            onDragEnd = { scope.launch { if (dragged / dragHeight > 0.25f) nowPlaying.animateTo(false) else nowPlaying.animateTo(true) } },
            onDragCancel = { scope.launch { nowPlaying.animateTo(true) } },
        ) { change, amount ->
            change.consume()
            dragged = (dragged + amount).coerceAtLeast(0f)
            scope.launch { nowPlaying.seekTo((dragged / dragHeight).coerceIn(0f, 1f), targetState = false) }
        }
    }
    val goToArtist: (String) -> Unit = { name ->
        closeNowPlaying()
        tab = Tab.LIBRARY
        stacks.getValue(Tab.LIBRARY).add(Screen.Artist(name))
    }
    val goToAlbum: (LibraryTrack) -> Unit = { track ->
        closeNowPlaying()
        tab = Tab.LIBRARY
        stacks.getValue(Tab.LIBRARY).add(Screen.Album(Albums.keyOf(track)))
    }
    /** A playlist's page on the Library stack (View after saving the queue as one). */
    val showPlaylist: (Long) -> Unit = { id ->
        closeNowPlaying()
        tab = Tab.LIBRARY
        stacks.getValue(Tab.LIBRARY).add(Screen.Playlist(id))
    }
    // A Playlist widget was tapped: its playlist's page, once per request
    LaunchedEffect(openPlaylist.first) {
        val stack = stacks.getValue(Tab.LIBRARY)
        if (openPlaylist.first > 0 && stack.lastOrNull() != Screen.Playlist(openPlaylist.second)) showPlaylist(openPlaylist.second)
        else if (openPlaylist.first > 0) { closeNowPlaying(); tab = Tab.LIBRARY }
    }

    val snackbars = remember { SnackbarHostState() }
    val alreadyAdded = stringResource(R.string.msg_folder_already_added)
    val lostOne = stringResource(R.string.msg_folder_lost_access)
    val fix = stringResource(R.string.button_fix)
    val resources = LocalResources.current
    val folderRows by library.folders.collectAsStateWithLifecycle()
    /** Settings › Library, or with [onlyFolder] the folder's own page when there's just one. */
    fun openFolders(onlyFolder: Boolean = false) {
        tab = Tab.SETTINGS
        val settings = stacks.getValue(Tab.SETTINGS)
        while (settings.size > 1) settings.removeAt(settings.lastIndex)
        settings.add(Screen.SettingsLibrary)
        val single = folderRows.singleOrNull()
        if (onlyFolder && single != null) settings.add(Screen.SettingsFolder(single.folder.treeUri))
    }
    // After an update, once: "Updated to x.y.z" with What's new (as ComfyChair)
    val restoredText = stringResource(R.string.msg_restored)
    val folderRemovedText = stringResource(R.string.msg_folder_removed)
    val undoText = stringResource(R.string.button_undo)
    val updatedTo = stringResource(R.string.whats_new_updated_snackbar)
    val whatsNew = stringResource(R.string.whats_new_title)
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(Unit) {
        val version = WhatsNew.takeUpdateNotice(appContext) ?: return@LaunchedEffect
        if (snackbars.showSnackbar(updatedTo.format(version), actionLabel = whatsNew, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
            closeNowPlaying()
            tab = Tab.SETTINGS
            val settings = stacks.getValue(Tab.SETTINGS)
            while (settings.size > 1) settings.removeAt(settings.lastIndex)
            settings.add(Screen.SettingsAbout)
            settings.add(Screen.SettingsWhatsNew)
        }
    }
    // Tracks the service couldn't play: it skipped them (or stopped at the last one); a newer one replaces the shown one
    val problemTexts = PlaybackProblem.Kind.entries.associateWith { stringResource(it.message()) }
    val noDecoderUnknown = stringResource(R.string.error_play_no_decoder_unknown)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(playerModel, lifecycle) {
        // Only while the app is on screen: one collected in the background would show when the app came back
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            playerModel.player.problems.collectLatest { problem ->
                val title = problem.title.orEmpty().htmlEncode()
                val template = if (problem.kind == PlaybackProblem.Kind.NO_DECODER && problem.format == null) noDecoderUnknown else problemTexts.getValue(problem.kind)
                val text = AnnotatedString.fromHtml(if (problem.kind == PlaybackProblem.Kind.NO_DECODER) template.format(title, problem.format) else template.format(title)).text
                snackbars.showSnackbar(text, duration = SnackbarDuration.Short)
            }
        }
    }
    LibraryMessages(library) { message ->
        when (message) {
            is LibraryMessage.AlreadyAdded -> snackbars.showSnackbar(
                AnnotatedString.fromHtml(alreadyAdded.format(message.name.htmlEncode())).text,
            )
            is LibraryMessage.LostAccess -> {
                val text = if (message.names.size == 1) {
                    AnnotatedString.fromHtml(lostOne.format(message.names[0].htmlEncode())).text
                } else {
                    resources.getQuantityString(R.plurals.msg_folders_lost_access, message.names.size, message.names.size)
                }
                if (snackbars.showSnackbar(text, actionLabel = fix, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) openFolders()
            }
        }
    }

    val motion = MaterialTheme.motionScheme
    val spatial: FiniteAnimationSpec<IntOffset> = motion.defaultSpatialSpec()
    val effects: FiniteAnimationSpec<Float> = motion.defaultEffectsSpec()
    val fastEffects: FiniteAnimationSpec<Float> = motion.fastEffectsSpec()
    val shift = with(LocalDensity.current) { 30.dp.roundToPx() }

    val starredState = browse.starred.collectAsStateWithLifecycle()
    val starring = remember(browse) { Starring(starredState) { track, on -> browse.setStarred(track, on) } }
    // The mini player floats over the content: its height is what lists add at their end
    val miniShown = hasQueue && currentTrack != null
    var miniHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val bottomOverlay = if (miniShown) miniHeight else 0.dp
    CompositionLocalProvider(LocalAddToPlaylist provides { addRequest = it }, LocalStarring provides starring, LocalBottomOverlay provides bottomOverlay) {
    val barPlace = remember { BarPlace() }
    val playerMoving = nowPlaying.currentState != nowPlaying.targetState
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = {
            SnackbarHost(snackbars) { data ->
                Snackbar(data, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.padding(horizontal = 12.dp))
            }
        },
        bottomBar = {
            Column {
                // Absent while the current track can't be shown (its folder lost access, SPEC §13)
                if (miniShown && currentTrack != null) {
                    // There until now playing covers all of it, which is drawn over it from its very place
                    if (playerMoving || !nowPlaying.currentState) Box(Modifier.onSizeChanged { if (it.height > 0) miniHeight = with(density) { it.height.toDp() } }) {
                        MiniPlayer(
                            track = currentTrack,
                            state = playerState,
                            onPlayPause = playerModel.player::togglePlayPause,
                            onNext = playerModel.player::next,
                            onOpen = { openNowPlaying() },
                            place = barPlace,
                        )
                    }
                }
                ShortNavigationBar {
                    Tab.entries.forEach { item ->
                        val selected = item == tab
                        val label = stringResource(item.label)
                        val scanning = item == Tab.SETTINGS && summary.scanning > 0
                        // A dot while a folder has no access, until it's fixed or removed (SPEC §13)
                        val attention = item == Tab.SETTINGS && !scanning && summary.unavailable > 0
                        val scanningDescription = when {
                            scanning -> pluralStringResource(R.plurals.content_description_settings_scanning, summary.scanning, summary.scanning)
                            attention -> stringResource(R.string.content_description_settings_attention)
                            else -> null
                        }
                        ShortNavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (selected) {
                                    // Re-selecting a destination returns to its root; Search also clears its query
                                    while (stack.size > 1) stack.removeAt(stack.lastIndex)
                                    if (item == Tab.SEARCH) search.clear()
                                } else {
                                    tab = item
                                    // Selecting Search puts the cursor in its field
                                    if (item == Tab.SEARCH && stacks.getValue(Tab.SEARCH).size == 1) search.requestFocus()
                                }
                            },
                            icon = {
                                BadgedBox(badge = { if (scanning) Badge { Text(formatCount(summary.scanning)) } else if (attention) Badge() }) {
                                    Icon(painterResource(if (selected) item.selectedIcon else item.icon), contentDescription = null)
                                }
                            },
                            label = { Text(label, maxLines = 1) },
                            modifier = if (scanningDescription != null) Modifier.semantics { contentDescription = scanningDescription } else Modifier,
                        )
                    }
                }
            }
        },
    ) { padding ->
        AnimatedContent(
            targetState = tab,
            // Fade through between destinations
            transitionSpec = { (fadeIn(effects) + scaleIn(initialScale = 0.92f)) togetherWith fadeOut(fastEffects) },
            // The bottom bar's height is padding already given: the keyboard (imePadding in Search)
            // only adds what it covers beyond it, or the screen ends a bar's height above the keyboard
            // Without the mini player's height: the content runs on under it, with no band of background
            modifier = Modifier.fillMaxSize()
                .padding(bottom = (padding.calculateBottomPadding() - bottomOverlay).coerceAtLeast(0.dp))
                .consumeWindowInsets(PaddingValues(bottom = padding.calculateBottomPadding())),
            label = "destination",
        ) { current ->
            val currentStack = stacks.getValue(current)
            val back: () -> Unit = { currentStack.removeAt(currentStack.lastIndex) }
            // Go to artist / album from any track menu opens the page in this destination's stack
            val trackNavigation = TrackNavigation(
                onGoToArtist = { currentStack.add(Screen.Artist(it)) },
                onGoToAlbum = { track -> currentStack.add(Screen.Album(Albums.keyOf(track))) },
            )
            NavDisplay(
                backStack = currentStack,
                onBack = { if (currentStack.size > 1) currentStack.removeAt(currentStack.lastIndex) },
                entryDecorators = listOf(decorators.getValue(current)),
                // Shared axis X between a list and its pages
                transitionSpec = {
                    (slideInHorizontally(spatial) { shift } + fadeIn(effects)) togetherWith
                        (slideOutHorizontally(spatial) { -shift } + fadeOut(fastEffects))
                },
                popTransitionSpec = {
                    (slideInHorizontally(spatial) { -shift } + fadeIn(effects)) togetherWith
                        (slideOutHorizontally(spatial) { shift } + fadeOut(fastEffects))
                },
                predictivePopTransitionSpec = {
                    (slideInHorizontally(spatial) { -shift } + fadeIn(effects)) togetherWith
                        (slideOutHorizontally(spatial) { shift } + fadeOut(fastEffects))
                },
                entryProvider = entryProvider {
                    entry<Screen.Library> {
                        LibraryScreen(
                            browse,
                            summary = summary,
                            navigation = trackNavigation,
                            onOpenAlbum = { currentStack.add(Screen.Album(it)) },
                            onOpenArtist = { currentStack.add(Screen.Artist(it)) },
                            onFolderPicked = { library.onFolderPicked(it) },
                            onSeeSkippedFiles = { openFolders(onlyFolder = true) },
                            snackbars = snackbars,
                            messageScope = scope,
                            onOpenPlaylist = { currentStack.add(Screen.Playlist(it)) },
                            onOpenGenre = { currentStack.add(Screen.Genre(it)) },
                        )
                    }
                    entry<Screen.Album> { key ->
                        AlbumScreen(
                            browse,
                            key.key,
                            navigation = trackNavigation,
                            onBack = back,
                            onOpenArtist = { currentStack.add(Screen.Artist(it)) },
                            onOpenGenre = { currentStack.add(Screen.Genre(it)) },
                        )
                    }
                    entry<Screen.Genre> { key ->
                        GenreScreen(
                            browse,
                            key.key,
                            navigation = trackNavigation,
                            onBack = back,
                            onOpenAlbum = { currentStack.add(Screen.Album(it)) },
                            onShowAllAlbums = { currentStack.add(Screen.GenreAlbums(key.key)) },
                            onShowAllTracks = { currentStack.add(Screen.GenreTracks(key.key)) },
                        )
                    }
                    entry<Screen.GenreTracks> { key ->
                        GenreTracksScreen(browse, key.key, trackNavigation, onBack = back)
                    }
                    entry<Screen.GenreAlbums> { key ->
                        GenreAlbumsScreen(browse, key.key, onBack = back, onOpenAlbum = { currentStack.add(Screen.Album(it)) })
                    }
                    entry<Screen.Artist> { key ->
                        ArtistScreen(
                            browse,
                            key.name,
                            navigation = trackNavigation,
                            onBack = back,
                            onOpenAlbum = { currentStack.add(Screen.Album(it)) },
                            onShowAllTracks = { currentStack.add(Screen.ArtistTracks(key.name)) },
                        )
                    }
                    entry<Screen.Playlist> { key ->
                        PlaylistScreen(browse, key.id, trackNavigation, snackbars, scope, onBack = back)
                    }
                    entry<Screen.ArtistTracks> { key ->
                        ArtistTracksScreen(browse, key.name, trackNavigation, onBack = back)
                    }
                    entry<Screen.Search> {
                        SearchScreen(
                            search,
                            browse,
                            navigation = trackNavigation,
                            onOpenAlbum = { currentStack.add(Screen.Album(it)) },
                            onOpenArtist = { currentStack.add(Screen.Artist(it)) },
                            // Pushed on the Search stack (§11)
                            onOpenPlaylist = { currentStack.add(Screen.Playlist(it)) },
                            onOpenGenre = { currentStack.add(Screen.Genre(it)) },
                            snackbars = snackbars,
                            messageScope = scope,
                        )
                    }
                    entry<Screen.Settings> {
                        SettingsRootScreen(
                            library,
                            onOpenLibrary = { currentStack.add(Screen.SettingsLibrary) },
                            onOpenViews = { currentStack.add(Screen.SettingsLibraryViews) },
                            onOpenPlayback = { currentStack.add(Screen.SettingsPlayback) },
                            onOpenEqualizer = { currentStack.add(Screen.SettingsEqualizer) },
                            onOpenOutput = { currentStack.add(Screen.SettingsOutput) },
                            onOpenLanguage = { currentStack.add(Screen.SettingsLanguage) },
                            onOpenBackup = { currentStack.add(Screen.SettingsBackup) },
                            onOpenReset = { currentStack.add(Screen.SettingsReset) },
                            onOpenAbout = { currentStack.add(Screen.SettingsAbout) },
                        )
                    }
                    entry<Screen.SettingsLibrary> {
                        LibrarySettingsScreen(
                            library,
                            onBack = { currentStack.removeAt(currentStack.lastIndex) },
                            onOpenFolder = { currentStack.add(Screen.SettingsFolder(it)) },
                        )
                    }
                    entry<Screen.SettingsFolder> { key ->
                        FolderScreen(library, key.treeUri, onBack = { currentStack.removeAt(currentStack.lastIndex) }, onRemove = { name ->
                            // Hidden at once; gone for good when the snackbar goes without Undo
                            val uri = key.treeUri
                            library.startRemovingFolder(uri)
                            scope.launch {
                                var undone = false
                                try {
                                    snackbars.currentSnackbarData?.dismiss()
                                    val text = AnnotatedString.fromHtml(folderRemovedText.format(name.htmlEncode())).text
                                    undone = snackbars.showSnackbar(text, actionLabel = undoText, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed
                                } finally {
                                    // Also when the screen goes meanwhile: what was asked for happens
                                    if (undone) library.undoRemovingFolder(uri) else library.finishRemovingFolder(uri)
                                }
                            }
                        })
                    }
                    entry<Screen.SettingsPlayback> { PlaybackSettingsScreen(onBack = back) }
                    entry<Screen.SettingsOutput> { OutputScreen(onBack = back, onOpenDevice = { currentStack.add(Screen.SettingsDevice(it)) }) }
                    entry<Screen.SettingsDevice> { key ->
                        DeviceScreen(key.key, onBack = back, onOpenEqualizer = { currentStack.add(Screen.SettingsDeviceEqualizer) }, snackbars = snackbars, messageScope = scope)
                    }
                    entry<Screen.SettingsEqualizer> { EqualizerScreen(onBack = back, snackbars = snackbars, messageScope = scope) }
                    entry<Screen.SettingsDeviceEqualizer> { EqualizerScreen(onBack = back, snackbars = snackbars, messageScope = scope, appliesTo = false) }
                    entry<Screen.SettingsAbout> {
                        AboutScreen(
                            onBack = back,
                            onOpenWhatsNew = { currentStack.add(Screen.SettingsWhatsNew) },
                            onOpenLicense = { currentStack.add(Screen.SettingsLicense) },
                            onOpenLicenses = { currentStack.add(Screen.SettingsLicenses) },
                        )
                    }
                    entry<Screen.SettingsLicenses> { LicensesScreen(onBack = back) }
                    entry<Screen.SettingsLanguage> { LanguageScreen(onBack = back) }
                    entry<Screen.SettingsReset> { ResetScreen(onBack = back, snackbars = snackbars, messageScope = scope) }
                    entry<Screen.SettingsBackup> {
                        BackupScreen(onBack = back, snackbars = snackbars, messageScope = scope, onRestored = { count ->
                            // Library › Playlists, with the result (SPEC-settings-v2 §7.3 step 5)
                            closeNowPlaying()
                            tab = Tab.LIBRARY
                            val libraryStack = stacks.getValue(Tab.LIBRARY)
                            while (libraryStack.size > 1) libraryStack.removeAt(libraryStack.lastIndex)
                            browse.showView(LibraryView.PLAYLISTS)
                            scope.launch {
                                snackbars.currentSnackbarData?.dismiss()
                                snackbars.showSnackbar(restoredText.format(count), duration = SnackbarDuration.Short)
                            }
                        })
                    }
                    entry<Screen.SettingsWhatsNew> { WhatsNewScreen(onBack = back) }
                    entry<Screen.SettingsLicense> { AppLicenseScreen(onBack = back) }
                    entry<Screen.SettingsLibraryViews> { LibraryViewsScreen(browse, onBack = back) }
                },
            )
        }
    }
    // Now playing over everything, without navigation bar and mini player (SPEC §3.3)
    nowPlayingTransition.AnimatedVisibility(visible = { open -> open }, enter = EnterTransition.None, exit = ExitTransition.None) {
        // Registered here, after the destinations, so they win over the pages' own Back while open
        BackHandler(enabled = detailsOpen) { detailsOpen = false }
        BackHandler(enabled = equalizerOpen) { equalizerOpen = false }
        // Before the settings' handler: a device's page opened from the output details lies over them and wins
        BackHandler(enabled = outputOpen && !equalizerOpen && settingsOpen == null) { outputOpen = false }
        // A device's page goes back where it was opened from: the Output page, or now playing from the output details
        fun leaveSettings() {
            settingsOpen = if (settingsOpen?.startsWith(DEVICE_PAGE) == true && !deviceFromPlayer) "output" else null
        }
        BackHandler(enabled = settingsOpen != null) { leaveSettings() }
        // Seeking makes closed the target at the gesture's first move: the handler stays on until the gesture ends
        var backGesture by remember { mutableStateOf(false) }
        PredictiveBackHandler(enabled = (nowPlaying.targetState || backGesture) && !detailsOpen && !equalizerOpen && settingsOpen == null && !outputOpen) { events ->
            backGesture = true
            try {
                events.collect { nowPlaying.seekTo(it.progress, targetState = false) }
            } catch (canceled: CancellationException) {
                // The gesture was canceled: back to fully open
                scope.launch { nowPlaying.animateTo(true) }
                throw canceled
            } finally {
                backGesture = false
            }
            // Closing disables this handler, which cancels its coroutine: run outside it
            scope.launch { nowPlaying.animateTo(false) }
        }
        val motion = rememberPlayerMotion(barPlace, this, playerMoving)
        Box(with(motion) { Modifier.fillMaxSize().playerSurface() }) {
            if (playerMoving && miniShown) CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                BarContent(currentTrack, playerState, onPlayPause = {}, onNext = {}, { part, width -> with(motion) { Modifier.barPart(part, width) } }, Modifier.padding(end = 16.dp).clearAndSetSemantics {}, still = true)
            }
            NowPlayingScreen(
                track = currentTrack,
                details = currentDetails,
                gain = currentGain,
                state = playerState,
                player = playerModel.player,
                dragArea = dragToClose,
                motion = motion,
                onClose = { closeNowPlaying() },
                onGoToArtist = goToArtist,
                onGoToAlbum = goToAlbum,
                onDetails = { detailsOpen = true },
                onQueue = { queueOpen = true },
                onOutputSettings = { settingsOpen = "output" },
                onOutput = { outputOpen = true },
                onPlaybackSettings = { settingsOpen = "playback" },
            )
            if (queueOpen) {
                QueueSheet(
                    queue, playerState.shuffle, playerState.repeatMode, playerState.isPlaying, tracksByUri, playerModel.player,
                    onDismiss = { queueOpen = false },
                    // The sheet closes, so the result's snackbar (with View) can be seen
                    onSaveAsPlaylist = { queueOpen = false; queueToSave = it },
                )
            }
            AnimatedVisibility(
                visible = detailsOpen,
                enter = slideInHorizontally(spatial) { shift } + fadeIn(effects),
                exit = slideOutHorizontally(spatial) { shift } + fadeOut(fastEffects),
            ) {
                TrackDetailsScreen(playerModel, onBack = { detailsOpen = false })
            }
            // Under the equalizer's and the settings' pages: Playback, the equalizer and a USB device's page open over it
            AnimatedVisibility(
                visible = outputOpen,
                enter = slideInHorizontally(spatial) { shift } + fadeIn(effects),
                exit = slideOutHorizontally(spatial) { shift } + fadeOut(fastEffects),
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                        CompositionLocalProvider(LocalBottomOverlay provides 0.dp) {
                            OutputPathScreen(
                                details = currentDetails,
                                gain = currentGain,
                                onBack = { outputOpen = false },
                                onOpenDevice = { key -> deviceFromPlayer = true; settingsOpen = DEVICE_PAGE + key },
                                // Both open over this page, so Back returns to it
                                onOpenPlayback = { settingsOpen = "playback" },
                                onOpenDsd = { settingsOpen = PLAYBACK_AT_DSD },
                                onOpenEqualizer = { equalizerForDevice = false; equalizerOpen = true },
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = equalizerOpen,
                enter = slideInHorizontally(spatial) { shift } + fadeIn(effects),
                exit = slideOutHorizontally(spatial) { shift } + fadeOut(fastEffects),
            ) {
                // A Surface for the content color as well as the background; no mini player to keep clear of here
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                        CompositionLocalProvider(LocalBottomOverlay provides 0.dp) {
                            EqualizerScreen(onBack = { equalizerOpen = false }, snackbars = snackbars, messageScope = scope, topInsets = false, appliesTo = !equalizerForDevice)
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = settingsOpen != null,
                enter = slideInHorizontally(spatial) { shift } + fadeIn(effects),
                exit = slideOutHorizontally(spatial) { shift } + fadeOut(fastEffects),
            ) {
                // The page stays what it was while it slides out
                var page by remember { mutableStateOf(settingsOpen) }
                settingsOpen?.let { page = it }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                        CompositionLocalProvider(LocalBottomOverlay provides 0.dp) {
                            val shown = page
                            if (shown == "output") OutputScreen(onBack = { settingsOpen = null }, onOpenDevice = { deviceFromPlayer = false; settingsOpen = DEVICE_PAGE + it }, topInsets = false)
                            else if (shown != null && shown.startsWith(DEVICE_PAGE)) DeviceScreen(
                                shown.removePrefix(DEVICE_PAGE),
                                onBack = { leaveSettings() },
                                // The equalizer's page lies under this one; from the output page, whose Equalizer step leads there, none
                                onOpenEqualizer = if (deviceFromPlayer) null else ({ settingsOpen = null; equalizerForDevice = true; equalizerOpen = true }),
                                snackbars = snackbars,
                                messageScope = scope,
                                topInsets = false,
                            )
                            else PlaybackSettingsScreen(onBack = { settingsOpen = null }, topInsets = false, atDsd = shown == PLAYBACK_AT_DSD)
                        }
                    }
                }
            }
            // Snackbars started here (Add to playlist) would show under this overlay otherwise
            SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) { data ->
                Snackbar(data, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.padding(horizontal = 12.dp))
            }
        }
    }
    }
    PlaylistActionsHost(
        viewModel = browse,
        snackbars = snackbars,
        scope = scope,
        addRequest = addRequest,
        onAddDone = { addRequest = null },
        queueToSave = queueToSave,
        onSaveDone = { queueToSave = null },
        onOpenPlaylist = { id -> showPlaylist(id) },
    )
    }
}

/** How long a request to open now playing waits for the queue to be there. */
private const val OPEN_WAIT_MS = 5_000L

/** Before a device's key in the name of a settings page shown over now playing. */
private const val DEVICE_PAGE = "device:"

/** Settings › Playback over now playing, opened at its DSD group (the output page's DSD step). */
private const val PLAYBACK_AT_DSD = "playback:dsd"

/** The snackbar's sentence for each kind of failed track (the title in bold; NO_DECODER also names the format). */
private fun PlaybackProblem.Kind.message(): Int = when (this) {
    PlaybackProblem.Kind.NO_DECODER -> R.string.error_play_no_decoder
    PlaybackProblem.Kind.MISSING -> R.string.error_play_missing
    PlaybackProblem.Kind.NO_ACCESS -> R.string.error_play_no_access
    PlaybackProblem.Kind.DAMAGED -> R.string.error_play_damaged
    PlaybackProblem.Kind.OUTPUT -> R.string.error_play_output
    PlaybackProblem.Kind.FAILED -> R.string.error_play_failed
    PlaybackProblem.Kind.NOTHING_PLAYS -> R.string.error_play_nothing
}
