# Pending changes

Only requested behavior that is still incomplete or unverified belongs here. Test runs and source investigations are recorded in `CHANGELOG.md` and `docs/architecture.md`. Add no new work unless the user asks for it. Leave this file empty when no requested changes remain.

## TikTok

- [ ] Download every playable public video at the largest accessible resolution with video and audio in one MP4, including playlist and rotated views. Post `7699455252495469845` still exposes no usable anonymous public stream; preserve its exact identity rather than saving another post.
- [ ] Download photo Stories at full accessible resolution with the correct Story identity, metadata, and Open photo action. Account-wide video Story downloads have passed on the phone; a live photo Story has not been available for verification.

## Instagram

- [ ] Download the exact currently displayed playable video at the largest accessible resolution with audio, in both feed posts and the full-screen Reels view. Some visible Reels supplied no usable anonymous media; two other opened Reels downloaded and decoded correctly.
- [ ] Download every photo and every ordered photo/video carousel item at the largest accessible resolution. Real photo albums passed. The tested mixed carousel exposed only silent video files, so its video children remain unsaved; some photos have no proven rendition larger than the public one already saved.
- [ ] Download an account's video and photo Stories at full accessible resolution. The collector captured distinct current Story links, but the tested anonymous Story lookups returned no media to save.

## RedNote

- [ ] Complete a download from the image-search full-screen viewer when the visible post has a reachable public page. The button captured a fresh link, but sampled pages returned public 404; the main post's full-screen photo viewer and rotated video player passed.
- [ ] Save all original-size album photos in order and retry only missing files without changing post or photo identity. Fresh album recovery passed; some older records lack a working short share link, and some public renditions are smaller than the source listing.

## Shared app behavior

- [ ] Retain the source publication date and time in new filenames and embedded media metadata. TikTok video and six Story files, RedNote HEIC photos, and Instagram JPEG photos passed phone readback. Mixed-carousel video, live PNG/WebP, and missing-file recovery of an older dated record remain unverified; existing files must not be renamed.
- [ ] Recover failed or timed-out downloads on the same card without duplicating completed files. Automatic recovery after a real mid-transfer connection drop remains unverified on the phone.
- [ ] Embed the clean public source link, available creator, title/caption, hashtags, and publication time in every new supported media file. JPEG and existing-XMP HEIC paths passed on the phone; a naturally occurring no-XMP HEIC and live PNG/WebP sources remain unverified.
- [ ] Allow simultaneous downloads while blocking duplicates by exact file identity, including filename and byte size, and offer Redownload when a recorded file is missing. Two apps overlapped and repeat taps were blocked; three distinct simultaneous transfers and cross-app missing-file controls remain unverified.
- [ ] Finish an in-app VPN tunnel test using a real configuration. Proxy transfers and configuration UI passed; no usable IKEv2 profile has been provided for Android consent, routing, and restoration checks.
- [ ] **Deferred at the user's request:** Finish Downloads-page checks for very large expanded albums and mixed Instagram carousel details across 15-item pages. Paging, search, and ordinary album rendering passed on the phone.
- [ ] After the requested feature bundle is ready, run the relevant app matrix, publish one consolidated release with its APK and notes, and verify the release download page. Current development changes are local and unreleased.
