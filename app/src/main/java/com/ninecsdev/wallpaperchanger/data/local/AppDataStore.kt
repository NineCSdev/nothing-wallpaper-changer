package com.ninecsdev.wallpaperchanger.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ninecsdev.wallpaperchanger.model.ClockShade
import com.ninecsdev.wallpaperchanger.model.CollectionTile
import com.ninecsdev.wallpaperchanger.model.RotationPolicy
import com.ninecsdev.wallpaperchanger.model.enums.BatterySaverPolicy
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperMode
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperZoomFix
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val KEY_REVERT_TO_DEFAULT = booleanPreferencesKey("revert_to_default_on_stop")
private val KEY_SERVICE_RUNNING = booleanPreferencesKey("service_running")
private val KEY_SERVICE_DESIRED = booleanPreferencesKey("service_desired")
private val KEY_START_ON_BOOT = booleanPreferencesKey("start_on_boot")
private val KEY_SCREEN_OFF_DELAY = longPreferencesKey("screen_off_delay_ms")
private val KEY_COMPRESSION_QUALITY_HIGH = intPreferencesKey("compression_quality_high")
private val KEY_COMPRESSION_QUALITY_LOW = intPreferencesKey("compression_quality_low")
private val KEY_BATTERY_SAVER_POLICY = stringPreferencesKey("battery_saver_policy")
private val KEY_WALLPAPER_ZOOM_FIX = intPreferencesKey("lockscreen_zoom_fix")
private val KEY_WALLPAPER_DESTINATION = stringPreferencesKey("wallpaper_destination")
private val KEY_WALLPAPER_MODE = stringPreferencesKey("wallpaper_mode")
private val KEY_KEEP_LOCAL_COPIES = booleanPreferencesKey("keep_local_copies")
private val KEY_ROTATION_POLICY = stringPreferencesKey("rotation_policy")
private val KEY_SKIP_ON_DND = booleanPreferencesKey("skip_on_dnd")
private val KEY_SETUP_SEEN = booleanPreferencesKey("setup_seen")
private val KEY_CLOCK_SHADE_ENABLED = booleanPreferencesKey("clock_shade_enabled")
private val KEY_CLOCK_SHADE_X = floatPreferencesKey("clock_shade_x")
private val KEY_CLOCK_SHADE_Y = floatPreferencesKey("clock_shade_y")
private val KEY_CLOCK_SHADE_RADIUS_X = floatPreferencesKey("clock_shade_radius_x")
private val KEY_CLOCK_SHADE_RADIUS_Y = floatPreferencesKey("clock_shade_radius_y")
private val KEY_CLOCK_SHADE_DARKNESS = floatPreferencesKey("clock_shade_darkness")
private val KEY_COLLECTION_TILE_TARGET = longPreferencesKey("collection_tile_target")
private val KEY_COLLECTION_TILE_RETURN_LOCK = longPreferencesKey("collection_tile_return_lock")
private val KEY_COLLECTION_TILE_RETURN_HOME = longPreferencesKey("collection_tile_return_home")
private val KEY_COLLECTION_TILE_SWITCHED_LOCK = longPreferencesKey("collection_tile_switched_lock")
private val KEY_COLLECTION_TILE_SWITCHED_HOME = longPreferencesKey("collection_tile_switched_home")

val COMPRESSION_QUALITY_RANGE = 75..100

