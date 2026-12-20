# Anil AI Studio PRO

Native Android app (Kotlin), package: `com.anil.aimanager`.

## AI workflow (v0.5.4)

1. Select one source video.
2. Upload the complete video to Gemini Files API for visual and available audio understanding.
3. Generate a structured edit plan from a video-capable Gemini 2.5/3 Flash or Pro model.
4. Classify square/portrait clips as Shorts when the AI-selected segment is at most 180 seconds; otherwise use long-form.
5. Generate clip points, optional hook caption, conservative image/speed adjustments, title, description, tags and a thumbnail.
6. Render an edited MP4 with Media3 Transformer.
7. Review metadata, authorize YouTube, select privacy, then explicitly press Upload.

## v0.5.4 interface and diagnostics

- Redesigned the mobile interface into clear source, AI studio, generated details, YouTube publish and live status cards.
- Added a custom adaptive launcher icon built around a large stylized capital A and play mark.
- Added an in-app Google Play Services availability/version check and actionable update dialog for resolvable Play Services errors. OAuth `INTERNAL_ERROR (8)` can still originate inside Google Play Services or account/device state; no app can guarantee a fix from code alone.

## Connection diagnostics

- Includes Gemini API key normalization and a dedicated key test with model discovery and HTTP error details.
- Sends Gemini API keys in request headers rather than URLs.
- Uses Google Play services AuthorizationClient 22.0.0 for YouTube OAuth scopes and checks granted permissions.
- Verifies an authenticated YouTube channel after permission is granted.
- Includes channel dashboard/latest uploads and reviewed upload controls.
- See [OAUTH_SETUP.md](OAUTH_SETUP.md) for Google Cloud configuration and troubleshooting.

## Important limits

- Gemini video analysis depends on model availability, video format/size, quotas and network conditions.
- The Timeline Editor supports ordered video clips, trim/split/duplicate/reorder, whole-sequence preview and seek, multiple audio-only export sequences with per-track gain, PCM waveform previews for supported audio formats, static captions/watermarks, imported timed SRT subtitles, fade-through-black transitions at clip boundaries, basic color/effect controls and MP4 export. It remains an incremental mobile editor, not a complete desktop-class NLE.
- Audio waveform decoding is limited to the first two minutes per selected track and depends on the device codec. Music tracks are mixed during export; they are not yet audible in the timeline preview.
- Trim values are stored in milliseconds. This is finer than whole-second trimming but is not guaranteed frame-accurate on every source frame rate.
- Export progress and cancel controls are available, but background rendering that survives process death, queue/recovery, keyframe animation, motion tracking, smart subject reframing, beat detection, automatic dialogue ducking, stabilization, chroma key and advanced masks remain incomplete.
- Shorts selection preserves source framing; subject-aware reframing is not implemented.
- Search ranking, views and virality cannot be guaranteed by metadata.
- YouTube upload only occurs after the user presses Upload. Privacy defaults to Private.
- CI build success verifies compilation and APK packaging, not real-device QA.
- The visible creator workflow exports the finished MP4 for manual publishing; it does not promise upload automation or search-ranking results.

## Build

GitHub Actions builds a debug APK and includes its signing fingerprint. The workflow caches the debug keystore so the signing identity remains stable across later builds.

## Setup

See [OAUTH_SETUP.md](OAUTH_SETUP.md) for API keys, Google Cloud and YouTube OAuth setup.


## v0.7.1 — API availability and authorization resilience

- Gemini model discovery returns all currently listed supported Flash models in this fallback order: Gemini 3.5 Flash-Lite, Gemini 3.6 Flash, then Gemini 3.8 Flash.
- Gemini image-capability testing and full-video analysis share one retry/fallback service.
- Transient Gemini HTTP 408/429/500/502/503/504 and network I/O errors receive exponential-backoff retries, then the next available model is tried.
- Full-video generation timeout is 120 seconds.
- HTTP 503 and 429 now show concise guidance instead of raw JSON.
- YouTube authorization retries Google Play Services Error 7/8 up to three times with increasing delays. Error 8 is distinguished from OAuth SHA-1 mismatch (Error 10).
- External Google service availability cannot be guaranteed by app code.


## v0.8.0 — Timeline editor foundation

- Added a separate Timeline Editor screen for importing multiple videos at once.
- Added per-clip preview, trim-in/trim-out, move up/down and remove controls.
- Added project-wide aspect ratio presets, rotation, speed, brightness, contrast, caption and watermark controls.
- Added sequential multi-clip composition and MP4 export using Media3 Transformer.
- Added an in-app installed APK SHA-1 diagnostic to the Google OAuth Error 10 message.
- Incremented Android versionCode to 14 and versionName to 0.8.0.
- This is not yet an independent multi-layer editor; music beds, independent audio/video tracks, keyframes and advanced effects remain future work.


