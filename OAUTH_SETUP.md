# Google and AI setup for Anil AI Studio PRO

## Gemini API key

1. Open Google AI Studio and create an API key in a Google Cloud project you control.
2. Confirm the Generative Language API is enabled for that project and the key is not blocked by API restrictions.
3. Open Anil AI Studio PRO and paste the key into the Gemini API Key field.
4. Press **Gemini API Key পরীক্ষা করুন**. A successful result displays a video-capable Gemini model name.
5. After the test succeeds, select a video and press **AI AUTO EDIT**.

The app does not include a shared API key. Never send your key, Google password or verification code to anyone. Do not paste the API key into chat or screenshots. Google API quotas, model availability and billing/usage limits apply.

## YouTube connection

1. In Google Cloud Console, select the same project you will use for the app.
2. Enable **YouTube Data API v3**.
3. Configure the OAuth consent screen / Google Auth Platform audience. During development, use Testing mode and add the Google account you will connect as a test user.
4. Under Credentials, create an **Android OAuth client**:
   - Package name: `com.anil.aimanager`
   - SHA-1: use the SHA1 from `build-signing-fingerprint.txt` inside the exact APK artifact you install.
5. Install the APK from that same artifact.
6. In the app, press **YouTube account Connect** and approve YouTube upload and read-only channel permissions. The app then calls the authenticated channel endpoint to verify the connection.

This build uses Google Play services AuthorizationClient rather than the deprecated GoogleSignIn / GoogleAuthUtil account-token flow. No Web OAuth client ID is required for this on-device authorization flow; a Web client is only needed for a separate backend/server authorization-code design.

## Troubleshooting

- **Google authorization error 10 / DEVELOPER_ERROR:** the Android OAuth client's package name or SHA-1 does not exactly match the installed APK.
- **YouTube API HTTP 403 / accessNotConfigured:** YouTube Data API v3 is not enabled in the selected Google Cloud project, or the request is using a different project.
- **Access blocked / app in testing:** add the connecting Google account to the OAuth consent screen's test users.
- **YouTube API HTTP 401:** press Connect again to obtain a fresh access token.
- **Gemini API HTTP 400/403:** inspect the exact message shown by the app; check that the API key is valid, the Generative Language API is enabled, and the key's API restrictions permit it.
- **Gemini API HTTP 429:** the project has reached a quota or rate limit; check Google AI Studio / Cloud quota for that project.
- **No video-capable model listed:** the key's project does not currently expose a supported Gemini 2.5/3 Flash or Pro model.

## Signing and app updates

The GitHub Actions workflow now caches its debug keystore so later debug builds keep the same signing identity. The first build created after this change establishes that stable identity. Use the SHA-1 bundled in that build for the Android OAuth client. Install future APK updates from the same workflow; do not delete the cached signing key.

The older v0.5.1 APK was signed using a previous ephemeral CI key. To move to v0.5.2, uninstall v0.5.1 first, install v0.5.2, then use v0.5.2's bundled SHA-1. After this stable-key setup, subsequent builds should install as updates without changing the OAuth fingerprint.

## Implemented app features

- Full-video Gemini File API upload for scene and available audio understanding.
- Structured AI edit plan, Shorts/Long classification, single-clip render and metadata.
- Explicit Gemini key test, with Google API error details displayed.
- YouTube authorization through Google Play services AuthorizationClient.
- Authenticated channel verification, dashboard/latest uploads, and reviewed upload with privacy defaults to Private.

## Current limitations

- AI video analysis and suggested edit plan depend on the selected Gemini model, supported input formats, quotas and internet connection.
- This is automated single-clip editing, not yet a full desktop-class multi-track NLE. Multi-scene montage, beat-sync, motion tracking, keyframes, timed animated captions, background-music mixing, stabilization, chroma key and advanced grading are not implemented.
- YouTube SEO improves relevance and metadata quality but cannot guarantee search rankings, views or virality.
- Upload happens only after the user presses Upload. Privacy defaults to Private.
- CI build success verifies compilation and APK packaging, not full on-device QA.
