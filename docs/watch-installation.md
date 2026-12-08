# Install Howl on your phone and Control on your watch

Howl's phone APK keeps its existing installation method. Installing Control on a compatible Wear OS
watch is optional. Use the files published by the maintainer for the same watch-enabled release.

A watch-only update can use an already-installed compatible phone release with watch support;
in that case, install just the watch APK. The ordinary phone installer remains unchanged.

Use the **matching phone and watch files from a release that includes watch support**.
Install the phone update first. Keep your existing apps and data: install updates over them.

| Device | File to install | App name |
| --- | --- | --- |
| Android phone | **howl.apk** | **Howl** |
| Wear OS watch | **howl-watch.apk** | **Control** |

You can install the phone app as usual by opening its APK on the phone. For the watch, choose
either **Wear Installer 2 on the phone** or the **Windows helper** below. You do not need Android
Studio, programming experience, or an additional app on the watch to use either route.
Apple Watch is not supported.

The illustrations show example layouts, addresses and codes. Use the values on your own watch;
do not copy an illustrated address or code. Menus can differ by manufacturer and OS version.

## 1. Install or update the phone app

1. Download **howl.apk** to your phone. If it is on your computer, connect the unlocked phone
   with a USB data cable, choose **File transfer** in its USB notification, then copy the APK
   into **Download** using Windows File Explorer.
2. On the phone, open its file manager, usually **Files** (or **My Files** on Samsung), open
   **Downloads**, and tap **howl.apk**.
3. If asked to allow this file manager to install apps, follow the offered Settings link,
   enable **Allow from this source**, return, and tap **Install** or **Update**. You can turn
   that file manager permission off afterward. Existing settings should remain.
4. Open **Howl** once. Continue with the watch setup below.

This method does **not** require phone Developer options or USB debugging. The Windows helper
also offers an optional phone installation through a USB cable; its extra setup is explained
in section 4.

