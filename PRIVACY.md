# OzonePlayer Privacy Notice

**Last updated: 19 December 2026**

OzonePlayer is an Android music player. This notice explains what information the app may store on your device, what information may be sent to other services when you use optional online features, and how you can manage that information.

This notice describes the app's current implementation. Features and integrations can change between releases, so check this page again after major updates.

## 1. Privacy at a glance

- Core library and playback information is generally stored locally on your device.
- OzonePlayer does not operate an advertising network and the current Android build configuration does not include mobile advertising SDKs, third-party analytics SDKs, or automatic crash-reporting SDKs.
- OzonePlayer does not intentionally sell personal information.
- Optional online features communicate with the service needed to provide that feature. Those services may receive request data, identifiers, account/session values, or media metadata as described below.
- OzonePlayer does not control how independent third-party services collect, use, or retain information they receive. Their own privacy policies and terms apply.
- Android backup or device-transfer features may copy eligible app databases and preferences, depending on your device and system settings.

## 2. Information stored on your device

Depending on the features you use, OzonePlayer may store the following within the app's private storage:

| Information category | Examples | Purpose |
| --- | --- | --- |
| Music library | Song, artist and album metadata; playlists; liked state; download state; audio-format metadata | Display and manage your music library |
| Playback information | Play time and playback event records | Playback statistics and listening history |
| Search and lyrics | Search queries, cached lyrics and romanization data | Search history and lyrics features |
| App preferences | Language, country, interface, audio, cache, proxy and feature settings | Remember your configuration |
| Optional integration data | Tokens, session values, account identifiers or credentials for integrations you enable, such as YouTube, Spotify, Qobuz, Last.fm, ListenBrainz, Discord or Together | Authenticate and operate the selected integration |
| Cached content | Album artwork, stream/cache data and downloaded content | Playback, display and offline features |

The exact information stored depends on the app version and the features you enable. Some optional integrations require account or session information. Such values are stored locally by the app so the integration can work; they are not a statement that OzonePlayer itself operates those third-party accounts.

## 3. Information sent to online services

When you use online features, the app may send requests to external services. The information sent depends on the feature and the service. Examples include:

| Service or feature | Information that may be sent | When |
| --- | --- | --- |
| YouTube / YouTube Music | Search terms, media and playlist requests, and relevant signed-in session values such as cookies, visitor data, sync identifiers or token values | When browsing, streaming, syncing or signing in |
| Qobuz | Track search metadata, playback or download requests, and the API/authentication values required by the integration | When using Qobuz streaming or downloads |
| Spotify | Track matching and library-sync requests, like/unlike actions, and OAuth token values | When using Spotify-related integration features |
| Audio recognition (ShazamKit) | Audio or audio-derived recognition data required by the recognition feature | When you actively use track recognition |
| Lyrics providers, such as LRCLIB and BetterLyrics | Song title, artist, duration and related track identifiers | When requesting lyrics |
| Canvas/visualizer services | Track, artist and album metadata or artwork references | When requesting supported visualizer content |
| Last.fm | Track/artist metadata and Last.fm session information | When scrobbling is enabled |
| ListenBrainz | Playback/scrobble metadata and the token used for the integration | When ListenBrainz sync is enabled |
| Discord Rich Presence | Current track information and the authorization values needed by the integration | When Discord Rich Presence is enabled |
| GitHub | App update-check requests and release metadata | When checking for updates |
| Together | Display name, client/session identifiers, playback state and queue actions | When hosting or joining a shared listening room |

These services are operated independently of OzonePlayer. A service may process request information under its own terms, privacy policy, and retention practices. Review the relevant provider's documentation before enabling an integration.

OzonePlayer does not claim that information sent to these providers is private from those providers. For example, a lyrics provider needs track metadata to find lyrics, and a scrobbling provider receives the listening metadata required for scrobbling.

## 4. Android permissions

The app declares permissions for the following purposes. Android may ask for some permissions at runtime, and availability can vary by Android version.

