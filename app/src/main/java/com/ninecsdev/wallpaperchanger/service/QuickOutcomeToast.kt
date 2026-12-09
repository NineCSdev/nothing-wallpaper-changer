package com.ninecsdev.wallpaperchanger.service

import android.content.Context
import android.widget.Toast
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.logic.rotation.QuickOutcome
import com.ninecsdev.wallpaperchanger.model.resolveDisplayName

/** Answers a tap from a tile or a shortcut, from any thread. A change the user can already see needs no words. */
internal fun Context.toastFor(outcome: QuickOutcome, announceSwitch: Boolean = false) {
    val message = when (outcome) {
        QuickOutcome.Shown, QuickOutcome.NeedsTarget -> null
        QuickOutcome.ShownOnLock -> getString(R.string.quick_next_on_lock)
        is QuickOutcome.Switched -> {
            val name = outcome.collection.resolveDisplayName(::getString)
            when {
                !outcome.rotating -> getString(R.string.quick_switched_rotation_off, name)
                announceSwitch -> getString(R.string.quick_switched, name)
                else -> null
            }
        }
        QuickOutcome.NotRotating -> getString(R.string.quick_rotation_off)
        QuickOutcome.Busy -> getString(R.string.quick_busy)
        QuickOutcome.NothingReady -> getString(R.string.quick_nothing_ready)
        QuickOutcome.CollectionGone -> getString(R.string.quick_collection_gone)
        QuickOutcome.NothingToReturnTo -> getString(R.string.quick_nothing_to_return_to)
        is QuickOutcome.AlreadyShowing -> getString(R.string.quick_already_showing, outcome.collection.resolveDisplayName(::getString))
    } ?: return
    mainExecutor.execute { Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show() }
}
