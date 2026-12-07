# Install Howl on your phone and Control on your watch

This Windows setup guide is for an **Android phone** already paired with a **compatible Wear OS
watch**. Phone support is intended across manufacturers. The illustrated watch menus use a
Pixel Watch 4 as an example; menu names on other watches and phones can differ.
You do not need Android Studio, a developer account, or programming experience. Use the prompted
PowerShell helper for pairing, connection and installation, or follow the manual steps below.
Apple Watch is not supported.

The phone app's build minimum is Android 8.0 (API 26), and the watch app's minimum is Wear OS 3
(API 30). Watch control also needs compatible Google Play services and normal phone/watch pairing.
Your watch's pairing requirements can be higher than the phone app's build minimum: for example,
Pixel Watch 4 requires Android 11 or newer. These requirements are separate from which models
have actually been tested; support for every Android device has not been verified. See
[Data Layer requirements](https://developer.android.com/training/wearables/data/overview) and
[Pixel Watch pairing requirements](https://support.google.com/googlepixelwatch/answer/12652073).

The pictures below are **illustrations of the screens**, not captured screenshots. Settings
can look different after an OS update. Illustrated addresses and codes are examples only.

## Prompted installation helper (recommended)

Keep **Install-Controller.ps1**, **verification.json**, and both APKs together in the same folder.
Update the phone first using step 2 below. Download/extract the official Android Platform Tools
as described in step 3. Enable the watch options in step 4, then:

1. Open the folder in File Explorer, click the address bar, type `powershell`, and press Enter.
2. Paste this command and press Enter:

   ```powershell
   powershell -NoProfile -ExecutionPolicy Bypass -File .\Install-Controller.ps1
   ```

   This permits only this PowerShell process to run the helper; it does not change the computer's
   saved execution policy. The helper never uninstalls either app or changes firewall settings.
3. Follow the labelled prompts. If ADB is not found, enter the full path to the extracted `adb.exe`.
   Already-paired, connected watches can skip pairing. Otherwise use the watch's pairing screen,
   then its separate main connection screen. Use the CURRENT port; old connection ports may fail.
4. Check the displayed watch model and APK before answering Y to install. The helper checks the
   APK checksum and watch/phone type, uses an explicit device serial, and confirms the installed
   version. If several watches are connected it asks which one. Q cancels at any prompt.
5. Continue with step 8 below to enable control inside the phone app. Turn Wireless debugging off
   after installing; it is unnecessary for ordinary use.

For an authorized USB phone, `-Target Phone` runs the same helper for the phone APK. Otherwise,
install the phone APK with your phone's file manager. A checksum failure, wrong device type, connection refusal or
missing device stops the helper. It does not substitute another device or uninstall to fix errors.
Pairing codes are not saved. You can verify the files without ADB using `-VerifyOnly`.

![Illustrated helper prompts and separate phone/watch files](images/watch-terminal.svg)

The remaining sections provide the full manual fallback and explanations.

## 1. Check you have both apps

There are **two APK files** (Android installation packages). Install one on each device.

| Device | File in the maintainer-supplied release package | Name in the device's app list |
| --- | --- | --- |
| Android phone | `Howl-Phone-debug.apk` | **Howl** |
| Compatible Wear OS watch | `Control-Watch-debug.apk` | **Control** |

The filenames explicitly say **Phone** and **Watch**. Keep the matching files and verification
manifest together; do not rename them while following this edition of the guide.

The developer build filename `wear-debug.apk` refers to the same watch app before its
distribution copy is renamed. Use the named file supplied with your download, not a missing
file from a developer's build folder. You do not need to build anything yourself.

Use the matching pair from the same release. This Howl pair uses application ID
`com.example.howl` and matching signing certificates. **Keep your existing phone
installation and its data:** install an update over it; do not uninstall it to fix an error.
Use the matching phone/watch files supplied by the maintainer for this release.

## 2. Update the phone first

1. Copy **Howl-Phone-debug.apk** to the phone's **Download** folder. One option is
   to connect the unlocked phone to the PC with a USB data cable, choose **File transfer**
   in the phone's USB notification, and copy the file using Windows File Explorer.
2. On the phone, open your file manager (often called **Files**), find **Downloads**, then tap that APK.
3. If Android asks whether the file manager may install apps, open the offered **Settings**
   page and enable **Allow from this source** for that file manager. Return and tap **Install** or
   **Update**. This permission belongs to the app opening the file, not Howl.
4. Wait for installation to finish, then open **Howl**. Existing settings should remain.
   You can turn that file manager's installation permission off again after installation.

**Samsung Galaxy-specific note:** its file manager is commonly called **My Files**.
If Samsung **Auto Blocker** prevents installation, read the message rather than repeatedly
tapping the APK. For a trusted APK you deliberately choose to install, Samsung documents
the setting under **Settings → Security and privacy → Auto Blocker**. If you temporarily
turn it off, restore it after installation. Do not disable Play Protect or a managed-device
policy to work around a different error. See [Samsung's installation guidance](https://www.samsung.com/us/support/troubleshoot/TSG10001913/)
and [Auto Blocker explanation](https://www.samsung.com/us/support/answer/ANS10003636/).

## 3. Prepare the computer

Put the two APKs in a convenient folder. In File Explorer, open that folder, click the
address bar, type `powershell`, and press Enter. Leave this window open for the following steps.
Administrator mode is not required.

You also need Google's **ADB** tool (Android Debug Bridge). Choose one option:

- **Already set up for this project:** locate `adb.exe` under
  the Platform Tools folder you extracted from the official download.
- **Another computer:** download **SDK Platform-Tools for Windows** from
  [Google's official page](https://developer.android.com/tools/releases/platform-tools).
  Right-click the downloaded ZIP, choose **Extract All**, and keep the extracted
  `platform-tools` folder.

Run this line, typing or pasting the full path to the actual `adb.exe` file at the prompt:

```powershell
$adb = (Read-Host 'Full path to adb.exe').Trim().Trim('"').Trim("'"); Test-Path -LiteralPath $adb
```

The command must print **True**. If it prints False, check that you extracted the ZIP and
selected the actual file, not a shortcut or the ZIP itself. You can drag the file from
Explorer into the terminal to enter its path.

Check the tool starts:

```powershell
& $adb version
```

It should print an Android Debug Bridge version. The `&` is part of each command; copy it too.
Run these commands on the computer, not on the phone or watch. A PC connected to your router
by Ethernet can work if it is on the same home network as the watch's Wi-Fi.

## 4. Enable debugging on the watch

1. Connect the watch to the same trusted home Wi-Fi network as the computer. On Pixel Watch,
   Wi-Fi settings are under **Settings → Connectivity → Wi-Fi**. Avoid an isolated guest network.
2. On the watch face, swipe down and tap the **Settings gear**.
3. Open **System → About → Versions → Build number**.
4. Tap **Build number seven times**, until the watch confirms developer options are enabled.
5. Return to the **main Settings list**, scroll to the bottom, and open **Developer options**.
6. Enable **ADB debugging**. Then open and enable **Wireless debugging** and allow your trusted
   network when asked. Keep the watch awake during installation.

![Illustrated Pixel Watch settings path, pairing screen and connection screen](images/watch-setup.svg)

These are [Google's Pixel Watch developer menu instructions](https://developer.android.com/studio/debug/dev-options)
and [wireless pairing instructions](https://developer.android.com/training/wearables/get-started/debug-wifi).
This computer pairing is separate from the watch's existing phone pairing; keep the latter intact.

## 5. Pair the computer once

1. On the watch, open **Settings → Developer options → Wireless debugging → Pair new device**.
   Some versions call this **Pair device with pairing code**.
2. Keep that screen open. Find its **IP address and pairing port** and **six-digit pairing code**.
3. Copy this complete line into PowerShell:

   ```powershell
   $pairAddress = Read-Host 'Type the watch PAIRING address and port, then press Enter'; & $adb pair $pairAddress
   ```

4. At the first prompt, enter the watch's actual pairing address, including its colon and port,
   without quotes. For example, the shape is `192.168.1.50:37123`, but use your watch's values.
5. When ADB prints **Enter pairing code:**, enter the six-digit code and press Enter.
6. Wait for **Successfully paired to ...** before continuing.

If the watch changes its pairing code or port, use the new values. If PowerShell displays only
`>>`, it is waiting for an unfinished command, usually a missing quote. Press **Ctrl+C**, then
copy the complete command again. `>>` is **not** the pairing-code prompt.

## 6. Connect using the other port

1. Go **back one screen** on the watch to the main **Wireless debugging** page.
2. Find **Device addresses & Port** or **IP address & port**. Tap it if necessary to see all
   addresses. Prefer the numeric Wi-Fi IPv4 address. On some versions the main page initially
   displays a name ending in `.local` and **and 4 more**; the expanded list includes other addresses.
3. This page's **connection port usually differs from the pairing port**. Use the connection
   address here, not the address from Pair new device.
4. Run:

   ```powershell
   $watchAddress = Read-Host 'Type the watch CONNECTION address and port, then press Enter'; & $adb connect $watchAddress; & $adb devices -l
   ```

5. Look for **connected to ...** (or **already connected**) and an entry with status **device**.
   Do not continue if it says offline or unauthorized. If the connection fails, see troubleshooting.

![Illustrated PowerShell pairing and connection prompts, with different ports](images/watch-terminal.svg)

The variables above hold your actual addresses. **Never type `WATCH_IP:DEBUG_PORT`, angle
brackets, `PS C:\...>`, or `>>` as part of a command.** Those are placeholders or terminal prompts,
not a device address. The commands here ask you for the values instead.

## 7. Install the watch app

Copy this whole block into the same PowerShell window. At the prompt, you can drag
**Control-Watch-debug.apk** from File Explorer into the window to enter its full path.
Press Enter after the path. The command accepts a path with or without surrounding quotes.

```powershell
& {
    $watchApk = (Read-Host 'Full path to Control-Watch-debug.apk').Trim().Trim('"').Trim("'")
    if ((Split-Path -Leaf $watchApk) -ne 'Control-Watch-debug.apk') {
        Write-Host 'Select Control-Watch-debug.apk for the WATCH, not the phone APK.'
    } elseif (Test-Path -LiteralPath $watchApk) {
        & $adb -s $watchAddress install -r $watchApk
    } else {
        Write-Host 'File not found. Check the APK path and repeat this step.'
    }
}
```

Wait for **Success**. The `-s` selects the watch explicitly, so the phone is not accidentally
selected if it also appears in the device list. `-r` updates an existing installation.
On the watch, press the crown to open the app list and find **Control**.

## 8. Allow watch control inside Howl

On the **phone, inside Howl**, rather than the Android Settings app:

1. Find the tab row **Player / Generator / Activity / Manual / Settings**. Swipe the row left
   if **Settings** is off-screen, then tap **Settings**.
2. In the second row of settings tabs, tap **Remote access**. This row also scrolls sideways.
3. Turn on **Allow paired watch control**. It is off on a fresh installation.
4. Leave the separate **Allow remote access** switch off unless you separately use the network API.
   You do not need an API key for the watch.
5. **Watch activity display** appears beneath the paired-watch switch while it is on. Tap its
   button to choose **Discreet** (generic names), red struck-through **Discreet** (show names
   temporarily), or red **Always Show** with a padlock (keep showing names). The same setting
   can be changed at the bottom of the watch Activity or Player list, after a blank spacer.
6. Temporary disclosure ends when you leave the watch page, background Control, or lose the
   connection. **Always Show** is remembered across app reopening. Turning paired-watch control
   off hides this phone control and stops watch access; it preserves the persistent display choice.
   Names stay hidden on a stale/disconnected watch until fresh phone status arrives. Folder paths
   and document addresses are never sent. Old name-visibility switches migrate to Discreet.

![Illustrated Howl Settings tab and Remote access switches](images/watch-phone-settings.svg)

If **Allow paired watch control** is missing, the phone has not been updated to a build with
watch support. Return to step 2 and install the **phone** APK. Updating only the watch is insufficient.

## 9. Make the first connection

1. Keep Howl open on the phone and choose the source/activity you want to use there.
2. Open **Control** on the watch. Wait for current A/B values and enabled controls.
3. Check that the watch's displayed values follow changes made on the phone. Then try individual
   adjustments, the chain link, Mute, Swap and Stop as appropriate to your normal setup.
4. Swipe sideways from **inside the page**, away from the left edge, for
   **Power → Activity → Player → Generator → Sleep timer → Power**. Swipe the other way to go
   backwards, including Power → Sleep timer. A rightward swipe starting at the extreme left edge
   exits Control; the crown also returns to the watch face.
   Within a page, **scroll vertically** for controls that do not fit. Mute, Swap and Stop/Play stay at the bottom as icons.
5. Browsing pages changes nothing on the phone. On Activity or Generator, press that page's
   **Play** to start its source; **Pause** appears when that source is playing. Selecting an
   activity changes it live if Activity is already playing; otherwise it prepares the choice.
6. **Link is now remembered** for the same paired phone when you reopen Control. Other toggles
   reflect the phone's current state. Reopening never starts playback or reissues old commands.

![Illustrated five-page navigation and sleep timer controls](images/watch-pages.svg)

The common footer uses three 48dp buttons: **speaker = Mute/Unmute**, **opposing arrows =
Swap channels**, and **square = Stop** (or a Play triangle on the stopped Power page). Swap
controls the same setting as the phone button and highlights its confirmed active state. It
swaps the signal patterns without exchanging the numeric power settings or limits. Reopening
Control reads the phone state; it never replays a saved swap command.

On **Player**, tap the progress readout to cycle **stopwatch / Elapsed**, **hourglass / Remaining**,
and **Percentage**, which shows both percent played and percent left. The watch remembers this
display choice across reopening. Remaining is the unplayed file duration, rather than a wall-clock estimate or the
Sleep timer. At higher playback speeds it counts down faster. For unknown/indefinite length, it shows **Unknown length** instead of inventing a
percentage. The readout uses the existing one-second phone status checks; between them it can
estimate locally from the reported playback rate. Approximate time values have a tilde (~).
Counts freeze when feedback is stale and reset to fresh phone state after seek/pause/source/speed
changes. Recording clocks and older hosts without a rate use confirmed snapshots only. Tapping
this readout never sends a playback command or adds a phone query.

On **Power**, scroll below the A/B controls to **Auto increase: On/Off**. This controls the
phone's existing automatic power increase. It adds one power unit to each nonzero channel at
that channel's configured interval, within its power limit; mute suspends increases. Configure
the intervals on the phone (default 120 seconds). It is separate from Generator Auto change.
The watch shows confirmed phone state and never re-enables it just because Control reopened.

On **Player**, the **Playback position** slider is available for seekable files of known length.
Drag to preview a destination, then release to seek once. The +/-10-second buttons remain below.
Scroll for **Slower playback / Faster playback**: these change file speed in 0.25x steps between
0.25x and 4x, matching the phone's Player setting. They do not start playback. Controls are
disabled for older phone apps or unavailable/stale feedback. Changing the file or losing the
connection cancels a pending slider gesture; reconnecting never replays it. The chart button
remains phone-only. Folder browsing, Shuffle and Loop belong to a separate future update.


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

To use the **Sleep timer**, swipe to its page, choose 15/30/60 minutes or adjust by one minute,
then scroll to **Start timer**. Merely selecting a duration does not start it. The countdown appears
after phone confirmation. Use **Replace timer** for a running countdown or **Cancel timer** to remove
it. Time continues through mute, pause, source changes and watch disconnection; the phone stops
playback at expiry without resetting power. Output gently fades during the final ten seconds;
the selected duration includes this fade. Auto increase is suspended during fading. Replacing or
cancelling an already-fading timer stops playback first, preventing a return to full output.
Press Play explicitly when you want to resume at your configured levels.

On the phone, tap the **fading-bar moon icon** at the right end of the shared Mute / Auto increase /
Chart / Swap toolbar. It is available from every mode, highlights while running, and opens the
same timer dialog; tapping the icon does not arm a timer. Its tooltip/accessibility name is
Sleep timer. The separate large text-button row has been removed. A phone restart clears the timer; closing/reopening the app within the same boot
retains the deadline. A timer never starts playback for you.

For **Activity**, scroll normally through the full list; there is no More button. Above the list,
**Random change probability** has minus/plus buttons in 0.01 steps from 0.00 to 1.00. It changes
the same saved phone slider; 0.00 disables automatic activity changes. Adjusting it does not start,
restart or switch playback. It controls likelihood, not a fixed switching interval.

For **recent files**, open each supported file on the phone once to add it to history. Then swipe
to **Player** on the watch and scroll through the complete file list. It updates automatically
after phone-side changes; **Retry list** appears if a fetch fails. Selecting a file loads it stopped at its beginning; press Play
separately. The phone's **Recent files** button shows filenames alongside the same numbered aliases
and lets you forget entries or clear history. If access expires, use the phone's file picker again.

For **Generator**, scroll for **Random**, **Auto change**, and separate A/B speed controls. Speed is
repetitions per second, not channel power. These changes do not start Generator until its Play is
pressed. The phone keeps the detailed waveform/probability controls. **Manual remains phone-only.**

For **Play** while the phone app is closed or the phone is locked, open Howl's
**Settings → Remote access → Phone battery settings**. That button opens Android's app information
page. Look for the option that allows unrestricted background battery use; its name and
location vary by manufacturer and Android version. **Samsung Galaxy example:** choose
**Battery → Unrestricted** if available. Without the exemption, background Play asks you to open the phone. You can finish the first connection with the phone open before
changing this optional setting. Stop, Mute and power adjustment do not require this exemption.
Unrestricted battery use is also recommended for the phone's locked-screen timer operation.
Timed playback uses a bounded CPU wake lock, released when playback stops or the timer is cancelled
or expires; it does not keep the screen on. Force-stopping the phone app overrides its services.

When finished installing, turn **Wireless debugging** off on the watch. You may turn **ADB debugging**
off too. Normal control does not need the computer, ADB, or the installation Wi-Fi network.
Leave the normal phone/watch pairing and **Allow paired watch control** enabled.

The controller uses Wear OS Data Layer and Google Play services. It can use an **end-to-end encrypted
Google relay**, so it is not strictly local. There is no extra phone companion, API server, account
registration or paid cloud service to configure. Losing the watch connection leaves phone playback
running; wait for fresh feedback after reconnecting. Failed power increases are not queued for replay.

## If something goes wrong

| What you see | What to do |
| --- | --- |
| PowerShell shows `>>` | Press Ctrl+C; copy the complete command, including closing quotes. |
| `unknown host service 'DEBUG_PORT:features'` | A placeholder was copied. Repeat step 6 with the real connection address and port. |
| Pairing fails or waits | Keep Pair new device open; check the current pairing port/code, same Wi-Fi and guest-network isolation. Ctrl+C cancels a waiting command. |
| Paired, but connect fails | Return to the main Wireless debugging page; use its connection port. Toggling debugging can change it. Pairing is not itself a connection. |
| Only a `.local` device name is visible | Tap Device addresses & Port to find the numeric address; use it with the same displayed connection port. |
| ADB is not found | Set `$adb` again in this PowerShell window; verify `Test-Path -LiteralPath $adb` returns True. |
| APK file not found | Check the actual file and folder in Explorer. Use the Control APK for the watch. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | Stop: this is a signing mismatch. Ask for a correctly signed update; do not uninstall the phone app or replace its key. |
| `INSTALL_FAILED_VERSION_DOWNGRADE` | Stop: check device and release. Do not force a downgrade or uninstall to bypass it. |
| Phone installation is blocked | Check the exact Android message and step 2. Share the message if unsure; preserve the existing app and data. |
| Control says phone unavailable, connecting, or disabled | Open updated Howl, check Allow paired watch control, and confirm the ordinary phone/watch pairing connection is healthy. Reopen Control. |
| Play asks you to open the phone | Open Howl, or configure the optional unrestricted battery setting in step 9. |
| A page says to update the phone | Install the matching phone APK from this release. An older phone still supports the existing power page. |
| Activity/file choices are numbered | This is the privacy default. Use Watch activity display on the phone, or the Discreet footer on the watch, to choose temporary or persistent names. |
| Recent files are empty | Open files on the phone after this update; the list updates automatically. No existing folder/history is scanned. |
| Link differs on another paired phone | Link is saved per phone. The first connection to another phone defaults to unlinked. |
| Stale feedback / Delivery unconfirmed | Check the phone and normal watch connection. Do not keep tapping increases; wait for fresh values. |

For a Windows firewall prompt, verify that it identifies the **adb.exe you selected**. Only allow
access on a trusted **Private** network if needed; do not enable Public access. If pairing/connect
still fails, record the exact error before changing firewall settings.

## Next-release packaging checklist (for the maintainer)

Before delivering another version:

- Supply both tested APKs together with an obvious **PHONE / WATCH** file mapping, this guide
  and its `images` folder. Prefer filenames containing Phone and Watch respectively; update the
  table and installation prompt here to match the actual delivered files, rather than assuming
  Gradle's output names. Keep this guide aligned with the actual release filenames and menu labels.
- Verify matching app IDs and signing certificates, phone signing continuity, version codes and
  checksums. Keep developer build instructions separate from the end-user installation steps.
- Walk through this guide from a fresh PowerShell window, including file transfer, both installation
  targets, pairing vs connection ports, enabled phone preference, first launch and cleanup.
- Check menu labels on the target OS versions. Replace or revise the labelled illustrations when
  screens change; do not present mockups as captured screenshots.
- Include optional background Play, no-watch users, existing-installation updates, and troubleshooting.
  Do not require Android Studio, developer jargon, API credentials, or a build from source.
