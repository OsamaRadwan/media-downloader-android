param([ValidateSet('before','after','feed')][string]$Case = 'after',
    [string]$Baseline, [string]$Sdk = 'D:\Random\AndroidSdk', [string]$Signer = 'C:\apktool\uber-apk-signer.jar')
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path "$PSScriptRoot/../../..").Path
$tools = Join-Path $Sdk 'build-tools/35.0.0'
$android = Join-Path $Sdk 'platforms/android-35/android.jar'
$root = if ($Case -eq 'before') { (Resolve-Path -LiteralPath $Baseline).Path } else { $project }
$jar = if ($Case -eq 'before') { "$root/compiled-classes.jar" } else { "$project/build/compiled-classes.jar" }
$probe = "$PSScriptRoot/../PageRecoveryCheck"
$out = Join-Path $project ('build/page-flow/' + [guid]::NewGuid().ToString('N'))
$Signer = (Resolve-Path -LiteralPath $Signer).Path
function Invoke-FlowTool([string]$Program, [string[]]$Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE) { throw "$Program failed with $LASTEXITCODE" }
}
New-Item -ItemType Directory -Path "$out/classes","$out/dex","$out/assets" | Out-Null
$oldHome=$env:HOME
$oldProfile=$env:USERPROFILE
Push-Location $out
try {
    $media = "$project/build/page-instrumentation/media"
    Invoke-FlowTool 'python' @('-B',"$probe/clips.py",$media)
    if ($Case -eq 'feed') {
        Copy-Item -LiteralPath "$media/other.mp4" -Destination "$out/assets/"
        Invoke-FlowTool "$tools/aapt2.exe" @('compile','--dir',"$PSScriptRoot/../InstagramColumnsFixture/res",'-o','resources.zip')
        Invoke-FlowTool "$tools/aapt2.exe" @('link','-o','base.apk','--manifest',"$PSScriptRoot/AndroidManifest.xml",
            '-A','assets','-I',$android,'resources.zip','--java','generated')
        Invoke-FlowTool 'javac' @('--release','8','-encoding','UTF-8','-cp',$android,'-d','classes',
            "$PSScriptRoot/NewsActivity.java","generated/com/instagram/android/R.java")
    } else {
        Invoke-FlowTool 'jar' @('xf',"$root/MediaDownloader.apk",'classes.dex','assets')
        Copy-Item -Path "$media/*" -Destination "$out/assets/"
        Copy-Item -LiteralPath "$probe/gallery.js" -Destination "$out/assets/"
        $manifest = [IO.File]::ReadAllText("$root/AndroidManifest.xml")
        $manifest = $manifest.Replace('<uses-permission android:name="android.permission.INTERNET" />','')
        $manifest = $manifest.Replace('<application ','<application android:testOnly="true" android:debuggable="true" ')
        $manifest = $manifest.Replace('</application>','<receiver android:name=".FlowHook" android:exported="true" android:permission="android.permission.DUMP"/></application>')
        if($manifest.Contains('android.permission.INTERNET') -or !$manifest.Contains('FlowHook')) { throw 'Unexpected test manifest' }
        [IO.File]::WriteAllText("$out/AndroidManifest.xml",$manifest)
        Invoke-FlowTool "$tools/aapt2.exe" @('compile','--dir',"$project/res",'-o','resources.zip')
        Invoke-FlowTool "$tools/aapt2.exe" @('link','-o','base.apk','--manifest','AndroidManifest.xml','-A','assets','-I',$android,'resources.zip')
        Invoke-FlowTool 'javac' @('--release','8','-encoding','UTF-8','-cp',"$android;$jar",'-d','classes',
            "$probe/PageOrigin.java","$probe/PageFiles.java","$PSScriptRoot/FlowHook.java")
        Write-Output "Outside test DEX, original classes.dex SHA-256 $((Get-FileHash classes.dex).Hash)"
    }
    Invoke-FlowTool 'jar' @('cf','check.jar','-C','classes','.')
    Invoke-FlowTool "$tools/d8.bat" @('--lib',$android,'--classpath',$jar,'--min-api','29','--output','dex','check.jar')
    if($Case -eq 'feed') {
        Copy-Item -LiteralPath 'dex/classes.dex' -Destination 'classes.dex'
        Invoke-FlowTool "$tools/aapt.exe" @('add','base.apk','classes.dex')
    } else {
        Copy-Item -LiteralPath 'dex/classes.dex' -Destination 'classes2.dex'
        Invoke-FlowTool "$tools/aapt.exe" @('add','base.apk','classes.dex','classes2.dex')
    }
    $env:HOME="$project/build/legacy-debug-home"
    $env:USERPROFILE=$env:HOME
    Invoke-FlowTool 'java' @("-Duser.home=$env:HOME",'-jar',$Signer,'-a',"$out/base.apk",'-o',"$out/release",
        '--verifySha256','1e08a903aef9c3a721510b64ec764d01d3d094eb954161b62544ea8f187b5953')
    Write-Output "Offline flow $out/release/base-aligned-debugSigned.apk"
} finally {
    Pop-Location
    $env:HOME=$oldHome
    $env:USERPROFILE=$oldProfile
}
