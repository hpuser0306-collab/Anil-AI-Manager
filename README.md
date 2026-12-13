# Anil AI Studio PRO

Native Android app (Kotlin), package: `com.anil.aimanager`.

## Current AI workflow (v0.4.0)

1. Select one source video.
2. Read source duration and frame dimensions.
3. Extract five timestamped sample frames and submit them to Gemini vision.
4. Classify as YouTube Shorts when the source is portrait/square and no longer than 180 seconds; otherwise use long-form.
5. Generate an edit plan: suggested in/out points, one short on-screen hook, conservative brightness/contrast/speed values, title, description and tags.
6. Render a single edited MP4 with the app's Media3 Transformer.
7. Review the generated metadata, connect YouTube, choose privacy, then explicitly press Upload.

The manual render controls are hidden from the main workflow. The AI chooses the internal settings.

## Important technical limits

- Gemini sees five sampled still frames, not every frame, and this build does not transcribe or analyze the video's audio. Descriptions must be checked for accuracy.
- This is automated single-clip editing, not yet a full desktop-class multi-track NLE. Multi-scene montage, scene-by-scene pacing, motion tracking, keyframes, animated captions, audio mixing, stabilization, chroma key and advanced color grading are not implemented.
- Shorts classification uses source aspect ratio and the 180-second duration limit. Preserve source framing; no automatic subject-aware reframing is implemented yet.
- YouTube SEO improves relevance and metadata quality but cannot guarantee global rankings, views or virality.
- Upload happens only after the user presses Upload. Privacy defaults to Private; Public must be selected deliberately.
- A Gemini API key and internet connection are required for visual analysis. Gemini usage may be subject to quotas or charges.
- YouTube upload requires Google OAuth setup and the YouTube Data API. API quotas apply.
- CI build success verifies compilation and APK packaging, not real-device QA or actual media output on every phone.

## Build

GitHub Actions builds the debug APK and includes its signing fingerprint. Use the fingerprint from the same build for the Android OAuth client.

## Setup

See [OAUTH_SETUP.md](OAUTH_SETUP.md) for YouTube API/OAuth and Gemini configuration.
