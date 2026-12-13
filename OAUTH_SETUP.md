# Google and AI setup for Anil AI Manager PRO

## YouTube setup

1. Create a Google Cloud project and enable **YouTube Data API v3**.
2. Configure the OAuth consent screen. While testing, add the Google account you will use as a test user.
3. Download the latest `anil-ai-manager-debug` artifact from the GitHub Actions build.
4. Extract `build-signing-fingerprint.txt` from that same artifact and copy its **SHA1** value.
5. In Google Cloud, create an **Android OAuth client** with package name `com.anil.aimanager` and the SHA1 fingerprint from step 4.
6. Install the APK from that same artifact. Open it, press **YouTube account Connect**, and approve both YouTube upload and YouTube read-only channel-data permissions.
7. Use **Channel Dashboard + Latest Videos** to load channel statistics and the five latest uploads.

Important: the debug signing certificate can change on a later CI build. When installing a newer APK, use the fingerprint bundled with that exact build to update the Android OAuth client if needed. Never share passwords, verification codes, OAuth tokens, or private signing keys.

## Gemini AI SEO setup (optional)

1. Create a Gemini API key in Google AI Studio.
2. Enter it in the app's Gemini API Key field.
3. Press **AUTO PREPARE**. The app discovers a model available to that key and requests a title, description, and tags.
4. Without a key, the app still creates template-based SEO locally.

The API key is used on the phone for the request and is not committed to this repository. Treat it as a secret.

## Implemented app features

- Selects one video using Android's document picker and previews it with playback/seek controls.
- Generates a 1280×720 thumbnail from a video frame and adds topic text.
- Produces AI SEO using Gemini when configured, or offline template SEO.
- Exports a single clip with trim, crop presets (16:9, 9:16, square), rotation, watermark, original-audio mute, playback-speed change, brightness, contrast, and a 30/60 FPS output maximum.
- Saves the edited MP4 into the phone's Movies/Anil AI Manager folder.
- Uploads the edited or original selected video to YouTube with title, description, tags, and privacy setting.
- Attempts to set the generated thumbnail after upload.
- Loads the authenticated channel's title, subscriber/view/video counts, and latest five uploads.

## Current limitations

- AI SEO uses the video filename and topic text; it does not analyze the full video/audio.
- Editing is currently single-clip. Multi-track editing, split/merge timeline, transitions, keyframes, animated captions, music/voice-over mixing, chroma key, stabilization, and AI scene detection/automatic montage are not implemented yet.
- The channel dashboard is read-only. Editing existing video metadata, comments, scheduling, playlists, and deeper analytics are not yet implemented.
- Upload runs while the app process is alive. Force-closing the app can interrupt it.
- YouTube may require OAuth consent configuration and can restrict API projects or features.
- Gemini and YouTube API usage are subject to Google quotas and policies; lifetime unlimited free use is not guaranteed.
- A successful CI build confirms compilation and APK packaging, not full on-device QA. Test exports and YouTube API permissions on the target phone before relying on them.
