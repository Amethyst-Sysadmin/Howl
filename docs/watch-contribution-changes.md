# Howl watch contribution: complete change inventory

This inventory describes the clean contribution relative to official Howl 2.2.2 snapshot `04e9aa9`.
It is a proposed contribution, not an official Howl release. Recheck the current upstream target
and regenerate the diff before submitting a PR. The maintainer controls acceptance, naming,
versioning, signing and distribution.

## User-facing features

- Optional paired Wear OS controller with five pages: Power, Activity, Player, Generator and
  Sleep timer. Interior swipes wrap in both directions; left-edge swipe dismisses. Mute, channel Swap and Stop/Play
  stay reachable, including small round layouts and larger fonts. The launcher label is Control.
- Independent A/B power steps and offset-preserving Link using existing limits. Save Link per
  paired phone. Play/Pause, Stop/Mute and feedback reflect the phone; browsing never starts or
  switches playback. Existing phone-owned toggles come from fresh state without command replay.
- Channel Swap on every page uses the existing phone swap setting. Its confirmed state follows
  the phone; it does not swap numeric power/limit settings or change source/playback. Older peers
  without the optional capability keep their other controls and show Swap disabled.
- Power includes an Auto increase toggle using the phone's existing per-channel timing and
  limits. Player adds a seek slider that previews locally and commits once on release, plus
  file playback speed from 0.25x to 4x in 0.25x steps. File-instance tokens prevent delayed seek
  or speed commands affecting a replacement file. Phone state is authoritative; opening the
  watch never restores an on command or starts playback. The chart remains phone-only.
- Tap Player progress to cycle elapsed time (stopwatch), remaining time (hourglass) and played/
  remaining percentages. Remember this local watch preference. Display-only monotonic updates use
  actual reported playback speed, replace their anchor on fresh snapshots and freeze when stale.
  Recording-clock/unknown-speed playback uses snapshots only; unknown durations show no invented
  remaining time or percentage. Keep existing freshness polling; no extra radio requests.
- Full scrolling activity catalogue, select/restart and explicit source Play/Pause. Random
  activity change probability adjusts the existing saved phone setting in 0.01 steps, 0.00–1.00.
  Zero disables automatic changes. Editing it never starts/restarts playback or forces a change.
- Phone-owned 1–300 minute sleep timer with presets, Start/Replace/Cancel and remaining time on
  phone/watch. Expiry stops without changing power, including pause/mute/watch loss; invalidate
  older grants. Retain deadlines across process restart, clear on reboot, never auto-start.
- The final ten seconds gently fade physical output using an elapsed-time smoothstep envelope
  after calibration/tweaks, without changing configured powers/frequencies or raw recordings.
  Auto increase is suspended while fading. Cancelling/replacing during fade stops first, keeps
  attenuation until explicit Play and invalidates old grants. The shared phone toolbar uses
  the selected, slightly enlarged fading-bar crescent icon, with tooltip, accessible state and active highlight;
  no separate text-button row. The watch timer is last (5/5) and shows the fading phase.
- Default-on Gentle start in phone Settings > Power, saved with existing preferences. Every
  explicit start/resume and unmute shares a smooth output ramp: 1 second for both powers <=30,
  otherwise 2 seconds. Apply after calibration without changing selected powers or raw recordings.
  Capture the preference/threshold per transition; defer changes to the next transition. Repeated
  Play and navigation do not rearm the shared envelope. A reconnecting physical output gets
  its own gentle ramp while already-connected outputs continue unaffected. Stop/Mute are immediate and sleep fade remains
  an independent cap/deadline. Auto increase waits for the envelope to finish.
- Recent files: up to 20 persistent references/aliases, phone open/forget/clear controls, watch
  selection loaded stopped, position, Play/Pause and supported +/- ten-second seeking. Successful
  file loads stop before switching; failed loads preserve the previous source. Retain/release
  document permissions as history changes; unavailable files ask for phone-side reopening.
- Generator source Play/Pause, Random, automatic-change toggle and independent bounded A/B speed.
  Power Link does not link speed. Detailed Generator editing and Manual remain phone-only.
