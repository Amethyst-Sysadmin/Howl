#requires -Version 7.0
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$PhoneApk,
    [Parameter(Mandatory)][string]$WatchApk,
    [Parameter(Mandatory)][string]$OutputDirectory,
    [Parameter(Mandatory)][string]$AaptPath,
    [Parameter(Mandatory)][string]$ApkSignerPath,
    [string]$PhoneFileName = 'howl.apk',
    [string]$WatchFileName = 'howl-watch.apk',
    [string]$GuideName = 'Installation.html',
    [string]$GuideSource = (Join-Path $PSScriptRoot '../docs/watch-installation.md')
)
$ErrorActionPreference = 'Stop'
# Publisher-only tool. It consumes final signed APKs; it does not build, sign, publish or fetch keys.
foreach ($name in @($PhoneFileName,$WatchFileName)) {
    if ($name -notmatch '^[A-Za-z0-9][A-Za-z0-9._-]*\.apk$') { throw 'Expected a plain APK filename.' }
}
if ($PhoneFileName -eq $WatchFileName -or $GuideName -notmatch '^[A-Za-z0-9][A-Za-z0-9._-]*\.html$') {
    throw 'Use distinct APK names and a plain HTML guide filename.'
}
function Read-Apk([string]$Path,[string]$Role,[string]$Name) {
    $source = (Resolve-Path -LiteralPath $Path).Path
    $badging = @(& $AaptPath dump badging $source 2>&1)
    if ($LASTEXITCODE -ne 0) { throw "Cannot inspect $Role APK." }
    $line = $badging | Where-Object { $_ -match '^package: ' } | Select-Object -First 1
    $match = [regex]::Match([string]$line,"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']*)'")
    if (!$match.Success) { throw "Cannot read $Role APK identity/version." }
    $watchFeature = ($badging -join "`n") -match "uses-feature: name='android.hardware.type.watch'"
    if (($Role -eq 'watch') -ne $watchFeature) { throw "The $Role APK is for the other device type." }
    $signing = @(& $ApkSignerPath verify --print-certs $source 2>&1)
    if ($LASTEXITCODE -ne 0) { throw "Cannot verify $Role APK signature." }
    $certificates = @($signing | ForEach-Object {
        if ([string]$_ -match '^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})') { $Matches[1].ToLowerInvariant() }
    } | Sort-Object -Unique)
    if ($certificates.Count -ne 1) { throw 'Expected one verified matching signer per APK.' }
    return @{ file = $Name; applicationId = $match.Groups[1].Value; versionCode = [int]$match.Groups[2].Value;
        versionName = $match.Groups[3].Value; sha256 = (Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash;
        bytes = (Get-Item -LiteralPath $source).Length; certificateSha256 = $certificates[0] }
}
$phone = Read-Apk $PhoneApk 'phone' $PhoneFileName
$watch = Read-Apk $WatchApk 'watch' $WatchFileName
if ($phone.applicationId -ne $watch.applicationId -or $phone.certificateSha256 -ne $watch.certificateSha256) {
    throw 'Phone/watch package IDs and signing certificates must match.'
}
$destination = [IO.Path]::GetFullPath($OutputDirectory)
if (Test-Path -LiteralPath $destination) {
    if ((Get-ChildItem -LiteralPath $destination -Force | Measure-Object).Count -gt 0) {
        throw 'Output directory must be new or empty; existing releases are left untouched.'
    }
} else { New-Item -ItemType Directory -Path $destination -Force | Out-Null }
Copy-Item -LiteralPath $PhoneApk -Destination (Join-Path $destination $PhoneFileName)
Copy-Item -LiteralPath $WatchApk -Destination (Join-Path $destination $WatchFileName)
foreach ($name in @('Install-Controller.ps1','Start-Installer.cmd')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $name) -Destination (Join-Path $destination $name)
}
@{ schemaVersion = 1; phone = $phone; watch = $watch } | ConvertTo-Json -Depth 5 |
    Set-Content -LiteralPath (Join-Path $destination 'verification.json') -Encoding UTF8
& (Join-Path $PSScriptRoot 'Build-InstallGuide.ps1') -SourcePath $GuideSource -OutputPath (Join-Path $destination $GuideName) -PhoneFileName $PhoneFileName -WatchFileName $WatchFileName
foreach ($role in @('Watch','Phone')) {
    & (Join-Path $env:WINDIR 'System32/WindowsPowerShell/v1.0/powershell.exe') -NoProfile -ExecutionPolicy Bypass -File (Join-Path $destination 'Install-Controller.ps1') -Target $role -VerifyOnly
    if ($LASTEXITCODE -ne 0) { throw "Packaged $role verification failed." }
}
Write-Output 'Prepared matching signed APKs, manifest, menu launcher and self-contained illustrated guide.'
