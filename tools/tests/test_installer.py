from pathlib import Path
import hashlib, json, os, subprocess, zipfile, tempfile, shutil

root=Path(__file__).resolve().parents[2]
qa_session=tempfile.TemporaryDirectory(prefix='controller-installer-qa-')
qa=Path(qa_session.name)
source=r'''
using System;
using System.IO;
class FakeAdb {
 static int Main(string[] a) {
  string mode=Environment.GetEnvironmentVariable("CONTROLLER_INSTALLER_CASE");
  string log=Environment.GetEnvironmentVariable("CONTROLLER_INSTALLER_LOG");
  File.AppendAllText(log, (a.Length>0?a[0]:"empty")+"\n");
  if(a[0]=="version") {Console.WriteLine("Android Debug Bridge version 1.0.41");return 0;}
  if(a[0]=="devices") {
   Console.WriteLine("List of devices attached");
   if(mode!="NONE" && (mode!="PAIR" || File.Exists(log+".connected"))) {
    Console.WriteLine("qa-watch\tdevice"); Console.WriteLine("qa-phone\tdevice");
    Console.WriteLine("emulator-1234\tdevice");
    if(mode=="MULTI" || mode=="NOID" || mode=="GENERIC") Console.WriteLine("qa-watch-b\tdevice");
    if(mode=="DUPLICATE") Console.WriteLine("qa-watch-alias\tdevice");
   } return 0;
  }
  if(a[0]=="mdns") {Console.WriteLine("Discovery test fixture");return 0;}
  if(a[0]=="pair") {Console.WriteLine("Successfully paired to fixture");return 0;}
  if(a[0]=="connect") {
   if(mode=="NONE") {Console.WriteLine("Connection refused");return 1;}
   File.WriteAllText(log+".connected", "connected"); Console.WriteLine("connected to fixture");return 0;
  }
  if(a[0]=="-s") {
   string serial=a[1];
   if(a[2]=="install") {
    if(a.Length!=5 || a[3]!="-r") return 2;
    File.AppendAllText(log,"INSTALL|"+serial+"|"+Path.GetFileName(a[4])+"\n");
    Console.WriteLine("Success");return 0;
   }
   if(a[3]=="getprop") {
    if(a[4]=="ro.build.characteristics") Console.WriteLine(serial.Contains("watch")?"nosdcard,watch":"nosdcard");
    else if(a[4]=="ro.serialno") Console.WriteLine(mode=="NOID"?"unknown":mode=="GENERIC"?"factory-default":serial.Replace("-alias",""));
    else Console.WriteLine(serial.Contains("watch")?"Test watch":"Test phone");return 0;
   }
   if(a[3]=="settings") {Console.WriteLine(mode=="GENERIC"?(serial.EndsWith("-b")?"0000000000000002":"0000000000000001"):"null");return 0;}
   if(a[3]=="dumpsys") {Console.WriteLine("versionCode="+(serial.Contains("watch")?"3":"215")+" minSdk=30");return 0;}
  }
  return 2;
 }
}
'''
(qa/'FakeAdb.cs').write_text(source,encoding='utf-8')
csc=Path(os.environ['WINDIR'])/'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
subprocess.run([str(csc),'/nologo','/out:'+str(qa/'adb.exe'),str(qa/'FakeAdb.cs')],check=True,capture_output=True)
for role in ['phone','watch']:
    with zipfile.ZipFile(qa/f'fixture-{role}.apk','w') as z:
        z.writestr('AndroidManifest.xml','manifest '+('android.hardware.type.watch' if role=='watch' else 'phone'))
def entry(role,version):
    file=f'fixture-{role}.apk'
    return dict(file=file,sha256=hashlib.sha256((qa/file).read_bytes()).hexdigest(),applicationId='com.example.controller',versionCode=version)
base=dict(schemaVersion=1,phone=entry('phone',215),watch=entry('watch',3))
pwsh=Path(os.environ['WINDIR'])/'System32/WindowsPowerShell/v1.0/powershell.exe'
def run(name,inputs='Y\n',mode='NORMAL',target='Watch',expected=0,serial=None,alter=None):
    manifest=json.loads(json.dumps(base))
    if alter: alter(manifest)
    path=qa/f'{name}.json'; path.write_text(json.dumps(manifest),encoding='utf-8')
    log=qa/f'{name}.log'
    if log.exists(): log.unlink()
    connection=Path(str(log)+'.connected')
    if connection.exists(): connection.unlink()
    env=os.environ.copy(); env.update(CONTROLLER_INSTALLER_CASE=mode,CONTROLLER_INSTALLER_LOG=str(log),LOCALAPPDATA=str(qa/'local-data'))
    args=[str(pwsh),'-NoProfile','-ExecutionPolicy','Bypass','-File',str(root/'tools/Install-Controller.ps1'),
        '-ManifestPath',str(path),'-AdbPath',str(qa/'adb.exe'),'-Target',target]
    result=subprocess.run(args,input=inputs,text=True,capture_output=True,env=env,timeout=40)
    if result.returncode!=expected: raise AssertionError(name+': '+result.stdout+result.stderr)
    calls=log.read_text() if log.exists() else ''
    installs=[line for line in calls.splitlines() if line.startswith('INSTALL|')]
    if serial:
        role = 'watch' if target == 'Menu' else target.lower()
        assert installs==[f'INSTALL|{serial}|fixture-{role}.apk'],(name,installs)
    else: assert not installs,(name,installs)
    print(name+': passed')
run('watch-update',serial='qa-watch')
run('phone-update',target='Phone',serial='qa-phone')
run('multiple-watches','2\nY\n',mode='MULTI',serial='qa-watch-b')
run('cancel','N\n',expected=2)
run('wrong-apk',expected=1,alter=lambda m:m.update(watch=entry('phone',3)))
run('bad-hash',expected=1,alter=lambda m:m['watch'].update(sha256='0'*64))
run('invalid-package',expected=1,alter=lambda m:[m[k].update(applicationId='bad;command') for k in ['phone','watch']])
run('refused-port','Y\nwatch.local:12345\n',mode='NONE',expected=1)
run('first-pair','N\nwatch.local:12346\n123456\nwatch.local:12345\nY\n',mode='PAIR',serial='qa-watch')
run('duplicate-addresses-one-watch',mode='DUPLICATE',serial='qa-watch')
run('same-model-without-device-id','2\nY\n',mode='NOID',serial='qa-watch-b')
run('same-factory-serial-different-devices','2\nY\n',mode='GENERIC',serial='qa-watch-b')
run('menu-watch','1\nY\n',target='Menu',serial='qa-watch')
run('menu-verify-both','3\n',target='Menu')
run('menu-cancel','Q\n',target='Menu',expected=2)
# Exercise the exact documented default without ManifestPath, from another working folder.
shutil.copyfile(root/'tools/Install-Controller.ps1',qa/'Install-Controller.ps1')
(qa/'verification.json').write_text(json.dumps(base),encoding='utf-8')
result=subprocess.run([str(pwsh),'-NoProfile','-ExecutionPolicy','Bypass','-File',
    str(qa/'Install-Controller.ps1'),'-VerifyOnly'],cwd=root,text=True,capture_output=True,timeout=40)
assert result.returncode==0, result.stdout+result.stderr
assert 'Verification complete. No ADB or device operations performed.' in result.stdout, result.stdout
print('default-manifest-from-other-folder: passed')
print('Sixteen isolated PowerShell 5.1 installer scenarios passed; no real ADB/device was used.')
