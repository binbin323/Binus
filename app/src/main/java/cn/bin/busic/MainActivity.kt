package cn.bin.busic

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
        setContent {
            BusicAppRoot(viewModel = viewModel)
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.flushPlaybackPersistence()
    }
}
