package cn.bin.busic.data.qqmusic

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.StringRes
import cn.bin.busic.R
import cn.bin.busic.data.deleteSavedQrQuietly
import cn.bin.busic.data.saveLoginQrToGallery
import cn.bin.busic.executeWithRetry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal enum class QqMusicQrStatus(@StringRes val message: Int) {
    LOADING(R.string.qq_music_qr_loading),
    WAITING(R.string.qq_music_qr_waiting),
    SCANNED(R.string.qq_music_qr_scanned),
    EXPIRED(R.string.qq_music_qr_expired),
    CANCELED(R.string.qq_music_qr_canceled),
    SAVING(R.string.qq_music_saving_session),
    FAILED(R.string.qq_music_qr_check_failed)
}

internal data class QqMusicQrUiState(
    val method: QqMusicLoginMethod,
    val status: QqMusicQrStatus = QqMusicQrStatus.LOADING,
    val image: Bitmap? = null,
    val openingApp: Boolean = false,
    @StringRes val appMessage: Int? = null,
    @StringRes val error: Int? = null
) {
    val canOpenApp: Boolean
        get() = image != null && (status == QqMusicQrStatus.WAITING || status == QqMusicQrStatus.SCANNED)
}

internal data class QqMusicUiState(
    val isOpen: Boolean = false,
    val isRestoring: Boolean = true,
    val isSigningOut: Boolean = false,
    val signOutFailed: Boolean = false,
    val account: QqMusicAccount? = null,
    val qr: QqMusicQrUiState? = null
)

internal class QqMusicLogin(private val context: Context, private val scope: CoroutineScope) {
    private val store = QqMusicSessionStore(context)
    private val mutableState = MutableStateFlow(QqMusicUiState())
    val state = mutableState.asStateFlow()

    private class Attempt {
        val resumeChecks = Channel<Unit>(Channel.CONFLATED)
        var savedImage: Uri? = null
    }

    private var attempt: Attempt? = null
    private var pollJob: Job? = null

    init {
        scope.launch {
            val account = withContext(Dispatchers.IO) { runCatching { store.load()?.account }.getOrNull() }
            mutableState.update { it.copy(isRestoring = false, account = account) }
            if (mutableState.value.isOpen && account == null) selectMethod(QqMusicLoginMethod.QQ)
        }
    }

    fun open() {
        val current = mutableState.value
        if (current.isOpen) return
        mutableState.update { it.copy(isOpen = true, signOutFailed = false) }
        if (!current.isRestoring && current.account == null) selectMethod(QqMusicLoginMethod.QQ)
    }

    fun dismiss() {
        val current = mutableState.value
        if (current.isSigningOut || current.qr?.status == QqMusicQrStatus.SAVING) return
        attempt = null
        pollJob?.cancel()
        mutableState.update { it.copy(isOpen = false, qr = null) }
    }

    fun selectMethod(method: QqMusicLoginMethod) {
        val current = mutableState.value
        if (!current.isOpen || current.isRestoring || current.account != null ||
            current.qr?.status == QqMusicQrStatus.SAVING
        ) return
        pollJob?.cancel()
        val nextAttempt = Attempt()
        attempt = nextAttempt
        mutableState.update { it.copy(qr = QqMusicQrUiState(method)) }
        pollJob = scope.launch { poll(method, nextAttempt) }
    }

    fun checkOnResume() {
        attempt?.resumeChecks?.trySend(Unit)
    }

    fun expire(accountId: String) {
        if (mutableState.value.account?.id != accountId || mutableState.value.isSigningOut) return
        mutableState.update { it.copy(account = null, isOpen = false) }
        open()
    }

    fun saveAndOpenApp() {
        val currentAttempt = attempt ?: return
        val qr = mutableState.value.qr ?: return
        val image = qr.image ?: return
        if (!qr.canOpenApp || qr.openingApp) return
        updateQr { it.copy(openingApp = true, appMessage = null) }
        scope.launch {
            var unclaimedImage: Uri? = null
            try {
                withContext(Dispatchers.IO) {
                    unclaimedImage = saveLoginQrToGallery(context, image, "busic_qq_music_qr")
                }
                if (attempt !== currentAttempt || mutableState.value.qr?.canOpenApp != true) return@launch
                val saved = unclaimedImage
                val previous = currentAttempt.savedImage
                val message = if (saved == null) {
                    R.string.qq_music_qr_save_failed
                } else {
                    currentAttempt.savedImage = saved
                    unclaimedImage = previous
                    val launched = runCatching {
                        val intent = context.packageManager.getLaunchIntentForPackage(qr.method.packageName)
                            ?: return@runCatching false
                        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        true
                    }.getOrDefault(false)
                    if (launched) R.string.qq_music_qr_saved_opened else R.string.qq_music_qr_saved_no_app
                }
                updateQr { it.copy(openingApp = false, appMessage = message) }
            } finally {
                deleteImage(unclaimedImage)
            }
        }
    }

