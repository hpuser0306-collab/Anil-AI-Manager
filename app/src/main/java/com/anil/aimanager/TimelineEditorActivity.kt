package com.anil.aimanager

import android.content.ContentValues
import android.content.ClipData
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import android.widget.ImageView
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import android.app.AlertDialog
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.OverlaySettings
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.ToInt16PcmAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.Crop
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.VideoEncoderSettings
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import java.io.File
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class TimelineEditorActivity : ComponentActivity() {

    private data class Clip(
        val uri: Uri,
        val name: String,
        val durationMs: Long,
        var startMs: Long = 0L,
        var endMs: Long = durationMs,
        val thumbnail: Bitmap? = null
    )

    private val clips = mutableListOf<Clip>()
    private data class ClipState(
        val uri: Uri, val name: String, val durationMs: Long,
        val startMs: Long, val endMs: Long, val thumbnail: Bitmap?
    )
    private val undoHistory = ArrayDeque<List<ClipState>>()
    private val redoHistory = ArrayDeque<List<ClipState>>()
    private val historyLimit = 40

    private fun captureClipState(): List<ClipState> = clips.map {
        ClipState(it.uri, it.name, it.durationMs, it.startMs, it.endMs, it.thumbnail)
    }

    private fun recordHistory() {
        undoHistory.addLast(captureClipState())
        while (undoHistory.size > historyLimit) undoHistory.removeFirst()
        redoHistory.clear()
    }

    private fun restoreClipState(state: List<ClipState>) {
        clips.clear()
        state.forEach { clips.add(Clip(it.uri, it.name, it.durationMs, it.startMs, it.endMs, it.thumbnail)) }
        refreshTimeline()
    }

    private fun undoEdit() {
        if (undoHistory.isEmpty()) { setStatus("Undo করার মতো edit নেই।"); return }
        redoHistory.addLast(captureClipState())
        restoreClipState(undoHistory.removeLast())
        setStatus("সর্বশেষ timeline edit Undo হয়েছে।")
    }

    private fun redoEdit() {
        if (redoHistory.isEmpty()) { setStatus("Redo করার মতো edit নেই।"); return }
        undoHistory.addLast(captureClipState())
        restoreClipState(redoHistory.removeLast())
        setStatus("Timeline edit Redo হয়েছে।")
    }

    private fun splitClip(index: Int) {
        val clip = clips.getOrNull(index) ?: return
        val midpoint = clip.startMs + (clip.endMs - clip.startMs) / 2L
        if (midpoint - clip.startMs < 500L || clip.endMs - midpoint < 500L) {
            setStatus("Split করতে clip-এর দুই পাশে অন্তত 0.5 সেকেন্ড থাকতে হবে।")
            return
        }
        recordHistory()
        val second = Clip(clip.uri, clip.name + " (Split 2)", clip.durationMs, midpoint, clip.endMs, clip.thumbnail)
        clip.endMs = midpoint
        clips.add(index + 1, second)
        refreshTimeline()
        setStatus("Clip দুই ভাগে Split হয়েছে।")
    }

    private fun duplicateClip(index: Int) {
        val clip = clips.getOrNull(index) ?: return
        recordHistory()
        clips.add(index + 1, Clip(
            clip.uri, clip.name + " (Copy)", clip.durationMs,
            clip.startMs, clip.endMs, clip.thumbnail
        ))
        refreshTimeline()
        setStatus("Clip duplicate হয়েছে।")
    }
    private lateinit var projectStore: ProjectStore
    private lateinit var projectId: String
    private var projectTitle: String = "Untitled project"
    private data class AudioTrack(
        val uri: Uri,
        val name: String,
        var gainIndex: Int = 1,
        var waveform: FloatArray = FloatArray(0),
        var analyzing: Boolean = false
    )
    private val audioTracks = mutableListOf<AudioTrack>()
    private val subtitleCues = mutableListOf<SubtitleCue>()
    private var overlayImageUri: Uri? = null
    private var overlayImageBitmap: Bitmap? = null
    private var overlayImageStartMs: Long = 0L
    private var overlayImageEndMs: Long = -1L
    private val transientOverlayBitmaps = mutableListOf<Bitmap>()
    private lateinit var overlayImageStatus: TextView
    private lateinit var overlayImageStartInput: EditText
    private lateinit var overlayImageEndInput: EditText
    private lateinit var overlayImagePositionSpinner: Spinner
    private lateinit var overlayImageSizeSpinner: Spinner
    private lateinit var overlayImageOpacitySpinner: Spinner
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var clipList: LinearLayout
    private lateinit var timelineStrip: LinearLayout
    private lateinit var statusView: TextView
    private lateinit var playerView: PlayerView
    private lateinit var timelineSeekBar: SeekBar
    private lateinit var timelineTimeLabel: TextView
    private var previewingFullTimeline = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val playheadTicker = object : Runnable {
        override fun run() {
            updateTimelinePlayhead()
            mainHandler.postDelayed(this, 200L)
        }
    }
    private lateinit var ratioSpinner: Spinner
    private lateinit var rotationSpinner: Spinner
    private lateinit var speedSpinner: Spinner
    private lateinit var brightnessSpinner: Spinner
    private lateinit var contrastSpinner: Spinner
    private lateinit var audioTrackList: LinearLayout
    private lateinit var introTitleInput: EditText
    private lateinit var introSubtitleInput: EditText
    private lateinit var introColorSpinner: Spinner
    private lateinit var captionPositionSpinner: Spinner
    private lateinit var captionSizeSpinner: Spinner
    private lateinit var captionColorSpinner: Spinner
    private lateinit var transitionSpinner: Spinner
    private lateinit var exportResolutionSpinner: Spinner
    private lateinit var exportFrameRateSpinner: Spinner
    private lateinit var exportBitrateSpinner: Spinner
    private lateinit var originalAudioVolumeSpinner: Spinner
    private lateinit var colorPresetSpinner: Spinner
    private lateinit var videoEffectSpinner: Spinner
    private lateinit var videoEffectIntensitySpinner: Spinner
    private lateinit var outroTitleInput: EditText
    private lateinit var outroSubtitleInput: EditText
    private lateinit var captionInput: EditText
    private lateinit var watermarkInput: EditText
    private var player: ExoPlayer? = null
    private var exporting = false
    private var activeTransformer: Transformer? = null
    private var exportCancelRequested = false
    private lateinit var exportProgressBar: ProgressBar
    private lateinit var exportProgressLabel: TextView
    private lateinit var cancelExportButton: Button
    private val exportProgressTicker = object : Runnable {
        override fun run() {
            val transformer = activeTransformer ?: return
            val holder = ProgressHolder()
            val state = transformer.getProgress(holder)
            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                exportProgressBar.progress = holder.progress.coerceIn(0, 100)
                exportProgressLabel.text = "RENDERING  ${holder.progress.coerceIn(0, 100)}%"
            }
            mainHandler.postDelayed(this, 500L)
        }
    }

    private val subtitlePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(
                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) { }
        setStatus("SRT subtitle import হচ্ছে...")
        worker.execute {
            val result = runCatching {
                val source = readSubtitleSource(uri)
                SrtSubtitleParser.parse(source)
            }
            runOnUiThread {
                result.onSuccess { cues ->
                    subtitleCues.clear()
                    subtitleCues.addAll(cues)
                    persistProjectSettings()
                    setStatus(if (cues.isEmpty()) "SRT-তে valid subtitle cue পাওয়া যায়নি।"
                        else "${cues.size}টি timed subtitle cue import হয়েছে। Export-এ sync হবে।")
                }.onFailure { error ->
                    setStatus("SRT import failed: ${error.message ?: "file format ভুল"}")
                }
            }
        }
    }

    private val imageOverlayPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(
                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) { }
        setStatus("Image overlay import হচ্ছে...")
        worker.execute {
            val loaded = runCatching { decodeOverlayImage(uri) }
            runOnUiThread {
                loaded.onSuccess { bitmap ->
                    overlayImageBitmap?.recycle()
                    overlayImageBitmap = bitmap
                    overlayImageUri = uri
                    overlayImageStartMs = 0L
                    overlayImageEndMs = -1L
                    overlayImageStartInput.setText("0")
                    overlayImageEndInput.setText("")
                    overlayImageStatus.text = "Image layer ready: " + displayName(uri)
                    persistProjectSettings()
                    setStatus("Image overlay যোগ হয়েছে। Position, size ও সময় নির্ধারণ করুন।")
                }.onFailure { error ->
                    setStatus("Image overlay import failed: " + (error.message ?: "unsupported image"))
                }
            }
        }
    }

    private val audioPicker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { selected ->
        if (selected.isNullOrEmpty()) return@registerForActivityResult
        var added = 0
        val newTracks = mutableListOf<AudioTrack>()
        selected.distinct().forEach { uri ->
            try {
                contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
            if (audioTracks.none { it.uri == uri }) {
                val track = AudioTrack(uri, displayName(uri), analyzing = true)
                audioTracks.add(track)
                newTracks.add(track)
                added++
            }
        }
        refreshAudioTracks()
        analyzeAudioWaveforms(newTracks)
        persistProjectSettings()
        setStatus(if (added == 0) "এই audio track আগে থেকেই আছে।"
            else "${added}টি audio track যোগ হয়েছে। প্রতিটি track-এর volume আলাদা নিয়ন্ত্রণ করুন।")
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
                    var duration = 0L
                    var thumbnail: Bitmap? = null
                    try {
                        retriever.setDataSource(this, uri)
                        duration = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_DURATION
                        )?.toLongOrNull() ?: 0L
                        // Never decode a full-resolution 4K/8K frame just to draw a
                        // small timeline thumbnail. This avoids large transient bitmap
                        // allocations that can crash mid-range phones during import.
                        thumbnail = try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                retriever.getScaledFrameAtTime(
                                    0L,
                                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                    360,
                                    360
                                )
                            } else {
                                val frame = retriever.getFrameAtTime(
                                    0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                                )
                                if (frame == null) null else {
                                    val scale = minOf(1f, 360f / frame.width.coerceAtLeast(1))
                                    if (scale < 1f) {
                                        Bitmap.createScaledBitmap(
                                            frame,
                                            (frame.width * scale).toInt().coerceAtLeast(1),
                                            (frame.height * scale).toInt().coerceAtLeast(1),
                                            true
                                        ).also { if (it !== frame) frame.recycle() }
                                    } else frame
                                }
                            }
                        } catch (_: Exception) {
                            null // Thumbnail failure must not discard an otherwise valid clip.
                        } catch (_: OutOfMemoryError) {
                            null
                        }
                    } finally {
                        retriever.release()
                    }
                    if (duration <= 0L) null else Clip(
                        uri = uri,
                        name = runCatching { displayName(uri) }.getOrDefault("Video"),
                        durationMs = duration,
                        thumbnail = thumbnail
                    )
                } catch (_: Exception) {
                    null
                }
            }
            runOnUiThread {
                if (imported.isNotEmpty()) recordHistory()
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
        projectStore = ProjectStore(applicationContext)
        val prefs = getSharedPreferences("anil_timeline_projects", MODE_PRIVATE)
        projectId = intent.getStringExtra("project_id")
            ?: prefs.getString("active_project_id", null)
            ?: java.util.UUID.randomUUID().toString()
        projectTitle = intent.getStringExtra("project_title") ?: "ANIL Project"
        prefs.edit().putString("active_project_id", projectId).apply()
        buildScreen()
        restoreProjectSettings()
        restoreProjectClips()
    }

    private fun persistTimeline() {
        if (!::projectStore.isInitialized || !::projectId.isInitialized) return
        val snapshot = clips.mapIndexed { index, clip ->
            SavedClip(
                clip.uri.toString(), clip.name, clip.durationMs,
                clip.startMs, clip.endMs, index
            )
        }
        runCatching { projectStore.saveProject(projectId, projectTitle, snapshot) }
            .onFailure { setStatus("Project autosave failed: " + (it.message ?: "storage error")) }
    }

    private fun restoreProjectClips() {
        worker.execute {
            val saved = runCatching { projectStore.clips(projectId) }.getOrDefault(emptyList())
            val restored = saved.mapNotNull { item ->
                try {
                    val uri = Uri.parse(item.uri)
                    val retriever = MediaMetadataRetriever()
                    var thumbnail: Bitmap? = null
                    try {
                        retriever.setDataSource(this, uri)
                        thumbnail = try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                retriever.getScaledFrameAtTime(
                                    0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 360, 360
                                )
                            } else {
                                val frame = retriever.getFrameAtTime(
                                    0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                                )
                                if (frame == null) null else {
                                    val scale = minOf(1f, 360f / frame.width.coerceAtLeast(1))
                                    if (scale < 1f) Bitmap.createScaledBitmap(
                                        frame, (frame.width * scale).toInt().coerceAtLeast(1),
                                        (frame.height * scale).toInt().coerceAtLeast(1), true
                                    ).also { if (it !== frame) frame.recycle() } else frame
                                }
                            }
                        } catch (_: Exception) {
                            null
                        } catch (_: OutOfMemoryError) {
                            null
                        }
                    } finally { retriever.release() }
                    Clip(
                        uri, item.name, item.durationMs,
                        item.startMs.coerceIn(0L, item.durationMs),
                        item.endMs.coerceIn(item.startMs, item.durationMs),
                        thumbnail
                    )
                } catch (_: Exception) { null }
            }
            runOnUiThread {
                if (clips.isEmpty() && restored.isNotEmpty()) {
                    clips.addAll(restored)
                    refreshTimeline()
                    setStatus(restored.size.toString() + "টি saved clip project থেকে restore হয়েছে।")
                } else if (restored.isEmpty()) {
                    setStatus("New project ready. Import video to begin.")
                }
            }
        }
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
        timelineTimeLabel = label("PLAYHEAD  00:00.000 / 00:00.000", 11f, Color.rgb(155, 199, 237), true)
        root.addView(timelineTimeLabel)
        timelineSeekBar = SeekBar(this).apply {
            max = 1
            progress = 0
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    if (previewingFullTimeline) seekTimelineTo(progress.toLong())
                    else player?.seekTo(progress.toLong())
                    updateTimelinePlayhead()
                }
            })
        }
        root.addView(timelineSeekBar)

        root.addView(actionButton("＋  একসঙ্গে একাধিক ভিডিও যোগ করুন", Color.rgb(0, 145, 112)) {
            videoPicker.launch(arrayOf("video/*"))
        })
        root.addView(label("PRIMARY VIDEO TRACK  /  VISUAL TIMELINE", 12f, Color.rgb(105, 183, 255), true))
        val visualLane = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.density * 116).toInt()
            ).apply { bottomMargin = 8 }
        }
        timelineStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(2, 4, 2, 4)
        }
        visualLane.addView(timelineStrip)
        root.addView(visualLane)
        clipList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.rgb(16, 25, 42), 16)
            setPadding(10, 8, 10, 8)
        }
        root.addView(clipList)
        val historyActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        historyActions.addView(actionButton("↶ UNDO", Color.rgb(57, 78, 112)) { undoEdit() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 5 })
        historyActions.addView(actionButton("↷ REDO", Color.rgb(57, 78, 112)) { redoEdit() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 5 })
        root.addView(historyActions)
        root.addView(label("AUDIO TRACKS  /  MULTI-LAYER MUSIC", 12f, Color.rgb(105, 183, 255), true))
        root.addView(actionButton("♫  ADD ONE OR MORE AUDIO TRACKS", Color.rgb(77, 91, 160)) {
            audioPicker.launch(arrayOf("audio/*"))
        })
        audioTrackList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.rgb(16, 25, 42), 12)
            setPadding(8, 8, 8, 8)
        }
        root.addView(audioTrackList)
        root.addView(label("প্রতিটি audio track-এর volume আলাদা। মূল ভিডিওর audio চালু থাকবে।", 10f, Color.LTGRAY))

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
        root.addView(label("COLOR GRADING PRESET", 11f, Color.rgb(105, 183, 255), true))
        colorPresetSpinner = spinner(listOf("Natural", "Vibrant", "Cinematic", "Black & White", "Soft Color"))
        root.addView(colorPresetSpinner)
        root.addView(label("VIDEO EFFECTS  /  FILTER LIBRARY", 11f, Color.rgb(105, 183, 255), true))
        videoEffectSpinner = spinner(listOf(
            "None", "Warm Sunset", "Cool Blue", "Vintage Film", "Faded Film",
            "Teal & Orange", "Dreamy Soft", "High Contrast", "Matte", "Golden Hour",
            "Rose Tint", "Cyber Purple", "Forest Green", "Noir"
        ))
        videoEffectIntensitySpinner = spinner(listOf("Effect 25%", "Effect 50%", "Effect 75%", "Effect 100%"), 3)
        root.addView(videoEffectSpinner)
        root.addView(videoEffectIntensitySpinner)

        root.addView(label("MOTION GRAPHICS  /  ANIMATED INTRO", 12f, Color.rgb(105, 183, 255), true))
        introTitleInput = edit("Intro title (e.g. ANIL GAMING)")
        introSubtitleInput = edit("Intro subtitle (optional)")
        introColorSpinner = spinner(listOf("Electric Blue", "Gold", "Purple", "White"))
        root.addView(introTitleInput)
        root.addView(introSubtitleInput)
        root.addView(introColorSpinner)
        root.addView(label("Animated intro: fade + zoom • first 2.5 seconds", 11f, Color.LTGRAY))
        outroTitleInput = edit("Outro title (e.g. THANKS FOR WATCHING)")
        outroSubtitleInput = edit("Outro subtitle (optional)")
        root.addView(label("MOTION GRAPHICS  /  END CARD", 11f, Color.rgb(105, 183, 255), true))
        root.addView(outroTitleInput)
        root.addView(outroSubtitleInput)

        root.addView(label("CAPTIONS  /  TEXT GRAPHICS", 12f, Color.rgb(105, 183, 255), true))
        captionInput = edit("Caption text (optional)")
        captionPositionSpinner = spinner(listOf("Bottom", "Center", "Top"))
        captionSizeSpinner = spinner(listOf("Small", "Medium", "Large"), 1)
        captionColorSpinner = spinner(listOf("White", "Yellow", "Cyan"))
        watermarkInput = edit("Watermark (optional)").apply { setText("Anil Roy 0.2") }
        root.addView(captionInput)
        root.addView(actionButton("IMPORT SRT SUBTITLES", Color.rgb(75, 103, 153)) {
            subtitlePicker.launch(arrayOf("application/x-subrip", "text/plain", "application/octet-stream"))
        })
        root.addView(captionPositionSpinner)
        root.addView(captionSizeSpinner)
        root.addView(captionColorSpinner)
        root.addView(watermarkInput)

        root.addView(label("IMAGE OVERLAY  /  TIMED PICTURE LAYER", 12f, Color.rgb(105, 183, 255), true))
        overlayImageStatus = label("কোনো image overlay যোগ করা হয়নি।", 11f, Color.LTGRAY)
        root.addView(overlayImageStatus)
        root.addView(actionButton("＋  IMPORT IMAGE OVERLAY", Color.rgb(64, 92, 145)) {
            imageOverlayPicker.launch(arrayOf("image/*"))
        })
        overlayImageStartInput = edit("Image start time (seconds, default 0)").apply { setText("0") }
        overlayImageEndInput = edit("Image end time (blank = full timeline)")
        overlayImagePositionSpinner = spinner(listOf(
            "Top left", "Top right", "Bottom left", "Bottom right", "Center"
        ), 1)
        overlayImageSizeSpinner = spinner(listOf("Small", "Medium", "Large"), 1)
        overlayImageOpacitySpinner = spinner(listOf("40% opacity", "60% opacity", "80% opacity", "100% opacity"), 3)
        root.addView(overlayImageStartInput)
        root.addView(overlayImageEndInput)
        root.addView(overlayImagePositionSpinner)
        root.addView(overlayImageSizeSpinner)
        root.addView(overlayImageOpacitySpinner)
        root.addView(actionButton("APPLY IMAGE LAYER TIMING", Color.rgb(64, 92, 145)) {
            applyImageOverlayTiming()
        })
        root.addView(actionButton("REMOVE IMAGE OVERLAY", Color.rgb(120, 62, 70)) {
            if (exporting) {
                setStatus("Export চলাকালে image layer পরিবর্তন করা যাবে না।")
            } else {
                overlayImageBitmap?.recycle()
                overlayImageBitmap = null
                overlayImageUri = null
                overlayImageStartMs = 0L
                overlayImageEndMs = -1L
                overlayImageStatus.text = "কোনো image overlay যোগ করা হয়নি।"
                overlayImageStartInput.setText("0")
                overlayImageEndInput.setText("")
                persistProjectSettings()
                setStatus("Image overlay remove হয়েছে।")
            }
        })

        root.addView(label("TRANSITIONS  /  AUDIO MIX", 12f, Color.rgb(105, 183, 255), true))
        transitionSpinner = spinner(listOf(
            "No fade",
            "Fade between clips + edges 0.5s",
            "Fade between clips + edges 1.0s",
            "Fade between clips + edges 1.5s"
        ))
        originalAudioVolumeSpinner = spinner(listOf("Original audio 0%", "Original audio 25%", "Original audio 50%", "Original audio 75%", "Original audio 100%"), 4)
        root.addView(transitionSpinner)
        root.addView(originalAudioVolumeSpinner)

        root.addView(label("EXPORT QUALITY  /  DEVICE-AWARE OUTPUT", 12f, Color.rgb(105, 183, 255), true))
        exportResolutionSpinner = spinner(listOf(
            "Keep source resolution", "480p maximum", "720p maximum",
            "1080p maximum", "1440p maximum", "2160p / 4K maximum"
        ))
        exportFrameRateSpinner = spinner(listOf("Keep source FPS", "30 FPS maximum"))
        exportBitrateSpinner = spinner(listOf(
            "Device default bitrate", "4 Mbps", "6 Mbps", "10 Mbps", "16 Mbps"
        ))
        root.addView(exportResolutionSpinner)
        root.addView(exportFrameRateSpinner)
        root.addView(exportBitrateSpinner)
        root.addView(label(
            "Resolution কখনো source-এর চেয়ে বাড়ানো হবে না। Bitrate device codec অনুযায়ী best-effort request।",
            10f, Color.LTGRAY
        ))

        root.addView(actionButton("▶  PLAY FULL TIMELINE PREVIEW", Color.rgb(48, 91, 143)) {
            previewTimeline()
        })
        root.addView(actionButton("EXPORT TIMELINE  •  MP4", Color.rgb(0, 155, 119)) {
            persistProjectSettings()
            exportTimeline()
        })
        exportProgressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
        }
        root.addView(exportProgressBar)
        exportProgressLabel = label("EXPORT READY", 11f, Color.rgb(155, 199, 237))
        exportProgressLabel.visibility = View.GONE
        root.addView(exportProgressLabel)
        cancelExportButton = actionButton("CANCEL EXPORT", Color.rgb(145, 58, 65)) {
            cancelActiveExport()
        }.apply { visibility = View.GONE }
        root.addView(cancelExportButton)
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
        timelineStrip.removeAllViews()
        if (clips.isEmpty()) {
            clipList.addView(label("এখনো কোনো clip যোগ করা হয়নি।", 13f, Color.LTGRAY))
            timelineStrip.addView(label("Import করা clip-এর frame এখানে visual timeline-এ দেখাবে।", 11f, Color.LTGRAY))
            persistTimeline()
            return
        }
        clips.forEachIndexed { index, clip ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(5, 4, 5, 4)
                background = rounded(Color.rgb(27, 40, 62), 10)
                layoutParams = LinearLayout.LayoutParams(
                    (resources.displayMetrics.density * 132).toInt(),
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = 7 }
                setOnClickListener { previewClip(index) }
                setOnLongClickListener { dragged ->
                    val dragData = ClipData.newPlainText("timeline-clip", index.toString())
                    dragged.startDragAndDrop(dragData, View.DragShadowBuilder(dragged), index, 0)
                }
                setOnDragListener { _, event ->
                    when (event.action) {
                        android.view.DragEvent.ACTION_DRAG_STARTED -> event.localState is Int
                        android.view.DragEvent.ACTION_DROP -> {
                            val from = event.localState as? Int
                            if (from != null && from != index) moveClip(from, index)
                            true
                        }
                        else -> true
                    }
                }
            }
            val frame = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(clip.thumbnail)
                setBackgroundColor(Color.rgb(8, 13, 22))
                layoutParams = LinearLayout.LayoutParams(
                    (resources.displayMetrics.density * 122).toInt(),
                    (resources.displayMetrics.density * 68).toInt()
                )
                contentDescription = "Clip " + (index + 1) + " thumbnail"
            }
            tile.addView(frame)
            tile.addView(label(
                "CLIP " + (index + 1) + "  •  " + seconds(clip.endMs - clip.startMs) + "s",
                9f, Color.rgb(177, 215, 245), true
            ))
            timelineStrip.addView(tile)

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
            actions.addView(smallButton("Split", index) { splitClip(index) })
            actions.addView(smallButton("Copy", index) { duplicateClip(index) })
            actions.addView(smallButton("↑", index, enabled = index > 0) { moveClip(index, index - 1) })
            actions.addView(smallButton("↓", index, enabled = index < clips.lastIndex) { moveClip(index, index + 1) })
            actions.addView(smallButton("Remove", index) {
                recordHistory()
                clips.removeAt(index)
                refreshTimeline()
                setStatus("Clip remove হয়েছে।")
            })
            card.addView(actions)
            clipList.addView(card)
        }
        persistTimeline()
    }

    private fun mediaItemForClip(clip: Clip): MediaItem = MediaItem.Builder()
        .setUri(clip.uri)
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(clip.startMs)
                .setEndPositionMs(clip.endMs)
                .build()
        )
        .build()

    private fun ensurePlayer(): ExoPlayer = player ?: ExoPlayer.Builder(this).build().also {
        player = it
        playerView.player = it
    }

    private fun totalTimelineDurationMs(): Long =
        clips.sumOf { (it.endMs - it.startMs).coerceAtLeast(0L) }

    private fun seekTimelineTo(targetMs: Long) {
        val active = player ?: return
        if (clips.isEmpty()) return
        val target = targetMs.coerceIn(0L, totalTimelineDurationMs())
        var offset = target
        clips.forEachIndexed { index, clip ->
            val length = (clip.endMs - clip.startMs).coerceAtLeast(0L)
            if (offset < length || index == clips.lastIndex) {
                active.seekTo(index, offset.coerceIn(0L, length))
                return
            }
            offset -= length
        }
    }

    private fun updateTimelinePlayhead() {
        if (!::timelineSeekBar.isInitialized || !::timelineTimeLabel.isInitialized) return
        val active = player
        val total = if (previewingFullTimeline) totalTimelineDurationMs()
            else clips.getOrNull(active?.currentMediaItemIndex ?: -1)?.let { it.endMs - it.startMs } ?: 0L
        val position = if (active == null) 0L else if (previewingFullTimeline) {
            val currentIndex = active.currentMediaItemIndex
            val preceding = clips.take(currentIndex.coerceAtLeast(0)).sumOf { (it.endMs - it.startMs).coerceAtLeast(0L) }
            preceding + active.currentPosition.coerceAtLeast(0L)
        } else active.currentPosition.coerceAtLeast(0L)
        val safeTotal = total.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        timelineSeekBar.max = safeTotal.coerceAtLeast(1)
        timelineSeekBar.progress = position.coerceIn(0L, safeTotal.toLong()).toInt()
        timelineTimeLabel.text = "PLAYHEAD  ${TimelineTime.formatMillis(position)} / ${TimelineTime.formatMillis(total)}"
    }

    private fun startPlayheadTicker() {
        mainHandler.removeCallbacks(playheadTicker)
        mainHandler.post(playheadTicker)
    }

    private fun stopPlayheadTicker() {
        mainHandler.removeCallbacks(playheadTicker)
    }


    private fun refreshAudioTracks() {
        if (!::audioTrackList.isInitialized) return
        audioTrackList.removeAllViews()
        if (audioTracks.isEmpty()) {
            audioTrackList.addView(label("এখনো audio track যোগ করা হয়নি।", 11f, Color.LTGRAY))
            return
        }
        val levels = listOf("10%", "20%", "30%", "40%", "50%", "65%", "80%", "100%")
        audioTracks.forEachIndexed { index, track ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(8, 8, 8, 8)
                background = rounded(Color.rgb(27, 40, 62), 10)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 7 }
            }
            row.addView(label("${index + 1}. ${track.name}", 12f, Color.WHITE, true))
            val waveform = AudioWaveformView(this).apply {
                amplitudes = track.waveform
                analyzing = track.analyzing
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (resources.displayMetrics.density * 54).toInt()
                )
            }
            row.addView(waveform)
            val controls = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val gain = spinner(levels, track.gainIndex.coerceIn(levels.indices))
            gain.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            gain.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long
                ) {
                    track.gainIndex = position
                    persistProjectSettings()
                }
            }
            controls.addView(gain)
            controls.addView(actionButton("REMOVE", Color.rgb(105, 60, 70)) {
                audioTracks.remove(track)
                refreshAudioTracks()
                persistProjectSettings()
                setStatus("Audio track remove হয়েছে।")
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = 8 })
            row.addView(controls)
            audioTrackList.addView(row)
        }
    }

    private fun analyzeAudioWaveforms(tracks: List<AudioTrack>) {
        val pending = tracks.filter { it.waveform.isEmpty() }
        if (pending.isEmpty()) return
        pending.forEach { it.analyzing = true }
        refreshAudioTracks()
        worker.execute {
            val decoded = pending.map { track ->
                track to AudioWaveformAnalyzer.analyze(this, track.uri)
            }
            runOnUiThread {
                decoded.forEach { (track, waveform) ->
                    if (audioTracks.contains(track)) {
                        track.waveform = waveform
                        track.analyzing = false
                    }
                }
                refreshAudioTracks()
                persistProjectSettings()
            }
        }
    }

    private fun persistProjectSettings() {
        if (!::projectId.isInitialized) return
        runCatching {
            val data = org.json.JSONObject()
            fun putSpinner(key: String, view: Spinner) { data.put(key, view.selectedItemPosition) }
            if (::ratioSpinner.isInitialized) putSpinner("ratio", ratioSpinner)
            if (::rotationSpinner.isInitialized) putSpinner("rotation", rotationSpinner)
            if (::speedSpinner.isInitialized) putSpinner("speed", speedSpinner)
            if (::brightnessSpinner.isInitialized) putSpinner("brightness", brightnessSpinner)
            if (::contrastSpinner.isInitialized) putSpinner("contrast", contrastSpinner)
            if (::introColorSpinner.isInitialized) putSpinner("introColor", introColorSpinner)
            if (::captionPositionSpinner.isInitialized) putSpinner("captionPosition", captionPositionSpinner)
            if (::captionSizeSpinner.isInitialized) putSpinner("captionSize", captionSizeSpinner)
            if (::captionColorSpinner.isInitialized) putSpinner("captionColor", captionColorSpinner)
            if (::transitionSpinner.isInitialized) putSpinner("transition", transitionSpinner)
            if (::originalAudioVolumeSpinner.isInitialized) putSpinner("originalAudioVolume", originalAudioVolumeSpinner)
            if (::colorPresetSpinner.isInitialized) putSpinner("colorPreset", colorPresetSpinner)
            if (::videoEffectSpinner.isInitialized) putSpinner("videoEffect", videoEffectSpinner)
            if (::videoEffectIntensitySpinner.isInitialized) putSpinner("videoEffectIntensity", videoEffectIntensitySpinner)
            if (::exportResolutionSpinner.isInitialized) putSpinner("exportResolution", exportResolutionSpinner)
            if (::exportFrameRateSpinner.isInitialized) putSpinner("exportFrameRate", exportFrameRateSpinner)
            if (::exportBitrateSpinner.isInitialized) putSpinner("exportBitrate", exportBitrateSpinner)
            if (::introTitleInput.isInitialized) data.put("introTitle", introTitleInput.text.toString())
            if (::introSubtitleInput.isInitialized) data.put("introSubtitle", introSubtitleInput.text.toString())
            if (::outroTitleInput.isInitialized) data.put("outroTitle", outroTitleInput.text.toString())
            if (::outroSubtitleInput.isInitialized) data.put("outroSubtitle", outroSubtitleInput.text.toString())
            if (::captionInput.isInitialized) data.put("caption", captionInput.text.toString())
            if (::watermarkInput.isInitialized) data.put("watermark", watermarkInput.text.toString())
            val subtitles = org.json.JSONArray()
            subtitleCues.forEach { cue ->
                subtitles.put(org.json.JSONObject()
                    .put("start", cue.startMs)
                    .put("end", cue.endMs)
                    .put("text", cue.text))
            }
            data.put("subtitleCues", subtitles)
            data.put("imageOverlayUri", overlayImageUri?.toString() ?: "")
            data.put("imageOverlayStartMs", overlayImageStartMs)
            data.put("imageOverlayEndMs", overlayImageEndMs)
            if (::overlayImagePositionSpinner.isInitialized) putSpinner("imageOverlayPosition", overlayImagePositionSpinner)
            if (::overlayImageSizeSpinner.isInitialized) putSpinner("imageOverlaySize", overlayImageSizeSpinner)
            if (::overlayImageOpacitySpinner.isInitialized) putSpinner("imageOverlayOpacity", overlayImageOpacitySpinner)
            val tracks = org.json.JSONArray()
            audioTracks.forEach { track ->
                tracks.put(org.json.JSONObject()
                    .put("uri", track.uri.toString())
                    .put("name", track.name)
                    .put("gain", track.gainIndex))
            }
            data.put("audioTracks", tracks)
            getSharedPreferences("anil_project_settings", MODE_PRIVATE)
                .edit().putString(projectId, data.toString()).apply()
        }.onFailure { setStatus("Project settings save failed: " + (it.message ?: "storage error")) }
    }

    private fun restoreProjectSettings() {
        val raw = getSharedPreferences("anil_project_settings", MODE_PRIVATE)
            .getString(projectId, null) ?: return
        runCatching {
            val data = org.json.JSONObject(raw)
            fun restoreSpinner(key: String, view: Spinner) {
                if (data.has(key)) view.setSelection(data.optInt(key, 0).coerceIn(0, view.adapter.count - 1))
            }
            restoreSpinner("ratio", ratioSpinner)
            restoreSpinner("rotation", rotationSpinner)
            restoreSpinner("speed", speedSpinner)
            restoreSpinner("brightness", brightnessSpinner)
            restoreSpinner("contrast", contrastSpinner)
            restoreSpinner("introColor", introColorSpinner)
            restoreSpinner("captionPosition", captionPositionSpinner)
            restoreSpinner("captionSize", captionSizeSpinner)
            restoreSpinner("captionColor", captionColorSpinner)
            restoreSpinner("transition", transitionSpinner)
            restoreSpinner("originalAudioVolume", originalAudioVolumeSpinner)
            restoreSpinner("colorPreset", colorPresetSpinner)
            restoreSpinner("videoEffect", videoEffectSpinner)
            restoreSpinner("videoEffectIntensity", videoEffectIntensitySpinner)
            restoreSpinner("exportResolution", exportResolutionSpinner)
            restoreSpinner("exportFrameRate", exportFrameRateSpinner)
            restoreSpinner("exportBitrate", exportBitrateSpinner)
            restoreSpinner("imageOverlayPosition", overlayImagePositionSpinner)
            restoreSpinner("imageOverlaySize", overlayImageSizeSpinner)
            restoreSpinner("imageOverlayOpacity", overlayImageOpacitySpinner)
            if (data.has("introTitle")) introTitleInput.setText(data.optString("introTitle"))
            if (data.has("introSubtitle")) introSubtitleInput.setText(data.optString("introSubtitle"))
            if (data.has("outroTitle")) outroTitleInput.setText(data.optString("outroTitle"))
            if (data.has("outroSubtitle")) outroSubtitleInput.setText(data.optString("outroSubtitle"))
            if (data.has("caption")) captionInput.setText(data.optString("caption"))
            if (data.has("watermark")) watermarkInput.setText(data.optString("watermark"))
            subtitleCues.clear()
            val savedSubtitles = data.optJSONArray("subtitleCues")
            if (savedSubtitles != null) {
                for (i in 0 until savedSubtitles.length()) {
                    val cue = savedSubtitles.optJSONObject(i) ?: continue
                    val start = cue.optLong("start", -1L)
                    val end = cue.optLong("end", -1L)
                    val text = cue.optString("text", "").trim()
                    if (start >= 0L && end > start && text.isNotBlank()) {
                        subtitleCues.add(SubtitleCue(start, end, text.take(500)))
                    }
                }
            }
            overlayImageStartMs = data.optLong("imageOverlayStartMs", 0L).coerceAtLeast(0L)
            overlayImageEndMs = data.optLong("imageOverlayEndMs", -1L)
            val imageUriText = data.optString("imageOverlayUri", "")
            if (imageUriText.isNotBlank()) {
                overlayImageUri = Uri.parse(imageUriText)
                overlayImageStartInput.setText(seconds(overlayImageStartMs))
                overlayImageEndInput.setText(if (overlayImageEndMs < 0L) "" else seconds(overlayImageEndMs))
                val savedImageUri = overlayImageUri
                worker.execute {
                    val decoded = runCatching { decodeOverlayImage(savedImageUri ?: error("Image URI missing")) }
                    runOnUiThread {
                        decoded.onSuccess { bitmap ->
                            overlayImageBitmap?.recycle()
                            overlayImageBitmap = bitmap
                            overlayImageStatus.text = "Restored image layer: " + displayName(savedImageUri!!)
                        }.onFailure {
                            overlayImageStatus.text = "Saved image unavailable. Re-import the image."
                        }
                    }
                }
            }
            audioTracks.clear()
            val tracks = data.optJSONArray("audioTracks") ?: org.json.JSONArray()
            for (i in 0 until tracks.length()) {
                val item = tracks.optJSONObject(i) ?: continue
                val uriText = item.optString("uri")
                if (uriText.isBlank()) continue
                audioTracks.add(AudioTrack(Uri.parse(uriText), item.optString("name", "Audio track"),
                    item.optInt("gain", 1).coerceIn(0, 7), analyzing = true))
            }
            refreshAudioTracks()
            analyzeAudioWaveforms(audioTracks.toList())
        }.onFailure { setStatus("Saved editor settings restore হয়নি: " + (it.message ?: "settings error")) }
    }

    private fun previewClip(index: Int) {
        val clip = clips.getOrNull(index) ?: return
        val active = ensurePlayer()
        previewingFullTimeline = false
        active.setMediaItem(mediaItemForClip(clip))
        active.prepare()
        active.playWhenReady = true
        timelineSeekBar.max = (clip.endMs - clip.startMs).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        setStatus("Single clip preview: ${clip.name}")
        updateTimelinePlayhead()
    }

    private fun previewTimeline() {
        if (clips.isEmpty()) {
            setStatus("Preview-এর আগে timeline-এ video clip যোগ করুন।")
            return
        }
        val items = clips.map(::mediaItemForClip)
        val active = ensurePlayer()
        previewingFullTimeline = true
        active.setMediaItems(items)
        active.prepare()
        active.playWhenReady = true
        val duration = totalTimelineDurationMs()
        timelineSeekBar.max = duration.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        setStatus("Full timeline preview চলছে: ${clips.size}টি clip • ${seconds(duration)} seconds. Music tracks export mix-এ যুক্ত হবে।")
        updateTimelinePlayhead()
    }

    private fun editTrim(index: Int) {
        val clip = clips.getOrNull(index) ?: return
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 8, 18, 4)
        }
        val startField = edit("Start seconds").apply { setText(seconds(clip.startMs)) }
        val endField = edit("End seconds").apply { setText(seconds(clip.endMs)) }
        panel.addView(label("সময় সেকেন্ডে দিন (যেমন 12.345) অথবা mm:ss.mmm", 13f, Color.DKGRAY))
        panel.addView(startField)
        panel.addView(endField)
        AlertDialog.Builder(this)
            .setTitle("Trim: ${clip.name}")
            .setView(panel)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Apply") { _, _ ->
                val start = TimelineTime.parseMillis(startField.text.toString())
                val end = TimelineTime.parseMillis(endField.text.toString())
                if (start == null || end == null || start < 0L || end > clip.durationMs || end <= start) {
                    setStatus("Trim range ভুল। 0 থেকে ${seconds(clip.durationMs)} সেকেন্ডের মধ্যে সময় দিন।")
                } else {
                    recordHistory()
                    clip.startMs = start
                    clip.endMs = end
                    refreshTimeline()
                    setStatus("Trim range update হয়েছে: ${TimelineTime.formatMillis(start)}s – ${TimelineTime.formatMillis(end)}s")
                }
            }
            .show()
    }

    private fun moveClip(from: Int, to: Int) {
        if (from !in clips.indices || to !in clips.indices) return
        recordHistory()
        val item = clips.removeAt(from)
        clips.add(to, item)
        refreshTimeline()
        setStatus("Timeline order update হয়েছে।")
    }

    private fun cancelActiveExport() {
        val active = activeTransformer
        if (active == null || !exporting) return
        exportCancelRequested = true
        cancelExportButton.isEnabled = false
        setStatus("Export cancel করা হচ্ছে...")
        runCatching { active.cancel() }
            .onFailure { setStatus("Cancel request failed: ${it.message ?: "unknown error"}") }
    }

    private fun resetExportUi(message: String, success: Boolean = false) {
        mainHandler.removeCallbacks(exportProgressTicker)
        activeTransformer = null
        exporting = false
        transientOverlayBitmaps.forEach { bitmap -> if (!bitmap.isRecycled) bitmap.recycle() }
        transientOverlayBitmaps.clear()
        runOnUiThread {
            if (::cancelExportButton.isInitialized) {
                cancelExportButton.visibility = View.GONE
                cancelExportButton.isEnabled = true
            }
            if (::exportProgressBar.isInitialized) {
                exportProgressBar.progress = if (success) 100 else exportProgressBar.progress
                exportProgressBar.visibility = if (success) View.VISIBLE else View.GONE
            }
            if (::exportProgressLabel.isInitialized) {
                exportProgressLabel.text = if (success) "EXPORT COMPLETE  100%" else message
                exportProgressLabel.visibility = if (success) View.VISIBLE else View.GONE
            }
        }
    }

    private fun exportTimeline() {
        if (exporting) return
        if (clips.isEmpty()) {
            setStatus("Export-এর আগে ভিডিও যোগ করুন।")
            return
        }
        transientOverlayBitmaps.forEach { bitmap -> if (!bitmap.isRecycled) bitmap.recycle() }
        transientOverlayBitmaps.clear()
        val editedItems = try {
            clips.mapIndexed { clipIndex, clip ->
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
                    .setEffects(buildEffects(clipIndex, clip))
                    .build()
            }
        } catch (e: Exception) {
            transientOverlayBitmaps.forEach { bitmap -> if (!bitmap.isRecycled) bitmap.recycle() }
            transientOverlayBitmaps.clear()
            setStatus("Edit settings apply হয়নি: ${e.message ?: "settings পরীক্ষা করুন"}")
            return
        }
        exporting = true
        exportCancelRequested = false
        if (::exportProgressBar.isInitialized) {
            exportProgressBar.progress = 0
            exportProgressBar.visibility = View.VISIBLE
            exportProgressLabel.visibility = View.VISIBLE
            exportProgressLabel.text = "RENDERING  0%"
            cancelExportButton.visibility = View.VISIBLE
            cancelExportButton.isEnabled = true
        }
        setStatus("Timeline render হচ্ছে — ${editedItems.size}টি clip এক MP4-তে জোড়া হচ্ছে...")
        val mainSequence = EditedMediaItemSequence.withAudioAndVideoFrom(editedItems)
        val sequences = mutableListOf(mainSequence)
        val gainLevels = listOf(0.10f, 0.20f, 0.30f, 0.40f, 0.50f, 0.65f, 0.80f, 1.0f)
        audioTracks.forEach { track ->
            val musicGain = gainLevels.getOrElse(track.gainIndex) { 0.20f }
            val gainProcessor = GainProcessor(object : GainProcessor.GainProvider {
                override fun getGainFactorAtSamplePosition(samplePosition: Long, sampleRate: Int): Float = musicGain
                override fun isUnityUntil(samplePosition: Long, sampleRate: Int): Long = C.TIME_UNSET
            })
            val musicItem = EditedMediaItem.Builder(MediaItem.fromUri(track.uri))
                .setRemoveVideo(true)
                .setEffects(Effects(normalizedAudioProcessors(listOf(gainProcessor)), emptyList()))
                .build()
            val musicSequence = EditedMediaItemSequence.withAudioFrom(listOf(musicItem))
                .buildUpon()
                .setIsLooping(true)
                .build()
            sequences.add(musicSequence)
        }
        val composition = Composition.Builder(sequences).build()
        val output = File(cacheDir, "anil_timeline_${System.currentTimeMillis()}.mp4")
        val transformerBuilder = Transformer.Builder(this)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
        val requestedBitrate = when (exportBitrateSpinner.selectedItemPosition) {
            1 -> 4_000_000
            2 -> 6_000_000
            3 -> 10_000_000
            4 -> 16_000_000
            else -> 0
        }
        if (requestedBitrate > 0) {
            val encoderFactory = DefaultEncoderFactory.Builder(this)
                .setRequestedVideoEncoderSettings(
                    VideoEncoderSettings.Builder().setBitrate(requestedBitrate).build()
                )
                .build()
            transformerBuilder.setEncoderFactory(encoderFactory)
        }
        val transformer = transformerBuilder
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    resetExportUi("Export complete", success = true)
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
                    resetExportUi("Export failed")
                    output.delete()
                    setStatus(if (exportCancelRequested) "Export বাতিল হয়েছে।"
                        else "Export error ${exportException.errorCode}: ${exportException.message ?: "unsupported media or codec"}")
                    exportCancelRequested = false
                }
            })
            .build()
        activeTransformer = transformer
        try {
            transformer.start(composition, output.absolutePath)
            mainHandler.removeCallbacks(exportProgressTicker)
            mainHandler.post(exportProgressTicker)
        } catch (e: Exception) {
            resetExportUi("Export start failed")
            output.delete()
            setStatus("Export শুরু হয়নি: ${e.message ?: "একবার আবার চেষ্টা করুন"}")
        }
    }

    private fun sourceShortSide(clip: Clip): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, clip.uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            if (width > 0 && height > 0) minOf(width, height) else 0
        } catch (_: Exception) {
            0
        } finally {
            retriever.release()
        }
    }

    private fun normalizedAudioProcessors(
        additional: List<androidx.media3.common.audio.AudioProcessor> = emptyList()
    ): List<androidx.media3.common.audio.AudioProcessor> {
        val channelMixer = ChannelMixingAudioProcessor()
        for (inputChannels in 1..6) {
            channelMixer.putChannelMixingMatrix(
                ChannelMixingMatrix.createForConstantPower(inputChannels, 2)
            )
        }
        return listOf(ToInt16PcmAudioProcessor(), channelMixer) + additional
    }

    private fun buildEffects(clipIndex: Int, clip: Clip): Effects {
        val video = mutableListOf<androidx.media3.common.Effect>()
        val audio = mutableListOf<androidx.media3.common.audio.AudioProcessor>()

        val shortSide = sourceShortSide(clip)
        val targetShortSide = when (exportResolutionSpinner.selectedItemPosition) {
            1 -> 480
            2 -> 720
            3 -> 1080
            4 -> 1440
            5 -> 2160
            else -> 0
        }
        if (targetShortSide > 0 && shortSide > targetShortSide) {
            video.add(Presentation.createForShortSide(targetShortSide))
        }
        if (exportFrameRateSpinner.selectedItemPosition == 1) {
            video.add(FrameDropEffect.createDefaultFrameDropEffect(30f))
        }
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
        when (colorPresetSpinner.selectedItemPosition) {
            1 -> video.add(HslAdjustment.Builder().adjustSaturation(24f).build())
            2 -> video.add(HslAdjustment.Builder().adjustSaturation(-14f).adjustLightness(-3f).build())
            3 -> video.add(HslAdjustment.Builder().adjustSaturation(-100f).build())
            4 -> video.add(HslAdjustment.Builder().adjustSaturation(8f).adjustLightness(2f).build())
        }
        val effectStrength = (videoEffectIntensitySpinner.selectedItemPosition + 1) / 4f
        val effect = when (videoEffectSpinner.selectedItemPosition) {
            1 -> Triple(12f, 9f, 3f)       // warm sunset
            2 -> Triple(-18f, -8f, -2f)   // cool blue
            3 -> Triple(28f, -22f, -4f)   // vintage film
            4 -> Triple(0f, -28f, 5f)     // faded film
            5 -> Triple(-24f, 16f, -2f)   // teal/orange-inspired grade
            6 -> Triple(0f, -12f, 8f)     // dreamy soft color
            7 -> Triple(0f, 18f, -3f)     // high contrast color grade
            8 -> Triple(0f, -20f, 4f)     // matte
            9 -> Triple(18f, 12f, 4f)     // golden hour
            10 -> Triple(340f, -4f, 1f)   // rose tint
            11 -> Triple(265f, 12f, -2f)  // cyber purple
            12 -> Triple(105f, 8f, 1f)    // forest green
            13 -> Triple(0f, -100f, -2f) // noir
            else -> null
        }
        effect?.let { (hue, saturation, lightness) ->
            video.add(HslAdjustment.Builder()
                .adjustHue(hue * effectStrength)
                .adjustSaturation(saturation * effectStrength)
                .adjustLightness(lightness * effectStrength)
                .build())
        }
        val overlays = mutableListOf<androidx.media3.effect.TextureOverlay>()
        val caption = captionInput.text.toString().trim()
        if (caption.isNotBlank()) {
            val captionY = when (captionPositionSpinner.selectedItemPosition) {
                1 -> 360f
                2 -> 170f
                else -> 625f
            }
            val captionSize = when (captionSizeSpinner.selectedItemPosition) {
                0 -> 40f
                2 -> 70f
                else -> 54f
            }
            val captionColor = when (captionColorSpinner.selectedItemPosition) {
                1 -> Color.YELLOW
                2 -> Color.CYAN
                else -> Color.WHITE
            }
            overlays.add(BitmapOverlay.createStaticBitmapOverlay(
                textOverlay(caption, captionY, captionSize, captionColor)
            ))
        }
        val timelineClipStartMs = clips.take(clipIndex)
            .sumOf { (it.endMs - it.startMs).coerceAtLeast(0L) }
        val timelineClipEndMs = timelineClipStartMs + (clip.endMs - clip.startMs).coerceAtLeast(0L)
        subtitleCues.forEach { cue ->
            val visibleStartMs = maxOf(cue.startMs, timelineClipStartMs)
            val visibleEndMs = minOf(cue.endMs, timelineClipEndMs)
            if (visibleEndMs > visibleStartMs) {
                val localStartUs = (visibleStartMs - timelineClipStartMs) * 1000L
                val localEndUs = (visibleEndMs - timelineClipStartMs) * 1000L
                val subtitleBitmap = textOverlay(
                    cue.text,
                    subtitleBaselineY(),
                    subtitleTextSize(),
                    subtitleTextColor()
                )
                overlays.add(AnimatedBitmapOverlay(
                    subtitleBitmap,
                    alphaAt = { timeUs ->
                        if (timeUs in localStartUs..localEndUs) 1f else 0f
                    },
                    scaleAt = { 1f },
                    anchorX = 0f,
                    anchorY = 0f
                ))
            }
        }

        val imageLayer = overlayImageBitmap
        if (imageLayer != null) {
            val timelineStartMs = overlayImageStartMs.coerceIn(0L, totalTimelineDurationMs())
            val timelineEndMs = if (overlayImageEndMs < 0L) totalTimelineDurationMs()
                else overlayImageEndMs.coerceIn(0L, totalTimelineDurationMs())
            val visibleStartMs = maxOf(timelineStartMs, timelineClipStartMs)
            val visibleEndMs = minOf(timelineEndMs, timelineClipEndMs)
            if (visibleEndMs > visibleStartMs) {
                val localStartUs = (visibleStartMs - timelineClipStartMs) * 1_000L
                val localEndUs = (visibleEndMs - timelineClipStartMs) * 1_000L
                val frameBitmap = imageOverlayFrame(imageLayer)
                transientOverlayBitmaps.add(frameBitmap)
                overlays.add(AnimatedBitmapOverlay(
                    frameBitmap,
                    alphaAt = { timeUs -> if (timeUs in localStartUs..localEndUs) 1f else 0f },
                    scaleAt = { 1f },
                    anchorX = 0f,
                    anchorY = 0f
                ))
            }
        }

        val watermark = watermarkInput.text.toString().trim()
        if (watermark.isNotBlank()) {
            overlays.add(BitmapOverlay.createStaticBitmapOverlay(watermarkOverlay(watermark)))
        }

        val clipDurationUs = (clip.endMs - clip.startMs).coerceAtLeast(1L) * 1000L
        if (clipIndex == 0) {
            val title = introTitleInput.text.toString().trim()
            if (title.isNotBlank()) {
                val subtitle = introSubtitleInput.text.toString().trim()
                val accent = when (introColorSpinner.selectedItemPosition) {
                    1 -> Color.rgb(255, 190, 50)
                    2 -> Color.rgb(177, 108, 255)
                    3 -> Color.WHITE
                    else -> Color.rgb(40, 180, 255)
                }
                val graphic = introGraphic(title, subtitle, accent)
                val showUs = minOf(2_500_000L, clipDurationUs)
                overlays.add(AnimatedBitmapOverlay(
                    graphic,
                    alphaAt = { timeUs ->
                        if (timeUs < 0L || timeUs > showUs) 0f
                        else minOf(
                            (timeUs / 300_000f).coerceIn(0f, 1f),
                            ((showUs - timeUs) / 450_000f).coerceIn(0f, 1f)
                        )
                    },
                    scaleAt = { timeUs -> 0.82f + 0.18f * (timeUs / 300_000f).coerceIn(0f, 1f) },
                    anchorX = 0f,
                    anchorY = -0.30f
                ))
            }
        }
        if (clipIndex == clips.lastIndex) {
            val outroTitle = outroTitleInput.text.toString().trim()
            if (outroTitle.isNotBlank()) {
                val outroSubtitle = outroSubtitleInput.text.toString().trim()
                val accent = when (introColorSpinner.selectedItemPosition) {
                    1 -> Color.rgb(255, 190, 50)
                    2 -> Color.rgb(177, 108, 255)
                    3 -> Color.WHITE
                    else -> Color.rgb(40, 180, 255)
                }
                val outroBitmap = introGraphic(outroTitle, outroSubtitle, accent)
                val showUs = minOf(3_000_000L, clipDurationUs)
                val startUs = clipDurationUs - showUs
                overlays.add(AnimatedBitmapOverlay(
                    outroBitmap,
                    alphaAt = { timeUs ->
                        if (timeUs < startUs || timeUs > clipDurationUs) 0f
                        else minOf(
                            ((timeUs - startUs) / 350_000f).coerceIn(0f, 1f),
                            ((clipDurationUs - timeUs) / 350_000f).coerceIn(0f, 1f)
                        )
                    },
                    scaleAt = { timeUs -> 0.84f + 0.16f * ((timeUs - startUs) / 350_000f).coerceIn(0f, 1f) },
                    anchorX = 0f,
                    anchorY = -0.30f
                ))
            }
        }

        val fadeUs = when (transitionSpinner.selectedItemPosition) {
            1 -> 500_000L
            2 -> 1_000_000L
            3 -> 1_500_000L
            else -> 0L
        }.coerceAtMost(clipDurationUs / 2L)
        if (fadeUs > 0L) {
            val blackFrame = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
            // Fade in every clip after the first, and fade out every clip before the last.
            // This creates a deliberate fade-through-black transition between adjacent clips.
            if (clipIndex > 0) {
                overlays.add(AnimatedBitmapOverlay(
                    blackFrame,
                    alphaAt = { timeUs -> (1f - (timeUs / fadeUs.toFloat()).coerceIn(0f, 1f)) },
                    scaleAt = { 1f }, anchorX = 0f, anchorY = 0f
                ))
            }
            if (clipIndex < clips.lastIndex) {
                overlays.add(AnimatedBitmapOverlay(
                    blackFrame,
                    alphaAt = { timeUs -> ((timeUs - (clipDurationUs - fadeUs)) / fadeUs.toFloat()).coerceIn(0f, 1f) },
                    scaleAt = { 1f }, anchorX = 0f, anchorY = 0f
                ))
            }
        }
        if (overlays.isNotEmpty()) video.add(OverlayEffect(overlays))

        val originalGain = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
            .getOrElse(originalAudioVolumeSpinner.selectedItemPosition) { 1f }
        if (originalGain != 1f) {
            audio.add(GainProcessor(object : GainProcessor.GainProvider {
                override fun getGainFactorAtSamplePosition(samplePosition: Long, sampleRate: Int): Float = originalGain
                override fun isUnityUntil(samplePosition: Long, sampleRate: Int): Long = if (originalGain == 1f) C.TIME_END_OF_SOURCE else C.TIME_UNSET
            }))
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
        return Effects(normalizedAudioProcessors(audio), video)
    }

    private fun decodeOverlayImage(uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = contentResolver.openInputStream(uri) ?: error("Image file পড়া যায়নি")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Unsupported image file" }
        var sample = 1
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 1_600) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("Image decode করা যায়নি")
        val scale = minOf(1f, 1_200f / maxOf(decoded.width, decoded.height).toFloat())
        if (scale >= 1f) return decoded
        return Bitmap.createScaledBitmap(
            decoded, (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1), true
        ).also { decoded.recycle() }
    }

    private fun imageOverlayFrame(source: Bitmap): Bitmap {
        val frame = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(frame)
        val maxDimension = when (overlayImageSizeSpinner.selectedItemPosition) {
            0 -> 210f
            2 -> 480f
            else -> 330f
        }
        val ratio = minOf(
            maxDimension / source.width.toFloat(),
            maxDimension / source.height.toFloat()
        ).coerceAtMost(1f)
        val width = source.width * ratio
        val height = source.height * ratio
        val margin = 42f
        val x = when (overlayImagePositionSpinner.selectedItemPosition) {
            0, 2 -> margin
            1, 3 -> 1280f - width - margin
            else -> (1280f - width) / 2f
        }
        val y = when (overlayImagePositionSpinner.selectedItemPosition) {
            0, 1 -> margin
            2, 3 -> 720f - height - margin
            else -> (720f - height) / 2f
        }
        val alpha = listOf(102, 153, 204, 255)
            .getOrElse(overlayImageOpacitySpinner.selectedItemPosition) { 255 }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha }
        canvas.drawBitmap(source, null, RectF(x, y, x + width, y + height), paint)
        return frame
    }

    private fun applyImageOverlayTiming() {
        if (overlayImageBitmap == null) {
            setStatus("আগে একটি image overlay import করুন।")
            return
        }
        val total = totalTimelineDurationMs()
        if (total <= 0L) {
            setStatus("Image layer timing দেওয়ার আগে video clip যোগ করুন।")
            return
        }
        val start = TimelineTime.parseMillis(overlayImageStartInput.text.toString()) ?: 0L
        val endText = overlayImageEndInput.text.toString().trim()
        val end = if (endText.isBlank()) total else TimelineTime.parseMillis(endText)
        if (start < 0L || end == null || end <= start || end > total) {
            setStatus("Image layer time ভুল। 0 থেকে " + seconds(total) + " সেকেন্ডের মধ্যে start/end দিন।")
            return
        }
        overlayImageStartMs = start
        overlayImageEndMs = if (endText.isBlank()) -1L else end
        persistProjectSettings()
        overlayImageStatus.text = "Image layer • " + seconds(start) + "s → " +
            if (overlayImageEndMs < 0L) "timeline end" else seconds(end) + "s"
        setStatus("Image layer timing apply হয়েছে।")
    }

    private fun subtitleBaselineY(): Float = when (captionPositionSpinner.selectedItemPosition) {
        0 -> 625f
        1 -> 360f
        else -> 170f
    }

    private fun subtitleTextSize(): Float = when (captionSizeSpinner.selectedItemPosition) {
        0 -> 40f
        2 -> 70f
        else -> 54f
    }

    private fun subtitleTextColor(): Int = when (captionColorSpinner.selectedItemPosition) {
        1 -> Color.YELLOW
        2 -> Color.CYAN
        else -> Color.WHITE
    }

    private fun readSubtitleSource(uri: Uri): String {
        val limit = 1_048_576
        val output = ByteArrayOutputStream()
        contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(8_192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= limit) { "SRT file 1 MB-এর বেশি হতে পারবে না" }
                output.write(buffer, 0, count)
            }
        } ?: error("Subtitle file পড়া যায়নি")
        return String(output.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun textOverlay(text: String, baselineY: Float, textSize: Float, textColor: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            this.textSize = textSize.coerceIn(28f, 72f)
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD)
            setShadowLayer(5f, 2f, 2f, Color.BLACK)
        }
        val maxTextWidth = 1_080f
        val lines = mutableListOf<String>()
        text.replace("\r", "").split('\n').forEach { sourceLine ->
            var remaining = sourceLine.trim()
            if (remaining.isEmpty() && lines.size < 9) lines.add("")
            while (remaining.isNotEmpty() && lines.size < 9) {
                val fit = paint.breakText(remaining, true, maxTextWidth, null)
                    .coerceIn(1, remaining.length)
                var count = fit
                if (fit < remaining.length) {
                    val space = remaining.lastIndexOf(' ', fit - 1)
                    if (space > 0) count = space
                }
                lines.add(remaining.substring(0, count).trim())
                remaining = remaining.substring(count).trimStart()
            }
        }
        if (lines.isEmpty()) lines.add("")
        val lineHeight = paint.textSize * 1.22f
        val firstBaseline = when (captionPositionSpinner.selectedItemPosition) {
            0 -> baselineY - (lines.lastIndex * lineHeight)
            1 -> baselineY - (lines.lastIndex * lineHeight / 2f)
            else -> 96f
        }
        val measuredWidth = (lines.maxOfOrNull { paint.measureText(it) } ?: 0f)
            .coerceAtMost(maxTextWidth)
        val boxWidth = (measuredWidth + 52f).coerceAtMost(1_160f)
        val boxTop = firstBaseline - paint.textSize - 22f
        val boxBottom = firstBaseline + (lines.lastIndex * lineHeight) + 18f
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(178, 0, 0, 0) }
        canvas.drawRoundRect(640f - boxWidth / 2f, boxTop, 640f + boxWidth / 2f, boxBottom, 22f, 22f, bg)
        lines.forEachIndexed { index, line ->
            canvas.drawText(line, 640f, firstBaseline + index * lineHeight, paint)
        }
        return bitmap
    }

    private fun watermarkOverlay(text: String): Bitmap {
        val bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 28f
            textAlign = Paint.Align.RIGHT
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setShadowLayer(4f, 1f, 1f, Color.BLACK)
        }
        val shown = text.take(32)
        val width = paint.measureText(shown) + 34f
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(105, 0, 0, 0) }
        canvas.drawRoundRect(1235f - width, 28f, 1235f, 86f, 16f, 16f, bg)
        canvas.drawText(shown, 1218f, 66f, paint)
        return bitmap
    }

    private fun introGraphic(title: String, subtitle: String, accent: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(1120, 300, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(224, 5, 12, 28) }
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; style = Paint.Style.STROKE; strokeWidth = 7f }
        canvas.drawRoundRect(12f, 12f, 1108f, 288f, 38f, 38f, bg)
        canvas.drawRoundRect(12f, 12f, 1108f, 288f, 38f, 38f, edge)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 82f; textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD)
            setShadowLayer(8f, 2f, 2f, accent)
        }
        canvas.drawText(title.take(26), 560f, if (subtitle.isBlank()) 178f else 150f, titlePaint)
        if (subtitle.isNotBlank()) {
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent; textSize = 38f; textAlign = Paint.Align.CENTER
                typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            }
            canvas.drawText(subtitle.take(48), 560f, 222f, subPaint)
        }
        return bitmap
    }

    private inner class AnimatedBitmapOverlay(
        private val bitmap: Bitmap,
        private val alphaAt: (Long) -> Float,
        private val scaleAt: (Long) -> Float,
        private val anchorX: Float,
        private val anchorY: Float
    ) : BitmapOverlay() {
        override fun getBitmap(presentationTimeUs: Long): Bitmap = bitmap

        override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
            val scale = scaleAt(presentationTimeUs).coerceIn(0.01f, 1f)
            return StaticOverlaySettings.Builder()
                .setAlphaScale(alphaAt(presentationTimeUs).coerceIn(0f, 1f))
                .setScale(scale, scale)
                .setBackgroundFrameAnchor(anchorX, anchorY)
                .setOverlayFrameAnchor(0f, 0f)
                .build()
        }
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

    private fun seconds(ms: Long): String = TimelineTime.formatMillis(ms)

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

    override fun onResume() {
        super.onResume()
        startPlayheadTicker()
    }

    override fun onPause() {
        stopPlayheadTicker()
        persistProjectSettings()
        super.onPause()
    }

    override fun onDestroy() {
        if (::playerView.isInitialized) playerView.player = null
        player?.release()
        player = null
        overlayImageBitmap?.recycle()
        overlayImageBitmap = null
        if (::projectStore.isInitialized) projectStore.close()
        worker.shutdown()
        super.onDestroy()
    }
}
