param(
    [switch]$LegacyDebugSigning,
    [string]$Signer = 'C:\apktool\uber-apk-signer.jar'
)

$ErrorActionPreference = 'Stop'
$Signer = (Resolve-Path -LiteralPath $Signer).Path
$project = $PSScriptRoot
$sdk = 'D:\Random\AndroidSdk'
$tools = Join-Path $sdk 'build-tools\35.0.0'
$androidJar = Join-Path $sdk 'platforms\android-35\android.jar'
$build = Join-Path $project 'build'
$classes = Join-Path $build 'classes'
$dex = Join-Path $build 'dex'
$exifArchive = Join-Path $project 'libs\exifinterface-1.4.2.aar'
$exifZip = Join-Path $build 'exifinterface-1.4.2.zip'
$exifExpanded = Join-Path $build 'exifinterface-1.4.2'
$annotationJar = Join-Path $project 'libs\annotation-jvm-1.8.1.jar'
$projectRoot = [IO.Path]::GetFullPath($project).TrimEnd('\') + '\'
foreach ($target in @($classes, $dex)) {
    $absoluteTarget = [IO.Path]::GetFullPath($target)
    if (-not $absoluteTarget.StartsWith($projectRoot, [StringComparison]::OrdinalIgnoreCase)) { throw 'Build path outside project' }
    if (Test-Path -LiteralPath $absoluteTarget) { Remove-Item -LiteralPath $absoluteTarget -Recurse -Force }
}
New-Item -ItemType Directory -Force $build,$classes,$dex | Out-Null
Copy-Item -LiteralPath $exifArchive -Destination $exifZip -Force
Expand-Archive -LiteralPath $exifZip -DestinationPath $exifExpanded -Force
$exifJar = Join-Path $exifExpanded 'classes.jar'
$webkitArchive = Join-Path $project 'libs\webkit-1.12.1.aar'
if ((Get-FileHash -LiteralPath $webkitArchive).Hash -ne '18A0A51AD129E0C8563F031D46C8A7E61169F56AE84E562A0D75686941262111') {
    throw 'Unexpected AndroidX WebKit library'
}
$webkitZip = Join-Path $build 'webkit-1.12.1.zip'
$webkitExpanded = Join-Path $build 'webkit-1.12.1'
Copy-Item -LiteralPath $webkitArchive -Destination $webkitZip -Force
Expand-Archive -LiteralPath $webkitZip -DestinationPath $webkitExpanded -Force
$media3Jars = @()
foreach ($part in @('common','container','extractor','decoder','muxer')) {
    $archive = Join-Path $project "libs\media3-$part-1.11.1.aar"
    $zip = Join-Path $build "media3-$part-1.11.1.zip"
    $expanded = Join-Path $build "media3-$part-1.11.1"
    Copy-Item -LiteralPath $archive -Destination $zip -Force
    Expand-Archive -LiteralPath $zip -DestinationPath $expanded -Force
    $media3Jars += Join-Path $expanded 'classes.jar'
}
$libraries = @($exifJar, $annotationJar, (Join-Path $webkitExpanded 'classes.jar'),
    (Join-Path $project 'libs\guava-33.3.1-android.jar'),
    (Join-Path $project 'libs\failureaccess-1.0.2.jar')) + $media3Jars
$classPath = (@($androidJar) + $libraries) -join ';'
& (Join-Path $tools 'aapt2.exe') compile --dir (Join-Path $project 'res') -o (Join-Path $build 'resources.zip')
if ($LASTEXITCODE -ne 0) { throw 'Resource compilation failed' }
& (Join-Path $tools 'aapt2.exe') link -o (Join-Path $build 'base-unsigned.apk') --manifest (Join-Path $project 'AndroidManifest.xml') -A (Join-Path $project 'assets') -I $androidJar (Join-Path $build 'resources.zip')
if ($LASTEXITCODE -ne 0) { throw 'APK linking failed' }
$sources = @(Get-ChildItem (Join-Path $project 'src') -Recurse -Filter '*.java' | ForEach-Object FullName)
& javac -encoding UTF-8 --release 8 -cp $classPath -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw 'Java compilation failed' }
$classJar = Join-Path $build 'compiled-classes.jar'
& jar cf $classJar -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'Packaging compiled Java classes failed' }
& (Join-Path $tools 'd8.bat') --lib $androidJar --min-api 23 --output $dex $classJar @libraries
if ($LASTEXITCODE -ne 0) { throw 'DEX compilation failed' }
Push-Location $dex
try { & (Join-Path $tools 'aapt.exe') add (Join-Path $build 'base-unsigned.apk') 'classes.dex' }
finally { Pop-Location }
if ($LASTEXITCODE -ne 0) { throw 'Adding DEX failed' }
$signArgs = @('-jar', $Signer, '-a', (Join-Path $build 'base-unsigned.apk'),
    '-o', (Join-Path $build 'release'))
if ($LegacyDebugSigning) {
    # Existing development installs used the signer's bundled debug certificate.
    # A newly created Android SDK keystore must not silently change that identity.
    # Isolate only the signer process and verify the certificate before copying an APK.
    $signHome = Join-Path $build 'legacy-debug-home'
    New-Item -ItemType Directory -Path $signHome -Force | Out-Null
    $signArgs += @('--verifySha256', '1e08a903aef9c3a721510b64ec764d01d3d094eb954161b62544ea8f187b5953')
    $savedProfile = $env:USERPROFILE
    $savedHome = $env:HOME
    try {
        $env:USERPROFILE = $signHome
        $env:HOME = $signHome
        & java "-Duser.home=$signHome" @signArgs
    } finally {
        $env:USERPROFILE = $savedProfile
        $env:HOME = $savedHome
    }
} else {
    & java @signArgs
}
if ($LASTEXITCODE -ne 0) { throw 'APK signing failed' }
$signed = Join-Path $build 'release\base-aligned-debugSigned.apk'
if (-not (Test-Path $signed)) { throw 'Signed APK was not produced' }
Copy-Item -LiteralPath $signed -Destination (Join-Path $project 'MediaDownloader.apk') -Force
