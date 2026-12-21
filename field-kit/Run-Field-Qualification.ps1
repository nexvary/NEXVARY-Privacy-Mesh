# Python and the Android SDK are local dependencies. This script never downloads software.
$ErrorActionPreference = 'Stop'
$entry = Join-Path $PSScriptRoot 'qualification.py'
if (Get-Command py.exe -CommandType Application -ErrorAction SilentlyContinue) {
    & py.exe -3 -I -B $entry @args
} elseif (Get-Command python.exe -CommandType Application -ErrorAction SilentlyContinue) {
    & python.exe -I -B $entry @args
} elseif ($IsLinux -or $IsMacOS) {
    & python3 -I -B $entry @args
} else {
    throw 'Install Python 3.10 or later and retry.'
}
exit $LASTEXITCODE
