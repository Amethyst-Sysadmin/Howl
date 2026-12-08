# Publishing the optional watch companion

Keep Howl's existing phone release and installation method. The phone asset can remain
`howl.apk`; a user downloads and opens it on the phone as before. Watch support is optional.
Add a separate watch APK (the guide's default name is `howl-watch.apk`) and an optional Windows
setup package. The same signed APKs are used by the normal phone installer, Wear Installer 2
and the Windows helper. Users can switch methods without creating a second installation.

For a compatible watch-only update, reuse the existing signed phone APK unchanged and document
that existing users install only the watch APK. Verify its compatibility and metadata without
claiming a new phone build or newly rerun phone tests. The APK file hash records that reuse.

## Release identity and signing

- Use the maintainer's normal release/versioning process and existing phone signing identity.
  This contribution does not replace keys, change Howl's phone package/name or require a new
  phone installation. Choose the next release version before publishing the merged changes.
- The Wear app must use the same package ID (`com.example.howl` by default) and signing
  certificate as the official phone app for Data Layer authentication. Its launcher label is
  Control. Phone and watch APK version codes may differ.
- Debug/test APKs are not replacements for the official signed phone release. A signing
  mismatch must stop an update; do not advise uninstalling or changing keys to bypass it.
- No Play Store publication is required. That is a separate maintainer decision; GitHub APK
  distribution and the existing README download remain supported.

## Assemble a release package

Produce the final signed phone/watch APKs using the existing release environment first.
Then run the publisher helper with **PowerShell 7** and the SDK's aapt/apksigner paths:

```powershell
pwsh -NoProfile -File tools/Build-ControllerPackage.ps1 `
  -PhoneApk path/to/final-signed-phone.apk `
  -WatchApk path/to/final-signed-watch.apk `
  -OutputDirectory path/to/new-setup-folder `
  -AaptPath path/to/android-sdk/build-tools/version/aapt.exe `
  -ApkSignerPath path/to/android-sdk/build-tools/version/apksigner.bat
```

These are contributor examples: substitute the actual final APK and SDK paths in the publishing
environment. The end-user helper itself requires only the Windows PowerShell 5.1 already present
on supported Windows systems, not PowerShell 7 or the Android SDK.

The publisher helper reads real APK package/version metadata, verifies both signatures and
matching certificates, checks phone/watch roles, and refuses a nonempty output folder. It copies
the APKs and emits `verification.json`, `Start-Installer.cmd`, `Install-Controller.ps1` and an
offline `Installation.html` with embedded SVG illustrations. It verifies the resulting manifest
for both roles without contacting a device. It does not build, sign, publish, download a private
key or alter the existing signing configuration.

The defaults are `howl.apk` and `howl-watch.apk`. If the maintainer chooses other names, pass
`-PhoneFileName` and `-WatchFileName`; the manifest and generated HTML use those same names.
Keep the source guide's file table aligned with the actual release convention when changing it.
The existing phone `howl.apk` asset/link need not be renamed or replaced by the setup package.

## End-user installation routes

1. Phone: the existing download-and-open-APK method is recommended. The optional Windows
   menu also supports phone installation after explicit USB debugging/authorization setup.
2. Watch from phone: the guide documents Wear Installer 2's Custom APK route, including the
   phone's own debugging pairing, separate pairing/connection ports, watch Back navigation,
   selecting the watch APK and disabling debugging afterward. No extra Howl code or watch-side
   installer is needed. Keep its developer-help link current; this is an optional third-party tool.
3. Watch from Windows: double-click Start-Installer.cmd and choose the watch option. The helper
   discovers/validates existing ADB, can download verified Google Platform Tools after SDK-licence
   acceptance, and remembers its path per user. It never changes system PATH, uninstalls an app,
   saves pairing codes or substitutes a different physical device after a failure.

Allow users to choose either watch route. The ordinary phone install must not require Windows,
debugging, the helper or installation of the watch companion. Keep publisher instructions out
of the end-user guide. Illustrations should be labelled as illustrations, without development
history or statements about omitted personal information.

## Before publishing

- Preserve the README's normal phone download, and link the optional watch guide from Installation.
- Walk through a fresh setup and an in-place update. Check both device roles, file names,
  saved settings, different working folders, pairing versus connection ports and final versions.
- Test the real phone/watch/output combination, including Bluetooth reconnection during playback,
  Gentle start, sleep expiry, stable lists and scroll positions, Discreet mode changes, phone
  backgrounding, disconnect and reconnect without command replay. Emulator checks are separate.
- Exercise the Wear Installer 2 route on actual devices before calling it verified for that release.
- Confirm the supported OS ranges and revise labelled illustrations if OS/app menus change.
- Keep the release notes clear about Wear services, including their possible encrypted Google
  relay, the opt-in control setting and the fact that the watch depends on the paired phone app.
