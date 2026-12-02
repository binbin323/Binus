package cn.bin.busic.playback

import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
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
import cn.bin.busic.data.netease.NeteaseClient
import cn.bin.busic.model.PlaybackSettings
import java.io.IOException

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

    override fun onCreate() {
        super.onCreate()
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
        val resolvingFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            if (dataSpec.uri.scheme == "netease") {
                val songId = dataSpec.uri.lastPathSegment?.toLongOrNull()
                    ?: throw IOException("无效的网易云歌曲 ID")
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
                val finalUrl = resolvedUrl ?: throw (lastErr as? IOException ?: IOException(lastErr?.message ?: "获取网易云播放地址失败", lastErr))
                dataSpec.buildUpon()
                    .setUri(Uri.parse(finalUrl))
                    .build()
            } else {
                dataSpec
            }
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(resolvingFactory)

        val stemAudioProcessor = SpectralStemAudioProcessor()
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    // Keep enableFloatOutput = false so Media3 never skips audioProcessorChain
                    // (SpectralStemAudioProcessor) when playing 24-bit/32-bit/float Hi-Res FLAC.
                    .setEnableFloatOutput(false)
                    .setAudioProcessors(arrayOf(stemAudioProcessor))
                    .build()
            }
        }

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
        LivePlaybackConfig.attach(player)
        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            (player as? ExoPlayer)?.let { LivePlaybackConfig.detach(it) }
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
