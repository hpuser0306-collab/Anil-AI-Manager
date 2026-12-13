# Anil AI Manager PRO

Native Android app (Kotlin), package: `com.anil.aimanager`.

## Implemented in the current build
- Select a video from the phone.
- Create a 1280×720 thumbnail from a video frame with topic text.
- Generate title, description, and tags using Gemini when a user-supplied API key is configured; otherwise generate offline template SEO.
- Trim a video clip with AndroidX Media3 Transformer.
- Connect a Google account with YouTube upload permission.
- Upload the selected or trimmed video with title, description, tags, and privacy setting.
- Attempt to set the generated thumbnail after upload.

## Build and downloads
A GitHub Actions workflow builds a debug APK on each push to `main`. It publishes the APK together with the signing-certificate fingerprint needed to configure the matching Android OAuth client.

## Required account setup
See [OAUTH_SETUP.md](OAUTH_SETUP.md) for YouTube Data API v3 OAuth configuration and optional Gemini API setup.

## Important limits
This is a debug build, not a Play Store release. AI SEO uses the topic and filename, not full video/audio understanding. Video editing currently supports trimming only. Background upload after force-stop is not implemented. Google OAuth setup and any API quotas remain controlled by Google.
