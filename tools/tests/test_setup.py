"""Hermetic PS 5.1 setup checks: fake ADB and mocked Google downloads; never contact a device."""
from pathlib import Path
import ast, hashlib, os, subprocess, tempfile, zipfile

root = Path(__file__).resolve().parents[2]
with tempfile.TemporaryDirectory(prefix='controller-setup-qa-') as temporary:
    qa = Path(temporary)
    module = ast.parse((root/'tools/tests/test_installer.py').read_text(encoding='utf-8'))
    source = next(ast.literal_eval(n.value) for n in module.body if isinstance(n, ast.Assign)
                  and any(isinstance(t,ast.Name) and t.id=='source' for t in n.targets))
    (qa/'FakeAdb.cs').write_text(source,encoding='utf-8')
    csc = Path(os.environ['WINDIR'])/'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
    subprocess.run([str(csc),'/nologo','/out:'+str(qa/'adb.exe'),str(qa/'FakeAdb.cs')],check=True,capture_output=True)
    with zipfile.ZipFile(qa/'good.zip','w') as archive:
        archive.write(qa/'adb.exe','platform-tools/adb.exe')
        archive.writestr('platform-tools/NOTICE.txt','Fixture only')
    with zipfile.ZipFile(qa/'escape.zip','w') as archive:
        archive.writestr('platform-tools/../../escape.txt','must not extract')
    with zipfile.ZipFile(qa/'link.zip','w') as archive:
        entry=zipfile.ZipInfo('platform-tools/link');entry.create_system=3
        entry.external_attr=(0o120777 << 16)
        archive.writestr(entry,'../../escape.txt')
    payload=(qa/'good.zip').read_bytes()
    metadata=f'''<sdk-repository><remotePackage path="platform-tools"><archives><archive>
<host-os>windows</host-os><complete><size>{len(payload)}</size>
<checksum>{hashlib.sha256(payload).hexdigest()}</checksum>
<url>platform-tools_r99.0.0-win.zip</url></complete></archive></archives></remotePackage></sdk-repository>'''
    (qa/'catalogue.xml').write_text(metadata,encoding='utf-8')
    harness=r'''
$ErrorActionPreference = 'Stop'
$folder = $env:SETUP_QA_FOLDER
$tokens=$null; $errors=$null
$ast=[Management.Automation.Language.Parser]::ParseFile($env:SETUP_QA_INSTALLER,[ref]$tokens,[ref]$errors)
if ($errors.Count) { throw 'Installer parser errors' }
foreach ($function in $ast.FindAll({param($node) $node -is [Management.Automation.Language.FunctionDefinitionAst]},$false)) {
    . ([ScriptBlock]::Create($function.Extent.Text))
}
# Private-process stubs prevent discovery or downloads outside this fixture.
Import-Module Microsoft.PowerShell.Utility
function Get-Command { param($Name,$ErrorAction) return $null }
function Get-Process { param($Name,$ErrorAction) return @() }
function Ask { param($Prompt) return 'Y' }
function Invoke-WebRequest {
    param([switch]$UseBasicParsing,$Uri,$TimeoutSec,$MaximumRedirection,$OutFile)
    if ($Uri -eq 'https://dl.google.com/android/repository/repository2-1.xml') {
        return @{ Content = $script:catalogue }
    }
    if ($Uri -ne 'https://dl.google.com/android/repository/platform-tools_r99.0.0-win.zip') { throw 'Unexpected download URL' }
    Copy-Item -LiteralPath (Join-Path $folder 'good.zip') -Destination $OutFile
}
$script:catalogue = Get-Content -LiteralPath (Join-Path $folder 'catalogue.xml') -Raw
$metadata = Read-PlatformMetadata $script:catalogue
if ($metadata.Algorithm -ne 'SHA256') { throw 'Wrong checksum algorithm' }
Write-Output 'official-catalogue-parsing: passed'
$sha1 = [BitConverter]::ToString([Security.Cryptography.SHA1]::Create().ComputeHash([IO.File]::ReadAllBytes((Join-Path $folder 'good.zip')))).Replace('-','')
if ((Read-PlatformMetadata ($script:catalogue.Replace($metadata.Hash,$sha1))).Algorithm -ne 'SHA1') { throw 'Google SHA1 catalogue not supported' }
Write-Output 'google-sha1-metadata-supported: passed'
try { Read-PlatformMetadata ($script:catalogue.Replace('platform-tools_r99.0.0-win.zip','https://example.invalid/evil.zip')); throw 'Accepted foreign URL' }
catch { if ($_.Exception.Message -eq 'Accepted foreign URL') { throw } }
Write-Output 'foreign-download-url-rejected: passed'
try { Read-PlatformMetadata '<!DOCTYPE x [<!ENTITY e SYSTEM "file:///never-read">]><x>&e;</x>'; throw 'Accepted external entity' }
catch { if ($_.Exception.Message -eq 'Accepted external entity') { throw } }
Write-Output 'external-xml-entity-rejected: passed'
foreach ($name in @('escape','link')) {
    try { Expand-PlatformArchive (Join-Path $folder ($name+'.zip')) (Join-Path $folder $name); throw 'Accepted unsafe ZIP' }
    catch { if ($_.Exception.Message -eq 'Accepted unsafe ZIP') { throw } }
    if (Test-Path -LiteralPath (Join-Path $folder 'escape.txt')) { throw 'Archive escaped its destination' }
    Write-Output ($name+'-archive-rejected: passed')
}
$cache=Join-Path $folder 'cache'
$exe=Install-PlatformTools $cache
if (!(Test-AdbExecutable $exe)) { throw 'Downloaded fixture ADB did not run' }
Write-Output 'verified-download-extraction: passed'
Save-AdbLocation $cache $exe
if ((Find-Adb (Join-Path $folder 'elsewhere') $cache) -ne $exe) { throw 'Saved ADB not reused' }
Write-Output 'saved-path-reused: passed'
Remove-Item -LiteralPath $exe
if ($null -ne (Find-Adb (Join-Path $folder 'elsewhere') $cache)) { throw 'Missing cached executable was trusted' }
Write-Output 'missing-cached-adb-rejected: passed'
$hash=(Read-PlatformMetadata $script:catalogue).Hash
$script:catalogue=$script:catalogue.Replace($hash,('0'*64))
try { Install-PlatformTools (Join-Path $folder 'bad-checksum'); throw 'Accepted bad download hash' }
catch { if ($_.Exception.Message -eq 'Accepted bad download hash') { throw } }
Write-Output 'download-checksum-mismatch-rejected: passed'
Write-Output 'Ten isolated setup scenarios passed; no network or real ADB/device was used.'
'''
    (qa/'harness.ps1').write_text(harness,encoding='utf-8')
    env=os.environ.copy()
    env.update(SETUP_QA_FOLDER=str(qa),SETUP_QA_INSTALLER=str(root/'tools/Install-Controller.ps1'),
               CONTROLLER_INSTALLER_CASE='NORMAL',CONTROLLER_INSTALLER_LOG=str(qa/'fake.log'),
               LOCALAPPDATA=str(qa/'local-data'),ANDROID_HOME=str(qa/'no-sdk'),ANDROID_SDK_ROOT=str(qa/'no-sdk'))
    pwsh=Path(os.environ['WINDIR'])/'System32/WindowsPowerShell/v1.0/powershell.exe'
    result=subprocess.run([str(pwsh),'-NoProfile','-ExecutionPolicy','Bypass','-File',str(qa/'harness.ps1')],
                          text=True,capture_output=True,env=env,timeout=60)
    print(result.stdout,end='')
    if result.returncode: raise AssertionError(result.stderr)
