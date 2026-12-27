param([string]$Sdk = 'D:\Random\AndroidSdk', [string]$Signer = 'C:\apktool\uber-apk-signer.jar')
$ErrorActionPreference = 'Stop'
$Signer = (Resolve-Path -LiteralPath $Signer).Path
$project = (Resolve-Path "$PSScriptRoot/../../..").Path
$tools = Join-Path $Sdk 'build-tools/35.0.0'
$android = Join-Path $Sdk 'platforms/android-35/android.jar'
$jar = Join-Path $project 'build/compiled-classes.jar'
$app = Join-Path $project 'MediaDownloader.apk'
$out = Join-Path $PSScriptRoot ('build/' + [guid]::NewGuid().ToString('N'))
$classes = "$out/classes"
$test = "$project/tests/com/codex/mediadownloader/BrowserFallbackTest.java"
function Invoke-BrowserCheckTool([string]$Program, [string[]]$Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE) { throw "$Program failed with $LASTEXITCODE" }
}
New-Item -ItemType Directory -Path $classes,"$out/dex","$out/assets" | Out-Null
$ffmpeg = (Get-Command 'ffmpeg.exe' -CommandType Application -ErrorAction SilentlyContinue).Source
if (!$ffmpeg) {
    $ffmpeg = & python -B -c 'import imageio_ffmpeg;print(imageio_ffmpeg.get_ffmpeg_exe())'
    if ($LASTEXITCODE -or !$ffmpeg) { throw 'Install FFmpeg or Python imageio_ffmpeg for the test clip' }
}
Push-Location -LiteralPath $out
try {
    Invoke-BrowserCheckTool 'jar' @('xf',$app,'classes.dex')
    if ((Get-FileHash 'classes.dex').Hash -ne (Get-FileHash "$project/build/dex/classes.dex").Hash) {
        throw 'Build the current app first'
    }
    Invoke-BrowserCheckTool 'javac' @('--release','8','-encoding','UTF-8','-cp',"$android;$jar",
        '-d',$classes,"$PSScriptRoot/BrowserFallbackProbe.java",$test)
    Invoke-BrowserCheckTool 'java' @('-ea','-cp',"$classes;$project/tests/lib/json-20260814.jar;$jar;$android",
        'com.codex.mediadownloader.BrowserFallbackTest')
    Invoke-BrowserCheckTool $ffmpeg @('-nostdin','-loglevel','error','-f','lavfi','-i',
        'testsrc2=size=640x360:rate=24:duration=2','-f','lavfi','-i','sine=frequency=663:duration=2',
        '-c:v','libx264','-crf','23','-preset','ultrafast','-threads','2','-c:a','aac','-ac','2',
        '-movflags','+faststart',"$out/assets/original.mp4")
    Invoke-BrowserCheckTool 'jar' @('cf','probe.jar','-C',$classes,'.')
    Invoke-BrowserCheckTool "$tools/d8.bat" @('--lib',$android,'--classpath',$jar,'--min-api','23',
        '--output',"$out/dex",'probe.jar')
    Copy-Item -LiteralPath "$out/dex/classes.dex" -Destination 'classes2.dex'
    Invoke-BrowserCheckTool "$tools/aapt2.exe" @('link','-o','base-unsigned.apk','--manifest',
        "$PSScriptRoot/AndroidManifest.xml",'-I',$android,'-A',"$out/assets")
    Invoke-BrowserCheckTool "$tools/aapt.exe" @('add','base-unsigned.apk','classes.dex','classes2.dex')
    Invoke-BrowserCheckTool 'java' @('-jar',$Signer,'-a',"$out/base-unsigned.apk",'-o',"$out/release")
    $probe = "$out/release/base-aligned-debugSigned.apk"
    Invoke-BrowserCheckTool "$tools/apksigner.bat" @('verify',$probe)
    $perms = & "$tools/aapt.exe" dump permissions $probe
    if ($LASTEXITCODE -or $perms -match 'android.permission.INTERNET') { throw 'Not an offline app' }
    Write-Output "App SHA-256 $((Get-FileHash -LiteralPath $app).Hash)"
    Write-Output "Browser probe $probe"
} finally { Pop-Location }
