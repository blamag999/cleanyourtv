<#
.SYNOPSIS
Audit or optimize POCO X3 NFC (surya, MIUI 14, Android user 0) over ADB USB.
.EXAMPLE
.\POCO-X3-NFC-Optimize.ps1 -AuditCsv .\POCO-state.csv
.EXAMPLE
.\POCO-X3-NFC-Optimize.ps1 -Apply
.EXAMPLE
.\POCO-X3-NFC-Optimize.ps1 -Rollback .\POCO-rollback-20261206-090000.jsonl
.NOTES
Default: read-only. Apply disables only the named, installed system apps.
Mi Video, Gallery, face unlock, wallpaper, Family Link and core services are kept.
Turn off in-app recommendations in MIUI apps separately if still displayed.
#>
[CmdletBinding(DefaultParameterSetName = 'Apply')]
param(
    [Parameter(ParameterSetName = 'Apply')][switch]$Apply,
    [Parameter(ParameterSetName = 'Apply')][string]$AuditCsv,
    [Parameter(Mandatory, ParameterSetName = 'Rollback')][string]$Rollback
)

$ErrorActionPreference = 'Stop'
$adb = Get-Command adb -ErrorAction Stop
function Invoke-Adb {
    param([string[]]$Arguments)
    $result = @(& $adb -d @Arguments)
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $($Arguments -join ' ') $result" }
    return $result
}

$device = (Invoke-Adb @('shell','getprop','ro.product.device') | Out-String).Trim()
$miui = (Invoke-Adb @('shell','getprop','ro.miui.ui.version.name') | Out-String).Trim()
$user = (Invoke-Adb @('shell','am','get-current-user') | Out-String).Trim()
if ($device -cne 'surya' -or $user -ne '0') { throw 'Connect POCO X3 NFC (surya) on user 0 over USB.' }
if (($Apply -or $Rollback) -and $miui -ne 'V140') { throw 'Changes require MIUI 14.' }

$profile = [ordered]@{
    'com.miui.msa.global' = 'MIUI System Ads'
    'com.miui.analytics' = 'MIUI Analytics'
    'com.xiaomi.mipicks' = 'GetApps'
    'com.mi.globalbrowser' = 'Mi Browser'
    'com.milink.service' = 'MiLink casting'
}

if ($Apply -or $Rollback) {
    $serial = (Invoke-Adb @('get-serialno') | Out-String).Trim()
    if (-not $serial -or $serial -eq 'unknown') { throw 'Cannot identify the USB device for rollback.' }
}
if ($Rollback) {
    $rows = @(Get-Content -LiteralPath $Rollback | ForEach-Object { ConvertFrom-Json -InputObject $_ })
    if ($rows.Count -eq 0 -or $rows[0].Serial -cne $serial) { throw 'Rollback file does not match this phone.' }
    $changes = @($rows | Select-Object -Skip 1)
    foreach ($entry in $changes) {
        if (-not $entry.Package -or -not $profile.Contains($entry.Package) -or
            $entry.State -cnotin @('enable','default-state')) { throw 'Unexpected rollback entry.' }
    }
    [array]::Reverse($changes)
    foreach ($entry in $changes) {
        Invoke-Adb @('shell','pm',$entry.State,'--user','0',$entry.Package)
    }
    return
}

$system = @(Invoke-Adb @('shell','pm','list','packages','--user','0','-s','-u') |
    Where-Object { $_ -cmatch '^package:' } | ForEach-Object { $_.Substring(8).Trim() })
if ($system.Count -eq 0) { throw 'ADB returned no system packages.' }
$packageState = @{}
$name = $null
$inPackages = $false
foreach ($line in (Invoke-Adb @('shell','dumpsys','package'))) {
    if ($line -cmatch '^Packages:\s*$') { $inPackages = $true; continue }
    if (-not $inPackages) { continue }
    if ($line -cmatch '^Hidden system packages:\s*$') { break }
    if ($line -cmatch '^\s{2}Package \[([^\]]+)\]') { $name = $Matches[1]; continue }
    if ($name -and $line -cmatch '^\s+User 0:.*\binstalled=(true|false) .*?\bhidden=(true|false) .*?\bsuspended=(true|false) .*?\benabled=(\d+)') {
        $packageState[$name] = @{
            Installed = $Matches[1] -eq 'true'
            Hidden = $Matches[2] -eq 'true'
            Suspended = $Matches[3] -eq 'true'
            Enabled = [int]$Matches[4]
        }
    }
}

$running = @{}
foreach ($line in (Invoke-Adb @('shell','ps','-A','-o','NAME'))) {
    $processPackage = ($line.Trim() -split ':',2)[0]
    if ($processPackage) { $running[$processPackage] = $true }
}
$inventory = @(foreach ($name in ($system | Sort-Object -Unique)) {
    $value = $packageState[$name]
    $status = 'Unknown'
    if ($value) {
        if (-not $value.Installed) { $status = 'NotInstalledForUser' }
        elseif ($value.Hidden) { $status = 'Hidden' }
        elseif ($value.Suspended) { $status = 'Suspended' }
        elseif ($value.Enabled -in 2,3,4) { $status = 'Disabled' }
        elseif ($value.Enabled -in 0,1) { $status = 'Enabled' }
    }
    [pscustomobject]@{
        Package = $name
        Status = $status
        Running = $running.ContainsKey($name)
        EnabledSetting = if ($value) { $value.Enabled }
        Hidden = if ($value) { $value.Hidden }
        Installed = if ($value) { $value.Installed }
    }
})
$inventory | Group-Object Status | ForEach-Object { Write-Host "$($_.Name): $($_.Count)" }
Write-Host "System packages with matching process names: $(@($inventory | Where-Object Running).Count)"
if ($AuditCsv) {
    $inventory | Export-Csv -LiteralPath $AuditCsv -NoTypeInformation -Encoding UTF8
    Write-Host "Audit: $AuditCsv"
}
$targets = @($inventory | Where-Object { $_.Status -eq 'Enabled' -and $profile.Contains($_.Package) })
foreach ($name in $profile.Keys) {
    $row = $inventory | Where-Object Package -CEQ $name
    if ($row) { Write-Host "$name ($($profile[$name])) - $($row.Status)" }
    else { Write-Host "$name ($($profile[$name])) - Absent" }
}
if (-not $Apply) {
    Write-Host 'Preview only. Add -Apply to disable enabled packages from the list above.'
    return
}
if ($targets.Count -eq 0) { Write-Host 'No changes needed.'; return }

$journal = Join-Path (Get-Location).Path ('POCO-rollback-{0}.jsonl' -f (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
@{ Serial = $serial } | ConvertTo-Json -Compress | Set-Content -LiteralPath $journal -Encoding UTF8
Write-Host "Rollback file: $journal"
foreach ($row in $targets) {
    $state = 'default-state'
    if ($row.EnabledSetting -eq 1) { $state = 'enable' }
    @{ Package = $row.Package; State = $state } | ConvertTo-Json -Compress |
        Add-Content -LiteralPath $journal -Encoding UTF8
    $result = Invoke-Adb @('shell','pm','disable-user','--user','0',$row.Package)
    if (($result -join ' ') -notmatch 'new state: disabled-user') { throw "Disable not confirmed: $($row.Package) $result" }
    Write-Host "Disabled: $($row.Package)"
}
