param(
    [Parameter(Mandatory=$true)][string]$Serial,
    [ValidateSet('All','Prepare','Recover')][string]$PhaseSet = 'All'
)
$ErrorActionPreference='Stop'
$adb='D:\Random\AndroidSdk\platform-tools\adb.exe'
$component='com.codex.postcheck/com.codex.mediadownloader.AcceptanceProbe'
if ($Serial -notmatch '^emulator-[0-9]+$') {throw 'Use the isolated test emulator'}
$phases = switch ($PhaseSet) {
    'Prepare' { 'before','after' }
    'Recover' { 'verify' }
    default { 'before','after','verify' }
}
foreach ($phase in $phases) {
    $response=& $adb -s $Serial shell am instrument -w -e phase $phase $component 2>&1 | Out-String
    $expected = switch ($phase) {
        'before' {'boundary=before_commit'}
        'after' {'boundary=after_commit_before_ack'}
        'verify' {'result=passed job=6700 replays=3 extraTransfers=0'}
    }
    if (!$response.Contains($expected)) {throw "Unexpected $phase result $response"}
    if ($phase -eq 'verify' -and !$response.Contains('INSTRUMENTATION_CODE: -1')) {
        throw "Incomplete verification $response"
    }
    Write-Output $expected
}
