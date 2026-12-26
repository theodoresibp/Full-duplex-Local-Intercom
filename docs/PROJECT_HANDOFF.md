# Project Handoff — Full-duplex Local Intercom

Last updated: 2026-11-23

## Purpose

Native Android LAN intercom for up to 10 participants per room. It must work over an ordinary Wi-Fi router without internet access. Any participant can create a room and become host. Audio is full duplex: multiple participants can speak simultaneously; push-to-talk gates each participant's own microphone transmission.

## Product requirements

- Android only; Kotlin, Jetpack Compose, MVVM / clean architecture.
- Minimum Android 10 (API 29).
- Up to 10 participants including host.
- LAN room discovery with Android NSD/mDNS; manual IP/port fallback.
- Embedded Ktor WebSocket server on the current host for room membership and WebRTC signaling only.
- WebRTC P2P mesh audio using Opus and DTLS-SRTP; host does not relay or mix audio.
- LAN-only ICE: no STUN/TURN dependency; only host candidates should be exchanged.
- PTT by on-screen hold control; generic Bluetooth media buttons where hardware reports usable key events.
- Audio should continue with screen off through a microphone foreground service; force-stop and permission revocation are not survivable.
- Host loss recovery is best-effort until split-brain protection and real-device tests are complete.
- Five initial channels: General, Team A, Team B, Security, Emergency.
- No recording by default.

## Repository and branch

- Repository: https://github.com/theodoresibp/Full-duplex-Local-Intercom
- Main branch is the original baseline; development is on `maintenance/clean-generated-files`.
- Draft PR: https://github.com/theodoresibp/Full-duplex-Local-Intercom/pull/1
- Do not merge to main or ask the user to pull until CI is green and review is complete.
- Latest development head before this handoff refresh: `06395f2ef28d294cb42be2a88da7b2281f8d1b7d`.
- Recent development commits:
  - `06395f2ef28d294cb42be2a88da7b2281f8d1b7d` — keep a promoted/recovered host room alive if NSD advertisement fails; manual IP/port remains the fallback.
  - `bbca70c070c1760e742fc77526b9754a1debbed6` — update handoff after WebRTC peer-registration and serialized room-channel changes.
  - `0e60596bf257fd5f67abfb153720c25c77a00104` — serialize channel roster changes with other room events.
  - `523845d61b83c2be7b043207fb0660436a3b7ae8` — start WebRTC offers only after peer registration.
  - `09e0ecf519f04cd8398b1cea7f9383d03dae2372` — prevent concurrent room recovery attempts with an atomic compare-and-set guard.
  - `5756582a737adecaea1fa55d13b03f716a7ce5f0` — send local SDP before queued ICE candidates.
  - `29f17bb23b644f41a0f34af1931a35448b43175c` — install Android 17 SDK in CI
  - `b3191dc18172c24308629662c4dd03b87167ed16` — compile against Android 17

## Current implementation snapshot

- Ktor room server/client: join, room roster, channel changes, heartbeat, signaling relay.
- NSD discovery and manual join path.
- WebRTC audio mesh: one peer connection per remote member; host only forwards signaling.
- PTT toggles local outgoing audio track.
- Foreground microphone service and MediaSession handling for headset media keys are present.
- Channel selection and room UI integration are present.
- Host recovery/election logic exists but is not proven robust.

## Latest CI status / build

- Latest confirmed green CI for code changes: run `45093962949` for commit `b88f691bb8057cdbe0cbe425d52001cc9c2c9bd6`; unit tests and debug APK assembly succeeded.
- Current branch head `452dafda148ac190cb7552b55a2d6b7ea2848930` adds CI APK artifact upload and is awaiting validation (run `45139094705`).
- Artifact name: `local-intercom-debug-apk`, retention 14 days, expected file `app-debug.apk`.
- Do not treat the current branch as green until the latest head's unit-test, APK-assembly, and artifact-upload steps all succeed.
- App SDK configuration: `compileSdk = 37`, `targetSdk = 35`, `minSdk = 29`.
- CI installs `platforms;android-37.0` and `build-tools;37.0.0`.
- Required CI tasks: `:app:testDebugUnitTest` and `:app:assembleDebug`.
- Do not ask the user to pull until CI for the latest branch head is green and code review is complete.

