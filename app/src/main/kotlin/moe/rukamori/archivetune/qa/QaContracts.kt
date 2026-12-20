/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.qa

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.remoteconfig.RemoteConfig

enum class QaLogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR,
    CRASH,
}

data class QaLogEntry(
    val timestampMs: Long,
    val level: QaLogLevel,
    val tag: String,
    val message: String,
    val detail: String? = null,
)

data class QaProbeResult(
    val passed: Boolean,
    val summary: String,
    val durationMs: Long = 0L,
)

sealed interface QaControlItem {
    val id: String
    val category: String
    val title: String
    val description: String

    data class Toggle(
        override val id: String,
        override val category: String,
        override val title: String,
        override val description: String = "",
        val defaultValue: Boolean = false,
        val getValue: () -> Boolean,
        val setValue: (Boolean) -> Unit,
    ) : QaControlItem

    data class Slider(
        override val id: String,
        override val category: String,
        override val title: String,
        override val description: String = "",
        val valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
        val steps: Int = 0,
        val format: (Float) -> String = { "%.2f".format(it) },
        val getValue: () -> Float,
        val setValue: (Float) -> Unit,
    ) : QaControlItem

    data class Choice(
        override val id: String,
        override val category: String,
        override val title: String,
        override val description: String = "",
        val options: List<String>,
        val getValue: () -> String,
        val setValue: (String) -> Unit,
    ) : QaControlItem

    data class Action(
        override val id: String,
        override val category: String,
        override val title: String,
        override val description: String = "",
        val actionLabel: String = "Run",
        val onClick: () -> Unit,
    ) : QaControlItem

    data class Probe(
        override val id: String,
        override val category: String,
        override val title: String,
        override val description: String = "",
        val run: suspend () -> QaProbeResult,
    ) : QaControlItem

    data class Readout(
        override val id: String,
        override val category: String,
        override val title: String,
        override val description: String = "",
        val value: () -> String,
    ) : QaControlItem

    data class RouteJump(
        override val id: String,
        override val category: String,
        override val title: String,
        override val description: String = "",
        val route: String,
    ) : QaControlItem
}

/**
 * Lightweight QA control registry.
 * Every mutation is guarded by [BuildConfig.QA_PANEL_ENABLED] so R8 strips it in release builds.
 */
object QaControlRegistry {
    private val _items = MutableStateFlow<List<QaControlItem>>(emptyList())
    val items: StateFlow<List<QaControlItem>> = _items.asStateFlow()

    fun register(item: QaControlItem) {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        _items.update { current ->
            val idx = current.indexOfFirst { it.id == item.id }
            if (idx >= 0) {
                current.toMutableList().apply { set(idx, item) }
            } else {
                current + item
            }
        }
    }

    fun registerAll(vararg newItems: QaControlItem) {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        registerAll(newItems.toList())
    }

    fun registerAll(newItems: List<QaControlItem>) {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        _items.update { current ->
            val merged = current.associateByTo(linkedMapOf()) { it.id }
            for (item in newItems) {
                merged[item.id] = item
            }
            merged.values.toList()
        }
    }

    fun groupedByCategory(): Map<String, List<QaControlItem>> =
        if (!BuildConfig.QA_PANEL_ENABLED) emptyMap() else _items.value.groupBy { it.category }

    fun probes(): List<QaControlItem.Probe> =
        if (!BuildConfig.QA_PANEL_ENABLED) emptyList() else _items.value.filterIsInstance<QaControlItem.Probe>()

    fun routes(): List<QaControlItem.RouteJump> =
        if (!BuildConfig.QA_PANEL_ENABLED) emptyList() else _items.value.filterIsInstance<QaControlItem.RouteJump>()

    fun clear() {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        _items.value = emptyList()
    }
}

/**
 * Tiny in-memory ring buffer of QA events (max 200 entries).
 * Guarded by [BuildConfig.QA_PANEL_ENABLED] so calls become no-ops in release builds.
 */
object QaEventLog {
    const val MAX_ENTRIES: Int = 200

    private val lock = Any()
    private val buffer = ArrayDeque<QaLogEntry>(MAX_ENTRIES)

    private val _entries = MutableStateFlow<List<QaLogEntry>>(emptyList())
    val entries: StateFlow<List<QaLogEntry>> = _entries.asStateFlow()

    private val _hasErrorOrCrash = MutableStateFlow(false)
    val hasErrorOrCrash: StateFlow<Boolean> = _hasErrorOrCrash.asStateFlow()

