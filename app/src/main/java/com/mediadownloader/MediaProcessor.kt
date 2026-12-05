package com.mediadownloader

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File

/**
 * On-device media processing backed by the bundled FFmpegKit Android libraries.
 * All operations are asynchronous and return their completion through callbacks.
 */
object MediaProcessor {
    data class Result(
        val success: Boolean,
        val outputPath: String,
        val message: String
    )

    private fun quote(value: String): String =
        "'" + value.replace("'", "'\\''") + "'"

    private fun finish(
        session: com.arthenica.ffmpegkit.FFmpegSession,
        outputPath: String,
        callback: (Result) -> Unit
    ) {
        val success = ReturnCode.isSuccess(session.returnCode)
        callback(
            Result(
                success = success,
                outputPath = outputPath,
                message = if (success) "اكتملت المعالجة" else
                    (session.failStackTrace ?: "فشلت المعالجة برمز: ${session.returnCode}")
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
        require(startSeconds >= 0.0) { "بداية المقطع غير صحيحة" }
        require(durationSeconds > 0.0) { "مدة المقطع يجب أن تكون أكبر من صفر" }
        File(outputPath).parentFile?.mkdirs()
        val command = "-y -ss $startSeconds -i ${quote(inputPath)} -t $durationSeconds -map 0 -c copy ${quote(outputPath)}"
        FFmpegKit.executeAsync(command) { session -> finish(session, outputPath, callback) }
    }

    fun extractMp3(
        inputPath: String,
        outputPath: String,
        callback: (Result) -> Unit
    ) {
        File(outputPath).parentFile?.mkdirs()
        val command = "-y -i ${quote(inputPath)} -vn -codec:a libmp3lame -q:a 2 ${quote(outputPath)}"
        FFmpegKit.executeAsync(command) { session -> finish(session, outputPath, callback) }
    }

    fun merge(
        inputPaths: List<String>,
        outputPath: String,
        callback: (Result) -> Unit
    ) {
        require(inputPaths.size >= 2) { "اختر ملفين على الأقل للدمج" }
        val output = File(outputPath)
        output.parentFile?.mkdirs()
        val listFile = File(output.parentFile ?: output.absoluteFile.parentFile, "ffmpeg_concat_${System.nanoTime()}.txt")
        listFile.writeText(
            inputPaths.joinToString("\n") { path ->
                "file '" + File(path).absolutePath.replace("'", "'\\''") + "'"
            },
            Charsets.UTF_8
        )
        val command = "-y -f concat -safe 0 -i ${quote(listFile.absolutePath)} -c copy ${quote(outputPath)}"
        FFmpegKit.executeAsync(command) { session ->
            listFile.delete()
            finish(session, outputPath, callback)
        }
    }

    fun probe(inputPath: String, callback: (String?) -> Unit) {
        FFprobeKit.getMediaInformationAsync(inputPath) { session ->
            val info = session.mediaInformation
            callback(info?.allProperties?.toString())
        }
    }
}
