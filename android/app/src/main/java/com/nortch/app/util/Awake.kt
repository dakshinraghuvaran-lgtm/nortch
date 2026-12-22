package com.nortch.app.util

import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/**
 * Whether the screen is on. While it's off nothing in the island needs to move: its
 * animations, clocks and the beat all wait here, so music with the screen off costs
 * only the music.
 */
object Awake {
    private val state = MutableStateFlow(true)
    val on: StateFlow<Boolean> = state

    fun set(awake: Boolean) {
        state.value = awake
    }

    /** Waits (if it has to) until the screen is on. */
    suspend fun hold() {
        if (!state.value) state.first { it }
    }
}

/** How early to ask for a frame, so a slightly late timer still catches the one it's for (ms). */
private const val Early = 4L

/**
 * Redraws about every [stepMs], and lets the screen's clock rest in between. (Waiting for
 * every frame and skipping most of them keeps the phone waking 60–120 times a second for
 * nothing; this wakes it only for the frames that are drawn.)
 */
suspend fun frames(stepMs: Long, onFrame: (Long) -> Unit) {
    while (true) {
        Awake.hold()
        withFrameMillis(onFrame)
        delay((stepMs - Early).coerceAtLeast(1L))
    }
}