## Review update — 2026-11-23 (CI artifact delivery)

- Latest confirmed green code CI is run `45093962949` for `b88f691bb8057cdbe0cbe425d52001cc9c2c9bd6`; both `:app:testDebugUnitTest` and `:app:assembleDebug` succeeded.
- Added `actions/upload-artifact@v4` to Android CI. On successful build, CI publishes `app/build/outputs/apk/debug/app-debug.apk` as artifact `local-intercom-debug-apk` for 14 days.
- Workflow change commit: `452dafda148ac190cb7552b55a2d6b7ea2848930`. CI run `45139094705` is queued/running for this head and must succeed before the APK artifact is available.
- Do not give the user an artifact download path until the new run succeeds and the artifact is confirmed in that run's artifacts endpoint.

## Review update — 2026-11-23 (WebRTC join ordering)

- Found an initial-join race: `KtorRoomClient.join()` started its receive coroutine before the repository created `WebRtcAudioMesh`. Existing peers could send an SDP offer immediately after a member joined; the new device could drop that offer because its mesh was still null. This could leave the peer connection unnegotiated.
- Changed the lifecycle so `join()` authenticates and stores the socket but does not consume room events yet. The repository now creates/synchronizes the audio mesh and then explicitly calls `startReceiving(room)`. Applied to all five paths: initial host socket, guest join, host signaling reconnect, participant rejoin after host handover, and promoted host socket.
- Commits: `5a87a08d137e7515edd354fc1f2f157afaf763a5` and `a56224375d531406b0e1a8d593f826e1b9bc8d61`.
- WebSocket frames received during mesh initialization remain queued in the socket's incoming channel and are processed once the receiver starts. Verify this assumption on device and through the CI build.
- Current code head before this handoff refresh: `a56224375d531406b0e1a8d593f826e1b9bc8d61`. CI for this head is pending; the previous run for `c0cb0927e5f961efbb628627400631d8a9ea4427` was still running and does not validate these changes.
- Remaining priorities: strict Wi-Fi-only ICE candidate/interface filtering; host epoch/fencing and split-brain protection; physical multi-device audio, channel, screen-off, Bluetooth and failover tests.

## Review update — 2026-11-23 (continued)

- Rechecked the live branch after the previous handoff note and found its "latest CI" and branch-head details were stale; this file is being synchronized to the actual GitHub head.
- Reviewed host promotion failure handling. Previously, a successful room-server start and host self-join could still be rolled back if the subsequent NSD advertisement threw. This is inconsistent with normal room creation, where the room remains usable and manual IP/port is offered when discovery fails.
- Fixed promotion so NSD advertisement failure is reported as a discovery warning without tearing down the recovered host. Commit: `06395f2ef28d294cb42be2a88da7b2281f8d1b7d`.
- Confirmed `findLocalAddress()` only starts a room on an active Wi-Fi transport and prefers a site-local IPv4 address. This does not yet guarantee that WebRTC host candidates are restricted to that Wi-Fi interface: `networkPreference = WIFI` is a preference, not a strict interface binding. Candidate/interface filtering remains a priority.
- Host promotion still has no room epoch/fencing token; split-brain remains possible and recovery is best-effort.
- CI run `45093387771` was still running when checked for commit `bbca70c070c1760e742fc77526b9754a1debbed6`; that run was superseded by the host-promotion fix. Check the new head's run before calling the branch green.
- Physical-device tests remain outstanding: multi-device full-duplex audio, channel isolation, screen-off, Bluetooth PTT/routing, and host handover.

## Review update — 2026-11-23

