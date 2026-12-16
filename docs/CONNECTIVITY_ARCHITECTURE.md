# Connectivity Architecture Decision — Church Production Intercom

Status: Accepted product direction; implementation not started.
Date: 2026-12-16
Branch: feature/hybrid-connectivity-10-users

## Product context

The app is intended for production crews in one church venue: Floor Director, camera operators, sound, multimedia, stage management, and other crew. It is not primarily a touring product.

The target is reliable, low-latency voice communication across the church building. Each crew member uses their own Android phone. No dedicated relay phone or dongle is required. The room capacity target is increased from 6 to 10 participants.

## Accepted connectivity policy

Decision A — the church Wi-Fi remains the preferred and primary transport.

Connection priority:

1. **Church Wi-Fi / same LAN** — preferred for normal operation. Room discovery and signaling use the local network; WebRTC audio uses direct LAN peer connections.
2. **Phone-to-phone direct link** — optional fallback/standalone mode when the router/LAN is unavailable. Investigate Wi-Fi Aware first and Wi-Fi Direct as a compatibility alternative. This is not assumed to provide multi-hop routing.
3. **Internet transport** — fallback when local connectivity cannot connect the crew and usable internet is available. This requires cloud-reachable room coordination/signaling and a media relay architecture; it cannot be achieved by simply changing the current LAN WebSocket address.

The app should detect network changes and attempt recovery/path migration automatically where technically possible. A short audio interruption may occur during path changes; seamless handoff is a goal, not a current guarantee.

## Important distinction: direct links vs multi-hop mesh

Wi-Fi Aware and Wi-Fi Direct can establish direct device-to-device links on supported Android hardware. Neither automatically creates a multi-hop mesh in which an ordinary phone forwards other phones' audio.

A phone-as-relay design would require custom routing, forwarding, loop prevention, duplicate suppression, hop limits, route health checks, and battery/thermal controls. Since no dedicated relay devices are desired, multi-hop relay is a research item and must not be represented as an already-supported capability.

The first standalone milestone should prove a direct connection between two compatible phones without a router. Multi-hop forwarding is considered only after compatibility and power tests.

## Audio topology and capacity

Current implementation:
- One WebRTC PeerConnection per remote room member.
- Each participant sends one audio track directly to every other participant.
- The host relays signaling and maintains membership; it does not relay audio.
- At 10 members, each phone would maintain up to 9 peer connections and the room would have up to 45 pairwise connections.

Decision:
- Preserve direct WebRTC audio mesh for the first LAN scaling experiment, but do not assume it will perform acceptably at 10 devices.
- Benchmark 2, 4, 6, 8, and 10 real Android devices, including simultaneous speakers, CPU, battery, thermal state, packet loss, jitter, and end-to-end latency.
- If 10-member LAN mesh is unstable, evaluate a local audio relay/SFU design. This changes the host's role and must be measured for single-point-of-failure and bandwidth impact.
- For internet fallback, prefer an SFU-based topology over a 10-member full mesh. A TURN server alone is a connectivity relay, not a selective forwarding mixer; it does not replace an SFU for scalable group distribution.

## Room and signaling authority

The current room coordinator is an embedded Ktor WebSocket server on the host phone. It is LAN-only and is a dependency for room membership and WebRTC signaling.

Before internet fallback can be delivered, introduce a transport-neutral room/signaling interface and a cloud-reachable coordination service. Room identity, membership, invitations, authentication, and channel state must survive transport changes. The room coordinator must not be assumed to be the audio path.

Host loss and split-brain protection remain separate reliability work. The current best-effort host election is not sufficient evidence of seamless coordinator failover.

## Channel and production workflow

Keep the existing room/channel model initially. The production-oriented channel presets and role assignments can be developed separately from transport:
- Production / All Crew
- Camera
- Audio
- Multimedia
- Stage

Do not hard-code role membership as an authorization boundary until server-side channel permissions are implemented. Existing receiver-side track muting is not cryptographic channel isolation.

## Staged implementation plan

### Phase 0 — architecture and compatibility audit
- Inventory current Android network binding, NSD discovery, Ktor signaling, ICE candidate filtering, WebRTC lifecycle, and host recovery.
- Verify Wi-Fi Aware and Wi-Fi Direct support on target phones, including POCO F5 and at least one other Android model.
- Define a transport-neutral connection state model and diagnostics.

### Phase 1 — LAN capacity to 10
- Raise room capacity and all related validation/UI/discovery metadata from 6 to 10.
- Add tests for capacity, roster updates, and concurrent joins.
- Measure WebRTC mesh scaling before deciding whether LAN SFU/relay is necessary.

### Phase 2 — network resilience on church Wi-Fi
- Detect Wi-Fi changes, loss of LAN reachability, and reconnection.
- Rebuild signaling and peer connections safely.
- Add visible transport and quality status.
- Test across multiple access points on the same church network; confirm client isolation and multicast settings are compatible.

### Phase 3 — direct phone-to-phone mode
- Add capability detection for Wi-Fi Aware and/or Wi-Fi Direct.
- Implement two-device direct link first, then evaluate group formation.
- Do not promise multi-hop until a separate forwarding prototype passes real-device tests.

### Phase 4 — internet fallback
- Add cloud room coordination/signaling and authentication.
- Add an SFU media service for internet group audio.
- Implement transport selection/recovery and test Wi-Fi-to-internet and internet-to-Wi-Fi transitions.
- Define hosting, operating cost, privacy, and availability before production deployment.

## Non-goals and constraints

- No dedicated relay phone or dongle is required for the target design.
- No cloud dependency for normal same-LAN church operation.
- No claim of seamless switching until measured on real devices.
- No recording by default.
- Android only for the current project.

## Current implementation gaps discovered during audit

- `RoomRules.MAX_MEMBERS` is currently 6.
- `WebRtcAudioMesh` creates one direct PeerConnection per remote member.
- ICE configuration has no STUN/TURN servers; it prefers Wi-Fi and filters candidates to host candidates.
- `KtorRoomRepository` currently requires a local Wi-Fi IPv4 address to create a room.
- NSD/mDNS discovery and embedded Ktor signaling are LAN-scoped.
- There is no cloud signaling service, SFU, or internet fallback.
- Wi-Fi Aware / Wi-Fi Direct APIs are not currently integrated.
- Existing docs and UI text still describe a six-person private LAN room and must be updated as each phase lands.

This document records the agreed direction only. It does not claim that any of the new connectivity modes or 10-person capacity are implemented.
