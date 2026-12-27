$ErrorActionPreference = 'Stop'
$fixture = $PSScriptRoot
$sdk = if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { 'D:\Random\AndroidSdk' }
$sdkTools = Join-Path $sdk 'build-tools\35.0.0'
$androidJar = Join-Path $sdk 'platforms\android-35\android.jar'
$out = Join-Path $fixture 'build'
$root = [IO.Path]::GetFullPath($fixture).TrimEnd('\') + '\'
$resolved = [IO.Path]::GetFullPath($out)
if (-not $resolved.StartsWith($root, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Fixture output outside fixture folder'
}
if (Test-Path -LiteralPath $out) {
    if ((Get-Item -LiteralPath $out).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Unexpected output link' }
    Remove-Item -LiteralPath $resolved -Recurse -Force
}
New-Item -ItemType Directory -Force $out,(Join-Path $out 'classes'),
    (Join-Path $out 'dex') | Out-Null
& (Join-Path $sdkTools 'aapt2.exe') compile --dir (Join-Path $fixture 'res') -o (Join-Path $out 'resources.zip')
if ($LASTEXITCODE -ne 0) { throw 'Fixture resource compilation failed' }
& (Join-Path $sdkTools 'aapt2.exe') link -o (Join-Path $out 'base.apk') --manifest (Join-Path $fixture 'AndroidManifest.xml') -I $androidJar (Join-Path $out 'resources.zip') --java (Join-Path $out 'generated')
if ($LASTEXITCODE -ne 0) { throw 'Fixture resource linking failed' }
$sources = @(Get-ChildItem (Join-Path $fixture 'src') -Recurse -Filter '*.java' | ForEach-Object FullName) +
    @(Get-ChildItem (Join-Path $out 'generated') -Recurse -Filter '*.java' | ForEach-Object FullName)
& javac -encoding UTF-8 --release 8 -cp $androidJar -d (Join-Path $out 'classes') @sources
if ($LASTEXITCODE -ne 0) { throw 'Fixture Java compilation failed' }
& jar cf (Join-Path $out 'classes.jar') -C (Join-Path $out 'classes') .
if ($LASTEXITCODE -ne 0) { throw 'Fixture class packaging failed' }
& (Join-Path $sdkTools 'd8.bat') --lib $androidJar --min-api 29 --output (Join-Path $out 'dex') (Join-Path $out 'classes.jar')
if ($LASTEXITCODE -ne 0) { throw 'Fixture DEX compilation failed' }
Push-Location (Join-Path $out 'dex')
try { & (Join-Path $sdkTools 'aapt.exe') add (Join-Path $out 'base.apk') 'classes.dex' }
finally { Pop-Location }
if ($LASTEXITCODE -ne 0) { throw 'Fixture DEX packaging failed' }
& java -jar 'C:\apktool\uber-apk-signer.jar' -a (Join-Path $out 'base.apk') -o (Join-Path $out 'release')
if ($LASTEXITCODE -ne 0) { throw 'Fixture signing failed' }
