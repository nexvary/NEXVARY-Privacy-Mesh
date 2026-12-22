$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'Verify-APK.ps1')
if ($LASTEXITCODE) { throw 'APK not verified' }
$file = Join-Path $PSScriptRoot ('Observed-'+[guid]::NewGuid().ToString()+'.csv')
Import-Csv (Join-Path $PSScriptRoot 'PhoneOne.csv') | ForEach-Object {
    Write-Output ($_.ID + ' ' + $_.Check)
    $answer = Read-Host 'Observed PASS / FAILED / PARTIAL / BLOCKED or enter for NOT RUN'
    if ($answer -notin @('PASS','FAILED','PARTIAL','BLOCKED')) { $answer = 'NOT RUN' }
    [pscustomobject]@{ID=$_.ID;Status=$answer.ToUpperInvariant()} | Export-Csv -Append -NoTypeInformation -Path $file
}
