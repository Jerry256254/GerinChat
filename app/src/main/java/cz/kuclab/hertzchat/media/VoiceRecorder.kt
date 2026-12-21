package cz.kuclab.hertzchat.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/** Records a short AAC/M4A voice message to a private file until sending finishes. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    fun start(): File {
        cancel()
        val file = File(context.filesDir, "voice_${System.currentTimeMillis()}.m4a")
        outputFile = file
        @Suppress("DEPRECATION")
        val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            MediaRecorder()
        }
        try {
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(44_100)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            startedAtMs = System.currentTimeMillis()
            return file
        } catch (error: Exception) {
            runCatching { mediaRecorder.release() }
            runCatching { file.delete() }
            outputFile = null
            throw error
        }
    }

    /** Current input level 0..32767 for the live recording visual - 0 when not recording. */
    fun maxAmplitude(): Int = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)

    /** Returns the non-empty recorded file and its duration, or null after a recorder failure. */
    fun stop(): Pair<File, Long>? {
        val mediaRecorder = recorder ?: return null
        val file = outputFile ?: return null
        return try {
            mediaRecorder.stop()
            if (!file.exists() || file.length() <= 0L) {
                runCatching { file.delete() }
                null
            } else {
                file to (System.currentTimeMillis() - startedAtMs)
            }
        } catch (_: Exception) {
            runCatching { file.delete() }
            null
        } finally {
            runCatching { mediaRecorder.release() }
            recorder = null
            outputFile = null
            startedAtMs = 0L
        }
    }

    fun cancel() {
        val active = recorder
        recorder = null
        if (active != null) {
            runCatching { active.stop() }
            runCatching { active.release() }
        }
        outputFile?.let { runCatching { it.delete() } }
        outputFile = null
        startedAtMs = 0L
    }
}
