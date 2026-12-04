package cn.bin.busic.playback

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import cn.bin.busic.MainActivity
import cn.bin.busic.R
import cn.bin.busic.data.BusicPersistence
import cn.bin.busic.data.netease.NeteaseClient
import cn.bin.busic.data.qqmusic.QqMusicCatalog
import cn.bin.busic.data.qqmusic.QqMusicSessionStore
import kotlinx.coroutines.runBlocking
import cn.bin.busic.i18n.AppStrings
import cn.bin.busic.model.PlaybackSettings
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

object LivePlaybackConfig {
    @Volatile
    private var currentSettings: PlaybackSettings = PlaybackSettings()

    @Volatile
    private var activePlayer: ExoPlayer? = null

    fun attach(player: ExoPlayer) {
        activePlayer = player
        applyTo(player, currentSettings)
    }

    fun detach(player: ExoPlayer) {
        if (activePlayer === player) {
            activePlayer = null
        }
    }

    fun update(settings: PlaybackSettings) {
        currentSettings = settings
        activePlayer?.let { applyTo(it, settings) }
    }

    private fun applyTo(player: ExoPlayer, settings: PlaybackSettings) {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        player.setAudioAttributes(audioAttributes, settings.handleAudioFocus)
        player.setHandleAudioBecomingNoisy(settings.pauseOnNoisy)
    }
}

@OptIn(UnstableApi::class)
class BusicPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var persistence: BusicPersistence
    private val persistExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private val playbackPersistListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (mediaItem == null || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                return
            }
            val player = mediaSession?.player ?: return
            persistPlayerPositionAsync(player, mediaItem)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) return
            val player = mediaSession?.player ?: return
            if (player.mediaItemCount > 0 && player.playbackState != Player.STATE_IDLE) {
                persistPlayerPositionAsync(player, player.currentMediaItem)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        AppStrings.init(applicationContext)
        persistence = BusicPersistence(applicationContext)
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(
                "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Safari/537.36 Chrome/91.0.4472.164 " +
                    "NeteaseMusicDesktop/3.1.29.205117"
            )
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)

        val upstreamFactory = DefaultDataSource.Factory(this, httpFactory)
        val qqMusicSession = QqMusicSessionStore(applicationContext)
        val resolvingFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            if (dataSpec.uri.scheme == "qqmusic") {
                val url = try {
                    val session = qqMusicSession.load()
                    runBlocking { QqMusicCatalog.resolveSongUrl(dataSpec.uri, session) }
                } catch (e: Exception) {
                    throw IOException(getString(R.string.qq_music_playback_failed), e)
                } ?: throw IOException(getString(R.string.qq_music_playback_failed))
                dataSpec.buildUpon().setUri(Uri.parse(url)).build()
            } else if (dataSpec.uri.scheme == "netease") {
                val songId = dataSpec.uri.lastPathSegment?.toLongOrNull()
                    ?: throw IOException(getString(R.string.error_netease_invalid_song_id))
                var lastErr: Throwable? = null
                var resolvedUrl: String? = null
                for (attempt in 0..2) {
                    try {
                        resolvedUrl = NeteaseClient.resolveSongUrlBlocking(songId)
                        break
                    } catch (t: Throwable) {
                        lastErr = t
                        if (attempt < 2) {
                            runCatching { Thread.sleep(450L * (attempt + 1)) }
                        }
                    }
                }
                val finalUrl = resolvedUrl ?: throw (
                    lastErr as? IOException ?: IOException(
                        lastErr?.message ?: getString(R.string.error_netease_url_failed),
                        lastErr
                    )
                )
                dataSpec.buildUpon()
                    .setUri(Uri.parse(finalUrl))
                    .build()
            } else {
                dataSpec
            }
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(resolvingFactory)

        val stemAudioProcessor = BreezeStemAudioProcessor(assets)
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    // Keep enableFloatOutput = false so Media3 never skips audioProcessorChain
                    // when playing 24-bit/32-bit/float Hi-Res FLAC.
                    .setEnableFloatOutput(false)
                    .setAudioProcessors(arrayOf(stemAudioProcessor))
                    .build()
            }
        }

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
        player.addListener(playbackPersistListener)
        LivePlaybackConfig.attach(player)
        val nowPlayingIntent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_NOW_PLAYING)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // Some Quick Settings players send the session activity without granting launch privileges.
        @Suppress("DEPRECATION")
        val launchOptions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
        } else {
            null
        }
        val sessionActivity = PendingIntent.getActivity(this, 0, nowPlayingIntent, PendingIntent.FLAG_IMMUTABLE, launchOptions)
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player != null && player.mediaItemCount > 0 && player.playbackState != Player.STATE_IDLE) {
            persistPlayerPositionBlocking(player, player.currentMediaItem)
        }
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            if (player.mediaItemCount > 0 && player.playbackState != Player.STATE_IDLE) {
                persistPlayerPositionBlocking(player, player.currentMediaItem)
            }
            player.removeListener(playbackPersistListener)
            (player as? ExoPlayer)?.let { LivePlaybackConfig.detach(it) }
            player.release()
            release()
        }
        mediaSession = null
        persistExecutor.shutdown()
        super.onDestroy()
    }

    private fun persistPlayerPositionAsync(player: Player, item: MediaItem?) {
        val trackId = item?.mediaId?.takeIf { it.isNotBlank() } ?: return
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val playMode = AudioTrackMediaItemCodec.derivePlayMode(player)
        val fallbackTrack = AudioTrackMediaItemCodec.fromMediaItem(item)
        runCatching {
            persistExecutor.execute {
                persistence.updateLastPlaybackPositionBlocking(
                    trackId = trackId,
                    positionMs = positionMs,
                    playMode = playMode,
                    fallbackTrack = fallbackTrack
                )
            }
        }
    }

    private fun persistPlayerPositionBlocking(player: Player, item: MediaItem?) {
        val trackId = item?.mediaId?.takeIf { it.isNotBlank() } ?: return
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val playMode = AudioTrackMediaItemCodec.derivePlayMode(player)
        val fallbackTrack = AudioTrackMediaItemCodec.fromMediaItem(item)
        persistence.updateLastPlaybackPositionBlocking(
            trackId = trackId,
            positionMs = positionMs,
            playMode = playMode,
            fallbackTrack = fallbackTrack
        )
    }
}
