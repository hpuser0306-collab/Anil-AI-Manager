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
4. Under Google Auth Platform → Clients, create an **Android OAuth client**:
   - Package name: `com.anil.aimanager`
   - SHA-1: use the SHA1 from `build-signing-fingerprint.txt` inside the exact APK artifact you install.
5. Install the APK from that same artifact.
6. In the app, press **YouTube account Connect**. Choose the Google account that owns the channel and approve both requested YouTube scopes. The app then calls the authenticated channel endpoint to verify the connection. If you dismiss the consent window or deny either permission, the app will remain disconnected and show the Google result code.

This build uses Google Play services AuthorizationClient rather than the deprecated GoogleSignIn / GoogleAuthUtil account-token flow. The Android OAuth client must match the installed APK's package and SHA-1. If the app returns no authorization result, retry and complete the Google consent screen rather than closing it.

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


## Current v0.5.3 connection checks

- Gemini key input removes surrounding quotes, a pasted `GEMINI_API_KEY=` / `API_KEY=` prefix, and whitespace before testing.
- Gemini requests pass the key in the `x-goog-api-key` request header, not in the URL.
- If Google returns HTTP 400 with `API_KEY_INVALID`, the supplied key is not valid for the Gemini API. The app cannot generate or repair a Google key. Replace it with a valid key from the eligible Google AI Studio project that owns the enabled Gemini API. Never share the key in chat or screenshots.
- A YouTube authorization result reports the Google result/status code and checks whether both YouTube scopes were granted.
- For HTTP 403 from YouTube, check that YouTube Data API v3 is enabled for the same Google Cloud project and that the account is listed as an OAuth test user while the consent screen is in Testing mode.


## Version 0.6.0 quick setup

### Create a fresh Gemini API key

1. Open https://aistudio.google.com/apikey in Chrome.
2. Sign in to the Google account you want to use.
3. Select **Create API key** and choose a Google Cloud project where the Gemini API is available.
4. Copy the new key. Do not share it in chat, screenshots, or public repositories.
5. In Anil AI Studio, paste it into the Gemini API Key field and press **Gemini Key Save & Test**.
6. Wait for the app to confirm a video-capable Gemini Flash model. The app stores the tested key in its private app storage on this phone. If you uninstall the app or clear its app data, enter the key again.

If the test says API_KEY_INVALID, create a new key in AI Studio and check that the key is not restricted from the Generative Language API. If the model list has no supported video model, the selected project/account does not currently expose one or its quota/access is unavailable.

### Use the simplified editor

1. Save and test the Gemini key once.
2. Press **ভিডিও দিন — AUTO EDIT START** and choose one video.
3. The app automatically uploads the source to Gemini for analysis, chooses a Long-form/Shorts edit plan, creates metadata, renders an MP4, and saves the export to the phone's Movies/Anil AI Manager folder.
4. Connect YouTube separately using the Google / YouTube Connect button.
5. After the edit finishes, press the single **EDITED VIDEO • YOUTUBE-এ UPLOAD** button to publish. Upload privacy is fixed to **Private** in this build. Review it in YouTube Studio before making it public.

### YouTube connection: required Google Cloud setup

The app cannot create or repair the OAuth client inside your Google Cloud project. Complete these steps once:

1. Open https://console.cloud.google.com/ and select the project you will use for this app.
2. APIs & Services → Library → enable **YouTube Data API v3**.
3. Google Auth Platform → Branding: configure the app name and support email.
4. Google Auth Platform → Audience: while testing, choose External and add the exact Google account you will connect as a **Test user**. Complete any required consent-screen fields.
5. Google Auth Platform → Clients → Create client → **Android**.
6. Package name must be exactly `com.anil.aimanager`.
7. SHA-1 must be copied from `build-signing-fingerprint.txt` inside the exact APK artifact you install. Do not use the SHA-1 from a different build or an older APK.
8. Save the Android OAuth client. Downloading a client secret is not required for this Android client.
9. Install the APK from that same GitHub Actions artifact, open the app, and press **Google / YouTube Connect**. Select the channel-owning Google account and allow the requested YouTube permissions.
10. Wait until the app says **YouTube: Connected**. Then use Channel Dashboard to verify it can read your channel.

### Common YouTube errors

- **Error 10 / DEVELOPER_ERROR:** package name or SHA-1 mismatch. Recheck the exact installed APK fingerprint.
- **Error 8 / INTERNAL_ERROR:** Google Play services returned an internal error. Update Google Play services and Play Store, check Google account sync, restart the phone, and retry. If it persists, collect the exact result code and device Play services version; app code alone cannot guarantee a fix.
- **HTTP 403 / accessNotConfigured:** enable YouTube Data API v3 in the same Cloud project used by the OAuth client.
- **Access blocked / app in testing:** add the connecting Google account to the OAuth test users.
- **HTTP 401:** reconnect to refresh the access token.
- **Upload rejected:** check channel status, API quota, video restrictions, and the exact YouTube API response.

No app can promise zero errors across every phone, Google account, API quota, video codec, and network. This build must still be tested on the actual phone and with the user's own Google Cloud OAuth configuration.


## v0.7.1 troubleshooting

- Gemini tries current supported Flash models in this order: Gemini 3.5 Flash-Lite, Gemini 3.6 Flash, then Gemini 3.8 Flash.
- Gemini HTTP 503 means temporary service overload. The app retries with exponential backoff, then tries the next available model.
- HTTP 429 can indicate a project quota/rate limit; check the Google AI Studio Usage and Limits page for the selected Cloud project.
- Google Play Services Error 8 is an internal service error. The app retries three times. It is not the same as Error 10 / DEVELOPER_ERROR, which points to Android OAuth configuration (package name/SHA-1).
