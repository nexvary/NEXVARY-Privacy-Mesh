# Use only on a NEW, isolated Android 17 AVD named MeshVerify39.
# Build the two matching instrumentation APKs with prepare_disposable_test.py.
# The folder layout below is relative to LabRoot. No user vault is accepted.
param([Parameter(Mandatory)][string]$LabRoot,
      [Parameter(Mandatory)][string]$AdbPath,
      [Parameter(Mandatory)][string]$Candidate)
$ErrorActionPreference = 'Stop'
$adb = $AdbPath
$out = $LabRoot
$testapk = Join-Path $out 'source\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk'
$s='emulator-5584'
$d='com.nexvary.privacymesh.debug'
if ((& $adb -s $s emu avd name | Select-Object -First 1) -ne 'MeshVerify39'){throw 'wrong guest'}
function Install-MeshLab([string]$File) {
 if(!(Test-Path $File)){throw "missing $File"}
 $result=& $adb -s $s install -r -t $File
 $result
 if($LASTEXITCODE -or !($result -match 'Success')){throw 'install'}
}
function Test-MeshStep([string]$Scenario,[string]$Expected) {
 Get-Date -Format o
 $result=& $adb -s $s shell am instrument -w -e scenario $Scenario "$d.test/com.nexvary.privacymesh.LabRunner"
 $result
 if(!($result -match $Expected)){throw $Scenario}
}
function Read-MeshState {
 & $adb -s $s shell "dumpsys package $d | grep -E 'versionCode=|firstInstallTime=|lastUpdateTime=|userId='; run-as $d sha256sum files/synthetic-check"
}
$old="$out\old38\app\build\outputs\apk"
$final=$Candidate
if((Get-FileHash $final).Hash -ne '097857bf9b2833084c0ec35867cdce7845a49711079d9bdccbe0a7ae1be46780'){throw 'sha'}
if ((& $adb -s $s shell pm list packages $d) -contains "package:$d") {
    throw 'Use a fresh AVD'
}
Install-MeshLab "$old\debug\app-debug.apk"
Install-MeshLab "$old\androidTest\debug\app-debug-androidTest.apk"
& $adb -s $s shell "run-as $d mkdir -p files; run-as $d sh -c 'printf synthetic > files/qa-disposable-39'"
if ((& $adb -s $s shell "run-as $d cat files/qa-disposable-39") -ne 'synthetic'){throw 'marker'}
Test-MeshStep views 'MESH_LAB_OK'
Test-MeshStep restore 'MESH_MIGRATION_OK'
Test-MeshStep seed 'MESH_RECORDS_OK seed 250'
Test-MeshStep check-records 'MESH_RECORDS_OK check-records 250'
Read-MeshState
Install-MeshLab $final
Install-MeshLab $testapk
Read-MeshState
Test-MeshStep check-records 'MESH_RECORDS_OK check-records 250'
& $adb -s $s shell am force-stop $d
Test-MeshStep check-records 'MESH_RECORDS_OK check-records 250'
Read-MeshState
'UPGRADE_OK'
