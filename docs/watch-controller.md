# Paired watch controller (version 2)

The watch launcher is **Control**. It controls the paired Android app using Wear OS Data Layer.
The initial target is Pixel Watch 4 with a Galaxy S23 Ultra; the watch minimum is Android API 30
(Wear OS 3), with no Pixel-specific APIs. Apple Watch is outside this implementation.

## Controls

- Each channel has its own minus/plus buttons. They use the phone's configured step and limit.
- The chain icon links watch adjustments. It never equalizes A and B. A buttons use A's step
  for both channels; B buttons use B's step for both. Both stop moving at either limit or zero,
  preserving their offset. Unlink to adjust independently. Link is remembered for the same paired
  phone across closing/reopening and reconnection; a different phone defaults to unlinked.
- **Mute / Unmute** silences output while playback time advances. **Stop / Play** freezes and
  resumes the existing source. Neither resets power. Select a ready source on the phone first.
- Acknowledgements show phone settings, not measured device output. "Pending" means the phone
  has not confirmed the command. Feedback becomes stale after three seconds.
- An absent watch connection does **not** stop or mute phone playback. Stale feedback disables
  adjustments, Play and Unmute; explicit Stop and Mute can still be attempted on a reachable
  session. A remote command cannot be relied upon when its delivery is unconfirmed.
- Hold-to-repeat, rotary power adjustment, Manual, tiles, and complications are deferred.
  Existing phone auto-increase and independent phone adjustments can change the offset; linking
  governs watch taps only. Auto-increase status is shown on the watch.

## Five pages

Swipe sideways between **Power, Activity, Sleep timer, Player, Generator**. Openings start on Power;
each other page scrolls vertically for additional controls. Browsing pages sends no mutation and
does not select, stop, restart or play a source. Stop and Mute remain accessible on every page.

- **Activity:** select from the phone's catalogue and Restart. Selecting while Activity plays
  changes it live; while another source plays it prepares the activity without interrupting that
  source. Press this page's Play to start Activity; Pause affects the active Activity only.
- **Sleep timer:** 15/30/60-minute presets, +/- one minute (1..300), Start/Replace, Cancel.
  Selecting a duration is a draft until Start/Replace is pressed. The phone enforces elapsed time
  through pause, mute, source changes and watch disconnection, then calls Stop without resetting
  power. The existing fixed five-hour service cutoff remains. Timer expiry invalidates old grants;
  a later fresh, explicit Play can resume. The deadline survives phone-process restart, is discarded
  on phone reboot, and never starts playback. During active timed playback, a deadline-bounded CPU
  wake lock supports screen-off execution; Stop, Cancel, expiry and service teardown release it.
  No exact-alarm permission or watch-side alarm is used. Use unrestricted phone battery settings
  for dependable background operation; force-stopping the phone app overrides its services.
  The phone's main playback area has a **Sleep timer** button with the same controls.
- **Player:** position, Play/Pause, supported +/- ten-second seeking, and up to 20 recently opened
  supported files. A recent-file choice explicitly loads stopped at the beginning. Open a file on
  the phone once to add it; old sessions are not reconstructed. Failed document access asks you to
  open it on the phone. The phone's **Recent files** button also lists aliases, loads, forgets and
  clears history. History, URI grants, aliases and timer deadlines stay in device-local storage
  excluded from Android backup/transfer.
- **Generator:** Play/Pause for Generator, Random, Automatically change parameters, and A/B speed
  adjustment in 0.1 repetitions/sec increments within the existing range. Probability sliders,
  shapes, amplitude/frequency endpoints and other detailed settings stay on the phone. Changing
  generator parameters does not activate Generator. Phone-side changes are reflected in fresh watch
  status. Power linking does not link generator speeds.

Activity choices have stable numbered aliases by default. **Show app and activity names on watch**
enables their descriptive labels. Files have stable numbered aliases too; the separate, default-off
**Show filenames on watch** permission enables display filenames, never paths or document URIs.
Privacy changes revoke the session and clear the watch's cached catalogue. Reopening restores Link
locally and reads the actual phone state; it never restores mute/play/automatic toggles by command.

Manual's two independent circular pads remain on the phone. A future single-pad watch experiment
would need gesture arbitration and phone-enforced neutral output on lost/released touch updates.

## Installation and privacy

This contribution leaves the original phone installation identity and version unchanged. Use the developer build and installation sequence below. The separate Waveform validation branch contains its own illustrated end-user guide.

Install the phone and watch debug APKs built with **matching application IDs and certificates**.
For the independent Waveform fork both IDs must be `com.example.howl.waveform`. Keep its existing
phone signing key: do not uninstall the phone app, replace its keystore, or install an upstream
`com.example.howl` APK over it. Check the certificates before attempting an update.

The short developer sequence is: update the phone in place; enable watch developer options and
wireless debugging; pair with the pairing port; connect with the separate connection port; install
the watch APK using an explicit device serial; enable **Allow paired watch control** inside
Waveform's **Settings → Remote access**; choose a phone source and open **Control** on the watch.
The build output `wear/build/outputs/apk/debug/wear-debug.apk` is renamed in the distribution;
use the built APK when installing from this source checkout. Disable debugging after installation.

On Android 12+, resuming playback from the background requires an OS exemption. For watch **Play**
with the phone closed/locked, use **Phone battery settings** and allow unrestricted battery use
(or remove the app from battery optimization). Without it, the controller rejects background Play
and asks you to open the phone; it never reports that a blocked start succeeded. Stop, Mute and power
adjustment do not require this exemption. This is a phone OS setting, not Google developer infrastructure.

No Play Console registration, Firebase, Google Cloud project, or paid infrastructure is required
for personal ADB installation. Normal use requires Google Play services and the existing phone/watch
pairing; it does not require both devices on the same local Wi-Fi network.

