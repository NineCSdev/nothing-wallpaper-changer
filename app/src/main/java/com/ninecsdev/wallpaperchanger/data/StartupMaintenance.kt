package com.ninecsdev.wallpaperchanger.data

import com.ninecsdev.wallpaperchanger.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** App-startup housekeeping. Runs on [ApplicationScope] so closing the app right after opening it does not cancel it. */
@Singleton
class StartupMaintenance @Inject constructor(
    private val repository: WallpaperRepository,
    @param:ApplicationScope private val scope: CoroutineScope
) {
    private val hasRun = AtomicBoolean(false)

    // TODO tests: check "tests/Storage Reconcile Tests" note (the run-once latch)
    fun runOnce() {
        if (!hasRun.compareAndSet(false, true)) return

        scope.launch {
            repository.reconcileStorage()
        }
    }
}