| Permission | Purpose |
| --- | --- |
| `INTERNET` | Connect to online music sources, lyrics, integrations, update services and other network features |
| `POST_NOTIFICATIONS` | Show playback and download notifications |
| `ACCESS_NETWORK_STATE` | Check network connectivity |
| `READ_MEDIA_AUDIO` | Access local audio files on supported Android versions |
| `READ_EXTERNAL_STORAGE` | Support local audio access on older Android versions |
| `RECORD_AUDIO` | Support the optional audio-recognition feature |
| `BLUETOOTH_CONNECT` | Communicate with Bluetooth audio devices and supported playback controls |
| `RECEIVE_BOOT_COMPLETED` | Restore supported playback-related behavior after device restart |
| `WAKE_LOCK` | Keep playback active when the screen is off |
| Foreground-service permissions | Support background media playback and supported data-sync operations |

Granting a permission allows the related Android capability; it does not mean every related feature is continuously active. You can review or revoke app permissions in Android Settings, although doing so may disable the associated feature.

## 5. Backups, device transfer and retention

OzonePlayer supports Android backup/device-transfer behavior. Depending on Android settings and backup rules, eligible local databases and app preferences may be included. Streaming caches and download-cache directories are configured for exclusion from standard backup rules.

The app also provides a manual backup export. When you explicitly start that feature, it creates an archive containing app settings and database information. Keep that archive secure: it may contain personal library/history information and settings for integrations.

App data generally remains on the device until you clear it, remove relevant items, clear the app's storage, or uninstall the app. Data copied to an Android backup or a manual export may remain in that backup until you delete it through the relevant system or storage service.

## 6. Security

OzonePlayer stores its local app data in Android's app-private storage. The current implementation does not provide custom encryption-at-rest for its local databases or stored integration values. Protect your device with its screen lock and keep Android and OzonePlayer up to date.

The app's network configuration permits cleartext traffic for supported local proxy and self-hosted network setups. This means you should only configure trusted endpoints. Public services should use HTTPS where supported by those services.

No software or network transmission can be guaranteed completely secure.

## 7. Your choices

You can manage your use of data and integrations by:

- Turning off optional online integrations or signing out of them in the app, where those controls are available.
- Disabling features such as scrobbling, shared listening or visualizer requests that send data to external services.
- Using the app's available history controls to pause or clear listening/search history.
- Reviewing OzonePlayer's Android permissions in system Settings.
- Clearing app storage or uninstalling the app to remove local app data from the device.
- Deleting manual backup archives and managing Android backups separately.

Revoking a permission or disabling an integration may prevent the related feature from working. Information already received by an independent third-party service is subject to that provider's own policies; disabling the feature in OzonePlayer does not necessarily delete information previously sent to that provider.

## 8. Ads and analytics

The current Android build configuration does not include mobile advertising SDKs, third-party analytics SDKs, or automatic crash-reporting SDKs. OzonePlayer does not display in-app third-party advertisements in the current build.

This statement is about the current app build, not about Android, your device manufacturer, your network provider, or any third-party service that you choose to access through the app.

## 9. Children's privacy

OzonePlayer is a general-purpose music player and is not designed to collect personal information from children. If you are a parent or guardian and have a concern about information handled by an optional integration, please contact the relevant service provider and OzonePlayer using the contact details below.

## 10. Changes to this notice

This notice may be updated when app features, integrations, permissions or data practices change. The date at the top indicates the latest revision. Material changes should be reflected in this document before or alongside the relevant app release.

## 11. Contact

For privacy questions, corrections or requests relating to OzonePlayer, contact:

- **Developer:** Aswadh Krishna
- **Email:** [aswadhkrishna22@gmail.com](mailto:aswadhkrishna22@gmail.com)
- **Repository:** [github.com/aswadhkrishna/OzonePlayer](https://github.com/aswadhkrishna/OzonePlayer)
- **Issue tracker:** [github.com/aswadhkrishna/OzonePlayer/issues](https://github.com/aswadhkrishna/OzonePlayer/issues)

Please do not post passwords, access tokens, cookies, or other secret account information in public GitHub issues.