If Samsung **Auto Blocker** prevents the APK installation, follow
[Samsung's explanation](https://www.samsung.com/us/support/answer/ANS10003636/). If you deliberately
disable it temporarily for your chosen APK, restore it afterward. For any other blocked-install
message, read the exact error and stop if unsure; do not uninstall the existing app to bypass it.

## 2. Prepare the watch once

Keep the watch paired with your phone through its normal companion app. Debugging pairing
below is a separate connection used only to install updates; it does not replace that pairing.
Keep the installing device and watch on the same trusted Wi-Fi network and keep the watch awake.

On a **Pixel Watch**, follow these steps:

1. From the watch face, swipe down and tap the **Settings gear**.
2. Open **System → About → Versions → Build number**.
3. Tap **Build number seven times**, until developer options are enabled.
4. Go back to the **main Settings list**, scroll down, and open **Developer options**.
5. Enable **ADB debugging**, then open and enable **Wireless debugging**. Allow your trusted
   network when asked. Wait until the Wi-Fi address appears.

On other Wear OS watches, the Build number can be under **About watch → Software information**;
use the manufacturer's instructions if the menus differ. Pixel Watch is an example, not a
requirement for the controller.

![Illustrated developer settings, pairing screen and connection screen](images/watch-setup.svg)

There are **two different ports**:

- **Pairing port and six-digit code:** shown after tapping **Pair new device** or
  **Pair with pairing code**. Used to trust the installing phone or computer, usually once.
- **Connection port:** shown on the main **Wireless debugging** screen, sometimes under
  **Device addresses & Port**. Used to install each update. It can change when debugging restarts.

To return from the pairing-code screen, swipe right from the watch's **left edge** to go Back.
If you leave Settings entirely, reopen **Settings → Developer options → Wireless debugging**.
Tap **Device addresses & Port** if needed, then find the numeric Wi-Fi IP address and current port.

## 3. Watch option A: use Wear Installer 2 on the phone

This route needs no computer, PowerShell commands or separate adb.exe download. It uses the
third-party **Wear Installer 2** app on your Android phone. You do not install Wear Installer 2
on the watch. The phone and watch must be on the same Wi-Fi network.

1. Install **Wear Installer 2 by Malcolm Bryant** from its
   [Google Play listing](https://play.google.com/store/apps/details?id=org.freepoc.wearinstaller2).
2. Download **howl-watch.apk** to the phone's **Downloads** folder. Keep the phone APK and watch APK
   distinct: the file for this step is **howl-watch.apk**.
3. In Wear Installer 2, enter the watch's numeric Wi-Fi IP address and tap **Done**. Read the
   address from **Settings → Developer options → Wireless debugging** on the watch.
4. For the first installation from this phone, open Wear Installer 2's menu, choose
   **Pair with watch**, and tap **Enable**. On the watch choose **Pair new device**.
5. Wear Installer 2's pairing field expects the **six-digit code, one space, then the pairing
   port**. Enter the actual values from that watch screen, then tap **Done**. Wait for
   **Pairing successful**. The developer's instructions use this combined-field format.
6. Go Back on the watch to the main **Wireless debugging** screen. Enter its **current connection
   port** in the corresponding port field on Wear Installer 2's home screen. This is not the
   pairing port from step 5. An already-paired phone can skip steps 4–5 on later updates.
7. Choose **Custom APK**, select **howl-watch.apk** from **Downloads**, then tap **Install**.
   Wait for installation to finish. For an error, record the exact message instead of uninstalling
   the existing watch app. Opening the watch APK in the phone's ordinary file manager does not
   send it to the watch; select it inside Wear Installer 2.
8. Open **Control** on the watch, then continue to section 5 below. After installation, turn
   **Wireless debugging** and **ADB debugging** off on the watch.

![Illustrated Wear Installer 2 route from phone download to watch installation](images/watch-wear-installer.svg)

Pairing this computer with the watch does not pair Wear Installer 2 on the phone; each installing
device establishes its own debugging trust. For changed labels or connection problems, consult
the [Wear Installer 2 developer's current instructions](https://freepoc.org/wear-installer-2-help-page/).
Use this third-party tool only if you choose it; the Windows helper is an alternative.

## 4. Watch option B: use the Windows helper

Download and extract the supplied Windows setup package. Keep these files together:

- **Start-Installer.cmd** — double-click this to begin.
- **Install-Controller.ps1** — the script used by that launcher.
- **verification.json** — the release's filenames and checksums.
- **howl.apk** and **howl-watch.apk**.
- This installation guide.

1. In File Explorer, open the extracted setup folder and double-click **Start-Installer.cmd**.
   Its file type is **Windows Command Script**. Open it normally; administrator mode is not needed.
2. Choose **1: Install or update the WATCH app**. Update the phone first using section 1.
3. The helper checks the selected APK before doing device operations. It looks for a working
   ADB in its saved location, the setup folder, PATH, normal Android SDK folders and a running
   ADB process. You do not need to know a full adb.exe path.
4. If ADB is absent, the helper explains the download and asks once for acceptance of Google's
   SDK licence. It downloads official Windows Platform Tools, checks the size and checksum from
   Google's catalogue, extracts them into your local user folder, and remembers the path.
   It does not change system PATH or require administrator access. A declined or failed download
   stops the operation. You can also put an already extracted **platform-tools** folder beside
   **Start-Installer.cmd**; keep all its files together, including adb.exe and its DLLs.
5. If asked whether this computer is already paired, answer **Y** only if it appears under
   **Paired devices** on the watch's Wireless debugging screen. Otherwise answer **N** and enter
   the pairing address/port and six-digit code when prompted. The prompts name each value.
6. Follow the helper's Back instructions to return to the main Wireless debugging screen and
   enter the **current connection address and port**. Keep the watch awake. Old saved ports may
   stop working after a reboot or debugging restart.
7. Check the displayed model and APK, then answer **Y** to install. If more than one physical
   watch is connected, select the intended watch. IP and automatic-discovery aliases for the
   same identifiable device are combined; identical model names alone are never used to merge devices.
8. Wait for **Update installed and version confirmed**. Open **Control**, continue to section 5,
   and turn off watch debugging when finished. Press **Q** at a prompt to cancel.

![Illustrated Windows launcher menu, pairing and update prompts](images/watch-terminal.svg)

The launcher permits its PowerShell process to run this script; it does not change Windows'
saved execution policy. The helper never uninstalls an app or changes firewall settings.

If double-clicking the launcher does not work, open **Windows PowerShell from the Start menu**
and paste this complete command. It opens a file picker: choose **Install-Controller.ps1** in
the extracted folder, then click **Open**. No typed installation path is needed.

```powershell
Add-Type -AssemblyName System.Windows.Forms
$picker = New-Object System.Windows.Forms.OpenFileDialog
$picker.Filter = 'Controller installer|Install-Controller.ps1'
if ($picker.ShowDialog() -eq 'OK') { powershell -NoProfile -ExecutionPolicy Bypass -File $picker.FileName }
```

### Optional: install the phone through the helper

The menu's **2: Install or update the PHONE app using a USB data cable** is an alternative to
opening the APK on the phone. For this route only:

1. On the phone, enable Developer options by tapping its **Build number seven times**. Its location
   is usually under **Settings → About phone**, sometimes **Software information**.
2. Open **Developer options** and enable **USB debugging**.
3. Connect a USB data cable to the computer, unlock the phone, and approve **Allow USB debugging?**
   for that computer. This approval is separate from selecting File transfer.
4. Run the launcher, choose **2**, check the phone model and file, and confirm the update.
   If the phone is not detected, check the data cable and authorization prompt. Some Windows
   setups need the manufacturer's [USB driver](https://developer.android.com/studio/run/oem-usb).
5. Turn USB debugging off afterward if you no longer need it.

### Optional: check the files without installing

Run the launcher and choose **3: Check both downloaded APKs without installing anything**.
This verifies the release checksums and phone/watch APK types. It needs no ADB, debugging setup,
connected device or Google tools download. It does not install either app.

## 5. Enable watch control in the phone app

On the **phone, inside Howl**:

1. Find **Settings** in the app's mode-tab row; scroll that row sideways if Settings is off-screen.
2. Select **Remote access** within Settings.
3. Turn on **Allow paired watch control**. It is off on a fresh installation. The separate HTTP
   network-remote option and API key are not needed for the watch.
4. While watch control is enabled, **Watch activity display** appears below it. Choose
   **Discreet**, temporary names, or persistent **Always Show**. The watch offers the same choices.
5. Open **Control** on the paired watch. It should display phone-confirmed channel values.

![Illustrated phone Settings and paired-watch controls](images/watch-phone-settings.svg)

The phone build minimum is Android 8.0/API 26 and the watch minimum is Wear OS 3/API 30.
Compatible Google Play services and each watch's own phone requirements also apply; for example,
Pixel Watch 4 requires Android 11 or newer. These build minimums do not prove compatibility
with every model. See [Wear OS Data Layer](https://developer.android.com/training/wearables/data/overview).

Ordinary control uses the paired phone/watch connection and Wear OS services. Data Layer can
use an end-to-end encrypted Google relay; it is not strictly local. The computer, ADB and the
installation Wi-Fi network are not needed afterward. No additional phone companion is required
for normal use of Control.

## 6. First use and checks

Swipe inside the watch display through **Power → Activity → Player → Generator → Sleep timer**.
The sequence wraps both ways. A swipe right from the extreme left edge exits; the crown also
leaves the app. Scroll vertically within each page. Page changes and background refreshes should
preserve each page's scroll position and leave the confirmed values readable.

![Illustrated five-page controller](images/watch-pages.svg)

- **Power:** adjust A/B within the existing phone limits and steps. Link preserves the offset
  between channels and is remembered for this phone. Auto increase uses the existing per-channel
  intervals under **Settings → Power**. Below it, each configured Bluetooth device has confirmed
  connection state and **Connect / Disconnect**. Connect the intended device once on the phone
  first, grant phone Bluetooth permissions and keep phone Bluetooth enabled. The watch reconnects
  only to that remembered device; it does not configure new nearby devices. Device 1, Device 2, etc. follow the order of Bluetooth outputs configured on the phone. Connecting does not
  start stopped playback. During playback, a returning output respects Gentle start.
- **Activity:** select/restart an activity and explicitly Play/Pause it. Random change probability
  uses the saved phone setting, from 0.00 to 1.00 in 0.01 steps. Zero disables automatic changes.
  The full list scrolls; routine updates do not need More or Refresh taps.
- **Player:** select from up to 20 recent files, loaded stopped; open files on the phone to add
  them. Seek with the slider (one change when released), use +/-10 seconds and adjust speed
  from 0.25x to 4x. Tap progress to cycle elapsed, remaining and played/remaining percentages.
  That display choice persists. Approximate locally advanced times have a tilde; unknown length
  shows no invented remaining time. Stale feedback freezes progress estimates.
- **Generator:** Play/Pause, Random, automatic changes and independent A/B speed. Detailed
  editing and Manual touch controls stay on the phone.
- **Sleep timer:** choose a 1–300 minute duration or 15/30/60/90/120/180/240/300 preset, then explicitly Start or
  Replace. The phone counts through pause, mute and watch loss. During the final ten seconds,
  output fades gently and stops at the original deadline; selected A/B powers stay unchanged.
  Changing or cancelling an already-fading timer stops playback first. Explicit Play is needed
  to resume afterward. The phone's fading-moon toolbar button opens the same timer; it matches
  other buttons while idle and highlights while active. The watch moon also indicates active state.
- **Gentle start:** on by default under **Settings → Power** on the phone. Play, Resume and
  Unmute fade output in over one second when both selected powers are 30 or below, otherwise
  two seconds. The choice is saved. Changing it affects the next start/unmute; it does not
  interrupt an active ramp or disable the sleep fade. Power numbers and raw recordings stay unchanged.

Mute, channel Swap and Stop remain in the common watch footer. Swap routes the signals without
exchanging power numbers or limits. Browsing never starts playback. A small connection indicator
shows background updates separately from the page heading; old values do not authorize power
increases, Play or Unmute. Stop/Mute and a reachable device Disconnect can still be attempted.
No offline power command is queued for replay when the connection returns.

The **Discreet** control is below the Activity/Player list after a blank gap. It cycles hidden
names, temporary names (red struck-through Discreet), and **Always Show** with a lock. Temporary
names reset when leaving the page; Always Show persists. Changing this option should keep the
control at the same scroll position. Ordinary background refreshes do not alternate names and
numbered aliases. Explicit hiding or connection loss hides names; a bounded display lease also
hides cached names after 15 seconds without usable feedback. Command authorization expires sooner,
after three seconds. These are separate from the saved display preference.

For Play while the phone app is closed or locked, Android may require **Unrestricted battery use**
for Howl. Open its Android **App info → Battery** settings (names vary by manufacturer), or use
the Android settings button under the app's Remote access section. Force-stopping the phone app
prevents normal background operation until it is opened again.

## Troubleshooting

| What you see | What to do |
| --- | --- |
| Pairing succeeded but connection is refused | Go Back to the main Wireless debugging screen and use its current connection port, not the pairing port or an old port. |
| Watch shows a name ending in .local | Tap Device addresses & Port and find its numeric Wi-Fi address; use the connection port shown there. |
| The same watch appears twice | The helper combines aliases when it can read a reliable device identifier. If that is unavailable, select the entry matching the address just confirmed on the watch. Model names alone are not unique. |
| Wear Installer 2 says Watch APK not found | Choose Custom APK and select the separate **howl-watch.apk** file. Do not use extraction from the phone app. |
| Wear Installer 2 cannot connect | Recheck Wi-Fi, current address, pairing code/port versus connection port, and its developer's help page. Pairing the computer did not pair the phone installer. |
| Helper reports a checksum or download failure | Stop and obtain the matching release files again. The helper does not continue with a failed check. |
| APK has a different signature or update is incompatible | Stop and obtain a correctly signed update from its publisher. Keep the existing app and data; do not uninstall to bypass the mismatch. |
| Windows asks about adb.exe and the firewall | Check the executable shown is the expected Google Platform Tools. If needed, allow your trusted Private network; do not enable Public access. |
| Control cannot find the phone | Open the updated phone app, enable Allow paired watch control, and check normal phone/watch pairing. |
| Values are old or connection says Updating | Browsing should still work. Check the normal phone/watch connection; wait for confirmation before increasing power. Report persistent lag or repeated loss of feedback. |
| Device Connect is unavailable | Connect/configure that output once on the phone, approve Bluetooth permissions, and turn on phone Bluetooth. |
| Activity/file names are numbered | Check Watch activity display or the Discreet footer; names are hidden by default and after connection/privacy expiry. |
| Recent files list is empty | Open a supported file on the phone. Existing folders are not scanned automatically. |

For an unresolved error, keep its exact text and the phone/watch versions. A failed update should
not require removing either app. After installing, close the helper and turn off watch debugging.