Data Layer prefers Bluetooth but may use an **end-to-end encrypted Google relay**. It is not a
strictly local transport. There is no developer-operated server, analytics SDK, advertising SDK,
HTTP listener added by the controller, or separately installed phone bridge.

App/activity names are omitted from controller responses by default. The phone setting
**Show app and activity names on watch** enables them inside the watch UI; the launcher remains
generic. File titles are omitted unless the separate filename permission is enabled. Changing
either name permission or control permission revokes the session. Reopening the watch, losing
connectivity, or a revoked session clears cached names/catalogues and pending
commands. Android's own system package/settings screens can still identify installed packages.

Watch control is an explicit opt-in and remains off on a fresh installation. The listener is
restricted by Wear OS's matching application ID and signing certificate; enabling it does not
enable the separate HTTP API or give arbitrary nearby watches access. Users without a watch
need not configure anything. An enabled paired controller can adjust power and resume a ready
source, so its permission should be a deliberate choice even when names stay hidden.

## Build and contribution separation

The contribution consists of `controller-core`, `wear`, a phone adapter and preference/UI wiring.
It is based on original source snapshot `9a17d10`, without Smooth, Cowboy, or fork packaging.
The separate Waveform validation branch applies that contribution to the combined baseline.

Use JDK 21 and the repository's Android SDK/Gradle versions. Point `ANDROID_USER_HOME` at the
existing signing environment, rather than generating a new worktree-specific debug key.
New Wear dependencies must be downloaded once. From the intended checkout:

```powershell
# Use the existing configured tool paths and signing environment.
.\gradlew.bat :controller-core:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :wear:assembleDebug '-PcontrollerApplicationId=com.example.howl.waveform' --max-workers=2
```

The quoted property is necessary in PowerShell. Upstream-compatible builds omit the property and
default the watch ID to `com.example.howl`. Never install that upstream phone artifact as a Waveform
update. The watch label is generic in either build. The phone app's label/package/signing are unchanged
by the contribution. Check `apksigner verify --print-certs` for both artifacts and compare the phone
certificate with the installed fork's previous APK before delivery.

## Acceptance and device checklist

Automated contract tests cover independent and linked movement, exhaustive offset preservation,
limits/zero, single-use grants, duplicate IDs, request reordering, stale authorization, priority Stop
and Mute, revocation, failed starts, client debounce, unconfirmed commands, stale/out-of-order
responses, and reconnect without replay. The test `FakeHost` is a minimal reusable adapter example.

Before declaring physical acceptance, check on Pixel Watch 4 / Galaxy S23 Ultra:

- All controls fit the round display and remain reachable with accessibility settings; use TalkBack
  to check channel values, step controls and the chain toggle. Verify small round emulator layouts too.
- Independently change A/B, link unequal values, exercise both configured steps and either limit,
  then unlink. Verify corresponding values on the phone.
- Check Stop freezes phone time, Play resumes the selected source, and Mute leaves time advancing.
- Change power and mute on the phone while watching feedback. Enable auto-increase and verify its
  indicator. Confirm that displayed values are phone settings, not an output-device measurement.
- Drop Bluetooth/connectivity during a pending increase. Verify stale/unconfirmed feedback, continued
  phone playback, a fresh session on recovery, and no replay of that increase. Test the possible
  Google relay path separately; Bluetooth loss alone does not imply full loss of connectivity.
- Background the watch, lock the phone, restart the phone app, and force-stop it. Confirm no automatic
  playback start and useful unavailable states; reopen the phone after a force-stop if needed.
- Toggle name visibility and control permission; verify generic defaults and session revocation.
- Close and reopen Control with Link on and off; verify the saved choice for the same phone,
  fresh phone-owned toggles, and no replay or automatic playback. A different phone starts unlinked.
- Browse all five pages while another source plays. Verify that only an explicit source Play
  selects its source; activity choices update live only if Activity already supplies playback.
- Start, replace and cancel the timer from either device. Check pause/mute, screen lock and watch
  disconnection; expiry stops without changing power. Test reboot and phone-process restart separately.
- Open supported files on the phone, select aliases on the watch, verify load-stopped behavior,
  inaccessible-file feedback, history clearing, filename permission revocation and catalogue pagination.
- Exercise Generator Random, automatic changes and A/B speed bounds. Power linking must not link speed.

Hardware checks require the user's devices; an APK build or contract test does not establish them.

## Recorded verification

The combined validation build passes 104 JVM tests (43 baseline, 13 phone watch/history tests,
48 contract/client/deadline tests). The clean contribution passes 62 JVM tests without Smooth or
Cowboy. Both phone/watch pairs build independently. Fifteen watch UI checks pass on a small round
Wear OS 5 / API 34 emulator, covering paging without mutations, persistent Link, old hosts,
stale/pending/disconnected controls, and round-screen text bounds/48dp targets at 1.3x font scale.
Six Android phone-adapter checks cover source semantics, Generator state, anonymous catalogues,
recent-file load/error behavior and a real one-minute countdown with no watch polling. Emulator
tests use no configured output devices. Watch lint passes. The Aikido scanner is unavailable.
The user confirmed basic physical operation of the previous version on Pixel Watch 4 and Galaxy
S23 Ultra. Version 2's physical acceptance checklist, including output-device behavior, screen lock,
disconnects and reconnection, remains to be performed; emulator results do not establish it.
Sources: [Data Layer overview](https://developer.android.com/training/wearables/data/overview),
[MessageClient](https://developer.android.com/training/wearables/data/client-types),
[watch debugging](https://developer.android.com/training/wearables/get-started/debugging),
[ADB registration exemption](https://developer.android.com/developer-verification/guides/faq).
