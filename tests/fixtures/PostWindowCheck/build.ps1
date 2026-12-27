param([switch]$Upgrade)
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$out = Join-Path $PSScriptRoot 'build'
New-Item -ItemType Directory -Force $out | Out-Null
foreach ($name in 'AndroidManifest.xml','res','src') {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $name) -Destination $out -Recurse -Force
}
$media = Join-Path $out 'res/raw'
New-Item -ItemType Directory -Force $media | Out-Null
foreach ($sample in 'probe-128-audio','probe-192-silent') {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot ("../" + $sample + ".mp4")) -Destination (Join-Path $media ($sample.Replace('-','_') + ".mp4")) -Force
}
if ($Upgrade) {
    $manifest = Join-Path $out 'AndroidManifest.xml'
    $xml = Get-Content -LiteralPath $manifest -Raw -Encoding utf8
    [IO.File]::WriteAllText($manifest, $xml.Replace('android:versionCode="1"','android:versionCode="2"'))
}
foreach ($name in 'build.ps1','libs') {
    Copy-Item -LiteralPath (Join-Path $project $name) -Destination $out -Recurse -Force
}
# Only the test copy uses local resource namespaces. No real source app is replaced.
$source = Join-Path $project 'src/com/codex/mediadownloader'
foreach ($file in Get-ChildItem -LiteralPath $source -Filter '*.java') {
    $code = Get-Content -LiteralPath $file.FullName -Raw -Encoding utf8
    # Only the offline test APK can use the in-memory transport. It has no INTERNET permission.
    if ($file.Name -eq 'NetworkRouteStore.java') {
        $needle = 'static HttpURLConnection open(URL url) throws Exception {'
        if (!$code.Contains($needle)) { throw 'Test HTTP hook missing' }
        $code = $code.Replace($needle, $needle + ' if (FacebookProbe.active()) return FacebookProbe.open(url);')
    }
    if ($file.Name -eq 'NetworkWait.java') {
        $needle = 'static boolean awaitIfOffline(Context context, Runnable onWaiting) throws InterruptedIOException {'
        if (!$code.Contains($needle)) { throw 'Test network hook missing' }
        $code = $code.Replace($needle, $needle + ' if (FacebookProbe.active()) return false;')
    }
    if ($file.Name -in 'SourceControlCatalog.java','GenericShareDetector.java') {
        $code = $code.Replace('com.xingin.xhs','com.codex.postcheck')
    }
    if ($file.Name -in 'InstagramFeedSharePolicy.java','InstagramFeedPostIdentity.java') {
        $code = $code.Replace('com.instagram.android:id/','com.codex.postcheck:id/')
    }
    if ($file.Name -eq 'GenericShareDetector.java') {
        $code = $code.Replace('com.instagram.android','com.codex.postcheck')
    }
    if ($file.Name -eq 'RepresentativePostNavigator.java') {
        $code = $code.Replace('SourceControlCatalog.TIKTOK.equals(pkg)', '"com.codex.postcheck".equals(pkg)')
    }
    [IO.File]::WriteAllText((Join-Path $out "src/$($file.Name)"), $code)
}
& (Join-Path $out 'build.ps1')
