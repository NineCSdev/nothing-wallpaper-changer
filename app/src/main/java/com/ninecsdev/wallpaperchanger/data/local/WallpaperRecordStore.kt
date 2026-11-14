package com.ninecsdev.wallpaperchanger.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperScreen
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val KEY_ATMOSPHERE_LIVE_WALLPAPER_ID = longPreferencesKey("atmosphere_live_wallpaper_id")
private val KEY_ATMOSPHERE_RENDER_KEY = stringPreferencesKey("atmosphere_render_key")

/** The lock screen keeps the names the record had when it described a single wallpaper. */
private class ScreenKeys(prefix: String) {
    val applied = longPreferencesKey("${prefix}applied_wallpaper_id")
    val appliedRenderKey = stringPreferencesKey("${prefix}applied_render_key")
    val appliedPlatformId = intPreferencesKey("${prefix}applied_platform_id")
    val bufferedWallpaper = longPreferencesKey("${prefix}buffered_wallpaper_id")
    val bufferedCollection = longPreferencesKey("${prefix}buffered_collection_id")
    val bufferedRenderKey = stringPreferencesKey("${prefix}buffered_render_key")
}

private val SCREEN_KEYS = mapOf(
    WallpaperScreen.LOCK to ScreenKeys(""),
    WallpaperScreen.HOME to ScreenKeys("home_")
)

/** What one screen shows and what is queued for it. */
data class ScreenRecord(
    /** The membership whose image is on this screen as the static wallpaper. */
    val appliedWallpaperId: Long? = null,
    /** The render inputs of the buffer that was applied; null when the image did not come from one. */
    val appliedRenderKey: String? = null,
    /** The system's id for the wallpaper our write left on this screen, which any later write by anyone changes. */
    val appliedPlatformId: Int? = null,
    /** The membership prepared and waiting to be applied next. */
    val bufferedWallpaperId: Long? = null,
    /** The collection [bufferedWallpaperId] was drawn from (to spot a stale buffer). */
    val bufferedCollectionId: Long? = null,
    /** The render inputs the static buffer was produced from; null for a staged atmosphere delivery. */
    val bufferedRenderKey: String? = null
)

/**
 * What is on screen and what is queued. All fields are null on a fresh install. A rotation that writes
 * both screens queues on [lock], which is also where the atmosphere engine's rotation queues.
 */
data class WallpaperRecord(
    val lock: ScreenRecord = ScreenRecord(),
    val home: ScreenRecord = ScreenRecord(),
    /** The membership whose image the atmosphere engine is animating. */
    val liveAtmosphereWallpaperId: Long? = null,
    /** The render inputs [liveAtmosphereWallpaperId] was produced from (for a reconcile to compare). */
    val atmosphereRenderKey: String? = null
) {
    fun of(screen: WallpaperScreen): ScreenRecord = if (screen == WallpaperScreen.LOCK) lock else home

    /** The static wallpaper a single-screen [destination] rotates; the other screen's if this one has none on record. */
    fun appliedFor(destination: WallpaperDestination): Long? =
        if (destination == WallpaperDestination.HOME) home.appliedWallpaperId ?: lock.appliedWallpaperId
        else lock.appliedWallpaperId ?: home.appliedWallpaperId
}

/** Persists the [WallpaperRecord]. Reads are whole-record only; writes are per-concern. */
@Singleton
class WallpaperRecordStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val dataStore: DataStore<Preferences> = context.appPreferences

    val record: Flow<WallpaperRecord> = dataStore.safeData()
        .map { prefs ->
            WallpaperRecord(
                lock = prefs.screenRecord(WallpaperScreen.LOCK),
                home = prefs.screenRecord(WallpaperScreen.HOME),
                liveAtmosphereWallpaperId = prefs[KEY_ATMOSPHERE_LIVE_WALLPAPER_ID],
                atmosphereRenderKey = prefs[KEY_ATMOSPHERE_RENDER_KEY]
            )
        }
        .distinctUntilChanged()

    suspend fun snapshot(): WallpaperRecord = record.first()

    /** Written together so the buffer and the collection it came from cannot diverge. */
    suspend fun setBufferedWallpaper(screen: WallpaperScreen, wallpaperId: Long?, collectionId: Long?, renderKey: String? = null) {
        val keys = SCREEN_KEYS.getValue(screen)
        dataStore.edit { prefs ->
            prefs.setOrClear(keys.bufferedWallpaper, wallpaperId)
            prefs.setOrClear(keys.bufferedCollection, collectionId)
            prefs.setOrClear(keys.bufferedRenderKey, renderKey)
        }
    }

    suspend fun setLiveAtmosphereWallpaperId(wallpaperId: Long?) =
        edit(KEY_ATMOSPHERE_LIVE_WALLPAPER_ID, wallpaperId)

    suspend fun setAtmosphereRenderKey(renderKey: String?) =
        edit(KEY_ATMOSPHERE_RENDER_KEY, renderKey)

    /**
     * For the screens one write reached. Null records "nothing of ours". [renderKey] and [platformIds]
     * describe a buffer's write; without them the screens read as holding no buffer of ours.
     */
    suspend fun setAppliedWallpaperId(
        screens: Set<WallpaperScreen>,
        wallpaperId: Long?,
        renderKey: String? = null,
        platformIds: Map<WallpaperScreen, Int> = emptyMap()
    ) {
        dataStore.edit { prefs ->
            screens.forEach { screen ->
                val keys = SCREEN_KEYS.getValue(screen)
                prefs.setOrClear(keys.applied, wallpaperId)
                prefs.setOrClear(keys.appliedRenderKey, renderKey)
                prefs.setOrClear(keys.appliedPlatformId, platformIds[screen])
            }
        }
    }

    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ATMOSPHERE_LIVE_WALLPAPER_ID)
            prefs.remove(KEY_ATMOSPHERE_RENDER_KEY)
            SCREEN_KEYS.values.forEach { keys ->
                prefs.remove(keys.applied)
                prefs.remove(keys.appliedRenderKey)
                prefs.remove(keys.appliedPlatformId)
                prefs.remove(keys.bufferedWallpaper)
                prefs.remove(keys.bufferedCollection)
                prefs.remove(keys.bufferedRenderKey)
            }
        }
    }

    private fun Preferences.screenRecord(screen: WallpaperScreen): ScreenRecord {
        val keys = SCREEN_KEYS.getValue(screen)
        return ScreenRecord(
            appliedWallpaperId = this[keys.applied],
            appliedRenderKey = this[keys.appliedRenderKey],
            appliedPlatformId = this[keys.appliedPlatformId],
            bufferedWallpaperId = this[keys.bufferedWallpaper],
            bufferedCollectionId = this[keys.bufferedCollection],
            bufferedRenderKey = this[keys.bufferedRenderKey]
        )
    }

    private suspend fun <T> edit(key: Preferences.Key<T>, value: T?) {
        dataStore.edit { prefs -> prefs.setOrClear(key, value) }
    }
}
