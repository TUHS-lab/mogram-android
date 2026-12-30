# Run on a test emulator with the target list open, keyboard dismissed.
param(
    [string]$Serial = 'emulator-5554',
    [ValidateSet('app.mogram.android.debug', 'app.mogram')]
    [string]$Package = 'app.mogram',
    [switch]$Scroll
)
$ErrorActionPreference = 'Stop'
if ($Serial -notmatch '^emulator-\d+$') { throw 'Use an Android emulator.' }
function Assert-MogWindow {
    $focus = adb -s $Serial shell dumpsys window | Select-String 'mCurrentFocus'
    if ("$focus" -notmatch ([regex]::Escape($Package) + '/')) { throw 'Open the target app first.' }
}
function Show-MogFrames {
    adb -s $Serial shell dumpsys gfxinfo $Package |
        Select-String '^Total frames|^Janky frames:|^50th percentile|^90th percentile|^95th percentile' |
        ForEach-Object { $_.Line }
}
Assert-MogWindow
'Idle, 4 seconds'
adb -s $Serial shell dumpsys gfxinfo $Package reset | Out-Null
Start-Sleep -Seconds 4
Show-MogFrames
if ($Scroll) {
    $size = adb -s $Serial shell wm size | Select-Object -Last 1
    if ($size -notmatch '1080x2400$') { throw 'Scroll test requires a 1080x2400 portrait emulator.' }
    Assert-MogWindow
    'Scroll, three round trips'
    adb -s $Serial shell dumpsys gfxinfo $Package reset | Out-Null
    adb -s $Serial shell 'for i in 1 2 3; do input swipe 490 1700 490 630 520; sleep 0.4; input swipe 490 630 490 1700 520; sleep 0.4; done'
    Assert-MogWindow
    Show-MogFrames
}
adb -s $Serial shell dumpsys meminfo $Package | Select-String 'TOTAL PSS'