- Shared phone-owned Discreet / temporary show / Always Show-with-lock policy for watch names.
  Phone control is Watch activity display and appears only while paired-watch control is enabled.
  Watch control is below Activity/Player lists after blank space. Temporary disclosure ends on
  page departure/background/disconnect; Always Show persists. Default and ambiguous legacy
  settings are Discreet. Temporary names stay stable through brief polling delays; a bounded 15-second display lease,
  explicit hiding, backgrounding and real disconnects redact them. Command freshness remains
  three seconds. Always Show persists; a cancelled swipe does not change the phone view.
- Automatic catalogue refresh and complete-list loading, with transparent byte-bounded chunking
  and explicit Retry on failure. Clearer Stop in: timer wording, larger headings, interwoven
  link drawing, aligned phone timer button, updated illustrated guides and prompted installer.

- Stable last-confirmed watch rendering with background status updates, cached complete lists,
  atomic catalogue replacement and retained per-page scroll positions. Discreet changes no longer
  jump to the top. Old-view responses cannot restore hidden names; delayed catalogues cannot
  roll back newer status. Unsafe controls remain disabled without fresh authorization. No
  queued power changes or automatic mutation retries occur after reconnecting.
- Power-page Bluetooth Connect/Disconnect for each output already configured on the phone.
  Generic numbered devices follow the phone output order; no Bluetooth addresses are sent.
  First connection and permission setup remain on the phone. Connections run asynchronously,
  target the remembered device and never start playback. Disconnect can cancel a pending attempt.
- Matching theme-aware phone moon idle/active colors, the same moon on the watch timer page,
  and a phone dialog with explanation above Stop in: and its adjacent minute choices.
- Beginner installation instructions with illustrated Windows and Wear Installer 2 routes.
  Double-click launcher/menu, existing-ADB detection, optional verified Google Platform Tools
  setup with remembered path, distinct pairing/connection ports and physical-device alias
  deduplication. No administrator access, global PATH edits or extra runtime companion required.
  The ordinary Howl phone APK installation remains available; optional helper publishing uses
  actual APK identities, versions, certificates and checksums to generate coherent artifacts.

- Watch-only version 8 adds 90/120/180/240/300-minute presets to the existing choices, in a
  compact two-column layout. Local duration selection stays usable while awaiting feedback;
  explicit Start/Replace still needs authorization. Existing phone duration support is reused.
- Confirmed button colors remain steady across brief pending/stale states, independently of
  actual command authorization. A prolonged loss switches to unavailable colors. Startup draws
  the controls before loading Wear clients/preferences; the launch theme supplies a static
  icon. Reuse clients on reopen and omit response-time jitter from display state. Phone source,
  shared protocol and installed phone version are unchanged by this watch-only revision.

## Integration, dependencies and behavioral changes

- Add controller-core library and wear application, Gradle wiring, Wear Compose Material3 1.7.2
  and Google Play services Wearable 20.0.1. Preserve official phone SDK targets/version/identity (2.2.2 / 222).
  Phone support targets Android phones across manufacturers, with a build minimum of API 26;
  the watch minimum is API 30. Compatible Google Play services and watch-specific pairing
  requirements apply. Device-specific verification does not establish universal compatibility.
  Matching phone/watch application IDs and signing are needed.
- Wear also uses the existing Compose Material3 dependency/BOM for the accessible seek slider;
  this adds no separate version or phone dependency. New playback commands are optional and
  older peers disable their controls while retaining the existing controller functions.
- Add capability advertisement, Wear message-listener service, initialization/foreground wiring
  and optional phone settings. Paired-watch access remains off by default. Existing HTTP remote
  access is separate; no new HTTP server or extra phone companion is added.
- Data Layer may use an encrypted Google relay; it is not strictly local. Update privacy text
  accordingly. Add no ads, analytics, account registration or developer-operated tracking.
- Add WAKE_LOCK permission and a deadline-bounded partial wake lock during active timed playback,
  released on Stop/Cancel/expiry/service teardown. No exact-alarm permission. Explain optional
  unrestricted battery use for background Play/screen-off operation and force-stop limitations.
- Store document references, aliases, timer state and display policy locally, excluded from
  backup/transfer. Exclude watch preferences too. Send opaque IDs and optional basenames, never
  document URIs/folder paths. Replace the old independent name switches with the shared policy.
- Add documented fixed-function /control/v1 contract and reusable host adapter. Optional
  capabilities preserve base controls for older peers. Use single-use expiring grants, sequence
  and duplicate handling, debounce and no offline mutation queue/retry. View tokens/revisions
  prevent previous-page responses restoring names. Stop/Mute/Close remain available across page
  changes; display changes and timer expiry invalidate older authorizations/cached responses.
