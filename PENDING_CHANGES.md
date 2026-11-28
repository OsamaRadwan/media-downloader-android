# Pending changes

Only requested behavior that is still incomplete or unverified belongs here. Test runs and source investigations are recorded in `CHANGELOG.md` and `docs/architecture.md`. Add no new work unless the user asks for it. Leave this file empty when no requested changes remain.

## TikTok

- [ ] Download every playable public video at the largest accessible resolution with video and audio in one MP4, including playlist and rotated views. Post `7699455252495469845` still exposes no usable anonymous public stream; preserve its exact identity rather than saving another post.
- [ ] Download photo Stories at full accessible resolution with the correct Story identity, metadata, and Open photo action. Account-wide video Story downloads have passed on the phone; a live photo Story has not been available for verification.

## Instagram

- [ ] Download the exact currently displayed playable video at the largest accessible resolution with audio, in both feed posts and the full-screen Reels view. A visible Reel whose legacy embed omitted its stream now saved through an exact-ID modern-page fallback, and the next opened Reel saved through the legacy path; both files fully decoded with audio and matched the visible scenes. Other visible Reels still supplied no usable anonymous media, and a feed-video check remains open. For public Reel `DehZj9wggt0`, the direct 720×1280 MP4 had both tracks; its public 1080×1920 DASH rendition had video only, so it cannot satisfy the requested single-stream audio requirement.
- [ ] Download every photo and every ordered photo/video carousel item at the largest accessible resolution. Real photo albums passed. A 20-item mixed carousel saved all 15 photos at the public listed 1080×1350 and all five source-silent videos after matching the modern post's explicit `has_audio=false` status to the legacy child IDs. One video saved at the highest public DASH-listed 720×900; the other four public manifests listed only 360×450, although the legacy source's dimensions said 720×900. An audible mixed carousel and some photos' larger renditions remain unverified.
- [ ] Download an account's video and photo Stories at full accessible resolution. The collector captured distinct current Story links, but the tested anonymous Story lookups returned no media to save.

## RedNote

- [ ] Save all original-size album photos in order and retry only missing files without changing post or photo identity. A seven-photo `spectrum/` album was recovered at all seven listed dimensions, and a different single-image result downloaded from the image-search full-screen viewer through its exact post view. Some older records still lack a working short share link, and some public renditions are smaller than the source listing.

## Shared app behavior

- [ ] Decouple media downloads from public post metadata across supported sources. Save usable media for the exact requested post even if the public post lookup fails or returns incomplete or no descriptive data. Keep whatever metadata is already available and leave unknown fields unset. Preserve existing media and post identity checks; if no usable media is available, report that separately. Verify both partial and absent metadata with a usable media file, and a separate no-media case. Do not add metadata retries or backfill in this change. Controlled real-response parser checks passed. An isolated phone package also saved partial and absent metadata fixtures through the Share receiver and download service for all three sources, and failed a separate no-media request. Naturally sparse public posts and actual source-app share or overlay saves remain unverified.
- [ ] Retain the source publication date and time in new filenames and embedded media metadata. TikTok video and six Story files, RedNote HEIC photos, a dated video redownload and naturally served PNG photos, plus Instagram JPEG photos passed phone readback. The 20-item Instagram carousel's video filenames and pulled MP4s retained the post date. Controlled phone transfers also passed dated PNG and WebP filenames and XMP. A naturally served WebP remains unverified; existing files must not be renamed.
- [ ] Embed the clean public source link, available creator, title/caption, hashtags, and publication time in every new supported media file. JPEG, PNG, and existing-XMP HEIC paths passed on the phone. Controlled phone transfers of PNG and WebP preserved all these XMP fields and original encoded image payloads. A naturally occurring no-XMP HEIC and naturally served WebP remain unverified.
- [ ] Finish an in-app VPN tunnel test using a real configuration. Proxy transfers and configuration UI passed; no usable IKEv2 profile has been provided for Android consent, routing, and restoration checks.
- [ ] **Deferred at the user's request:** Finish Downloads-page checks for very large expanded albums and mixed Instagram carousel details across 15-item pages. Paging, search, and ordinary album rendering passed on the phone.
- [ ] After the requested feature bundle is ready, run the relevant app matrix, publish one consolidated release with its APK and notes, and verify the release download page. Current development changes are local and unreleased.
