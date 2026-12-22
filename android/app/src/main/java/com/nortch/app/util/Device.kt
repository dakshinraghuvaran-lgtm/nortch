package com.nortch.app.util

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** What kind of phone this is, so Nortch can go easy on older ones. */
object Device {
    /** About 3 GB of memory or less (or Android's low-memory mode): keep caches small, effects light. */
    @Volatile
    var low = false
        private set

    /** A recent phone with plenty of memory: animations run at the full 60 frames a second. */
    @Volatile
    var fast = false
        private set

    /** How often the small, always-running animations draw (music bars, lyrics, moving light), in ms. */
    val step: Long get() = if (low) 50L else if (fast) 16L else 33L

    fun init(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            low = am.isLowRamDevice || mi.totalMem < 3_600L * 1024 * 1024 || am.memoryClass <= 192
            fast = !low && Build.VERSION.SDK_INT >= 31 && mi.totalMem > 7_000L * 1024 * 1024 && Runtime.getRuntime().availableProcessors() >= 8
        } catch (_: Throwable) {
        }
    }

    /** Screenshots/tests only: draw as a lighter phone would. */
    internal fun preview(low: Boolean) {
        this.low = low
    }

    /** How many notification pictures (contact photos) stay in memory. */
    val senderPictures get() = if (low) 40 else 120
}

/**
 * Phone makers that stop background apps on their own (Xiaomi, Realme/Oppo, Vivo,
 * Samsung, OnePlus, Huawei, Tecno/Infinix…): the screen where you let Nortch keep running.
 */
object Oem {
    private val brand = Build.MANUFACTURER.lowercase()

    /** The maker's name, as people know it ("Xiaomi", "Realme"…), or "" if it needs nothing. */
    val name: String = when (brand) {
        "xiaomi", "redmi", "poco" -> "Xiaomi"
        "oppo" -> "Oppo"
        "realme" -> "Realme"
        "vivo", "iqoo" -> "Vivo"
        "huawei", "honor" -> "Huawei"
        "samsung" -> "Samsung"
        "oneplus" -> "OnePlus"
        "asus" -> "Asus"
        "tecno", "infinix", "itel" -> brand.replaceFirstChar { it.uppercase() }
        else -> ""
    }

    private val screens: List<Pair<String, String>> = when (name) {
        "Xiaomi" -> listOf("com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity")
        "Oppo", "Realme" -> listOf(
            "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
            "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
            "com.coloros.oppoguardelf" to "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity",
        )
        "Vivo" -> listOf(
            "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        )
        "Huawei" -> listOf(
            "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
        )
        "Samsung" -> listOf(
            "com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity",
            "com.samsung.android.lool" to "com.samsung.android.sm.ui.battery.BatteryActivity",
        )
        "OnePlus" -> listOf("com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity")
        "Asus" -> listOf(
            "com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity",
            "com.asus.mobilemanager" to "com.asus.mobilemanager.entry.FunctionActivity",
        )
        "Tecno", "Infinix", "Itel" -> listOf("com.transsion.phonemaster" to "com.cyin.himgr.autostart.AutoStartActivity")
        else -> emptyList()
    }

    /** This phone has its own "auto-start" / background screen. */
    val hasAutostart get() = screens.isNotEmpty()

    /** Opens the maker's auto-start screen; if it can't be found, Nortch's own app settings. */
    fun openAutostart(ctx: Context) {
        for ((pkg, cls) in screens) {
            try {
                ctx.startActivity(Intent().setClassName(pkg, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {
            }
        }
        try {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}
