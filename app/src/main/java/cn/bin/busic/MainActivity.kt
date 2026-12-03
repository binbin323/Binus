package cn.bin.busic

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import cn.bin.busic.i18n.AppStrings
import cn.bin.busic.ui.screens.BusicAppRoot

class MainActivity : ComponentActivity() {

    private val viewModel: BusicViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppStrings.init(applicationContext)
        // Instant zero-delay handoff from Android 14+ system splash into Compose Scheme A animation
        splashScreen.setOnExitAnimationListener { splashView ->
            splashView.remove()
        }
        enableEdgeToEdge()
        if (savedInstanceState == null) handleLaunchIntent(intent)
        setContent {
            BusicAppRoot(viewModel = viewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunchIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        viewModel.flushPlaybackPersistence()
    }

    private fun handleLaunchIntent(intent: Intent) {
        if (intent.action == ACTION_OPEN_NOW_PLAYING || isQuickSettingsLaunch(intent)) {
            viewModel.openNowPlaying()
        }
    }

    private fun isQuickSettingsLaunch(intent: Intent): Boolean {
        // HyperOS opens the package directly from Control Center with NEW_TASK and CLEAR_TOP.
        val quickSettingsFlags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        val taskFlags = intent.flags and (quickSettingsFlags or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return intent.action == Intent.ACTION_MAIN &&
            intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
            intent.`package` == packageName &&
            taskFlags == quickSettingsFlags
    }

    companion object {
        internal const val ACTION_OPEN_NOW_PLAYING = "cn.bin.busic.action.OPEN_NOW_PLAYING"
    }
}
