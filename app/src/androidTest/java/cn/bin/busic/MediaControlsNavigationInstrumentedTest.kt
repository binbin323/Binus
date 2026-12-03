package cn.bin.busic

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.os.StrictMode
import androidx.lifecycle.ViewModelProvider
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.bin.busic.playback.BusicPlaybackService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MediaControlsNavigationInstrumentedTest {

    @Test
    fun launchActionRequestsNowPlayingAndDoesNotReplayOnRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_NOW_PLAYING)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val viewModel = ViewModelProvider(activity)[BusicViewModel::class.java]
                assertTrue(viewModel.uiState.value.isNowPlayingOpen)
                viewModel.closeNowPlaying()
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                val viewModel = ViewModelProvider(activity)[BusicViewModel::class.java]
                assertFalse(viewModel.uiState.value.isNowPlayingOpen)
            }
        }
    }

    @Test
    fun quickSettingsLauncherIntentOpensNowPlayingInTheExistingActivity() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var originalActivity: MainActivity
            lateinit var viewModel: BusicViewModel
            scenario.onActivity { activity ->
                originalActivity = activity
                viewModel = ViewModelProvider(activity)[BusicViewModel::class.java]
                assertFalse(viewModel.uiState.value.isNowPlayingOpen)
                val intent = Intent.makeMainActivity(activity.componentName)
                    .setPackage(activity.packageName)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                activity.startActivity(intent)
            }
            runBlocking {
                withTimeout(5_000) { viewModel.uiState.first { it.isNowPlayingOpen } }
            }
            scenario.onActivity { assertSame(originalActivity, it) }
        }
    }

    @Test
    fun mediaSessionActivityOpensNowPlayingWithoutSenderPrivileges() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val token = SessionToken(context, ComponentName(context, BusicPlaybackService::class.java))
        val controllerFuture = MediaController.Builder(context, token)
            .setApplicationLooper(Looper.getMainLooper())
            .buildAsync()
        val originalPolicy = StrictMode.getVmPolicy()
        val blockedLaunch = CountDownLatch(1)
        try {
            val controller = controllerFuture.get(10, TimeUnit.SECONDS)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var originalActivity: MainActivity
                lateinit var viewModel: BusicViewModel
                scenario.onActivity { activity ->
                    originalActivity = activity
                    viewModel = ViewModelProvider(activity)[BusicViewModel::class.java]
                    assertFalse(viewModel.uiState.value.isNowPlayingOpen)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                        StrictMode.setVmPolicy(
                            StrictMode.VmPolicy.Builder()
                                .detectBlockedBackgroundActivityLaunch()
                                .penaltyListener(Runnable::run) { blockedLaunch.countDown() }
                                .build()
                        )
                    }
                    val options = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_DENIED
                    )
                    checkNotNull(controller.sessionActivity).send(context, 0, null, null, null, null, options.toBundle())
                }
                runBlocking {
                    withTimeout(5_000) { viewModel.uiState.first { it.isNowPlayingOpen } }
                }
                scenario.onActivity { assertSame(originalActivity, it) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                    assertFalse("Android rejected the media session launch", blockedLaunch.await(1, TimeUnit.SECONDS))
                }
            }
        } finally {
            StrictMode.setVmPolicy(originalPolicy)
            instrumentation.runOnMainSync { MediaController.releaseFuture(controllerFuture) }
        }
    }
}
