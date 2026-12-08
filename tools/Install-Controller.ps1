[CmdletBinding(SupportsShouldProcess = $true)]
param(
    [ValidateSet('Watch', 'Phone', 'Menu')][string]$Target = 'Menu',
    [string]$AdbPath = '',
    [string]$ManifestPath = '',
    [switch]$VerifyOnly
)

# PowerShell 5.1 compatible. Optional verified Google tools setup; no saved pairing codes, uninstall or global settings changes.
$ErrorActionPreference = 'Stop'
function Test-AdbExecutable([string]$Path) {
    if ([string]::IsNullOrWhiteSpace($Path)) { return $false }
    try {
        if (!(Test-Path -LiteralPath $Path -PathType Leaf) -or [IO.Path]::GetFileName($Path) -ne 'adb.exe') { return $false }
        $version = & $Path version 2>&1
        return $LASTEXITCODE -eq 0 -and ($version -join "`n") -match 'Android Debug Bridge version'
    } catch { return $false }
}
function Find-Adb([string]$Folder, [string]$CacheRoot) {
    $paths = @()
    $saved = Join-Path $CacheRoot 'settings.json'
    if (Test-Path -LiteralPath $saved) {
        try { $paths += [string](Get-Content -LiteralPath $saved -Raw | ConvertFrom-Json).adbPath } catch { }
    }
    $paths += Join-Path $Folder 'platform-tools/adb.exe'
    $command = Get-Command adb.exe -ErrorAction SilentlyContinue
    if ($command) { $paths += $command.Source }
    foreach ($sdk in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $env:LOCALAPPDATA 'Android/Sdk'))) {
        if ($sdk) { $paths += Join-Path $sdk 'platform-tools/adb.exe' }
    }
    # A previously launched official ADB may live outside standard SDK folders. Read its path only.
    Get-Process -Name adb -ErrorAction SilentlyContinue | ForEach-Object {
        try { if ($_.Path) { $paths += $_.Path } } catch { }
    }
    foreach ($candidate in @($paths | Select-Object -Unique)) {
        if (Test-AdbExecutable $candidate) { return (Resolve-Path -LiteralPath $candidate).Path }
    }
    return $null
}
function Save-AdbLocation([string]$CacheRoot, [string]$Path) {
    New-Item -ItemType Directory -Path $CacheRoot -Force | Out-Null
    @{ schemaVersion = 1; adbPath = $Path } | ConvertTo-Json |
        Set-Content -LiteralPath (Join-Path $CacheRoot 'settings.json') -Encoding UTF8
}
function Read-PlatformMetadata([string]$Text) {
    $settings = [Xml.XmlReaderSettings]::new()
    $settings.DtdProcessing = [Xml.DtdProcessing]::Prohibit
    $settings.XmlResolver = $null
    $settings.MaxCharactersInDocument = 30000000
    $reader = [Xml.XmlReader]::Create([IO.StringReader]::new($Text), $settings)
    $document = [Xml.XmlDocument]::new()
    $document.XmlResolver = $null
    try { $document.Load($reader) } finally { $reader.Dispose() }
    $package = $document.SelectSingleNode("//*[local-name()='remotePackage' and @path='platform-tools']")
    if (!$package) { throw 'Google catalogue has no Platform Tools package.' }
    $archive = $package.SelectSingleNode("./*[local-name()='archives']/*[local-name()='archive'][*[local-name()='host-os']='windows']/*[local-name()='complete']")
    if (!$archive) { throw 'Google catalogue has no Windows Platform Tools archive.' }
    $name = $archive.SelectSingleNode("./*[local-name()='url']").InnerText
    $checksum = $archive.SelectSingleNode("./*[local-name()='checksum']").InnerText.Trim()
    $size = [long]$archive.SelectSingleNode("./*[local-name()='size']").InnerText
    if ($name -notmatch '^platform-tools_r[0-9][A-Za-z0-9._-]*-win\.zip$' -or
        $checksum -notmatch '^(?:[0-9a-fA-F]{40}|[0-9a-fA-F]{64})$' -or $size -lt 1 -or $size -gt 200000000) {
        throw 'Unexpected Google Platform Tools archive metadata.'
    }
    [PSCustomObject]@{ Url = 'https://dl.google.com/android/repository/' + $name; Size = $size;
        Hash = $checksum; Algorithm = $(if ($checksum.Length -eq 64) { 'SHA256' } else { 'SHA1' }) }
}
function Expand-PlatformArchive([string]$Zip, [string]$Destination) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $base = [IO.Path]::GetFullPath($Destination).TrimEnd('\','/') + [IO.Path]::DirectorySeparatorChar
    New-Item -ItemType Directory -Path $Destination -Force | Out-Null
    $archive = [IO.Compression.ZipFile]::OpenRead($Zip)
    try {
        $total = 0L
        foreach ($entry in $archive.Entries) {
            $name = $entry.FullName.Replace('\','/')
            $total += $entry.Length
            if ($name -notmatch '^platform-tools/' -or $name -match '(^|/)\.\.(/|$)|:|^/' -or
                $total -gt 500000000 -or (($entry.ExternalAttributes -shr 16) -band 0xF000) -eq 0xA000) {
                throw 'Unsafe or unexpectedly large Platform Tools archive.'
            }
            $path = [IO.Path]::GetFullPath((Join-Path $Destination $name))
            if (!$path.StartsWith($base, [StringComparison]::OrdinalIgnoreCase)) { throw 'Archive path escapes its folder.' }
        }
        # Extract only after every archive entry passes the path and size checks.
        foreach ($entry in $archive.Entries) {
            $path = Join-Path $Destination $entry.FullName
            if ($entry.FullName.EndsWith('/')) { New-Item -ItemType Directory -Path $path -Force | Out-Null }
            else {
                New-Item -ItemType Directory -Path (Split-Path -Parent $path) -Force | Out-Null
                [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $path, $false)
            }
        }
    } finally { $archive.Dispose() }
}
function Install-PlatformTools([string]$CacheRoot) {
    Write-Host 'ADB was not found in the saved location, this folder, PATH, standard SDK folders or a running ADB process.'
    Write-Host 'I can download Google Android Platform Tools into your local user folder and remember the path.'
    Write-Host 'Google SDK licence: https://developer.android.com/studio/terms'
    if ((Ask 'Accept the Google SDK licence and download Platform Tools? Y/N') -notmatch '^(?i)y(es)?$') {
        throw [OperationCanceledException]::new('Platform Tools download declined.')
    }
    Write-Host 'Reading the Windows download and checksum from Google...'
    $catalogue = Invoke-WebRequest -UseBasicParsing -Uri 'https://dl.google.com/android/repository/repository2-1.xml' -TimeoutSec 60 -MaximumRedirection 0
    $metadata = Read-PlatformMetadata $catalogue.Content
    $base = [IO.Path]::GetFullPath($CacheRoot).TrimEnd('\','/') + [IO.Path]::DirectorySeparatorChar
    New-Item -ItemType Directory -Path $CacheRoot -Force | Out-Null
    $stage = Join-Path $CacheRoot ('download-' + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $stage | Out-Null
    $zip = Join-Path $stage 'platform-tools.zip'
    Write-Host ('Downloading Google Platform Tools (' + [Math]::Ceiling($metadata.Size / 1MB) + ' MB)...')
    Invoke-WebRequest -UseBasicParsing -Uri $metadata.Url -OutFile $zip -TimeoutSec 60 -MaximumRedirection 0
    if ((Get-Item -LiteralPath $zip).Length -ne $metadata.Size -or
        (Get-FileHash -LiteralPath $zip -Algorithm $metadata.Algorithm).Hash -ne $metadata.Hash) {
        throw 'Google Platform Tools download failed its size/checksum check. Nothing will be executed.'
    }
    Expand-PlatformArchive $zip (Join-Path $stage 'unpacked')
    $unpacked = Join-Path $stage 'unpacked/platform-tools'
    $exe = Join-Path $unpacked 'adb.exe'
    if (!(Test-AdbExecutable $exe)) { throw 'Downloaded Platform Tools did not contain a working adb.exe.' }
    $destination = Join-Path $CacheRoot ('platform-tools-' + [Guid]::NewGuid().ToString('N'))
    foreach ($movePath in @($unpacked,$destination)) {
        if (![IO.Path]::GetFullPath($movePath).StartsWith($base,[StringComparison]::OrdinalIgnoreCase)) { throw 'Unexpected tool-cache path.' }
    }
    Move-Item -LiteralPath $unpacked -Destination $destination
    Remove-Item -LiteralPath $zip
    Write-Host 'Platform Tools are ready. No administrator access or system PATH change was needed.'
    return (Join-Path $destination 'adb.exe')
}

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
    $found = @()
    foreach ($row in $rows) {
        if ($row -notmatch '^(\S+)\s+device\s*$') { continue }
        $serial = $Matches[1]
        if ($serial.StartsWith('emulator-')) { continue }
        $kind = (Adb @('-s', $serial, 'shell', 'getprop', 'ro.build.characteristics')).Trim()
        $isWatch = $kind -match '(^|,)watch(,|$)'
        if (($Target -eq 'Watch') -ne $isWatch) { continue }
        $hardware = (Adb @('-s', $serial, 'shell', 'getprop', 'ro.serialno')).Trim()
        $androidId = (Adb @('-s', $serial, 'shell', 'settings', 'get', 'secure', 'android_id')).Trim()
        if ($androidId -match '^[0-9a-fA-F]{16}$' -and $androidId -ne '0000000000000000') {
            $hardware = 'android:' + $androidId + ':serial:' + $hardware
        } elseif ([string]::IsNullOrWhiteSpace($hardware) -or $hardware -match '^(?i:unknown|null|0|0123456789abcdef|0+)$') {
            $hardware = 'address:' + $serial
        }
        $found += [PSCustomObject]@{ Serial = $serial; Identity = $hardware; Connections = 1;
            Model = (Adb @('-s', $serial, 'shell', 'getprop', 'ro.product.model')).Trim() }
    }
    foreach ($group in @($found | Group-Object Identity)) {
        $chosen = @($group.Group | Sort-Object @{Expression={ if ($_.Serial -eq $script:PreferredSerial) { 0 } else { 1 } }}, Serial)[0]
        $chosen.Connections = $group.Count
        $chosen
    }
}
try {
    $verifyBoth = $false
    if ($Target -eq 'Menu') {
        if ($VerifyOnly) { $verifyBoth = $true; $Target = 'Watch' }
        else {
            Write-Host 'Choose what you want to do:'
            Write-Host '1. Install or update the WATCH app (update the phone app first).'
            Write-Host '2. Install or update the PHONE app using a USB data cable.'
            Write-Host '3. Check both downloaded APKs without installing anything.'
            switch (Ask 'Enter 1, 2 or 3') {
                '1' { $Target = 'Watch' }
                '2' { $Target = 'Phone' }
                '3' { $Target = 'Watch'; $VerifyOnly = $true; $verifyBoth = $true }
                default { throw 'Choose 1, 2 or 3, or Q to cancel.' }
            }
        }
    }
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
    if ($VerifyOnly) {
        if ($verifyBoth) {
            & (Join-Path $env:WINDIR 'System32/WindowsPowerShell/v1.0/powershell.exe') -NoProfile -ExecutionPolicy Bypass -File $PSCommandPath -Target Phone -ManifestPath $manifestFull -VerifyOnly
            if ($LASTEXITCODE -ne 0) { throw 'Phone APK verification failed.' }
        }
        Write-Host 'Verification complete. No ADB or device operations performed.'
        exit 0
    }

    $cacheRoot = Join-Path $env:LOCALAPPDATA 'ControlInstaller'
    if ([string]::IsNullOrWhiteSpace($AdbPath)) { $AdbPath = Find-Adb $PSScriptRoot $cacheRoot }
    if ([string]::IsNullOrWhiteSpace($AdbPath)) { $AdbPath = Install-PlatformTools $cacheRoot }
    if (!(Test-AdbExecutable $AdbPath)) { throw 'The selected adb.exe did not run. Obtain official Google Platform Tools and try again.' }
    $script:AdbExe = (Resolve-Path -LiteralPath $AdbPath).Path
    Save-AdbLocation $cacheRoot $script:AdbExe
    Write-Host ('Using ADB: ' + $script:AdbExe)
    if ($Target -eq 'Phone') {
        Write-Host 'For USB phone installation: connect a USB data cable, unlock the phone, enable USB debugging in Developer options, and approve Allow USB debugging for this computer.'
        Write-Host 'This is separate from File transfer. You may instead open the phone APK using its file manager, as explained in the guide.'
    }
    Write-Host (Adb @('version'))
    $script:PreferredSerial = ''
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
        Write-Host 'On the watch, close the pairing-code screen: swipe right from the left edge to go Back to Wireless debugging.'
        Write-Host 'If you left Settings, open Settings > Developer options > Wireless debugging.'
        Write-Host 'Tap Device addresses & Port if needed to see the numeric Wi-Fi IP address and connection port.'
        Write-Host 'Use the CURRENT connection port on that main screen; it differs from the pairing port and can change between updates.'
        Write-Host 'Discovery may list a current connection endpoint below; confirm it against your watch.'
        try { Write-Host (Adb @('mdns', 'services')) }
        catch { Write-Host 'Discovery unavailable. Use the address on the watch instead.' }
        $connection = Endpoint (Ask 'Current connection address:port from the main Wireless debugging screen')
        $script:PreferredSerial = $connection
        Write-Host (Adb @('connect', $connection))
        $devices = @(Devices)
    }
    if ($devices.Count -eq 0) {
        throw "No authorized $Target found. Recheck the current watch port, or unlock/authorize the USB phone, and run again. Nothing was installed."
    }
    for ($i = 0; $i -lt $devices.Count; $i++) {
        Write-Host "$($i + 1). $($devices[$i].Model) [$($devices[$i].Serial)]"
        if ($devices[$i].Connections -gt 1) { Write-Host '   Multiple ADB addresses identify this same device; shown once.' }
    }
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
