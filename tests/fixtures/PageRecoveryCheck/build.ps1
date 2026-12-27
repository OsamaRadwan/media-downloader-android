param([string]$Sdk = 'D:\Random\AndroidSdk', [string]$Signer = 'C:\apktool\uber-apk-signer.jar')
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path "$PSScriptRoot/../../..").Path
$tools = Join-Path $Sdk 'build-tools/35.0.0'
$android = Join-Path $Sdk 'platforms/android-35/android.jar'
$jar = Join-Path $project 'build/compiled-classes.jar'
$app = Join-Path $project 'MediaDownloader.apk'
$out = Join-Path $project ('build/page-instrumentation/' + [guid]::NewGuid().ToString('N'))
$Signer = (Resolve-Path -LiteralPath $Signer).Path
function Invoke-PageTool([string]$Program, [string[]]$Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE) { throw "$Program failed with $LASTEXITCODE" }
}
New-Item -ItemType Directory -Path "$out/classes","$out/dex","$out/assets" | Out-Null
Push-Location $out
try {
    Invoke-PageTool 'jar' @('xf',$app,'classes.dex','assets')
    $media = "$project/build/page-instrumentation/media"
    Invoke-PageTool 'python' @('-B',"$PSScriptRoot/clips.py",$media)
    Copy-Item -Path "$media/*" -Destination "$out/assets/"
    Copy-Item -LiteralPath "$PSScriptRoot/gallery.js" -Destination "$out/assets/"
    if ((Get-FileHash 'classes.dex').Hash -ne (Get-FileHash "$project/build/dex/classes.dex").Hash) {
        throw 'The APK differs from the current DEX. Run build.ps1 first.'
    }
    $sources = @(Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' | ForEach-Object FullName)
    Invoke-PageTool 'javac' (@('--release','8','-encoding','UTF-8','-cp',"$android;$jar;$project/build/webkit-1.12.1/classes.jar",
        '-d',"$out/classes") + $sources)
    Invoke-PageTool 'jar' @('cf','probe.jar','-C',"$out/classes",'.')
    Invoke-PageTool "$tools/d8.bat" @('--lib',$android,'--classpath',$jar,'--classpath',"$project/build/webkit-1.12.1/classes.jar",
        '--min-api','23','--output',"$out/dex",'probe.jar')
    Copy-Item -LiteralPath "$out/dex/classes.dex" -Destination 'classes2.dex'
    Invoke-PageTool "$tools/aapt2.exe" @('link','-o','base-unsigned.apk','--manifest',
        "$PSScriptRoot/AndroidManifest.xml",'-I',$android,'-A',"$out/assets")
    Invoke-PageTool "$tools/aapt.exe" @('add','base-unsigned.apk','classes.dex','classes2.dex')
    Invoke-PageTool 'java' @('-jar',$Signer,'-a',"$out/base-unsigned.apk",'-o',"$out/release")
    $probe = "$out/release/base-aligned-debugSigned.apk"
    Invoke-PageTool "$tools/apksigner.bat" @('verify',$probe)
    $perms = & "$tools/aapt.exe" dump permissions $probe
    if ($LASTEXITCODE -or $perms -match 'android.permission.INTERNET') { throw 'Unexpected Internet permission' }
    Write-Output "App SHA-256 $((Get-FileHash -LiteralPath $app).Hash)"
    Write-Output "Page probe $probe"
} finally { Pop-Location }
