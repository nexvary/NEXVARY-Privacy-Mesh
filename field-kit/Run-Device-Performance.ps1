$ErrorActionPreference = 'Stop'
$apk = Join-Path $PSScriptRoot 'NEXVARY-Privacy-Mesh-1.1.0-RC1.3-Build38-Internal.apk'
$hash = '7df052a7f0b83b6f641658618ecd19f970eb996b85e09b10e5c94b0be07ffb27'
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $apk).Hash -ne $hash) { throw 'APK digest mismatch' }
$out = Join-Path $PSScriptRoot 'LocalReports'
& (Join-Path $PSScriptRoot 'Run-Field-Qualification.ps1') --mode check --lab --guide --minutes 60 --apk $apk --sha256 $hash --certificate ca76514fe15e22648dd38c2c76861744c45be6b1cda812c1f9c16108cc28daff --out $out
exit $LASTEXITCODE
