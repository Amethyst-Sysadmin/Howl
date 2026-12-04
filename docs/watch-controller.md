# Paired watch controller (milestone 1)

The watch launcher is **Control**. It controls the paired Android app using Wear OS Data Layer.
The initial target is Pixel Watch 4 with a Galaxy S23 Ultra; the watch minimum is Android API 30
(Wear OS 3), with no Pixel-specific APIs. Apple Watch is outside this implementation.

## Controls

- Each channel has its own minus/plus buttons. They use the phone's configured step and limit.
- The chain icon links watch adjustments. It never equalizes A and B. A buttons use A's step
  for both channels; B buttons use B's step for both. Both stop moving at either limit or zero,
  preserving their offset. Unlink to adjust independently. Each new watch session starts unlinked.
- **Mute / Unmute** silences output while playback time advances. **Stop / Play** freezes and
  resumes the existing source. Neither resets power. Select a ready source on the phone first.
- Acknowledgements show phone settings, not measured device output. "Pending" means the phone
  has not confirmed the command. Feedback becomes stale after three seconds.
- An absent watch connection does **not** stop or mute phone playback. Stale feedback disables
  adjustments, Play and Unmute; explicit Stop and Mute can still be attempted on a reachable
  session. A remote command cannot be relied upon when its delivery is unconfirmed.
- Hold-to-repeat, rotary adjustment, activity selection, tiles, and complications are deferred.
  Existing phone auto-increase and independent phone adjustments can change the offset; linking
  governs watch taps only. Auto-increase status is shown on the watch.

## Installation and privacy

Install the phone and watch debug APKs built with **matching application IDs and certificates**.
For the independent Waveform fork both IDs must be `com.example.howl.waveform`. Keep its existing
phone signing key: do not uninstall the phone app, replace its keystore, or install an upstream
`com.example.howl` APK over it. Check the certificates before attempting an update.

1. Install the phone APK as an in-place update.
2. On the watch, enable developer options and wireless debugging. Pair the development computer
   with `adb pair <watch-address>:<pairing-port>`, then connect using the debugging address/port.
3. Install `wear/build/outputs/apk/debug/wear-debug.apk` on the watch using
   `adb -s <watch-serial> install -r <apk-path>`. Use explicit device serials when both devices connect.
4. On the phone, open Settings > Remote access and enable **Allow paired watch control**.
   Network remote access is a separate setting and need not be enabled.
5. Select a source on the phone, open **Control** on the watch, and perform the physical checks below.
   Disable wireless debugging after installation if no longer needed.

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
generic. File titles are never included. Disabling either setting revokes the session. Reopening
the watch, losing connectivity, or a revoked session clears cached names, link mode, and pending
commands. Android's own system package/settings screens can still identify installed packages.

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

Hardware checks require the user's devices; an APK build or contract test does not establish them.

## Recorded verification

The combined validation build passes 83 JVM tests (43 baseline, eight phone watch-control tests,
32 contract/client tests). The clean contribution passes 41 JVM tests without Smooth or Cowboy.
Both phone/watch pairs build independently. Six UI instrumentation tests pass on a small round
Wear OS 5 / API 34 emulator, including 192dp touch targets, stale/pending/disconnected controls,
Play/Unmute states and a fully rendered three-digit value at 1.3x font scale. The overflow assertion
was observed failing before the numeric-column fix and passing after it. Watch lint passes.
Physical phone/watch communication and output-device checks remain pending.
Sources: [Data Layer overview](https://developer.android.com/training/wearables/data/overview),
[MessageClient](https://developer.android.com/training/wearables/data/client-types),
[watch debugging](https://developer.android.com/training/wearables/get-started/debugging),
[ADB registration exemption](https://developer.android.com/developer-verification/guides/faq).
