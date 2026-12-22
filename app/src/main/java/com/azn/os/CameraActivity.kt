
package com.azn.os

import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat

class CameraActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var status: TextView

    private var imageCapture: ImageCapture? = null
    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())

    private var listening = false
    private var cameraReady = false
    private var capturePending = false

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else status.text = "مجوز دوربین داده نشد."
        }

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startVoiceCapture()
            else status.text = "برای فرمان صوتی، مجوز میکروفون لازم است."
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        buildScreen()
        capturePending = intent.getBooleanExtra("auto_capture", false)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED) {
            startVoiceCapture()
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(7, 20, 38))
        }

        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }

        status = TextView(this).apply {
            text = "در حال آماده‌سازی دوربین..."
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(12, 12, 12, 12)
        }

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(16, 8, 16, 22)
        }

        val shutter = Button(this).apply {
            text = "● ثبت عکس"
            textSize = 18f
            setOnClickListener { takePhoto() }
        }

        val close = Button(this).apply {
            text = "بازگشت به AZN"
            setOnClickListener { finish() }
        }

        controls.addView(status)
        controls.addView(shutter, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        controls.addView(close, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        root.addView(previewView)
        root.addView(controls)
        setContentView(root)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)

        future.addListener({
            try {
                val provider = future.get()

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()

                provider.unbindAll()

                provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture
                )

                cameraReady = true
                status.text =
                    "دوربین آماده است. بگویید عکس بگیر یا دکمه ثبت عکس را لمس کنید."

                if (capturePending) {
                    capturePending = false
                    handler.postDelayed({ takePhoto() }, 900)
                }

            } catch (e: Exception) {
                status.text = "راه‌اندازی دوربین ناموفق بود: ${e.message}"
            }

        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        val capture = imageCapture

        if (!cameraReady || capture == null) {
            status.text = "دوربین هنوز آماده نیست."
            return
        }

        status.text = "در حال ثبت و ذخیره عکس..."

        val name = "AZN_${System.currentTimeMillis()}.jpg"

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AZN")
            }
        }

        val output = ImageCapture.OutputFileOptions.Builder(
            contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ).build()

        capture.takePicture(
            output,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {

                override fun onImageSaved(
                    result: ImageCapture.OutputFileResults
                ) {
                    status.text =
                        "عکس با موفقیت در پوشه Pictures/AZN ذخیره شد."
                }

                override fun onError(exception: ImageCaptureException) {
                    status.text =
                        "ذخیره عکس ناموفق بود: ${exception.message}"
                }
            }
        )
    }

    private fun startVoiceCapture() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text =
                "تشخیص گفتار در دسترس نیست؛ از دکمه ثبت عکس استفاده کنید."
            return
        }

        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)

            recognizer?.setRecognitionListener(
                object : RecognitionListener {

                    override fun onReadyForSpeech(params: Bundle?) {
                        listening = true
                    }

                    override fun onBeginningOfSpeech() {
                        status.text = "صدای شما دریافت شد..."
                    }

                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        listening = false
                    }

                    override fun onError(error: Int) {
                        listening = false
                        scheduleListen(1200)
                    }

                    override fun onResults(results: Bundle?) {
                        listening = false

                        val spoken = results?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )?.firstOrNull().orEmpty()

                        val normalized = spoken
                            .replace("‌", " ")
                            .replace("ي", "ی")
                            .replace("ك", "ک")

                        if (
                            normalized.contains("عکس بگیر") ||
                            normalized.contains("شاتر") ||
                            normalized.contains("ثبت عکس")
                        ) {
                            takePhoto()
                        } else if (normalized.isNotBlank()) {
                            status.text = "فرمان دوربین: $spoken"
                        }

                        scheduleListen(1000)
                    }

                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                }
            )

            scheduleListen(500)

        } catch (_: Exception) {
            status.text = "فعال‌سازی فرمان صوتی دوربین ممکن نشد."
        }
    }

    private fun scheduleListen(delay: Long) {
        handler.removeCallbacksAndMessages(null)

        handler.postDelayed({

            if (
                !isFinishing &&
                !listening &&
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                try {
                    val intent = Intent(
                        RecognizerIntent.ACTION_RECOGNIZE_SPEECH
                    ).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                        )
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR")
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    }

                    recognizer?.startListening(intent)

                } catch (_: Exception) {
                    listening = false
                    scheduleListen(1500)
                }
            }

        }, delay)
    }

    override fun onPause() {
        handler.removeCallbacksAndMessages(null)
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
        listening = false
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)

        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }

        recognizer = null
        super.onDestroy()
    }
}