    fun signOut() {
        val current = mutableState.value
        if (!current.isOpen || current.account == null || current.isSigningOut) return
        mutableState.update { it.copy(isSigningOut = true, signOutFailed = false) }
        scope.launch {
            val cleared = withContext(Dispatchers.IO) { runCatching { store.clear() }.isSuccess }
            mutableState.update {
                if (cleared) it.copy(isSigningOut = false, account = null, isOpen = false)
                else it.copy(isSigningOut = false, signOutFailed = true)
            }
        }
    }

    private suspend fun poll(method: QqMusicLoginMethod, currentAttempt: Attempt) {
        var error = R.string.qq_music_qr_create_failed
        try {
            val code = executeWithRetry { QqMusicClient.createQr(method) }
            val image = withContext(Dispatchers.Default) { prepareQrImage(code.image) }
            updateQr { it.copy(image = image, status = QqMusicQrStatus.WAITING) }
            error = R.string.qq_music_qr_check_failed
            val deadline = SystemClock.elapsedRealtime() + QR_TIMEOUT_MS
            while (SystemClock.elapsedRealtime() < deadline) {
                withTimeoutOrNull(1_500) { currentAttempt.resumeChecks.receive() }
                when (val result = QqMusicClient.checkQr(code)) {
                    QqMusicQrCheck.Waiting -> Unit
                    QqMusicQrCheck.Scanned -> updateQr {
                        if (it.status == QqMusicQrStatus.SCANNED) it
                        else it.copy(status = QqMusicQrStatus.SCANNED, appMessage = null)
                    }
                    QqMusicQrCheck.Expired -> {
                        finishQr(QqMusicQrStatus.EXPIRED)
                        return
                    }
                    QqMusicQrCheck.Canceled -> {
                        finishQr(QqMusicQrStatus.CANCELED)
                        return
                    }
                    is QqMusicQrCheck.Confirmed -> {
                        finishQr(QqMusicQrStatus.SAVING)
                        error = R.string.qq_music_session_save_failed
                        withContext(Dispatchers.IO) { store.save(result.session) }
                        mutableState.update { it.copy(account = result.session.account, isOpen = false, qr = null) }
                        return
                    }
                }
            }
            finishQr(QqMusicQrStatus.EXPIRED)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            finishQr(QqMusicQrStatus.FAILED, error)
        } finally {
            deleteImage(currentAttempt.savedImage)
            if (attempt === currentAttempt) attempt = null
        }
    }

    private fun finishQr(status: QqMusicQrStatus, @StringRes error: Int? = null) {
        updateQr { it.copy(status = status, image = null, openingApp = false, appMessage = null, error = error) }
    }

    private fun updateQr(update: (QqMusicQrUiState) -> QqMusicQrUiState) {
        mutableState.update { it.copy(qr = it.qr?.let(update)) }
    }

    private suspend fun deleteImage(uri: Uri?) {
        if (uri != null) withContext(NonCancellable + Dispatchers.IO) { deleteSavedQrQuietly(context, uri) }
    }

    private fun prepareQrImage(bytes: ByteArray): Bitmap {
        val source = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        try {
            val image = Bitmap.createBitmap(768, 768, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(image)
            canvas.drawColor(Color.WHITE)
            val longestSide = maxOf(source.width, source.height)
            val scale = (640 / longestSide).coerceAtLeast(1)
            val width = if (longestSide <= 640) source.width * scale else source.width * 640 / longestSide
            val height = if (longestSide <= 640) source.height * scale else source.height * 640 / longestSide
            val left = (image.width - width) / 2
            val top = (image.height - height) / 2
            canvas.drawBitmap(source, null, Rect(left, top, left + width, top + height), null)
            return image
        } finally {
            source.recycle()
        }
    }

    private companion object {
        const val QR_TIMEOUT_MS = 5 * 60 * 1000L
    }
}
