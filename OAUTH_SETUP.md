# Google and AI setup for Anil AI Manager PRO

## YouTube upload setup

1. Create a Google Cloud project.
2. Enable YouTube Data API v3.
3. Configure the OAuth consent screen. Add your Google account as a test user while testing.
4. Create an Android OAuth client using package name: com.anil.aimanager
5. Add the SHA-1 certificate fingerprint for the key that signs the installed app. In Android Studio, run Gradle task signingReport and copy the debug SHA-1 for testing.
6. Install the app signed with that same key, press YouTube account Connect, and approve YouTube upload permission.

The app requests a short-lived access token for an upload. Do not share passwords, verification codes, OAuth tokens, or API keys.

## Gemini AI SEO setup (optional)

1. Create a Gemini API key in Google AI Studio.
2. Enter it in the app's Gemini API Key field.
3. Press AUTO PREPARE. The app discovers a model available to that key and requests a title, description, and tags.
4. Without a key, the app still creates template-based SEO locally.

The API key is used on the phone for the request and is not committed to this repository. Treat it as a secret.

## Current app features

- Selects one video using Android's document picker.
- Generates a 1280x720 thumbnail from a video frame and adds topic text.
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
