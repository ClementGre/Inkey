package io.github.clementgre.inkey.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

object Gestures {
    /**
     * Which direction a finger moved in, or [Dir.CENTER] if it moved less than [minDistance].
     * Screen coordinates: y grows downwards.
     *
     * With [diagonals], straight directions own 60° each and diagonals only 30°, so a sloppy
     * straight swipe still reads as straight. Without, every swipe snaps to one of four directions.
     */
    fun direction(dx: Float, dy: Float, minDistance: Float, diagonals: Boolean = true): Dir {
        if (hypot(dx, dy) < minDistance) return Dir.CENTER
        // Angle in degrees, 0 = right, counter-clockwise, with y flipped to point up.
        val deg = Math.toDegrees(atan2(-dy.toDouble(), dx.toDouble())).let { if (it < 0) it + 360 else it }
        val straight = ((deg + 45) / 90).toInt() % 4 // 0 right, 1 top, 2 left, 3 bottom
        val offAxis = abs(deg - straight * 90.0).let { if (it > 180) 360 - it else it }
        if (!diagonals || offAxis <= STRAIGHT_HALF_ANGLE) {
            return when (straight) {
                0 -> Dir.RIGHT
                1 -> Dir.TOP
                2 -> Dir.LEFT
                else -> Dir.BOTTOM
            }
        }
        return when ((deg / 90).toInt() % 4) {
            0 -> Dir.TOP_RIGHT
            1 -> Dir.TOP_LEFT
            2 -> Dir.BOTTOM_LEFT
            else -> Dir.BOTTOM_RIGHT
        }
    }

    /** Half of a straight direction's sector: 30° on each side of the axis. */
    const val STRAIGHT_HALF_ANGLE = 30.0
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
