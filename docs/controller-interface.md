# Control protocol v1

This is a small fixed-function controller contract, not a dashboard or scripting format. Reuse the
`controller-core` Android library and the watch source, implement `ControlHost`, and build the watch
with the same application ID and signing certificate as your own Android host. One shared watch
binary serving unrelated host packages would need a separate phone bridge and is not implemented.

## Host integration

Implement `status`, `adjust(channel, direction, linked)`, `mute(value)`, and `playback(value)`.
Execute these operations and `ControlEngine.handle` on one application thread. Supply a monotonic
millisecond clock, unpredictable token generator, and opt-in enabled callback. Start disabled until
application initialization completes. Call `revoke` whenever control permission or name visibility
changes. Existing host power limits must remain authoritative. `linkedPowers` computes equal bounded
movement using the tapped channel's step; commit both returned powers atomically in host state.

The working `HowlControlHost` adapter reuses `RequestHandler.buildStatusResponse`, `MainOptions`
and `Player`. `FakeHost` in the core tests demonstrates a second in-memory host. No waveform or
activity implementation is embedded in the watch or shared contract.

## Transport and messages

- Advertise Data Layer capability `control_host_v1` on the phone.
- Receive JSON UTF-8 messages at `/control/v1/request`; respond to their source node at
  `/control/v1/response`. Limit received payloads to 8192 bytes before decoding.
- Use `MessageClient`, never persistent `DataItem` storage for commands. There is no command
  persistence, retry queue, background work queue, or automatic mutation retry.
- Data Layer authenticates matching package IDs/certificates. The protocol binds its active session
  to the source node. No bearer API key is transmitted or network remote-access permission required.
- The sample watch selects one reachable matching host, preferring a nearby node. The engine supports
  one active controller session; opening another replaces the previous session.

`ControlRequest` fields: `id` (unique request ID), `version` (1), `session` (fresh random client session
ID), `sequence` (increasing nonnegative number within that session), `grant` (phone token), `command`
(`OPEN`, `STATUS`, `ADJUST`, `MUTE`, `PLAYBACK`, `CLOSE`), `channel` (0=A or 1=B), `direction` (-1 or 1),
`linked` (boolean), and `value` (explicit boolean for mute/playback). Never send toggle operations.
IDs and tokens are at most 80 characters. Unknown JSON fields are ignored for forward compatibility;
unknown commands or malformed payloads are discarded.

`ControlResponse` echoes `id`, `version` and `session`, and includes a session-local increasing
`revision`, a fresh `grant`, `status`, and optional generic `error` code. Status contains A/B
`power`, `limit`, `step`; `muted`, `playing`, `ready`, `autoIncrease`, `positionSeconds`; optional
`appName` / `activityName`; and capability names (`adjust`, `linked`, `mute`, `playback`). Hosts
implement all four v1 capabilities. Omit names unless the user explicitly enables them.

Example adjustment after opening a session and receiving a grant:

```json
{"id":"unique-command","version":1,"session":"fresh-session","sequence":2,"grant":"phone-issued-token","command":"ADJUST","channel":0,"direction":1,"linked":true}
```

## Ordering and failures

The host caches up to 128 request/response pairs per active session. An exact duplicate returns its
original response; ID reuse with different content is rejected. Commands have a monotonically
increasing sequence barrier. Status polls do not advance that barrier. A higher-sequence Stop or
Mute invalidates older delayed mutations and clears outstanding grants.

Each grant expires after three seconds according to the **phone's monotonic clock** and authorizes
one mutation. Up to eight unexpired grants are retained. No synchronized wall clock is assumed.
Explicit Stop/Mute need a valid session but no grant, so stale feedback does not block these attempts.
Play/Unmute/increases/decreases need a fresh single-use grant. Closing, revoking, or replacing a
session invalidates its grants and command history. Host process death also discards them.

Client feedback expires conservatively three seconds after the corresponding request was sent,
not three seconds after a delayed response arrives. Accept only responses for known outstanding
request IDs in the current session and only newer snapshot revisions. Allow one ordinary mutation
in flight, discard extra taps, and debounce ordinary taps by 300ms. Stop/Mute may supersede pending
commands. A mutation without acknowledgement is **unconfirmed**, never presumed failed or retried;
require a new status request before enabling adjustments. Poll once per second only while visible.

Errors are generic codes: `version`, `invalid`, `disabled`, `session`, `sequence`, `id_conflict`,
`expired`, `not_ready`, `unavailable`. Transport send success is not application acknowledgement.
Reconnect with a new session and fresh snapshot; never replay old commands. Leaving the watch or
losing its connection leaves phone playback unchanged. The contract confirms host state, not
physical output or guaranteed emergency delivery.
