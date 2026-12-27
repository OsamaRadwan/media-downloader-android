# Offline tests only. Run the repository build.ps1 first. No device is touched by this script.
param(
    [string]$Sdk = 'D:\Random\AndroidSdk',
    [string]$Ffmpeg = '',
    [string]$Signer = 'C:\apktool\uber-apk-signer.jar'
)
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../..')).Path
$tools = Join-Path $Sdk 'build-tools/35.0.0'
$android = Join-Path $Sdk 'platforms/android-35/android.jar'
$app = Join-Path $project 'MediaDownloader.apk'
$compiled = Join-Path $project 'build/compiled-classes.jar'
$exif = Join-Path $project 'build/exifinterface-1.4.2/classes.jar'
if (!(Test-Path -LiteralPath $compiled)) { throw 'Build Media Downloader first.' }
if (!$Ffmpeg) {
    $binary = Get-Command 'ffmpeg' -CommandType Application -ErrorAction SilentlyContinue
    if ($binary) { $Ffmpeg = $binary.Source }
    else { $Ffmpeg = & python -c 'import imageio_ffmpeg; print(imageio_ffmpeg.get_ffmpeg_exe())' }
}
if (!$Ffmpeg -or !(Test-Path -LiteralPath $Ffmpeg)) { throw 'Supply -Ffmpeg with a local ffmpeg executable.' }
function Invoke-CheckedBuildCommand {
    param([string]$Program, [string[]]$Parameters)
    & $Program @Parameters
    if ($LASTEXITCODE -ne 0) { throw "$Program failed ($LASTEXITCODE)" }
}

# Use a fresh directory to exclude stale classes from earlier test builds.
$out = Join-Path $PSScriptRoot ('build/' + [guid]::NewGuid().ToString('N'))
$assets = Join-Path $out 'assets'
$classes = Join-Path $out 'classes'
$dex = Join-Path $out 'dex'
$release = Join-Path $out 'release'
New-Item -ItemType Directory -Force -Path $assets,$classes,$dex,$release | Out-Null
Copy-Item -LiteralPath "$project/FEATURES.md" -Destination "$assets/features.md"
Copy-Item -LiteralPath "$project/AndroidManifest.xml" -Destination "$assets/base.xml"
$groups = @(
    'TikTokCreatorProfileTest','RedNoteVideoPolicyTest','RedNotePublicPageTest',
    'InstagramReelViewTest','InstagramFeedSharePolicyTest','InstagramSilentAlbumTest',
    'InstagramDashManifestTest','InstagramBrowserMediaTest','InstagramAlbumPageTest','InstagramStoryCurrentTest',
    'FacebookLinksTest','FacebookMediaTest',
    'YouTubeLinksTest','YouTubeMediaTest','YouTubeTransferTest',
    'PublicSourcesTest','KwaiResolverTest','LikeeResolverTest','PinterestResolverTest',
    'ThreadsResolverTest','XResolverTest','DouyinResolverTest','WeiboResolverTest','BlueskyResolverTest',
    'RedditResolverTest','RedditCommunityTest','RedditPostIndexTest','RedditCommentTest','NineGagResolverTest','SpotlightResolverTest','HttpDeadlineTest',
    'ControlTargetingTest','ControlNamesTest','ControlRequestTest','PlacementScreenTest',
    'ShareControlPolicyTest','ShareActionChooserTest','ShareActionHierarchyPolicyTest',
    'ShareControlProfileValueTest','VisiblePostSelectionTest','GenericSharePolicyTest',
    'RepresentativeVideoCardPolicyTest','PromptObstructionPolicyTest','ShareScanTargetsTest',
    'BoundedTreeWalkerTest','DownloadHistoryQueryTest','DownloadRetryTest','DownloadIdentityTest',
    'MediaFileIdentityTest','Mp4SourceMetadataTest','DownloadFileNamesTest','PhotoRenditionTest',
    'PhotoSourceMetadataTest','VideoQualityTest','DiagnosticsFormatTest','MediaResponseLengthTest',
    'AlbumMediaPlanTest','SharedPostLinkTest'
)
Set-Content -LiteralPath "$assets/groups.txt" -Value $groups -Encoding ascii
$tests = foreach ($group in $groups) { Join-Path $project "tests/com/codex/mediadownloader/$group.java" }

