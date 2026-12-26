# MGOnAir — Full-duplex Local Intercom

Native Android intercom for a private Wi-Fi LAN, designed for up to ten participants per room. No cloud service, account, STUN, or TURN server is required for the intended same-LAN setup.

## Implemented

### Room management and discovery
- Any device can create a room and become its host.
- Embedded Ktor WebSocket server for room membership and signaling.
- Android NSD/mDNS discovery, with manual IP/port join fallback.
- Random 256-bit room session token; ten participants maximum including host.
- Host-generated QR invitation and shareable `localintercom://join` deep link; invite data pre-fills the manual join fields while still requiring a participant display name and an explicit Join tap.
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
- Hold-to-talk gates the local microphone track. Multiple participants can talk simultaneously.
- Microphone foreground service keeps the active session alive while the screen is off.
- Android MediaSession handles supported Bluetooth headset media-button press/release events as PTT; media next/previous keys cycle through channels.
- Audio routing prefers a connected Bluetooth communication headset and falls back to the phone speaker.

## Not yet implemented or physically validated

- Room persistence, account identity, microphone level metering, per-participant speaking activity, incoming audio metering, and a standalone microphone test are not yet implemented. QR invitations and custom-scheme deep links are now implemented in the host UI; physical scan/open validation remains pending.
- Toggle-to-talk fallback for headsets that do not expose reliable press/release events.
- Physical validation on two through ten Android devices, including host handover, screen-off operation, Bluetooth reconnect, latency, packet loss, battery, and thermal behavior.
- CI build/test status is not a substitute for real-device audio testing.

A basic deterministic host handover is implemented: clients monitor the host heartbeat, elect participants in stable member-ID order, restore the room roster on the elected device, and reconnect through NSD. This flow is not yet physically validated and depends on local multicast discovery.

The current WebSocket signaling endpoint uses `ws://` on the local network; the session token is therefore not encrypted at the signaling layer. Use only a trusted Wi-Fi network and do not expose the host port to an untrusted network. WebRTC media itself is protected by DTLS-SRTP.

## Requirements

- Android minimum SDK: API 29 (Android 10).
- Kotlin, Jetpack Compose, MVVM, Ktor, coroutines, and WebRTC Android SDK.
- Router/AP must allow client-to-client traffic; disable AP/client isolation.
- Discovery requires mDNS/multicast. Manual IP join remains available if multicast is blocked.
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

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Network and signaling protocol](docs/NETWORK_PROTOCOL.md)
- [Audio engine](docs/AUDIO_ENGINE.md)
- [Test plan](docs/TEST_PLAN.md)
