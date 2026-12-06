<#
.SYNOPSIS
Profile for Samsung Galaxy S25 SM-S931B, user 0. Default action is preview.
.EXAMPLE
.\S25-Optimize.ps1
.EXAMPLE
.\S25-Optimize.ps1 -Apply -RemoveFilters
.EXAMPLE
.\S25-Optimize.ps1 -Apply -OptionalFeatures
.EXAMPLE
.\S25-Optimize.ps1 -Rollback .\S25-rollback-YYYYMMDD-HHMMSS.jsonl
.NOTES
After a reset, enable Wireless debugging and connect ADB first.
Core: features you previously declined, plus Smart Suggestions.
Secure Folder and shared Knox packages are kept.
OptionalFeatures: only use if you do not use any features listed in its preview.
RemoveFilters: removes only the 42 named add-on filters observed in your audit.
RemoveBixbyResources: removes the two observed offline voice input add-ons.
Removed add-ons must be downloaded again. Rollback restores disabled packages only.
OTA: keep updater packages intact. Turn off auto-download and, if available,
the new-update notification category in Settings. Check manually as needed.
OneDrive: add to Sleeping apps in Settings if background sync can be delayed.
#>
[CmdletBinding(DefaultParameterSetName = 'Optimize')]
param(
    [Parameter(ParameterSetName = 'Optimize')][switch]$Apply,
    [Parameter(ParameterSetName = 'Optimize')][switch]$OptionalFeatures,
    [Parameter(ParameterSetName = 'Optimize')][switch]$RemoveFilters,
    [Parameter(ParameterSetName = 'Optimize')][switch]$RemoveBixbyResources,
    [Parameter(Mandatory, ParameterSetName = 'Restore')][string]$Rollback,
    [string]$Serial
)

$ErrorActionPreference = 'Stop'
$adb = Get-Command adb -ErrorAction Stop

function Invoke-Adb {
    param([string[]]$Arguments, [switch]$WithoutSerial)
    $target = @()
    if (-not $WithoutSerial) { $target = @('-s', $Serial) }
    $output = @(& $adb @target @Arguments)
    if ($LASTEXITCODE -ne 0) {
        throw "ADB failed: $($Arguments -join ' ') $($output -join ' ')"
    }
    return $output
}

$devices = @(Invoke-Adb -WithoutSerial -Arguments @('devices') |
    ForEach-Object { if ($_ -match '^(\S+)\s+device\s*$') { $Matches[1] } })
if (-not $Serial) {
    if ($devices.Count -ne 1) { throw 'Connect one device or specify -Serial from adb devices.' }
    $Serial = $devices[0]
}
if ($Serial -cnotin $devices) { throw 'The selected device is offline or unauthorized.' }

$model = (Invoke-Adb -Arguments @('shell','getprop','ro.product.model') | Out-String).Trim()
if ($model -cne 'SM-S931B') { throw "Expected SM-S931B, found $model." }
$userId = (Invoke-Adb -Arguments @('shell','am','get-current-user') | Out-String).Trim()
if ($userId -ne '0') { throw 'Switch to the main Android user (0) first.' }

$core = [ordered]@{
    'com.samsung.android.dynamiclock' = 'Dynamic Lock Screen'
    'com.samsung.android.mdecservice' = 'Call and text on other devices'
    'com.samsung.android.smartsuggestions' = 'Samsung Smart Suggestions'
    'com.samsung.android.app.taskedge' = 'Tasks Edge panel'
    'com.samsung.android.widget.pictureframe' = 'Picture frame widget'
    'com.samsung.android.scloud' = 'Samsung Cloud'
    'com.samsung.android.spayfw' = 'Samsung Wallet framework'
    'com.samsung.android.samsungpass' = 'Samsung Pass'
    'com.samsung.android.samsungpassautofill' = 'Samsung Pass autofill'
    'com.facebook.appmanager' = 'Meta App Manager'
    'com.facebook.services' = 'Meta Services'
    'com.facebook.system' = 'Meta App Installer'
    'com.samsung.android.bixby.agent' = 'Bixby Voice'
    'com.samsung.android.bixby.wakeup' = 'Bixby Voice Wake-up'
}
$optional = [ordered]@{
    'com.samsung.android.inputshare' = 'Multi Control'
    'com.samsung.android.app.clipboardedge' = 'Clipboard Edge panel'
    'com.sec.android.app.quicktool' = 'Tools Edge panel'
}
$filters = @(
    'com.candycamera.android.filter.CK01'
    'com.candycamera.android.filter.NewYork14'
    'com.candycamera.android.filter.barcelona'
    'com.candycamera.android.filter.be'
    'com.candycamera.android.filter.blooming'
    'com.candycamera.android.filter.cardiff'
    'com.candycamera.android.filter.classic'
    'com.candycamera.android.filter.ivory'
    'com.candycamera.android.filter.kazan'
    'com.candycamera.android.filter.nairobi'
    'com.candycamera.android.filter.seoul'
    'com.candycamera.android.filter.shine'
    'com.candycamera.android.filter.springtime'
    'com.candycamera.android.filter.tehran'
    'com.candycamera.android.filter.weekend'
    'com.pinguo.camera360filter.c360alba'
    'com.pinguo.camera360filter.c360by1'
    'com.pinguo.camera360filter.c360by2'
    'com.pinguo.camera360filter.c360chihiro'
    'com.pinguo.camera360filter.c360deep'
    'com.pinguo.camera360filter.c360fresh'
    'com.pinguo.camera360filter.c360glossry'
    'com.pinguo.camera360filter.c360p1'
    'com.pinguo.camera360filter.c360rosy'
    'com.pinguo.camera360filter.c360sexylips'
    'com.pinguo.camera360filter.c360vivien'
    'com.pinguo.camera360filter.lomowarm'
    'com.samsung.android.filter.effect.antique'
    'com.samsung.android.filter.effect.blossom'
    'com.samsung.android.filter.effect.cool'
    'com.samsung.android.filter.effect.faded'
    'com.samsung.android.filter.effect.frosty'
    'com.samsung.android.filter.effect.lavender'
    'com.samsung.android.filter.effect.light'
    'com.samsung.android.filter.effect.nostalgia'
    'com.samsung.android.filter.effect.palmtree'
    'com.samsung.android.filter.effect.retro'
    'com.samsung.android.filter.effect.soft'
    'com.samsung.android.filter.effect.sunset'
    'com.samsung.android.filter.effect.sunshine'
    'com.samsung.android.filter.effect.vignette'
    'com.samsung.android.filter.effect.warm'
)

