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
 * Up to Android 11 a window that gets narrower moves on the screen a moment before its new
 * picture is ready, so the island flashed shifted and cut off after every message. With this
 * the window keeps one width and only the area that takes touches follows the island.
 *
 * Android has it for its own keyboard and allows apps to call it (Google's list for Android 10
 * and 11 says "greylist"). From Android 12 on the picture and the window move together, and a
 * wide window over other apps could block their touches, so there it isn't used.
 */
internal class TouchArea private constructor(private val view: View) {
    private val area = Rect()

    /** Android has asked for the area and taken it: the window may be wider than the island. */
    var works = false
        private set

    fun set(r: Rect) {
        if (area == r) return
        area.set(r)
        // Android asks for the area again at the next layout.
        view.requestLayout()
    }

    companion object {
        /** Null: this phone can't do it (the window then follows the island's size, as before). */
        fun of(view: View): TouchArea? {
            if (Build.VERSION.SDK_INT > 30) return null
            return try {
                val listener = Class.forName("android.view.ViewTreeObserver\$OnComputeInternalInsetsListener")
                val info = Class.forName("android.view.ViewTreeObserver\$InternalInsetsInfo")
                val region = info.getField("touchableRegion")
                val mode = info.getMethod("setTouchableInsets", Int::class.javaPrimitiveType)
                val add = ViewTreeObserver::class.java.getMethod("addOnComputeInternalInsetsListener", listener)
                val t = TouchArea(view)
                val l = Proxy.newProxyInstance(listener.classLoader, arrayOf(listener)) { self, m, args ->
                    when (m.name) {
                        "onComputeInternalInsets" -> {
                            try {
                                mode.invoke(args[0], TOUCHABLE_INSETS_REGION)
                                (region.get(args[0]) as Region).set(t.area)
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

        private const val TOUCHABLE_INSETS_REGION = 3
    }
}
