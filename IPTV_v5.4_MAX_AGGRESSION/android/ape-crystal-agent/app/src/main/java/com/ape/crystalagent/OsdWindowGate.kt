package com.ape.crystalagent

/** Pure, monotonic, generation-scoped OSD window. Duplicate observations never extend it. */
internal class OsdWindowGate(private val durationMs: Long = 10_000L) {
    data class Window(val generation: Long, val key: String, val deadline: Long)
    private var serial = 0L
    private var lastKey: String? = null
    private var window: Window? = null

    fun open(key: String, now: Long): Window? {
        if (key.isBlank() || key == lastKey) return null
        lastKey = key
        return Window(++serial, key, now + durationMs).also { window = it }
    }
    fun active(generation: Long, now: Long): Boolean =
        window?.let { it.generation == generation && now < it.deadline } == true
    fun expire(generation: Long, now: Long): Boolean {
        val w = window ?: return false
        if (w.generation != generation || now < w.deadline) return false
        window = null
        return true
    }
    fun leave() {
        serial++
        lastKey = null
        window = null
    }
}
