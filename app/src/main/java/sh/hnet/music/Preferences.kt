package sh.hnet.music

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import sh.hnet.music.backup.BackupSettings
import sh.hnet.music.library.AlbumSort
import sh.hnet.music.library.GenreSort
import sh.hnet.music.library.PlaylistFormat
import sh.hnet.music.library.PlaylistSort
import sh.hnet.music.library.TrackSort
import org.ostrichbat2k.usbdac.UsbDacPreferences
import sh.hnet.music.playback.GainSettings
import sh.hnet.music.playback.ReplayGainMode
import sh.hnet.music.ui.library.LibraryView

private val Context.settings by preferencesDataStore("settings")

private const val LAST_USED = "LAST_USED"

/** Skip short files: Off, 10, 30 or 60 s. */
val SKIP_SHORT_CHOICES = listOf(0, 10, 30, 60)

/** DSD is played as PCM at 88.2 or 176.4 kHz (streams based on 48 kHz get 96 or 192 kHz). */
val DSD_PCM_RATES = listOf(88_200, 176_400)

/** Choices the user made in the UI that outlive the process (app-private, not backed up). */
class Preferences(private val context: Context) {
    private val albumSortKey = stringPreferencesKey("album_sort")

    val albumSort: Flow<AlbumSort> = context.settings.data.map { prefs ->
        prefs[albumSortKey]?.let { name -> AlbumSort.entries.firstOrNull { it.name == name } } ?: AlbumSort.ALBUM_ARTIST
    }

    suspend fun setAlbumSort(sort: AlbumSort) {
        context.settings.edit { it[albumSortKey] = sort.name }
    }

    private val trackSortKey = stringPreferencesKey("track_sort")

    val trackSort: Flow<TrackSort> = context.settings.data.map { prefs ->
        prefs[trackSortKey]?.let { name -> TrackSort.entries.firstOrNull { it.name == name } } ?: TrackSort.TITLE
    }

    suspend fun setTrackSort(sort: TrackSort) {
        context.settings.edit { it[trackSortKey] = sort.name }
    }

    private val playlistSortKey = stringPreferencesKey("playlist_sort")

    val playlistSort: Flow<PlaylistSort> = context.settings.data.map { prefs ->
        prefs[playlistSortKey]?.let { name -> PlaylistSort.entries.firstOrNull { it.name == name } } ?: PlaylistSort.RECENTLY_CHANGED
    }

    suspend fun setPlaylistSort(sort: PlaylistSort) = context.settings.edit { it[playlistSortKey] = sort.name }

    private val genreSortKey = stringPreferencesKey("genre_sort")

    val genreSort: Flow<GenreSort> = context.settings.data.map { prefs ->
        prefs[genreSortKey]?.let { name -> GenreSort.entries.firstOrNull { it.name == name } } ?: GenreSort.NAME
    }

    suspend fun setGenreSort(sort: GenreSort) = context.settings.edit { it[genreSortKey] = sort.name }

    private val exportFormatKey = stringPreferencesKey("playlist_export_format")

    /** The last format chosen in the export dialog (§10). */
    val exportFormat: Flow<PlaylistFormat> = context.settings.data.map { prefs ->
        prefs[exportFormatKey]?.let { name -> PlaylistFormat.entries.firstOrNull { it.name == name } } ?: PlaylistFormat.M3U8
    }

    suspend fun setExportFormat(format: PlaylistFormat) = context.settings.edit { it[exportFormatKey] = format.name }

    /**
     * Restore defaults (Settings › Reset): every setting of this store back to its default. Nothing
     * else lives here (What's new keeps its own preferences, playlists the database) but the last
     * used Library view, which is a memory, not a setting, and stays.
     */
    suspend fun restoreDefaults() = context.settings.edit { prefs ->
        val lastView = prefs[lastViewKey]
        prefs.clear()
        lastView?.let { prefs[lastViewKey] = it }
    }

