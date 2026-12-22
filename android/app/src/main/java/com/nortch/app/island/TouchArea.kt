package com.nortch.app.island

import android.graphics.Rect
import android.graphics.Region
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import com.nortch.app.CrashLog
import java.lang.reflect.Proxy

/**
 * Lets a window take touches on a part of itself only; the rest goes to the app underneath.
 *
 * A window that gets narrower moves on the screen a moment before its new picture is ready, so
 * the island flashed shifted and cut off after every message. With this the window keeps one
 * width and only the area that takes touches follows the island.
 *
 * Android 13 has it for every app. Before that it's what Android's own keyboard uses, which
 * apps may call too (Google's lists for Android 10 to 12 say so); Android 12 takes the area as
 * margins instead of a region. From Android 12 on a wide window drawn "over other apps" would
 * block the touches beside the island, so there only the accessibility window does this.
 */
internal class TouchArea private constructor(private val view: View) {
    private val area = Rect()

    /** Android takes the area: the window may be wider than the island. */
    var works = false
        private set

    fun set(r: Rect) {
        if (area == r) return
        area.set(r)
        if (Build.VERSION.SDK_INT >= 33) give()
        // Android asks for the area again at the next layout.
        else view.requestLayout()
    }

    /** Android 13+: simply say it. */
    @androidx.annotation.RequiresApi(33)
    private fun give() {
        works = try {
            val root = view.rootSurfaceControl
            if (root != null) root.setTouchableRegion(Region(area))
            root != null
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        /** Null: this phone can't do it (the window then follows the island's size, as before). */
        fun of(view: View, trusted: Boolean): TouchArea? {
            if (Build.VERSION.SDK_INT > 30 && !trusted) return null
            if (Build.VERSION.SDK_INT >= 33) {
                val t = TouchArea(view)
                view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) = t.give()
                    override fun onViewDetachedFromWindow(v: View) = Unit
                })
                return t
            }
            return try {
                val listener = Class.forName("android.view.ViewTreeObserver\$OnComputeInternalInsetsListener")
                val info = Class.forName("android.view.ViewTreeObserver\$InternalInsetsInfo")
                val margins = Build.VERSION.SDK_INT >= 31
                val region = info.getField(if (margins) "contentInsets" else "touchableRegion")
                val mode = info.getMethod("setTouchableInsets", Int::class.javaPrimitiveType)
                val add = ViewTreeObserver::class.java.getMethod("addOnComputeInternalInsetsListener", listener)
                val t = TouchArea(view)
                val l = Proxy.newProxyInstance(listener.classLoader, arrayOf(listener)) { self, m, args ->
                    when (m.name) {
                        "onComputeInternalInsets" -> {
                            try {
                                if (margins) {
                                    mode.invoke(args[0], TOUCHABLE_INSETS_CONTENT)
                                    (region.get(args[0]) as Rect).set(
                                        t.area.left, t.area.top,
                                        (view.width - t.area.right).coerceAtLeast(0), (view.height - t.area.bottom).coerceAtLeast(0),
                                    )
                                } else {
                                    mode.invoke(args[0], TOUCHABLE_INSETS_REGION)
                                    (region.get(args[0]) as Region).set(t.area)
                                }
                                t.works = true
                            } catch (_: Exception) {
                                t.works = false
                            }
                            null
                        }
                        "equals" -> self === args?.get(0)
                        "hashCode" -> System.identityHashCode(self)
                        "toString" -> "TouchArea"
                        else -> null
                    }
                }
                // (The observer that counts is the window's own, there once the view is attached.)
                if (view.isAttachedToWindow) add.invoke(view.viewTreeObserver, l)
                else view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        try {
                            add.invoke(v.viewTreeObserver, l)
                        } catch (_: Exception) {
                        }
                    }

                    override fun onViewDetachedFromWindow(v: View) {}
                })
                t
            } catch (e: Throwable) {
                CrashLog.line("touch area: $e")
                null
            }
        }

        private const val TOUCHABLE_INSETS_CONTENT = 1
        private const val TOUCHABLE_INSETS_REGION = 3
    }
}