- Latest code review found a WebRTC peer-registration race: the offer coroutine could start inside `createPeer()` before `ConcurrentHashMap.computeIfAbsent` had inserted the peer. A fast remote response could then be dropped because the incoming signal worker could not find the peer. Fixed by starting the offer only after peer registration, with a per-peer atomic one-shot guard. Commit: `523845d61b83c2be7b043207fb0660436a3b7ae8`.
- Serialized server-side `CHANNEL_CHANGED` roster mutation and its room-state broadcast under `roomEventsMutex`, matching join/remove/heartbeat event ordering. Commit: `0e60596bf257fd5f67abfb153720c25c77a00104`.
- The branch head is now `0e60596bf257fd5f67abfb153720c25c77a00104`. CI run `45093289346` is in progress; do not treat the branch as green until its unit-test and APK-assembly steps succeed.
- Updated `docs/TEST_PLAN.md`: basic host-disconnect recovery exists, but recovery from transient Wi-Fi interruption remains unvalidated.
- Current remaining review priorities: strict Wi-Fi-only ICE candidate/interface handling; host-promotion rollback and split-brain limitations; Android foreground microphone service and headset routing behavior; physical-device testing. No physical audio or failover test has been run.

## Review update — 2026-11-22

- Confirmed branch head before the latest change was `5756582a737adecaea1fa55d13b03f716a7ce5f0`; CI run `44919384680` completed successfully.
- Reviewed repository recovery, foreground audio service, room server, room UI, and manifest.
- Fixed a race in `KtorRoomRepository.scheduleConnectionRecovery()`: a volatile Boolean check/set was not atomic, so simultaneous WebSocket disconnect callbacks could start multiple recovery jobs. It now uses `AtomicBoolean.compareAndSet` and resets in `finally`. It also avoids starting stale recovery if the room has already reconnected or is being left.
- New commit: `09e0ecf519f04cd8398b1cea7f9383d03dae2372`. CI for this commit is pending / must be checked.
- Confirmed current implementation still has important limitations:
  - Host election is best-effort and has no room epoch / fencing token; split-brain is possible under delayed discovery or network partition.
  - Bluetooth media-button PTT depends on device firmware delivering distinct key-down and key-up events; some headsets only send a click/toggle.
  - Android audio routing currently prefers Bluetooth, then wired/USB, then built-in speaker. Real-device microphone/earpiece routing and screen-off behavior are unverified.
  - The repository uses the active Wi-Fi transport to choose a local address, but candidate filtering and network binding still need review for strict Wi-Fi-only behavior.
- No physical multi-device audio or failover test has been run.

## Important review risks / next work

1. **Build first:** wait for the latest CI. Fix compile/test errors iteratively; never state green until both unit tests and debug APK assembly pass.
2. **Inspect WebRTC signaling:** SDP offer/answer ordering, ICE trickle before remote description, queued candidates, peer cleanup/reconnect, and behavior when multiple participants connect.
3. **ICE host filtering:** current matcher allows candidates containing `typ host`. Verify candidate parsing and whether local interface policy must be restricted to Wi-Fi; test IPv4 and IPv6 LAN cases.
4. **Host election / split brain:** current implementation sorts non-host members by ID and uses timed NSD discovery. This is not consensus and can produce races if partitions or delayed host heartbeats occur. Add a monotonically increasing room epoch / generation and authenticated takeover protocol before claiming robust failover.
5. **Recovery identity:** review preserved member IDs, join tokens, host control token rotation, room channel state, server restoration, and participants rejoining after host promotion.
6. **Foreground service:** verify Android 14+ microphone foreground service restrictions, notification permission behavior, Bluetooth routing, and cleanup paths.
7. **PTT hardware:** validate key-down/key-up behavior on actual generic Bluetooth headsets; many headsets expose only click/toggle events.
8. **Permissions:** audit manifest and runtime permission flow for microphone, foreground microphone service, notifications, Bluetooth connect, Wi-Fi/multicast and NSD requirements.
9. **Documentation:** keep README, ARCHITECTURE, NETWORK_PROTOCOL, AUDIO_ENGINE and TEST_PLAN aligned with implemented behavior. Distinguish design targets from verified results.
10. **Device tests required:** two or more Android phones on same router; simultaneous speech; channel isolation; screen off; lock screen; headset buttons; Wi-Fi client isolation; host disconnect and recovery. User has Poco F5 and Android Studio / wireless debugging available, but no real-device audio test has yet been done.

