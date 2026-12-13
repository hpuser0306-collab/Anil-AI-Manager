package com.anil.aimanager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import android.os.Environment
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {

    companion object {
        private const val YOUTUBE_SCOPE = "https://www.googleapis.com/auth/youtube.upload"
        private const val YOUTUBE_READ_SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
        private const val REQUEST_AUTH_RESOLUTION = 701
    }

    private val worker = Executors.newSingleThreadExecutor()
    private var selectedVideo: Uri? = null
    private var trimmedVideo: File? = null
    private var thumbnailFile: File? = null
    private var signedInAccount: GoogleSignInAccount? = null
    private var exportedVideoUri: Uri? = null
    private var previewPlayer: ExoPlayer? = null

    private lateinit var previewPlayerView: PlayerView
    private lateinit var selectedText: TextView
    private lateinit var statusText: TextView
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

    private val videoPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedVideo = uri
            trimmedVideo = null
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
            selectedText.text = "নির্বাচিত: ${displayName(uri)}"
            setupVideoPreview(uri)
            status("ভিডিও নেওয়া হয়েছে। Preview দেখে Trim/Export সেট করুন।")
        }
    }

    private val signInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            signedInAccount = task.getResult(ApiException::class.java)
            youtubeAccountText.text = "YouTube: ${signedInAccount?.email ?: "Connected"}"
            status("YouTube account সংযুক্ত হয়েছে।")
        } catch (e: Exception) {
            status("YouTube সংযোগ হয়নি: ${e.message ?: "আবার চেষ্টা করুন"}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        signedInAccount = GoogleSignIn.getLastSignedInAccount(this)
        buildScreen()
        signedInAccount?.let {
            youtubeAccountText.text = "YouTube: ${it.email ?: "Connected"}"
        }
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 28)
            setBackgroundColor(Color.rgb(12, 17, 29))
        }
        val scroll = ScrollView(this).apply { addView(page) }

        page.addView(label("ANIL AI MANAGER PRO", 25f, Color.WHITE, true))
        page.addView(label("ভিডিও → Thumbnail → SEO → YouTube", 14f, Color.LTGRAY))
        page.addView(gap(16))

        page.addView(button("১. ফোন থেকে ভিডিও নির্বাচন", Color.rgb(35, 105, 210)) {
            videoPicker.launch(arrayOf("video/*"))
        })
        selectedText = label("এখনো ভিডিও নির্বাচন করা হয়নি", 14f, Color.WHITE)
        page.addView(selectedText)

        previewPlayerView = PlayerView(this).apply {
            useController = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                220
            ).apply { topMargin = 8; bottomMargin = 12 }
        }
        page.addView(previewPlayerView)

        page.addView(label("ভিডিওর বিষয় / কী ঘটেছে", 14f, Color.LTGRAY, true))
        topicInput = edit("যেমন: Free Fire funny gameplay, clutch, comedy")
        page.addView(topicInput)

        page.addView(label("Gemini API Key (ঐচ্ছিক — AI SEO)", 14f, Color.LTGRAY, true))
        geminiKeyInput = edit("API key এখানে দিন")
        geminiKeyInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        page.addView(geminiKeyInput)

        page.addView(button("২. AUTO PREPARE — Thumbnail + SEO", Color.rgb(0, 150, 115)) {
            prepareContent()
        })

        page.addView(label("তৈরি হওয়া YouTube Title", 14f, Color.LTGRAY, true))
        titleInput = edit("ভিডিওর Title")
        page.addView(titleInput)

        page.addView(label("Description", 14f, Color.LTGRAY, true))
        descriptionInput = edit("ভিডিওর Description", multiline = true)
        page.addView(descriptionInput)

        page.addView(label("Tags — কমা দিয়ে আলাদা", 14f, Color.LTGRAY, true))
        tagsInput = edit("Free Fire, Bangla Gaming, Anil Roy")
        page.addView(tagsInput)

        page.addView(thumbnailPreview().also { thumbnailPreview = it })
        page.addView(button("SEO কপি করুন", Color.rgb(65, 75, 95)) {
            val all = "TITLE\n${titleInput.text}\n\nDESCRIPTION\n${descriptionInput.text}\n\nTAGS\n${tagsInput.text}"
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("YouTube SEO", all))
            status("SEO কপি হয়েছে।")
        })

        page.addView(label("PRO VIDEO EDITOR", 19f, Color.WHITE, true))
        page.addView(label("Trim • Crop • Rotate • Watermark • Mute • MP4 Export", 13f, Color.LTGRAY))
        page.addView(label("Trim range (seconds)", 14f, Color.LTGRAY, true))
        trimStartInput = edit("শুরু: 0")
        trimStartInput.setText("0")
        page.addView(trimStartInput)
        trimEndInput = edit("শেষের সময়, যেমন 60")
        page.addView(trimEndInput)

        page.addView(label("Aspect / Crop", 14f, Color.LTGRAY, true))
        cropSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("Original", "YouTube 16:9 crop", "Shorts 9:16 crop", "Square 1:1 crop")
            )
        }
        page.addView(cropSpinner)

        page.addView(label("Rotate video", 14f, Color.LTGRAY, true))
        rotateSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("0°", "90°", "180°", "270°")
            )
        }
        page.addView(rotateSpinner)

        page.addView(label("Watermark / channel name", 14f, Color.LTGRAY, true))
        watermarkInput = edit("Anil Roy 0.2 (খালি রাখলে watermark হবে না)")
        watermarkInput.setText("Anil Roy 0.2")
        page.addView(watermarkInput)

        page.addView(label("Text overlay / Caption (optional)", 14f, Color.LTGRAY, true))
        captionInput = edit("ভিডিওর ওপর যে লেখা দেখাতে চান")
        page.addView(captionInput)
        page.addView(label("Text overlay position", 14f, Color.LTGRAY, true))
        captionPositionSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("Top", "Center", "Bottom")
            )
            setSelection(2)
        }
        page.addView(captionPositionSpinner)

        page.addView(label("Original audio", 14f, Color.LTGRAY, true))
        muteSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("Keep original audio", "Mute original audio")
            )
        }
        page.addView(muteSpinner)

        page.addView(label("Playback speed", 14f, Color.LTGRAY, true))
        speedSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("0.5x", "0.75x", "1.0x", "1.25x", "1.5x", "2.0x")
            )
            setSelection(2)
        }
        page.addView(speedSpinner)

        page.addView(label("Brightness", 14f, Color.LTGRAY, true))
        brightnessSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("-0.2", "-0.1", "0.0", "+0.1", "+0.2")
            )
            setSelection(2)
        }
        page.addView(brightnessSpinner)

        page.addView(label("Contrast", 14f, Color.LTGRAY, true))
        contrastSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("-0.2", "-0.1", "0.0", "+0.1", "+0.2")
            )
            setSelection(2)
        }
        page.addView(contrastSpinner)

        page.addView(label("Output frame rate (maximum)", 14f, Color.LTGRAY, true))
        frameRateSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("Source FPS", "30 FPS max", "60 FPS max")
            )
        }
        page.addView(frameRateSpinner)

        page.addView(button("EXPORT EDITED MP4", Color.rgb(95, 75, 175)) {
            trimVideo()
        })
        page.addView(button("সম্পাদিত ভিডিও খুলুন", Color.rgb(55, 90, 120)) {
            val uri = exportedVideoUri
            if (uri == null) {
                status("আগে EXPORT EDITED MP4 সম্পন্ন করুন।")
            } else {
                try {
                    startActivity(
                        Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri, "video/mp4")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    )
                } catch (e: Exception) {
                    status("ভিডিও খোলা যায়নি: ${e.message ?: "Gallery থেকে খুলুন"}")
                }
            }
        })

        page.addView(label("YouTube privacy", 14f, Color.LTGRAY, true))
        privacySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("Private", "Unlisted", "Public")
            )
        }
        page.addView(privacySpinner)
        youtubeAccountText = label("YouTube: সংযুক্ত নয়", 14f, Color.WHITE)
        page.addView(youtubeAccountText)
        page.addView(button("৩. YouTube account Connect", Color.rgb(180, 85, 35)) {
            connectYouTube()
        })
        page.addView(button("Channel Dashboard + Latest Videos", Color.rgb(45, 105, 135)) {
            loadYouTubeDashboard()
        })
        channelDashboardText = label("Channel dashboard এখনো load করা হয়নি।", 13f, Color.LTGRAY)
        page.addView(channelDashboardText)
        page.addView(button("৪. YouTube-এ Upload", Color.rgb(205, 45, 65)) {
            uploadToYouTube()
        })

        statusText = label("Ready", 14f, Color.rgb(150, 220, 180))
        page.addView(gap(8))
        page.addView(statusText)
        page.addView(label(
            "নোট: AI SEO-এর জন্য Gemini API key এবং YouTube upload-এর জন্য Google Cloud OAuth/API setup লাগবে।",
            12f, Color.LTGRAY
        ))
        setContentView(scroll)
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
            setBackgroundColor(color)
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
        runOnUiThread { statusText.text = message }
    }

    private fun displayName(uri: Uri): String {
        return contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else "Video"
        } ?: "Video"
    }

    private fun prepareContent() {
        val uri = selectedVideo
        if (uri == null) {
            status("আগে ভিডিও নির্বাচন করুন।")
            return
        }
        status("Thumbnail ও SEO তৈরি হচ্ছে...")
        val topic = topicInput.text.toString().trim()
        val key = geminiKeyInput.text.toString().trim()
        worker.execute {
            try {
                val thumb = createThumbnail(uri, topic)
                thumbnailFile = thumb
                val seo = if (key.isNotBlank()) {
                    try {
                        generateGeminiSeo(key, topic, displayName(uri))
                    } catch (e: Exception) {
                        status("Gemini কাজ করেনি; Offline SEO তৈরি হচ্ছে।")
                        localSeo(topic, displayName(uri))
                    }
                } else {
                    localSeo(topic, displayName(uri))
                }
                runOnUiThread {
                    thumbnailPreview.setImageBitmap(BitmapFactory.decodeFile(thumb.absolutePath))
                    thumbnailPreview.visibility = View.VISIBLE
                    titleInput.setText(seo.optString("title"))
                    descriptionInput.setText(seo.optString("description"))
                    tagsInput.setText(joinJsonArray(seo.optJSONArray("tags")))
                    if (key.isBlank()) {
                        status("Thumbnail + Offline SEO তৈরি হয়েছে। AI SEO-এর জন্য Gemini key দিন।")
                    } else {
                        status("Thumbnail + SEO তৈরি হয়েছে।")
                    }
                }
            } catch (e: Exception) {
                status("কাজ হয়নি: ${e.message ?: "ভিডিওটি আবার নির্বাচন করুন"}")
            }
        }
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
        val key = URLEncoder.encode(apiKey, "UTF-8")
        val listUrl = URL("https://generativelanguage.googleapis.com/v1beta/models?key=$key")
        val listConn = (listUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 20000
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
            You are a YouTube SEO editor for the channel Anil Roy 0.2.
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
            "https://generativelanguage.googleapis.com/v1beta/$model:generateContent?key=$key"
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 25000
            readTimeout = 45000
            setRequestProperty("Content-Type", "application/json")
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

    private fun createThumbnail(uri: Uri, topic: String): File {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(this, uri)
            val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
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

    private fun trimVideo() {
        val uri = selectedVideo
        if (uri == null) {
            status("আগে ভিডিও নির্বাচন করুন।")
            return
        }
        val startMs = (trimStartInput.text.toString().toLongOrNull() ?: 0L) * 1000L
        val endSec = trimEndInput.text.toString().toLongOrNull()
        if (endSec == null || endSec * 1000L <= startMs) {
            status("Trim শেষের সময় শুরু থেকে বেশি দিন।")
            return
        }
        status("Video trim export শুরু হয়েছে...")
        val output = File(cacheDir, "anil_edited_${System.currentTimeMillis()}.mp4")
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endSec * 1000L)
                    .build()
            ).build()

        val videoEffects = mutableListOf<androidx.media3.common.Effect>()
        val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
        val rotation = when (rotateSpinner.selectedItemPosition) {
            1 -> 90f
            2 -> 180f
            3 -> 270f
            else -> 0f
        }
        if (rotation != 0f) {
            videoEffects.add(
                ScaleAndRotateTransformation.Builder()
                    .setRotationDegrees(rotation)
                    .build()
            )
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
            val watermarkBitmap = createWatermarkBitmap(watermark)
            videoEffects.add(
                OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(watermarkBitmap)))
            )
        }

        val caption = captionInput.text.toString().trim()
        if (caption.isNotBlank()) {
            val captionBitmap = createCaptionBitmap(caption, captionPositionSpinner.selectedItemPosition)
            videoEffects.add(
                OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(captionBitmap)))
            )
        }

        val speed = speedSpinner.selectedItem.toString()
            .removeSuffix("x").toFloatOrNull() ?: 1f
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

        val editedItemBuilder = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(audioProcessors, videoEffects))

        when (frameRateSpinner.selectedItemPosition) {
            1 -> editedItemBuilder.setFrameRate(30)
            2 -> editedItemBuilder.setFrameRate(60)
        }

        if (muteSpinner.selectedItemPosition == 1) {
            editedItemBuilder.setRemoveAudio(true)
        }
        val editedItem = editedItemBuilder.build()

        val transformer = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    trimmedVideo = output
                    try {
                        exportedVideoUri = saveExportToGallery(output)
                        status("Export সম্পন্ন! Edited MP4 ফোনের Movies/Anil AI Manager ফোল্ডারে সেভ হয়েছে।")
                    } catch (e: Exception) {
                        status("Export সম্পন্ন, কিন্তু Gallery-তে সেভ হয়নি: ${e.message ?: "ফাইল app storage-এ আছে"}")
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    status("Trim error: ${exportException.message}")
                }
            }).build()
        transformer.start(editedItem, output.absolutePath)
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
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(YOUTUBE_SCOPE), Scope(YOUTUBE_READ_SCOPE))
            .build()
        signInLauncher.launch(GoogleSignIn.getClient(this, options).signInIntent)
    }

    private fun loadYouTubeDashboard() {
        val account = signedInAccount ?: GoogleSignIn.getLastSignedInAccount(this)
        if (account?.account == null) {
            status("আগে YouTube account Connect করুন।")
            return
        }
        status("YouTube Channel Dashboard load হচ্ছে...")
        worker.execute {
            try {
                @Suppress("DEPRECATION")
                val token = GoogleAuthUtil.getToken(
                    this,
                    account.account!!,
                    "oauth2:$YOUTUBE_SCOPE $YOUTUBE_READ_SCOPE"
                )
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
            } catch (e: UserRecoverableAuthException) {
                runOnUiThread {
                    val intent = e.intent
                    if (intent != null) startActivityForResult(intent, REQUEST_AUTH_RESOLUTION)
                    status("YouTube Read-only permission অনুমোদন করুন, তারপর Dashboard চাপুন।")
                }
            } catch (e: Exception) {
                status("Dashboard load হয়নি: ${e.message ?: "আবার account Connect করুন"}")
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
        if (title.isBlank()) {
            status("আগে Auto Prepare করুন অথবা Title লিখুন।")
            return
        }
        val account = signedInAccount ?: GoogleSignIn.getLastSignedInAccount(this)
        if (account?.account == null) {
            status("আগে YouTube account Connect করুন।")
            return
        }
        val tags = tagsInput.text.toString().split(",").map { it.trim() }.filter { it.isNotBlank() }.take(20)
        val privacy = when (privacySpinner.selectedItemPosition) {
            1 -> "unlisted"
            2 -> "public"
            else -> "private"
        }
        status("YouTube authorization ও upload শুরু হচ্ছে...")
        worker.execute {
            try {
                @Suppress("DEPRECATION")
                val token = GoogleAuthUtil.getToken(
                    this,
                    account.account!!,
                    "oauth2:$YOUTUBE_SCOPE"
                )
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
                if (thumb != null) {
                    try {
                        uploadThumbnail(token, videoId, thumb)
                        thumbnailStatus = " Thumbnail-ও সেট হয়েছে."
                    } catch (_: Exception) {
                        thumbnailStatus = " ভিডিও আপলোড হয়েছে; custom thumbnail API-তে সেট হয়নি।"
                    }
                }
                status("Upload সফল! Video ID: $videoId.$thumbnailStatus")
            } catch (e: UserRecoverableAuthException) {
                runOnUiThread {
                    val permissionIntent = e.intent
                    if (permissionIntent != null) {
                        startActivityForResult(permissionIntent, REQUEST_AUTH_RESOLUTION)
                    } else {
                        status("Google permission পাওয়া যায়নি; YouTube account আবার Connect করুন।")
                    }
                }
                status("Google permission অনুমোদন করুন, তারপর Upload চাপুন।")
            } catch (e: Exception) {
                status("Upload হয়নি: ${e.message ?: "আবার চেষ্টা করুন"}")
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
        if (code !in 200..299) throw IllegalStateException("YouTube upload error HTTP $code")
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
