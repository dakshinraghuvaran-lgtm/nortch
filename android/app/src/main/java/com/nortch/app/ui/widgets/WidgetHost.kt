package com.nortch.app.ui.widgets

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.nortch.app.CrashLog
import com.nortch.app.data.Prefs
import com.nortch.app.data.WidgetItem

/**
 * Real Android widgets (Google, Calendar, Spotify… whatever your apps offer),
 * hosted on Nortch's widgets page next to Nortch's own.
 */
object WidgetHost {
    private const val HOST_ID = 4207
    private const val REQ_BIND = 4301
    private const val REQ_CONFIG = 4302
    lateinit var host: AppWidgetHost
        private set
    lateinit var manager: AppWidgetManager
        private set
    private var pending: Pair<Int, ComponentName>? = null
    private var ready = false

    fun init(context: Context) {
        if (ready) return
        manager = AppWidgetManager.getInstance(context.applicationContext)
        host = AppWidgetHost(context.applicationContext, HOST_ID)
        ready = true
    }

    fun start() {
        if (!ready) return
        try {
            host.startListening()
        } catch (_: Exception) {
        }
    }

    fun stop() {
        if (!ready) return
        try {
            host.stopListening()
        } catch (_: Exception) {
        }
    }

    /** Widgets the installed apps offer, grouped by app label. */
    fun providers(context: Context): List<AppWidgetProviderInfo> = try {
        manager.installedProviders.sortedWith(compareBy({ it.loadLabel(context.packageManager).lowercase() }))
    } catch (_: Exception) {
        emptyList()
    }

    fun info(id: Int): AppWidgetProviderInfo? = try {
        manager.getAppWidgetInfo(id)
    } catch (_: Exception) {
        null
    }

    /** Starts adding [provider]: asks permission to bind if needed, then its set-up screen if it has one. */
    fun add(activity: Activity, provider: AppWidgetProviderInfo) {
        val id = host.allocateAppWidgetId()
        pending = id to provider.provider
        val ok = try {
            manager.bindAppWidgetIdIfAllowed(id, provider.provider)
        } catch (_: Exception) {
            false
        }
        if (ok) configure(activity, id) else {
            val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
            try {
                @Suppress("DEPRECATION")
                activity.startActivityForResult(i, REQ_BIND)
            } catch (e: Exception) {
                CrashLog.line("widget bind: $e")
                cancel()
            }
        }
    }

    private fun configure(activity: Activity, id: Int) {
        val info = info(id)
        if (info?.configure != null) {
            try {
                host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQ_CONFIG, null)
                return
            } catch (e: Exception) {
                CrashLog.line("widget configure: $e")
            }
        }
        finish(id)
    }

    fun onResult(activity: Activity, requestCode: Int, resultCode: Int, @Suppress("UNUSED_PARAMETER") data: Intent?) {
        val (id, _) = pending ?: return
        when (requestCode) {
            REQ_BIND -> if (resultCode == Activity.RESULT_OK) configure(activity, id) else cancel()
            REQ_CONFIG -> if (resultCode == Activity.RESULT_OK) finish(id) else cancel()
        }
    }

    private fun finish(id: Int) {
        pending = null
        val info = info(id)
        val tall = (info?.minHeight ?: 0) > 220
        Prefs.update { it.copy(widgets = it.widgets + WidgetItem("aw$id", "android", if (tall) "large" else "medium", mapOf("id" to id.toString()))) }
    }

    private fun cancel() {
        pending?.let { (id, _) ->
            try {
                host.deleteAppWidgetId(id)
            } catch (_: Exception) {
            }
        }
        pending = null
    }

    fun remove(item: WidgetItem) {
        item.opts["id"]?.toIntOrNull()?.let {
            try {
                host.deleteAppWidgetId(it)
            } catch (_: Exception) {
            }
        }
    }

    fun options(widthDp: Int, heightDp: Int) = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
    }
}
