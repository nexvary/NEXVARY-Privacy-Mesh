$ErrorActionPreference = 'Stop'
$files = @(Get-ChildItem -LiteralPath $PSScriptRoot -Filter 'Observed-*.csv' -File)
if (!$files.Count) { throw 'No manual observations' }
$summary = foreach ($file in $files) {
    $rows = @(Import-Csv -LiteralPath $file.FullName)
    if ($rows.Count -ne 20 -or @($rows.ID | Sort-Object -Unique).Count -ne 20) { throw 'Incomplete observations' }
    foreach ($row in $rows) {
        if ($row.ID -notmatch '^Phone(One|Two)-([1-9]|1[0-9]|20)$' -or $row.Status -notin @('PASS','FAILED','PARTIAL','BLOCKED','NOT RUN')) { throw 'Invalid result' }
    }
    $rows | Group-Object Status | Select-Object Name,Count
}
$summary | ConvertTo-Json | Out-File -Encoding UTF8 -NoClobber (Join-Path $PSScriptRoot ('Field-'+[guid]::NewGuid().ToString()+'.json'))
