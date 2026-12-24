package com.hareskhan.parkinsonvoicepoc

/**
 * Tremor-bounce protection for tap logging. Pure timing helpers plus a process-wide gate
 * so a shaky second tap cannot double-log a dose, OFF event, protein meal, or immediately undo one.
 */
object TremorGuard {
    /** Repeat taps on the same control inside this window are treated as bounce. */
    const val TAP_MS = 550L
    /** After a successful log, ignore logging and undo taps so a bounce cannot reverse or duplicate it. */
    const val LOG_MS = 900L

    /** True when this tap is far enough from the last accepted tap to count as intentional. */
    fun accept(lastAcceptedAt: Long, now: Long, windowMs: Long = TAP_MS): Boolean =
        lastAcceptedAt <= 0L || now - lastAcceptedAt >= windowMs
}

/** Runtime tap gate used by buttons, logging actions and Undo. */
object TapGate {
    private val last = HashMap<String, Long>()
    @Volatile private var lockUntil = 0L

    @Synchronized fun allow(key: String, windowMs: Long = TremorGuard.TAP_MS, now: Long = System.currentTimeMillis()): Boolean {
        val prev = last[key] ?: 0L
        if (!TremorGuard.accept(prev, now, windowMs)) return false
        last[key] = now
        return true
    }

    /** Logging actions: debounce by key and honour the post-log lock. */
    @Synchronized fun allowLog(key: String, now: Long = System.currentTimeMillis()): Boolean {
        if (now < lockUntil) return false
        return allow("log:$key", TremorGuard.LOG_MS, now)
    }

    @Synchronized fun lockLogging(now: Long = System.currentTimeMillis(), ms: Long = TremorGuard.LOG_MS) {
        lockUntil = maxOf(lockUntil, now + ms)
    }

    @Synchronized fun loggingBlocked(now: Long = System.currentTimeMillis()) = now < lockUntil

    @Synchronized fun resetForTests() { last.clear(); lockUntil = 0L }
}
