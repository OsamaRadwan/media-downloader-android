param(
    [Parameter(Mandatory=$true)][string]$Serial,
    [ValidateSet('All','Prepare','Recover')][string]$PhaseSet = 'All'
)
$ErrorActionPreference='Stop'
$adb='D:\Random\AndroidSdk\platform-tools\adb.exe'
$component='com.codex.postcheck/com.codex.mediadownloader.ProfileProbe'
if ($Serial -notmatch '^emulator-[0-9]+$') {throw 'Use the isolated test emulator'}
$phases = switch ($PhaseSet) {
    'Prepare' { 'before','after' }
    'Recover' { 'verify' }
    default { 'before','after','verify' }
}
foreach ($phase in $phases) {
    $response=& $adb -s $Serial shell am instrument -w -e phase $phase $component 2>&1 | Out-String
    $expected = switch ($phase) {
        'before' {'boundary=partial_profile'}
        'after' {'boundary=profile_commit'}
        'verify' {'result=passed active=1 staged=2 lazyReads=1 removed=true'}
    }
    if (!$response.Contains($expected)) {throw "Unexpected $phase result $response"}
    if ($phase -eq 'verify' -and !$response.Contains('INSTRUMENTATION_CODE: -1')) {
        throw "Incomplete verification $response"
    }
    Write-Output $expected
}
