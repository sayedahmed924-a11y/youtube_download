package com.mediadownloader

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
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
    private lateinit var mediaInfo: TextView
    private lateinit var startInput: EditText
    private lateinit var durationInput: EditText
    private var selectedMediaPath: String? = null
    private var mergePaths = mutableListOf<String>()

    companion object {
        private const val PICK_MEDIA = 801
        private const val PICK_MERGE = 802
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        requestLegacyStoragePermissionIfNeeded()

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            setPadding(24, 28, 24, 24)
        }
        fun addText(text: String, size: Float = 15f) {
            content.addView(TextView(this).apply {
                this.text = text
                textSize = size
                setPadding(0, 12, 0, 8)
            })
        }
        fun addButton(text: String, action: () -> Unit) {
            content.addView(Button(this).apply {
                this.text = text
                setOnClickListener { action() }
            })
        }

        addText("Media Downloader", 26f)
        urlInput = EditText(this).apply {
            hint = "الصق رابط الفيديو هنا"
            textSize = 16f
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
            text = "بدء التنزيل في الخلفية"
            setOnClickListener { startBackgroundDownload() }
        }
        content.addView(downloadButton)
        status = TextView(this).apply {
            text = "جاهز. الصق رابطاً ثم حلّله."
            textSize = 16f
            setPadding(0, 18, 0, 12)
        }
        content.addView(status)
        details = TextView(this).apply { textSize = 13f }
        content.addView(details)

        addText("أدوات تحرير الفيديو", 21f)
        addButton("اختيار فيديو من الهاتف") { chooseMedia(false) }
        mediaInfo = TextView(this).apply { text = "لم يتم اختيار ملف"; textSize = 14f }
        content.addView(mediaInfo)
        startInput = EditText(this).apply {
            hint = "بداية القص بالثواني (مثال 12.5)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        content.addView(startInput)
        durationInput = EditText(this).apply {
            hint = "مدة المقطع بالثواني (مثال 30)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        content.addView(durationInput)
        addButton("قص المقطع وحفظه") { trimSelected() }
        addButton("تحويل الفيديو إلى MP3") { convertSelectedToMp3() }
        addButton("اختيار مقطعين أو أكثر للدمج") { chooseMedia(true) }
        addButton("دمج المقاطع المحددة") { mergeSelected() }
        addButton("فحص معلومات ملف الفيديو") { probeSelected() }

        styleProfessional(content)
        window.statusBarColor = Color.rgb(18, 36, 68)
        window.navigationBarColor = Color.rgb(244, 247, 252)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(244, 247, 252))
            clipToPadding = false
            addView(content)
        }
        setContentView(scroll)
    }


    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun roundedBackground(fill: Int, stroke: Int, radius: Int = 14): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), stroke)
        }

    private fun styleProfessional(layout: LinearLayout) {
        val navy = Color.rgb(18, 36, 68)
        val blue = Color.rgb(43, 105, 211)
        val muted = Color.rgb(105, 120, 143)
        val border = Color.rgb(222, 230, 241)
        layout.setBackgroundColor(Color.rgb(244, 247, 252))
        layout.layoutDirection = View.LAYOUT_DIRECTION_RTL
        layout.setPadding(dp(18), dp(22), dp(18), dp(24))

        for (index in 0 until layout.childCount) {
            val child = layout.getChildAt(index)
            when (child) {
                is Button -> {
                    val primary = child.text.toString().contains("بدء التنزيل") ||
                        child.text.toString().contains("قص المقطع") ||
                        child.text.toString().contains("دمج المقاطع")
                    child.isAllCaps = false
                    child.textSize = 14f
                    child.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    child.setTextColor(if (primary) Color.WHITE else blue)
                    child.background = roundedBackground(
                        if (primary) blue else Color.rgb(237, 243, 252),
                        if (primary) blue else Color.rgb(218, 229, 246),
                        12
                    )
                    child.minHeight = dp(50)
                    child.stateListAnimator = null
                    child.setPadding(dp(12), dp(8), dp(12), dp(8))
                    val params = child.layoutParams as? LinearLayout.LayoutParams
                    params?.let {
                        it.height = dp(50)
                        it.bottomMargin = dp(9)
                        child.layoutParams = it
                    }
                }
                is EditText -> {
                    child.textSize = 15f
                    child.setTextColor(Color.rgb(34, 48, 69))
                    child.setHintTextColor(Color.rgb(145, 158, 178))
                    child.background = roundedBackground(Color.WHITE, border, 12)
                    child.setPadding(dp(13), dp(10), dp(13), dp(10))
                    child.layoutDirection = View.LAYOUT_DIRECTION_RTL
                    val params = child.layoutParams as? LinearLayout.LayoutParams
                    params?.let {
                        it.height = if (it.height > dp(65)) it.height else dp(54)
                        it.bottomMargin = dp(10)
                        child.layoutParams = it
                    }
                }
                is Spinner -> {
                    child.background = roundedBackground(Color.WHITE, border, 12)
                    child.setPadding(dp(10), 0, dp(10), 0)
                }
                is TextView -> {
                    child.setTextColor(muted)
                    child.textSize = 14f
                    child.setPadding(0, dp(10), 0, dp(8))
                    val label = child.text.toString()
                    when {
                        label == "Media Downloader" -> {
                            child.textSize = 26f
                            child.typeface = Typeface.create("sans-serif", Typeface.BOLD)
                            child.setTextColor(Color.WHITE)
                            child.background = GradientDrawable(
                                GradientDrawable.Orientation.LEFT_RIGHT,
                                intArrayOf(navy, Color.rgb(39, 83, 145))
                            ).apply { cornerRadius = dp(18).toFloat() }
                            child.setPadding(dp(17), dp(18), dp(17), dp(18))
                        }
                        label == "أدوات تحرير الفيديو" -> {
                            child.textSize = 20f
                            child.typeface = Typeface.create("sans-serif", Typeface.BOLD)
                            child.setTextColor(navy)
                            child.setPadding(0, dp(24), 0, dp(8))
                        }
                        label.startsWith("جاهز") -> {
                            child.setTextColor(Color.rgb(20, 130, 91))
                            child.background = roundedBackground(
                                Color.rgb(235, 248, 242), Color.rgb(210, 237, 224), 10
                            )
                            child.setPadding(dp(12), dp(12), dp(12), dp(12))
                        }
                        else -> {
                            child.setTextColor(muted)
                        }
                    }
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 700)
        }
    }

    private fun requestLegacyStoragePermissionIfNeeded() {
        if (Build.VERSION.SDK_INT in 23..28 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                701
            )
        }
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
                if (!Python.isStarted()) Python.start(AndroidPlatform(applicationContext))
                val result = Python.getInstance().getModule("engine").callAttr("analyze_url", url).toString()
                runOnUiThread {
                    details.text = result
                    setBusy(false, "اكتمل تحليل الرابط.")
                }
            } catch (error: Exception) {
                runOnUiThread { setBusy(false, "تعذر التحليل: ${error.message}") }
            }
        }
    }

    private fun startBackgroundDownload() {
        val url = urlInput.text.toString().trim()
        if (url.isBlank()) {
            status.text = "أدخل رابط الفيديو أولاً."
            return
        }
        val intent = Intent(this, DownloadService::class.java).apply {
            action = DownloadService.ACTION_START
            putExtra(DownloadService.EXTRA_URL, url)
            putExtra(DownloadService.EXTRA_MAX_HEIGHT, selectedMaxHeight() ?: 0)
        }
        try {
            ContextCompat.startForegroundService(this, intent)
            status.text = "بدأ التنزيل في الخلفية. تابع الإشعار لمعرفة التقدم أو الإلغاء."
        } catch (error: Exception) {
            status.text = "تعذر بدء خدمة التنزيل: ${error.message}"
        }
    }

    private fun chooseMedia(multiple: Boolean) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
        }
        startActivityForResult(intent, if (multiple) PICK_MERGE else PICK_MEDIA)
    }

    @Deprecated("Using the platform document picker for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == PICK_MEDIA) {
            data.data?.let { uri ->
                worker.execute {
                    try {
                        val path = copyUriToApp(uri)
                        runOnUiThread {
                            selectedMediaPath = path
                            mediaInfo.text = "الملف المحدد: ${File(path).name}"
                            status.text = "تم اختيار ملف الفيديو."
                        }
                    } catch (e: Exception) {
                        runOnUiThread { status.text = "تعذر قراءة الملف: ${e.message}" }
                    }
                }
            }
        } else if (requestCode == PICK_MERGE) {
            val uris = mutableListOf<Uri>()
            data.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
            } ?: data.data?.let { uris.add(it) }
            worker.execute {
                try {
                    val paths = uris.map { copyUriToApp(it) }
                    runOnUiThread {
                        mergePaths = paths.toMutableList()
                        status.text = "تم تجهيز ${paths.size} ملفات للدمج."
                    }
                } catch (e: Exception) {
                    runOnUiThread { status.text = "تعذر تجهيز ملفات الدمج: ${e.message}" }
                }
            }
        }
    }

    private fun copyUriToApp(uri: Uri): String {
        val dir = File(cacheDir, "selected_media").apply { mkdirs() }
        val name = "media_${System.nanoTime()}.mp4"
        val target = File(dir, name)
        contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("لا يمكن فتح الملف المحدد")
        return target.absolutePath
    }

    private fun outputFile(extension: String): File {
        val dir = File(getExternalFilesDir(null) ?: filesDir, "Processed").apply { mkdirs() }
        return File(dir, "Media_${System.currentTimeMillis()}_${System.nanoTime()}.$extension")
    }

    private fun publishResult(result: MediaProcessor.Result) {
        if (!result.success) {
            status.text = "فشلت المعالجة: ${result.message}"
            return
        }
        try {
            val uri = MediaOutput.publish(this, File(result.outputPath))
            status.text = if (uri != null) "اكتملت المعالجة وحُفظ الملف في Downloads/MediaDownloader"
                else "اكتملت المعالجة: ${result.outputPath}"
        } catch (e: Exception) {
            status.text = "اكتملت المعالجة لكن تعذر النشر في Downloads: ${e.message}"
        }
    }

    private fun trimSelected() {
        val input = selectedMediaPath
        if (input == null) { status.text = "اختر فيديو أولاً."; return }
        val start = startInput.text.toString().toDoubleOrNull()
        val duration = durationInput.text.toString().toDoubleOrNull()
        if (start == null || duration == null || start < 0 || duration <= 0) {
            status.text = "أدخل بداية ومدة صحيحتين بالثواني."; return
        }
        status.text = "جارٍ قص الفيديو..."
        try {
            MediaProcessor.trim(input, outputFile("mp4").absolutePath, start, duration) { result ->
                runOnUiThread { publishResult(result) }
            }
        } catch (error: Exception) {
            status.text = "تعذر بدء القص: ${error.message}"
        }
    }

    private fun convertSelectedToMp3() {
        val input = selectedMediaPath
        if (input == null) { status.text = "اختر فيديو أولاً."; return }
        status.text = "جارٍ تحويل الصوت إلى MP3..."
        try {
            MediaProcessor.extractMp3(input, outputFile("mp3").absolutePath) { result ->
                runOnUiThread { publishResult(result) }
            }
        } catch (error: Exception) {
            status.text = "تعذر بدء التحويل: ${error.message}"
        }
    }

    private fun mergeSelected() {
        if (mergePaths.size < 2) { status.text = "اختر ملفين على الأقل."; return }
        status.text = "جارٍ دمج المقاطع..."
        try {
            MediaProcessor.merge(mergePaths, outputFile("mp4").absolutePath) { result ->
                runOnUiThread { publishResult(result) }
            }
        } catch (error: Exception) {
            status.text = "تعذر بدء الدمج: ${error.message}"
        }
    }

    private fun probeSelected() {
        val input = selectedMediaPath
        if (input == null) { status.text = "اختر فيديو أولاً."; return }
        status.text = "جارٍ فحص الملف..."
        try {
            MediaProcessor.probe(input) { info ->
                runOnUiThread { status.text = info ?: "تعذر قراءة معلومات الملف." }
            }
        } catch (error: Exception) {
            status.text = "تعذر فحص الملف: ${error.message}"
        }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
