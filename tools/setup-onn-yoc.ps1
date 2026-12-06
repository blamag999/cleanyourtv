# Build and apply the accepted onn. 4K Streaming Box (YOC) profile.
[CmdletBinding()]
param(
    [string]$Serial,
    [string]$ApkPath,
    [switch]$VerifyOnly
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$apply = Join-Path $PSScriptRoot 'restore-custom-box.ps1'
$arguments = @{
    ProfilePath = Join-Path $PSScriptRoot 'profiles/onn-yoc-api34.json'
    VerifyOnly = $VerifyOnly
}
if ($Serial) { $arguments.Serial = $Serial }
if (!$VerifyOnly) {
    if (!$ApkPath) {
        $launcher = Join-Path $repo 'launcher'
        & (Join-Path $launcher 'gradlew.bat') -p $launcher ':app:assembleRelease' '-PlauncherApplicationId=com.gathin.tvhome.preview'
        if ($LASTEXITCODE -ne 0) { throw 'CleanYourTV build failed.' }
        $ApkPath = Join-Path $launcher 'app/build/outputs/apk/release/app-release.apk'
    }
    $arguments.ApkPath = (Resolve-Path -LiteralPath $ApkPath).Path
}
& $apply @arguments
