package com.ninecsdev.wallpaperchanger.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ninecsdev.wallpaperchanger.di.ApplicationScope
import com.ninecsdev.wallpaperchanger.logic.rotation.QuickActions
import com.ninecsdev.wallpaperchanger.logic.rotation.QuickOutcome
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Runs an [AutomationAction] when an automation app fires it. Speaks only when something went wrong. */
@AndroidEntryPoint
class AutomationReceiver : BroadcastReceiver() {

    @Inject lateinit var quickActions: QuickActions
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AutomationAction.ACTION_FIRE) return
        val action = AutomationAction.from(intent) ?: return

        val pendingResult = goAsync()
        appScope.launch {
            try {
                val outcome = when (action) {
                    AutomationAction.Next -> quickActions.next()
                    is AutomationAction.Switch -> quickActions.switchTo(action.collectionId, action.collectionName)
                }
                if (outcome != QuickOutcome.ShownOnLock) context.applicationContext.toastFor(outcome)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