# Delay the movie box until the encoder has written the AV1 configuration.
$common = @('-nostdin','-hide_banner','-loglevel','error','-n','-f','lavfi','-i')
Invoke-CheckedBuildCommand $Ffmpeg ($common + @('testsrc2=size=320x180:rate=4:duration=1',
    '-threads','1','-loop','0',"$assets/gallery.gif"))
$fragment = @('-movflags','+delay_moov+default_base_moof+frag_keyframe','-frag_duration','1000000')
Invoke-CheckedBuildCommand $Ffmpeg ($common + @('sine=frequency=630:sample_rate=44100:duration=3',
    '-ac','2','-c:a','aac','-b:a','128k') + $fragment + "$assets/tone.m4a")
$video = $common + @('testsrc2=size=180x320:rate=25:duration=3','-an',
    '-pix_fmt','yuv420p','-threads','3','-g','25','-vf')
$portrait = 'scale=2160:3840:flags=neighbor'
Invoke-CheckedBuildCommand $Ffmpeg ($video + @('scale=1080:1920:flags=neighbor',
    '-c:v','libx264','-preset','ultrafast','-crf','24') + $fragment + "$assets/stripe.mp4")
Invoke-CheckedBuildCommand $Ffmpeg ($video + @($portrait,'-c:v','libaom-av1',
    '-cpu-used','8','-usage','realtime','-row-mt','1','-crf','35','-b:v','0') + $fragment + "$assets/orbit.mp4")
Invoke-CheckedBuildCommand $Ffmpeg ($video + @($portrait,'-c:v','libvpx-vp9',
    '-deadline','realtime','-cpu-used','7','-row-mt','1','-crf','36','-b:v','0',"$assets/grid.webm"))

# The production bytecode is read directly from the signed APK. Only the test classes use D8.
Push-Location -LiteralPath $out
try {
    Invoke-CheckedBuildCommand 'jar' @('xf',$app,'classes.dex')
    if ((Get-FileHash -LiteralPath 'classes.dex').Hash -ne (Get-FileHash -LiteralPath "$project/build/dex/classes.dex").Hash) {
        throw 'APK and build directory disagree. Rebuild the app before testing.'
    }
    Invoke-CheckedBuildCommand 'javac' (@('-encoding','UTF-8','--release','8','-cp',"$android;$compiled;$exif",
        '-d',$classes,"$PSScriptRoot/YouTubeTrackProbe.java","$PSScriptRoot/PublicAlbumProbe.java") + $tests)
    Invoke-CheckedBuildCommand 'jar' @('cf','probe.jar','-C',$classes,'.')
    # Match the app builder's D8 mode for Java interface default methods across the two DEX files.
    Invoke-CheckedBuildCommand "$tools/d8.bat" @('--lib',$android,'--classpath',$compiled,'--classpath',$exif,'--min-api','23',
        '--output',$dex,'probe.jar')
    Copy-Item -LiteralPath "$dex/classes.dex" -Destination 'classes2.dex'
    Invoke-CheckedBuildCommand "$tools/aapt2.exe" @('link','-o','base-unsigned.apk','--manifest',
        "$PSScriptRoot/AndroidManifest.xml",'-I',$android,'-A',$assets)
    Invoke-CheckedBuildCommand "$tools/aapt.exe" @('add','base-unsigned.apk','classes.dex','classes2.dex')
    Invoke-CheckedBuildCommand 'java' @('-jar',$Signer,'-a',"$out/base-unsigned.apk",'-o',$release)
    $check = Join-Path $release 'base-aligned-debugSigned.apk'
    Invoke-CheckedBuildCommand "$tools/apksigner.bat" @('verify',$check)
    $permissions = & "$tools/aapt.exe" dump permissions $check
    if ($LASTEXITCODE -or ($permissions -match 'uses-permission')) { throw 'Unexpected test permissions' }
    Write-Output "App SHA-256 $((Get-FileHash -LiteralPath $app).Hash)"
    Write-Output "Test-only package $check"
} finally { Pop-Location }
