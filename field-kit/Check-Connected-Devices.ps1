$ErrorActionPreference = 'Stop'
$rows = @(& adb devices)
if ($LASTEXITCODE) { throw 'ADB unavailable' }
[pscustomobject]@{
    AuthorizedUSBSelectionsToVerify = @($rows | Where-Object { $_ -match '^[a-zA-Z0-9_.-]+\s+device$' -and $_ -notmatch '^emulator-' }).Count
    Unauthorized = @($rows | Where-Object { $_ -match '\s+unauthorized$' }).Count
}
