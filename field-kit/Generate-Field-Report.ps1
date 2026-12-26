param([switch]$Build38)
$ErrorActionPreference = 'Stop'
$folder = Join-Path $HOME ('MeshFieldReports/' + $(if ($Build38) { '38' } else { '39' }))
$files = @(Get-ChildItem -LiteralPath $folder -Filter 'Observed-*.csv' -File)
if (!$files.Count) { throw 'No manual observations' }
$summary = foreach ($file in $files) {
    $rows = @(Import-Csv -LiteralPath $file.FullName)
    if ($rows.Count -ne 20 -or @($rows.ID | Sort-Object -Unique).Count -ne 20) { throw 'Incomplete observations' }
    foreach ($row in $rows) {
        if ($row.ID -notmatch '^Phone(One|Two)-([1-9]|1[0-9]|20)$' -or $row.Status -notin @('PASS','FAILED','PARTIAL','BLOCKED','NOT RUN')) { throw 'Invalid result' }
    }
    $labs = @($rows.ID | ForEach-Object { ($_ -split '-')[0] } | Sort-Object -Unique)
    if ($labs.Count -ne 1) { throw 'Mixed phone observations' }
    [pscustomobject]@{Phone=$labs[0];Counts=@($rows | Group-Object Status | Select-Object Name,Count)}
}
$summary | ConvertTo-Json -Depth 5 | Out-File -Encoding UTF8 -NoClobber (Join-Path $folder ('Field-'+[guid]::NewGuid().ToString()+'.json'))
