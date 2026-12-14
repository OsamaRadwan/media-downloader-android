param([int]$Version=1,[ValidatePattern('^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$')][string]$Package='org.example.prismgallery',
    [ValidatePattern('^[A-Za-z0-9 ]{1,48}$')][string]$Label='Prism Gallery',
    [ValidatePattern('^[A-Za-z0-9 ]{1,48}$')][string]$ReceiverLabel)
$ErrorActionPreference = 'Stop'
$fixture = $PSScriptRoot
$sdkTools = 'D:\Random\AndroidSdk\build-tools\35.0.0'
$androidJar = 'D:\Random\AndroidSdk\platforms\android-35\android.jar'
$out = Join-Path $fixture 'build'
$root = [IO.Path]::GetFullPath($fixture).TrimEnd('\') + '\'
$resolved = [IO.Path]::GetFullPath($out)
if (-not $resolved.StartsWith($root, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Fixture output outside fixture folder'
}
if (Test-Path -LiteralPath $out) { Remove-Item -LiteralPath $out -Recurse -Force }
New-Item -ItemType Directory -Force $out,(Join-Path $out 'classes'),
    (Join-Path $out 'dex') | Out-Null
& (Join-Path $sdkTools 'aapt2.exe') compile --dir (Join-Path $fixture 'res') -o (Join-Path $out 'resources.zip')
if ($LASTEXITCODE -ne 0) { throw 'Fixture resource compilation failed' }
$manifest = Join-Path $out 'AndroidManifest.xml'
$xml = Get-Content -LiteralPath (Join-Path $fixture 'AndroidManifest.xml') -Raw -Encoding utf8
$xml=$xml.Replace('org.example.prismgallery',$Package).Replace('Prism Gallery',$Label)
if ($ReceiverLabel) {
    # A duplicate activity label on an unrelated receiver must force a manual decision.
    $xml = $xml.Replace('android:launchMode="singleTop"',('android:launchMode="singleTop" android:label="' + $ReceiverLabel + '"'))
    $xml = $xml.Replace('</activity>', @'
    <intent-filter>
                <action android:name="android.intent.action.SEND" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:mimeType="text/plain" />
            </intent-filter>
        </activity>
'@
    )
}
[IO.File]::WriteAllText($manifest, $xml.Replace('android:versionCode="1"', ('android:versionCode="' + $Version + '"')))
& (Join-Path $sdkTools 'aapt2.exe') link -o (Join-Path $out 'base.apk') --manifest $manifest -I $androidJar (Join-Path $out 'resources.zip') --java (Join-Path $out 'generated')
if ($LASTEXITCODE -ne 0) { throw 'Fixture resource linking failed' }
$prepared=Join-Path $out 'prepared'
New-Item -ItemType Directory -Force $prepared | Out-Null
foreach ($file in Get-ChildItem (Join-Path $fixture 'src') -Filter '*.java') {
    $code = Get-Content -LiteralPath $file.FullName -Raw -Encoding utf8
    [IO.File]::WriteAllText((Join-Path $prepared $file.Name),
        $code.Replace('org.example.prismgallery',$Package).Replace('Prism Gallery',$Label))
}
$sources = @(Get-ChildItem $prepared -Recurse -Filter '*.java' | ForEach-Object FullName) +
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
