package com.ninecsdev.wallpaperchanger.service

import androidx.activity.ComponentActivity
import android.os.Bundle
import com.ninecsdev.wallpaperchanger.di.ApplicationScope
import com.ninecsdev.wallpaperchanger.logic.rotation.QuickActions
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The launcher shortcuts' target: does the action and finishes without drawing. Its own empty task
 * affinity keeps the launcher's task-clearing flags away from the app's task.
 */
@AndroidEntryPoint
class ShortcutActivity : ComponentActivity() {

    companion object {
        const val ACTION_NEXT_WALLPAPER = "com.ninecsdev.wallpaperchanger.action.NEXT_WALLPAPER"
        const val ACTION_SWITCH_COLLECTION = "com.ninecsdev.wallpaperchanger.action.SWITCH_COLLECTION"
        const val EXTRA_COLLECTION_ID = "collection_id"
    }

    @Inject lateinit var quickActions: QuickActions
    @Inject lateinit var shortcutPublisher: ShortcutPublisher
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // A recreation is not a second tap
        if (savedInstanceState == null) {
            val collectionId = intent.getLongExtra(EXTRA_COLLECTION_ID, -1L)

            when (intent.action) {
                ACTION_NEXT_WALLPAPER -> {
                    shortcutPublisher.reportUsed(null)
                    appScope.launch { applicationContext.toastFor(quickActions.next()) }
                }
                ACTION_SWITCH_COLLECTION -> if (collectionId >= 0) {
                    shortcutPublisher.reportUsed(collectionId)
                    appScope.launch { applicationContext.toastFor(quickActions.switchTo(collectionId), announceSwitch = true) }
                }
            }
        }
        finish()
    }
}
