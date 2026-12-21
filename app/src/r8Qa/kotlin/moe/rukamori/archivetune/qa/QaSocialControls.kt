/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.qa

import android.app.Application
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.constants.TogetherAllowGuestsToAddTracksKey
import moe.rukamori.archivetune.constants.TogetherAllowGuestsToControlPlaybackKey
import moe.rukamori.archivetune.constants.TogetherRequireHostApprovalToJoinKey
import moe.rukamori.archivetune.social.InMemorySocialChatRepository
import moe.rukamori.archivetune.social.computeMemberSetKey
import moe.rukamori.archivetune.together.SocialGetNotesResponse
import moe.rukamori.archivetune.together.SocialOnlineApi
import moe.rukamori.archivetune.together.SocialProfileDto
import moe.rukamori.archivetune.together.SocialUpsertProfileResponse
import moe.rukamori.archivetune.together.TogetherOnlineEndpoint
import moe.rukamori.archivetune.utils.dataStore
import java.net.InetSocketAddress
import java.net.ServerSocket

private val socialQaScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private const val NEARBY_LAN_PORT = 42117

internal fun registerSocialAndTogetherControls(application: Application) {
    val items = listOf(
        // Preview toggles (guarded cleanly via QaOverrides until social refactor merges)
        // TODO: Wire these override keys into Inbox / Invite UI once the social refactor branch merges.
        QaControlItem.Toggle(
            id = "social.preview.empty_inbox",
            category = "Social & Together",
            title = "Preview: Empty Inbox",
            description = "Override qa.social.empty_inbox (TODO: social refactor hook)",
            defaultValue = false,
            getValue = { QaOverrides.getToggle("qa.social.empty_inbox", false) },
            setValue = {
                QaOverrides.setToggle("qa.social.empty_inbox", it)
                QaEventLog.info("Social", "Preview Empty Inbox -> $it")
            },
        ),
        QaControlItem.Toggle(
            id = "social.preview.requests_one",
            category = "Social & Together",
            title = "Preview: Requests (1)",
            description = "Override qa.social.requests_count_one (TODO: social refactor hook)",
            defaultValue = false,
            getValue = { QaOverrides.getToggle("qa.social.requests_count_one", false) },
            setValue = {
                QaOverrides.setToggle("qa.social.requests_count_one", it)
                QaEventLog.info("Social", "Preview Requests (1) -> $it")
            },
        ),
        QaControlItem.Toggle(
            id = "social.preview.listening_now",
            category = "Social & Together",
            title = "Preview: Listening Now Notes",
            description = "Override qa.social.listening_now (TODO: social refactor hook)",
            defaultValue = false,
            getValue = { QaOverrides.getToggle("qa.social.listening_now", false) },
            setValue = {
                QaOverrides.setToggle("qa.social.listening_now", it)
                QaEventLog.info("Social", "Preview Listening Now notes -> $it")
            },
        ),
        QaControlItem.Choice(
            id = "social.preview.invite_card_state",
            category = "Social & Together",
            title = "Preview: Invite Card State",
            description = "Override qa.social.invite_state (LIVE vs ENDED)",
            options = listOf("DEFAULT", "LIVE", "ENDED"),
            getValue = { QaOverrides.getChoice("qa.social.invite_state", "DEFAULT") },
            setValue = { mode ->
                QaOverrides.setChoice("qa.social.invite_state", if (mode == "DEFAULT") null else mode)
                QaEventLog.info("Social", "Preview invite card -> $mode")
            },
        ),
        QaControlItem.Action(
            id = "social.action.seed_demo_npcs",
            category = "Social & Together",
            title = "Seed Demo NPCs",
            description = "Populates Aria, Dev, Mira, sample notes, and threads in memory (r8Qa only)",
            actionLabel = "Seed",
            onClick = {
                if (BuildConfig.QA_PANEL_ENABLED) {
                    InMemorySocialChatRepository.seedDemoData()
                    QaEventLog.info("Social", "Seeded demo NPCs, notes, and threads")
                }
            },
        ),
        QaControlItem.Action(
            id = "social.action.clear_demo_npcs",
            category = "Social & Together",
            title = "Clear Demo NPCs",
            description = "Clears in-memory demo NPCs, notes, and threads back to clean empty state",
            actionLabel = "Clear",
            onClick = {
                if (BuildConfig.QA_PANEL_ENABLED) {
                    InMemorySocialChatRepository.clearDemoData()
                    QaEventLog.info("Social", "Cleared demo NPCs, notes, and threads")
                }
            },
        ),
        QaControlItem.Action(
            id = "social.action.lyric_snippet_jump",
            category = "Social & Together",
            title = "LyricSnippet Tap-to-Jump Trigger",
            description = "Simulates a lyric snippet deep-jump event (TODO: player seek hook)",
            actionLabel = "Jump",
            onClick = {
                QaEventLog.info("Social", "LyricSnippet tap-to-jump triggered (t=42000ms)")
            },
        ),

        // Real Music Together Host/Guest permission controls
        QaControlItem.Toggle(
            id = "together.perm.guests_add",
            category = "Social & Together",
            title = "Host/Guest: Guests Add Songs",
            description = "Writes together_allow_guests_add_tracks",
            defaultValue = true,
            getValue = { QaOverrides.getToggle("qa.together.guests_add", true) },
            setValue = { allowed ->
                QaOverrides.setToggle("qa.together.guests_add", allowed)
                socialQaScope.launch {
                    application.dataStore.edit { it[TogetherAllowGuestsToAddTracksKey] = allowed }
                }
                QaEventLog.info("Together", "Guests add songs -> $allowed")
            },
        ),
        QaControlItem.Toggle(
            id = "together.perm.guests_control",
            category = "Social & Together",
            title = "Host/Guest: Control Playback",
            description = "Writes together_allow_guests_control_playback",
            defaultValue = false,
            getValue = { QaOverrides.getToggle("qa.together.guests_control", false) },
            setValue = { allowed ->
                QaOverrides.setToggle("qa.together.guests_control", allowed)
                socialQaScope.launch {
                    application.dataStore.edit { it[TogetherAllowGuestsToControlPlaybackKey] = allowed }
                }
                QaEventLog.info("Together", "Guests control playback -> $allowed")
            },
        ),
        QaControlItem.Toggle(
            id = "together.perm.require_approval",
            category = "Social & Together",
            title = "Host/Guest: Require Approval",
            description = "Writes together_require_host_approval_to_join",
            defaultValue = false,
            getValue = { QaOverrides.getToggle("qa.together.require_approval", false) },
            setValue = { required ->
                QaOverrides.setToggle("qa.together.require_approval", required)
                socialQaScope.launch {
                    application.dataStore.edit { it[TogetherRequireHostApprovalToJoinKey] = required }
                }
                QaEventLog.info("Together", "Require host approval -> $required")
            },
        ),
        QaControlItem.Toggle(
            id = "social.remoteconfig.chats_tab_enabled",
            category = "Social & Together",
            title = "RemoteConfig: chatsTabEnabled",
            description = "Live kill-switch override for the 4th Chats tab",
            defaultValue = true,
            getValue = {
                (QaOverrides.remoteConfigOverride.value ?: moe.rukamori.archivetune.remoteconfig.RemoteConfigManager.effectiveConfig)
                    .killSwitches.chatsTabEnabled
            },
            setValue = { enabled ->
                QaPresetCodec.updateKillSwitch { it.copy(chatsTabEnabled = enabled) }
                QaEventLog.info("RemoteConfig", "chatsTabEnabled -> $enabled")
            },
        ),
        QaControlItem.RouteJump(
            id = "social.jump_music_together",
            category = "Social & Together",
            title = "Open Music Together Screen",
            description = "settings/music_together",
            route = "settings/music_together",
        ),

        // Probes
        QaControlItem.Probe(
            id = "probe.social_dto_roundtrip_and_notes_health",
            category = "Social & Together",
            title = "Social DTO R8 Roundtrip + /notes Health",
            description = "Verifies kotlinx.serialization under R8 and checks /v1/social/notes reachability",
            run = {
                val start = System.currentTimeMillis()
                val api = SocialOnlineApi(
                    TogetherOnlineEndpoint.baseUrlOrNull(application.dataStore)
                        ?: "https://ozone-together-relay.adolf-streamx.workers.dev",
                )
                val sample = SocialUpsertProfileResponse(
                    ok = true,
                    profile = SocialProfileDto(
                        uid = "probe_uid",
                        username = "probe.user",
                        displayName = "Probe",
                    ),
                    socialToken = "probe_tok",
                )
                val encoded = api.json.encodeToString(SocialUpsertProfileResponse.serializer(), sample)
                val decoded = api.json.decodeFromString(SocialUpsertProfileResponse.serializer(), encoded)
                val dtoOk = decoded == sample &&
                    api.json.decodeFromString(SocialGetNotesResponse.serializer(), """{"ok":true,"notes":[]}""").ok
                val notesReachable = runCatching {
                    api.getNotes(socialToken = "invalid_probe_token_0000")
                    "200"
                }.getOrElse { err ->
                    if (err.message?.contains("401") == true) "401 OK (auth enforced)" else (err.message ?: "err")
                }
                val elapsed = System.currentTimeMillis() - start
                QaProbeResult(dtoOk, "dto=$dtoOk, /notes=$notesReachable", elapsed)
            },
        ),
        QaControlItem.Probe(
            id = "probe.member_set_key_sha256",
            category = "Social & Together",
            title = "memberSetKey SHA-256 Dedupe Probe",
            description = "Verifies A+B == B+A and A+B+C produces a distinct canonical SHA-256 key",
            run = {
                val start = System.currentTimeMillis()
                val ab = computeMemberSetKey(listOf("user_a", "user_b"))
                val ba = computeMemberSetKey(listOf("user_b", "user_a"))
                val abc1 = computeMemberSetKey(listOf("user_c", "user_a", "user_b"))
                val abc2 = computeMemberSetKey(listOf("user_a", "user_b", "user_c", "user_a"))
                val ok = ab == ba && abc1 == abc2 && ab != abc1
                val elapsed = System.currentTimeMillis() - start
                QaProbeResult(ok, "AB==BA:${ab == ba}, ABC==ABC:${abc1 == abc2}, distinct:${ab != abc1}", elapsed)
            },
        ),
        QaControlItem.Probe(
            id = "probe.nearby_lan_42117",
            category = "Social & Together",
            title = "Nearby LAN Port 42117 Socket Probe",
            description = "Checks whether Music Together port 42117 is bindable or actively held",
            run = {
                val start = System.currentTimeMillis()
                val status = runCatching {
                    ServerSocket().use { sock ->
                        sock.reuseAddress = true
                        sock.bind(InetSocketAddress("127.0.0.1", NEARBY_LAN_PORT))
                        "FREE (loopback bind ok)"
                    }
                }.getOrElse { err ->
                    "IN_USE_OR_BLOCKED (${err.message ?: "bind error"})"
                }
                val elapsed = System.currentTimeMillis() - start
                QaProbeResult(true, "port $NEARBY_LAN_PORT -> $status", elapsed)
            },
        ),
    )

    QaControlRegistry.registerAll(items)

    socialQaScope.launch {
        runCatching {
            val prefs = application.dataStore.data.first()
            prefs[TogetherAllowGuestsToAddTracksKey]?.let { QaOverrides.setToggle("qa.together.guests_add", it) }
            prefs[TogetherAllowGuestsToControlPlaybackKey]?.let { QaOverrides.setToggle("qa.together.guests_control", it) }
            prefs[TogetherRequireHostApprovalToJoinKey]?.let { QaOverrides.setToggle("qa.together.require_approval", it) }
        }
    }
}
