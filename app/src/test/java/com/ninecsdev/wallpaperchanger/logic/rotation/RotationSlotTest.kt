package com.ninecsdev.wallpaperchanger.logic.rotation

import com.ninecsdev.wallpaperchanger.model.RotationSlot
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination.BOTH
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination.HOME
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination.LOCK
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperMode.ATMOSPHERE
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperMode.STATIC
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the slot table in [resolveSlots]: which rotations exist for a mode, a destination and the two
 * assignments. Everything that rotates, prepares or delivers reads this one answer.
 */
class RotationSlotTest {

    private val a = 1L
    private val b = 2L

    // --- The five situations ---

    @Test
    fun `atmosphere is one slot on the lock collection whatever the destination`() {
        for (destination in WallpaperDestination.entries) {
            assertEquals(listOf(RotationSlot(BOTH, a)), resolveSlots(ATMOSPHERE, destination, a, b))
        }
    }

    @Test
    fun `a lock-only destination rotates the lock collection alone`() {
        assertEquals(listOf(RotationSlot(LOCK, a)), resolveSlots(STATIC, LOCK, a, a))
    }

    @Test
    fun `a home-only destination rotates the home collection alone`() {
        assertEquals(listOf(RotationSlot(HOME, b)), resolveSlots(STATIC, HOME, b, b))
    }

    @Test
    fun `the same collection on both screens is one slot writing both`() {
        assertEquals(listOf(RotationSlot(BOTH, a)), resolveSlots(STATIC, BOTH, a, a))
    }

    @Test
    fun `different collections are two slots whatever the destination`() {
        for (destination in WallpaperDestination.entries) {
            assertEquals(listOf(RotationSlot(LOCK, a), RotationSlot(HOME, b)), resolveSlots(STATIC, destination, a, b))
        }
    }

    // --- Invariants across the table ---

    @Test
    fun `nothing assigned means nothing rotates`() {
        for (mode in listOf(STATIC, ATMOSPHERE)) {
            for (destination in WallpaperDestination.entries) {
                assertTrue(resolveSlots(mode, destination, null, null).isEmpty())
            }
        }
    }

    @Test
    fun `a half-assigned pair reads as the same collection on both screens`() {
        for (destination in WallpaperDestination.entries) {
            assertEquals(resolveSlots(STATIC, destination, a, a), resolveSlots(STATIC, destination, a, null))
            assertEquals(resolveSlots(STATIC, destination, a, a), resolveSlots(STATIC, destination, null, a))
        }
    }

    @Test
    fun `two slots never share a collection, a screen or a magazine`() {
        for (mode in listOf(STATIC, ATMOSPHERE)) {
            for (destination in WallpaperDestination.entries) {
                for ((lock, home) in listOf(a to a, a to b)) {
                    val slots = resolveSlots(mode, destination, lock, home)
                    assertEquals(slots.size, slots.map { it.collectionId }.distinct().size)
                    assertEquals(slots.size, slots.map { it.screen }.distinct().size)
                }
            }
        }
    }

    @Test
    fun `a slot that writes both screens uses the lock screen's state`() {
        assertEquals(WallpaperScreen.LOCK, RotationSlot(BOTH, a).screen)
        assertEquals(WallpaperScreen.LOCK, RotationSlot(LOCK, a).screen)
        assertEquals(WallpaperScreen.HOME, RotationSlot(HOME, a).screen)
    }

    @Test
    fun `splitting home off leaves the lock collection in the lock screen's state`() {
        val before = resolveSlots(STATIC, BOTH, a, a).single()
        val after = resolveSlots(STATIC, BOTH, a, b).first { it.collectionId == a }
        assertEquals(before.screen, after.screen)
    }

    // --- What a switch from a tile or shortcut assigns ---

    @Test
    fun `without a split a switch takes both screens and the destination still decides what rotates`() {
        for (destination in WallpaperDestination.entries) {
            assertEquals(BOTH, switchTarget(STATIC, destination, a, a))
            // Both screens on the new collection rotate exactly the screens they did before
            assertEquals(
                resolveSlots(STATIC, destination, a, a).map { it.address },
                resolveSlots(STATIC, destination, b, b).map { it.address }
            )
        }
    }

    @Test
    fun `with a split a switch replaces only the destination's screen and the split survives`() {
        assertEquals(LOCK, switchTarget(STATIC, LOCK, a, b))
        assertEquals(HOME, switchTarget(STATIC, HOME, a, b))
        assertEquals(LOCK, switchTarget(STATIC, BOTH, a, b))
        // Switching the lock screen to a third collection keeps two slots
        assertEquals(2, resolveSlots(STATIC, LOCK, 3L, b).size)
    }

    @Test
    fun `in atmosphere a split stays dormant and a switch takes the lock screen`() {
        for (destination in WallpaperDestination.entries) {
            assertEquals(LOCK, switchTarget(ATMOSPHERE, destination, a, b))
        }
    }
}
