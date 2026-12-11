package com.ninecsdev.wallpaperchanger.service

import android.content.Intent
import android.os.Bundle
import com.ninecsdev.wallpaperchanger.util.Log

/**
 * A quick action an automation app runs, over the Locale plugin contract that Tasker, MacroDroid and
 * Automate share: the app keeps the bundle our picker returns and hands it back with every fire.
 */
sealed interface AutomationAction {
    data object Next : AutomationAction

    data class Switch(val collectionId: Long, val collectionName: String) : AutomationAction

    fun toBundle(): Bundle = Bundle().apply {
        when (this@AutomationAction) {
            Next -> putString(KEY_ACTION, VALUE_NEXT)
            is Switch -> {
                putString(KEY_ACTION, VALUE_SWITCH)
                putLong(KEY_COLLECTION_ID, collectionId)
                putString(KEY_COLLECTION_NAME, collectionName)
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "com.twofortyfouram.locale.intent.action.FIRE_SETTING"
        const val EXTRA_BUNDLE = "com.twofortyfouram.locale.intent.extra.BUNDLE"
        const val EXTRA_BLURB = "com.twofortyfouram.locale.intent.extra.BLURB"

        private const val TAG = "AutomationAction"
        private const val KEY_ACTION = "com.ninecsdev.wallpaperchanger.automation.ACTION"
        private const val KEY_COLLECTION_ID = "com.ninecsdev.wallpaperchanger.automation.COLLECTION_ID"
        private const val KEY_COLLECTION_NAME = "com.ninecsdev.wallpaperchanger.automation.COLLECTION_NAME"
        private const val VALUE_NEXT = "next"
        private const val VALUE_SWITCH = "switch"

        /** Null for anything this app did not write: the entry points are exported, so any app can call them. */
        fun from(intent: Intent): AutomationAction? = try {
            val bundle = intent.getBundleExtra(EXTRA_BUNDLE)
            when (bundle?.getString(KEY_ACTION)) {
                VALUE_NEXT -> Next
                VALUE_SWITCH -> {
                    val name = bundle.getString(KEY_COLLECTION_NAME)
                    val id = bundle.getLong(KEY_COLLECTION_ID, -1L)
                    if (name != null && id >= 0) Switch(id, name) else null
                }
                else -> null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Ignored an unreadable automation bundle", e)
            null
        }
    }
}
