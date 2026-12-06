# Apply a versioned device profile and install a launcher APK built from this branch.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ProfilePath,
    [string]$ApkPath,
    [string]$Serial,
    [switch]$VerifyOnly
)

$ErrorActionPreference = 'Stop'
$profile = Get-Content -Raw -LiteralPath $ProfilePath | ConvertFrom-Json
if (!$profile.device -or !$profile.model -or !$profile.sdk) { throw 'Invalid device profile.' }
$adbCommand = Get-Command adb.exe -ErrorAction SilentlyContinue
if ($adbCommand) { $adb = $adbCommand.Source }
elseif (Test-Path -LiteralPath 'C:\Android\platform-tools\adb.exe') { $adb = 'C:\Android\platform-tools\adb.exe' }
else { throw 'Install Android Platform Tools and add adb.exe to PATH.' }

if (!$Serial) {
    $devices = @(& $adb devices -l | Where-Object {
        $_ -match '^\S+\s+device\s'
    })
    if ($LASTEXITCODE -ne 0 -or $devices.Count -ne 1) {
        throw 'Connect one online device, or pass -Serial from adb devices -l.'
    }
    $Serial = ($devices[0] -split '\s+')[0]
}
function Invoke-Box {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $($Arguments -join ' ')" }
    $result
}
function Read-Home {
    Invoke-Box @('shell','cmd','package','resolve-activity','--brief','-a','android.intent.action.MAIN','-c','android.intent.category.HOME') |
        Where-Object { $_ -match '^[\w.]+/[\w.$]+' } | Select-Object -Last 1
}
function Read-Packages {
    param([switch]$Disabled)
    $arguments = @('shell','pm','list','packages','--user','0')
    if ($Disabled) { $arguments += '-d' }
    Invoke-Box $arguments | ForEach-Object { $_ -replace '^package:','' }
}

$product = (Invoke-Box @('shell','getprop','ro.product.device') | Out-String).Trim()
$model = (Invoke-Box @('shell','getprop','ro.product.model') | Out-String).Trim()
$sdk = (Invoke-Box @('shell','getprop','ro.build.version.sdk') | Out-String).Trim()
if ($product -ne $profile.device -or ($model -replace '-','_') -ne ($profile.model -replace '-','_') -or $sdk -ne [string]$profile.sdk) {
    throw "Profile does not match the connected device. Found: $model / $product / API $sdk."
}

$launcher = 'com.gathin.tvhome.preview/com.gathin.tvhome.MainActivity'
$launcherPackage = ($launcher -split '/')[0]
$homeHelper = "$launcherPackage/com.gathin.tvhome.HomeKeyService"
$previousHome = Read-Home
$disabledProfile = @($profile.disabledPackages | Where-Object { $_ })
$backgroundProfile = @($profile.restrictedBackgroundPackages | Where-Object { $_ })
foreach ($name in ($disabledProfile + $backgroundProfile)) {
    if ($name -notmatch '^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)*$') { throw 'Invalid package name in profile.' }
}
# Keep the same core-package guard as tools/disable.ps1.
$coreRe = '^(android|android\.ext\.(services|shared)|com\.(google\.)?android\.sdksandbox|com\.android\.location\.fused|com\.android\.systemui|com\.android\.shell|com\.android\.phone|com\.android\.settings|com\.android\.tv\.settings|com\.(google\.)?android\.(permissioncontroller|packageinstaller|ext\.services|ext\.shared|modulemetadata)|com\.google\.android\.overlay\.modules.*|com\.android\.providers\..*|com\.cltv\.mal|com\.mediatek\.(tis|tv\.service|tv\.agent))$'
$coreOk = '^com\.android\.providers\.(calendar|contacts|userdictionary|blockednumber)$'
if (@($disabledProfile | Where-Object { $_ -eq $launcherPackage -or ($_ -cmatch $coreRe -and $_ -cnotmatch $coreOk) }).Count) {
    throw 'The profile includes the new HOME or a protected system package.'
}
function Background-IsRestricted {
    param([string]$Name)
    $state = Invoke-Box @('shell','cmd','appops','get','--user','0',$Name,'RUN_ANY_IN_BACKGROUND')
    [bool]($state -match 'RUN_ANY_IN_BACKGROUND:\s+ignore\b')
}
$setupWizard = 'com.google.android.tungsten.setupwraith'
function Assert-SetupWizardDoesNotOwnWifi {
    try { $wifi = (Invoke-Box @('shell','dumpsys','wifi')) -join [Environment]::NewLine }
    catch { $wifi = '' }
    if ($wifi -notmatch 'cname=' -or $wifi -match 'cname=[^ ]*setupwraith') {
        throw 'Setup Wizard was left enabled. Rejoin Wi-Fi manually in Settings, then run the script again.'
    }
}
function Read-Foreground {
    Invoke-Box @('shell','dumpsys','activity','activities') | Where-Object { $_ -match 'topResumedActivity|mResumedActivity' }
}
function Home-HelperIsRunning {
    $services = Invoke-Box @('shell','dumpsys','activity','services',$homeHelper)
    [bool]($services -match ('ServiceRecord.*' + [regex]::Escape($homeHelper)))
}
$installed = @(Read-Packages)
$disabledBefore = @(Read-Packages -Disabled)
$knownInstalled = @($disabledProfile | Where-Object { $_ -in $installed })
$restrictedInstalled = @($backgroundProfile | Where-Object { $_ -in $installed })