    /** The settings a backup carries (SPEC-settings-v2 §7.2): everything in this store but the last used view. */
    suspend fun backupSettings(): BackupSettings {
        val prefs = context.settings.data.first()
        return BackupSettings(
            sorts = BackupSettings.Sorts(albums = prefs[albumSortKey], tracks = prefs[trackSortKey], playlists = prefs[playlistSortKey], genres = prefs[genreSortKey]),
            libraryViews = BackupSettings.LibraryViews(
                order = prefs[viewOrderKey]?.let { LibraryView.order(it).map(LibraryView::name) }.orEmpty(),
                opensOn = prefs[startViewKey],
                hidden = LibraryView.hidden(prefs[hiddenViewsKey]).map(LibraryView::name),
            ),
            playback = BackupSettings.Playback(
                replayGain = prefs[gainModeKey],
                preampDb = prefs[preampKey],
                preventClipping = prefs[preventClippingKey],
                dsdPcmRate = prefs[dsdPcmRateKey],
                dsdBoost = prefs[dsdBoostKey],
                countPlays = prefs[countPlaysKey],
            ),
            exportFormat = prefs[exportFormatKey],
            skipShorterThanSeconds = prefs[skipShortKey] ?: 0,
            artistsWithAlbumsOnly = prefs[artistsWithAlbumsKey],
        )
    }

    /**
     * Restore from backup: the backup's settings replace these; what it lacks or doesn't know (a
     * name from a later version) goes back to the default, as the readers above treat it.
     */
    suspend fun restoreSettings(backup: BackupSettings) = context.settings.edit { prefs ->
        val lastView = prefs[lastViewKey]
        prefs.clear()
        lastView?.let { prefs[lastViewKey] = it }
        backup.sorts.albums?.let { prefs[albumSortKey] = it }
        backup.sorts.tracks?.let { prefs[trackSortKey] = it }
        backup.sorts.playlists?.let { prefs[playlistSortKey] = it }
        backup.sorts.genres?.let { prefs[genreSortKey] = it }
        if (backup.libraryViews.order.isNotEmpty()) prefs[viewOrderKey] = backup.libraryViews.order.joinToString(",")
        backup.libraryViews.opensOn?.let { prefs[startViewKey] = it }
        if (backup.libraryViews.hidden.isNotEmpty()) prefs[hiddenViewsKey] = backup.libraryViews.hidden.joinToString(",")
        // As a start view hidden in Settings: Last used, for good
        if (startViewOf(prefs[startViewKey]) in LibraryView.hidden(prefs[hiddenViewsKey])) prefs[startViewKey] = LAST_USED
        backup.playback.replayGain?.let { prefs[gainModeKey] = it }
        backup.playback.preampDb?.let { prefs[preampKey] = it }
        backup.playback.preventClipping?.let { prefs[preventClippingKey] = it }
        backup.playback.dsdBoost?.let { prefs[dsdBoostKey] = it }
        backup.playback.countPlays?.let { prefs[countPlaysKey] = it }
        backup.playback.dsdPcmRate?.takeIf { it in DSD_PCM_RATES }?.let { prefs[dsdPcmRateKey] = it }
        backup.exportFormat?.let { prefs[exportFormatKey] = it }
        backup.artistsWithAlbumsOnly?.let { prefs[artistsWithAlbumsKey] = it }
        backup.skipShorterThanSeconds.takeIf { it in SKIP_SHORT_CHOICES && it != 0 }?.let { prefs[skipShortKey] = it }
    }

    /** Whether any setting was ever stored (the first run has none). */
    suspend fun hasAnySetting(): Boolean = context.settings.data.first().asMap().keys.any { it != lastViewKey }

    private val artistsWithAlbumsKey = booleanPreferencesKey("artists_with_albums_only")

