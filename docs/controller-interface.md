# Control protocol v1

## Optional page capabilities (watch version 2)

The existing `/control/v1` paths, JSON version and four base capabilities stay compatible.
New hosts may implement `ExtendedControlHost` and advertise `activities`, `sleep_timer`,
`recent_files`, `seek`, `generator`, `activity_probability`, `display_mode`, and/or `swap_channels`. Clients must not send an extension command unless
the corresponding capability is advertised. Older watches ignore added response fields; newer
watches retain the original power controls with older hosts and explain unsupported pages.
This remains a fixed-function interface, not a dashboard description or arbitrary preference API.

Additional request fields are `target` (source/catalogue kind), `item` (opaque host-issued ID),
`offset` (catalogue offset), and `minutes` (timer duration). Added commands:

| Command | Arguments and behavior |
| --- | --- |
| `CATALOG` | `target`: `activities` or `files`; `offset`: 0..1000. Read-only. Return the whole bounded catalogue where its serialized envelope fits 8192 bytes; otherwise supply `nextOffset` and have the client fetch/merge remaining pages automatically. Hosts may return up to 80 entries per chunk. |
| `SELECT_ACTIVITY` | `item`: opaque activity ID. Updates the prepared/current activity without selecting its source. |
| `RESTART_ACTIVITY` | Restarts the prepared/current activity; never selects or starts its source. |
| `SOURCE_PLAYBACK` | `target`: `activity` or `generator`; explicit `value`. Play selects and starts that source; Pause affects it only if it is the active source. |
| `SLEEP_TIMER` | `minutes`: 1..300 starts/replaces a phone-owned countdown; 0 cancels. Never starts playback. |
| `LOAD_FILE` | `item`: opaque recent-file ID. Loads stopped; no implicit Play. |
| `SEEK` | `direction`: -1/+1, seeking ten seconds within the active source's bounds where supported. |
| `GENERATOR_RANDOM` | Randomizes the configured generator once without selecting its source. |
| `GENERATOR_AUTO` | Explicit `value` for automatic parameter changes. |
| `GENERATOR_SPEED` | `channel`: 0/1; `direction`: -1/+1. Moves that channel 0.1 repetitions/sec within host limits. Power linking does not apply. |
| `ACTIVITY_PROBABILITY` | Optional `activity_probability` capability; integer `percent`: 0..100, mapped to the phone's 0.00..1.00 preference. Explicitly sets and saves the value without starting, switching or restarting playback. |
| `DISPLAY_MODE` | Optional `display_mode` capability; `displayMode`: `DISCREET`, `TEMPORARY` or `ALWAYS`. Sets the phone-owned watch-name policy. Requires a fresh single-use grant. Temporary disclosure requires an active watch page. |
| `SWAP_CHANNELS` | Optional `swap_channels` capability and `ChannelSwapHost`; explicit boolean `value`. Sets the existing phone signal-swap state. Requires a fresh single-use grant. Never treat a duplicate as a second toggle. |

Status adds `source` (`activity`, `generator`, `file`, or `other`), optional `durationSeconds`,
`seekable`, opaque `activityId`, optional `generator` (A/B speeds, automatic flag, speed bounds),
and optional `sleep` (selected minutes, remaining seconds or null, expired flag).
Catalogue responses add `catalog`: kind, items (ID, stable anonymous alias, optional name,
availability), and optional `nextOffset`. Do not put URIs, paths or descriptive enum IDs into
anonymous entries. The normal 8192-byte message limit still applies.

All new mutations require fresh single-use grants and follow the existing sequence, debounce,
duplicate and no-retry rules. Read-only catalogue requests do not advance the mutation barrier.
Added errors are `unsupported`, `file_access`, `view` and `too_large`; never put private filenames into errors.
Hosts increment `authorizationEpoch` on timer expiry or an equivalent host-side stop. The engine
evaluates status and clears previous grants/cached responses when this changes, preventing a
previously authorized delayed Play from undoing the stop.

The watch saves only its Link preference, scoped to the paired phone node, outside session state.
Restoring this preference sends nothing. Phone-owned toggles always come from fresh status;
there is no state-restoration command. Catalogues and names are cleared when a session closes or
is revoked. Privacy changes invalidate older grants and cached responses.

## Watch presentation (version 3 extensions)