"Box: $model ($Serial). Current HOME: $previousHome."
if ($VerifyOnly) {
    $off = @($knownInstalled | Where-Object { $_ -in $disabledBefore })
    $restricted = @($restrictedInstalled | Where-Object { Background-IsRestricted $_ })
    "Verified: $($off.Count)/$($disabledProfile.Count) disabled, $($restricted.Count)/$($backgroundProfile.Count) background restrictions. No changes made."
    if ($profile.enableHomeKeyHelper -eq $true) {
        $configured = (Invoke-Box @('shell','settings','get','secure','enabled_accessibility_services')) -join ''
        "CleanYourTV remote helper enabled: $(($configured -split ':') -contains $homeHelper)."
        "CleanYourTV remote helper running: $(Home-HelperIsRunning)."
    }
    return
}
if (!$ApkPath) { throw '-ApkPath is required unless -VerifyOnly is used.' }
$wizardPending = $setupWizard -in $knownInstalled -and $setupWizard -notin $disabledBefore
if ($wizardPending) { Assert-SetupWizardDoesNotOwnWifi }
$apk = (Resolve-Path -LiteralPath $ApkPath).Path
$result = Invoke-Box @('install','-r','--user','0',$apk)
if (!($result -match '^Success\s*$')) { throw 'APK installation did not confirm success.' }
$launch = Invoke-Box @('shell','am','start','-W','-n',$launcher)
if (!($launch -match 'Status:\s+ok')) { throw 'The launcher did not start. HOME was not changed.' }
$wizardChanged = $false
$wizardRestore = 'default-state'
try {
    Invoke-Box @('shell','cmd','package','set-home-activity','--user','0',$launcher) | Out-Host
    if ($wizardPending -and ((Read-Home) -split '/')[0] -eq $setupWizard) {
        if (!((Read-Foreground) -match 'com\.gathin\.tvhome\.preview/')) {
            throw 'CleanYourTV must be visible before disabling the Setup Wizard.'
        }
        $wizardState = (Invoke-Box @('shell','dumpsys','package',$setupWizard)) -join [Environment]::NewLine
        if ($wizardState -notmatch '(?m)^\s*User 0:.*\benabled=([01])\b') { throw 'Setup Wizard state could not be backed up.' }
        if ($Matches[1] -eq '1') { $wizardRestore = 'enable' }
        Invoke-Box @('shell','pm','disable-user','--user','0',$setupWizard) | Out-Host
        $wizardChanged = $true
        Invoke-Box @('shell','cmd','package','set-home-activity','--user','0',$launcher) | Out-Host
    }
    if (((Read-Home) -split '/')[0] -ne $launcherPackage) { throw 'Android did not select the new HOME.' }
    Invoke-Box @('shell','input','keyevent','KEYCODE_HOME') | Out-Null
    Start-Sleep -Milliseconds 750
    $foreground = Read-Foreground
    if (!($foreground -match 'com\.gathin\.tvhome\.preview/')) { throw 'HOME did not open the new launcher.' }
} catch {
    if ($wizardChanged) { Invoke-Box @('shell','pm',$wizardRestore,'--user','0',$setupWizard) | Out-Host }
    if ($previousHome -and ($previousHome -split '/')[0] -ne $launcherPackage) {
        if (($previousHome -split '/')[0] -eq $setupWizard) {
            Invoke-Box @('shell','cmd','role','remove-role-holder','--user','0','android.app.role.HOME',$launcherPackage) | Out-Null
        } else {
            Invoke-Box @('shell','cmd','package','set-home-activity','--user','0',$previousHome) | Out-Host
        }
        if (((Read-Home) -split '/')[0] -ne ($previousHome -split '/')[0]) {
            throw "Could not restore previous HOME: $previousHome"
        }
    }
    throw
}

