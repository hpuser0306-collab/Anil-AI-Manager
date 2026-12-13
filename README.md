# Anil AI Studio PRO

Native Android app (Kotlin), package: `com.anil.aimanager`.

## AI workflow (v0.5.0)

1. Select one source video.
2. Read source duration and dimensions on-device.
3. Upload the complete video to Gemini Files API for visual and audio understanding.
4. Wait for Gemini file processing, then request a structured edit plan from a video-capable Gemini 2.5/3 Flash model.
5. Classify as YouTube Shorts when the source is square/vertical and no longer than 180 seconds; otherwise classify as long-form.
6. Generate one continuous clip range, caption hook, conservative brightness/contrast/speed values, title, description and tags based on the complete video.
7. Render one edited MP4 with Media3 Transformer.
8. Review generated metadata, connect YouTube, choose privacy, then explicitly press Upload.
9. Delete the uploaded Gemini file after analysis (best-effort cleanup).

## Important technical limits

- This version sends the selected source video to Google's Gemini Files API. It processes available video and audio, subject to the selected model's supported limits, internet quality and API quotas.
- The app attempts to delete the Gemini cloud file after analysis. If a network or API error prevents deletion, Google also applies its Files API expiry policy.
- This is automated single-clip editing, not yet a full desktop-class multi-track NLE. Multi-scene montage, scene-by-scene pacing, motion tracking, keyframes, timed animated captions, background-music mixing, stabilization, chroma key and advanced color grading are not implemented.
- Shorts detection is based on square/vertical aspect ratio and the 180-second limit. The editor preserves the source framing; subject-aware reframing is not implemented yet.
- YouTube SEO is based on video content and viewer relevance. No app can guarantee global search ranking, virality, views or subscribers.
- Upload happens only after the user presses Upload. Privacy defaults to Private; Public must be selected deliberately.
- A Gemini API key and internet connection are required for full video analysis. Gemini usage may be subject to quotas or charges.
- YouTube upload requires Google OAuth setup and the YouTube Data API. API quotas apply.
- CI build success verifies compilation and APK packaging, not real-device QA or actual media output on every phone.

## Build

GitHub Actions builds the debug APK and includes its signing fingerprint. Use the fingerprint from the same build for the Android OAuth client.

## Setup

See [OAUTH_SETUP.md](OAUTH_SETUP.md) for YouTube API/OAuth and Gemini configuration.
