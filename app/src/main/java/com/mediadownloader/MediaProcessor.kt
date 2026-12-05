package com.mediadownloader

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File

/**
 * On-device media processing backed by the bundled FFmpegKit Android libraries.
 * Operations run asynchronously; callers must dispatch UI updates to the main thread.
 */
object MediaProcessor {
    data class Result(
        val success: Boolean,
        val outputPath: String,
        val message: String
    )

    private fun quote(value: String): String =
        "'" + value.replace("'", "'\\''") + "'"

    private fun validateInput(path: String) {
        require(path.isNotBlank()) { "مسار الملف فارغ" }
        require(File(path).isFile) { "الملف المحدد غير موجود أو لم يعد متاحاً" }
    }

    private fun prepareOutput(path: String) {
        require(path.isNotBlank()) { "مسار الحفظ فارغ" }
        val output = File(path).absoluteFile
        output.parentFile?.let {
            if (!it.exists() && !it.mkdirs()) {
                throw IllegalStateException("تعذر إنشاء مجلد حفظ الناتج")
            }
        }
        if (output.exists() && !output.delete()) {
            throw IllegalStateException("تعذر استبدال ملف ناتج سابق")
        }
    }

    private fun finish(
        session: com.arthenica.ffmpegkit.FFmpegSession,
        outputPath: String,
        callback: (Result) -> Unit
    ) {
        val output = File(outputPath)
        val success = ReturnCode.isSuccess(session.returnCode) && output.isFile && output.length() > 0L
        if (!success) output.delete()
        callback(
            Result(
                success = success,
                outputPath = outputPath,
                message = if (success) "اكتملت المعالجة" else
                    (session.failStackTrace?.takeIf { it.isNotBlank() }
                        ?: "فشلت المعالجة. رمز FFmpeg: \${session.returnCode}")
            )
        )
    }

    fun trim(
        inputPath: String,
        outputPath: String,
        startSeconds: Double,
        durationSeconds: Double,
        callback: (Result) -> Unit
    ) {
        validateInput(inputPath)
        require(startSeconds.isFinite() && startSeconds >= 0.0) { "بداية المقطع غير صحيحة" }
        require(durationSeconds.isFinite() && durationSeconds > 0.0) { "مدة المقطع يجب أن تكون أكبر من صفر" }
        prepareOutput(outputPath)
        // Re-encoding avoids container/codec-copy failures for common non-MP4 sources.
        val command = "-y -ss $startSeconds -i \${quote(inputPath)} -t $durationSeconds " +
            "-map 0:v:0 -map 0:a:0? -c:v libx264 -preset veryfast -crf 23 " +
            "-c:a aac -b:a 160k -movflags +faststart \${quote(outputPath)}"
        FFmpegKit.executeAsync(command) { session -> finish(session, outputPath, callback) }
    }

    fun extractMp3(
        inputPath: String,
        outputPath: String,
        callback: (Result) -> Unit
    ) {
        validateInput(inputPath)
        prepareOutput(outputPath)
        val command = "-y -i \${quote(inputPath)} -vn -codec:a libmp3lame -q:a 2 \${quote(outputPath)}"
        FFmpegKit.executeAsync(command) { session -> finish(session, outputPath, callback) }
    }

    fun merge(
        inputPaths: List<String>,
        outputPath: String,
        callback: (Result) -> Unit
    ) {
        require(inputPaths.size >= 2) { "اختر ملفين على الأقل للدمج" }
        inputPaths.forEach(::validateInput)
        require(inputPaths.map { File(it).canonicalPath }.distinct().size == inputPaths.size) {
            "يوجد ملف مكرر في قائمة الدمج"
        }
        prepareOutput(outputPath)
        val output = File(outputPath)
        val listFile = File(output.parentFile ?: output.absoluteFile.parentFile, "ffmpeg_concat_\${System.nanoTime()}.txt")
        try {
            listFile.writeText(
                inputPaths.joinToString("\n") { path ->
                    "file '" + File(path).canonicalPath.replace("'", "'\\''") + "'"
                },
                Charsets.UTF_8
            )
        } catch (error: Exception) {
            listFile.delete()
            throw IllegalStateException("تعذر تجهيز قائمة ملفات الدمج: \${error.message}", error)
        }
        // The concat demuxer requires matching stream layouts/codecs; FFmpeg errors are
        // surfaced to the user and failed/partial output files are removed.
        val command = "-y -f concat -safe 0 -i \${quote(listFile.absolutePath)} -c copy \${quote(outputPath)}"
        FFmpegKit.executeAsync(command) { session ->
            listFile.delete()
            finish(session, outputPath, callback)
        }
    }

    fun probe(inputPath: String, callback: (String?) -> Unit) {
        validateInput(inputPath)
        FFprobeKit.getMediaInformationAsync(inputPath) { session ->
            val info = session.mediaInformation
            callback(info?.allProperties?.toString())
        }
    }
}
