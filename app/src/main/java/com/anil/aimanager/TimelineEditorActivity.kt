package com.anil.aimanager

import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import android.app.AlertDialog
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class TimelineEditorActivity : ComponentActivity() {

    private data class Clip(
        val uri: Uri,
        val name: String,
        val durationMs: Long,
        var startMs: Long = 0L,
        var endMs: Long = durationMs
    )

    private val clips = mutableListOf<Clip>()
    private var musicTrack: Uri? = null
    private var musicTrackName: String = ""
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var clipList: LinearLayout
    private lateinit var statusView: TextView
    private lateinit var playerView: PlayerView
    private lateinit var ratioSpinner: Spinner
    private lateinit var rotationSpinner: Spinner
    private lateinit var speedSpinner: Spinner
    private lateinit var brightnessSpinner: Spinner
    private lateinit var contrastSpinner: Spinner
    private lateinit var musicVolumeSpinner: Spinner
    private lateinit var musicStatusView: TextView
    private lateinit var captionInput: EditText
    private lateinit var watermarkInput: EditText
    private var player: ExoPlayer? = null
    private var exporting = false

    private val audioPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(
                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) { }
        musicTrack = uri
        musicTrackName = displayName(uri)
        if (::musicStatusView.isInitialized) musicStatusView.text = "BGM TRACK: $musicTrackName"
        setStatus("Background music track যোগ হয়েছে। Export করলে main video audio-এর সঙ্গে mix হবে।")
    }

    private val videoPicker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { selected ->
        if (selected.isNullOrEmpty()) return@registerForActivityResult
        val fresh = selected.filter { uri -> clips.none { it.uri == uri } }
        if (fresh.isEmpty()) {
            setStatus("এই ভিডিওগুলো ইতিমধ্যে timeline-এ আছে।")
            return@registerForActivityResult
        }
        fresh.forEach { uri ->
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
        }
        setStatus("ভিডিও timeline-এ যোগ হচ্ছে...")
        worker.execute {
            val imported = fresh.mapNotNull { uri ->
                try {
                    val retriever = MediaMetadataRetriever()
                    retriever.setDataSource(this, uri)
                    val duration = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION
                    )?.toLongOrNull() ?: 0L
                    retriever.release()
                    if (duration <= 0L) null else Clip(
                        uri = uri,
                        name = displayName(uri),
                        durationMs = duration
                    )
                } catch (_: Exception) {
                    null
                }
            }
            runOnUiThread {
                clips.addAll(imported)
                refreshTimeline()
                setStatus(
                    if (imported.isEmpty()) "ভিডিও duration পড়া যায়নি। অন্য MP4 ভিডিও চেষ্টা করুন।"
                    else "${imported.size}টি ভিডিও timeline-এ যোগ হয়েছে। ক্লিপ সাজিয়ে Export চাপুন।"
                )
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

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 14, 16, 22)
            setBackgroundColor(Color.rgb(7, 12, 24))
        }
        val scroll = ScrollView(this).apply { addView(root) }

        root.addView(label("ANIL AI STUDIO  /  TIMELINE", 20f, Color.WHITE, true))
        root.addView(label(
            "Multi-clip editor • সাজান, trim করুন, preview দেখুন এবং MP4 export করুন",
            12f, Color.rgb(145, 190, 230)
        ))

        playerView = PlayerView(this).apply {
            useController = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 205
            ).apply { topMargin = 12; bottomMargin = 12 }
        }
        root.addView(playerView)

        root.addView(actionButton("＋  একসঙ্গে একাধিক ভিডিও যোগ করুন", Color.rgb(0, 145, 112)) {
            videoPicker.launch(arrayOf("video/*"))
        })
        root.addView(label("PRIMARY VIDEO TRACK", 12f, Color.rgb(105, 183, 255), true))
        clipList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.rgb(16, 25, 42), 16)
            setPadding(10, 8, 10, 8)
        }
        root.addView(clipList)

        root.addView(label("AUDIO TRACK  /  BACKGROUND MUSIC", 12f, Color.rgb(105, 183, 255), true))
        musicStatusView = label("BGM TRACK: None selected", 12f, Color.rgb(155, 199, 237))
        root.addView(musicStatusView)
        root.addView(actionButton("♫  ADD BACKGROUND MUSIC  •  AUDIO FILE", Color.rgb(77, 91, 160)) {
            audioPicker.launch(arrayOf("audio/*"))
        })
        root.addView(actionButton("REMOVE BACKGROUND MUSIC", Color.rgb(105, 60, 70)) {
            musicTrack = null
            musicTrackName = ""
            musicStatusView.text = "BGM TRACK: None selected"
            setStatus("Background music track remove হয়েছে।")
        })
        root.addView(label("Music volume (original video audio stays enabled)", 11f, Color.LTGRAY))
        musicVolumeSpinner = spinner(listOf("10%", "20%", "30%", "40%", "50%", "65%", "80%", "100%"), 1)
        root.addView(musicVolumeSpinner)

        root.addView(label("PROJECT-WIDE EDITS", 12f, Color.rgb(105, 183, 255), true))
        ratioSpinner = spinner(listOf("Original ratio", "YouTube 16:9", "Shorts 9:16", "Square 1:1"))
        rotationSpinner = spinner(listOf("Rotate 0°", "Rotate 90°", "Rotate 180°", "Rotate 270°"))
        speedSpinner = spinner(listOf("Speed 0.5x", "Speed 0.75x", "Speed 1.0x", "Speed 1.25x", "Speed 1.5x", "Speed 2.0x"), 2)
        brightnessSpinner = spinner(listOf("Brightness -0.2", "Brightness -0.1", "Brightness 0.0", "Brightness +0.1", "Brightness +0.2"), 2)
        contrastSpinner = spinner(listOf("Contrast -0.2", "Contrast -0.1", "Contrast 0.0", "Contrast +0.1", "Contrast +0.2"), 2)
        root.addView(ratioSpinner)
        root.addView(rotationSpinner)
        root.addView(speedSpinner)
        root.addView(brightnessSpinner)
        root.addView(contrastSpinner)
        captionInput = edit("Optional caption overlay")
        watermarkInput = edit("Watermark (optional)").apply { setText("Anil Roy 0.2") }
        root.addView(captionInput)
        root.addView(watermarkInput)

        root.addView(actionButton("EXPORT TIMELINE  •  MP4", Color.rgb(0, 155, 119)) {
            exportTimeline()
        })
        statusView = label("Ready — প্রথমে এক বা একাধিক ভিডিও যোগ করুন।", 13f, Color.rgb(140, 231, 188), true)
        root.addView(statusView)
        root.addView(actionButton("←  MAIN AI STUDIO", Color.rgb(48, 70, 102)) {
            finish()
        })
        setContentView(scroll)
        refreshTimeline()
    }

    private fun refreshTimeline() {
        clipList.removeAllViews()
        if (clips.isEmpty()) {
            clipList.addView(label("এখনো কোনো clip যোগ করা হয়নি।", 13f, Color.LTGRAY))
            return
        }
        clips.forEachIndexed { index, clip ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(10, 8, 10, 10)
                background = rounded(Color.rgb(27, 40, 62), 12)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 8 }
            }
            card.addView(label(
                "${index + 1}. ${clip.name}",
                13f, Color.WHITE, true
            ))
            card.addView(label(
                "IN ${seconds(clip.startMs)}s   •   OUT ${seconds(clip.endMs)}s   •   ${seconds(clip.endMs - clip.startMs)}s",
                11f, Color.rgb(155, 199, 237)
            ))
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(smallButton("Preview", index) { previewClip(index) })
            actions.addView(smallButton("Trim", index) { editTrim(index) })
            actions.addView(smallButton("↑", index, enabled = index > 0) { moveClip(index, index - 1) })
            actions.addView(smallButton("↓", index, enabled = index < clips.lastIndex) { moveClip(index, index + 1) })
            actions.addView(smallButton("Remove", index) {
                clips.removeAt(index)
                refreshTimeline()
                setStatus("Clip remove হয়েছে।")
            })
            card.addView(actions)
            clipList.addView(card)
        }
    }

    private fun previewClip(index: Int) {
        val clip = clips.getOrNull(index) ?: return
        val item = MediaItem.Builder()
            .setUri(clip.uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.startMs)
                    .setEndPositionMs(clip.endMs)
                    .build()
            )
            .build()
        val active = player ?: ExoPlayer.Builder(this).build().also {
            player = it
            playerView.player = it
        }
        active.setMediaItem(item)
        active.prepare()
        active.playWhenReady = true
        setStatus("Preview: ${clip.name}")
    }

    private fun editTrim(index: Int) {
        val clip = clips.getOrNull(index) ?: return
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 8, 18, 4)
        }
        val startField = edit("Start seconds").apply { setText(seconds(clip.startMs)) }
        val endField = edit("End seconds").apply { setText(seconds(clip.endMs)) }
        panel.addView(label("Start ও End সময় সেকেন্ডে দিন", 13f, Color.DKGRAY))
        panel.addView(startField)
        panel.addView(endField)
        AlertDialog.Builder(this)
            .setTitle("Trim: ${clip.name}")
            .setView(panel)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Apply") { _, _ ->
                val start = (startField.text.toString().toLongOrNull() ?: 0L) * 1000L
                val end = (endField.text.toString().toLongOrNull() ?: seconds(clip.durationMs).toLong()) * 1000L
                if (start < 0L || end > clip.durationMs || end <= start) {
                    setStatus("Trim range ভুল। 0 থেকে ${seconds(clip.durationMs)} সেকেন্ডের মধ্যে দিন।")
                } else {
                    clip.startMs = start
                    clip.endMs = end
                    refreshTimeline()
                    setStatus("Trim range update হয়েছে।")
                }
            }
            .show()
    }

    private fun moveClip(from: Int, to: Int) {
        if (from !in clips.indices || to !in clips.indices) return
        val item = clips.removeAt(from)
        clips.add(to, item)
        refreshTimeline()
        setStatus("Timeline order update হয়েছে।")
    }

    private fun exportTimeline() {
        if (exporting) return
        if (clips.isEmpty()) {
            setStatus("Export-এর আগে ভিডিও যোগ করুন।")
            return
        }
        val editedItems = try {
            clips.map { clip ->
                val mediaItem = MediaItem.Builder()
                    .setUri(clip.uri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clip.startMs)
                            .setEndPositionMs(clip.endMs)
                            .build()
                    )
                    .build()
                EditedMediaItem.Builder(mediaItem)
                    .setEffects(buildEffects())
                    .build()
            }
        } catch (e: Exception) {
            setStatus("Edit settings apply হয়নি: ${e.message ?: "settings পরীক্ষা করুন"}")
            return
        }
        exporting = true
        setStatus("Timeline render হচ্ছে — ${editedItems.size}টি clip এক MP4-তে জোড়া হচ্ছে...")
        val mainSequence = EditedMediaItemSequence.withAudioAndVideoFrom(editedItems)
        val sequences = mutableListOf(mainSequence)
        val selectedMusic = musicTrack
        if (selectedMusic != null) {
            val musicGain = listOf(0.10f, 0.20f, 0.30f, 0.40f, 0.50f, 0.65f, 0.80f, 1.0f)
                .getOrElse(musicVolumeSpinner.selectedItemPosition) { 0.20f }
            val gainProcessor = GainProcessor(object : GainProcessor.GainProvider {
                override fun getGainFactorAtSamplePosition(samplePosition: Long, sampleRate: Int): Float = musicGain
                override fun isUnityUntil(samplePosition: Long, sampleRate: Int): Long = C.TIME_UNSET
            })
            val musicItem = EditedMediaItem.Builder(MediaItem.fromUri(selectedMusic))
                .setRemoveVideo(true)
                .setEffects(Effects(listOf(gainProcessor), emptyList()))
                .build()
            val musicSequence = EditedMediaItemSequence.withAudioFrom(listOf(musicItem))
                .buildUpon()
                .setIsLooping(true)
                .build()
            sequences.add(musicSequence)
        }
        val composition = Composition.Builder(sequences).build()
        val output = File(cacheDir, "anil_timeline_${System.currentTimeMillis()}.mp4")
        val transformer = Transformer.Builder(this)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    exporting = false
                    worker.execute {
                        try {
                            val saved = saveExport(output)
                            runOnUiThread {
                                setStatus("Export সফল। MP4 save হয়েছে: $saved")
                                Toast.makeText(this@TimelineEditorActivity, "MP4 export complete", Toast.LENGTH_LONG).show()
                            }
                        } catch (e: Exception) {
                            runOnUiThread {
                                setStatus("MP4 render হয়েছে, কিন্তু save হয়নি: ${e.message ?: "storage error"}")
                            }
                        } finally {
                            output.delete()
                        }
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    exporting = false
                    output.delete()
                    setStatus("Export error ${exportException.errorCode}: ${exportException.message ?: "unsupported media or codec"}")
                }
            })
            .build()
        try {
            transformer.start(composition, output.absolutePath)
        } catch (e: Exception) {
            exporting = false
            output.delete()
            setStatus("Export শুরু হয়নি: ${e.message ?: "একবার আবার চেষ্টা করুন"}")
        }
    }

    private fun buildEffects(): Effects {
        val video = mutableListOf<androidx.media3.common.Effect>()
        val audio = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
        when (rotationSpinner.selectedItemPosition) {
            1 -> video.add(ScaleAndRotateTransformation.Builder().setRotationDegrees(90f).build())
            2 -> video.add(ScaleAndRotateTransformation.Builder().setRotationDegrees(180f).build())
            3 -> video.add(ScaleAndRotateTransformation.Builder().setRotationDegrees(270f).build())
        }
        when (ratioSpinner.selectedItemPosition) {
            1 -> video.add(Crop(-1f, 1f, -0.5625f, 0.5625f))
            2 -> video.add(Crop(-0.3164f, 0.3164f, -1f, 1f))
            3 -> video.add(Crop(-0.75f, 0.75f, -0.75f, 0.75f))
        }
        val brightness = brightnessSpinner.selectedItemPosition - 2
        if (brightness != 0) video.add(Brightness(brightness * 0.1f))
        val contrast = contrastSpinner.selectedItemPosition - 2
        if (contrast != 0) video.add(Contrast(contrast * 0.1f))
        val caption = captionInput.text.toString().trim()
        if (caption.isNotBlank()) {
            video.add(OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(textOverlay(caption)))))
        }
        val watermark = watermarkInput.text.toString().trim()
        if (watermark.isNotBlank()) {
            video.add(OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(textOverlay(watermark)))))
        }
        val speed = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)[speedSpinner.selectedItemPosition]
        if (speed != 1f) {
            val provider = object : SpeedProvider {
                override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
                override fun getSpeed(timeUs: Long): Float = speed
            }
            val effects = Effects.createExperimentalSpeedChangingEffect(provider)
            audio.add(effects.first)
            video.add(effects.second)
        }
        return Effects(audio, video)
    }

    private fun textOverlay(text: String): Bitmap {
        val bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 48f
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD)
            setShadowLayer(5f, 2f, 2f, Color.BLACK)
        }
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 0, 0, 0) }
        canvas.drawRoundRect(70f, 570f, 1210f, 690f, 22f, 22f, bg)
        canvas.drawText(text.take(34), 640f, 650f, paint)
        return bitmap
    }

    private fun saveExport(source: File): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "Anil_Timeline_${System.currentTimeMillis()}.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Anil AI Manager")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gallery entry তৈরি করা যায়নি")
            try {
                contentResolver.openOutputStream(uri, "w")?.use { output ->
                    source.inputStream().use { input -> input.copyTo(output) }
                } ?: throw IllegalStateException("Gallery output stream পাওয়া যায়নি")
                contentResolver.update(uri, ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }, null, null)
                return uri.toString()
            } catch (e: Exception) {
                contentResolver.delete(uri, null, null)
                throw e
            }
        }
        val folder = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
        val target = File(folder, "Anil_Timeline_${System.currentTimeMillis()}.mp4")
        source.inputStream().use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        return target.absolutePath
    }

    private fun displayName(uri: Uri): String {
        return contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else "Video"
        } ?: "Video"
    }

    private fun seconds(ms: Long): String = (ms / 1000L).toString()

    private fun spinner(items: List<String>, selected: Int = 0): Spinner =
        Spinner(this).apply {
            adapter = ArrayAdapter(
                this@TimelineEditorActivity,
                android.R.layout.simple_spinner_dropdown_item,
                items
            )
            setSelection(selected)
            background = rounded(Color.rgb(31, 42, 61), 10)
        }

    private fun edit(hintText: String): EditText = EditText(this).apply {
        hint = hintText
        setTextColor(Color.WHITE)
        setHintTextColor(Color.LTGRAY)
        setPadding(12, 8, 12, 8)
        background = rounded(Color.rgb(35, 43, 59), 10)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 8 }
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 7, 0, 7)
        }

    private fun actionButton(text: String, color: Int, action: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(color, 14)
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6; bottomMargin = 10 }
        }

    private fun smallButton(text: String, index: Int, enabled: Boolean = true, action: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 10f
            isEnabled = enabled
            minWidth = 0
            setPadding(4, 4, 4, 4)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { if (enabled) action() }
        }

    private fun rounded(color: Int, radiusDp: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusDp * resources.displayMetrics.density
        }

    private fun setStatus(message: String) {
        runOnUiThread {
            if (::statusView.isInitialized) statusView.text = message
        }
    }

    override fun onDestroy() {
        playerView.player = null
        player?.release()
        player = null
        worker.shutdown()
        super.onDestroy()
    }
}
