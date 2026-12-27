package com.tifloacosta.nativeprototype

/** Main-thread-only: one platform seek in flight, with at most one latest
 * requested target waiting behind it. The displayed target remains stable
 * until the final seek callback arrives. */
internal class NativeCinemaSeekQueue {
    private var active: Int? = null
    private var queued: Int? = null
    val target: Int? get() = queued ?: active

    fun request(position: Int): Int? {
        require(position >= 0)
        if (active != null) {
            queued = position.takeUnless { it == active }
            return null
        }
        active = position
        return position
    }

    fun complete(): Int? {
        if (active == null) return null
        active = queued
        queued = null
        return active
    }

    fun reset() {
        active = null
        queued = null
    }
}
