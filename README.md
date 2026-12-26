# MGOnAir — Full-duplex Local Intercom

Intercom for the GKJ Gandaria multimedia team on a private Wi-Fi LAN, designed for up to ten participants per room. Android app plus an optional PC local host with an iPhone/iPad web guest. No cloud service, account, STUN, or TURN server is required for the intended same-LAN setup.

## Download

- Android: download the signed release APK from the [GitHub Releases page](https://github.com/theodoresibp/Full-duplex-Local-Intercom/releases) (latest: **MGOnAir 0.2.5**). Install it directly; if an old debug build refuses to update, uninstall it first.
- iPhone/iPad: no install. Run the PC local host in [`server/`](server/README.md), then scan the QR code on its operator page with Safari.

## Implemented

### Room management and discovery
- Any device can create a room and become its host.
- Embedded Ktor WebSocket server for room membership and signaling.
- Android NSD/mDNS discovery ("Rooms nearby"). Joining is deliberately simple: pick the room from the nearby list, or scan the host QR code. There is no session token and no manual IP form; anyone on the local network with the app or the QR can join, and the host controls the room.
- Ten participants maximum including host.
- Host-generated QR invitation and shareable `localintercom://join` deep link; scanning opens an "Invitation received" card that still requires a participant display name and an explicit Join tap.
- Participant roster cards show display name, host role, current channel, and connected presence.
- MGOnAir launcher icon (GKJ Gandaria emblem) and app label.
- Versioned room snapshots, member join/leave updates, and host heartbeat.
- The host opens a local signaling connection too, so it participates in the same peer mesh as guests.

### Audio and channels
- WebRTC peer-to-peer audio mesh: one direct connection per remote participant (up to nine per device).
- Audio is sent directly between devices; the host does not relay or mix media.
- DTLS-SRTP protects WebRTC media. ICE is configured without STUN/TURN for same-LAN host candidates.
- Five logical channels: General, Team A, Team B, Security, and Emergency.
- Channel selection is shared through room state; remote tracks outside the selected channel are muted locally.
- Three talk modes: Press & Hold, Toggle, and Auto (microphone always open while in the room, works with the app minimized/screen off; use earphones to avoid feedback). Multiple participants can talk simultaneously.
- Noise reduction: hardware noise suppressor, WebRTC suppression/echo cancellation, and an adaptive voice gate that mutes background sound below speech level.
- Microphone foreground service keeps the active session alive while the screen is off.
- Android MediaSession handles Bluetooth headset buttons as PTT, including AVRCP play/pause/next/previous from earbuds; buttons can be remapped in the app (volume buttons are system-handled and cannot be mapped). Auto mode covers earbuds whose button is not detectable.
- Audio routing prefers a connected Bluetooth communication headset and falls back to the phone speaker.

## Not yet implemented or physically validated

- Room persistence, account identity, microphone level metering, per-participant speaking activity, incoming audio metering, and a standalone microphone test are not yet implemented.
- Physical validation on two through ten devices, including host handover, Bluetooth reconnect, latency, packet loss, battery, and thermal behavior. Mic/speaker audio, Auto mode with screen off, and room creation were device-tested by the team on 2026-12-26; the PC host + iPhone web guest two-way audio test is still pending.
- CI build/test status is not a substitute for real-device audio testing.

A basic deterministic host handover is implemented: clients monitor the host heartbeat, elect participants in stable member-ID order, restore the room roster on the elected device, and reconnect through NSD. This flow is not yet physically validated and depends on local multicast discovery.

The Android signaling endpoint uses `ws://` on the local network and rooms have no join token by design, so use only a trusted Wi-Fi network and do not expose the host port to an untrusted network. WebRTC media itself is protected by DTLS-SRTP. The PC host serves the iPhone web guest over HTTPS with a local mkcert certificate; see [`server/README.md`](server/README.md).

## Requirements

- Android minimum SDK: API 29 (Android 10).
- Kotlin, Jetpack Compose, MVVM, Ktor, coroutines, and WebRTC Android SDK.
- Router/AP must allow client-to-client traffic; disable AP/client isolation.
- Discovery requires mDNS/multicast; if multicast is blocked, join by scanning the host QR code instead.
- Microphone permission is requested before creating or joining a room.

## Build and test

The repository includes `gradlew` and `gradlew.bat` bootstrap scripts. The first run downloads the pinned Gradle distribution from the official Gradle distribution host.

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

On Windows:

```bat
gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

You can also open the project in Android Studio and run the same Gradle tasks.

Release builds are signed in GitHub Actions from repository secrets; every push uploads a `mgonair-release-apk` artifact, and published versions are attached to [GitHub Releases](https://github.com/theodoresibp/Full-duplex-Local-Intercom/releases).

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Network and signaling protocol](docs/NETWORK_PROTOCOL.md)
- [Audio engine](docs/AUDIO_ENGINE.md)
- [Test plan](docs/TEST_PLAN.md)
