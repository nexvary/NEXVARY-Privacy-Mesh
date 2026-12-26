[CmdletBinding()]
param(
    [ValidateSet('Menu','Plan','Verify','Check','Install','Guide','Performance')]
    [string]$Action = 'Menu',
    [string]$Sha256 = $env:MESH_RC14_SHA256,
    [string]$Apk,
    [switch]$Build38
)
$ErrorActionPreference = 'Stop'
$certificate = 'ca76514fe15e22648dd38c2c76861744c45be6b1cda812c1f9c16108cc28daff'
$variant = '1.1.0-RC1.4-Build39'
if ($Build38) {
    $variant = '1.1.0-RC1.3-Build38'
    $Sha256 = '94b44f805b81171a2af7dbcb6f80b9bb81983c0ed5472c937d320ab5d4a7fcc2'
}
Write-Host "NEXVARY Mesh Internal | $variant"
if ($Action -eq 'Menu') {
    Write-Host '1  Plan / خطة التجربة'
    Write-Host '2  Verify APK / التحقق من الملف'
    Write-Host '3  Check both USB phones / فحص الهاتفين'
    Write-Host '4  Install or upgrade after confirmation / تثبيت أو ترقية بعد التأكيد'
    Write-Host '5  Guided checks / اختبار موجّه'
    Write-Host '6  Sample for 120 minutes / قياس لمدة ساعتين'
    $choice = Read-Host 'Select 1–6 or Enter to quit / اختر رقمًا أو اخرج بالضغط على إدخال'
    if (!$choice) { exit 0 }
    if ($choice -notmatch '^[1-6]$') { throw 'Invalid selection / اختيار غير صالح' }
    $Action = @('Plan','Verify','Check','Install','Guide','Performance')[[int]$choice - 1]
}
$options = @()
if ($Build38) { $options += '--legacy-38' }
if ($Action -ne 'Plan') {
    if (!$Apk) { $Apk = Join-Path $PSScriptRoot "NEXVARY-Privacy-Mesh-$variant-Internal.apk" }
    if ($Sha256 -notmatch '^[a-fA-F0-9]{64}$') {
        throw 'Missing trusted SHA-256. Supply -Sha256 from the independent owner report / يلزم ملخص الملف من تقرير المالك المستقل'
    }
    $options += @('--apk',$Apk,'--sha256',$Sha256,'--certificate',$certificate)
    if ($Action -eq 'Verify') {
        $options += @('--mode','apk')
    } else {
        Write-Host 'Two authorized USB lab phones only. Back up first. Stop if an upgrade appears as clean.'
        Write-Host 'استخدم هاتفين تجريبيين مصرحًا بهما فقط. احفظ نسخة احتياطية وتوقف إذا ظهرت الترقية كتثبيت جديد.'
        $mode = if ($Action -eq 'Install') { 'install' } else { 'check' }
        $options += @('--mode',$mode,'--lab')
        if ($Action -in @('Guide','Performance','Install')) { $options += '--guide' }
        if ($Action -eq 'Performance') { $options += @('--minutes','120') }
    }
}
& (Join-Path $PSScriptRoot 'Run-Field-Qualification.ps1') @options
exit $LASTEXITCODE
