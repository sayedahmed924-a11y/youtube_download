package com.mediadownloader

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var urlInput: EditText
    private lateinit var qualitySpinner: Spinner
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var analyzeButton: Button
    private lateinit var downloadButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(this))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
        }

        val heading = TextView(this).apply {
            text = "Media Downloader"
            textSize = 26f
            setPadding(0, 0, 0, 22)
        }
        content.addView(heading)

        urlInput = EditText(this).apply {
            hint = "الصق رابط الفيديو هنا"
            textSize = 16f
            singleLine = false
            minLines = 2
        }
        content.addView(urlInput)

        qualitySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("أفضل جودة متاحة", "1080p كحد أقصى", "720p كحد أقصى", "480p كحد أقصى")
            )
        }
        content.addView(qualitySpinner)

        analyzeButton = Button(this).apply {
            text = "تحليل الرابط"
            setOnClickListener { analyze() }
        }
        content.addView(analyzeButton)

        downloadButton = Button(this).apply {
            text = "تنزيل"
            setOnClickListener { download() }
        }
        content.addView(downloadButton)

        status = TextView(this).apply {
            text = "جاهز. الصق رابطاً ثم حلّله."
            textSize = 16f
            setPadding(0, 18, 0, 12)
        }
        content.addView(status)

        details = TextView(this).apply {
            textSize = 14f
        }
        content.addView(details)

        scroll.addView(content)
        root.addView(scroll)
        setContentView(root)
    }

    private fun selectedMaxHeight(): Int? = when (qualitySpinner.selectedItemPosition) {
        1 -> 1080
        2 -> 720
        3 -> 480
        else -> null
    }

    private fun setBusy(busy: Boolean, message: String) {
        analyzeButton.isEnabled = !busy
        downloadButton.isEnabled = !busy
        status.text = message
    }

    private fun analyze() {
        val url = urlInput.text.toString().trim()
        if (url.isBlank()) {
            status.text = "أدخل رابط الفيديو أولاً."
            return
        }

        setBusy(true, "جارٍ تحليل الرابط...")
        worker.execute {
            try {
                val module = Python.getInstance().getModule("engine")
                val result = module.callAttr("analyze_url", url).toString()
                runOnUiThread {
                    details.text = result
                    setBusy(false, "اكتمل تحليل الرابط.")
                }
            } catch (error: Exception) {
                runOnUiThread {
                    setBusy(false, "تعذر التحليل: ${error.message}")
                }
            }
        }
    }

    private fun download() {
        val url = urlInput.text.toString().trim()
        if (url.isBlank()) {
            status.text = "أدخل رابط الفيديو أولاً."
            return
        }

        val outputDir = getExternalFilesDir("Downloads") ?: filesDir
        val maxHeight = selectedMaxHeight()

        setBusy(true, "بدأ التنزيل. اترك التطبيق مفتوحاً في هذه النسخة التجريبية...")
        worker.execute {
            try {
                val module = Python.getInstance().getModule("engine")
                val result = module.callAttr(
                    "download_video",
                    url,
                    outputDir.absolutePath,
                    maxHeight
                ).toString()
                runOnUiThread {
                    details.text = result
                    setBusy(false, "اكتمل التنزيل داخل مجلد التطبيق.")
                }
            } catch (error: Exception) {
                runOnUiThread {
                    setBusy(false, "فشل التنزيل: ${error.message}")
                }
            }
        }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
