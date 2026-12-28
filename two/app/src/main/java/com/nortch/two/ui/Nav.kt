package com.nortch.two.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

sealed interface View {
    data object Today : View
    data object Memories : View
    data object Notes : View
    data object Plans : View
    data class Look(val id: String) : View
    data class Add(val uris: List<Uri>) : View
    data object Draw : View
    data class Letter(val id: String) : View
    data object WriteLetter : View
    data object Answers : View
    data object Settings : View
}
val TABS = listOf(View.Today, View.Memories, View.Notes, View.Plans)

object Nav {
    val stack = mutableStateListOf<View>(View.Today)
    val now get() = stack.last()
    var sheet by mutableStateOf<(@Composable () -> Unit)?>(null)
    /** Asks for photos (the screen that can is MainActivity). */
    var photos: () -> Unit = {}
    fun go(v: View) { if (v in TABS) { stack.clear(); if (v != View.Today) stack.add(View.Today); stack.add(v) } else if (now != v) stack.add(v) }
    fun back(): Boolean { if (sheet != null) { sheet = null; return true }; if (stack.size < 2) return false; stack.removeAt(stack.lastIndex); return true }
    fun reset() { stack.clear(); stack.add(View.Today); sheet = null }
}
