$ErrorActionPreference = 'Stop'
foreach ($command in @('adb','java','py','python')) {
    [pscustomobject]@{Tool=$command;Available=[bool](Get-Command $command -CommandType Application -ErrorAction SilentlyContinue)}
}
Write-Output 'Use Python 3.10+, JDK 17 and Android SDK platform-tools and build-tools. Confirm using Verify-APK.ps1.'
