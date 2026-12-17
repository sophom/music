package sh.hnet.music

import android.app.Application
import android.content.res.Configuration
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import org.ostrichbat2k.usbdac.UsbAudioManager
import org.ostrichbat2k.usbdac.UsbAudioManagerImpl
import sh.hnet.music.BuildConfig
import sh.hnet.music.backup.BackupManager
import sh.hnet.music.data.MusicDatabase
import sh.hnet.music.equalizer.EqualizerStore
import sh.hnet.music.library.CoverCache
import sh.hnet.music.library.LibraryRepository
import sh.hnet.music.library.LibraryScanner
import sh.hnet.music.library.PlaylistRepository
import sh.hnet.music.library.PlaylistTransfer
import sh.hnet.music.output.Outputs
import sh.hnet.music.output.UsbBridge
import sh.hnet.music.playback.BitPerfectController
import sh.hnet.music.playback.PlayerConnection
import sh.hnet.music.widget.PlaylistWidgetStore
import sh.hnet.music.widget.Widgets
import timber.log.Timber

class MusicApplication : Application() {
    /** Work that outlives a screen (scans); lives as long as the process. */
    val appScope = CoroutineScope(SupervisorJob())

    val database: MusicDatabase by lazy { MusicDatabase.get(this) }

    val scanner: LibraryScanner by lazy {
        LibraryScanner(contentResolver, database.libraryFolderDao(), database.trackDao(), appScope, getSharedPreferences("scanner", MODE_PRIVATE))
    }

    val library: LibraryRepository by lazy { LibraryRepository(database.trackDao(), scanner, preferences.skipShortSeconds, appScope) }

    val covers: CoverCache by lazy { CoverCache(this) }
    val transfer: PlaylistTransfer by lazy { PlaylistTransfer(this, playlists, database.playlistDao(), database.libraryFolderDao(), library) }
    val backup: BackupManager by lazy { BackupManager(this, getSharedPreferences("backup", MODE_PRIVATE)) }
    val equalizer: EqualizerStore by lazy { EqualizerStore(File(filesDir, "equalizer.json"), appScope) }
    val bitPerfect: BitPerfectController by lazy { BitPerfectController(this) }
    val outputs: Outputs by lazy { Outputs(this, File(filesDir, "devices.json"), appScope, preferences) }

    /** Direct USB DAC output (libusbdac): its switches follow the remembered bit-perfect ones; the manager
     * claims the DAC once playback asks for it, never at startup. Built when playback first needs it. */
    val usb: UsbAudioManager by lazy {
        UsbAudioManagerImpl(this, UsbBridge(outputs.devices, outputs.system, preferences, appScope + Dispatchers.Main)).also { it.start() }
    }
    val playlists: PlaylistRepository by lazy { PlaylistRepository(database.playlistDao(), database.trackDao(), library, scanner, appScope) { getString(R.string.label_starred_playlist) } }

    val player: PlayerConnection by lazy { PlayerConnection(this) }

    val preferences: Preferences by lazy { Preferences(this) }

    val widgets: Widgets by lazy { Widgets(this) }
    val playlistWidgets: PlaylistWidgetStore by lazy { PlaylistWidgetStore(getSharedPreferences("widgets", MODE_PRIVATE)) }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Dark theme, wallpaper colors, language: the widgets' pictures and texts are made here, so they are made again
        widgets.start(redraw = true)
    }

    override fun onCreate() {
        super.onCreate()
        // libusbdac's logs (DAC activation, format switches) reach logcat only with a tree planted
        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
        // Placed widgets are kept up to date from the start of the process, whatever started it; the player
        // itself isn't started for them
        widgets.start()
        // What earlier versions kept about the widgets' looks with a background
        appScope.launch(Dispatchers.IO) { playlistWidgets.forgetLooks() }
    }
}