- Add JVM, phone-adapter and round-watch UI tests, Windows installer simulations, a checksummed
  two-APK manifest interface, a prompted PowerShell 5.1 helper and a contributor HTML generator.
  No changes to global Git, credentials, hooks or signing configuration are part of this work.

## Verification and limits

Checked against the official `master` head `04e9aa9` on 2026-12-07. It is an ancestor of this
branch, and a fresh merge simulation has no conflicts. No separate CONTRIBUTING, AGENTS or PR
template file was present in that official tree. Recheck the target before merging.

| Check | Recorded result |
| --- | --- |
| Clean phone/controller-core JVM tests | 106 passed; those sources are unchanged by the watch-only version 8 revision |
| Watch JVM tests | 5 passed on each branch |
| Watch UI tests | 38 passed on the final independently installed validation watch APK; shared watch source matches this branch |
| Phone integration/UI tests | 19 passed on the independently installed phone validation build, including actual timer expiry and start/resume/unmute; not rerun for the watch-only revision |
| Installer simulations | 16 fake-ADB cases and 10 isolated ADB setup cases passed; installer code is unchanged by the watch-only revision |
| Builds and lint | Both phone/watch pairs built; the current watch APKs were rebuilt and linted, with zero watch lint errors or warnings. Prior clean phone lint had zero errors and 39 warnings |
| External security scan | Unavailable; no external scan is claimed |

Watch checks cover unchanged button pixels across stale/fresh cycles while unsafe taps stay
blocked, all five additional timer presets with explicit activation, prolonged-loss appearance,
offline startup, repeated background/reopen, round layouts, scroll retention and no command
replay. The automated tests configure no physical output devices. The watch-only revision does
not change the phone APK, shared protocol or phone source.

The author has installed and used the controller on a Pixel Watch 4 paired with an Android
phone. The latest watch update installed in place, its version was confirmed, and the author
reported positive feedback. This is limited device feedback, not completion of every physical
acceptance item. Limits, fades, source routing, screen-off operation, timers, TalkBack and
disconnect/reconnect still warrant a full physical checklist and broader Wear OS coverage.

Emulator repeat-cold startup comparisons did not establish a speedup. The new launch icon and
deferred service/preference setup are implemented; physical startup latency remains an open
acceptance item. The documented Wear Installer 2 route follows its developer's instructions
but has not been verified end-to-end on the author's devices.

A library browser, Favorites, manual playlists and folder sequential/shuffle playback are
separate proposals and are not included. Detailed Manual and pulse-chart controls stay on
the phone. The maintainer chooses release versions, signing and distribution.

## Exact changed-file list

The following list includes the complete contribution difference from `04e9aa9`, including this file.
Official 2.2.2 changes are the baseline, not proposed controller changes. Both pairs build using
the official Gradle 9.9.2 / AGP 9.5.3 / Kotlin 2.4.21 / Android 37.2 toolchain. The private
validation retains its separate identity and custom activities; neither is part of this list.

