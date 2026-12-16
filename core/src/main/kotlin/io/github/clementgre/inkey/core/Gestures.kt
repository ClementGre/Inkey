package io.github.clementgre.inkey.core

import kotlin.math.atan2
import kotlin.math.hypot

object Gestures {
    /**
     * Which of the eight directions a finger moved in, or [Dir.CENTER] if it moved less than
     * [minDistance]. Screen coordinates: y grows downwards. Each direction owns a 45° sector.
     */
    fun direction(dx: Float, dy: Float, minDistance: Float): Dir {
        if (hypot(dx, dy) < minDistance) return Dir.CENTER
        // Angle in degrees, 0 = right, counter-clockwise, with y flipped to point up.
        val deg = Math.toDegrees(atan2(-dy.toDouble(), dx.toDouble())).let { if (it < 0) it + 360 else it }
        return when (((deg + 22.5) / 45).toInt() % 8) {
            0 -> Dir.RIGHT
            1 -> Dir.TOP_RIGHT
            2 -> Dir.TOP
            3 -> Dir.TOP_LEFT
            4 -> Dir.LEFT
            5 -> Dir.BOTTOM_LEFT
            6 -> Dir.BOTTOM
            else -> Dir.BOTTOM_RIGHT
        }
    }
}

enum class ShiftState {
    OFF, ONCE, LOCKED;

    fun up(): ShiftState = when (this) {
        OFF -> ONCE
        ONCE, LOCKED -> LOCKED
    }

    fun cycle(): ShiftState = when (this) {
        OFF -> ONCE
        ONCE -> LOCKED
        LOCKED -> OFF
    }

    /** After a character is typed, a one-shot shift is used up. */
    fun afterTyping(): ShiftState = if (this == ONCE) OFF else this

    /** Applies the shift to typed text. One-shot shift capitalises the first letter only, so "qu" becomes "Qu". */
    fun apply(text: String): String = when {
        this == OFF || text in KEEP_CASE -> text
        this == ONCE -> text.replaceFirstChar { it.titlecase() }
        else -> text.uppercase()
    }

    private companion object {
        /** Symbols whose "uppercase" is another letter entirely (µ would become Greek Μ). */
        val KEEP_CASE = setOf("µ", "ß")
    }
}
