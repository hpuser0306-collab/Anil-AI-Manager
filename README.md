# Anil AI Manager PRO

Native Android app (Kotlin), package: `com.anil.aimanager`.

## Video editing controls in this build
- Trim a selected clip by start/end time.
- Crop presets: original, YouTube 16:9, Shorts 9:16, square 1:1.
- Rotate: 0°, 90°, 180°, 270°.
- Add a channel-name watermark overlay.
- Keep or remove the original audio.
- Export edited MP4 through AndroidX Media3 Transformer.
- Select a video, generate a thumbnail, prepare SEO, and upload to YouTube after Google OAuth setup.

## AI SEO
- Gemini API key: generates title, description, and tags from the supplied topic and filename.
- Without a key: local template SEO is generated.
- The app does not yet watch or understand the entire video/audio for content-specific editing.

## Build
GitHub Actions builds a debug APK and packages its signing fingerprint. Download the latest successful artifact from Actions.

## Setup
See [OAUTH_SETUP.md](OAUTH_SETUP.md) for Google YouTube API/OAuth and optional Gemini key configuration.

## Current limitations
- This is a beginner-friendly editor foundation, not a full desktop-class timeline editor.
- Split/multi-clip timeline, transitions, keyframes, animated captions, background-music mixing, advanced color grading, and AI scene detection are not implemented yet.
- Export runs inside the app process; force-stopping the app can interrupt it.
- Google API quotas and Gemini usage are not guaranteed to be unlimited or free.
