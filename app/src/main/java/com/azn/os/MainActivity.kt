
package com.azn.os

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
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

    private val speechLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val text = result.data
                    ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    ?.firstOrNull()

                if (!text.isNullOrBlank()) {
                    sendVoiceText(text)
                    handleVoiceCommand(text)
                } else {
                    sendResult("فرمانی دریافت نشد.")
                }
            } else {
                sendResult("تشخیص صدا لغو شد یا نتیجه‌ای دریافت نشد.")
            }
        }

    private val audioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                launchSpeechRecognition()
            } else {
                sendResult("برای استفاده از فرمان صوتی باید مجوز میکروفون را فعال کنید.")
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

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("fa", "IR"))
            ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED

            if (!ttsReady) {
                tts?.setLanguage(Locale.getDefault())
            }
        }
    }

    inner class AZNNative {

        @JavascriptInterface
        fun startVoice() {
            runOnUiThread {
                if (ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    launchSpeechRecognition()
                } else {
                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }

        @JavascriptInterface
        fun stopVoice() {
            runOnUiThread {
                try {
                    if (::webView.isInitialized) {
                        sendResult("شنیدن فرمان متوقف شد.")
                    }
                } catch (_: Exception) {
                }
            }
        }

        @JavascriptInterface
        fun speakText(message: String) {
            runOnUiThread { speak(message) }
        }

        @JavascriptInterface
        fun openCamera() {
            runOnUiThread { cameraLauncher.launch(null) }
        }

        @JavascriptInterface
        fun openGallery() {
            runOnUiThread { galleryLauncher.launch("image/*") }
        }

        @JavascriptInterface
        fun openFiles() {
            runOnUiThread { fileLauncher.launch(arrayOf("*/*")) }
        }

        @JavascriptInterface
        fun openMusic() {
            runOnUiThread { musicLauncher.launch(arrayOf("audio/*")) }
        }

        @JavascriptInterface
        fun playMusic() {
            runOnUiThread {
                try {
                    mediaPlayer?.start()
                        ?: sendResult("ابتدا یک فایل صوتی انتخاب کنید.")
                } catch (e: Exception) {
                    sendResult("خطا در پخش موسیقی: ${e.message}")
                }
            }
        }

        @JavascriptInterface
        fun pauseMusic() {
            runOnUiThread {
                try {
                    if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause()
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
                val manager = getSystemService(BATTERY_SERVICE) as BatteryManager
                val level = manager.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_CAPACITY
                )
                val status = if (level in 0..100)
                    "سطح شارژ: $level درصد"
                else "اطلاعات باتری در دسترس نیست."

                sendBattery(status)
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
                        "حافظه داخلی\nکل: ${formatBytes(total)}\n" +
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
                try {
                    startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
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
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }

        @JavascriptInterface
        fun openBrowser() {
            runOnUiThread {
                startActivity(
                    Intent(this@MainActivity, BrowserActivity::class.java)
                )
            }
        }

        @JavascriptInterface
        fun openMessages() {
            runOnUiThread {
                openSystemApp(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_APP_MESSAGING)
                )
            }
        }

        @JavascriptInterface
        fun openCalls() {
            runOnUiThread {
                openSystemApp(Intent(Intent.ACTION_DIAL))
            }
        }
    }

    private fun launchSpeechRecognition() {
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                sendResult("سرویس تشخیص گفتار در این گوشی در دسترس نیست.")
                return
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "فرمان خود را بگویید")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }

            speechLauncher.launch(intent)
        } catch (e: Exception) {
            sendResult("اجرای تشخیص صدا ممکن نیست: ${e.message}")
        }
    }

    private fun handleVoiceCommand(raw: String) {
        val command = raw.lowercase(Locale("fa", "IR"))
            .replace("‌", " ")
            .trim()

        when {
            command.contains("دوربین") -> {
                speak("دوربین را باز می‌کنم")
                cameraLauncher.launch(null)
            }

            command.contains("گالری") || command.contains("عکس‌ها") -> {
                speak("گالری را باز می‌کنم")
                galleryLauncher.launch("image/*")
            }

            command.contains("مرورگر") || command.contains("اینترنت") -> {
                speak("مرورگر را باز می‌کنم")
                startActivity(Intent(this, BrowserActivity::class.java))
            }

            command.contains("تنظیمات") -> {
                speak("تنظیمات را باز می‌کنم")
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }

            command.contains("پیام") -> {
                speak("برنامه پیام‌ها را باز می‌کنم")
                openSystemApp(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_APP_MESSAGING)
                )
            }

            command.contains("تماس") || command.contains("شماره گیر") -> {
                speak("شماره‌گیر را باز می‌کنم")
                openSystemApp(Intent(Intent.ACTION_DIAL))
            }

            command.contains("باتری") -> {
                val manager = getSystemService(BATTERY_SERVICE) as BatteryManager
                val level = manager.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_CAPACITY
                )
                speak("میزان شارژ باتری $level درصد است")
            }

            command.contains("حافظه") -> {
                val stat = StatFs(Environment.getDataDirectory().path)
                speak("فضای آزاد حافظه ${formatBytes(stat.availableBytes)} است")
            }

            command.contains("اطلاعات دستگاه") -> {
                speak("مدل دستگاه ${Build.MODEL} و نسخه اندروید ${Build.VERSION.RELEASE} است")
            }

            command.contains("موسیقی") || command.contains("آهنگ") -> {
                speak("بخش موسیقی را باز می‌کنم")
                musicLauncher.launch(arrayOf("audio/*"))
            }

            command.contains("امنیت") -> {
                speak("تنظیمات امنیتی را باز می‌کنم")
                try {
                    startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                } catch (_: Exception) {
                    sendResult("تنظیمات امنیتی در دسترس نیست.")
                }
            }

            command.contains("خاموش") || command.contains("حذف") ||
            command.contains("ارسال کن") || command.contains("جواب بده") ||
            command.contains("رد کن") -> {
                speak("این فرمان نیازمند تأیید و دسترسی ویژه است و فعلاً اجرا نمی‌شود.")
            }

            else -> {
                speak("این فرمان هنوز در فهرست فرمان‌های من نیست.")
                sendResult("فرمان شناخته نشد: $raw")
            }
        }
    }

    private fun speak(message: String) {
        if (ttsReady) {
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "AZN_VOICE")
        }
        sendResult(message)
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
            val values = android.content.ContentValues().apply {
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
            startActivity(Intent.createChooser(intent, "باز کردن فایل"))
            sendResult("فایل انتخاب‌شده: $name")
        } catch (e: Exception) {
            sendResult("فایل انتخاب شد، اما برنامه‌ای برای بازکردن آن پیدا نشد.")
        }
    }

    private fun queryFileName(uri: Uri): String {
        var name = uri.lastPathSegment ?: "فایل انتخاب‌شده"
        try {
            contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(
                        android.provider.OpenableColumns.DISPLAY_NAME
                    )
                    if (index >= 0) name =
                        cursor.getString(index) ?: name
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
                    sendResult("موسیقی در حال پخش است: ${queryFileName(uri)}")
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
        return if (gb >= 1)
            String.format(Locale.US, "%.2f GB", gb)
        else String.format(Locale.US, "%.1f MB", mb)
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
        try {
            mediaPlayer?.release()
            mediaPlayer = null
            tts?.stop()
            tts?.shutdown()
            tts = null
            webView.removeJavascriptInterface("AZNNative")
            webView.destroy()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
