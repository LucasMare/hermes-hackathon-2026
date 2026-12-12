package com.cliperoo.app.nfc

/** BLE callbacks and ownership are serialized on the main looper. */
internal class BleOwnership(private val log: (String) -> Unit) {
    private var current: Attempt? = null
    private var generation = 0L

    fun open(): Attempt {
        current?.close("superseded")
        return Attempt(++generation).also { current = it }
    }

    fun activeResources(): List<String> = current?.resourceNames.orEmpty()

    fun reset() { current?.close("local reset") }

    inner class Attempt(val generation: Long) {
        private val owned = linkedMapOf<String, () -> Unit>()
        val resourceNames get() = owned.keys.toList()
        val isCurrent get() = current === this

        fun own(name: String, cleanup: () -> Unit) {
            if (isCurrent) {
                check(name !in owned)
                owned[name] = cleanup
                log("#$generation acquired $name")
            } else release(name, cleanup)
        }

        fun release(name: String) {
            owned.remove(name)?.let { release(name, it) }
        }

        private fun release(name: String, cleanup: () -> Unit) {
            try {
                cleanup()
                log("#$generation released $name")
            } catch (error: RuntimeException) {
                log("#$generation cleanup $name threw ${error.javaClass.simpleName}")
            }
        }

        fun close(reason: String) {
            if (!isCurrent) return
            current = null
            log("#$generation closing ($reason)")
            owned.keys.toList().asReversed().forEach(::release)
        }
    }
}

internal class BleScanBudget {
    private val starts = ArrayDeque<Long>()

    fun take(now: Long): Boolean {
        while (starts.firstOrNull()?.let { now - it >= 30_000 } == true) starts.removeFirst()
        if (starts.size >= 4) return false
        starts.addLast(now)
        return true
    }
}

internal class BleRecoveryBudget {
    private var used = false
    fun mayRetry(retryable: Boolean): Boolean {
        if (!retryable || used) return false
        used = true
        return true
    }
}


// Retain an OFF/ON edge even if StateFlow conflates both notifications before collection.
internal data class BleRadioState(val on: Boolean, val generation: Int = 0) {
    fun changed(next: Boolean) = if (next == on) this else BleRadioState(next, generation + 1)
}

internal class BleHostStartup {
    private enum class Phase { REGISTERING, ADVERTISING, READY, FAILED }
    private var phase = Phase.REGISTERING
    val isReady get() = phase == Phase.READY

    fun serviceResult(ok: Boolean): Boolean {
        if (phase != Phase.REGISTERING) return false
        phase = if (ok) Phase.ADVERTISING else Phase.FAILED
        return true
    }

    fun advertisingResult(ok: Boolean): Boolean {
        if (phase != Phase.ADVERTISING) return false
        phase = if (ok) Phase.READY else Phase.FAILED
        return true
    }
}
