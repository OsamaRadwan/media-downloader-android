# Run only on the disposable offline emulator, after build.ps1 for both fixture packages.
param([Parameter(Mandatory)][string]$Device,[string]$Sdk='D:\Random\AndroidSdk',
    [Parameter(Mandatory)][string]$Out,[ValidateSet('DIRECT_ALBUM','PHOTOS','SLOW_ALBUM','TIMEOUT','CANCEL')][string]$Mode,
    [ValidatePattern('^[0-9]{4}$')][string]$Code='0041',[int]$ArrowX=56,[int]$ArrowY=839,[switch]$Retry,
    [switch]$InspectProgress)
$ErrorActionPreference='Stop'
$adb=Join-Path $Sdk 'platform-tools/adb.exe'
function Invoke-Device {
    & $adb -s $Device @args
    if($LASTEXITCODE) { throw "Adb failed in $args" }
}
$app='com.codex.mediadownloader'
$feed='com.instagram.android'
if($Device -notmatch '^emulator-\d+$' -or (Invoke-Device shell getprop ro.kernel.qemu).Trim() -ne '1' -or
    !(Invoke-Device shell dumpsys package $feed|Select-String -SimpleMatch 'versionName=fixture-offline') -or
    !(Invoke-Device shell dumpsys package $app|Select-String -SimpleMatch 'TEST_ONLY') -or
    (Invoke-Device shell dumpsys package $app|Select-String -SimpleMatch 'android.permission.INTERNET: granted=true')) {
    throw 'This check requires both test-only APKs on an isolated emulator.'
}
$label="DQAtest$Code"
$remote="/data/local/tmp/md-record-$Code"
New-Item -ItemType Directory -Path $Out -Force|Out-Null
$startTime=Get-Date
function Write-Step([string]$Text) {
    $line="{0:F2}s {1}" -f ((Get-Date)-$startTime).TotalSeconds,$Text
    $line | Tee-Object -FilePath "$Out/timeline.txt" -Append
}
function Set-Scenario([string]$Case) {
    $inspect=if($InspectProgress){'true'}else{'false'}
    Invoke-Device shell am broadcast -n "$app/.FlowHook" -a offline.fixture --es code $label --es mode $Case --ez observeProgress $inspect|Out-Null
}
function Save-Frame([string]$Name) {
    Invoke-Device shell screencap -p "$remote.png"
    Invoke-Device pull "$remote.png" "$Out/$Name.png"|Out-Null
    Write-Step $Name
}
function Read-Controls([string]$Name) {
    $result=Invoke-Device shell uiautomator dump "$remote-$Name.xml"
    if(!($result -match 'dumped to')) {throw 'Cannot read current notification shade'}
    Invoke-Device pull "$remote-$Name.xml" "$Out/$Name.xml"|Out-Null
    return [xml]([IO.File]::ReadAllText((Resolve-Path "$Out/$Name.xml")))
}
function Invoke-VisibleAction([string]$Name,[string]$Text) {
    $tree=Read-Controls $Name
    $nodes=@($tree.SelectNodes('//node')|Where-Object {$_.text -eq $Text})
    if($nodes.Count -ne 1) {throw "Expected $Text once, found $($nodes.Count)"}
    $bounds=[regex]::Matches($nodes[0].bounds,'[0-9]+')|ForEach-Object {[int]$_.Value}
    $x=[int](($bounds[0]+$bounds[2])/2)
    $y=[int](($bounds[1]+$bounds[3])/2)
    Write-Step "$Text at $x $y"
    Invoke-Device shell input tap $x $y
}
function Get-Trace {
    $lines=@(Invoke-Device logcat -s PageFlow:I FeedFlow:I MediaDownloader:I -d)
    $start=-1
    for($i=$lines.Length-1;$i -ge 0;$i--) {if($lines[$i].Contains("ready $label ")){$start=$i;break}}
    if($start -ge 0){return $lines[$start..($lines.Length-1)]}
}
function Wait-Trace([string]$Pattern, [int]$Seconds) {
    $until=(Get-Date).AddSeconds($Seconds)
    do {
        if(Get-Trace |Select-String $Pattern) {return}
        Start-Sleep -Milliseconds 170
    }while((Get-Date) -lt $until)
    throw "No $Pattern in fixture trace"
}
function Show-Notices {
    Invoke-Device shell cmd statusbar expand-notifications
    Start-Sleep -Milliseconds 820
}
function Hide-Notices {
    Invoke-Device shell cmd statusbar collapse
    Start-Sleep -Milliseconds 500
}
function Show-Result([bool]$Failure) {
    $expected=if($Failure){'Download failed'}else{'Album complete'}
    $name=if($Failure){'failed'}else{'complete'}
    Show-Notices
    Save-Frame "notice-$name"
    Invoke-VisibleAction "notice-$name" $expected
    Start-Sleep -Milliseconds 2600
    Save-Frame "downloads-$name"
    Set-Scenario INSPECT
    Wait-Trace 'visible Downloads ' 4
    if(!(Invoke-Device shell dumpsys activity activities|Select-String "topResumedActivity=.*$app/.MainActivity")){
        throw 'Wrong destination'
    }
}
Hide-Notices
if(Invoke-Device shell 'pidof screenrecord || true'){throw 'A different screen recording is running'}
Set-Scenario EMPTY
Set-Scenario $(if($Mode -eq 'CANCEL'){'SLOW_ALBUM'}else{$Mode})
Invoke-Device shell am start -S -W -n "$feed/.NewsActivity" --es code $label|Out-Null
Start-Sleep -Milliseconds 1500
Wait-Trace "feed $label" 5
if(!(Invoke-Device shell dumpsys activity activities |Select-String "topResumedActivity=.*$feed/.NewsActivity")) {
    throw 'Test gallery is not active'
}
$record=Start-Process -FilePath $adb -WindowStyle Hidden -ArgumentList @('-s',$Device,'shell','screenrecord',
    '--size','720x1600','--bit-rate','2500000','--time-limit','130',"$remote.mp4") -PassThru `
    -RedirectStandardOutput "$Out/recorder.txt" -RedirectStandardError "$Out/recorder-error.txt"
try {
    Start-Sleep -Milliseconds 1350
    $recordId=(Invoke-Device shell pidof screenrecord).Trim()
    if($recordId -notmatch '^\d+$'){throw 'Could not identify recorder'}
    Save-Frame 'feed'
    Write-Step "tap $ArrowX $ArrowY"
    Invoke-Device shell input tap $ArrowX $ArrowY
    Wait-Trace "copy $label" 13
    Write-Step 'link copied'
    if($Mode -eq 'SLOW_ALBUM') {
        Invoke-Device shell input swipe 390 1350 390 300 260
        Wait-Trace 'playback true' 8
        Save-Frame 'playing'
        Start-Sleep -Milliseconds 1300
        Write-Step 'switch to launcher'
        Invoke-Device shell input keyevent KEYCODE_HOME
        Start-Sleep -Milliseconds 900
        Save-Frame 'launcher'
    } else {Wait-Trace 'expected=3 (resolving|selecting|downloading|complete|failed)' 10}
    if ($InspectProgress) {
        Wait-Trace 'PageFlow: progress \d+ title=' 8
        $entry=(Get-Trace|Select-String 'PageFlow: progress (\d+) title='|Select-Object -First 1).Matches[0].Groups[1].Value
        Start-Sleep -Milliseconds 900
        Show-Notices
        Start-Sleep -Milliseconds 650
        Save-Frame 'active'
        Invoke-VisibleAction 'notice-active' "Download $entry"
        Start-Sleep -Milliseconds 1350
        Set-Scenario INSPECT
        Wait-Trace 'visible Downloads ' 4
        Save-Frame 'downloads-active'
    } else {
        Show-Notices
        Save-Frame 'active'
        Hide-Notices
    }
    if($Mode -eq 'CANCEL'){
        Set-Scenario STOP
        Write-Step 'service stopped'
        Start-Sleep -Seconds 14
        Show-Notices
        Save-Frame 'after-stop'
        Hide-Notices
        if(Get-Trace |Select-String ' end \d+ (complete|failed|partial)|Saved album photo'){throw 'Late result'}
    }else{
        $failure=$Mode -eq 'TIMEOUT'
        Wait-Trace ' end \d+ (complete|failed|partial)' 50
        Start-Sleep -Milliseconds 800
        Show-Result $failure
        $trace=Get-Trace
        $trace|Set-Content "$Out/events.txt"
        foreach($step in @('FeedFlow: share ','FeedFlow: copy ','Accepted job=')) {
            if(@($trace|Select-String $step).Count -ne 1){throw "unexpected count for $step"}
        }
        if($Retry -and $failure) {
            Set-Scenario DIRECT_ALBUM
            Set-Scenario INSPECT
            $retryButtons=@(Get-Trace |Select-String 'visible Retry download (\d+) (\d+)'|ForEach-Object {$_.Matches[0]})
            if($retryButtons.Count -eq 0){throw 'Retry not visible'}
            $button=$retryButtons[0]
            Write-Step $button.Value
            Invoke-Device shell input tap $button.Groups[1].Value $button.Groups[2].Value
            Wait-Trace ' end \d+ complete' 33
            Start-Sleep -Milliseconds 750
            Show-Result $false
            Get-Trace|Set-Content "$Out/retry.txt"
        }
    }
    Write-Step 'verified'
} finally {
    Get-Trace|Set-Content "$Out/last.txt"
    if(!$record.HasExited -and $recordId -match '^\d+$' -and
        (Invoke-Device shell pidof screenrecord).Trim() -eq $recordId) {
        Invoke-Device shell kill -2 $recordId
    }
    $record.WaitForExit(6000)|Out-Null
    Invoke-Device pull "$remote.mp4" "$Out/recording.mp4"|Out-Null
}