Status may add `activityProbability` (integer hundredths), `display` (mode and
`temporaryAvailable`) and `catalogRevision`. Refresh catalogues when their revision changes.
Requests include `page` (-1 when no page is visible, otherwise 0..4), a random `view` token and
monotonically increasing `viewRevision`. Change the token/revision on every page transition,
including leaving the visible UI, and include that context in subsequent polls and commands. A watch pager changes the view only when a different page settles, not on every touch or cancelled swipe.
Hosts implementing `WatchOptionsHost` reject previous-view packets and close the presentation
lease on session closure/revocation. Clients reject previous-view responses and clear descriptive
labels on explicit hiding, real disconnect or display-lease expiry; temporary names are masked in transit, while explicitly selected ALWAYS names may remain visible.

The phone persists DISCREET or ALWAYS; TEMPORARY exists only for the current connected watch
page. Its display lease expires without a heartbeat within fifteen seconds. Leaving the page, backgrounding,
disconnect or phone-process death returns temporary disclosure to DISCREET. ALWAYS remains saved
but labels are sent only for an active page. The phone can set the same policy; showing its
settings row is conditional on paired-watch control being enabled. Retired name switches do not
migrate into permanent disclosure. Paths/document URIs never appear in watch messages.

## Swap and progress (watch version 4)

Status may add nullable `swapped` and `playbackRate`. Advertise `swap_channels` only when the
host implements explicit state assignment and reports its confirmed swap state. An absent
capability/state disables this action on the watch; no local Swap setting is replayed on reopen.

`playbackRate` is file-time seconds per elapsed second for a time-based playhead. Omit it for
tick-based recording clocks or when no trustworthy rate is available. Position/duration/rate
snapshots remain authoritative. Display-only clients may advance the position using their local
monotonic clock until feedback becomes stale, clamp to valid bounds, and replace the anchor on
every accepted snapshot. Unknown/nonpositive duration means remaining time/percentage unavailable.
View changes, stale responses and unknown rates must not invent continuing playback. This adds
no progress commands or polls; the existing visible-session status cadence/freshness is retained.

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
`expired`, `not_ready`, `unavailable`, `unsupported`, `file_access`. Transport send success is not application acknowledgement.
Reconnect with a new session and fresh snapshot; never replay old commands. Leaving the watch or
losing its connection leaves phone playback unchanged. The contract confirms host state, not
physical output or guaranteed emergency delivery.

## Optional playback_controls capability

AUTO_INCREASE uses an explicit value boolean. SEEK_POSITION uses item=sourceToken and
positionPermille in 0..1000; PLAYBACK_SPEED uses item=sourceToken and percent in 25..400,
in multiples of 25. Status adds optional sourceToken and playbackSpeedPercent. Tokens are opaque
and change when the loaded file instance changes; no document names or paths are exposed.
Both host and engine validate bounds/token. Seek also requires finite positive duration and
seekability. A slider previews locally and commits once on release; stale/file changes cancel
the gesture. These commands never start playback, restore state or retry after reconnect.

## Sleep fade status

SleepStatus adds optional fading=false for compatibility. The phone owns the final-ten-second
smoothstep amplitude envelope and original deadline; no watch ticks, power commands or replay
queue implement the fade. Expiry stops and invalidates old grants. Cancelling/replacing during
fading also stops and invalidates grants before any gain can return. Power settings stay intact.

## Optional output connection and display continuity

Capability `output_connection` adds `outputs` status entries: opaque `id`, generic `label`,
`state` (disconnected/scanning/connecting/setting_up/connected), `canConnect`, optional battery
percentage and a bounded user-facing error. Command `OUTPUT_CONNECTION` uses `item` for that
configured output handle and `value` for the desired connected state. It never toggles, selects
an arbitrary device or starts stopped playback. Handles change with output instances/process
restart; unknown handles are rejected. Disconnect is a priority action that invalidates older
connect grants; Connect needs ordinary fresh authorization. Old hosts omit the capability.

The three-second command grant is independent of a fifteen-second display/privacy lease. Never
extend mutation validity because a late response arrived. Keep numeric snapshots and safe list
rows visible while refreshing. Stage list chunks per catalogue revision and current view, then
replace atomically. Matching overtaken list envelopes may fill a cache without replacing newer
status/grants; old-view and old-privacy-revision replies cannot restore disclosure. Explicit hiding,
disconnect, close and display lease expiry redact names. Temporary disclosure still ends on page
departure; Always Show is persisted. None of these caches may replay commands on reconnection.
