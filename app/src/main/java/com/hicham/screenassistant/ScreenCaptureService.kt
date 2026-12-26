package com.hicham.screenassistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.atomic.AtomicBoolean
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

class ScreenCaptureService : Service() {
    companion object {
        const val ACTION_STOP = "com.hicham.screenassistant.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "capture_result_code"
        const val EXTRA_RESULT_DATA = "capture_result_data"
        const val EXTRA_SINGLE_SCAN = "capture_single_scan"
        const val ACTION_OCR_RESULT = "com.hicham.screenassistant.OCR_RESULT"
        const val EXTRA_OCR_TEXT = "ocr_text"
        private const val CHANNEL_ID = "screen_capture"
        private const val NOTIFICATION_ID = 7302
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val processingFrame = AtomicBoolean(false)
    private var lastFrameAt = 0L
    private var singleScan = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }
        createNotificationChannel()
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Hicham AI Scanner")
            .setContentText("مراقبة الشاشة مفعّلة بإذن Android")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        singleScan = intent?.getBooleanExtra(EXTRA_SINGLE_SCAN, false) ?: false
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val resultData = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
            else intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        if (resultData == null) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, resultData)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopCapture()
                    stopSelf()
                }
            }, Handler(Looper.getMainLooper()))

            val metrics = resources.displayMetrics
            val width = metrics.widthPixels.coerceAtLeast(1)
            val height = metrics.heightPixels.coerceAtLeast(1)
            imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader?.setOnImageAvailableListener({ reader ->
                val now = System.currentTimeMillis()
                if (now - lastFrameAt < 1200L || !processingFrame.compareAndSet(false, true)) {
                    reader.acquireLatestImage()?.close()
                } else {
                    val mediaImage = reader.acquireLatestImage()
                    if (mediaImage == null) {
                        processingFrame.set(false)
                    } else {
                        lastFrameAt = now
                        try {
                            val input = InputImage.fromMediaImage(mediaImage, 0)
                            recognizer.process(input)
                                .addOnSuccessListener { result ->
                                    sendBroadcast(Intent(ACTION_OCR_RESULT).setPackage(packageName)
                                        .putExtra(EXTRA_OCR_TEXT, result.text))
                                }
                                .addOnFailureListener {
                                    sendBroadcast(Intent(ACTION_OCR_RESULT).setPackage(packageName)
                                        .putExtra(EXTRA_OCR_TEXT, "تعذر قراءة النص من الشاشة."))
                                }
                                .addOnCompleteListener {
                                    mediaImage.close()
                                    processingFrame.set(false)
                                    if (singleScan) {
                                        stopCapture()
                                        stopSelf()
                                    }
                                }
                        } catch (_: Exception) {
                            mediaImage.close()
                            processingFrame.set(false)
                        }
                    }
                }
            }, Handler(Looper.getMainLooper()))
            virtualDisplay = projection?.createVirtualDisplay(
                "HichamScreenCapture",
                width,
                height,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null,
                Handler(Looper.getMainLooper())
            )
        } catch (_: Exception) {
            stopCapture()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun stopCapture() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.setOnImageAvailableListener(null, null)
        imageReader?.close()
        imageReader = null
        projection?.stop()
        projection = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
        else @Suppress("DEPRECATION") stopForeground(true)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Screen monitoring", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }
}
