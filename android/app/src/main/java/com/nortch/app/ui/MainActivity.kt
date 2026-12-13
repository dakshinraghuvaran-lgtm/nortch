package com.nortch.app.ui

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import com.nortch.app.media.MediaHub
import com.nortch.app.media.MusicLibrary
import com.nortch.app.ui.home.HomeScreen
import com.nortch.app.ui.home.HomeState
import com.nortch.app.ui.theme.NortchTheme
import com.nortch.app.ui.widgets.WidgetHost
import kotlinx.coroutines.flow.MutableSharedFlow

/** The home screen. */
class MainActivity : ComponentActivity() {
    private val homePresses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val state = HomeState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        WidgetHost.init(this)
        setContent {
            NortchTheme {
                HomeScreen(remember { state }, homePresses)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home pressed while already home: close what's open, or go to the first page.
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) homePresses.tryEmit(Unit)
    }

    override fun onStart() {
        super.onStart()
        WidgetHost.start()
    }

    override fun onResume() {
        super.onResume()
        MusicLibrary.load(this)
        MediaHub.listenerReady()
    }

    override fun onStop() {
        super.onStop()
        WidgetHost.stop()
        state.menu = null
        state.cancelDrag()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        WidgetHost.onResult(this, requestCode, resultCode, data)
    }
}
