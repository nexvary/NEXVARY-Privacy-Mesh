param([switch]$Build38, [string]$Sha256 = $env:MESH_RC14_SHA256, [string]$Apk)
$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'Start-Nexvary-Testing.ps1') -Action Performance @PSBoundParameters
exit $LASTEXITCODE
