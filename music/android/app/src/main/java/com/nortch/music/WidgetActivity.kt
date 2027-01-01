package com.nortch.music

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.nortch.music.ui.Look
import com.nortch.music.ui.WidgetPage

/** How the widgets look, from the pencil that's on one when it's held. */
class WidgetActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        // (It can stay as it is, too.)
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)))
        setContent { Look { WidgetPage { finish() } } }
    }
    override fun onStop() { super.onStop(); Widget.update(true) }
}
