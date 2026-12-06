[CmdletBinding(SupportsShouldProcess = $true)]
param(
    [ValidateSet('Watch', 'Phone')][string]$Target = 'Watch',
    [string]$AdbPath = '',
    [string]$ManifestPath = '',
    [switch]$VerifyOnly
)

# PowerShell 5.1 compatible. No downloads, saved pairing codes, uninstall or global settings changes.
$ErrorActionPreference = 'Stop'
function Ask([string]$Prompt) {
    $answer = Read-Host "$Prompt (Q cancels)"
    if ($answer -eq 'q') { throw [OperationCanceledException]::new('Cancelled.') }
    return $answer.Trim().Trim('"').Trim("'")
}
function Endpoint([string]$Value) {
    if ($Value -notmatch '^(?:[a-zA-Z0-9][a-zA-Z0-9._-]*|\[[0-9a-fA-F:]+\]):([0-9]{1,5})$' -or
        [int]$Matches[1] -lt 1 -or [int]$Matches[1] -gt 65535) {
        throw 'Enter the actual address and port shown by the watch, such as watch.local:12345.'
    }
    return $Value
}
function Adb([string[]]$Arguments) {
    # Windows PowerShell treats daemon startup messages on stderr as ErrorRecords.
    $previousPreference = $ErrorActionPreference
    try { $ErrorActionPreference = 'Continue'; $result = @(& $script:AdbExe @Arguments 2>&1); $adbExit = $LASTEXITCODE }
    finally { $ErrorActionPreference = $previousPreference }
    if ($adbExit -ne 0) { throw "ADB failed: $($result -join ' ')" }
    return ($result -join "`n")
}
function Devices {
    $rows = @((Adb @('devices')) -split "`n")
    foreach ($row in $rows) {
        if ($row -match '^(\S+)\s+device\s*$') {
            $serial = $Matches[1]
            if ($serial.StartsWith('emulator-')) { continue }
            $kind = (Adb @('-s', $serial, 'shell', 'getprop', 'ro.build.characteristics')).Trim()
            $isWatch = $kind -match '(^|,)watch(,|$)'
            if (($Target -eq 'Watch') -eq $isWatch) {
                [PSCustomObject]@{ Serial = $serial; Model = (Adb @('-s', $serial, 'shell', 'getprop', 'ro.product.model')).Trim() }
            }
        }
    }
}
try {
    # Windows PowerShell 5.1 does not reliably expose PSScriptRoot in parameter defaults.
    if ([string]::IsNullOrWhiteSpace($ManifestPath)) {
        $ManifestPath = Join-Path $PSScriptRoot 'verification.json'
    }
    Write-Host 'Controller update helper'
    Write-Host 'Updates preserve app data. Install the matching phone update before the watch update.'
    $manifestFull = [IO.Path]::GetFullPath($ManifestPath)
    $release = Get-Content -LiteralPath $manifestFull -Raw | ConvertFrom-Json
    if ($release.schemaVersion -ne 1 -or $release.phone.applicationId -ne $release.watch.applicationId -or
        [string]$release.phone.applicationId -notmatch '^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$') {
        throw 'Invalid release manifest or mismatched phone/watch application IDs.'
    }
    $artifact = if ($Target -eq 'Watch') { $release.watch } else { $release.phone }
    $filename = [string]$artifact.file
    if ([IO.Path]::GetFileName($filename) -ne $filename -or $filename -notmatch '\.apk$' -or
        $filename -match '[\\/:]' -or [string]$artifact.sha256 -notmatch '^[0-9A-Fa-f]{64}$' -or
        [int]$artifact.versionCode -lt 1) { throw 'Invalid APK metadata.' }
    $apk = Join-Path (Split-Path -Parent $manifestFull) $filename
    if (!(Test-Path -LiteralPath $apk -PathType Leaf)) { throw "Missing $Target APK: $filename" }
    $hashAlgorithm = [Security.Cryptography.SHA256]::Create()
    $apkStream = [IO.File]::OpenRead($apk)
    try { $apkHash = [BitConverter]::ToString($hashAlgorithm.ComputeHash($apkStream)).Replace('-', '') }
    finally { $apkStream.Dispose(); $hashAlgorithm.Dispose() }
    if ($apkHash -ne $artifact.sha256) {
        throw 'APK checksum mismatch. Stop and obtain the matching APK and verification.json again.'
    }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archive = [IO.Compression.ZipFile]::OpenRead($apk)
    try {
        $entry = $archive.GetEntry('AndroidManifest.xml')
        if (!$entry -or $entry.Length -gt 1048576) { throw 'Invalid APK manifest.' }
        $inputStream = $entry.Open()
        $manifestBytes = [IO.MemoryStream]::new()
        try { $inputStream.CopyTo($manifestBytes); $bytes = $manifestBytes.ToArray() }
        finally { $inputStream.Dispose(); $manifestBytes.Dispose() }
        $watchMarker = 'android.hardware.type.watch'
        $watchApk = [Text.Encoding]::UTF8.GetString($bytes).Contains($watchMarker) -or
            [Text.Encoding]::Unicode.GetString($bytes).Contains($watchMarker)
        if (($Target -eq 'Watch') -ne $watchApk) { throw 'APK/device type mismatch: the selected file is for the other device type.' }
    } finally { $archive.Dispose() }
    Write-Host "Verified $Target APK: $filename, version $($artifact.versionCode)."
    if ($VerifyOnly) { Write-Host 'Verification complete. No ADB or device operations performed.'; exit 0 }

    if ([string]::IsNullOrWhiteSpace($AdbPath)) {
        $found = Get-Command adb.exe -ErrorAction SilentlyContinue
        if ($found) { $AdbPath = $found.Source }
        elseif ($env:ANDROID_HOME -and (Test-Path -LiteralPath (Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe'))) {
            $AdbPath = Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe'
        } elseif (Test-Path -LiteralPath (Join-Path $PSScriptRoot 'platform-tools/adb.exe')) {
            $AdbPath = Join-Path $PSScriptRoot 'platform-tools/adb.exe'
        } else { $AdbPath = Ask 'Full path to adb.exe from Android Platform Tools' }
    }
    $script:AdbExe = (Resolve-Path -LiteralPath $AdbPath).Path
    if ([IO.Path]::GetFileName($script:AdbExe) -ne 'adb.exe') { throw 'Select adb.exe from the official Android Platform Tools.' }
    Write-Host (Adb @('version'))
    $devices = @(Devices)
    if ($devices.Count -eq 0 -and $Target -eq 'Watch') {
        Write-Host 'On the watch: Settings > Developer options > Wireless debugging. Keep the watch awake on the same Wi-Fi as this computer.'
        if ((Ask 'Has this computer already been paired with this watch? Y/N') -notmatch '^(?i)y(es)?$') {
            Write-Host 'On the watch choose Pair new device / Pair with pairing code. Use the address AND port on that pairing screen.'
            $pairAddress = Endpoint (Ask 'Pairing address:port')
            $pairCode = Ask 'Six-digit pairing code from that screen'
            if ($pairCode -notmatch '^\d{6}$') { throw 'The pairing code must contain six digits.' }
            try { $paired = Adb @('pair', $pairAddress, $pairCode) }
            finally { $pairCode = $null }
            if ($paired -notmatch '(?i)successfully paired') { throw "Pairing did not succeed: $paired" }
            Write-Host 'Pairing succeeded.'
        }
        Write-Host 'Return to the MAIN Wireless debugging screen. Its connection port differs from the pairing port and can change later.'
        Write-Host 'Discovery may list a current connection endpoint below; confirm it against your watch.'
        try { Write-Host (Adb @('mdns', 'services')) }
        catch { Write-Host 'Discovery unavailable. Use the address on the watch instead.' }
        $connection = Endpoint (Ask 'Current connection address:port from the main Wireless debugging screen')
        Write-Host (Adb @('connect', $connection))
        $devices = @(Devices)
    }
    if ($devices.Count -eq 0) {
        throw "No authorized $Target found. Recheck the current watch port, or unlock/authorize the USB phone, and run again. Nothing was installed."
    }
    for ($i = 0; $i -lt $devices.Count; $i++) { Write-Host "$($i + 1). $($devices[$i].Model) [$($devices[$i].Serial)]" }
    $choice = if ($devices.Count -eq 1) { '1' } else { Ask "Select $Target number" }
    if ($choice -notmatch '^\d+$' -or [int]$choice -lt 1 -or [int]$choice -gt $devices.Count) { throw 'Invalid device selection.' }
    $selected = $devices[[int]$choice - 1]
    Write-Host "Ready to update $Target $($selected.Model) with $filename. Existing data will be preserved."
    if ((Ask 'Install this update? Y/N') -notmatch '^(?i)y(es)?$') { throw [OperationCanceledException]::new('Cancelled.') }
    if ($PSCmdlet.ShouldProcess("$Target $($selected.Model)", "Install $filename preserving data")) {
        $installed = Adb @('-s', $selected.Serial, 'install', '-r', $apk)
        if ($installed -notmatch '(?m)^Success\s*$') { throw "Installation did not report success: $installed" }
        $package = Adb @('-s', $selected.Serial, 'shell', 'dumpsys', 'package', [string]$artifact.applicationId)
        if ($package -notmatch "versionCode=$([int]$artifact.versionCode)(?:\s|$)") {
            throw 'Installation reported success but the expected package version could not be confirmed.'
        }
        Write-Host 'Update installed and version confirmed. Open the phone app, enable paired-watch control, then open Control on the watch.'
        Write-Host 'You can turn Wireless debugging off again after installation; ordinary watch control does not need it.'
    }
} catch [OperationCanceledException] { Write-Host 'Cancelled. No further operations will run.'; exit 2 }
catch { Write-Error $_.Exception.Message -ErrorAction Continue; exit 1 }