$errors = [Collections.Generic.List[string]]::new()
foreach ($name in $knownInstalled) {
    if ($name -in $disabledBefore -or ($name -eq $setupWizard -and $wizardChanged)) { continue }
    if ($name -eq 'com.google.android.tungsten.setupwraith') {
        try { Assert-SetupWizardDoesNotOwnWifi }
        catch { $errors.Add($_.Exception.Message); continue }
    }
    try { Invoke-Box @('shell','pm','disable-user','--user','0',$name) | Out-Host }
    catch { $errors.Add("Disable failed: $name") }
}
foreach ($name in $restrictedInstalled) {
    try {
        if (!(Background-IsRestricted $name)) {
            Invoke-Box @('shell','cmd','appops','set','--user','0',$name,'RUN_ANY_IN_BACKGROUND','ignore') | Out-Null
        }
        if (!(Background-IsRestricted $name)) { $errors.Add("Restriction not verified: $name") }
    } catch { $errors.Add("Restriction failed: $name") }
}
$after = @(Read-Packages -Disabled)
foreach ($name in $knownInstalled) {
    if ($name -notin $after) { $errors.Add("Disabled state not verified: $name") }
}
if (((Read-Home) -split '/')[0] -ne $launcherPackage) { $errors.Add('HOME verification failed.') }
if ($profile.enableHomeKeyHelper -eq $true -and !$errors.Count) {
    $configured = (Invoke-Box @('shell','settings','get','secure','enabled_accessibility_services')) -join ''
    $services = @($configured -split ':' | Where-Object { $_ -and $_ -ne 'null' })
    if ($services -notcontains $homeHelper) {
        Invoke-Box @('shell','settings','put','secure','enabled_accessibility_services',
            (($services + @($homeHelper)) -join ':')) | Out-Null
    }
    Invoke-Box @('shell','settings','put','secure','accessibility_enabled','1') | Out-Null
    $verified = (Invoke-Box @('shell','settings','get','secure','enabled_accessibility_services')) -join ''
    if (($verified -split ':') -notcontains $homeHelper) { $errors.Add('CleanYourTV remote helper was not enabled.') }
    else {
        $running = $false
        for ($attempt = 0; $attempt -lt 5 -and !$running; $attempt++) {
            $running = Home-HelperIsRunning
            if (!$running) { Start-Sleep -Milliseconds 750 }
        }
        if (!$running) { $errors.Add('CleanYourTV remote helper did not start.') }
    }
}
if ($errors.Count) { throw ($errors -join [Environment]::NewLine) }
"Verified HOME: $(Read-Home)."
"Disabled: $($knownInstalled.Count)/$($disabledProfile.Count). Background restricted: $($restrictedInstalled.Count)/$($backgroundProfile.Count)."
