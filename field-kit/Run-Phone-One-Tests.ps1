param([switch]$Build38, [string]$Sha256 = $env:MESH_RC14_SHA256, [string]$Apk)
$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'Verify-APK.ps1') @PSBoundParameters
if ($LASTEXITCODE) { throw 'APK not verified' }
$folder = Join-Path $HOME ('MeshFieldReports/' + $(if ($Build38) { '38' } else { '39' }))
[void](New-Item -ItemType Directory -Force -Path $folder)
$file = Join-Path $folder ('Observed-'+[guid]::NewGuid().ToString()+'.csv')
Import-Csv (Join-Path $PSScriptRoot 'PhoneOne.csv') | ForEach-Object {
    Write-Output ($_.ID + ' ' + $_.Check)
    $answer = Read-Host 'Observed PASS / FAILED / PARTIAL / BLOCKED or enter for NOT RUN'
    if ($answer -notin @('PASS','FAILED','PARTIAL','BLOCKED')) { $answer = 'NOT RUN' }
    [pscustomobject]@{ID=$_.ID;Status=$answer.ToUpperInvariant()} | Export-Csv -Append -NoTypeInformation -Path $file
}
