# Paired watch controller (version 8)

This contribution adds a generic **Control** Wear OS app and a phone adapter within Howl.
It uses Wear OS Data Layer and Google Play services. Bluetooth can carry the connection;
messages may also use an end-to-end encrypted Google relay. It is not guaranteed strictly local.
No additional phone companion, HTTP listener, API key or local-network server is required.
Phone support targets Android phones across manufacturers. The phone build minimum is API 26
(Android 8.0); the watch minimum is API 30 (Wear OS 3). Compatible Google Play services and the
watch's own phone-pairing requirements also apply; for example, Pixel Watch 4 requires Android
11 or newer. Build minimums do not establish compatibility with every device. See
[Data Layer requirements](https://developer.android.com/training/wearables/data/overview) and
[watch-specific pairing requirements](https://support.google.com/googlepixelwatch/answer/12652073).
Apple Watch is outside scope. Device names in verification records identify test setups only.

## Watch-only version 8 update

Uses the existing v1 phone interface: no new command, phone build or phone regression test is
required. Watch timer presets are 15, 30, 60, 90, 120, 180, 240 and 300 minutes in two columns.
Choosing or adjusting a duration is local; only explicit Start/Replace sends it to the phone.
The existing phone timer already accepts 1–300 minutes. Phone preset buttons remain unchanged.

Buttons retain their confirmed colors during brief feedback/authorization changes, while their
real disabled semantics and the client's three-second command gate remain immediate. After
eight seconds without an accepted reply, the watch uses the normal unavailable appearance.
Stop/Mute behavior, catalogue privacy leases and no-replay safeguards remain unchanged. Static
unavailability (such as an unsupported feature) remains visibly disabled. Response-time jitter
is excluded from screen state; local progress ticks are produced only on the Player page.

Wear service clients and saved preferences initialize off the main thread after the initial
control frame. Clients are reused on reopen. The launch theme shows a static Control icon on
black, and the control layout can render placeholders without a phone reply. No new dependency,
phone companion, transport, permission, protocol version or signing identity is introduced.
Physical-watch startup and button stability still require acceptance testing; emulator timings
are comparative diagnostics, not a guarantee for a device.

## Controls

Swipe inside the display to move through Power, Activity, Player, Generator and Sleep timer.
The sequence wraps in either direction. A rightward swipe from the extreme left edge exits;
the crown provides another exit. Scroll vertically within a page. Browsing never selects a
source or starts playback. The common bottom row has Mute, Swap and Stop/Play icons, each with
a 48dp target and accessible action/state descriptions. Swap uses the same signal routing as
the phone button, shows confirmed state and never changes the numeric power settings/limits.

- **Power:** independent A/B steps use existing phone limits and steps. Link preserves the
  difference between channels, stopping both together at either limit or zero; it never
  equalizes them. The saved Link choice is scoped to the paired phone. Other phone-owned
  controls are restored from fresh status without sending restoration commands.
- **Activity:** full scrolling list, selection, restart and explicit source Play/Pause. Selecting
  while Activity plays changes it live; otherwise it prepares the choice without interrupting
  the current source. Random change probability uses the existing saved phone preference,
  0.00–1.00 in 0.01 steps. Zero disables automatic changes. Adjusting it does not start playback,
  restart or force an immediate change; the existing time-scaled random-selection logic remains.
- **Sleep timer:** presets 15/30/60 minutes, one-minute adjustment (1–300), Start/Replace and
  Cancel. Stop in: labels an unapplied duration; a running countdown is shown separately.
  The phone owns the elapsed deadline, including pause, mute, source changes and watch loss.
  Expiry calls Stop without resetting power and invalidates older authorizations. The deadline
  survives phone-process restart, clears on reboot and never starts playback. A bounded partial
  CPU wake lock supports active timed playback with the screen off; Stop, Cancel, expiry and
  service teardown release it. No exact-alarm permission is added. The phone also has this control.
- **Player:** position, Play/Pause, supported ten-second seek in either direction and up to 20
  recent files. Open a supported file on the phone to add it. Selecting a recent file loads it
  stopped at its beginning; Play is explicit. Failed loads preserve the previous source. The
  phone can load, forget and clear history. Document access may require reopening with its picker.
  Tap the progress readout to cycle stopwatch/Elapsed, hourglass/Remaining and Percentage
  (both played and left). This local display choice persists across watch reopening. It reuses
  the existing one-second status polls and counts locally at the reported playback speed between
  them; approximate time values have a tilde. Staleness freezes the count and fresh phone state
  resets it, including after seek/pause/source/rate changes. Unknown length has no invented
  percentage/remaining time. Recording clocks and older hosts without a rate use snapshots only.
  Remaining is file time, not a new sleep timer or playback command.
- **Generator:** source Play/Pause, Random, automatic changes and separate A/B speed in existing
  0.1 repetitions/sec steps/bounds. Power linking does not link speed. Detailed editing remains
  on the phone. Manual touch controls, tiles, complications and hold-to-repeat remain deferred.

The complete current catalogue loads automatically, including transparent extra chunks if the
8192-byte envelope bound requires them. Catalogue revisions trigger refresh without affecting
playback. Retry list appears on a fetch failure; there are no ordinary More or Refresh buttons.


**Gentle start** is on by default under **Settings > Power** on the phone. Starting, resuming,
or unmuting playback fades physical output in over **1 second when both selected powers are
30 or below**, or **2 seconds when either is above 30**. Both channels share the same ramp;
the selected A/B numbers stay displayed and unchanged. This applies to all phone playback
modes and commands from the watch. Stop and Mute remain immediate. Repeated Play while already
playing, page changes and watch reconnection do not restart the ramp.

The choice is saved across app restarts. Changing it affects the next start/resume/unmute,
without abruptly changing an active ramp. The sleep timer's ten-second fade-out is independent:
Gentle start never extends its deadline or exceeds its fading output. Raw recordings keep the
original pattern. Automatic power increase waits until the output ramp is complete.

## Shared Discreet setting

On the phone, Settings > Remote access > Allow paired watch control is off by default. While
it is on, Watch activity display appears beneath it and controls app/activity/file names sent
to the watch. It replaces the two previous name-disclosure switches. On Activity and Player,
the watch has the same control after the list and a blank spacer:

- **Discreet:** generic numbered aliases, initial default.
- **Discreet**, struck through and red: names temporarily shown on the current watch page.
- **Always Show**, red with a padlock: persistent disclosure until explicitly changed.

The phone owns this policy; either device can set it. Temporary disclosure requires an active
watch page and resets on page changes, backgrounding, connection loss or session expiry. It is
never armed for an offline watch. Always Show survives app restarts. A real disconnect or a 15-second display lease expiry
hides cached names; routine command-refresh delays do not alternate names and aliases. Turning watch control off revokes access
and clears temporary state while retaining the persistent choice. Retired name switches do not
silently migrate into permanent disclosure. Phone UI filenames are unaffected by this policy.

Descriptive names are not transmitted in Discreet mode. Paths/document URIs are never sent.
The phone retains document references, aliases, timer state and persistent display policy in
controller-local storage excluded from backup/transfer. Watch preferences are also excluded.
This work adds no ads, analytics or developer-operated tracking; the optional Google transport
and its dependency must be disclosed in release/privacy documentation.

## Feedback and connection behavior

Values confirm phone settings, not measured output. Pending means unconfirmed; feedback expires
three seconds after the request was sent. Stale feedback disables ordinary mutations. Stop and
Mute can still be attempted on a reachable session. Neither resets power: Stop freezes time;
Mute silences while time advances. Watch loss leaves phone playback running. Remote delivery
cannot be guaranteed. Reconnect obtains fresh state and never replays an increase or disclosure.

For background Play and dependable screen-off operation, use the optional phone battery-settings
shortcut and allow unrestricted battery use where supported. Force-stop overrides app services.
The existing five-hour foreground-service cutoff remains. Watch control is separate from the
existing network remote-access switch and does not require enabling that network API.

## Build and installation

Read the [illustrated installation guide](watch-installation.md). The prompted helper in
[tools/Install-Controller.ps1](../tools/Install-Controller.ps1) supports Windows PowerShell 5.1,
first-time pairing, changed connection ports, explicit target selection, APK checksums/type checks
and in-place updates. Its manifest and matching APKs must be supplied together. A manual fallback
is documented. It does not uninstall apps, save pairing codes or alter global execution policy.

Build with the repository's existing SDK/JDK requirements:

```powershell
.\gradlew.bat :controller-core:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :wear:assembleDebug
```

The watch application ID must match the phone's; it defaults to `com.example.howl`. A separately
identified development installation can set `controllerApplicationId` to its phone ID. Keep the
phone's existing signing environment. Verify both certificates with apksigner; an official merged
release must use the maintainer's existing signing identity for the phone and compatible watch.
Howl's app name, phone ID, release version and signing configuration are retained by this contribution.

For release packaging, generate the offline HTML with `tools/Build-InstallGuide.ps1` (PowerShell 7
for this contributor-only tool). End users need neither that tool nor Python. Put the installer,
HTML, both APKs and `verification.json` together. The manifest has `schemaVersion: 1`, plus
`phone` and `watch` objects, each containing `file` (a filename without directories), `sha256`
(64 hexadecimal digits for that APK), `applicationId` and `versionCode`. The IDs must match.
Use real APK metadata/checksums and verify signing continuity before supplying the package.
The helper's `-VerifyOnly` checks its selected target without ADB; use `-Target Phone` to check
the phone APK. Optional contributor-only installer tests run with `python tools/tests/test_installer.py`
on Windows using a temporary fake ADB executable; they never operate a real device.

## Verification before an offer

Contract tests cover limits/offsets, stale/duplicate/reordered mutations, priority Stop/Mute,
no reconnect replay, timer expiry and grants, optional capabilities, view-scoped disclosure,
phone-side hiding, probability bounds, stale-name removal and complete-envelope byte bounds.
Run the phone JVM suite too. Watch instrumentation covers small-round layouts at 1.3x fonts,
48dp power targets, paging/wrapping versus edge dismissal, Discreet and probability controls.
Phone adapter instrumentation must use an isolated emulator with no configured output devices.

Record current results separately from physical acceptance. On the paired watch/phone, verify
updates preserve data, phone/watch synchronization, both channel limits, linked unequal powers,
source selection, timer expiry with phone locked/watch disconnected, Discreet across all lifecycle
transitions, probability persistence, TalkBack, page/exit gestures and reconnect without replay.
Previous-version success does not establish acceptance of these changes. Broader Wear OS devices
and Android versions need additional testing. No external security scan should be claimed when
the scanner is unavailable.

See the [fixed-function reusable interface](controller-interface.md) for other host adapters.
References: [Data Layer](https://developer.android.com/training/wearables/data/overview),
[watch debugging](https://developer.android.com/training/wearables/get-started/debug-wifi),
[document access](https://developer.android.com/training/data-storage/shared/documents-files).

## Version 5 playback additions

Power includes a confirmed Auto increase toggle below the channel controls. The phone owns its
timing and power limits; no saved watch command is replayed. Player adds release-only absolute
seeking and 0.25x–4x file-speed adjustment in 0.25x steps. An opaque per-loaded-file token rejects
commands if a different file was loaded before delivery. Unknown durations disable absolute
seeking. Existing freshness, single-use authorization, duplicates and no-queue rules apply.
The pulse chart remains phone-only. Folder playback is a separate proposal.

## Version 6 sleep timer

Sleep timer is the last watch page (5/5), wrapping to Power. Presentation order changes while
the v1 privacy/catalogue page IDs remain stable. Only the active page exposes Discreet.
The phone's shared toolbar now has the selected moon formed from fading bars, with the first
two bars joined. Tap opens the labelled timer dialog; an active timer highlights the icon.
The final ten seconds use a smooth elapsed-time output envelope ending at the original
deadline. Apply attenuation after calibration/tweaks, preserve numeric powers/frequencies and
leave raw recordings unaffected. Auto increase is suspended during fading. Stop/Mute remain
immediate. Cancelling/replacing a fading timer stops before removing the envelope; resumption
requires explicit Play. Fade state survives watch loss and is reconstructed from the persisted
phone deadline after process restart; reboot clears the timer as before. Phone/watch say Fading.

## Version 7: stable feedback and device connection

Command freshness remains three seconds from request send, with single-use grants and no queued
mutations. Display/privacy continuity has a separate 15-second lease. Page changes retain the
last snapshot and list rows while invalidating old-view grants. Polls are coalesced; discovery
runs on connection/capability changes and while seeking a peer, rather than before every poll.
Encoding/decoding runs off the watch UI thread. A connection dot/state is separate from the stable
page title. Whole catalogue revisions are staged and swapped atomically; matching overtaken
catalogue responses cannot roll back newer values or restore revoked names. Page scroll states
are retained, including through Discreet changes and page returns. A failed/late command is never replayed.

Power lists configured Bluetooth outputs by opaque process-local handles and generic numbered
labels, with connection/setup state, available battery and explicit Connect/Disconnect. Connect
requires a remembered device, phone Bluetooth permissions and an enabled adapter. It uses only
the remembered address, not the first nearby device of the same model. Initial configuration
and permissions stay on the phone. The async operation returns promptly; Disconnect cancels a
pending attempt and preempts older connect requests. Turning watch control off cancels pending
connection attempts. No new Bluetooth or network permission is added to the watch.

Connecting does not start stopped playback. A newly ready output during playback uses its own
Gentle start envelope, capped together with the global start/sleep envelopes, without resetting
another output's ramp. Raw recordings are unaffected. Physical output acceptance is still required.
The phone moon matches the existing idle/active button colors; the timer explanation precedes
Stop in and its minute choices. The watch timer readout also has the active-state moon, keeping the heading uncluttered.

The end-user guide covers the original phone APK installation, optional Wear Installer 2 phone-to-watch
installation and the Windows menu/launcher. Google tools setup is optional, checksum-verified and
remembered per Windows user. See [release packaging](watch-release.md) for the publisher workflow.
