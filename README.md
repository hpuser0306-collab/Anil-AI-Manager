# Anil AI Manager PRO

Native Android app (Kotlin), package: `com.anil.aimanager`.

## Current features

- Video preview with playback and seek controls.
- Single-clip trim, crop presets (original, YouTube 16:9, Shorts 9:16, square), rotation, watermark, and mute-original-audio option.
- Playback speed presets from 0.5× to 2×.
- Brightness and contrast controls.
- Output frame-rate maximum: source, 30 FPS, or 60 FPS.
- Edited MP4 export to the phone's Movies/Anil AI Manager folder.
- 1280×720 thumbnail generation from a video frame.
- Gemini-powered or offline template YouTube title, description, and tags.
- YouTube upload with title, description, tags, privacy setting, and optional custom thumbnail.
- Read-only channel dashboard with channel statistics and the latest five uploads.

## AI SEO

Gemini uses the supplied topic and filename to prepare metadata. It does not yet watch or understand the full video/audio for content-specific editing. Without a Gemini key, local template SEO is available.

## Build

GitHub Actions builds a debug APK and packages its signing fingerprint. Download the latest successful artifact from Actions. Install the APK and use the matching SHA1 fingerprint included in that same artifact for the Android OAuth client.

## Setup

See [OAUTH_SETUP.md](OAUTH_SETUP.md) for Google YouTube API/OAuth and optional Gemini key configuration.

## Current limitations

- This is a single-clip editor foundation, not yet a full multi-track professional timeline.
- Split/merge across clips, transitions, keyframes, animated captions, background-music mixing, chroma key, stabilization, advanced color grading, and AI scene detection/automatic montage are not implemented.
- The channel dashboard is read-only; editing existing video metadata, comments, scheduling, playlists, and deeper analytics are not implemented yet.
- Upload runs inside the app process; force-stopping the app can interrupt it.
- Google API quotas and Gemini usage are not guaranteed to be unlimited or free.
- CI build success verifies compilation and APK packaging, not full on-device QA.