## v0.9.0 — AI Editing Master milestone

- Gemini video analysis now returns an explicit Shorts/long-form classification.
- Shorts classification is accepted only for vertical or square source footage up to 180 seconds; landscape footage remains long-form to avoid destructive auto-cropping.
- Gemini selects a representative thumbnail timestamp from within the chosen edit segment; the thumbnail is extracted from that moment rather than always using the first second.
- The AI edit report displays the selected thumbnail timestamp and clarifies that export preserves source resolution instead of falsely advertising upscaled footage as true 4K.
- Generated descriptions surface extracted hashtags separately from YouTube search tags.

This is an incremental editor milestone, not a claim that advanced multi-track compositing, motion tracking, beat-sync, or true AI scene-by-scene montage editing is already complete.


## v0.10.0 — Background music track

- Added a dedicated background-music audio track to the Pro Timeline Editor.
- Users can select an audio file, remove it, and set its mix level from 10% to 100%.
- Original clip audio remains enabled; background music is mixed as a separate audio-only sequence and loops to the end of the edited video.
- Export remains MP4 through Media3 Transformer. Device codec/source limits still apply.
- Incremented Android versionCode to 17 and versionName to 0.10.0.



## v0.11.0 — Motion graphics and edit finishing controls

- Added a configurable animated title intro graphic with fade and zoom timing, title/subtitle, and accent color choices.
- Added caption position, size, and color controls; watermark is rendered separately in the upper-right corner.
- Added optional opening fade-from-black and ending fade-to-black at selectable durations.
- Added original-video-audio gain control while retaining the separate looping background-music track and its independent level.
- These are clip-level finishing tools; this release does not claim cross-dissolve transitions, motion tracking, beat-sync, or a full desktop NLE feature set.
- Incremented Android versionCode to 18 and versionName to 0.11.0.



## v0.12.0 — AI highlight montage and timed subtitles

- Gemini now selects multiple useful source ranges in chronological order, and the app assembles them into one MP4 highlight montage.
- The edit report lists the selected ranges and total retained duration; invalid or missing cut suggestions fall back to one continuous range.
- Gemini may generate timestamped subtitles from audible speech. Captions are mapped to each selected montage cut; unclear or absent speech is not fabricated.
- Export reports source-resolution intent with device codec fallback disclosed; no artificial 4K upscaling is claimed.
- Includes the earlier v0.10.0 looping background-music track and v0.11.0 animated intro/end card, fade, caption styling, audio mix and HSL color presets.
- Incremented Android versionCode to 19 and versionName to 0.12.0.



## v0.13.0 — Scene-aware per-clip editing

- Gemini is instructed to evaluate each selected clip independently and return a reasoned edit decision.
- Per-clip effect choices are applied during MP4 export: restrained punch-in, saturation/color treatments, brightness/contrast adjustments, and selected slow-motion/speed-up.
- Neutral clips remain unprocessed; effect decisions and their reasons are listed in the edit report.
- AI prompt explicitly prioritizes removing dead air, repeated takes, failed attempts and irrelevant footage while preserving sentence/context continuity.
- Incremented Android versionCode to 20 and versionName to 0.13.0.


## v0.14.0 — Creator/client edition

- Removed the YouTube Studio, account connection, channel dashboard and upload controls from the visible app interface. The app is now focused on local video editing and exporting; users publish files themselves on their chosen platform.
- Replaced YouTube-specific home-screen SEO wording with platform-neutral smart metadata wording.
- Updated the AI metadata role to generate accurate, platform-neutral video metadata.
- Incremented Android versionCode to 21 and versionName to 0.14.0.

## Product-readiness notes

This build is a creator/client editing app foundation, not yet a finished Play Store commercial release. Before public distribution, complete a privacy policy and data-safety review, secure API-key storage or a properly authenticated backend, crash/ANR and device testing, accessibility checks, and Play Console policy/target-API compliance. Never ship a shared developer Gemini key inside a public APK. Each client must use a protected per-user credential flow or a server-side metered service.


## v0.15.0 — Encrypted user credentials

- Gemini API credentials are encrypted at rest with AES-GCM using a non-exportable Android Keystore key.
- Existing legacy plaintext preference values are migrated on first read and removed from preferences after migration.
- This does not replace a server-side proxy for a future public commercial service; users still supply their own API credential.
- Incremented Android versionCode to 22 and versionName to 0.15.0.


## v0.15.0 implementation increment

