# Google and AI setup for Anil AI Manager PRO

## YouTube upload setup

1. Create a Google Cloud project and enable **YouTube Data API v3**.
2. Configure the OAuth consent screen. While testing, add the Google account you will use as a test user.
3. Download the latest `anil-ai-manager-debug` artifact from the GitHub Actions build.
4. Extract `build-signing-fingerprint.txt` from that same artifact and copy its **SHA1** value.
5. In Google Cloud, create an **Android OAuth client** with package name `com.anil.aimanager` and the SHA1 fingerprint from step 4.
6. Install the APK from that same artifact. Open it, press **YouTube account Connect**, and approve YouTube upload permission.

Important: the debug signing certificate can change on a later CI build. When installing a newer APK, use the fingerprint bundled with that exact build to update the Android OAuth client if needed. Never share passwords, verification codes, OAuth tokens, or private signing keys.

## Gemini AI SEO setup (optional)

1. Create a Gemini API key in Google AI Studio.
2. Enter it in the app's Gemini API Key field.
3. Press **AUTO PREPARE**. The app discovers a model available to that key and requests a title, description, and tags.
4. Without a key, the app still creates template-based SEO locally.

The API key is used on the phone for the request and is not committed to this repository. Treat it as a secret.

## Implemented app features

- Selects one video using Android's document picker.
- Generates a 1280×720 thumbnail from a video frame and adds topic text.
- Produces AI SEO using Gemini when configured, or offline template SEO.
- Trims a clip to a user-entered start/end time using AndroidX Media3 Transformer.
- Uploads the selected or trimmed video to YouTube with title, description, tags, and privacy setting.
- Attempts to set the generated thumbnail after upload.

## Current limitations

- AI SEO uses the video filename and topic text; it does not analyze the full video/audio.
- Editing currently means trimming only, not automatic montage, transitions, music, captions, or effects.
- Upload runs while the app process is alive. Force-closing the app can interrupt it.
- YouTube may require OAuth consent configuration and can restrict API projects or features.
- Gemini and YouTube API usage are subject to Google quotas and policies; lifetime unlimited free use is not guaranteed.