## Development workflow / handoff rules

- Commit and push coherent changes to `maintenance/clean-generated-files`.
- Before ending a work session or nearing context limits, update this file with current branch, commit SHA, tests, CI run IDs/results, changed files, known issues and exact next actions.
- Keep PR #1 as draft until review-ready.
- Never claim physical audio, Bluetooth, background, or failover tests have passed unless actually tested on devices.
- User does not need to pull locally until explicitly told that a tested milestone is ready.
- Codex or another AI can resume by reading this file, checking the latest branch commit and Actions run, then following the prioritized next-work list.

## Useful commands (on a developer machine)

```bash
git fetch origin
git checkout maintenance/clean-generated-files
git pull --ff-only
```

Build and unit tests:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

On Windows:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```


## Bluetooth PTT mode setting — 2026-11-23

- Added a persistent Bluetooth headset button mode setting to the setup screen and active-room screen.
- **Press & Hold** mode: headset media-button ACTION_DOWN starts transmission and ACTION_UP mutes.
- **Toggle** mode: first button press starts transmission; next press mutes. ACTION_UP is ignored so click-only headsets can still use the button.
- The on-screen PTT control remains Press & Hold regardless of the Bluetooth setting.
- Mode is stored in app SharedPreferences and defaults to Press & Hold. Changing the setting clears any active transmit state.
- MediaSession onPlay/onPause callbacks are also handled for headsets that dispatch transport callbacks rather than raw media-button events.
- This is implementation only; actual compatibility varies by headset firmware and still requires physical-device testing. Some headphones may consume the button for their own assistant/player and never forward an event to Android.
- Commits: service mode handling 871bfbd72ad6e25c5dd0308bf787e4078a5c2726; UI setting 51d2ab2366df9cb566b6d9146911c2fb1e0f5bc9; transmit-state reset on mode change 0e77493b77cf16942e749bf34c8b33bdd4e34a4f.
- CI for the latest feature commit is pending at the time of this note; verify the latest branch-head run before considering the feature build-verified.


## Custom Bluetooth button mapping — 2026-11-23

- Added per-device persistent keycode mappings for PTT transmit, Next Channel, and Previous Channel.
- The setup and active-room screens expose a Listen for Button dialog. A received Android media-button event is captured and assigned to the selected action.
- Mapping defaults preserve the standard headset hook and media next/previous keys. Default PTT still accepts the common headset hook / media play-pause / play / pause keycodes; a custom PTT mapping adds the selected key.
- Duplicate key assignments are rejected with UI feedback. Reset mappings restores defaults.
- Existing Press & Hold / Toggle mode applies to the mapped PTT key.
- Important platform limitation: capture only sees key events delivered to this app's active MediaSession. Headset buttons consumed by firmware, vendor apps, voice assistants, or transport callbacks that do not expose a keycode cannot be custom-mapped. Physical-device testing is required.
- Commits: mapping capture and dispatch 2fd97a806e6419e3687c10647eebceb1013b2449; fix companion-state reset d047a828e5202d12aa84c18971c79a92a125801b; mapping UI 22cdec43280519e35fa70cc7a863bd00e7e2a869; UI state refinement 8fac9a9dbcbe2dd44511a58c4cdb305b2f788ab4; duplicate prevention 7433a66ffbf73743760997ab2f46c706ac0d3407; collision feedback 74080a5a55e0b734c38076faae8dba9b2b46da68.
- CI for latest feature commits must be checked before handing off an installable APK.

- Follow-up hardening: key mappings now reject duplicate assignments; capture reports a conflict instead of replacing an existing action. Reset restores all three defaults atomically. The mapping controls are shown only inside an active room because the MediaSession capture listener is owned by the foreground audio service. Latest UI/service commits: d7d71ad3e6ba45c51904362e517dfc1039d43b73 and e54c175cadfdce1c4517d2cf21e6c7b3662ebfb8.


## User device-test update — 2026-11-25

- Latest branch head at this update: `024677cd78fbee45ac78e3fdc435080e009c178a`.
- Previous artifact-producing CI for `85b1442f0f1232a8cd2a998f9ed13f592464dcb3` succeeded (run `45152555231`); artifact `local-intercom-debug-apk` was uploaded and has since been provided to the user for initial testing.
- User confirmed two Android devices communicated successfully over the same local Wi-Fi room. One used a wired headset with inline button: Toggle PTT worked, Press & Hold did not. The other used Bluetooth TWS and on-screen PTT; TWS physical-button behavior has not yet been tested.
- Updated `docs/TEST_PLAN.md` with these real-device observations. Initial wired and Bluetooth audio paths are confirmed in this test setup, but simultaneous full-duplex, channel isolation, screen-off, Bluetooth physical-button, reconnect, and host-failover tests remain outstanding.
- Updated the active-room settings copy from “Bluetooth headset button” to “Headset physical button” because the same Android media-key mapping applies to wired inline remotes as well as Bluetooth headsets. Internal preference/API identifiers remain backward-compatible.
- Code commit for UI copy: `217b03602fc29f764df423e224a6b1c8052ae643`; test-plan commit: `024677cd78fbee45ac78e3fdc435080e009c178a`.
- CI for the latest documentation head is pending at time of handoff (run `45643136550`); CI for the UI-copy commit is running (runs `45643117348` and `45643096733`). Check latest head CI before issuing a replacement APK.
- Important behavior note: current PTT mode setting is shared for all mapped headset media keys, despite the legacy internal name `BluetoothPttMode`. Toggle is the proven setting for the user's wired inline-button test; do not assume all headsets support reliable press/release events.

## Review update — 2026-12-24 (noise suppression and AGC)

- Created isolated feature branch `feature/audio-noise-controls` from `feature/hybrid-connectivity-10-users`; do not merge without review.
- Draft PR #3: https://github.com/theodoresibp/Full-duplex-Local-Intercom/pull/3 (base: `feature/hybrid-connectivity-10-users`).
- Current feature head before this handoff note: `4152f2f88fd45cc2817d58b08564248f7abe8640`.
- Added per-device persisted audio processing preferences in `AudioProcessingSettings.kt`: Noise Suppression defaults ON; Automatic Gain Control (AGC) defaults ON.
- Added active-room UI controls for Noise Suppression and AGC. Settings are stored locally and take effect after leaving and rejoining the room because the WebRTC audio source is created with the room audio engine.
- `WebRtcAudioMesh` now passes `googNoiseSuppression`, `googAutoGainControl`, `googEchoCancellation`, and `googHighpassFilter` audio-source constraints. Hardware noise suppression is not layered on top of the software processing path.
- Important SDK limitation: current Android WebRTC integration exposes NS as enabled/disabled; no supported Java-level Low/Medium/High intensity control has been implemented. Do not show intensity presets as real until a native AudioProcessing configuration is added and tested.
- CI run `51635534794` for head `4152f2f88fd45cc2817d58b08564248f7abe8640` completed successfully: unit tests and debug APK build succeeded. Artifact `local-intercom-debug-apk`, ID `17787772612`, was downloaded and extracted to `/mnt/data/local-intercom-audio-processing/app-debug.apk` in the assistant workspace.
- No physical-device sound quality test has been performed for NS/AGC. Next test: install on POCO F5 and a second Android device; compare quiet room, AC/fan noise, nearby speech, church ambience, and soft speech. Check that NS does not clip quiet words and AGC does not pump background noise. Test with both built-in mic and wired/Bluetooth headsets.
- Do not merge PR #3 until physical audio testing and review are complete. Existing connectivity branch / PR #2 remains separate.
