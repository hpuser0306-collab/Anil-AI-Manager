package com.anil.aimanager

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

class MainActivity : ComponentActivity() {

    private lateinit var selectedVideoText: TextView
    private lateinit var statusText: TextView
    private var selectedVideoUri: Uri? = null

    private val videoPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedVideoUri = uri
            showSelectedVideo(uri)
            statusText.text =
                "ভিডিও নির্বাচন হয়েছে। এডিটিং, SEO ও YouTube upload চালু করতে পরবর্তী সার্ভিস সংযোগ প্রয়োজন।"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 40, 28, 28)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val heading = TextView(this).apply {
            text = "ANIL AI MANAGER PRO"
            textSize = 24f
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "ভিডিও দিন — কাজের অবস্থা এখানে দেখুন"
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 28)
        }

        val chooseButton = Button(this).apply {
            text = "ভিডিও নির্বাচন করুন"
            setOnClickListener {
                videoPicker.launch(arrayOf("video/*"))
            }
        }

        selectedVideoText = TextView(this).apply {
            text = "এখনো কোনো ভিডিও নির্বাচন করা হয়নি"
            textSize = 14f
            setPadding(0, 22, 0, 16)
        }

        statusText = TextView(this).apply {
            text = "প্রস্তুত"
            textSize = 14f
            setPadding(0, 8, 0, 0)
        }

        root.addView(heading)
        root.addView(subtitle)
        root.addView(chooseButton)
        root.addView(selectedVideoText)
        root.addView(statusText)
        setContentView(root)
    }

    private fun showSelectedVideo(uri: Uri) {
        val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: "Selected video"
        selectedVideoText.text = "নির্বাচিত ভিডিও: $name"
    }

    private fun queryDisplayName(uri: Uri): String? {
        return contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameColumn >= 0 && cursor.moveToFirst()) cursor.getString(nameColumn) else null
        }
    }
}
