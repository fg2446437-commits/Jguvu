package com.example.data.security

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class WatchdogSeverity {
    INFO,
    WARNING,
    CRITICAL
}

data class SecurityWatchdogAlert(
    val alertId: String,
    val title: String,
    val message: String,
    val severity: WatchdogSeverity,
    val sourceHint: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

class SecurityWatchdog {

    private val dedupCooldownMap = ConcurrentHashMap<String, Long>()
    private val lock = Any()

    private val _alerts = MutableStateFlow<List<SecurityWatchdogAlert>>(emptyList())
    val alerts: StateFlow<List<SecurityWatchdogAlert>> = _alerts.asStateFlow()

    private val _alertEvents = MutableSharedFlow<SecurityWatchdogAlert>(extraBufferCapacity = 24)
    val alertEvents: SharedFlow<SecurityWatchdogAlert> = _alertEvents.asSharedFlow()

    fun reportAlert(
        dedupKey: String,
        title: String,
        message: String,
        severity: WatchdogSeverity,
        sourceHint: String? = null,
        cooldownMs: Long = DEFAULT_COOLDOWN_MS,
        nowMillis: Long = System.currentTimeMillis()
    ): SecurityWatchdogAlert? {
        val lastFired = dedupCooldownMap[dedupKey]
        if (lastFired != null && (nowMillis - lastFired) < cooldownMs) {
            return null
        }
        dedupCooldownMap[dedupKey] = nowMillis

        val alert = SecurityWatchdogAlert(
            alertId = UUID.randomUUID().toString(),
            title = title,
            message = message,
            severity = severity,
            sourceHint = sourceHint,
            timestampMillis = nowMillis
        )
        synchronized(lock) {
            _alerts.value = (listOf(alert) + _alerts.value).take(MAX_RETAINED_ALERTS)
        }
        _alertEvents.tryEmit(alert)
        return alert
    }

    fun recentAlerts(
        withinMs: Long = RECENT_WINDOW_MS,
        nowMillis: Long = System.currentTimeMillis()
    ): List<SecurityWatchdogAlert> {
        return _alerts.value.filter { (nowMillis - it.timestampMillis) <= withinMs }
    }

    fun clearAlerts() {
        synchronized(lock) {
            _alerts.value = emptyList()
        }
    }

    companion object {
        private const val DEFAULT_COOLDOWN_MS = 25_000L
        private const val RECENT_WINDOW_MS = 30 * 60_000L
        private const val MAX_RETAINED_ALERTS = 30
    }
}