- Replaced plaintext Gemini preference writes with AES-GCM encryption backed by a non-exportable Android Keystore AES key. Existing stored plaintext key values are migrated the first time they are read.
- Added a visible stage dashboard and timestamped activity log driven by actual import, analysis, decision, render, validation and Gallery-save callbacks. The displayed completion percentage is based on completed stages, not a timer.
- Validates an exported MP4 by reopening it and checking its duration and video dimensions before the Gallery-save stage is marked complete.
- Added a real source-frame thumbnail strip for imported timeline clips; tapping a thumbnail previews that clip.
- This is still an incremental product foundation. It does not yet implement Room project persistence, a true independent multi-track compositor, a frame-accurate scrubber, WorkManager-based recovery, beat detection/synchronization, AI-selected music, dialogue ducking, stabilization, chroma key or subject-aware background removal. Device testing on the Motorola G85 remains necessary.


## v0.16.0 — Local project library and recovery foundation

- Added a local SQLite project store for project metadata and ordered clip edit ranges. Source media remains in its original location; the app stores URI references and edit metadata.
- Timeline snapshots are saved when the clip list changes and restored when the same project is reopened, provided Android's persisted URI permission is still available.
- Added a dashboard project library with New Project and recent-project reopening.
- Removed the YouTube connection, channel dashboard and publishing controls from the visible creator/client editor dashboard.
- Added Robolectric unit tests for project save/restore and replacement of clip snapshots. CI now runs testDebugUnitTest before APK packaging.
- Version: versionCode 23 / versionName 0.16.0.
- Remaining commercial-grade work: robust project backup/export, multi-track compositing and waveform rendering, frame-accurate playback/scrubbing, WorkManager-backed render recovery, actual audio beat detection/ducking, licensed music asset management, expanded effects, accessibility and real-device QA. This version is not yet a Play Store-ready commercial release.

## v0.17.0 — Timeline workflow expansion

- Added full sequential timeline playback through the Media3 player, so users can review the assembled clip order rather than previewing only one clip at a time.
- Added multiple independent audio-only sequences to the export composition. Each selected music/audio track has its own gain selection and is looped to the edited video duration; original clip audio remains controlled separately.
- Persists editor settings, title/caption/watermark text, audio source URIs and per-track gain selections per project.
- Added SQLite schema migration so split/duplicated clips may reference the same source URI at different timeline positions.
- Added a regression test for repeated source URIs in one project.
- The new full-timeline preview currently previews the video playlist and source clip audio; separate music tracks are mixed during export, not live-previewed yet.
- This release still does not implement waveform extraction, drag-and-drop track editing, keyframe animation, motion tracking, subject-aware reframing, beat detection, stabilization, chroma key or persistent background export jobs. Those require further implementation and device QA.
- Incremented Android versionCode to 24 and versionName to 0.17.0.

## v0.18.0 — Multi-track audio and professional timeline controls

- Added an audio-only PCM waveform analyzer using Android media decoding, with a waveform view for each selected audio track. Analysis runs on a background executor and is capped at two minutes per track.
- Added multiple independent audio-only Media3 sequences, individual gain controls, per-project audio source persistence and export-time looping.
- Normalizes audio processing to 16-bit PCM stereo before composition to improve compatibility across mixed audio sources.
- Added a full ordered video playlist preview with a timeline playhead, position/time display and cross-clip seeking.
- Added drag-and-drop clip reordering and millisecond/timecode trim input.
- Added export progress polling and an export-cancel control.
- Added local settings recovery for aspect, transform, speed, color, captions, intro/outro text, watermark and audio tracks.
- Fixed repeated source URI persistence for split/duplicated clips and added a legacy SQLite schema migration test.
- Added timecode parsing tests and retained the project persistence regression tests.
- Build CI runs unit tests, packages the debug APK and verifies the APK output.
- Version: versionCode 25 / versionName 0.18.0.
- Remaining major work: persistent background/foreground export jobs and recovery, audio-track live preview, full independent video/overlay/text tracks, keyframes, transitions, speech/audio ducking, beat detection, subject tracking/reframing, stabilization, chroma key/masks, render profile controls, accessibility and Motorola G85 real-device performance/thermal testing. This is not yet a Play Store-ready production release.

## v0.19.0 — Timed subtitles and clip-boundary fades

- Import standard SRT subtitle files through the timeline editor.
- Parse and validate subtitle timestamps, sort cues by start time, preserve multi-line captions and bound cue count/file size.
- Persist subtitle cues in each project and render cues at their timeline positions, including when a cue crosses a source-clip boundary.
- Add unit tests for comma/dot millisecond formats, ordering, malformed blocks, and resource limits.
- Fade-through-black is now applied at every adjacent clip boundary as well as the start/end of the full timeline.
- Version: versionCode 26 / versionName 0.19.0.
- Still incomplete: background export that survives process death, real-time audio-track preview, separate independently editable overlay/text/video tracks, per-clip keyframes/speed/volume, motion tracking, smart reframing, beat detection, automatic dialogue ducking, stabilization, chroma key/masks, render-profile controls, accessibility and physical Motorola G85 performance/thermal QA.