/** The user's settings: what they chose, as distinct from the [WallpaperRecordStore]'s record of what happened. */
@Singleton
class AppDataStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val dataStore: DataStore<Preferences> = context.appPreferences

    private val safeData: Flow<Preferences> = dataStore.safeData()

    private fun <T> settingFlow(key: Preferences.Key<T>, default: T): Flow<T> =
        safeData.map { prefs -> prefs[key] ?: default }.distinctUntilChanged()

    private fun <S, T> mappedSettingFlow(
        key: Preferences.Key<S>,
        default: T,
        read: (S) -> T
    ): Flow<T> =
        safeData.map { prefs -> prefs[key]?.let(read) ?: default }.distinctUntilChanged()

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        dataStore.edit { prefs -> prefs[key] = value }
    }

    /** An unknown stored name falls back to [default]. */
    private inline fun <reified T : Enum<T>> enumByName(raw: String, default: T): T =
        enumValues<T>().firstOrNull { it.name == raw } ?: default

    private fun <T> MutablePreferences.putOrRemove(key: Preferences.Key<T>, value: T?) {
        if (value != null) this[key] = value else remove(key)
    }

    fun revertToDefaultFlow(): Flow<Boolean> =
        settingFlow(KEY_REVERT_TO_DEFAULT, true)

    fun serviceRunningFlow(): Flow<Boolean> =
        settingFlow(KEY_SERVICE_RUNNING, false)

    /**
     * "The service was last left on." Unlike [serviceRunningFlow] it is never cleared by the stale-flag
     * self-heal, so it survives an ungraceful kill (package replace never runs `onDestroy`) and drives restart.
     * Installs predating this key fall back to `service_running`.
     */
    fun serviceDesiredFlow(): Flow<Boolean> =
        safeData.map { prefs -> prefs[KEY_SERVICE_DESIRED] ?: prefs[KEY_SERVICE_RUNNING] ?: false }
            .distinctUntilChanged()

    fun startOnBootFlow(): Flow<Boolean> =
        settingFlow(KEY_START_ON_BOOT, true)

    fun screenOffDelayFlow(): Flow<Long> =
        settingFlow(KEY_SCREEN_OFF_DELAY, DeviceDefaults.forThisDevice())

    fun compressionQualityHighFlow(): Flow<Int> =
        mappedSettingFlow(KEY_COMPRESSION_QUALITY_HIGH, 95) { it.coerceIn(COMPRESSION_QUALITY_RANGE) }

    fun compressionQualityLowFlow(): Flow<Int> =
        mappedSettingFlow(KEY_COMPRESSION_QUALITY_LOW, 80) { it.coerceIn(COMPRESSION_QUALITY_RANGE) }

    fun batterySaverPolicyFlow(): Flow<BatterySaverPolicy> =
        mappedSettingFlow(KEY_BATTERY_SAVER_POLICY, BatterySaverPolicy.PAUSE) {
            enumByName(it, BatterySaverPolicy.PAUSE)
        }

    fun wallpaperZoomFixFlow(): Flow<WallpaperZoomFix> =
        mappedSettingFlow(KEY_WALLPAPER_ZOOM_FIX, WallpaperZoomFix.OFF) {
            WallpaperZoomFix.fromStoredValue(it)
        }

    fun wallpaperDestinationFlow(): Flow<WallpaperDestination> =
        mappedSettingFlow(KEY_WALLPAPER_DESTINATION, WallpaperDestination.LOCK) {
            enumByName(it, WallpaperDestination.LOCK)
        }

    fun wallpaperModeFlow(): Flow<WallpaperMode> =
        mappedSettingFlow(KEY_WALLPAPER_MODE, WallpaperMode.STATIC) {
            enumByName(it, WallpaperMode.STATIC)
        }

    fun keepLocalCopiesFlow(): Flow<Boolean> =
        settingFlow(KEY_KEEP_LOCAL_COPIES, false)

    fun rotationPolicyFlow(): Flow<RotationPolicy> =
        mappedSettingFlow(KEY_ROTATION_POLICY, RotationPolicy.PerLock) { RotationPolicy.decode(it) }

    fun skipOnDndFlow(): Flow<Boolean> =
        settingFlow(KEY_SKIP_ON_DND, false)

    fun clockShadeFlow(): Flow<ClockShade> =
        safeData.map { prefs ->
            ClockShade(
                enabled = prefs[KEY_CLOCK_SHADE_ENABLED] ?: false,
                x = prefs[KEY_CLOCK_SHADE_X] ?: ClockShade.DEFAULT_X,
                y = prefs[KEY_CLOCK_SHADE_Y] ?: ClockShade.DEFAULT_Y,
                radiusX = prefs[KEY_CLOCK_SHADE_RADIUS_X] ?: ClockShade.DEFAULT_RADIUS_X,
                radiusY = prefs[KEY_CLOCK_SHADE_RADIUS_Y] ?: ClockShade.DEFAULT_RADIUS_Y,
                darkness = prefs[KEY_CLOCK_SHADE_DARKNESS] ?: ClockShade.DEFAULT_DARKNESS
            )
        }.distinctUntilChanged()

    fun collectionTileFlow(): Flow<CollectionTile> =
        safeData.map { prefs ->
            CollectionTile(
                targetId = prefs[KEY_COLLECTION_TILE_TARGET],
                returnLockId = prefs[KEY_COLLECTION_TILE_RETURN_LOCK],
                returnHomeId = prefs[KEY_COLLECTION_TILE_RETURN_HOME],
                switchedLockId = prefs[KEY_COLLECTION_TILE_SWITCHED_LOCK],
                switchedHomeId = prefs[KEY_COLLECTION_TILE_SWITCHED_HOME]
            )
        }.distinctUntilChanged()

    suspend fun shouldRevertToDefault(): Boolean =
        revertToDefaultFlow().first()

    suspend fun isServiceDesired(): Boolean =
        serviceDesiredFlow().first()

    suspend fun shouldStartOnBoot(): Boolean =
        startOnBootFlow().first()

    suspend fun getScreenOffDelay(): Long =
        screenOffDelayFlow().first()

    suspend fun getCompressionQualityHigh(): Int =
        compressionQualityHighFlow().first()

    suspend fun getCompressionQualityLow(): Int =
        compressionQualityLowFlow().first()

    suspend fun getBatterySaverPolicy(): BatterySaverPolicy =
        batterySaverPolicyFlow().first()

    suspend fun getWallpaperZoomFix(): WallpaperZoomFix =
        wallpaperZoomFixFlow().first()

    suspend fun getWallpaperDestination(): WallpaperDestination =
        wallpaperDestinationFlow().first()

    suspend fun getWallpaperMode(): WallpaperMode =
        wallpaperModeFlow().first()

    suspend fun getKeepLocalCopies(): Boolean =
        keepLocalCopiesFlow().first()

    suspend fun getRotationPolicy(): RotationPolicy =
        rotationPolicyFlow().first()

    suspend fun getSkipOnDnd(): Boolean =
        skipOnDndFlow().first()

    suspend fun getClockShade(): ClockShade =
        clockShadeFlow().first()

    fun collectionTileTargetFlow(): Flow<Long?> =
        collectionTileFlow().map { it.targetId }.distinctUntilChanged()

    suspend fun getCollectionTile(): CollectionTile =
        collectionTileFlow().first()

    suspend fun isSetupSeen(): Boolean =
        settingFlow(KEY_SETUP_SEEN, false).first()

    suspend fun setRevertToDefault(revert: Boolean) =
        set(KEY_REVERT_TO_DEFAULT, revert)

    suspend fun setSkipOnDnd(skip: Boolean) =
        set(KEY_SKIP_ON_DND, skip)

    suspend fun setServiceRunning(isRunning: Boolean) =
        set(KEY_SERVICE_RUNNING, isRunning)

    suspend fun setServiceDesired(desired: Boolean) =
        set(KEY_SERVICE_DESIRED, desired)

    suspend fun setStartOnBoot(enabled: Boolean) =
        set(KEY_START_ON_BOOT, enabled)

    suspend fun setScreenOffDelay(delayMs: Long) =
        set(KEY_SCREEN_OFF_DELAY, delayMs)

    suspend fun setCompressionQualityHigh(quality: Int) =
        set(KEY_COMPRESSION_QUALITY_HIGH, quality)

    suspend fun setCompressionQualityLow(quality: Int) =
        set(KEY_COMPRESSION_QUALITY_LOW, quality)

    suspend fun setBatterySaverPolicy(policy: BatterySaverPolicy) =
        set(KEY_BATTERY_SAVER_POLICY, policy.name)

    suspend fun setWallpaperZoomFix(zoomFix: WallpaperZoomFix) =
        set(KEY_WALLPAPER_ZOOM_FIX, zoomFix.storedValue)

    suspend fun setWallpaperDestination(target: WallpaperDestination) =
        set(KEY_WALLPAPER_DESTINATION, target.name)

    suspend fun setWallpaperMode(mode: WallpaperMode) =
        set(KEY_WALLPAPER_MODE, mode.name)

    suspend fun setKeepLocalCopies(enabled: Boolean) =
        set(KEY_KEEP_LOCAL_COPIES, enabled)

    suspend fun setRotationPolicy(policy: RotationPolicy) =
        set(KEY_ROTATION_POLICY, policy.encode())

    suspend fun setSetupSeen() =
        set(KEY_SETUP_SEEN, true)

    suspend fun setClockShadeEnabled(enabled: Boolean) =
        set(KEY_CLOCK_SHADE_ENABLED, enabled)

    suspend fun setClockShadeLook(shade: ClockShade) {
        val coerced = shade.coerced()
        dataStore.edit { prefs ->
            prefs[KEY_CLOCK_SHADE_X] = coerced.x
            prefs[KEY_CLOCK_SHADE_Y] = coerced.y
            prefs[KEY_CLOCK_SHADE_RADIUS_X] = coerced.radiusX
            prefs[KEY_CLOCK_SHADE_RADIUS_Y] = coerced.radiusY
            prefs[KEY_CLOCK_SHADE_DARKNESS] = coerced.darkness
        }
    }

    suspend fun setCollectionTileTarget(collectionId: Long) =
        set(KEY_COLLECTION_TILE_TARGET, collectionId)

    suspend fun setCollectionTileSwitch(back: Pair<Long?, Long?>?, switched: Pair<Long?, Long?>?) {
        dataStore.edit { prefs ->
            prefs.putOrRemove(KEY_COLLECTION_TILE_RETURN_LOCK, back?.first)
            prefs.putOrRemove(KEY_COLLECTION_TILE_RETURN_HOME, back?.second)
            prefs.putOrRemove(KEY_COLLECTION_TILE_SWITCHED_LOCK, switched?.first)
            prefs.putOrRemove(KEY_COLLECTION_TILE_SWITCHED_HOME, switched?.second)
        }
    }

    suspend fun clearCollectionTile() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_COLLECTION_TILE_TARGET)
            prefs.remove(KEY_COLLECTION_TILE_RETURN_LOCK)
            prefs.remove(KEY_COLLECTION_TILE_RETURN_HOME)
            prefs.remove(KEY_COLLECTION_TILE_SWITCHED_LOCK)
            prefs.remove(KEY_COLLECTION_TILE_SWITCHED_HOME)
        }
    }
}
