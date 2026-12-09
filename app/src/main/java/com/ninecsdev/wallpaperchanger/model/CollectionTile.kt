package com.ninecsdev.wallpaperchanger.model

/**
 * The collection-switch tile's settings: the collection it switches to, the lock and home collections it
 * switched away from, which a second tap puts back, and the pair its switch left. Ids may name deleted collections.
 */
data class CollectionTile(
    val targetId: Long? = null,
    val returnLockId: Long? = null,
    val returnHomeId: Long? = null,
    val switchedLockId: Long? = null,
    val switchedHomeId: Long? = null
) {
    val back: Pair<Long?, Long?> get() = returnLockId to returnHomeId

    fun isOn(assigned: Pair<Long?, Long?>): Boolean =
        (returnLockId != null || returnHomeId != null) && assigned == (switchedLockId to switchedHomeId)
}
