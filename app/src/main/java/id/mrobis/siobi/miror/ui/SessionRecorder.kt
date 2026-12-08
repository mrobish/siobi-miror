package id.mrobis.siobi.miror.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.provider.MediaStore
import java.nio.ByteBuffer

/**
 * Merekam layar mirror menjadi video MP4 di Movies/siobi miror.
 * Frame bitmap dimasukkan sebagai YUV420 ke encoder AVC.
 */
class SessionRecorder(private val context: Context) {

    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var muxerStarted = false
    private var width = 0
    private var height = 0
    private var startNs = 0L
    private var outputUri: android.net.Uri? = null
    private var fd: android.os.ParcelFileDescriptor? = null

    val isRecording: Boolean get() = codec != null

    fun start(frameWidth: Int, frameHeight: Int): Boolean {
        if (isRecording || frameWidth <= 0 || frameHeight <= 0) return false
        // Encoder butuh dimensi genap, batasi lebar maksimum 1280.
        val scale = if (frameWidth > 1280) 1280f / frameWidth else 1f
        width = ((frameWidth * scale).toInt() / 2) * 2
        height = ((frameHeight * scale).toInt() / 2) * 2
        if (width <= 0 || height <= 0) return false

        return try {
            val name = "siobi-miror-${System.currentTimeMillis()}.mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/siobi miror")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val uri = context.contentResolver.insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values
            ) ?: return false
            outputUri = uri
            fd = context.contentResolver.openFileDescriptor(uri, "w") ?: return false
            muxer = MediaMuxer(fd!!.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val format = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC, width, height
            ).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
                )
                setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 10)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            trackIndex = -1
            muxerStarted = false
            startNs = System.nanoTime()
            true
        } catch (e: Exception) {
            releaseQuietly()
            false
        }
    }

    fun writeFrame(bitmap: Bitmap) {
        val encoder = codec ?: return
        try {
            val scaled = if (bitmap.width == width && bitmap.height == height) {
                bitmap
            } else {
                Bitmap.createScaledBitmap(bitmap, width, height, true)
            }
            val inputIndex = encoder.dequeueInputBuffer(10_000)
            if (inputIndex >= 0) {
                val image = encoder.getInputImage(inputIndex)
                if (image != null) {
                    fillYuv420Image(scaled, image)
                    val ptsUs = (System.nanoTime() - startNs) / 1_000
                    encoder.queueInputBuffer(inputIndex, 0, 0, ptsUs, 0)
                }
            }
            if (scaled !== bitmap) scaled.recycle()
            drainEncoder(endOfStream = false)
        } catch (e: Exception) {
            // Frame gagal tidak menghentikan sesi.
        }
    }

    fun stop(): Boolean {
        val encoder = codec ?: return false
        return try {
            val inputIndex = encoder.dequeueInputBuffer(10_000)
            if (inputIndex >= 0) {
                encoder.queueInputBuffer(
                    inputIndex, 0, 0,
                    (System.nanoTime() - startNs) / 1_000,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                )
            }
            drainEncoder(endOfStream = true)
            true
        } catch (e: Exception) {
            false
        } finally {
            releaseQuietly()
        }
    }

    private fun drainEncoder(endOfStream: Boolean) {
        val encoder = codec ?: return
        val info = MediaCodec.BufferInfo()
        while (true) {
            val outputIndex = encoder.dequeueOutputBuffer(info, if (endOfStream) 10_000 else 0)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                    // Beri kesempatan encoder menyelesaikan EOS.
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    return
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer!!.addTrack(encoder.outputFormat)
                        muxer!!.start()
                        muxerStarted = true
                    }
                }
                outputIndex >= 0 -> {
                    val outputBuffer = encoder.getOutputBuffer(outputIndex)
                    if (outputBuffer != null && info.size > 0 && muxerStarted &&
                        info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                    ) {
                        outputBuffer.position(info.offset)
                        outputBuffer.limit(info.offset + info.size)
                        muxer!!.writeSampleData(trackIndex, outputBuffer, info)
                    }
                    encoder.releaseOutputBuffer(outputIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    if (!endOfStream) return
                }
                else -> return
            }
        }
    }

    private fun fillYuv420Image(bitmap: Bitmap, image: android.media.Image) {
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val planes = image.planes
        val yBuffer = planes[0].buffer
        val uBuffer = planes[1].buffer
        val vBuffer = planes[2].buffer
        val yRowStride = planes[0].rowStride
        val uRowStride = planes[1].rowStride
        val vRowStride = planes[2].rowStride
        val uPixelStride = planes[1].pixelStride
        val vPixelStride = planes[2].pixelStride
        for (y in 0 until height) {
            for (x in 0 until width) {
                val pixel = pixels[y * width + x]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val yValue = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yBuffer.put(y * yRowStride + x, yValue.coerceIn(0, 255).toByte())
                if (x % 2 == 0 && y % 2 == 0) {
                    val uValue = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val vValue = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    uBuffer.put(
                        (y / 2) * uRowStride + (x / 2) * uPixelStride,
                        uValue.coerceIn(0, 255).toByte()
                    )
                    vBuffer.put(
                        (y / 2) * vRowStride + (x / 2) * vPixelStride,
                        vValue.coerceIn(0, 255).toByte()
                    )
                }
            }
        }
    }

    private fun releaseQuietly() {
        try { codec?.stop() } catch (e: Exception) { }
        try { codec?.release() } catch (e: Exception) { }
        codec = null
        try { if (muxerStarted) muxer?.stop() } catch (e: Exception) { }
        try { muxer?.release() } catch (e: Exception) { }
        muxer = null
        muxerStarted = false
        try { fd?.close() } catch (e: Exception) { }
        fd = null
        val uri = outputUri
        if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                context.contentResolver.update(uri, values, null, null)
            } catch (e: Exception) { }
        }
        outputUri = null
    }
}
