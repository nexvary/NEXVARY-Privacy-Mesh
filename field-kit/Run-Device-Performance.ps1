$ErrorActionPreference = 'Stop'
$apk = Join-Path $PSScriptRoot 'NEXVARY-Privacy-Mesh-1.1.0-RC1.3-Build38-Internal.apk'
$hash = '94b44f805b81171a2af7dbcb6f80b9bb81983c0ed5472c937d320ab5d4a7fcc2'
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $apk).Hash -ne $hash) { throw 'APK digest mismatch' }
$out = Join-Path $PSScriptRoot 'LocalReports'
& (Join-Path $PSScriptRoot 'Run-Field-Qualification.ps1') --mode check --lab --guide --minutes 60 --apk $apk --sha256 $hash --certificate ca76514fe15e22648dd38c2c76861744c45be6b1cda812c1f9c16108cc28daff --out $out
exit $LASTEXITCODE
