package com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components

import androidx.compose.runtime.mutableStateListOf
import com.ninecsdev.wallpaperchanger.model.EditParams

/**
 * Undo stack for one editor session. Entries are whole [EditParams] snapshots, so an input that
 * moves several values at once (a pinch, a double tap, fit height) undoes as one step.
 *
 * Callers [commit] when an input ends; the last entry is where [undo] returns to.
 */
internal class EditHistory(start: EditParams) {
    private val states = mutableStateListOf(start)

    fun reset(start: EditParams) {
        states.clear()
        states += start
    }

    fun commit(current: EditParams) {
        if (!states.last().matches(current)) states += current
    }

    fun isChangedFromStart(current: EditParams): Boolean = !states.first().matches(current)

    fun canUndo(current: EditParams): Boolean = states.size > 1 || !states.last().matches(current)

    /** Reverts a change not yet committed, otherwise steps back one commit. */
    fun undo(current: EditParams): EditParams {
        if (states.size > 1 && states.last().matches(current)) states.removeAt(states.lastIndex)
        return states.last()
    }

    private fun EditParams.matches(other: EditParams) = matchesEditParams(this, other.zoom, other.offsetX, other.offsetY)
}