if ($Rollback -or $Apply) {
    $deviceId = (Invoke-Adb -Arguments @('shell','getprop','ro.serialno') | Out-String).Trim()
    if (-not $deviceId -or $deviceId -eq 'unknown') { throw 'Cannot identify the phone for rollback.' }
}

if ($Rollback) {
    $rows = @(Get-Content -LiteralPath $Rollback | ForEach-Object { $_ | ConvertFrom-Json })
    if ($rows.Count -lt 1 -or $rows[0].Device -cne $deviceId) {
        throw 'This rollback file belongs to a different phone or is invalid.'
    }
    for ($index = $rows.Count - 1; $index -ge 1; $index--) {
        $entry = $rows[$index]
        $wasInOldProfile = $entry.Package -ceq 'com.samsung.knox.securefolder'
        if ((-not $core.Contains($entry.Package) -and -not $optional.Contains($entry.Package) -and -not $wasInOldProfile) -or
            ($entry.State -notin @('default-state','enable'))) {
            throw 'Unexpected rollback entry.'
        }
        Invoke-Adb -Arguments @('shell','pm',$entry.State,'--user','0',$entry.Package)
    }
    return
}

$enabled = @(Invoke-Adb -Arguments @('shell','pm','list','packages','--user','0','-s','-e') |
    ForEach-Object { $_ -creplace '^package:', '' })
$installedAddOns = @(Invoke-Adb -Arguments @('shell','pm','list','packages','--user','0','-3') |
    ForEach-Object { $_ -creplace '^package:', '' })

$profile = [ordered]@{}
foreach ($package in $core.Keys) { $profile.Add($package, $core[$package]) }
if ($OptionalFeatures) {
    foreach ($package in $optional.Keys) { $profile.Add($package, $optional[$package]) }
}
$disable = @($profile.Keys | Where-Object { $_ -cin $enabled })
$remove = @()
if ($RemoveFilters) { $remove = @($filters | Where-Object { $_ -cin $installedAddOns }) }
if ($RemoveBixbyResources) {
    $remove += @('com.samsung.android.bixby.ondevice.enus', 'com.samsung.android.bixby.ondevice.vivn' |
        Where-Object { $_ -cin $installedAddOns })
}

Write-Host "Device: $model ($Serial)"
foreach ($package in $disable) { Write-Host "Disable: $package ($($profile[$package]))" }
foreach ($package in $remove) { Write-Host "Remove add-on for user 0: $package" }
Write-Host "Planned: $($disable.Count) disables, $($remove.Count) add-on removals."
if (-not $Apply) { Write-Host 'Preview only. Add -Apply to make changes.'; return }
if ($disable.Count -eq 0 -and $remove.Count -eq 0) { return }

if ($disable.Count -gt 0) {
    $journalName = 'S25-rollback-{0}.jsonl' -f (Get-Date -Format 'yyyyMMdd-HHmmss-fff')
    $journal = Join-Path (Get-Location).Path $journalName
    @{ Device = $deviceId } | ConvertTo-Json -Compress |
        Set-Content -LiteralPath $journal -Encoding UTF8
    Write-Host "Rollback file: $journal"
}

foreach ($package in $disable) {
    $userLine = @(Invoke-Adb -Arguments @('shell','dumpsys','package',$package) |
        Where-Object { $_ -match '^\s*User 0:.*\benabled=[01](?:\s|$)' })
    if ($userLine.Count -ne 1) { throw "Cannot determine current enabled state of $package." }
    $state = 'default-state'
    if ($userLine[0] -match '\benabled=1(?:\s|$)') { $state = 'enable' }
    @{ Package = $package; State = $state } | ConvertTo-Json -Compress |
        Add-Content -LiteralPath $journal -Encoding UTF8
    $result = Invoke-Adb -Arguments @('shell','pm','disable-user','--user','0',$package)
    if (($result -join ' ') -notmatch '\bnew state: disabled-user\b') {
        throw "Disable not confirmed for $package. $result"
    }
    Write-Host "Disabled: $package"
}

foreach ($package in $remove) {
    $result = Invoke-Adb -Arguments @('shell','pm','uninstall','--user','0',$package)
    if ('Success' -cnotin $result) { throw "Removal not confirmed for $package. $result" }
    Write-Host "Removed: $package"
}
