#requires -Version 7.0
param(
    [string]$SourcePath = (Join-Path $PSScriptRoot '../docs/watch-installation.md'),
    [string]$OutputPath = (Join-Path $PSScriptRoot '../docs/watch-installation.html'),
    [string]$PhoneFileName = '',
    [string]$WatchFileName = ''
)
# Contributor packaging tool; end users need only the generated HTML and the PS 5.1 installer.
$ErrorActionPreference = 'Stop'
$source = (Resolve-Path -LiteralPath $SourcePath).Path
$sourceFolder = Split-Path -Parent $source
$markdown = Get-Content -LiteralPath $source -Raw
foreach ($name in @($PhoneFileName,$WatchFileName)) {
    if ($name -and $name -notmatch '^[A-Za-z0-9][A-Za-z0-9._-]*\.apk$') { throw 'Expected a plain APK filename.' }
}
if ($PhoneFileName) { $markdown = $markdown.Replace('howl.apk',$PhoneFileName) }
if ($WatchFileName) { $markdown = $markdown.Replace('howl-watch.apk',$WatchFileName) }
$body = (ConvertFrom-Markdown -InputObject $markdown).Html
$body = [regex]::Replace($body, 'src="([^"]+)"', [Text.RegularExpressions.MatchEvaluator]{
    param($match)
    $relative = $match.Groups[1].Value
    $path = [IO.Path]::GetFullPath((Join-Path $sourceFolder $relative))
    if (!$path.StartsWith($sourceFolder + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
        throw 'Guide images must be inside the source document folder.'
    }
    $mime = switch ([IO.Path]::GetExtension($path).ToLowerInvariant()) {
        '.svg' { 'image/svg+xml' }
        '.png' { 'image/png' }
        default { throw 'Only local SVG/PNG guide illustrations are supported.' }
    }
    return 'src="data:' + $mime + ';base64,' + [Convert]::ToBase64String([IO.File]::ReadAllBytes($path)) + '"'
})
$html = @"
<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Phone and watch installation guide</title><style>
body{font:17px/1.6 system-ui,sans-serif;color:#192b3b;background:#edf2f7;margin:0}main{max-width:1000px;margin:30px auto;padding:34px;background:white;border-radius:18px}
h1{font-size:2rem;line-height:1.2}h2{margin-top:2.2em;border-top:1px solid #d6e0e8;padding-top:1em}a{color:#075a91}code{background:#eaf0f6;padding:2px 5px;border-radius:4px}pre{background:#142335;color:#eff7ff;padding:18px;overflow:auto;border-radius:10px}pre code{background:none;padding:0}table{border-collapse:collapse;width:100%;font-size:.94em}td,th{border:1px solid #d6e0e8;padding:10px;text-align:left}img{display:block;width:100%;height:auto;margin:24px 0}blockquote{border-left:4px solid #0c7c86;margin-left:0;padding-left:20px}@media(max-width:700px){main{margin:0;padding:20px;border-radius:0}h1{font-size:1.6rem}table{display:block;overflow:auto}}@media print{body{background:white}main{margin:0;padding:0}pre{white-space:pre-wrap}img{break-inside:avoid}}
</style></head><body><main>$body</main></body></html>
"@
[IO.File]::WriteAllText([IO.Path]::GetFullPath($OutputPath), $html, [Text.UTF8Encoding]::new($false))
Write-Output 'Generated self-contained installation guide.'
