package com.anil.aimanager

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Environment
import android.provider.MediaStore
import android.text.InputType
import android.text.SpannableString
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.MediaItem
import androidx.media3.common.OverlaySettings
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.Scope
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {

    companion object {
        private const val YOUTUBE_SCOPE = "https://www.googleapis.com/auth/youtube.upload"
        private const val YOUTUBE_READ_SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
    }

    private val worker = Executors.newSingleThreadExecutor()
    private var selectedVideo: Uri? = null
    private var trimmedVideo: File? = null
    private var thumbnailFile: File? = null
    private var youtubeAccessToken: String? = null
    private var exportedVideoUri: Uri? = null
    private var previewPlayer: ExoPlayer? = null

    private lateinit var previewPlayerView: PlayerView
    private lateinit var selectedText: TextView
    private lateinit var statusText: TextView
    private lateinit var workflowProgress: ProgressBar
    private lateinit var workflowProgressText: TextView
    private lateinit var workflowStepsText: TextView
    private lateinit var workflowLogText: TextView
    private lateinit var thumbnailPreview: ImageView
    private lateinit var topicInput: EditText
    private lateinit var geminiKeyInput: EditText
    private lateinit var titleInput: EditText
    private lateinit var descriptionInput: EditText
    private lateinit var tagsInput: EditText
    private lateinit var trimStartInput: EditText
    private lateinit var trimEndInput: EditText
    private lateinit var watermarkInput: EditText
    private lateinit var captionInput: EditText
    private lateinit var captionPositionSpinner: Spinner
    private lateinit var rotateSpinner: Spinner
    private lateinit var cropSpinner: Spinner
    private lateinit var muteSpinner: Spinner
    private lateinit var speedSpinner: Spinner
    private lateinit var brightnessSpinner: Spinner
    private lateinit var contrastSpinner: Spinner
    private lateinit var frameRateSpinner: Spinner
    private lateinit var privacySpinner: Spinner
    private lateinit var youtubeAccountText: TextView
    private lateinit var channelDashboardText: TextView
    private lateinit var autoEditButton: Button
    private lateinit var uploadButton: Button
    private lateinit var workflowSummary: TextView
    private lateinit var generatedTitleText: TextView
    private lateinit var generatedDescriptionText: TextView
    private lateinit var metadataPanel: LinearLayout
    private var isShortsOutput: Boolean = false
    private var cloudConsentGrantedForCurrentSource: Boolean = false

    private val workflowLabels = listOf(
        "ভিডিও import", "Media inspection", "AI scene analysis", "Speech/audio analysis",
        "Highlight selection", "Editing decisions", "Timeline construction",
        "Video effects + montage render", "Source audio handling", "Subtitle rendering",
        "Output validation", "Gallery save"
    )
    private val workflowStates = MutableList(workflowLabels.size) { "WAITING" }
    private val workflowLog = mutableListOf<String>()

    private fun resetWorkflow() {
        runOnUiThread {
            workflowStates.indices.forEach { workflowStates[it] = "WAITING" }
            workflowLog.clear()
            appendWorkflowLog("AI edit workflow started")
            refreshWorkflowPanel()
        }
    }

    private fun setWorkflowStage(index: Int, state: String, detail: String) {
        runOnUiThread {
            if (index !in workflowStates.indices) return@runOnUiThread
            workflowStates[index] = state
            appendWorkflowLog(workflowLabels[index] + ": " + detail)
            refreshWorkflowPanel()
        }
    }

    private fun failRunningWorkflow(detail: String) {
        runOnUiThread {
            workflowStates.indices.filter { workflowStates[it] == "RUNNING" }
                .forEach { workflowStates[it] = "FAILED" }
            appendWorkflowLog("Failed: " + detail)
            refreshWorkflowPanel()
        }
    }

    private fun appendWorkflowLog(message: String) {
        if (!::workflowLogText.isInitialized) return
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        workflowLog.add("$stamp  $message")
        while (workflowLog.size > 12) workflowLog.removeAt(0)
        workflowLogText.text = workflowLog.joinToString("\n")
    }

    private fun refreshWorkflowPanel() {
        if (!::workflowStepsText.isInitialized || !::workflowProgress.isInitialized) return
        val activeStages = workflowStates.filter { it != "SKIPPED" }
        val completed = workflowStates.count { it == "DONE" }
        val percent = if (activeStages.isEmpty()) 0 else completed * 100 / activeStages.size
        workflowProgress.progress = percent
        workflowProgressText.text = "$percent%  •  $completed/" + activeStages.size + "টি ধাপ সম্পন্ন"
        workflowStepsText.text = workflowStates.mapIndexed { index, state ->
            val marker = when (state) {
                "RUNNING" -> "◉ চলছে"
                "DONE" -> "✓ সম্পন্ন"
                "SKIPPED" -> "— প্রযোজ্য নয়"
                "FAILED" -> "✕ ব্যর্থ"
                else -> "○ অপেক্ষায়"
            }
            (index + 1).toString() + ". " + workflowLabels[index] + "  " + marker
        }.joinToString("\n")
        workflowLogText.text = workflowLog.joinToString("\n")
    }

    private val videoPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            if (!cloudConsentGrantedForCurrentSource) {
                status("Cloud AI consent না থাকায় ভিডিও upload করা হয়নি।")
                return@registerForActivityResult
            }
            selectedVideo = uri
            resetWorkflow()
            setWorkflowStage(0, "DONE", "Source video selected and read permission granted")
            setWorkflowStage(1, "RUNNING", "Reading media duration and dimensions")
            aiEditSegments = emptyList()
            aiCaptionCues = emptyList()
            aiClipEdits = emptyList()
            trimmedVideo = null
            exportedVideoUri = null
            isShortsOutput = false
            if (::uploadButton.isInitialized) uploadButton.visibility = View.GONE
            if (::metadataPanel.isInitialized) metadataPanel.visibility = View.GONE
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
            selectedText.text = "নির্বাচিত: ${displayName(uri)}"
            setupVideoPreview(uri)
            status("ভিডিও পাওয়া গেছে। AI নিজে analysis ও edit শুরু করছে...")
            runAiAutoEdit()
        }
    }

    private val youtubeAuthorizationLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val returnedIntent = result.data
        if (returnedIntent == null) {
            status(
                "Google permission window থেকে কোনো result আসেনি (resultCode=${result.resultCode}). " +
                    "Google Play Services, internet ও OAuth client-এর package/SHA1 পরীক্ষা করে Connect আবার চাপুন।"
            )
        } else {
            try {
                val authResult = Identity.getAuthorizationClient(this)
                    .getAuthorizationResultFromIntent(returnedIntent)
                val token = authResult.accessToken
                val granted = authResult.grantedScopes.orEmpty()
                val missing = listOf(YOUTUBE_SCOPE, YOUTUBE_READ_SCOPE).filterNot { granted.contains(it) }
                if (token.isNullOrBlank()) {
                    status("Google token দেয়নি (resultCode=${result.resultCode})। Permission সম্পূর্ণ অনুমোদন হয়নি।")
                } else if (missing.isNotEmpty()) {
                    youtubeAccessToken = null
                    status("YouTube-এর প্রয়োজনীয় permission পাওয়া যায়নি: ${missing.joinToString()}। Connect আবার করে সব permission Allow করুন।")
                } else {
                    youtubeAccessToken = token
                    verifyYouTubeConnection(token)
                }
            } catch (e: ApiException) {
                youtubeAccessToken = null
                status("Google authorization error ${e.statusCode}: ${googleAuthError(e)}")
            } catch (e: Exception) {
                youtubeAccessToken = null
                status("YouTube permission result error (resultCode=${result.resultCode}): ${e.message ?: "আবার চেষ্টা করুন"}")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    private fun buildScreen() {
        window.statusBarColor = Color.rgb(7, 12, 24)
        window.navigationBarColor = Color.rgb(7, 12, 24)

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 28)
            setBackgroundColor(Color.rgb(7, 12, 24))
        }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            setPadding(0, 0, 0, 12)
            addView(page)
        }

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(2, 8, 2, 18)
        }
        val mark = TextView(this).apply {
            text = "A"
            textSize = 42f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD))
            background = rounded(Color.rgb(17, 105, 220), 20)
            elevation = 7f
            layoutParams = LinearLayout.LayoutParams(70, 70).apply { rightMargin = 14 }
        }
        hero.addView(mark)
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(label("ANIL AI STUDIO", 23f, Color.WHITE, true))
        brand.addView(label("AI VIDEO EDITOR  •  CREATOR WORKSPACE", 10f, Color.rgb(105, 190, 255), true))
        hero.addView(brand)
        page.addView(hero)

        val intro = sectionCard("AI VIDEO WORKSPACE", "একটি ভিডিও দিন — AI বাকি কাজ করবে")
        intro.addView(label(
            "Smart scene analysis  •  Auto cut  •  Visual balance  •  SEO  •  MP4 export",
            12f, Color.rgb(190, 205, 226)
        ))
        val capabilityRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        capabilityRow1.addView(featureChip("SMART CUT"))
        capabilityRow1.addView(featureChip("COLOR"))
        capabilityRow1.addView(featureChip("HOOK CAPTION"))
        intro.addView(capabilityRow1)
        val capabilityRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        capabilityRow2.addView(featureChip("THUMBNAIL"))
        capabilityRow2.addView(featureChip("SMART METADATA"))
        capabilityRow2.addView(featureChip("MP4 EXPORT"))
        intro.addView(capabilityRow2)
        page.addView(intro)

        val aiCard = sectionCard("01  AI ENGINE", "Gemini key একবার save ও test করুন")
        geminiKeyInput = edit("Gemini API Key")
        geminiKeyInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val savedKey = runCatching { SecureApiKeyStore.read(this) }.getOrDefault("")
        if (savedKey.isNotBlank()) geminiKeyInput.setText(savedKey)
        aiCard.addView(geminiKeyInput)
        aiCard.addView(button("SAVE & TEST AI ENGINE", Color.rgb(48, 91, 143)) {
            testGeminiApiKey()
        })
        page.addView(aiCard)

        val sourceCard = sectionCard("02  NEW EDIT PROJECT", "ভিডিও নির্বাচন করলেই AI analysis ও edit শুরু হবে")
        sourceCard.addView(button("＋  IMPORT VIDEO  •  START AI EDIT", Color.rgb(0, 155, 119)) {
            val key = normalizeGeminiApiKey(geminiKeyInput.text.toString()).ifBlank {
                runCatching { SecureApiKeyStore.read(this) }.getOrDefault("")
            }
            if (key.isBlank()) {
                status("আগে AI Engine-এ Gemini Key save ও test করুন।")
            } else {
                requestCloudAnalysisConsent()
            }
        })
        selectedText = label("No video selected", 13f, Color.rgb(197, 212, 233))
        sourceCard.addView(selectedText)
        previewPlayerView = PlayerView(this).apply {
            useController = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 190
            ).apply { topMargin = 10; bottomMargin = 4 }
            setBackgroundColor(Color.BLACK)
        }
        sourceCard.addView(previewPlayerView)
        page.addView(sourceCard)

        page.addView(button("OPEN PRO TIMELINE EDITOR  •  MULTI-CLIP", Color.rgb(34, 103, 133)) {
            startActivity(Intent(this, TimelineEditorActivity::class.java))
        })

        topicInput = edit("").apply { visibility = View.GONE }
        titleInput = edit("").apply { visibility = View.GONE }
        descriptionInput = edit("", multiline = true).apply { visibility = View.GONE }
        tagsInput = edit("").apply { visibility = View.GONE }
        trimStartInput = edit("0").apply { visibility = View.GONE }
        trimEndInput = edit("0").apply { visibility = View.GONE }
        watermarkInput = edit("Anil Roy 0.2").apply {
            setText("Anil Roy 0.2")
            visibility = View.GONE
        }
        captionInput = edit("").apply { visibility = View.GONE }
        captionPositionSpinner = makeSpinner(listOf("Top", "Center", "Bottom"), 2).apply { visibility = View.GONE }
        rotateSpinner = makeSpinner(listOf("0°", "90°", "180°", "270°"), 0).apply { visibility = View.GONE }
        cropSpinner = makeSpinner(listOf("Original", "YouTube 16:9 crop", "Shorts 9:16 crop", "Square 1:1 crop"), 0).apply { visibility = View.GONE }
        muteSpinner = makeSpinner(listOf("Keep original audio", "Mute original audio"), 0).apply { visibility = View.GONE }
        speedSpinner = makeSpinner(listOf("0.5x", "0.75x", "1.0x", "1.25x", "1.5x", "2.0x"), 2).apply { visibility = View.GONE }
        brightnessSpinner = makeSpinner(listOf("-0.2", "-0.1", "0.0", "+0.1", "+0.2"), 2).apply { visibility = View.GONE }
        contrastSpinner = makeSpinner(listOf("-0.2", "-0.1", "0.0", "+0.1", "+0.2"), 2).apply { visibility = View.GONE }
        frameRateSpinner = makeSpinner(listOf("Source FPS", "30 FPS max", "60 FPS max"), 0).apply { visibility = View.GONE }
        autoEditButton = button("AI AUTO EDIT", Color.rgb(0, 155, 119)) {
            runAiAutoEdit()
        }.apply { visibility = View.GONE }

        metadataPanel = sectionCard("03  AI EDIT REPORT", "Scene analysis, edit decisions and export details")
            .apply { visibility = View.GONE }
        workflowSummary = label("AI report will appear here.", 13f, Color.rgb(140, 225, 194))
        generatedTitleText = label("", 13f, Color.WHITE, true)
        generatedDescriptionText = label("", 12f, Color.rgb(188, 204, 225))
        thumbnailPreview = thumbnailPreview().apply { visibility = View.GONE }
        metadataPanel.addView(workflowSummary)
        metadataPanel.addView(label("GENERATED TITLE", 10f, Color.rgb(105, 183, 255), true))
        metadataPanel.addView(generatedTitleText)
        metadataPanel.addView(label("DESCRIPTION & SEO", 10f, Color.rgb(105, 183, 255), true))
        metadataPanel.addView(generatedDescriptionText)
        metadataPanel.addView(thumbnailPreview)
        metadataPanel.addView(button("SAVE THUMBNAIL TO GALLERY", Color.rgb(34, 103, 133)) { saveThumbnailToGallery() })
        page.addView(metadataPanel)

        val youtubeCard = sectionCard("04  YOUTUBE STUDIO", "Google account, channel dashboard and private upload")
        youtubeAccountText = label("●  YouTube not connected", 14f, Color.rgb(255, 204, 130), true)
        youtubeCard.addView(youtubeAccountText)
        youtubeCard.addView(button("CONNECT YOUTUBE CHANNEL", Color.rgb(177, 83, 39)) {
            connectYouTube()
        })
        youtubeCard.addView(button("CHECK GOOGLE PLAY SERVICES", Color.rgb(45, 72, 105)) {
            checkGooglePlayServices()
        })
        youtubeCard.addView(button("CHANNEL DASHBOARD  •  LATEST VIDEOS", Color.rgb(34, 103, 133)) {
            loadYouTubeDashboard()
        })
        channelDashboardText = label("Channel dashboard is not loaded yet.", 12f, Color.rgb(190, 202, 220))
        youtubeCard.addView(channelDashboardText)
        privacySpinner = makeSpinner(listOf("Private"), 0).apply { visibility = View.GONE }
        uploadButton = button("UPLOAD EDITED VIDEO  •  PRIVATE", Color.rgb(0, 155, 119)) {
            uploadToYouTube()
        }.apply { visibility = View.GONE }
        youtubeCard.addView(uploadButton)
        // Publishing integrations are intentionally excluded from this creator/client editor build.

        val statusCard = sectionCard("LIVE AI WORKFLOW", "Actual processing state and recent activity")
        statusText = label("Ready — Gemini key test করে video import করুন।", 13f, Color.rgb(140, 231, 188), true)
        statusCard.addView(statusText)
        workflowProgressText = label("0%  •  0/12টি ধাপ সম্পন্ন", 12f, Color.rgb(140, 225, 194), true)
        statusCard.addView(workflowProgressText)
        workflowProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            isIndeterminate = false
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(0, 190, 148))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 12).apply {
                topMargin = 4
                bottomMargin = 10
            }
        }
        statusCard.addView(workflowProgress)
        statusCard.addView(label("WORKFLOW STAGES", 10f, Color.rgb(105, 183, 255), true))
        workflowStepsText = label("", 10f, Color.rgb(196, 210, 230))
        statusCard.addView(workflowStepsText)
        statusCard.addView(label("LIVE ACTIVITY LOG", 10f, Color.rgb(105, 183, 255), true))
        workflowLogText = label("No activity yet.", 10f, Color.rgb(150, 174, 201))
        val activityScroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.density * 108).toInt()
            )
            addView(workflowLogText)
        }
        statusCard.addView(activityScroll)
        page.addView(statusCard)
        refreshWorkflowPanel()
        page.addView(label(
            "Your original video stays unchanged. AI exports a separate MP4 file that you can review and share yourself.",
            11f, Color.rgb(132, 146, 168)
        ))
        setContentView(scroll)
    }

    private fun rounded(color: Int, radiusDp: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusDp * resources.displayMetrics.density
        }

    private fun sectionCard(title: String, subtitle: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 14, 16, 16)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(17, 26, 43))
                cornerRadius = 18 * resources.displayMetrics.density
                setStroke((1 * resources.displayMetrics.density).toInt(), Color.rgb(38, 58, 86))
            }
            elevation = 3f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
            addView(label(title, 12f, Color.rgb(105, 183, 255), true))
            addView(label(subtitle, 11f, Color.rgb(145, 161, 184)))
        }

    private fun featureChip(text: String): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 9f
            setTextColor(Color.rgb(170, 220, 255))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(10, 7, 10, 7)
            background = rounded(Color.rgb(27, 55, 88), 18)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = 6; topMargin = 6; bottomMargin = 4 }
        }

    private fun makeSpinner(options: List<String>, selected: Int = 0): Spinner =
        Spinner(this).apply {
            val spinnerAdapter = object : ArrayAdapter<String>(
                this@MainActivity,
                android.R.layout.simple_spinner_item,
                options
            ) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    return (super.getView(position, convertView, parent) as TextView).apply {
                        setTextColor(Color.WHITE)
                        textSize = 15f
                    }
                }

                override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                    return (super.getDropDownView(position, convertView, parent) as TextView).apply {
                        setTextColor(Color.WHITE)
                        setBackgroundColor(Color.rgb(24, 31, 46))
                        textSize = 15f
                        setPadding(18, 16, 18, 16)
                    }
                }
            }
            spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            adapter = spinnerAdapter
            background = rounded(Color.rgb(31, 42, 61), 12)
            setSelection(selected)
        }

    private fun setupVideoPreview(uri: Uri) {
        previewPlayer?.release()
        previewPlayer = ExoPlayer.Builder(this).build().also { player ->
            previewPlayerView.player = player
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.playWhenReady = false
        }
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 8, 0, 8)
        }

    private fun edit(hintText: String, multiline: Boolean = false): EditText =
        EditText(this).apply {
            hint = hintText
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setSingleLine(!multiline)
            if (multiline) {
                minLines = 3
                gravity = Gravity.TOP
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            }
            setPadding(12, 8, 12, 8)
            setBackgroundColor(Color.rgb(35, 43, 59))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
        }

    private fun button(text: String, color: Int, action: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(color)
                cornerRadius = 14 * resources.displayMetrics.density
            }
            isAllCaps = false
            textSize = 14f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            minHeight = 54
            elevation = 2f
            setPadding(18, 12, 18, 12)
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6; bottomMargin = 6 }
        }

    private fun gap(height: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, height)
    }

    private fun thumbnailPreview(): ImageView = ImageView(this).apply {
        adjustViewBounds = true
        scaleType = ImageView.ScaleType.CENTER_CROP
        visibility = View.GONE
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 190
        ).apply { topMargin = 12; bottomMargin = 8 }
    }

    private fun status(message: String) {
        runOnUiThread {
            if (::statusText.isInitialized) statusText.text = message
            if (::workflowLogText.isInitialized && workflowLog.lastOrNull()?.endsWith(message) != true) {
                appendWorkflowLog(message)
                refreshWorkflowPanel()
            }
        }
    }

    private fun displayName(uri: Uri): String {
        return contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else "Video"
        } ?: "Video"
    }

    private data class VideoFacts(
        val durationMs: Long,
        val width: Int,
        val height: Int
    )

    private data class GeminiVideoFile(
        val name: String,
        val uri: String,
        val mimeType: String
    )

    private data class EditSegment(val startMs: Long, val endMs: Long)
    private data class AiCaptionCue(val startMs: Long, val endMs: Long, val text: String)
    private data class AiClipEdit(val startMs: Long, val endMs: Long, val style: String, val brightness: Float, val contrast: Float, val saturation: Float, val speed: Float, val reason: String)

    private var aiEditSegments: List<EditSegment> = emptyList()
    private var aiCaptionCues: List<AiCaptionCue> = emptyList()
    private var aiClipEdits: List<AiClipEdit> = emptyList()

    private fun requestCloudAnalysisConsent() {
        android.app.AlertDialog.Builder(this)
            .setTitle("Gemini Cloud AI — Permission")
            .setMessage(
                "ভিডিওর দৃশ্য, speech এবং audio বুঝে automatic edit plan বানাতে নির্বাচিত সম্পূর্ণ ভিডিও Google Gemini cloud service-এ upload হবে। এতে internet data এবং Gemini API quota/charge ব্যবহার হতে পারে। ভিডিওর content আপনার ফোনের বাইরে cloud service-এ পাঠানো হবে। Continue করলে আপনি এই processing-এ সম্মতি দিচ্ছেন।"
            )
            .setNegativeButton("Cancel") { _, _ ->
                cloudConsentGrantedForCurrentSource = false
                status("Cloud upload বাতিল করা হয়েছে। কোনো নতুন ভিডিও পাঠানো হয়নি।")
            }
            .setPositiveButton("Agree & Select Video") { _, _ ->
                cloudConsentGrantedForCurrentSource = true
                videoPicker.launch(arrayOf("video/*"))
            }
            .show()
    }

    private fun runAiAutoEdit() {
        if (!cloudConsentGrantedForCurrentSource) {
            status("AI cloud analysis-এর আগে consent dialog থেকে Agree করতে হবে।")
            return
        }
        val uri = selectedVideo
        if (uri == null) {
            status("আগে ভিডিও নির্বাচন করুন।")
            return
        }
        val key = normalizeGeminiApiKey(geminiKeyInput.text.toString()).ifBlank {
            runCatching { SecureApiKeyStore.read(this) }.getOrDefault("")
        }
        if (key.isBlank()) {
            status("ভিডিওর দৃশ্য বুঝে AI edit করার জন্য Gemini API key প্রয়োজন।")
            return
        }
        aiEditSegments = emptyList()
        aiCaptionCues = emptyList()
        autoEditButton.isEnabled = false
        uploadButton.visibility = View.GONE
        metadataPanel.visibility = View.GONE
        setWorkflowStage(1, "RUNNING", "Reading video metadata")
        status("ভিডিওর duration, resolution ও format পরীক্ষা হচ্ছে...")
        val topic = topicInput.text.toString().trim()
        worker.execute {
            try {
                val facts = inspectVideo(uri)
                val durationSeconds = (facts.durationMs / 1000L).coerceAtLeast(1L)
                setWorkflowStage(1, "DONE", facts.width.toString() + "×" + facts.height + ", " + durationSeconds + "s")
                status("সম্পূর্ণ ভিডিও Gemini-তে upload হচ্ছে...")
                val uploadedFile = uploadVideoToGemini(key, uri, displayName(uri))
                val plan = try {
                    setWorkflowStage(2, "RUNNING", "AI is analyzing scene content and important moments")
                    setWorkflowStage(3, "RUNNING", "Speech and audio context are included in the same AI request")
                    status("Gemini পুরো ভিডিওর scene ও audio বিশ্লেষণ করছে...")
                    generateGeminiAutoEditPlan(
                        key, topic, displayName(uri), facts,
                        uploadedFile.uri, uploadedFile.mimeType
                    )
                } finally {
                    deleteGeminiVideoFile(key, uploadedFile.name)
                }
                setWorkflowStage(2, "DONE", "Gemini video understanding response received")
                setWorkflowStage(3, "DONE", "Speech/audio context returned by AI analysis")
                val startSec = plan.optDouble("start_sec", 0.0)
                    .toLong().coerceIn(0L, (durationSeconds - 1L).coerceAtLeast(0L))
                var endSec = plan.optDouble("end_sec", durationSeconds.toDouble())
                    .toLong().coerceIn(startSec + 1L, durationSeconds)
                if (endSec <= startSec) endSec = durationSeconds
                val sourceCanBeShorts = facts.height >= facts.width
                val requestedFormat = plan.optString("output_format", "auto").lowercase(Locale.ROOT)
                // Keep the original framing: landscape footage is never mislabeled as Shorts.
                val shorts = sourceCanBeShorts && (endSec - startSec) <= 180L &&
                    requestedFormat in setOf("shorts", "auto")
                // Prefer AI-selected beat-aligned cuts when reliable beat analysis is available.
                // Fall back to semantic highlight segments for speech-led or non-music footage.
                val beatCuts = plan.optJSONArray("beat_aligned_segments")
                val requestedCuts = if (beatCuts != null && beatCuts.length() >= 2) beatCuts else plan.optJSONArray("segments")
                val rawCuts = mutableListOf<EditSegment>()
                if (requestedCuts != null) {
                    for (i in 0 until minOf(requestedCuts.length(), 16)) {
                        val cut = requestedCuts.optJSONObject(i) ?: continue
                        val cutStart = cut.optDouble("start_sec", Double.NaN)
                        val cutEnd = cut.optDouble("end_sec", Double.NaN)
                        if (!cutStart.isFinite() || !cutEnd.isFinite()) continue
                        val safeStart = cutStart.toLong().coerceIn(startSec, (endSec - 1L).coerceAtLeast(startSec))
                        val safeEnd = cutEnd.toLong().coerceIn(safeStart + 1L, endSec)
                        if (safeEnd - safeStart >= 2L) rawCuts.add(EditSegment(safeStart * 1000L, safeEnd * 1000L))
                    }
                }
                val mergedCuts = mutableListOf<EditSegment>()
                rawCuts.sortedBy { it.startMs }.forEach { cut ->
                    val previous = mergedCuts.lastOrNull()
                    if (previous != null && cut.startMs <= previous.endMs) {
                        mergedCuts[mergedCuts.lastIndex] = EditSegment(previous.startMs, maxOf(previous.endMs, cut.endMs))
                    } else mergedCuts.add(cut)
                }
                val finalCuts = mergedCuts.take(10).ifEmpty {
                    listOf(EditSegment(startSec * 1000L, endSec * 1000L))
                }
                setWorkflowStage(4, "DONE", finalCuts.size.toString() + " usable highlight segments selected")
                val requestedClipEdits = plan.optJSONArray("clip_edits")
                val parsedClipEdits = mutableListOf<AiClipEdit>()
                if (requestedClipEdits != null) for (i in 0 until minOf(requestedClipEdits.length(), 16)) {
                    val item = requestedClipEdits.optJSONObject(i) ?: continue
                    val a = item.optDouble("start_sec", Double.NaN); val b = item.optDouble("end_sec", Double.NaN)
                    if (!a.isFinite() || !b.isFinite() || b <= a) continue
                    val style = item.optString("style", "normal").lowercase(Locale.ROOT)
                    val allowed = setOf("normal", "punch_in", "vibrant", "cinematic", "monochrome", "warm", "slow_motion", "speed_up")
                    parsedClipEdits.add(AiClipEdit((a * 1000).toLong().coerceAtLeast(0L), (b * 1000).toLong().coerceAtMost(facts.durationMs), if (style in allowed) style else "normal", item.optDouble("brightness", 0.0).toFloat().coerceIn(-0.15f, 0.15f), item.optDouble("contrast", 0.0).toFloat().coerceIn(-0.15f, 0.15f), item.optDouble("saturation", 0.0).toFloat().coerceIn(-35f, 35f), item.optDouble("speed", 1.0).toFloat().let { if (it == 0.85f || it == 1f || it == 1.15f) it else 1f }, item.optString("reason").trim().take(120)))
                }
                val finalClipEdits = finalCuts.map { cut -> parsedClipEdits.firstOrNull { it.startMs < cut.endMs && it.endMs > cut.startMs } ?: AiClipEdit(cut.startMs, cut.endMs, "normal", 0f, 0f, 0f, 1f, "No justified effect selected") }
                setWorkflowStage(5, "DONE", finalClipEdits.size.toString() + " per-clip editing decisions prepared")
                val requestedCaptions = plan.optJSONArray("captions")
                val parsedCaptions = mutableListOf<AiCaptionCue>()
                if (requestedCaptions != null) {
                    for (i in 0 until minOf(requestedCaptions.length(), 100)) {
                        val item = requestedCaptions.optJSONObject(i) ?: continue
                        val cueStart = item.optDouble("start_sec", Double.NaN)
                        val cueEnd = item.optDouble("end_sec", Double.NaN)
                        val cueText = item.optString("text").trim().replace(Regex("\\s+"), " ")
                        if (!cueStart.isFinite() || !cueEnd.isFinite() || cueText.isBlank()) continue
                        val cueStartMs = (cueStart * 1000.0).toLong().coerceAtLeast(0L)
                        val cueEndMs = (cueEnd * 1000.0).toLong().coerceAtMost(facts.durationMs)
                        if (cueEndMs > cueStartMs && cueEndMs - cueStartMs <= 12_000L) {
                            parsedCaptions.add(AiCaptionCue(cueStartMs, cueEndMs, cueText.take(100)))
                        }
                    }
                }
                val finalCaptions = parsedCaptions.sortedBy { it.startMs }.take(80)
                val requestedThumbnailSec = plan.optDouble("thumbnail_sec", (startSec + endSec) / 2.0)
                    .toLong().coerceIn(startSec, (endSec - 1L).coerceAtLeast(startSec))
                val thumbnailSec = if (finalCuts.any {
                        requestedThumbnailSec * 1000L >= it.startMs && requestedThumbnailSec * 1000L < it.endMs
                    }) requestedThumbnailSec else {
                    val longest = finalCuts.maxByOrNull { it.endMs - it.startMs }!!
                    (longest.startMs + longest.endMs) / 2_000L
                }
                val title = plan.optString("title").trim()
                    .ifBlank { "Anil Roy 0.2 | Video" }.take(100)
                val description = plan.optString("description").trim()
                    .ifBlank { "ভিডিওটি দেখার জন্য ধন্যবাদ। Subscribe করুন Anil Roy 0.2." }
                val tags = plan.optJSONArray("tags") ?: JSONArray(
                    listOf("Anil Roy 0.2", "Bangla Gaming", "Gameplay")
                )
                val tagText = (0 until tags.length()).joinToString(", ") { tags.optString(it) }
                val caption = plan.optString("caption").trim()
                val brightness = plan.optDouble("brightness", 0.0).toFloat().coerceIn(-0.2f, 0.2f)
                val contrast = plan.optDouble("contrast", 0.0).toFloat().coerceIn(-0.2f, 0.2f)
                val speed = plan.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2.0f)
                val thumb = createThumbnail(uri, title, thumbnailSec)

                runOnUiThread {
                    isShortsOutput = shorts
                    aiEditSegments = finalCuts
                    aiCaptionCues = finalCaptions
                    aiClipEdits = finalClipEdits
                    setWorkflowStage(6, "DONE", finalCuts.size.toString() + " segments ordered for rendering")
                    trimStartInput.setText((finalCuts.first().startMs / 1000L).toString())
                    trimEndInput.setText((finalCuts.last().endMs / 1000L).toString())
                    titleInput.setText(title)
                    descriptionInput.setText(description)
                    tagsInput.setText(tagText)
                    captionInput.setText(caption)
                    captionPositionSpinner.setSelection(2)
                    cropSpinner.setSelection(0)
                    setNumericSpinner(brightnessSpinner, listOf(-0.2f, -0.1f, 0f, 0.1f, 0.2f), brightness)
                    setNumericSpinner(contrastSpinner, listOf(-0.2f, -0.1f, 0f, 0.1f, 0.2f), contrast)
                    setNumericSpinner(speedSpinner, listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f), speed)
                    thumbnailFile = thumb
                    thumbnailPreview.setImageBitmap(BitmapFactory.decodeFile(thumb.absolutePath))
                    thumbnailPreview.visibility = View.VISIBLE
                    metadataPanel.visibility = View.VISIBLE
                    generatedTitleText.text = title
                    val hashtags = Regex("#[\\p{L}\\p{N}_]+").findAll(description).map { it.value }.distinct().joinToString(" ")
                    generatedDescriptionText.text = "$description\n\nHashtags: ${hashtags.ifBlank { "AI-selected relevant hashtags" }}\n\nTags: $tagText"
                    workflowSummary.text = buildString {
                        append("AI analysis complete\n")
                        append("Format: ").append(if (shorts) "YouTube Shorts" else "Long-form video")
                        append("  •  ").append(facts.width).append("×").append(facts.height)
                        append("\nSource duration: ").append(durationSeconds).append(" sec")
                        append("\nAI-selected montage: ").append(finalCuts.size).append(" segments • ")
                        append(finalCuts.sumOf { (it.endMs - it.startMs) / 1000L }).append(" sec kept")
                        finalCuts.forEachIndexed { index, cut ->
                            append("\n  ").append(index + 1).append(". ")
                            append(cut.startMs / 1000L).append("–").append(cut.endMs / 1000L).append(" sec")
                        }
                        finalClipEdits.forEachIndexed { index, edit -> append("\nClip ").append(index + 1).append(" effect: ").append(edit.style).append(if (edit.reason.isNotBlank()) " — ${edit.reason}" else "") }
                        append("\nAuto subtitles: ").append(finalCaptions.size).append(" timed captions")
                        append("\nAI thumbnail frame: ").append(thumbnailSec).append(" sec")
                        append("\nExport target: source resolution where supported; device codec fallback may lower output size; no artificial 4K upscaling")
                        append("\nScene summary: ").append(plan.optString("summary", "Full video and audio analyzed."))
                        append("\nAI selected multiple source ranges and assembled them into an automatic montage. Review before publishing.")
                    }
                    status("AI edit plan তৈরি। এখন MP4 export হচ্ছে...")
                    autoEditButton.isEnabled = true
                    trimVideo()
                }
            } catch (e: Exception) {
                runOnUiThread { autoEditButton.isEnabled = true }
                failRunningWorkflow(e.message ?: "AI editing pipeline failed")
                status("AI auto edit হয়নি: ${e.message ?: "API key, internet বা video format পরীক্ষা করুন"}")
            }
        }
    }

    private fun inspectVideo(uri: Uri): VideoFacts {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(this, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: throw IllegalStateException("ভিডিওর duration পড়া যায়নি।")
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            if (duration <= 0L || width <= 0 || height <= 0) {
                throw IllegalStateException("ভিডিওর duration বা resolution পাওয়া যায়নি।")
            }
            return VideoFacts(duration, width, height)
        } finally {
            retriever.release()
        }
    }

    private fun uploadVideoToGemini(apiKey: String, uri: Uri, displayName: String): GeminiVideoFile {
        val size = contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
            if (afd.length > 0L) afd.length else afd.parcelFileDescriptor.statSize
        } ?: -1L
        if (size <= 0L) throw IllegalStateException("ভিডিওর file size পাওয়া যায়নি।")
        val mimeType = contentResolver.getType(uri) ?: "video/mp4"
        val startUrl = URL("https://generativelanguage.googleapis.com/upload/v1beta/files")
        val start = (startUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 30000
            readTimeout = 30000
            setRequestProperty("X-Goog-Upload-Protocol", "resumable")
            setRequestProperty("X-Goog-Upload-Command", "start")
            setRequestProperty("X-Goog-Upload-Header-Content-Length", size.toString())
            setRequestProperty("X-Goog-Upload-Header-Content-Type", mimeType)
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        val metadata = JSONObject().put(
            "file",
            JSONObject().put("display_name", displayName.take(100))
        )
        start.outputStream.use { it.write(metadata.toString().toByteArray(Charsets.UTF_8)) }
        val startCode = start.responseCode
        val uploadUrl = start.getHeaderField("X-Goog-Upload-URL")
        val startError = if (startCode !in 200..299) {
            start.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $startCode"
        } else ""
        start.disconnect()
        if (startCode !in 200..299 || uploadUrl.isNullOrBlank()) {
            throw IllegalStateException("Gemini upload session তৈরি হয়নি: $startError")
        }

        val upload = (URL(uploadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 60000
            readTimeout = 0
            setFixedLengthStreamingMode(size)
            setRequestProperty("Content-Type", mimeType)
            setRequestProperty("X-Goog-Upload-Offset", "0")
            setRequestProperty("X-Goog-Upload-Command", "upload, finalize")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        val input = contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("ভিডিও ফাইল পড়া যাচ্ছে না।")
        var sent = 0L
        var lastPercent = -1
        input.use { source ->
            upload.outputStream.use { sink ->
                val buffer = ByteArray(1024 * 1024)
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    sink.write(buffer, 0, count)
                    sent += count
                    val percent = ((sent * 100L) / size).toInt()
                    if (percent >= lastPercent + 10 || percent == 100) {
                        lastPercent = percent
                        status("Gemini video upload: $percent%")
                    }
                }
            }
        }
        val uploadCode = upload.responseCode
        val uploadBody = (if (uploadCode in 200..299) upload.inputStream else upload.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        upload.disconnect()
        if (uploadCode !in 200..299) {
            throw IllegalStateException("Gemini video upload error HTTP $uploadCode: ${uploadBody.take(180)}")
        }
        val fileObject = JSONObject(uploadBody).optJSONObject("file")
            ?: throw IllegalStateException("Gemini upload response-এ file পাওয়া যায়নি।")
        val fileName = fileObject.optString("name")
        val fileUri = fileObject.optString("uri")
        if (fileName.isBlank() || fileUri.isBlank()) {
            throw IllegalStateException("Gemini file reference পাওয়া যায়নি।")
        }

        var state = fileObject.optString("state")
        var currentFile = fileObject
        var attempts = 0
        try {
            while (state != "ACTIVE" && state != "FAILED" && attempts < 60) {
                status("Gemini video processing হচ্ছে... (${attempts + 1}/60)")
                Thread.sleep(3000L)
                currentFile = getGeminiVideoFile(apiKey, fileName)
                state = currentFile.optString("state")
                attempts++
            }
        } catch (e: Exception) {
            deleteGeminiVideoFile(apiKey, fileName)
            throw e
        }
        if (state != "ACTIVE") {
            deleteGeminiVideoFile(apiKey, fileName)
            throw IllegalStateException(
                if (state == "FAILED") "Gemini ভিডিও process করতে পারেনি।"
                else "Gemini video processing timeout হয়েছে।"
            )
        }
        return GeminiVideoFile(
            fileName,
            currentFile.optString("uri", fileUri),
            currentFile.optString("mimeType", mimeType)
        )
    }

    private fun getGeminiVideoFile(apiKey: String, fileName: String): JSONObject {
        val safeName = fileName.split("/").last()
        val connection = (URL("https://generativelanguage.googleapis.com/v1beta/files/$safeName")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 20000
            setRequestProperty("x-goog-api-key", apiKey)
        }
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        connection.disconnect()
        if (code !in 200..299) throw IllegalStateException("Gemini file status error HTTP $code")
        return JSONObject(body)
    }

    private fun deleteGeminiVideoFile(apiKey: String, fileName: String) {
        try {
            val safeName = fileName.split("/").last()
            val connection = (URL("https://generativelanguage.googleapis.com/v1beta/files/$safeName")
                .openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("x-goog-api-key", apiKey)
            }
            connection.responseCode
            connection.disconnect()
        } catch (_: Exception) {
            // File API expires uploaded files automatically; keep deletion best-effort.
        }
    }

    private fun normalizeGeminiApiKey(raw: String): String {
        var value = raw.trim()
        value = value.removePrefix("GEMINI_API_KEY=").removePrefix("API_KEY=").trim()
        if (value.length >= 2 &&
            ((value.first() == '"' && value.last() == '"') ||
             (value.first() == '\'' && value.last() == '\''))) {
            value = value.substring(1, value.length - 1).trim()
        }
        return value.filterNot { it.isWhitespace() }.trim()
    }

    private fun testGeminiApiKey() {
        val key = normalizeGeminiApiKey(geminiKeyInput.text.toString())
        if (key.isBlank()) {
            status("Gemini API Key field-এ key দিন।")
            return
        }
        if (key.length < 20) {
            status("Gemini key খুব ছোট মনে হচ্ছে। সম্পূর্ণ API key দিন; quotes বা GEMINI_API_KEY= prefix দেবেন না।")
            return
        }
        status("Gemini API Key পরীক্ষা হচ্ছে...")
        worker.execute {
            try {
                val models = findGeminiVideoModels(key)
                val model = verifyGeminiTextGeneration(key, models)
                SecureApiKeyStore.save(applicationContext, key)
                status("Gemini text + vision test সফল। $model — Key Android Keystore দিয়ে encrypted অবস্থায় সেভ হয়েছে।")
            } catch (e: Exception) {
                status("Gemini API Key test failed: ${e.message ?: "API key, quota ও internet পরীক্ষা করুন"}")
            }
        }
    }

    private fun findGeminiVideoModels(apiKey: String): List<String> {
        val connection = (URL("https://generativelanguage.googleapis.com/v1beta/models")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 25000
            setRequestProperty("x-goog-api-key", apiKey)
        }
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        connection.disconnect()
        if (code !in 200..299) {
            throw IllegalStateException("Gemini model list HTTP $code: ${geminiErrorMessage(body)}")
        }
        val models = JSONObject(body).optJSONArray("models")
            ?: throw IllegalStateException("Google API model list দেয়নি।")
        val supported = mutableListOf<String>()
        for (i in 0 until models.length()) {
            val item = models.getJSONObject(i)
            val methods = item.optJSONArray("supportedGenerationMethods") ?: JSONArray()
            var canGenerate = false
            for (j in 0 until methods.length()) {
                if (methods.optString(j) == "generateContent") canGenerate = true
            }
            val name = item.optString("name")
            val lower = name.lowercase(Locale.ROOT)
            val currentFlash = lower.startsWith("models/gemini-") &&
                lower.contains("flash") &&
                (lower.contains("3.8") || lower.contains("3.6") || lower.contains("3.5"))
            val excluded = listOf(
                "tts", "text-to-speech", "audio", "transcribe", "embedding",
                "aqa", "image-generation", "imagen", "veo", "live", "robotics"
            ).any { lower.contains(it) }
            if (canGenerate && currentFlash && !excluded) supported.add(name)
        }
        val priority = listOf("gemini-3.5-flash-lite", "gemini-3.6-flash", "gemini-3.8-flash")
        val ordered = mutableListOf<String>()
        for (prefix in priority) {
            supported.filter { it.contains(prefix, ignoreCase = true) }
                .forEach { if (it !in ordered) ordered.add(it) }
        }
        supported.filter { it !in ordered }.forEach { ordered.add(it) }
        if (ordered.isEmpty()) {
            throw IllegalStateException("এই API Key-তে supported video-capable Gemini Flash model পাওয়া যায়নি।")
        }
        return ordered
    }

    private fun geminiErrorMessage(body: String): String {
        return try {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                .ifBlank { body.take(220) }
        } catch (_: Exception) { body.take(220) }
    }

    private fun isTransientGeminiCode(code: Int): Boolean =
        code == 408 || code == 429 || code == 500 || code == 502 || code == 503 || code == 504

    private fun generateGeminiContentWithFallback(
        apiKey: String,
        models: List<String>,
        requestBody: JSONObject,
        operation: String,
        readTimeoutMs: Int
    ): Pair<String, JSONObject> {
        var lastCode = 0
        var lastDetail = "No model completed the request."
        var backoffStep = 0
        for ((modelIndex, model) in models.withIndex()) {
            for (attempt in 0..1) {
                var connection: HttpURLConnection? = null
                try {
                    val suffix = if (attempt == 0) "" else " retry"
                    status("$operation — ${model.substringAfterLast("/")}$suffix")
                    connection = (URL("https://generativelanguage.googleapis.com/v1beta/$model:generateContent")
                        .openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        connectTimeout = 25000
                        readTimeout = readTimeoutMs
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("x-goog-api-key", apiKey)
                    }
                    connection.outputStream.use {
                        it.write(requestBody.toString().toByteArray(Charsets.UTF_8))
                    }
                    val code = connection.responseCode
                    val responseBody = (if (code in 200..299) connection.inputStream else connection.errorStream)
                        ?.bufferedReader()?.use { it.readText() } ?: ""
                    connection.disconnect()
                    connection = null
                    if (code in 200..299) {
                        val response = JSONObject(responseBody)
                        val candidates = response.optJSONArray("candidates")
                        if (candidates != null && candidates.length() > 0) return Pair(model, response)
                        lastCode = code
                        lastDetail = "Gemini returned no candidates for $model."
                        break
                    }
                    lastCode = code
                    lastDetail = geminiErrorMessage(responseBody)
                    if (isTransientGeminiCode(code) && attempt == 0) {
                        val delayMs = 1500L * (1 shl backoffStep.coerceAtMost(2))
                        backoffStep++
                        status("Gemini busy (HTTP $code). Retrying in ${delayMs / 1000}s...")
                        Thread.sleep(delayMs)
                        continue
                    }
                    if (!isTransientGeminiCode(code) && code != 404) {
                        throw IllegalStateException("Gemini HTTP $code: $lastDetail")
                    }
                    break
                } catch (e: IOException) {
                    connection?.disconnect()
                    lastDetail = e.message ?: "Network connection failed."
                    if (attempt == 0) {
                        val delayMs = 1500L * (1 shl backoffStep.coerceAtMost(2))
                        backoffStep++
                        status("Gemini network retry in ${delayMs / 1000}s...")
                        Thread.sleep(delayMs)
                        continue
                    }
                    break
                } finally {
                    connection?.disconnect()
                }
            }
            if (modelIndex < models.lastIndex) status("Switching to the next supported Gemini model...")
        }
        val message = when (lastCode) {
            503 -> "Gemini server is temporarily overloaded (HTTP 503). All available Flash models were tried. Original video is safe; try again later."
            429 -> "Gemini quota/rate limit reached (HTTP 429). Check this project's AI Studio usage and limits."
            504 -> "Gemini request timed out (HTTP 504) after trying available models. Retry later or use a shorter video."
            else -> "Gemini could not complete $operation. HTTP $lastCode: $lastDetail"
        }
        throw IllegalStateException(message)
    }

    private fun verifyGeminiTextGeneration(apiKey: String, models: List<String>): String {
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(80, 140, 220))
        val imageBytes = java.io.ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
            out.toByteArray()
        }
        bitmap.recycle()
        val imagePart = JSONObject().put(
            "inline_data",
            JSONObject().put("mime_type", "image/jpeg")
                .put("data", android.util.Base64.encodeToString(imageBytes, android.util.Base64.NO_WRAP))
        )
        val body = JSONObject().put(
            "contents",
            JSONArray().put(JSONObject().put(
                "parts",
                JSONArray()
                    .put(JSONObject().put("text", "Look at this test image. Reply with exactly OK."))
                    .put(imagePart)
            ))
        ).put("generationConfig", JSONObject().put("maxOutputTokens", 16))
        val (model, response) = generateGeminiContentWithFallback(
            apiKey, models, body, "Testing Gemini image understanding", 30000
        )
        val text = try {
            response.getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).optString("text")
        } catch (_: Exception) { "" }
        if (text.isBlank()) throw IllegalStateException("Gemini model did not return a vision-test response.")
        return model
    }

    private fun generateGeminiAutoEditPlan(
        apiKey: String,
        topic: String,
        fileName: String,
        facts: VideoFacts,
        videoFileUri: String,
        videoMimeType: String
    ): JSONObject {
        val models = findGeminiVideoModels(apiKey)
        val prompt = """
            You are a professional AI video editor and metadata strategist.
            Analyze the COMPLETE uploaded video, including visual scenes, spoken words, original audio and timing.
            Video filename: $fileName
            Creator context: $topic
            Duration seconds: ${facts.durationMs / 1000L}
            Resolution: ${facts.width}x${facts.height}
            Use actual speech and audio where available. Do not invent dialogue, events, game outcomes, people, sponsors, or claims.
            Choose an overall selected range that represents the actual video and spoken context. If uncertain, use the full duration.
            Then select 2-8 useful source ranges within that overall range for a professional highlight montage. Preserve sentence and dialogue continuity; do not cut a sentence mid-word. Use chronological order, avoid repeated moments and dead air, and return one continuous segment if a multi-cut montage would harm context or the video is already tightly edited.
            AUTO-CUT / MUSIC-DIRECTOR ANALYSIS:
            Listen to the original audio and identify whether it contains speech, game audio, music, silence, or mixed audio. Estimate the music tempo (BPM) only when clearly audible, identify strong beat timestamps in seconds, and describe the energy/mood. Never invent a BPM or beat grid. If clear rhythmic music is present and beat timestamps are reliable, align montage cut points to nearby strong beats while preserving speech continuity and meaningful actions. Return beat_aligned_segments with 2-8 chronological ranges; each range must start/end close to a strong beat where practical. If no reliable beat grid exists, return an empty beat_aligned_segments array and use semantic segments instead. Do not cut rapidly just to follow every beat.
            Recommend a background music mood/category and energy level that suits the actual video, but do not claim to have selected or added a music file. Preserve important original speech and gameplay sound. Suggest where music should duck under speech and where it can rise between speech phrases.
            Also transcribe audible speech into timed subtitle cues using start_sec and end_sec relative to the original uploaded video. Keep each cue short, use exact spoken words and the original language, split long speech into readable phrases, and return an empty captions array when speech is absent or unclear. Never fabricate speech.
            Analyze every kept clip separately. Remove dead air, repeated takes, long pauses, failed attempts and irrelevant footage, while preserving complete sentences, important context and meaningful reactions. Choose scene-specific effects only when they improve the actual clip: restrained punch-in for an important reaction, subtle color correction for dull footage, monochrome only when stylistically justified, slow motion only for a clear action moment. Do not apply random effects to every clip. Give a factual reason for each choice; use normal if no effect is needed.
            Classify as "shorts" only when the source is already vertical or square and the selected segment is at most 180 seconds; otherwise classify as "long".
            Choose thumbnail_sec inside the selected segment at a visually clear, expressive, representative moment (avoid black frames, transitions and blurry frames).
            Recommend subtle edits only when they improve the actual footage. Preserve source quality and do not claim upscaling creates real detail.
            Return only valid JSON with these fields:
            summary (one concise factual sentence about visible content),
            start_sec (integer), end_sec (integer), output_format ("shorts" or "long"),
            segments (array of objects with start_sec and end_sec, 2-8 best semantic source ranges in chronological order),
            beat_aligned_segments (array of objects with start_sec and end_sec, 2-8 beat-aware source ranges; return [] unless reliable audible beat timestamps exist),
            audio_analysis (object with audio_type, estimated_bpm_or_null, mood, energy, strong_beat_timestamps_sec array, speech_present boolean, music_ducking_recommendation),
            background_music_recommendation (object with mood, genre_or_style, energy, avoid, based_on_actual_video),
            captions (array of up to 80 objects with start_sec, end_sec, and text; exact audible speech only, concise subtitle phrases around 2-5 seconds, preserve the spoken language, never invent words, return [] if no clear speech),
            clip_edits (one object per selected segment, matching exact start_sec and end_sec; reason (short factual reason), style (normal,punch_in,vibrant,cinematic,monochrome,warm,slow_motion,speed_up), brightness (-0.15 to 0.15), contrast (-0.15 to 0.15), saturation (-35 to 35), speed (0.85,1.0,1.15); choose effects only when justified by that clip's actual content; neutral values when no effect is needed),
            thumbnail_sec (integer inside one selected segment),
            title (max 95 characters, accurate and compelling),
            description (useful natural description, no keyword stuffing, include 3 relevant hashtags),
            tags (array of 8-15 accurate search tags),
            caption (short on-screen hook, max 5 words; empty if not suitable),
            brightness (one of -0.2,-0.1,0,0.1,0.2),
            contrast (one of -0.2,-0.1,0,0.1,0.2),
            speed (one of 0.75,1.0,1.25,1.5).
            Never invent scenes, dialogue, outcomes, identities, sponsors or claims.
            Do not guarantee ranking, virality, views, or subscribers. Prioritize relevance, clarity and viewer intent.
            Do not use misleading clickbait.
        """.trimIndent()
        val parts = JSONArray()
            .put(JSONObject().put(
                "fileData",
                JSONObject().put("mimeType", videoMimeType).put("fileUri", videoFileUri)
            ))
            .put(JSONObject().put("text", prompt))
        val requestBody = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val (model, response) = generateGeminiContentWithFallback(
            apiKey, models, requestBody, "Analyzing video with Gemini", 120000
        )
        status("Video analysis succeeded with ${model.substringAfterLast("/")}. Preparing the edit plan...")
        val text = response.getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
        return JSONObject(text.trim())
    }

    private fun setNumericSpinner(spinner: Spinner, values: List<Float>, target: Float) {
        val index = values.indices.minByOrNull { kotlin.math.abs(values[it] - target) } ?: 0
        spinner.setSelection(index)
    }

    private fun localSeo(topic: String, fileName: String): JSONObject {
        val clean = (topic.ifBlank { fileName.substringBeforeLast('.') })
            .replace(Regex("[_\\-]+"), " ")
            .trim()
            .ifBlank { "New video" }
        val title = "${clean} | Anil Roy 0.2".take(100)
        val description = buildString {
            append(clean)
            append("\n\nWatch more videos on Anil Roy 0.2.")
            append("\nSubscribe for more videos.")
            append("\n\n#AnilRoy #BanglaGaming #Gameplay")
        }
        val tags = JSONArray(listOf(
            "Anil Roy 0.2", "Bangla Gaming", "Gameplay", "Funny Gaming",
            "Free Fire", "Gaming Video", "Bangladesh Gamer"
        ))
        return JSONObject().put("title", title).put("description", description).put("tags", tags)
    }

    private fun generateGeminiSeo(apiKey: String, topic: String, fileName: String): JSONObject {
        val listUrl = URL("https://generativelanguage.googleapis.com/v1beta/models")
        val listConn = (listUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 20000
            setRequestProperty("x-goog-api-key", apiKey)
        }
        val listBody = listConn.inputStream.bufferedReader().use { it.readText() }
        listConn.disconnect()
        val models = JSONObject(listBody).optJSONArray("models")
            ?: throw IllegalStateException("Gemini model list পাওয়া যায়নি")
        val candidates = mutableListOf<String>()
        for (i in 0 until models.length()) {
            val m = models.getJSONObject(i)
            val methods = m.optJSONArray("supportedGenerationMethods") ?: JSONArray()
            var supports = false
            for (j in 0 until methods.length()) {
                if (methods.optString(j) == "generateContent") supports = true
            }
            val name = m.optString("name")
            if (supports && name.startsWith("models/")) candidates.add(name)
        }
        val model = candidates.firstOrNull { it.contains("flash", true) }
            ?: candidates.firstOrNull()
            ?: throw IllegalStateException("এই API key-তে generateContent model নেই")

        val prompt = """
            You are a professional video metadata editor. Create accurate, platform-neutral metadata.
            Create accurate metadata for this video. Do not invent events or claim things not supplied.
            Video filename: $fileName
            Creator's topic/context: $topic
            Return only valid JSON with these keys:
            title (max 100 characters), description (natural, useful, include 3 relevant hashtags),
            tags (array of 8-15 short search tags). Use Bangla/English mix suitable for a Bangladesh audience.
        """.trimIndent()
        val requestBody = JSONObject()
            .put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            ))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val url = URL(
            "https://generativelanguage.googleapis.com/v1beta/$model:generateContent"
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 25000
            readTimeout = 45000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        conn.outputStream.use { it.write(requestBody.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val responseText = stream.bufferedReader().use { it.readText() }
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("Gemini API error $code")
        val response = JSONObject(responseText)
        val text = response.getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
            .getString("text")
        return JSONObject(text.trim())
    }

    private fun joinJsonArray(array: JSONArray?): String {
        if (array == null) return ""
        return (0 until array.length()).joinToString(", ") { array.optString(it) }
    }

    private fun createThumbnail(uri: Uri, topic: String, timestampSeconds: Long): File {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(this, uri)
            val frame = retriever.getFrameAtTime(timestampSeconds.coerceAtLeast(0L) * 1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L)
                ?: throw IllegalStateException("ভিডিও থেকে frame পাওয়া যায়নি")
            val targetWidth = 1280
            val targetHeight = 720
            val scale = maxOf(targetWidth.toFloat() / frame.width, targetHeight.toFloat() / frame.height)
            val scaled = Bitmap.createScaledBitmap(
                frame,
                (frame.width * scale).toInt(),
                (frame.height * scale).toInt(),
                true
            )
            val x = (scaled.width - targetWidth) / 2
            val y = (scaled.height - targetHeight) / 2
            val bitmap = Bitmap.createBitmap(scaled, x, y, targetWidth, targetHeight)
                .copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(bitmap)
            val shade = Paint().apply { color = Color.argb(175, 0, 0, 0) }
            canvas.drawRect(0f, 520f, 1280f, 720f, shade)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 58f
                typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                setShadowLayer(5f, 2f, 2f, Color.BLACK)
            }
            val words = (topic.ifBlank { "ANIL ROY 0.2" }).uppercase(Locale.getDefault()).take(34)
            canvas.drawText(words, 640f, 640f, textPaint)
            val outDir = getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES) ?: cacheDir
            val out = File(outDir, "anil_thumbnail.jpg")
            out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            frame.recycle()
            scaled.recycle()
            bitmap.recycle()
            return out
        } finally {
            retriever.release()
        }
    }

    private fun saveThumbnailToGallery() {
        val source = thumbnailFile
        if (source == null || !source.exists()) {
            status("আগে AI thumbnail তৈরি করুন।")
            return
        }
        worker.execute {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "Anil_AI_Thumbnail_${System.currentTimeMillis()}.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Anil AI Studio")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Gallery image তৈরি করা যায়নি")
                try {
                    contentResolver.openOutputStream(uri, "w")?.use { output ->
                        source.inputStream().use { input -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Gallery output stream পাওয়া যায়নি")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        contentResolver.update(uri, ContentValues().apply {
                            put(MediaStore.Images.Media.IS_PENDING, 0)
                        }, null, null)
                    }
                    status("Thumbnail Gallery → Pictures/Anil AI Studio-তে save হয়েছে।")
                } catch (e: Exception) {
                    contentResolver.delete(uri, null, null)
                    throw e
                }
            } catch (e: Exception) {
                status("Thumbnail save হয়নি: ${e.message ?: "আবার চেষ্টা করুন"}")
            }
        }
    }

    private fun trimVideo(
        safeMode: Boolean = false,
        allowCompatibilityRetry: Boolean = true
    ) {
        val uri = selectedVideo
        if (uri == null) {
            status("আগে ভিডিও নির্বাচন করুন।")
            return
        }
        val startMs = (trimStartInput.text.toString().toLongOrNull() ?: 0L) * 1000L
        val endSec = trimEndInput.text.toString().toLongOrNull()
        if (endSec == null || endSec * 1000L <= startMs) {
            status("AI trim range সঠিক নয়; আবার AI analysis চালান।")
            return
        }
        val validAiSegments = aiEditSegments.filter { it.startMs >= 0L && it.endMs > it.startMs }
        val exportSegments = validAiSegments.ifEmpty { listOf(EditSegment(startMs, endSec * 1000L)) }

        val output = File(
            cacheDir,
            "anil_edited_${System.currentTimeMillis()}${if (safeMode) "_compat" else ""}.mp4"
        )
        output.delete()
        setWorkflowStage(7, "RUNNING", exportSegments.size.toString() + " montage cuts and visual effects are being encoded")
        status(
            if (safeMode) "Compatibility export চলছে — ${exportSegments.size} montage cuts, decoder fallback এবং 30 FPS..."
            else "AI montage export হচ্ছে — ${exportSegments.size} selected cuts, high-quality H.264..."
        )

        try {
            val editedItems = exportSegments.map { segment ->
                val mediaItem = MediaItem.Builder()
                    .setUri(uri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(segment.startMs)
                            .setEndPositionMs(segment.endMs)
                            .build()
                    ).build()
                val builder = EditedMediaItem.Builder(mediaItem)
                    .setEffects(buildEditEffects(safeMode, segment))
                if (safeMode) {
                    builder.setFrameRate(30)
                } else {
                    when (frameRateSpinner.selectedItemPosition) {
                        1 -> builder.setFrameRate(30)
                        2 -> builder.setFrameRate(60)
                    }
                }
                if (muteSpinner.selectedItemPosition == 1) builder.setRemoveAudio(true)
                builder.build()
            }

            val decoderFactory = DefaultDecoderFactory.Builder(this)
                .setEnableDecoderFallback(true)
                .setShouldConfigureOperatingRate(false)
                .build()
            val assetLoaderFactory = DefaultAssetLoaderFactory(
                this,
                decoderFactory,
                Clock.DEFAULT,
                null
            )
            val encoderFactory = DefaultEncoderFactory.Builder(this)
                .setEnableFallback(true)
                .build()

            val sourceAudioReport = if (muteSpinner.selectedItemPosition == 1) {
                "Source audio muted by selected export setting"
            } else {
                "Source audio retained; AI ducking and background music mixing are not implemented in this pipeline"
            }
            setWorkflowStage(8, "RUNNING", sourceAudioReport)
            if (aiCaptionCues.isEmpty()) {
                setWorkflowStage(9, "SKIPPED", "No timed AI captions returned")
            } else {
                setWorkflowStage(9, "RUNNING", aiCaptionCues.size.toString() + " timed subtitle cues queued for rendering")
            }
            val transformer = Transformer.Builder(this)
                .setAssetLoaderFactory(assetLoaderFactory)
                .setEncoderFactory(encoderFactory)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEnsureFileStartsOnVideoFrameEnabled(true)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        setWorkflowStage(7, "DONE", exportSegments.size.toString() + " cuts and chosen effects rendered")
                        setWorkflowStage(8, "DONE", sourceAudioReport + "; audio render completed")
                        if (aiCaptionCues.isNotEmpty()) {
                            setWorkflowStage(9, "DONE", aiCaptionCues.size.toString() + " timed caption cues rendered into the video")
                        }
                        setWorkflowStage(10, "RUNNING", "Checking rendered MP4 and media metadata")
                        worker.execute {
                            try {
                                val validation = verifyRenderedOutput(output)
                                setWorkflowStage(10, "DONE", validation)
                                setWorkflowStage(11, "RUNNING", "Saving validated MP4 to Gallery")
                                val savedUri = saveExportToGallery(output)
                                runOnUiThread {
                                    trimmedVideo = output
                                    exportedVideoUri = savedUri
                                    setWorkflowStage(11, "DONE", "Edited MP4 saved to Gallery")
                                    status(
                                        if (safeMode) {
                                            "Compatibility montage export সফল। " + exportSegments.size + "টি cut জোড়া হয়েছে; MP4 Gallery-তে save হয়েছে।"
                                        } else {
                                            "AI montage export সফল। " + exportSegments.size + "টি selected cut জোড়া হয়েছে; MP4 Gallery-তে save হয়েছে।"
                                        }
                                    )
                                    if (safeMode) {
                                        workflowSummary.text = workflowSummary.text.toString() +
                                            "\nCompatibility mode: 30 FPS basic export used for device stability."
                                    }
                                }
                            } catch (e: Exception) {
                                failRunningWorkflow(e.message ?: "MP4 validation or Gallery save failed")
                                status("MP4 render হয়েছে, কিন্তু verify/save হয়নি: " + (e.message ?: "storage error"))
                            }
                        }
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        output.delete()
                        if (allowCompatibilityRetry && !safeMode && shouldRetryCompatibilityExport(exportException)) {
                            setWorkflowStage(7, "RUNNING", "Retrying with 30 FPS compatibility export")
                            uploadButton.visibility = View.GONE
                            status("Hardware codec সমস্যা হয়েছে। Decoder fallback দিয়ে 30 FPS compatibility export একবার retry হচ্ছে...")
                            Handler(Looper.getMainLooper()).postDelayed({
                                trimVideo(safeMode = true, allowCompatibilityRetry = false)
                            }, 900L)
                        } else {
                            trimmedVideo = null
                            uploadButton.visibility = View.GONE
                            setWorkflowStage(7, "FAILED", friendlyExportError(exportException, safeMode))
                            status(friendlyExportError(exportException, safeMode))
                        }
                    }
                }).build()

            val composition = Composition.Builder(
                EditedMediaItemSequence.withAudioAndVideoFrom(editedItems)
            ).build()
            transformer.start(composition, output.absolutePath)
        } catch (e: Exception) {
            output.delete()
            if (allowCompatibilityRetry && !safeMode) {
                status("Export setup error হয়েছে; basic compatibility export retry হচ্ছে...")
                Handler(Looper.getMainLooper()).postDelayed({
                    trimVideo(safeMode = true, allowCompatibilityRetry = false)
                }, 900L)
            } else {
                uploadButton.visibility = View.GONE
                setWorkflowStage(7, "FAILED", e.message ?: "Export setup error")
                status("MP4 export শুরু হয়নি: ${e.message ?: "unsupported effect বা codec configuration"}")
            }
        }
    }

    private fun verifyRenderedOutput(file: File): String {
        if (!file.exists() || file.length() <= 0L) throw IllegalStateException("Rendered MP4 is missing or empty")
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            if (duration <= 0L || width <= 0 || height <= 0) throw IllegalStateException("MP4 metadata validation failed")
            return width.toString() + "×" + height + ", " + duration / 1000L + "s, " + file.length() / 1024L + "KB"
        } finally {
            retriever.release()
        }
    }

    private fun buildEditEffects(safeMode: Boolean, segment: EditSegment): Effects {
        val videoEffects = mutableListOf<androidx.media3.common.Effect>()
        val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
        val aiEdit = aiClipEdits.firstOrNull { it.startMs < segment.endMs && it.endMs > segment.startMs }
        if (!safeMode) {
            val rotation = when (rotateSpinner.selectedItemPosition) {
                1 -> 90f
                2 -> 180f
                3 -> 270f
                else -> 0f
            }
            if (rotation != 0f) {
                videoEffects.add(ScaleAndRotateTransformation.Builder().setRotationDegrees(rotation).build())
            }
            when (cropSpinner.selectedItemPosition) {
                1 -> videoEffects.add(Crop(-1f, 1f, -0.5625f, 0.5625f))
                2 -> videoEffects.add(Crop(-0.3164f, 0.3164f, -1f, 1f))
                3 -> videoEffects.add(Crop(-0.75f, 0.75f, -0.75f, 0.75f))
            }
            val brightness = brightnessSpinner.selectedItem.toString().toFloatOrNull() ?: 0f
            if (brightness != 0f) videoEffects.add(Brightness(brightness))
            val contrast = contrastSpinner.selectedItem.toString().toFloatOrNull() ?: 0f
            if (contrast != 0f) videoEffects.add(Contrast(contrast))
            val watermark = watermarkInput.text.toString().trim()
            if (watermark.isNotBlank()) {
                videoEffects.add(OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(createWatermarkBitmap(watermark)))))
            }
            val caption = captionInput.text.toString().trim()
            if (caption.isNotBlank()) {
                videoEffects.add(OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(
                    createCaptionBitmap(caption, captionPositionSpinner.selectedItemPosition)
                ))))
            }
            if (aiEdit != null) {
                when (aiEdit.style) {
                    "punch_in" -> videoEffects.add(ScaleAndRotateTransformation.Builder().setScale(1.10f, 1.10f).build())
                    "vibrant" -> videoEffects.add(HslAdjustment.Builder().adjustSaturation(22f).build())
                    "cinematic" -> videoEffects.add(HslAdjustment.Builder().adjustSaturation(-12f).adjustLightness(-2f).build())
                    "monochrome" -> videoEffects.add(HslAdjustment.Builder().adjustSaturation(-100f).build())
                    "warm" -> videoEffects.add(HslAdjustment.Builder().adjustHue(6f).adjustSaturation(8f).build())
                }
                if (aiEdit.brightness != 0f) videoEffects.add(Brightness(aiEdit.brightness))
                if (aiEdit.contrast != 0f) videoEffects.add(Contrast(aiEdit.contrast))
                if (aiEdit.saturation != 0f && aiEdit.style !in setOf("vibrant", "cinematic", "monochrome", "warm")) videoEffects.add(HslAdjustment.Builder().adjustSaturation(aiEdit.saturation).build())
            }
            val manualSpeed = speedSpinner.selectedItem.toString().removeSuffix("x").toFloatOrNull() ?: 1f
            val speed = when {
                aiEdit?.style == "slow_motion" -> 0.85f
                aiEdit?.style == "speed_up" -> 1.15f
                aiEdit != null && aiEdit.speed != 1f -> aiEdit.speed
                else -> manualSpeed
            }
            if (speed != 1f) {
                val provider = object : SpeedProvider {
                    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
                    override fun getSpeed(timeUs: Long): Float = speed
                }
                @Suppress("DEPRECATION")
                val linkedSpeedEffects = Effects.createExperimentalSpeedChangingEffect(provider)
                audioProcessors.add(linkedSpeedEffects.first)
                videoEffects.add(linkedSpeedEffects.second)
            }
        }
        val localCaptions = aiCaptionCues.mapNotNull { cue ->
            val overlapStart = maxOf(cue.startMs, segment.startMs)
            val overlapEnd = minOf(cue.endMs, segment.endMs)
            if (overlapEnd - overlapStart < 250L) null else AiCaptionCue(
                overlapStart - segment.startMs,
                overlapEnd - segment.startMs,
                cue.text
            )
        }
        if (localCaptions.isNotEmpty()) {
            videoEffects.add(OverlayEffect(listOf(TimedCaptionTextOverlay(localCaptions))))
        }
        return Effects(audioProcessors, videoEffects)
    }

    private inner class TimedCaptionTextOverlay(
        private val cues: List<AiCaptionCue>
    ) : TextOverlay() {
        private val emptyCaption = SpannableString(" ")
        override fun getText(presentationTimeUs: Long): SpannableString {
            val timeMs = presentationTimeUs / 1000L
            val cue = cues.firstOrNull { timeMs >= it.startMs && timeMs < it.endMs }
                ?: return emptyCaption
            val text = SpannableString(cue.text)
            if (text.isNotEmpty()) {
                text.setSpan(ForegroundColorSpan(Color.WHITE), 0, text.length, SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.setSpan(BackgroundColorSpan(Color.argb(190, 0, 0, 0)), 0, text.length, SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.setSpan(AbsoluteSizeSpan(58, false), 0, text.length, SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.setSpan(StyleSpan(android.graphics.Typeface.BOLD), 0, text.length, SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return text
        }

        override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
            val timeMs = presentationTimeUs / 1000L
            val visible = cues.any { timeMs >= it.startMs && timeMs < it.endMs }
            return StaticOverlaySettings.Builder()
                .setAlphaScale(if (visible) 1f else 0f)
                .setScale(0.88f, 0.88f)
                .setBackgroundFrameAnchor(0f, -0.70f)
                .setOverlayFrameAnchor(0f, 0f)
                .build()
        }
    }

    private fun shouldRetryCompatibilityExport(error: ExportException): Boolean {
        return error.errorCode in setOf(3001, 3002, 3003, 4001, 4002) ||
            error.message.orEmpty().contains("decoder", true) ||
            error.message.orEmpty().contains("codec", true) ||
            error.message.orEmpty().contains("c2.qti", true)
    }

    private fun friendlyExportError(error: ExportException, safeMode: Boolean): String {
        val code = error.errorCode
        val reason = when (code) {
            3001 -> "ভিডিও decoder শুরু করা যায়নি"
            3002 -> "ভিডিও frame decode করা যায়নি"
            3003 -> "ভিডিওর codec/format এই ডিভাইসে সমর্থিত নয়"
            4001 -> "ভিডিও encoder শুরু করা যায়নি"
            4002 -> "ভিডিও encoding ব্যর্থ হয়েছে"
            6001 -> "Audio processing ব্যর্থ হয়েছে"
            else -> "MP4 export ব্যর্থ হয়েছে"
        }
        val codec = Regex("name=([^,}]+)").find(error.message.orEmpty())?.groupValues?.getOrNull(1)
        val codecDetail = codec?.let { " • codec: $it" }.orEmpty()
        val mode = if (safeMode) "Compatibility retry-ও ব্যর্থ হয়েছে" else "Compatibility retry করা প্রয়োজন"
        return "$reason (Media3 $code)$codecDetail। $mode। Original video অক্ষত আছে। অন্য MP4/H.264 source দিয়ে আবার চেষ্টা করুন।"
    }

    private fun createCaptionBitmap(text: String, position: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val lines = mutableListOf<String>()
        var current = ""
        for (word in text.replace("\\n", " ").split(Regex("\\s+"))) {
            val candidate = if (current.isBlank()) word else "$current $word"
            if (candidate.length > 25 && current.isNotBlank()) {
                lines.add(current)
                current = word
            } else {
                current = candidate
            }
        }
        if (current.isNotBlank()) lines.add(current)
        val visibleLines = lines.take(2)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 50f
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(
                "sans-serif-black",
                android.graphics.Typeface.BOLD
            )
            setShadowLayer(4f, 1f, 2f, Color.BLACK)
        }
        val lineHeight = 62f
        val boxHeight = visibleLines.size * lineHeight + 40f
        val boxTop = when (position) {
            0 -> 45f
            1 -> (720f - boxHeight) / 2f
            else -> 720f - boxHeight - 45f
        }
        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(165, 0, 0, 0)
        }
        canvas.drawRoundRect(
            90f, boxTop, 1190f, boxTop + boxHeight,
            24f, 24f, background
        )
        visibleLines.forEachIndexed { index, line ->
            canvas.drawText(
                line.take(32),
                640f,
                boxTop + 52f + index * lineHeight,
                textPaint
            )
        }
        return bitmap
    }

    private fun saveExportToGallery(source: File): Uri {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw IllegalStateException("Gallery export-এর জন্য Android 10 বা নতুন সংস্করণ প্রয়োজন।")
        }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "Anil_Edited_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(
                MediaStore.Video.Media.RELATIVE_PATH,
                Environment.DIRECTORY_MOVIES + "/Anil AI Manager"
            )
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Gallery file তৈরি করা যায়নি")
        try {
            resolver.openOutputStream(uri, "w")?.use { output ->
                source.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IllegalStateException("Gallery output stream পাওয়া যায়নি")
            val ready = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            resolver.update(uri, ready, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private fun createWatermarkBitmap(text: String): Bitmap {
        val bitmap = Bitmap.createBitmap(1280, 180, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 54f
            typeface = android.graphics.Typeface.create(
                "sans-serif-medium",
                android.graphics.Typeface.BOLD
            )
            setShadowLayer(5f, 2f, 2f, Color.BLACK)
        }
        canvas.drawText(text.take(30), 28f, 112f, paint)
        return bitmap
    }

    private fun connectYouTube() {
        if (checkGooglePlayServices()) {
            requestYouTubeAuthorization(retryCount = 0)
        }
    }

    private fun requestYouTubeAuthorization(retryCount: Int) {
        status(if (retryCount == 0) {
            "Google-এর YouTube permission চাওয়া হচ্ছে..."
        } else {
            "Google Play Services একবার retry করা হচ্ছে..."
        })
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope(YOUTUBE_SCOPE),
                    Scope(YOUTUBE_READ_SCOPE)
                )
            )
            .setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT)
            .build()

        Identity.getAuthorizationClient(this)
            .authorize(request)
            .addOnSuccessListener { authorizationResult ->
                if (authorizationResult.hasResolution()) {
                    val pendingIntent = authorizationResult.pendingIntent
                    if (pendingIntent == null) {
                        status("Google permission screen খোলা যায়নি। Play Services update করে আবার চেষ্টা করুন।")
                    } else {
                        try {
                            youtubeAuthorizationLauncher.launch(
                                IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                            )
                        } catch (e: Exception) {
                            status("Google permission screen চালু হয়নি: ${e.message ?: "আবার চেষ্টা করুন"}")
                        }
                    }
                } else {
                    val token = authorizationResult.accessToken
                    if (token.isNullOrBlank()) {
                        status("Google access token দেয়নি। Connect আবার চাপুন।")
                    } else {
                        youtubeAccessToken = token
                        verifyYouTubeConnection(token)
                    }
                }
            }
            .addOnFailureListener { error ->
                val code = (error as? ApiException)?.statusCode
                if ((code == 8 || code == 7) && retryCount < 3) {
                    val delayMs = 2000L * (1 shl retryCount.coerceAtMost(2))
                    status("Google Play Services temporary error ($code)। ${retryCount + 1}/3 automatic retry হচ্ছে...")
                    Handler(Looper.getMainLooper()).postDelayed({
                        requestYouTubeAuthorization(retryCount = retryCount + 1)
                    }, delayMs)
                } else {
                    status("YouTube authorization failed after retry: ${googleAuthError(error)}")
                }
            }
    }

    private fun verifyYouTubeConnection(token: String) {
        status("YouTube API connection পরীক্ষা হচ্ছে...")
        worker.execute {
            try {
                val response = requestYouTubeJson(
                    "https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true",
                    token
                )
                val items = response.optJSONArray("items")
                    ?: throw IllegalStateException("YouTube channel response পাওয়া যায়নি।")
                if (items.length() == 0) {
                    throw IllegalStateException("এই Google account-এ YouTube channel পাওয়া যায়নি।")
                }
                val channelName = items.getJSONObject(0)
                    .optJSONObject("snippet")?.optString("title").orEmpty()
                runOnUiThread {
                    youtubeAccountText.text = "YouTube: Connected — ${channelName.ifBlank { "Channel verified" }}"
                    status("YouTube account এবং API permission সফলভাবে connected হয়েছে।")
                }
            } catch (e: Exception) {
                youtubeAccessToken = null
                status("YouTube API check failed: ${e.message ?: "Google Cloud setup পরীক্ষা করুন"}")
            }
        }
    }


    private fun currentSigningSha1(): String {
        return try {
            @Suppress("DEPRECATION")
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageManager.getPackageInfo(
                    packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                ).signingInfo?.apkContentsSigners
            } else {
                packageManager.getPackageInfo(
                    packageName,
                    PackageManager.GET_SIGNATURES
                ).signatures
            }
            val certificate = signatures?.firstOrNull()?.toByteArray()
                ?: return "Unavailable"
            val digest = java.security.MessageDigest.getInstance("SHA-1").digest(certificate)
            digest.joinToString(":") { byte -> "%02X".format(byte) }
        } catch (e: Exception) {
            "Unavailable (${e.message ?: "package signature read failed"})"
        }
    }

    private fun googleAuthError(error: Exception): String {
        val message = error.message.orEmpty()
        val apiException = error as? ApiException
        return when (apiException?.statusCode) {
            10 -> "DEVELOPER_ERROR (10)। Google Cloud Android OAuth client-এ Package: $packageName এবং Installed APK SHA-1: ${currentSigningSha1()} হুবহু মিলিয়ে নিন।"
            7 -> "NETWORK_ERROR (7)। Internet connection পরীক্ষা করুন।"
            8 -> "INTERNAL_ERROR (8)। Google Play Services-এর internal error; এটি SHA-1 mismatch নয় (সেটি Error 10)। অ্যাপ ৩ বার retry করেছে। Play Store থেকে Google Play Services update করুন, ফোন restart করে পরে আবার Connect দিন."
            13 -> "ERROR (13): ${message.ifBlank { "Google authorization ব্যর্থ হয়েছে" }}"
            12501 -> "SIGN_IN_CANCELLED (12501)। Permission flow বাতিল হয়েছে।"
            else -> "${apiException?.statusCode?.let { "Code $it — " }.orEmpty()}${message.ifBlank { "Google OAuth configuration পরীক্ষা করুন" }}"
        }
    }

    private fun checkGooglePlayServices(): Boolean {
        val availability = GoogleApiAvailability.getInstance()
        val result = availability.isGooglePlayServicesAvailable(this)
        val version = try {
            packageManager.getPackageInfo("com.google.android.gms", 0).versionName ?: "unknown"
        } catch (_: Exception) { "not installed" }
        if (result == com.google.android.gms.common.ConnectionResult.SUCCESS) {
            status("Google Play Services OK • version ${version}. YouTube authorization শুরু হচ্ছে...")
            return true
        }
        status("Google Play Services সমস্যা: ${availability.getErrorString(result)} (code $result) • version $version")
        if (availability.isUserResolvableError(result)) {
            availability.getErrorDialog(this, result, 9001)?.show()
        }
        return false
    }

    private fun loadYouTubeDashboard() {
        val token = youtubeAccessToken
        if (token.isNullOrBlank()) {
            status("আগে YouTube Connect করে permission অনুমোদন করুন।")
            return
        }
        status("YouTube Channel Dashboard load হচ্ছে...")
        worker.execute {
            try {
                val channelJson = requestYouTubeJson(
                    "https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics,contentDetails&mine=true",
                    token
                )
                val channelItems = channelJson.optJSONArray("items")
                    ?: throw IllegalStateException("YouTube channel পাওয়া যায়নি।")
                if (channelItems.length() == 0) {
                    throw IllegalStateException("এই Google account-এ YouTube channel পাওয়া যায়নি।")
                }
                val channel = channelItems.getJSONObject(0)
                val snippet = channel.optJSONObject("snippet") ?: JSONObject()
                val stats = channel.optJSONObject("statistics") ?: JSONObject()
                val content = channel.optJSONObject("contentDetails") ?: JSONObject()
                val related = content.optJSONObject("relatedPlaylists") ?: JSONObject()
                val uploadsPlaylist = related.optString("uploads")

                val dashboard = StringBuilder()
                    .append("Channel: ").append(snippet.optString("title", "YouTube Channel"))
                    .append("\nSubscribers: ").append(stats.optString("subscriberCount", "Hidden"))
                    .append("\nTotal views: ").append(stats.optString("viewCount", "—"))
                    .append("\nUploaded videos: ").append(stats.optString("videoCount", "—"))
                    .append("\n\nসর্বশেষ ৫টি ভিডিও:\n")

                if (uploadsPlaylist.isNotBlank()) {
                    val playlistUrl = "https://www.googleapis.com/youtube/v3/playlistItems" +
                        "?part=snippet&playlistId=" +
                        URLEncoder.encode(uploadsPlaylist, "UTF-8") +
                        "&maxResults=5"
                    val playlistJson = requestYouTubeJson(playlistUrl, token)
                    val videos = playlistJson.optJSONArray("items") ?: JSONArray()
                    if (videos.length() == 0) {
                        dashboard.append("কোনো upload পাওয়া যায়নি।")
                    } else {
                        for (i in 0 until videos.length()) {
                            val videoSnippet = videos.getJSONObject(i).optJSONObject("snippet") ?: JSONObject()
                            val title = videoSnippet.optString("title", "Untitled video")
                            val videoId = videoSnippet.optJSONObject("resourceId")
                                ?.optString("videoId").orEmpty()
                            dashboard.append(i + 1).append(". ").append(title)
                            if (videoId.isNotBlank()) dashboard.append("\n   ID: ").append(videoId)
                            dashboard.append("\n")
                        }
                    }
                } else {
                    dashboard.append("Uploads playlist পাওয়া যায়নি।")
                }

                runOnUiThread {
                    channelDashboardText.text = dashboard.toString()
                    status("Channel dashboard update হয়েছে।")
                }
            } catch (e: Exception) {
                status("Dashboard load হয়নি: ${e.message ?: "আবার Connect করুন"}")
            }
        }
    }

    private fun requestYouTubeJson(url: String, token: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 25000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        connection.disconnect()
        if (code !in 200..299) {
            throw IllegalStateException("YouTube API error HTTP $code: ${body.take(240)}")
        }
        return JSONObject(body)
    }

    private fun uploadToYouTube() {
        val uri = selectedVideo
        val title = titleInput.text.toString().trim()
        val description = descriptionInput.text.toString().trim()
        if (uri == null) {
            status("আগে ভিডিও নির্বাচন করুন।")
            return
        }
        if (trimmedVideo == null) {
            status("আগে AI AUTO EDIT সম্পন্ন করুন।")
            return
        }
        if (title.isBlank()) {
            status("AI-generated title review করুন।")
            return
        }
        val token = youtubeAccessToken
        if (token.isNullOrBlank()) {
            status("আগে YouTube Connect করে permission অনুমোদন করুন।")
            return
        }
        val tags = tagsInput.text.toString().split(",").map { it.trim() }.filter { it.isNotBlank() }.take(20)
        val privacy = "private"
        status("YouTube authorization ও upload শুরু হচ্ছে...")
        worker.execute {
            try {
                val uploadFile = trimmedVideo
                val videoId = uploadVideoResumable(
                    token = token,
                    uri = if (uploadFile == null) uri else null,
                    file = uploadFile,
                    title = title.take(100),
                    description = description,
                    tags = tags,
                    privacy = privacy
                )
                var thumbnailStatus = ""
                val thumb = thumbnailFile
                if (thumb != null && !isShortsOutput) {
                    try {
                        uploadThumbnail(token, videoId, thumb)
                        thumbnailStatus = " Thumbnail-ও সেট হয়েছে."
                    } catch (_: Exception) {
                        thumbnailStatus = " ভিডিও আপলোড হয়েছে; custom thumbnail API-তে সেট হয়নি।"
                    }
                }
                status("Upload সফল! Video ID: $videoId.$thumbnailStatus")
            } catch (e: Exception) {
                val message = e.message ?: "আবার চেষ্টা করুন"
                if (message.contains("HTTP 401") || message.contains("invalidCredentials", true)) {
                    youtubeAccessToken = null
                    status("YouTube access token মেয়াদ শেষ। Connect আবার চাপুন।")
                } else {
                    status("Upload হয়নি: $message")
                }
            }
        }
    }

    private fun uploadVideoResumable(
        token: String,
        uri: Uri?,
        file: File?,
        title: String,
        description: String,
        tags: List<String>,
        privacy: String
    ): String {
        val size: Long
        val mime: String
        if (file != null) {
            size = file.length()
            mime = "video/mp4"
        } else {
            val videoUri = uri ?: throw IllegalStateException("Video missing")
            size = contentResolver.openAssetFileDescriptor(videoUri, "r")?.use { afd ->
                if (afd.length >= 0) afd.length else afd.parcelFileDescriptor.statSize
            } ?: -1L
            mime = contentResolver.getType(videoUri) ?: "video/mp4"
        }
        if (size <= 0) throw IllegalStateException("ভিডিওর file size পড়া যায়নি; ফোনে save করা ভিডিও নিন।")

        val body = JSONObject()
            .put("snippet", JSONObject()
                .put("title", title)
                .put("description", description)
                .put("tags", JSONArray(tags))
                .put("categoryId", "20"))
            .put("status", JSONObject().put("privacyStatus", privacy))

        val initUrl = URL("https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
        val init = (initUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 30000
            readTimeout = 30000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("X-Upload-Content-Length", size.toString())
            setRequestProperty("X-Upload-Content-Type", mime)
        }
        init.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val initCode = init.responseCode
        val uploadUrl = init.getHeaderField("Location")
        val initError = if (initCode !in 200..299) {
            (init.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $initCode")
        } else ""
        init.disconnect()
        if (initCode !in 200..299 || uploadUrl.isNullOrBlank()) {
            throw IllegalStateException("YouTube upload session error: $initError")
        }

        val put = (URL(uploadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            connectTimeout = 30000
            readTimeout = 0
            setFixedLengthStreamingMode(size)
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", mime)
        }
        val input: InputStream = if (file != null) {
            file.inputStream()
        } else {
            contentResolver.openInputStream(uri!!) ?: throw IllegalStateException("ভিডিও পড়া যাচ্ছে না")
        }
        input.use { source ->
            put.outputStream.use { sink ->
                val buffer = ByteArray(1024 * 1024)
                var sent = 0L
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    sink.write(buffer, 0, count)
                    sent += count
                    val percent = ((sent * 100) / size).toInt()
                    if (percent % 10 == 0) status("YouTube upload: $percent%")
                }
            }
        }
        val code = put.responseCode
        val responseText = (if (code in 200..299) put.inputStream else put.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        put.disconnect()
        if (code !in 200..299) throw IllegalStateException("YouTube upload error HTTP $code: ${responseText.take(400)}")
        return JSONObject(responseText).optString("id").ifBlank {
            throw IllegalStateException("Upload হয়েছে, কিন্তু video ID পাওয়া যায়নি")
        }
    }

    private fun uploadThumbnail(token: String, videoId: String, file: File) {
        val url = URL(
            "https://www.googleapis.com/upload/youtube/v3/thumbnails/set?videoId=" +
                URLEncoder.encode(videoId, "UTF-8") + "&uploadType=media"
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 30000
            readTimeout = 30000
            setFixedLengthStreamingMode(file.length())
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "image/jpeg")
        }
        file.inputStream().use { input ->
            conn.outputStream.use { output -> input.copyTo(output) }
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            val error = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
            conn.disconnect()
            throw IllegalStateException(error)
        }
        conn.inputStream.close()
        conn.disconnect()
    }

    override fun onDestroy() {
        previewPlayerView.player = null
        previewPlayer?.release()
        previewPlayer = null
        worker.shutdown()
        super.onDestroy()
    }
}