```text
.gitignore
app/build.gradle.kts
app/src/androidTest/java/com/example/howl/GentleStartTest.kt
app/src/androidTest/java/com/example/howl/GentleStartUiTest.kt
app/src/androidTest/java/com/example/howl/PhoneControllerTest.kt
app/src/androidTest/java/com/example/howl/PhoneTimerUiTest.kt
app/src/main/AndroidManifest.xml
app/src/main/java/com/example/howl/ActivityHost.kt
app/src/main/java/com/example/howl/BluetoothHandler.kt
app/src/main/java/com/example/howl/ControllerLocal.kt
app/src/main/java/com/example/howl/ControllerPhoneUi.kt
app/src/main/java/com/example/howl/GentleStart.kt
app/src/main/java/com/example/howl/HowlActivity.kt
app/src/main/java/com/example/howl/HowlApp.kt
app/src/main/java/com/example/howl/MainOptions.kt
app/src/main/java/com/example/howl/OutputBase.kt
app/src/main/java/com/example/howl/Player.kt
app/src/main/java/com/example/howl/PlayerService.kt
app/src/main/java/com/example/howl/Playhead.kt
app/src/main/java/com/example/howl/Preferences.kt
app/src/main/java/com/example/howl/RecentFileBook.kt
app/src/main/java/com/example/howl/Settings.kt
app/src/main/java/com/example/howl/WatchControl.kt
app/src/main/java/com/example/howl/WatchDisplay.kt
app/src/main/java/com/example/howl/WatchOutputs.kt
app/src/main/java/com/example/howl/WatchPlaybackPolicy.kt
app/src/main/res/drawable/sleep_fade.xml
app/src/main/res/values/wear.xml
app/src/main/res/xml/backup_rules.xml
app/src/main/res/xml/data_extraction_rules.xml
app/src/test/java/com/example/howl/MainOptionsWatchTest.kt
app/src/test/java/com/example/howl/OutputFadeTest.kt
app/src/test/java/com/example/howl/RecentFileBookTest.kt
app/src/test/java/com/example/howl/WatchPlaybackPolicyTest.kt
build.gradle.kts
controller-core/.gitignore
controller-core/build.gradle.kts
controller-core/src/main/AndroidManifest.xml
controller-core/src/main/java/dev/control/contract/ControlEngine.kt
controller-core/src/main/java/dev/control/contract/ControllerClient.kt
controller-core/src/main/java/dev/control/contract/DeadlineTimer.kt
controller-core/src/main/java/dev/control/contract/DisplayPolicy.kt
controller-core/src/main/java/dev/control/contract/PlaybackProgress.kt
controller-core/src/main/java/dev/control/contract/Protocol.kt
controller-core/src/main/java/dev/control/contract/SleepFade.kt
controller-core/src/main/java/dev/control/contract/StartFade.kt
controller-core/src/test/java/dev/control/contract/ChannelSwapTest.kt
controller-core/src/test/java/dev/control/contract/ControlEngineTest.kt
controller-core/src/test/java/dev/control/contract/ControllerClientTest.kt
controller-core/src/test/java/dev/control/contract/DeadlineTimerTest.kt
controller-core/src/test/java/dev/control/contract/ExtendedControlTest.kt
controller-core/src/test/java/dev/control/contract/OutputConnectionTest.kt
controller-core/src/test/java/dev/control/contract/PlaybackControlsTest.kt
controller-core/src/test/java/dev/control/contract/PlaybackProgressTest.kt
controller-core/src/test/java/dev/control/contract/SleepFadeTest.kt
controller-core/src/test/java/dev/control/contract/StableFeedbackTest.kt
controller-core/src/test/java/dev/control/contract/StartFadeTest.kt
controller-core/src/test/java/dev/control/contract/WatchOptionsTest.kt
docs/controller-interface.md
docs/images/watch-pages.svg
docs/images/watch-phone-settings.svg
docs/images/watch-setup.svg
docs/images/watch-terminal.svg
docs/images/watch-wear-installer.svg
docs/watch-contribution-changes.md
docs/watch-controller.md
docs/watch-installation.md
docs/watch-release.md
gradle/libs.versions.toml
readme.md
settings.gradle.kts
tools/Build-ControllerPackage.ps1
tools/Build-InstallGuide.ps1
tools/Install-Controller.ps1
tools/Start-Installer.cmd
tools/tests/test_installer.py
tools/tests/test_setup.py
wear/.gitignore
wear/build.gradle.kts
wear/src/androidTest/java/dev/control/watch/ControlScreenTest.kt
wear/src/androidTest/java/dev/control/watch/ControllerPagesTest.kt
wear/src/androidTest/java/dev/control/watch/StartupTest.kt
wear/src/main/AndroidManifest.xml
wear/src/main/java/dev/control/watch/ControlActivity.kt
wear/src/main/java/dev/control/watch/ControlViewModel.kt
wear/src/main/java/dev/control/watch/ControllerPages.kt
wear/src/main/java/dev/control/watch/QuietControls.kt
wear/src/main/java/dev/control/watch/WatchPreferences.kt
wear/src/main/res/drawable/ic_bluetooth.xml
wear/src/main/res/drawable/ic_control.xml
wear/src/main/res/drawable/ic_swap.xml
wear/src/main/res/drawable/sleep_fade.xml
wear/src/main/res/drawable/watch_launch.xml
wear/src/main/res/values-v31/styles.xml
wear/src/main/res/values/strings.xml
wear/src/main/res/values/styles.xml
wear/src/main/res/xml/backup_rules.xml
wear/src/main/res/xml/data_extraction_rules.xml
wear/src/test/java/dev/control/watch/ConnectionAppearanceTest.kt
```