    fun log(
        level: QaLogLevel,
        tag: String,
        message: String,
        detail: String? = null,
    ) {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        val entry = QaLogEntry(
            timestampMs = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = message,
            detail = detail,
        )
        val snapshot = synchronized(lock) {
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
            buffer.toList()
        }
        _entries.value = snapshot
        if (level == QaLogLevel.ERROR || level == QaLogLevel.CRASH) {
            _hasErrorOrCrash.value = true
        }
    }

    fun debug(tag: String, message: String, detail: String? = null) =
        log(QaLogLevel.DEBUG, tag, message, detail)

    fun info(tag: String, message: String, detail: String? = null) =
        log(QaLogLevel.INFO, tag, message, detail)

    fun warn(tag: String, message: String, detail: String? = null) =
        log(QaLogLevel.WARN, tag, message, detail)

    fun error(tag: String, message: String, detail: String? = null) =
        log(QaLogLevel.ERROR, tag, message, detail)

    fun crash(tag: String, message: String, detail: String? = null) =
        log(QaLogLevel.CRASH, tag, message, detail)

    fun clear() {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        synchronized(lock) {
            buffer.clear()
        }
        _entries.value = emptyList()
        _hasErrorOrCrash.value = false
    }

    fun snapshot(): List<QaLogEntry> {
        if (!BuildConfig.QA_PANEL_ENABLED) return emptyList()
        return synchronized(lock) { buffer.toList() }
    }
}

/**
 * In-memory runtime overrides controlled strictly by the r8Qa buildType console.
 * All setters are no-ops when [BuildConfig.QA_PANEL_ENABLED] is false.
 */
object QaOverrides {
    private val _remoteConfigOverride = MutableStateFlow<RemoteConfig?>(null)
    val remoteConfigOverride: StateFlow<RemoteConfig?> = _remoteConfigOverride.asStateFlow()

    private val _lastCrashReport = MutableStateFlow<String?>(null)
    val lastCrashReport: StateFlow<String?> = _lastCrashReport.asStateFlow()

    private val _toggleOverrides = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val toggleOverrides: StateFlow<Map<String, Boolean>> = _toggleOverrides.asStateFlow()

    private val _sliderOverrides = MutableStateFlow<Map<String, Float>>(emptyMap())
    val sliderOverrides: StateFlow<Map<String, Float>> = _sliderOverrides.asStateFlow()

    private val _choiceOverrides = MutableStateFlow<Map<String, String>>(emptyMap())
    val choiceOverrides: StateFlow<Map<String, String>> = _choiceOverrides.asStateFlow()

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun setRemoteConfigOverride(config: RemoteConfig?) {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        _remoteConfigOverride.value = config
        bumpRevision()
    }

    fun setLastCrashReport(report: String?) {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        _lastCrashReport.value = report
        bumpRevision()
    }

    fun getToggle(key: String, fallback: Boolean): Boolean =
        if (!BuildConfig.QA_PANEL_ENABLED) fallback else _toggleOverrides.value[key] ?: fallback

    fun setToggle(key: String, value: Boolean?) {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        _toggleOverrides.update { map ->
            if (value == null) map - key else map + (key to value)
        }
        bumpRevision()
    }

    fun getSlider(key: String, fallback: Float): Float =
        if (!BuildConfig.QA_PANEL_ENABLED) fallback else _sliderOverrides.value[key] ?: fallback

    fun setSlider(key: String, value: Float?) {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        _sliderOverrides.update { map ->
            if (value == null) map - key else map + (key to value)
        }
        bumpRevision()
    }

    fun getChoice(key: String, fallback: String): String =
        if (!BuildConfig.QA_PANEL_ENABLED) fallback else _choiceOverrides.value[key] ?: fallback

    fun setChoice(key: String, value: String?) {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        _choiceOverrides.update { map ->
            if (value == null) map - key else map + (key to value)
        }
        bumpRevision()
    }

    fun bumpRevision() {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        _revision.update { it + 1 }
    }

    fun resetAll() {
        if (!BuildConfig.QA_PANEL_ENABLED) return
        _remoteConfigOverride.value = null
        _toggleOverrides.value = emptyMap()
        _sliderOverrides.value = emptyMap()
        _choiceOverrides.value = emptyMap()
        bumpRevision()
        QaEventLog.info("QaOverrides", "All QA overrides cleared")
    }
}
