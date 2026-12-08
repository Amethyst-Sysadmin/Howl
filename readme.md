# Howl

> [!CAUTION]
> **IMPORTANT DISCLAIMER** Howl is a free hobbyist app that carries no warranty, and we accept no liability. Any use of the app and any use of electronic stimulation ("estim") devices is at your own risk.

## Description

Howl is an Android app that controls and generates patterns for estim devices, for erotic adult entertainment.

Its features include:
* Playback of funscript files, using an original positional algorithm.
* Playback of HWL files, Howl's native format, often used for preconverted audio files.
* Built-in "activities". These are patterns with random elements that Howl generates in real-time.
* A wave generator with various different parameters and shapes.
* Automatic synchronisation of funscript files with videos, using our "Howl Sync" add-on for Kodi.
* Ability to record anything that Howl can play to an HWL file, enabling the easy creation of custom patterns.

## Installation

A pre-built APK file for the latest version can be <a href="https://github.com/Amethyst-Sysadmin/Howl/releases/latest/download/howl.apk">found here</a>. You simply need to install the APK file on your Android device.

Additional downloads, including older versions and the Kodi add-on, may be found on the main <a href="https://github.com/Amethyst-Sysadmin/Howl/releases">Releases page</a>.

[Optional watch setup](docs/watch-installation.md): install Control on a paired Wear OS watch.
The phone APK can still be installed using the method above.

## Supported devices

The output devices supported by Howl are:
* DG Lab Coyote 3
* DG Lab Coyote 2
* [FOC Stim](https://github.com/Amethyst-Sysadmin/Howl/wiki/FOC-Stim-output) (v4)
* Many devices that accept an audio input

## App screenshots

<table>
  <tr>
    <td>Player</td>
    <td>Generator</td>
    <td>Activity</td>
  </tr>
  <tr>
    <td><a href="screenshots/player.png"><img src="screenshots/player.png" width="270" alt="Player"></a></td>
    <td><a href="screenshots/generator.png"><img src="screenshots/generator.png" width="270" alt="Generator"></a></td>
    <td><a href="screenshots/activity.png"><img src="screenshots/activity.png" width="270" alt="Activity"></a></td>
  </tr>
</table>

## Main controls

Howl's main controls are displayed in the top section of the screen. The diagram below shows their basic functions. 

<a href="screenshots/controls_annotated.png"><img src="screenshots/controls_annotated.png" width="600" alt="Annotated controls"></a>

## Electrode setup

For most devices, Howl expects you to set up your electrodes such that channel A creates a "lower down" sensation, and channel B creates a "higher up" one. This is especially important when playing funscripts, as our algorithm will distribute power according to the positions in the funscript, so that you feel sensations in the right place.

Always follow best practice and your device manufacturer's instructions, and do not under any circumstances connect any electrode above your waist.

## Documentation

The [Howl wiki](https://github.com/Amethyst-Sysadmin/Howl/wiki) contains comprehensive documentation on all aspects of the app, including explanations of all features and settings.

## Common questions

**Can I use Howl on iOS?**
No. Howl is a native Android app, so it's unlikely that an iOS version will ever exist (that would require rewriting most of the app).

## Privacy

Howl fully respects your privacy.

* There is no user tracking.
* There is no advertising.
* No registration is required, we do not collect any personal details.
* Core playback runs locally on your Android device and does not require internet access.
* Optional paired-watch control uses Wear OS Data Layer, which may route end-to-end encrypted messages through Google servers. See [watch setup and privacy](docs/watch-controller.md) for connection behavior and discreet-name defaults.

## License

All original code is released under the MIT License. This is a very permissive license that allows you to make modifications, or use it in your own projects, including commerical use.

The use of trademarks such as Howl's name, logos and branding is governed by a separate policy, published in the included "trademarks.md".
