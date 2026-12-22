package com.azn.os

import android.Manifest
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var webView: WebView

    private var mediaPlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var speechRecognizer: SpeechRecognizer? = null
    private var voiceActive = false
    private var isListening = false
    private var activityVisible = false

    private val voiceHandler = Handler(Looper.getMainLooper())

    private val restartVoice = Runnable {
        if (voiceActive && activityVisible && !isListening) {
            startListeningNow()
        }
    }

    private val audioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                voiceActive = true
                startListeningNow()
            } else {
                voiceActive = false
                sendResult("برای استفاده از دستیار صوتی باید مجوز میکروفون را فعال کنید.")
            }
        }

    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) showImage(uri)
        }

    private val cameraLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
            if (bitmap != null) {
                showBitmap(bitmap)
                saveImage(bitmap)
            } else {
                sendResult("ثبت تصویر انجام نشد.")
            }
        }

    private val fileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) showFile(uri)
        }

    private val musicLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) playSelectedMusic(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(this, this)

        webView = WebView(this)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = true
        webView.settings.allowContentAccess = true
        webView.settings.javaScriptCanOpenWindowsAutomatically = false
        webView.settings.setSupportMultipleWindows(false)

        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                url: String
            ): Boolean {
                return !url.startsWith("file:///android_asset/")
            }
        }

        webView.addJavascriptInterface(AZNNative(), "AZNNative")

        setContentView(webView)
        webView.loadUrl("file:///android_asset/www/index.html")
    }

    override fun onResume() {
        super.onResume()
        activityVisible = true

        if (voiceActive) {
            scheduleVoiceRestart(1000)
        }
    }

    override fun onPause() {
        activityVisible = false
        voiceHandler.removeCallbacks(restartVoice)
        cancelListening()
        super.onPause()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("fa", "IR"))

            ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED

            if (!ttsReady) {
                tts?.setLanguage(Locale.getDefault())
            }

            tts?.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {

                    override fun onStart(utteranceId: String?) {
                    }

                    override fun onDone(utteranceId: String?) {
                        runOnUiThread {
                            if (voiceActive && activityVisible) {
                                scheduleVoiceRestart(700)
                            }
                        }
                    }

                    override fun onError(utteranceId: String?) {
                        runOnUiThread {
                            if (voiceActive && activityVisible) {
                                scheduleVoiceRestart(1000)
                            }
                        }
                    }
                }
            )
        }
    }

    inner class AZNNative {

        @JavascriptInterface
        fun startVoice() {
            runOnUiThread {
                voiceActive = true

                if (ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    initializeSpeechRecognizer()
                    startListeningNow()
                } else {
                    audioPermissionLauncher.launch(
                        Manifest.permission.RECORD_AUDIO
                    )
                }
            }
        }

        @JavascriptInterface
        fun stopVoice() {
            runOnUiThread {
                voiceActive = false
                voiceHandler.removeCallbacksAndMessages(null)
                cancelListening()
                tts?.stop()
                sendResult("دستیار صوتی متوقف شد.")
            }
        }

        @JavascriptInterface
        fun speakText(message: String) {
            runOnUiThread {
                speak(message)
            }
        }

        @JavascriptInterface
        fun openCamera() {
            runOnUiThread {
                cancelListening()
                cameraLauncher.launch(null)
            }
        }

        @JavascriptInterface
        fun openGallery() {
            runOnUiThread {
                cancelListening()
                galleryLauncher.launch("image/*")
            }
        }

        @JavascriptInterface
        fun openFiles() {
            runOnUiThread {
                cancelListening()
                fileLauncher.launch(arrayOf("*/*"))
            }
        }

        @JavascriptInterface
        fun openMusic() {
            runOnUiThread {
                cancelListening()
                musicLauncher.launch(arrayOf("audio/*"))
            }
        }

        @JavascriptInterface
        fun playMusic() {
            runOnUiThread {
                try {
                    if (mediaPlayer != null) {
                        mediaPlayer?.start()
                    } else {
                        sendResult("ابتدا یک فایل صوتی انتخاب کنید.")
                    }
                } catch (e: Exception) {
                    sendResult("خطا در پخش موسیقی: ${e.message}")
                }
            }
        }

        @JavascriptInterface
        fun pauseMusic() {
            runOnUiThread {
                try {
                    if (mediaPlayer?.isPlaying == true) {
                        mediaPlayer?.pause()
                    }
                } catch (_: Exception) {
                    sendResult("توقف موقت موسیقی انجام نشد.")
                }
            }
        }

        @JavascriptInterface
        fun stopMusic() {
            runOnUiThread {
                try {
                    mediaPlayer?.stop()
                    mediaPlayer?.release()
                    mediaPlayer = null
                    sendResult("پخش موسیقی متوقف شد.")
                } catch (_: Exception) {
                    mediaPlayer?.release()
                    mediaPlayer = null
                }
            }
        }

        @JavascriptInterface
        fun showBattery() {
            runOnUiThread {
                val manager =
                    getSystemService(BATTERY_SERVICE) as BatteryManager

                val level = manager.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_CAPACITY
                )

                val result = if (level in 0..100) {
                    "سطح شارژ باتری: $level درصد"
                } else {
                    "اطلاعات باتری در دسترس نیست."
                }

                sendBattery(result)
            }
        }

        @JavascriptInterface
        fun showStorage() {
            runOnUiThread {
                try {
                    val stat = StatFs(Environment.getDataDirectory().path)
                    val total = stat.totalBytes
                    val available = stat.availableBytes

                    sendResult(
                        "حافظه داخلی\n" +
                                "کل: ${formatBytes(total)}\n" +
                                "استفاده‌شده: ${formatBytes(total - available)}\n" +
                                "آزاد: ${formatBytes(available)}"
                    )
                } catch (e: Exception) {
                    sendResult("خطا در خواندن حافظه: ${e.message}")
                }
            }
        }

        @JavascriptInterface
        fun showSecurity() {
            runOnUiThread {
                cancelListening()
                try {
                    startActivity(
                        Intent(Settings.ACTION_SECURITY_SETTINGS)
                    )
                } catch (_: Exception) {
                    sendResult("تنظیمات امنیتی در دسترس نیست.")
                }
            }
        }

        @JavascriptInterface
        fun deviceInfo() {
            runOnUiThread {
                sendResult(
                    "سازنده: ${Build.MANUFACTURER}\n" +
                            "مدل: ${Build.MODEL}\n" +
                            "دستگاه: ${Build.DEVICE}\n" +
                            "نسخه اندروید: ${Build.VERSION.RELEASE}\n" +
                            "سطح API: ${Build.VERSION.SDK_INT}\n" +
                            "نام برنامه: AZN OS"
                )
            }
        }

        @JavascriptInterface
        fun openAndroidSettings() {
            runOnUiThread {
                cancelListening()
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }

        @JavascriptInterface
        fun openBrowser() {
            runOnUiThread {
                cancelListening()
                startActivity(
                    Intent(this@MainActivity, BrowserActivity::class.java)
                )
            }
        }

        @JavascriptInterface
        fun openMessages() {
            runOnUiThread {
                cancelListening()
                openSystemApp(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_APP_MESSAGING)
                )
            }
        }

        @JavascriptInterface
        fun openCalls() {
            runOnUiThread {
                cancelListening()
                openSystemApp(Intent(Intent.ACTION_DIAL))
            }
        }
    }

    private fun initializeSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            sendResult("سرویس تشخیص گفتار در این گوشی در دسترس نیست.")
            voiceActive = false
            return
        }

        if (speechRecognizer != null) return

        try {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)

            speechRecognizer?.setRecognitionListener(
                object : RecognitionListener {

                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                        sendVoiceStatus("در حال گوش‌دادن؛ فرمان خود را بگویید.")
                    }

                    override fun onBeginningOfSpeech() {
                        sendVoiceStatus("صدای شما دریافت شد.")
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {
                    }

                    override fun onEndOfSpeech() {
                        isListening = false
                        sendVoiceStatus("در حال پردازش فرمان...")
                    }

                    override fun onError(error: Int) {
                        isListening = false

                        if (!voiceActive) return

                        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                            voiceActive = false
                            sendResult("مجوز میکروفون کافی نیست.")
                            return
                        }

                        if (activityVisible) {
                            sendVoiceStatus("دوباره گوش می‌کنم...")
                            scheduleVoiceRestart(1200)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        isListening = false

                        if (!voiceActive) return

                        val matches = results?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )

                        val text = matches?.firstOrNull()

                        if (!text.isNullOrBlank()) {
                            sendVoiceText(text)
                            handleVoiceCommand(text)
                        } else {
                            scheduleVoiceRestart(700)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {
                    }
                }
            )
        } catch (e: Exception) {
            voiceActive = false
            sendResult("خطا در آماده‌سازی میکروفون: ${e.message}")
        }
    }

    private fun startListeningNow() {
        if (!voiceActive || !activityVisible || isListening) return

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            voiceActive = false
            sendResult("مجوز میکروفون فعال نیست.")
            return
        }

        initializeSpeechRecognizer()

        if (speechRecognizer == null) return

        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(
                    RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                    false
                )
            }

            speechRecognizer?.startListening(intent)
            isListening = true

        } catch (e: Exception) {
            isListening = false
            sendResult("شروع تشخیص گفتار ممکن نیست: ${e.message}")
            scheduleVoiceRestart(1500)
        }
    }

    private fun cancelListening() {
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {
        }
        isListening = false
    }

    private fun scheduleVoiceRestart(delay: Long) {
        voiceHandler.removeCallbacks(restartVoice)

        if (voiceActive && activityVisible) {
            voiceHandler.postDelayed(restartVoice, delay)
        }
    }

    private fun handleVoiceCommand(raw: String) {
        val command = raw.lowercase(Locale("fa", "IR"))
            .replace("‌", " ")
            .replace("ي", "ی")
            .replace("ك", "ک")
            .trim()

        when {

            command.contains("توقف") ||
                    command.contains("خروج از دستیار") ||
                    command.contains("دیگه گوش نکن") -> {

                voiceActive = false
                voiceHandler.removeCallbacksAndMessages(null)
                cancelListening()
                speak("دستیار صوتی متوقف شد.")
            }

            command.contains("سلام") -> {
                speak("سلام، من AZN هستم. چه کاری انجام دهم؟")
            }

            command.contains("خداحافظ") -> {
                voiceActive = false
                voiceHandler.removeCallbacksAndMessages(null)
                cancelListening()
                speak("خداحافظ. هر وقت نیاز داشتی صدایم کن.")
            }

            command.contains("دوربین") -> {
                speak("دوربین را باز می‌کنم.")
                cancelListening()
                cameraLauncher.launch(null)
            }

            command.contains("گالری") ||
                    command.contains("عکس‌ها") -> {

                speak("گالری را باز می‌کنم.")
                cancelListening()
                galleryLauncher.launch("image/*")
            }

            command.contains("مرورگر") ||
                    command.contains("اینترنت") -> {

                speak("مرورگر را باز می‌کنم.")
                cancelListening()
                startActivity(
                    Intent(this, BrowserActivity::class.java)
                )
            }

            command.contains("تنظیمات") -> {
                speak("تنظیمات را باز می‌کنم.")
                cancelListening()
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }

            command.contains("پیام") -> {
                speak("برنامه پیام‌ها را باز می‌کنم.")
                cancelListening()
                openSystemApp(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_APP_MESSAGING)
                )
            }

            command.contains("تماس") ||
                    command.contains("شماره گیر") ||
                    command.contains("شماره‌گیر") -> {

                speak("شماره‌گیر را باز می‌کنم.")
                cancelListening()
                openSystemApp(Intent(Intent.ACTION_DIAL))
            }

            command.contains("باتری") -> {
                val manager =
                    getSystemService(BATTERY_SERVICE) as BatteryManager

                val level = manager.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_CAPACITY
                )

                speak("میزان شارژ باتری $level درصد است.")
            }

            command.contains("حافظه") -> {
                try {
                    val stat = StatFs(Environment.getDataDirectory().path)
                    speak(
                        "فضای آزاد حافظه " +
                                formatBytes(stat.availableBytes) +
                                " است."
                    )
                } catch (_: Exception) {
                    speak("خواندن اطلاعات حافظه ممکن نشد.")
                }
            }

            command.contains("اطلاعات دستگاه") ||
                    command.contains("مدل گوشی") -> {

                speak(
                    "مدل دستگاه ${Build.MODEL} و نسخه اندروید " +
                            "${Build.VERSION.RELEASE} است."
                )
            }

            command.contains("موسیقی") ||
                    command.contains("آهنگ") -> {

                speak("بخش موسیقی را باز می‌کنم.")
                cancelListening()
                musicLauncher.launch(arrayOf("audio/*"))
            }

            command.contains("امنیت") -> {
                speak("تنظیمات امنیتی را باز می‌کنم.")
                cancelListening()

                try {
                    startActivity(
                        Intent(Settings.ACTION_SECURITY_SETTINGS)
                    )
                } catch (_: Exception) {
                    sendResult("تنظیمات امنیتی در دسترس نیست.")
                }
            }

            command.contains("پخش کن") -> {
                try {
                    if (mediaPlayer != null) {
                        mediaPlayer?.start()
                        speak("موسیقی پخش می‌شود.")
                    } else {
                        speak("ابتدا یک فایل موسیقی انتخاب کنید.")
                    }
                } catch (_: Exception) {
                    speak("پخش موسیقی ممکن نشد.")
                }
            }

            command.contains("مکث") -> {
                try {
                    mediaPlayer?.pause()
                    speak("موسیقی متوقف شد.")
                } catch (_: Exception) {
                    speak("امکان مکث وجود ندارد.")
                }
            }

            command.contains("ارسال کن") ||
                    command.contains("جواب بده") ||
                    command.contains("رد کن") ||
                    command.contains("حذف کن") ||
                    command.contains("خاموش کن") -> {

                speak(
                    "این فرمان نیازمند تأیید و دسترسی ویژه است. " +
                            "فعلاً اجرا نمی‌شود."
                )
            }

            else -> {
                speak("این فرمان را هنوز نمی‌شناسم.")
                sendResult("فرمان شناخته نشد: $raw")
            }
        }
    }

    private fun speak(message: String) {
        sendResult(message)

        if (ttsReady) {
            tts?.speak(
                message,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "AZN_${System.currentTimeMillis()}"
            )
        } else if (voiceActive && activityVisible) {
            scheduleVoiceRestart(1200)
        }
    }

    private fun sendVoiceText(text: String) {
        val safe = org.json.JSONObject.quote(text)

        runOnUiThread {
            webView.evaluateJavascript(
                "window.AZNResult && window.AZNResult.voiceText($safe);",
                null
            )
        }
    }

    private fun sendVoiceStatus(message: String) {
        val safe = org.json.JSONObject.quote(message)

        runOnUiThread {
            if (::webView.isInitialized) {
                webView.evaluateJavascript(
                    "window.AZNResult && window.AZNResult.show($safe);",
                    null
                )
            }
        }
    }

    private fun openSystemApp(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            sendResult("برنامه موردنظر روی دستگاه در دسترس نیست.")
        }
    }

    private fun showImage(uri: Uri) {
        runOnUiThread {
            val image = ImageView(this)
            image.setImageURI(uri)
            image.adjustViewBounds = true
            image.scaleType = ImageView.ScaleType.FIT_CENTER

            AlertDialog.Builder(this)
                .setTitle("تصویر انتخاب‌شده")
                .setView(image)
                .setPositiveButton("بستن", null)
                .show()

            val safe = org.json.JSONObject.quote(uri.toString())

            webView.evaluateJavascript(
                "window.AZNResult && window.AZNResult.image($safe);",
                null
            )
        }
    }

    private fun showBitmap(bitmap: Bitmap) {
        runOnUiThread {
            val image = ImageView(this)
            image.setImageBitmap(bitmap)
            image.adjustViewBounds = true

            AlertDialog.Builder(this)
                .setTitle("تصویر ثبت‌شده")
                .setView(image)
                .setPositiveButton("بستن", null)
                .show()
        }
    }

    private fun saveImage(bitmap: Bitmap) {
        try {
            val values = ContentValues().apply {
                put(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    "AZN_${System.currentTimeMillis()}.jpg"
                )
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/AZN"
                    )
                }
            }

            val uri = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            )

            if (uri != null) {
                contentResolver.openOutputStream(uri)?.use {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)
                }

                sendResult("تصویر در پوشه تصاویر AZN ذخیره شد.")
            } else {
                sendResult("ذخیره تصویر انجام نشد.")
            }

        } catch (e: Exception) {
            sendResult("خطا در ذخیره تصویر: ${e.message}")
        }
    }

    private fun showFile(uri: Uri) {
        try {
            val name = queryFileName(uri)
            val mime = contentResolver.getType(uri) ?: "*/*"

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            startActivity(
                Intent.createChooser(intent, "باز کردن فایل")
            )

            sendResult("فایل انتخاب‌شده: $name")

        } catch (_: Exception) {
            sendResult(
                "فایل انتخاب شد، اما برنامه‌ای برای بازکردن آن پیدا نشد."
            )
        }
    }

    private fun queryFileName(uri: Uri): String {
        var name = uri.lastPathSegment ?: "فایل انتخاب‌شده"

        try {
            contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->

                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(
                        android.provider.OpenableColumns.DISPLAY_NAME
                    )

                    if (index >= 0) {
                        name = cursor.getString(index) ?: name
                    }
                }
            }
        } catch (_: Exception) {
        }

        return name
    }

    private fun playSelectedMusic(uri: Uri) {
        try {
            mediaPlayer?.release()

            mediaPlayer = MediaPlayer().apply {
                setDataSource(this@MainActivity, uri)

                setOnPreparedListener {
                    it.start()
                    sendResult(
                        "موسیقی در حال پخش است: ${queryFileName(uri)}"
                    )
                }

                setOnErrorListener { _, _, _ ->
                    sendResult("پخش این فایل صوتی امکان‌پذیر نیست.")
                    true
                }

                prepareAsync()
            }

        } catch (e: Exception) {
            sendResult("خطا در آماده‌سازی موسیقی: ${e.message}")
        }
    }

    private fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        val gb = mb / 1024.0

        return if (gb >= 1) {
            String.format(Locale.US, "%.2f GB", gb)
        } else {
            String.format(Locale.US, "%.1f MB", mb)
        }
    }

    private fun sendResult(message: String) {
        val safe = org.json.JSONObject.quote(message)

        runOnUiThread {
            if (::webView.isInitialized) {
                webView.evaluateJavascript(
                    "window.AZNResult && window.AZNResult.show($safe);",
                    null
                )
            }
        }
    }

    private fun sendBattery(message: String) {
        val safe = org.json.JSONObject.quote(message)

        runOnUiThread {
            if (::webView.isInitialized) {
                webView.evaluateJavascript(
                    "window.AZNResult && window.AZNResult.battery($safe);",
                    null
                )
            }
        }
    }

    override fun onDestroy() {
        voiceActive = false
        voiceHandler.removeCallbacksAndMessages(null)

        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            speechRecognizer = null

            mediaPlayer?.release()
            mediaPlayer = null

            tts?.stop()
            tts?.shutdown()
            tts = null

            if (::webView.isInitialized) {
                webView.removeJavascriptInterface("AZNNative")
                webView.destroy()
            }
        } catch (_: Exception) {
        }

        super.onDestroy()
    }
}
