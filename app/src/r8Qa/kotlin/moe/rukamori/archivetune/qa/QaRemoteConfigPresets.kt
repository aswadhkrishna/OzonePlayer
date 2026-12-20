/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.qa

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import moe.rukamori.archivetune.remoteconfig.RemoteConfig
import moe.rukamori.archivetune.remoteconfig.RemoteConfigManager
import moe.rukamori.archivetune.remoteconfig.RemoteKillSwitches

@Serializable
data class QaPresetPayload(
    val name: String = "custom",
    val toggles: Map<String, Boolean> = emptyMap(),
    val choices: Map<String, String> = emptyMap(),
)

internal enum class BuiltInQaPreset(
    val label: String,
    val payload: QaPresetPayload,
) {
    FRESH_INSTALL(
        label = "Fresh Install",
        payload = QaPresetPayload(
            name = "Fresh Install",
            toggles = mapOf(
                "qa.social.empty_inbox" to true,
                "qa.social.requests_count_one" to false,
                "qa.social.listening_now" to false,
                "qa.ui.long_text_overflow" to false,
                "qa.yt.simulate_offline" to false,
                "qa.yt.simulate_expired" to false,
            ),
            choices = mapOf(
                "qa.home.state_override" to "Empty",
            ),
        ),
    ),
    R8_SMOKE_TEST(
        label = "R8 Smoke Test",
        payload = QaPresetPayload(
            name = "R8 Smoke Test",
            toggles = mapOf(
                "qa.audio.eq_bypass" to false,
                "qa.visuals.blur" to true,
                "qa.social.requests_count_one" to true,
                "qa.ui.long_text_overflow" to false,
            ),
            choices = mapOf(
                "qa.home.state_override" to "Normal",
                "qa.social.invite_state" to "LIVE",
            ),
        ),
    ),
    OFFLINE_HOSTEL(
        label = "Offline Hostel",
        payload = QaPresetPayload(
            name = "Offline Hostel",
            toggles = mapOf(
                "qa.yt.simulate_offline" to true,
                "qa.yt.simulate_expired" to false,
                "qa.home.show_hero" to true,
                "qa.home.show_quick_picks" to true,
                "qa.home.show_for_you" to false,
            ),
            choices = mapOf(
                "qa.home.state_override" to "Error",
            ),
        ),
    ),
    SHOWCASE_DEMO(
        label = "Showcase Demo",
        payload = QaPresetPayload(
            name = "Showcase Demo",
            toggles = mapOf(
                "qa.visuals.blur" to true,
                "qa.home.show_hero" to true,
                "qa.home.show_quick_picks" to true,
                "qa.home.show_for_you" to true,
                "qa.mini_player.visible" to true,
                "qa.social.listening_now" to true,
                "qa.social.requests_count_one" to true,
            ),
            choices = mapOf(
                "qa.home.state_override" to "Normal",
                "qa.social.invite_state" to "LIVE",
            ),
        ),
    ),
}

internal object QaPresetCodec {
    fun applyPreset(preset: QaPresetPayload) {
        QaOverrides.resetAll()
        preset.toggles.forEach { (k, v) -> QaOverrides.setToggle(k, v) }
        preset.choices.forEach { (k, v) -> QaOverrides.setChoice(k, v) }
        QaEventLog.info("Presets", "Applied '${preset.name}' (${preset.toggles.size} toggles, ${preset.choices.size} choices)")
    }

    fun exportCurrentJson(): String {
        val payload = QaPresetPayload(
            name = "exported-qa-overrides",
            toggles = QaOverrides.toggleOverrides.value,
            choices = QaOverrides.choiceOverrides.value,
        )
        return RemoteConfigManager.json.encodeToString(payload)
    }

    fun importFromJson(rawJson: String): Result<QaPresetPayload> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.startsWith("{")) { "Clipboard does not contain a JSON object" }
        val parsed = RemoteConfigManager.json.decodeFromString<QaPresetPayload>(trimmed)
        applyPreset(parsed)
        parsed
    }

    fun applyRemoteConfigJsonOverride(rawJson: String): Result<RemoteConfig> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.startsWith("{")) { "RemoteConfig override must be a JSON object" }
        val parsed = RemoteConfigManager.json.decodeFromString<RemoteConfig>(trimmed)
        require(parsed.schemaVersion >= 1) { "schemaVersion must be >= 1" }
        QaOverrides.setRemoteConfigOverride(parsed)
        QaEventLog.info("RemoteConfig", "Applied raw JSON override (v${parsed.schemaVersion})")
        parsed
    }

    fun updateKillSwitch(
        updater: (RemoteKillSwitches) -> RemoteKillSwitches,
    ) {
        val base = QaOverrides.remoteConfigOverride.value ?: RemoteConfigManager.state.value.config
        val updated = base.copy(killSwitches = updater(base.killSwitches))
        QaOverrides.setRemoteConfigOverride(updated)
        QaEventLog.info("RemoteConfig", "Kill-switch override updated")
    }
}