    /** The Artists view lists only artists with an album of their own (owner's decision); on by default. */
    val artistsWithAlbumsOnly: Flow<Boolean> = context.settings.data.map { it[artistsWithAlbumsKey] ?: true }

    suspend fun setArtistsWithAlbumsOnly(on: Boolean) = context.settings.edit { it[artistsWithAlbumsKey] = on }

    private val skipShortKey = intPreferencesKey("skip_short_seconds")

    /** Files shorter than this many seconds stay out of the library (SPEC-settings-v2 §5.2); 0 = off, the default. */
    val skipShortSeconds: Flow<Int> = context.settings.data.map { prefs -> prefs[skipShortKey]?.takeIf { it in SKIP_SHORT_CHOICES } ?: 0 }

    suspend fun setSkipShortSeconds(seconds: Int) = context.settings.edit { it[skipShortKey] = seconds }

    private val viewOrderKey = stringPreferencesKey("library_view_order")
    private val startViewKey = stringPreferencesKey("library_start_view")
    private val lastViewKey = stringPreferencesKey("library_last_view")
    private val hiddenViewsKey = stringPreferencesKey("library_hidden_views")

    /** The order of the Library's views (SPEC-settings-v2 §4.1). */
    val viewOrder: Flow<List<LibraryView>> = context.settings.data.map { LibraryView.order(it[viewOrderKey]) }

    /** The views the user hid from the Library (GH #11, Settings › Library views); none by default. */
    val hiddenViews: Flow<Set<LibraryView>> = context.settings.data.map { LibraryView.hidden(it[hiddenViewsKey]) }

    /**
     * The order and the hidden views in one write (a drop on Settings › Library views). A start view that gets
     * hidden – Albums by default – goes back to Last used (owner's decision).
     */
    suspend fun setViewLayout(order: List<LibraryView>, hidden: Set<LibraryView>) = context.settings.edit { prefs ->
        prefs[viewOrderKey] = LibraryView.save(order)
        if (hidden.isEmpty()) prefs.remove(hiddenViewsKey) else prefs[hiddenViewsKey] = LibraryView.save(hidden.toList())
        if (startViewOf(prefs[startViewKey]) in hidden) prefs[startViewKey] = LAST_USED
    }

    /** The view the Library opens on: one of the five, or null for Last used (§4.2); Albums by default; a hidden one reads as Last used. */
    val startView: Flow<LibraryView?> = context.settings.data.map { prefs ->
        startViewOf(prefs[startViewKey])?.takeIf { it !in LibraryView.hidden(prefs[hiddenViewsKey]) }
    }

    private fun startViewOf(name: String?): LibraryView? = when (name) {
        null -> LibraryView.ALBUMS
        LAST_USED -> null
        else -> LibraryView.entries.firstOrNull { it.name == name } ?: LibraryView.ALBUMS
    }

    suspend fun setStartView(view: LibraryView?) = context.settings.edit { it[startViewKey] = view?.name ?: LAST_USED }

    /** The view the Library showed last, for Last used. */
    val lastView: Flow<LibraryView?> = context.settings.data.map { prefs -> prefs[lastViewKey]?.let { name -> LibraryView.entries.firstOrNull { it.name == name } } }

    suspend fun setLastView(view: LibraryView) = context.settings.edit { it[lastViewKey] = view.name }

    private val gainModeKey = stringPreferencesKey("replaygain_mode")
    private val preampKey = floatPreferencesKey("replaygain_preamp_db")
    private val preventClippingKey = booleanPreferencesKey("replaygain_prevent_clipping")

    val gain: Flow<GainSettings> = context.settings.data.map { prefs ->
        GainSettings(
            mode = prefs[gainModeKey]?.let { name -> ReplayGainMode.entries.firstOrNull { it.name == name } } ?: ReplayGainMode.OFF,
            preampDb = prefs[preampKey] ?: -6f,
            preventClipping = prefs[preventClippingKey] ?: true,
        )
    }

