# Build permission-free, test-only windows. Installation is guarded by the offline emulator runner.
param([string]$Sdk = 'D:\Random\AndroidSdk', [string]$Signer = 'C:\apktool\uber-apk-signer.jar')
$ErrorActionPreference = 'Stop'
$tools = Join-Path $Sdk 'build-tools/35.0.0'
$android = Join-Path $Sdk 'platforms/android-35/android.jar'
$out = Join-Path $PSScriptRoot ('build/' + [guid]::NewGuid().ToString('N'))
$profiles = Get-Content -LiteralPath "$PSScriptRoot/profiles.json" -Raw | ConvertFrom-Json
$manifest = Get-Content -LiteralPath "$PSScriptRoot/AndroidManifest.xml" -Raw
function Invoke-WindowBuild {
    param([string]$Executable, [string[]]$Arguments)
    & $Executable @Arguments
    if ($LASTEXITCODE) { throw "$Executable failed" }
}
New-Item -ItemType Directory -Force -Path "$out/classes","$out/dex","$out/apks","$out/release" | Out-Null
Invoke-WindowBuild "$tools/aapt2.exe" @('compile','--dir',"$PSScriptRoot/res",'-o',"$out/ids.zip")
foreach ($profile in $profiles) {
    $owner = $profile.packageName
    if ($owner -notmatch '^[a-z0-9.]+$') { throw 'Invalid fixture package' }
    $dir = Join-Path $out $owner
    New-Item -ItemType Directory -Path $dir | Out-Null
    $manifest.Replace('package="org.example.sourcefixture"',('package="' + $owner + '"')).Replace(
        'android:targetPackage="org.example.sourcefixture"',('android:targetPackage="' + $owner + '"')) |
        Set-Content -LiteralPath "$dir/AndroidManifest.xml" -Encoding utf8
    $apk = "$out/apks/$owner.apk"
    Invoke-WindowBuild "$tools/aapt2.exe" @('link','-o',$apk,'--manifest',"$dir/AndroidManifest.xml",
        '-I',$android,"$out/ids.zip",'--custom-package','org.example.sourcefixture','--java',$dir)
    $resources = "$dir/org/example/sourcefixture/R.java"
    if (!(Test-Path -LiteralPath "$out/dex/classes.dex")) {
        $ids = (Get-FileHash -LiteralPath $resources).Hash
        Invoke-WindowBuild 'javac' @('-encoding','UTF-8','--release','8','-cp',$android,
            '-d',"$out/classes","$PSScriptRoot/PublicWindow.java","$PSScriptRoot/ReplyShareCheck.java",$resources)
        Invoke-WindowBuild 'jar' @('cf',"$out/classes.jar",'-C',"$out/classes",'.')
        Invoke-WindowBuild "$tools/d8.bat" @('--lib',$android,'--min-api','29','--output',"$out/dex","$out/classes.jar")
    } elseif ((Get-FileHash -LiteralPath $resources).Hash -ne $ids) { throw 'Inconsistent fixture resource IDs' }
    Push-Location -LiteralPath "$out/dex"
    try { Invoke-WindowBuild "$tools/aapt.exe" @('add',$apk,'classes.dex') }
    finally { Pop-Location }
    $permissions = & "$tools/aapt.exe" dump permissions $apk
    if ($LASTEXITCODE -or ($permissions -match 'uses-permission')) { throw 'Unexpected permissions' }
}
Invoke-WindowBuild 'java' @('-jar',$Signer,'-a',"$out/apks",'-o',"$out/release")
Write-Output "Fixture directory $out\release"
