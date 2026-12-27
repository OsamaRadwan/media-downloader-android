$ErrorActionPreference = 'Stop'
$project = $PSScriptRoot
$classes = Join-Path $project 'build\architecture-tests'
$root = [IO.Path]::GetFullPath($project).TrimEnd('\') + '\'
$target = [IO.Path]::GetFullPath($classes)
if (-not $target.StartsWith($root, [StringComparison]::OrdinalIgnoreCase)) { throw 'Test output outside project' }
if (Test-Path -LiteralPath $target) { Remove-Item -LiteralPath $target -Recurse -Force }
New-Item -ItemType Directory -Path $target | Out-Null
$sources = @(
    'src\com\codex\mediadownloader\TransferPool.java',
    'tests\com\codex\mediadownloader\YouTubeLinksTest.java',
    'tests\com\codex\mediadownloader\YouTubeMediaTest.java',
    'tests\com\codex\mediadownloader\YouTubeTransferTest.java',
    'tests\com\codex\mediadownloader\FacebookLinksTest.java',
    'tests\com\codex\mediadownloader\FacebookMediaTest.java',
    'tests\com\codex\mediadownloader\AutomaticProfileTest.java',
    'tests\com\codex\mediadownloader\TransferPoolTest.java',
    'src\com\codex\mediadownloader\SetupStatus.java',
    'tests\com\codex\mediadownloader\SetupStatusTest.java',
    'src\com\codex\mediadownloader\ProfileJson.java',
    'src\com\codex\mediadownloader\ApplicationProfile.java',
    'src\com\codex\mediadownloader\LegacyProfile.java',
    'src\com\codex\mediadownloader\ProfileSchema.java',
    'src\com\codex\mediadownloader\ProfileHistory.java',
    'src\com\codex\mediadownloader\WorkflowProgress.java',
    'src\com\codex\mediadownloader\WorkflowDiscovery.java',
    'tests\com\codex\mediadownloader\ApplicationProfileTest.java',
    'tests\com\codex\mediadownloader\ProfileHistoryTest.java',
    'src\com\codex\mediadownloader\ControlNames.java',
    'src\com\codex\mediadownloader\ControlRoute.java',
    'tests\com\codex\mediadownloader\ControlNamesTest.java',
    'src\com\codex\mediadownloader\ControlRequest.java',
    'src\com\codex\mediadownloader\MediaLinks.java',
    'src\com\codex\mediadownloader\PageEvidence.java',
    'src\com\codex\mediadownloader\BrowserPost.java',
    'src\com\codex\mediadownloader\BrowserReplacements.java',
    'src\com\codex\mediadownloader\BrowserMedia.java',
    'src\com\codex\mediadownloader\PageProfile.java',
    'src\com\codex\mediadownloader\PageTarget.java',
    'src\com\codex\mediadownloader\PageItem.java',
    'src\com\codex\mediadownloader\PageLoad.java',
    'src\com\codex\mediadownloader\PageRenditions.java',
    'src\com\codex\mediadownloader\PageSequence.java',
    'src\com\codex\mediadownloader\PageOutcome.java',
    'tests\fixtures\PageRecoveryCheck\PageExamples.java',
    'tests\com\codex\mediadownloader\PageSequenceTest.java',
    'src\com\codex\mediadownloader\PublicSource.java',
    'src\com\codex\mediadownloader\WeiboPost.java',
    'src\com\codex\mediadownloader\PublicMediaRedirects.java',
    'src\com\codex\mediadownloader\ThreadsMedia.java',
    'src\com\codex\mediadownloader\PublicLink.java',
    'src\com\codex\mediadownloader\PublicRequest.java',
    'src\com\codex\mediadownloader\PublicData.java',
    'src\com\codex\mediadownloader\PublicPost.java',
    'src\com\codex\mediadownloader\PublicResolver.java',
    'src\com\codex\mediadownloader\PublicControls.java',
    'src\com\codex\mediadownloader\KwaiData.java',
    'src\com\codex\mediadownloader\KwaiResolver.java',
    'tests\com\codex\mediadownloader\PublicSourcesTest.java',
    'tests\com\codex\mediadownloader\RedNotePublicPageTest.java',
    'tests\com\codex\mediadownloader\KwaiResolverTest.java',
    'src\com\codex\mediadownloader\LikeeResolver.java',
    'tests\com\codex\mediadownloader\LikeeResolverTest.java',
    'src\com\codex\mediadownloader\PinterestResolver.java',
    'tests\com\codex\mediadownloader\PinterestResolverTest.java',
    'src\com\codex\mediadownloader\ThreadsResolver.java',
    'src\com\codex\mediadownloader\ThreadsReadLimit.java',
    'tests\com\codex\mediadownloader\ThreadsResolverTest.java',
    'src\com\codex\mediadownloader\XResolver.java',
    'tests\com\codex\mediadownloader\XResolverTest.java',
    'src\com\codex\mediadownloader\DouyinResolver.java',
    'tests\com\codex\mediadownloader\DouyinResolverTest.java',
    'src\com\codex\mediadownloader\WeiboIds.java',
    'src\com\codex\mediadownloader\WeiboResolver.java',
    'tests\com\codex\mediadownloader\WeiboResolverTest.java',
    'src\com\codex\mediadownloader\BlueskyBlob.java',
    'src\com\codex\mediadownloader\BlueskyResolver.java',
    'tests\com\codex\mediadownloader\BlueskyResolverTest.java',
    'src\com\codex\mediadownloader\RedditResolver.java',
    'src\com\codex\mediadownloader\RedditSelection.java',
    'src\com\codex\mediadownloader\RedditPostIndex.java',
    'src\com\codex\mediadownloader\RedditCommunity.java',
    'src\com\codex\mediadownloader\RedditComment.java',
    'src\com\codex\mediadownloader\RedditReplyShare.java',
    'src\com\codex\mediadownloader\NineGagResolver.java',
    'tests\com\codex\mediadownloader\NineGagResolverTest.java',
    'src\com\codex\mediadownloader\RedditPage.java',
    'src\com\codex\mediadownloader\RedditVideo.java',
    'src\com\codex\mediadownloader\SpotlightResolver.java',
    'tests\com\codex\mediadownloader\RedditResolverTest.java',
    'tests\com\codex\mediadownloader\RedditCommunityTest.java',
    'tests\com\codex\mediadownloader\RedditPostIndexTest.java',
    'tests\com\codex\mediadownloader\RedditCommentTest.java',
    'tests\com\codex\mediadownloader\SpotlightResolverTest.java',
    'src\com\codex\mediadownloader\YouTubeLinks.java',
    'src\com\codex\mediadownloader\YouTubeControls.java',
    'src\com\codex\mediadownloader\YouTubeResolver.java',
    'src\com\codex\mediadownloader\YouTubeVideo.java',
    'src\com\codex\mediadownloader\YouTubePost.java',
    'src\com\codex\mediadownloader\YouTubeTransfer.java',
    'src\com\codex\mediadownloader\FacebookLinks.java',
    'src\com\codex\mediadownloader\ControlProfile.java',
    'src\com\codex\mediadownloader\FacebookControls.java',
    'src\com\codex\mediadownloader\FacebookResolver.java',
    'src\com\codex\mediadownloader\FacebookPage.java',
    'src\com\codex\mediadownloader\FacebookOriginal.java',
    'src\com\codex\mediadownloader\FacebookMedia.java',
    'src\com\codex\mediadownloader\FacebookHtml.java',
    'src\com\codex\mediadownloader\FacebookAlbum.java',
    'tests\com\codex\mediadownloader\ControlRequestTest.java',
    'src\com\codex\mediadownloader\ControlTargeting.java',
    'tests\com\codex\mediadownloader\ControlTargetingTest.java',
    'src\com\codex\mediadownloader\DownloadItem.java',
    'src\com\codex\mediadownloader\DownloadSize.java',
    'src\com\codex\mediadownloader\VideoRefresh.java',
    'src\com\codex\mediadownloader\DownloadIdentity.java',
    'src\com\codex\mediadownloader\MediaFileIdentity.java',
    'src\com\codex\mediadownloader\DownloadRetry.java',
    'src\com\codex\mediadownloader\VideoFileSwap.java',
    'src\com\codex\mediadownloader\DownloadRepository.java',
    'src\com\codex\mediadownloader\DownloadHistoryQuery.java',
    'src\com\codex\mediadownloader\DownloadsState.java',
    'src\com\codex\mediadownloader\DownloadsController.java',
    'src\com\codex\mediadownloader\OverlayOption.java',
    'src\com\codex\mediadownloader\OverlayPlacement.java',
    'src\com\codex\mediadownloader\PlacementScreen.java',
    'tests\com\codex\mediadownloader\PlacementScreenTest.java',
    'src\com\codex\mediadownloader\OverlayGeometry.java',
    'src\com\codex\mediadownloader\BoundedTreeWalker.java',
    'src\com\codex\mediadownloader\InstagramReelView.java',
    'src\com\codex\mediadownloader\InstagramPostMotionGuard.java',
    'src\com\codex\mediadownloader\ShareControlPolicy.java',
    'src\com\codex\mediadownloader\ShareControlProfileValue.java',
    'src\com\codex\mediadownloader\CrashDialogAppMatcher.java',
    'src\com\codex\mediadownloader\ShareScanTargets.java',
    'src\com\codex\mediadownloader\ShareActionChooser.java',
    'src\com\codex\mediadownloader\ShareActionHierarchyPolicy.java',
    'src\com\codex\mediadownloader\LandscapeShareTarget.java',
    'src\com\codex\mediadownloader\VisiblePostSelection.java',
    'src\com\codex\mediadownloader\GenericSharePolicy.java',
    'src\com\codex\mediadownloader\RepresentativeVideoCardPolicy.java',
    'src\com\codex\mediadownloader\PromptObstructionPolicy.java',
    'src\com\codex\mediadownloader\InstagramFeedSharePolicy.java',
    'src\com\codex\mediadownloader\CalibrationIntroPolicy.java',
    'src\com\codex\mediadownloader\SourceControlCatalog.java',
    'src\com\codex\mediadownloader\SocialControlCatalog.java',
    'src\com\codex\mediadownloader\Mp4SourceMetadata.java',
    'src\com\codex\mediadownloader\Mp4PlaybackTiming.java',
    'src\com\codex\mediadownloader\SourcePostUrl.java',
    'src\com\codex\mediadownloader\RedNoteVideoPolicy.java',
    'src\com\codex\mediadownloader\RedNotePhotoPath.java',
    'src\com\codex\mediadownloader\PublicMediaUrls.java',
    'src\com\codex\mediadownloader\PublicPageJson.java',
    'src\com\codex\mediadownloader\PostText.java',
    'src\com\codex\mediadownloader\PublicationMetadata.java',
    'src\com\codex\mediadownloader\DownloadFileNames.java',
    'src\com\codex\mediadownloader\PhotoQuality.java',
    'src\com\codex\mediadownloader\PhotoHeaderProbe.java',
    'src\com\codex\mediadownloader\PhotoStreamProbe.java',
    'src\com\codex\mediadownloader\VideoQuality.java',
    'src\com\codex\mediadownloader\TikTokVideoPolicy.java',
    'src\com\codex\mediadownloader\TikTokFullResolutionPlan.java',
    'src\com\codex\mediadownloader\Mp4HeaderProbe.java',
    'src\com\codex\mediadownloader\VideoStreamProbe.java',
    'src\com\codex\mediadownloader\InstagramAlbumPage.java',
    'src\com\codex\mediadownloader\InstagramVisibleAlbum.java',
    'src\com\codex\mediadownloader\DiagnosticsFormat.java',
    'src\com\codex\mediadownloader\DiagnosticsRetention.java',
    'src\com\codex\mediadownloader\DiagnosticsFilePruner.java',
    'src\com\codex\mediadownloader\DiagnosticsDailyLog.java',
    'src\com\codex\mediadownloader\MediaRequestCookies.java',
    'src\com\codex\mediadownloader\MediaResponseLength.java',
    'src\com\codex\mediadownloader\NetworkRoute.java',
    'src\com\codex\mediadownloader\NetworkRouteStore.java',
    'src\com\codex\mediadownloader\HttpDeadline.java',
    'src\com\codex\mediadownloader\StreamResolver.java',
    'src\com\codex\mediadownloader\InstagramResolver.java',
    'src\com\codex\mediadownloader\InstagramPostPages.java',
    'src\com\codex\mediadownloader\InstagramDashManifest.java',
    'src\com\codex\mediadownloader\InstagramBrowserMedia.java',
    'src\com\codex\mediadownloader\RedNoteResolver.java',
    'src\com\codex\mediadownloader\RedNotePublicPage.java',
    'src\com\codex\mediadownloader\RedNoteLinks.java',
    'src\com\codex\mediadownloader\AlbumItemIdentity.java',
    'src\com\codex\mediadownloader\InstagramStoryCurrent.java',
    'src\com\codex\mediadownloader\SharedPostLink.java',
    'tests\com\codex\mediadownloader\ArchitectureBoundaryTest.java',
    'tests\com\codex\mediadownloader\InstagramReelViewTest.java',
    'tests\com\codex\mediadownloader\GenericSharePolicyTest.java',
    'tests\com\codex\mediadownloader\RepresentativeVideoCardPolicyTest.java',
    'tests\com\codex\mediadownloader\PromptObstructionPolicyTest.java',
    'tests\com\codex\mediadownloader\ShareScanTargetsTest.java',
    'tests\com\codex\mediadownloader\InstagramFeedSharePolicyTest.java',
    'tests\com\codex\mediadownloader\ShareControlProfileValueTest.java',
    'tests\com\codex\mediadownloader\CrashDialogAppMatcherTest.java',
    'tests\com\codex\mediadownloader\CalibrationIntroPolicyTest.java',
    'tests\com\codex\mediadownloader\LandscapeShareTargetTest.java',
    'tests\com\codex\mediadownloader\VisiblePostSelectionTest.java',
    'tests\com\codex\mediadownloader\BoundedTreeWalkerTest.java',
    'tests\com\codex\mediadownloader\DownloadHistoryQueryTest.java',
    'tests\com\codex\mediadownloader\DownloadRetryTest.java',
    'tests\com\codex\mediadownloader\VideoFileSwapTest.java',
    'tests\com\codex\mediadownloader\VideoRefreshTest.java',
    'tests\com\codex\mediadownloader\DownloadIdentityTest.java',
    'tests\com\codex\mediadownloader\MediaFileIdentityTest.java',
    'tests\com\codex\mediadownloader\Mp4SourceMetadataTest.java',
    'tests\com\codex\mediadownloader\Mp4PlaybackTimingTest.java',
    'tests\com\codex\mediadownloader\DownloadFileNamesTest.java',
    'tests\host\android\util\Log.java',
    'tests\com\codex\mediadownloader\PublicMediaWithoutDetailsTest.java',
    'tests\com\codex\mediadownloader\InstagramSilentAlbumTest.java',
    'tests\com\codex\mediadownloader\InstagramDashManifestTest.java',
    'tests\com\codex\mediadownloader\InstagramBrowserMediaTest.java',
    'tests\com\codex\mediadownloader\PhotoRenditionTest.java',
    'tests\com\codex\mediadownloader\PhotoStreamProbeTest.java',
    'src\com\codex\mediadownloader\PhotoSourceMetadata.java',
    'src\com\codex\mediadownloader\HeicXmpMetadata.java',
    'tests\com\codex\mediadownloader\PhotoSourceMetadataTest.java',
    'tests\com\codex\mediadownloader\HeicXmpMetadataTest.java',
    'tests\com\codex\mediadownloader\VideoQualityTest.java',
    'tests\com\codex\mediadownloader\TikTokVideoPolicyTest.java',
    'tests\com\codex\mediadownloader\VideoStreamProbeTest.java',
    'tests\com\codex\mediadownloader\InstagramAlbumPageTest.java',
    'tests\com\codex\mediadownloader\DiagnosticsFormatTest.java'
    'tests\com\codex\mediadownloader\DiagnosticsRetentionTest.java'
    'tests\com\codex\mediadownloader\DiagnosticsFilePrunerTest.java'
    'tests\com\codex\mediadownloader\DiagnosticsDailyLogTest.java'
    'tests\com\codex\mediadownloader\MediaRequestCookiesTest.java'
    'tests\com\codex\mediadownloader\MediaResponseLengthTest.java'
    'tests\com\codex\mediadownloader\NetworkRouteTest.java'
    'tests\com\codex\mediadownloader\HttpDeadlineTest.java'
    'tests\com\codex\mediadownloader\RedNoteVideoPolicyTest.java'
    'tests\com\codex\mediadownloader\TikTokCreatorProfileTest.java',
    'tests\com\codex\mediadownloader\InstagramStoryCurrentTest.java',
    'tests\com\codex\mediadownloader\SharedPostLinkTest.java',
    'tests\com\codex\mediadownloader\AlbumMediaPlanTest.java'
    'tests\com\codex\mediadownloader\ShareControlPolicyTest.java'
    'tests\com\codex\mediadownloader\ShareActionChooserTest.java'
    'tests\com\codex\mediadownloader\ShareActionHierarchyPolicyTest.java'
) | ForEach-Object { Join-Path $project $_ }
$androidJar = 'D:\Random\AndroidSdk\platforms\android-35\android.jar'
$jsonJar = Join-Path $project 'tests\lib\json-20260814.jar'
& javac -encoding UTF-8 --release 8 -cp "$jsonJar;$androidJar" -d $target @sources
if ($LASTEXITCODE -ne 0) { throw 'Architecture test compilation failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.ControlTargetingTest
if ($LASTEXITCODE -ne 0) { throw 'ControlTargetingTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.ControlRequestTest
if ($LASTEXITCODE -ne 0) { throw 'ControlRequestTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.ControlNamesTest
if ($LASTEXITCODE -ne 0) { throw 'ControlNamesTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.ApplicationProfileTest
if ($LASTEXITCODE -ne 0) { throw 'ApplicationProfileTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.ProfileHistoryTest
if ($LASTEXITCODE -ne 0) { throw 'ProfileHistoryTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.SetupStatusTest
if ($LASTEXITCODE -ne 0) { throw 'SetupStatusTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.PublicSourcesTest
if ($LASTEXITCODE -ne 0) { throw 'PublicSourcesTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.PageSequenceTest
if ($LASTEXITCODE -ne 0) { throw 'PageSequenceTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.RedNotePublicPageTest
if ($LASTEXITCODE -ne 0) { throw 'RedNotePublicPageTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.KwaiResolverTest
if ($LASTEXITCODE -ne 0) { throw 'KwaiResolverTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.LikeeResolverTest
if ($LASTEXITCODE -ne 0) { throw 'LikeeResolverTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.PinterestResolverTest
if ($LASTEXITCODE -ne 0) { throw 'PinterestResolverTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.ThreadsResolverTest
if ($LASTEXITCODE -ne 0) { throw 'ThreadsResolverTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.XResolverTest
if ($LASTEXITCODE -ne 0) { throw 'XResolverTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.DouyinResolverTest
if ($LASTEXITCODE -ne 0) { throw 'DouyinResolverTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.WeiboResolverTest
if ($LASTEXITCODE -ne 0) { throw 'WeiboResolverTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.BlueskyResolverTest
if ($LASTEXITCODE -ne 0) { throw 'BlueskyResolverTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.RedditResolverTest
if ($LASTEXITCODE -ne 0) { throw 'RedditResolverTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.RedditCommunityTest
if ($LASTEXITCODE -ne 0) { throw 'RedditCommunityTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.RedditPostIndexTest
if ($LASTEXITCODE -ne 0) { throw 'RedditPostIndexTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.RedditCommentTest
if ($LASTEXITCODE -ne 0) { throw 'RedditCommentTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.NineGagResolverTest
if ($LASTEXITCODE -ne 0) { throw 'NineGagResolverTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.SpotlightResolverTest
if ($LASTEXITCODE -ne 0) { throw 'SpotlightResolverTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.YouTubeLinksTest
if ($LASTEXITCODE -ne 0) { throw 'YouTubeLinksTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.YouTubeMediaTest
if ($LASTEXITCODE -ne 0) { throw 'YouTubeMediaTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.YouTubeTransferTest
if ($LASTEXITCODE -ne 0) { throw 'YouTubeTransferTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.FacebookLinksTest
if ($LASTEXITCODE -ne 0) { throw 'FacebookLinksTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.FacebookMediaTest
if ($LASTEXITCODE -ne 0) { throw 'FacebookMediaTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.AutomaticProfileTest
if ($LASTEXITCODE -ne 0) { throw 'AutomaticProfileTest failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.TransferPoolTest
if ($LASTEXITCODE -ne 0) { throw 'TransferPoolTest failed' }
& java -cp $target com.codex.mediadownloader.ArchitectureBoundaryTest
if ($LASTEXITCODE -ne 0) { throw 'Architecture tests failed' }
& java -cp $target com.codex.mediadownloader.PlacementScreenTest
if ($LASTEXITCODE -ne 0) { throw 'Placement preview tests failed' }
& java -cp $target com.codex.mediadownloader.InstagramReelViewTest
if ($LASTEXITCODE -ne 0) { throw 'Instagram Reel identity tests failed' }
& java -cp "$target;$androidJar" com.codex.mediadownloader.ShareControlPolicyTest (Join-Path $project 'AndroidManifest.xml') (Join-Path $project 'FEATURES.md')
if ($LASTEXITCODE -ne 0) { throw 'Share control policy test failed' }
& java -cp $target com.codex.mediadownloader.ShareActionChooserTest
if ($LASTEXITCODE -ne 0) { throw 'Share action chooser test failed' }
& java -cp $target com.codex.mediadownloader.ShareActionHierarchyPolicyTest
if ($LASTEXITCODE -ne 0) { throw 'Share action hierarchy test failed' }
& java -cp $target com.codex.mediadownloader.LandscapeShareTargetTest
if ($LASTEXITCODE -ne 0) { throw 'Landscape share target test failed' }
& java -cp $target com.codex.mediadownloader.VisiblePostSelectionTest
if ($LASTEXITCODE -ne 0) { throw 'Visible post selection test failed' }
& java -cp $target com.codex.mediadownloader.GenericSharePolicyTest
if ($LASTEXITCODE -ne 0) { throw 'Generic Share policy test failed' }
& java -cp $target com.codex.mediadownloader.RepresentativeVideoCardPolicyTest
if ($LASTEXITCODE -ne 0) { throw 'Representative video policy test failed' }
& java -cp $target com.codex.mediadownloader.PromptObstructionPolicyTest
if ($LASTEXITCODE -ne 0) { throw 'Share control policy tests failed' }
& java -cp $target com.codex.mediadownloader.ShareScanTargetsTest
if ($LASTEXITCODE -ne 0) { throw 'Share scan targets tests failed' }
& java -cp $target com.codex.mediadownloader.InstagramFeedSharePolicyTest
if ($LASTEXITCODE -ne 0) { throw 'Instagram feed Share policy tests failed' }
& java -cp $target com.codex.mediadownloader.ShareControlProfileValueTest
if ($LASTEXITCODE -ne 0) { throw 'Share-control profile value tests failed' }
& java -cp $target com.codex.mediadownloader.CrashDialogAppMatcherTest
if ($LASTEXITCODE -ne 0) { throw 'Crash-dialog app matcher tests failed' }
& java -cp $target com.codex.mediadownloader.CalibrationIntroPolicyTest
if ($LASTEXITCODE -ne 0) { throw 'Calibration intro policy tests failed' }
& java -cp $target com.codex.mediadownloader.BoundedTreeWalkerTest
if ($LASTEXITCODE -ne 0) { throw 'Share control traversal tests failed' }
& java -cp $target com.codex.mediadownloader.DownloadHistoryQueryTest
if ($LASTEXITCODE -ne 0) { throw 'Download history query tests failed' }
& java -cp $target com.codex.mediadownloader.DownloadRetryTest
if ($LASTEXITCODE -ne 0) { throw 'Download retry tests failed' }
& java -cp $target com.codex.mediadownloader.VideoFileSwapTest
if ($LASTEXITCODE -ne 0) { throw 'Video replacement tests failed' }
& java -cp $target com.codex.mediadownloader.VideoRefreshTest
if ($LASTEXITCODE -ne 0) { throw 'Redownload details tests failed' }
& java -cp $target com.codex.mediadownloader.DownloadIdentityTest
if ($LASTEXITCODE -ne 0) { throw 'Download identity tests failed' }
& java -cp $target com.codex.mediadownloader.MediaFileIdentityTest
if ($LASTEXITCODE -ne 0) { throw 'Media file identity tests failed' }
& java -cp $target com.codex.mediadownloader.Mp4SourceMetadataTest
if ($LASTEXITCODE -ne 0) { throw 'MP4 metadata tests failed' }
& java -cp $target com.codex.mediadownloader.Mp4PlaybackTimingTest
if ($LASTEXITCODE -ne 0) { throw 'MP4 playback timing tests failed' }
& java -cp $target com.codex.mediadownloader.DownloadFileNamesTest
if ($LASTEXITCODE -ne 0) { throw 'Download filename tests failed' }
# Synthetic parser inputs must not depend on live alternate pages. Isolate only
# this JVM. The media probe tests below still use their own local HTTP servers.
$parserHosts = Join-Path $target 'parser-hosts.txt'
Set-Content -LiteralPath $parserHosts -Value '127.0.0.1 localhost' -Encoding ascii
& java "-Djdk.net.hosts.file=$parserHosts" -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.PublicMediaWithoutDetailsTest
if ($LASTEXITCODE -ne 0) { throw 'Public media without details tests failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.InstagramSilentAlbumTest
if ($LASTEXITCODE -ne 0) { throw 'Instagram silent album tests failed' }
& java -cp $target com.codex.mediadownloader.InstagramDashManifestTest
if ($LASTEXITCODE -ne 0) { throw 'Instagram DASH manifest tests failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.InstagramBrowserMediaTest
if ($LASTEXITCODE -ne 0) { throw 'Instagram public browser media tests failed' }
& java -cp "$target;$androidJar" com.codex.mediadownloader.PhotoRenditionTest
if ($LASTEXITCODE -ne 0) { throw 'Photo rendition tests failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.PhotoStreamProbeTest
if ($LASTEXITCODE -ne 0) { throw 'Photo stream probe tests failed' }
& java -cp $target com.codex.mediadownloader.PhotoSourceMetadataTest
if ($LASTEXITCODE -ne 0) { throw 'Photo metadata tests failed' }
& java -cp $target com.codex.mediadownloader.HeicXmpMetadataTest
if ($LASTEXITCODE -ne 0) { throw 'HEIC XMP metadata tests failed' }
& java -cp $target com.codex.mediadownloader.VideoQualityTest
if ($LASTEXITCODE -ne 0) { throw 'Video quality tests failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.VideoStreamProbeTest
if ($LASTEXITCODE -ne 0) { throw 'Video stream probe tests failed' }
& java -cp "$target;$jsonJar;$androidJar" com.codex.mediadownloader.TikTokVideoPolicyTest
if ($LASTEXITCODE -ne 0) { throw 'TikTokVideoPolicyTest failed' }
& java -cp $target com.codex.mediadownloader.InstagramAlbumPageTest
if ($LASTEXITCODE -ne 0) { throw 'Instagram album page tests failed' }
& java -cp $target com.codex.mediadownloader.DiagnosticsFormatTest
if ($LASTEXITCODE -ne 0) { throw 'Diagnostic format tests failed' }
& java -cp $target com.codex.mediadownloader.DiagnosticsRetentionTest
if ($LASTEXITCODE -ne 0) { throw 'Diagnostic retention tests failed' }
& java -cp $target com.codex.mediadownloader.DiagnosticsFilePrunerTest
if ($LASTEXITCODE -ne 0) { throw 'Diagnostic file pruning tests failed' }
& java -cp $target com.codex.mediadownloader.DiagnosticsDailyLogTest
if ($LASTEXITCODE -ne 0) { throw 'Diagnostic daily log tests failed' }
& java -cp $target com.codex.mediadownloader.MediaRequestCookiesTest
if ($LASTEXITCODE -ne 0) { throw 'Media request cookie tests failed' }
& java -cp $target com.codex.mediadownloader.MediaResponseLengthTest
if ($LASTEXITCODE -ne 0) { throw 'Media response length tests failed' }
& java -cp $target com.codex.mediadownloader.NetworkRouteTest
if ($LASTEXITCODE -ne 0) { throw 'Network route tests failed' }
& java -cp $target com.codex.mediadownloader.HttpDeadlineTest
if ($LASTEXITCODE -ne 0) { throw 'HTTP deadline tests failed' }
& java -cp $target com.codex.mediadownloader.RedNoteVideoPolicyTest
if ($LASTEXITCODE -ne 0) { throw 'RedNote video policy tests failed' }
& java -cp $target com.codex.mediadownloader.TikTokCreatorProfileTest
if ($LASTEXITCODE -ne 0) { throw 'TikTok creator profile tests failed' }
& java -cp $target com.codex.mediadownloader.InstagramStoryCurrentTest
if ($LASTEXITCODE -ne 0) { throw 'Instagram current Story tests failed' }
& java -cp $target com.codex.mediadownloader.AlbumMediaPlanTest
if ($LASTEXITCODE -ne 0) { throw 'Album media plan tests failed' }
& java -cp $target com.codex.mediadownloader.SharedPostLinkTest
if ($LASTEXITCODE -ne 0) { throw 'Shared post link tests failed' }