    suspend fun setGainMode(mode: ReplayGainMode) = context.settings.edit { it[gainModeKey] = mode.name }

    suspend fun setPreamp(db: Float) = context.settings.edit { it[preampKey] = db }

    suspend fun setPreventClipping(on: Boolean) = context.settings.edit { it[preventClippingKey] = on }

    private val bitPerfectKey = booleanPreferencesKey("bit_perfect_output")

    /**
     * The one bit-perfect switch there was before the setting became each USB device's own (SPEC-output §10).
     * Kept until a USB device is connected to hand it to (Outputs); set again by a backup from such a version.
     */
    val legacyBitPerfect: Flow<Boolean> = context.settings.data.map { prefs -> prefs[bitPerfectKey] ?: false }

    suspend fun setLegacyBitPerfect(on: Boolean) = context.settings.edit { it[bitPerfectKey] = on }

    suspend fun clearLegacyBitPerfect() = context.settings.edit { it.remove(bitPerfectKey) }

    private val dsdPcmRateKey = intPreferencesKey("dsd_pcm_rate")

    /** The PCM rate DSD is converted to for playback: one of [DSD_PCM_RATES], the first by default. */
    val dsdPcmRate: Flow<Int> = context.settings.data.map { prefs -> prefs[dsdPcmRateKey]?.takeIf { it in DSD_PCM_RATES } ?: DSD_PCM_RATES.first() }

    suspend fun setDsdPcmRate(rate: Int) = context.settings.edit { it[dsdPcmRateKey] = rate }

    private val dsdBoostKey = booleanPreferencesKey("dsd_boost")

    /** DSD converted to PCM gets +6 dB, to play as loud as PCM; on by default. */
    val dsdBoost: Flow<Boolean> = context.settings.data.map { prefs -> prefs[dsdBoostKey] ?: true }

    suspend fun setDsdBoost(on: Boolean) = context.settings.edit { it[dsdBoostKey] = on }

    private val countPlaysKey = booleanPreferencesKey("count_plays")

    /** Whether listens are counted (on by default); off leaves the counts as they are. */
    val countPlays: Flow<Boolean> = context.settings.data.map { prefs -> prefs[countPlaysKey] ?: true }

    suspend fun setCountPlays(on: Boolean) = context.settings.edit { it[countPlaysKey] = on }

    private val usbVolumeDbKey = intPreferencesKey("usb_volume_db")

    /**
     * The last USB DAC hardware volume (dB*256) the user set, or null if never set. Read/written by
     * [sh.hnet.music.output.UsbBridge] (libusbdac's `UsbDacPreferences.volumeDb`) so the chosen level
     * survives an app restart instead of resetting to a default. Deliberately not part of
     * [backupSettings]: it's per-device hardware state, not a portable setting.
     */
    suspend fun getUsbVolumeDb(): Int? = context.settings.data.first()[usbVolumeDbKey]

    suspend fun setUsbVolumeDb(db: Int?) = context.settings.edit { prefs ->
        if (db == null) prefs.remove(usbVolumeDbKey) else prefs[usbVolumeDbKey] = db
    }

    private val usbMaxVolumePercentKey = intPreferencesKey("usb_max_volume_percent")

    /**
     * The highest volume a USB DAC's own control can be set to, as a percent of the media
     * volume curve's range. Conservative by default (libusbdac's safety cap); raising it lets
     * the hardware volume go higher on the next volume change.
     */
    val usbMaxVolumePercent: Flow<Int> = context.settings.data.map { prefs ->
        prefs[usbMaxVolumePercentKey]?.coerceIn(1, 100) ?: UsbDacPreferences.DEFAULT_MAX_VOLUME_PERCENT
    }

    suspend fun setUsbMaxVolumePercent(percent: Int) = context.settings.edit {
        it[usbMaxVolumePercentKey] = percent.coerceIn(1, 100)
    }
}
