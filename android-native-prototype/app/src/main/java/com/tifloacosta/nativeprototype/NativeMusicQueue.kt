package com.tifloacosta.nativeprototype

import kotlin.random.Random

internal enum class NativeMusicRepeat { OFF, ONE, ALL }

/** Queue uses occurrence indexes, so repeated tracks in playlists remain distinct. */
internal class NativeMusicQueue(private val random: Random = Random.Default) {
    data class Snapshot(
        val ids: List<String>, val order: List<Int>, val cursor: Int,
        val shuffle: Boolean, val repeat: NativeMusicRepeat
    ) {
        val current: String? get() = order.getOrNull(cursor)?.let(ids::getOrNull)
    }

    fun snapshot() = Snapshot(original, order, cursor, shuffle, repeat)

    fun restore(snapshot: Snapshot, available: Set<String>): Boolean {
        if (snapshot.current !in available || snapshot.order.size != snapshot.ids.size ||
            snapshot.order.toSet().size != snapshot.ids.size ||
            snapshot.order.any { it !in snapshot.ids.indices }) return false
        val remapped = HashMap<Int, Int>()
        val kept = snapshot.ids.filterIndexed { index, id ->
            if (id !in available) false else {
                remapped[index] = remapped.size
                true
            }
        }
        original = kept
        order = snapshot.order.mapNotNull(remapped::get)
        cursor = snapshot.order.take(snapshot.cursor).count { it in remapped }
        shuffle = snapshot.shuffle
        repeat = snapshot.repeat
        return true
    }

    private var original = emptyList<String>()
    private var order = emptyList<Int>()
    private var cursor = 0
    var repeat = NativeMusicRepeat.OFF
    var shuffle = false
        private set
    val current: String? get() = order.getOrNull(cursor)?.let { original[it] }
    val size: Int get() = original.size
    val index: Int get() = if (order.isEmpty()) 0 else cursor + 1

    fun reset(ids: List<String>, start: Int = 0) {
        original = ids.toList()
        order = original.indices.toList()
        cursor = if (ids.isEmpty()) 0 else start.coerceIn(ids.indices)
        if (shuffle) reorder(true)
    }

    fun setShuffle(enabled: Boolean) {
        if (shuffle == enabled) return
        shuffle = enabled
        reorder(enabled)
    }

    private fun reorder(enabled: Boolean) {
        val active = order.getOrNull(cursor) ?: return
        order = if (enabled) listOf(active) + original.indices.filter { it != active }.shuffled(random)
            else original.indices.toList()
        cursor = order.indexOf(active)
    }

    fun next(completed: Boolean = false): String? {
        if (order.isEmpty()) return null
        if (completed && repeat == NativeMusicRepeat.ONE) return current
        if (cursor < order.lastIndex) cursor++
        else if (repeat == NativeMusicRepeat.ALL) cursor = 0
        else return null
        return current
    }

    fun previous(): String? {
        if (order.isEmpty()) return null
        if (cursor > 0) cursor--
        else if (repeat == NativeMusicRepeat.ALL) cursor = order.lastIndex
        else return null
        return current
    }

    fun clear() { original = emptyList(); order = emptyList(); cursor = 0 }
}
