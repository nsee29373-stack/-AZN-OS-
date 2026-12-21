
package com.azn.os

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.view.Gravity
import android.view.ViewGroup
import android.graphics.Color
import android.media.MediaPlayer
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var mediaPlayer: MediaPlayer? = null

    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                showImage(uri)
            }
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
            if (uri != null) {
                showFile(uri)
            }
        }

    private val musicLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                playSelectedMusic(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
                if (url.startsWith("file:///android_asset/")) {
                    return false
                }

                if (url.startsWith("https://") || url.startsWith("http://")) {
                    return true
                }

                return false
            }
        }

        webView.addJavascriptInterface(AZNNative(), "AZNNative")

        setContentView(webView)
        webView.loadUrl("file:///android_asset/www/index.html")
    }

    inner class AZNNative {

        @JavascriptInterface
        fun openCamera() {
            runOnUiThread {
                cameraLauncher.launch(null)
            }
        }

        @JavascriptInterface
        fun openGallery() {
            runOnUiThread {
                galleryLauncher.launch("image/*")
            }
        }

        @JavascriptInterface
        fun openFiles() {
            runOnUiThread {
                fileLauncher.launch(arrayOf("*/*"))
            }
        }

        @JavascriptInterface
        fun openMusic() {
            runOnUiThread {
                musicLauncher.launch(arrayOf("audio/*"))
            }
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
                    if (mediaPlayer?.isPlaying == true) {
                        mediaPlayer?.pause()
                    }
                } catch (e: Exception) {
                    sendResult("خطا در توقف موقت موسیقی.")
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
                } catch (e: Exception) {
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

                val status = if (level in 0..100) {
                    "سطح شارژ: $level درصد"
                } else {
                    "اطلاعات باتری در دسترس نیست."
                }

                val charging = if (
                    manager.getIntProperty(
                        BatteryManager.BATTERY_PROPERTY_STATUS
                    ) == BatteryManager.BATTERY_STATUS_CHARGING
                ) "در حال شارژ" else "در حال استفاده"

                sendBattery("$status | $charging")
            }
        }

        @JavascriptInterface
        fun showStorage() {
            runOnUiThread {
                try {
                    val path = Environment.getDataDirectory()
                    val stat = StatFs(path.path)

                    val total = stat.totalBytes
                    val available = stat.availableBytes
                    val used = total - available

                    val message = """
                        حافظه داخلی
                        کل: ${formatBytes(total)}
                        استفاده‌شده: ${formatBytes(used)}
                        آزاد: ${formatBytes(available)}
                    """.trimIndent()

                    sendResult(message)
                } catch (e: Exception) {
                    sendResult("خطا در خواندن حافظه: ${e.message}")
                }
            }
        }

        @JavascriptInterface
        fun showSecurity() {
            runOnUiThread {
                try {
                    startActivity(
                        Intent(Settings.ACTION_SECURITY_SETTINGS)
                    )
                } catch (e: Exception) {
                    sendResult("تنظیمات امنیتی در دسترس نیست.")
                }
            }
        }

        @JavascriptInterface
        fun deviceInfo() {
            runOnUiThread {
                val message = """
                    سازنده: ${Build.MANUFACTURER}
                    مدل: ${Build.MODEL}
                    دستگاه: ${Build.DEVICE}
                    نسخه اندروید: ${Build.VERSION.RELEASE}
                    سطح API: ${Build.VERSION.SDK_INT}
                    نام برنامه: AZN OS
                """.trimIndent()

                sendResult(message)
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
                openSystemApp(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING))
            }
        }

        @JavascriptInterface
        fun openCalls() {
            runOnUiThread {
                openSystemApp(Intent(Intent.ACTION_DIAL))
            }
        }
    }

    private fun openSystemApp(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            sendResult("برنامه موردنظر روی دستگاه در دسترس نیست.")
        }
    }

    private fun showImage(uri: Uri) {
        runOnUiThread {
            val image = ImageView(this)
            image.setImageURI(uri)
            image.adjustViewBounds = true
            image.scaleType = ImageView.ScaleType.FIT_CENTER

            val layout = LinearLayout(this)
            layout.orientation = LinearLayout.VERTICAL
            layout.setPadding(24, 24, 24, 24)
            layout.addView(
                image,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    650
                )
            )

            AlertDialog.Builder(this)
                .setTitle("تصویر انتخاب‌شده")
                .setView(layout)
                .setPositiveButton("بستن", null)
                .show()

            sendImage(uri.toString())
        }
    }

    private fun showBitmap(bitmap: Bitmap) {
        runOnUiThread {
            val image = ImageView(this)
            image.setImageBitmap(bitmap)
            image.adjustViewBounds = true
            image.scaleType = ImageView.ScaleType.FIT_CENTER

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
                contentResolver.openOutputStream(uri)?.use { output ->
                    bitmap.compress(
                        Bitmap.CompressFormat.JPEG,
                        95,
                        output
                    )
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
            sendFile(name)

            val mime = contentResolver.getType(uri) ?: "*/*"

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            runOnUiThread {
                try {
                    startActivity(
                        Intent.createChooser(intent, "باز کردن فایل")
                    )
                } catch (e: Exception) {
                    sendResult("فایل انتخاب شد: $name")
                }
            }
        } catch (e: Exception) {
            sendResult("خطا در باز کردن فایل: ${e.message}")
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
                    sendMusic(queryFileName(uri))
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
        val safe = JSONObjectQuote(message)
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
        val safe = JSONObjectQuote(message)
        runOnUiThread {
            if (::webView.isInitialized) {
                webView.evaluateJavascript(
                    "window.AZNResult && window.AZNResult.battery($safe);",
                    null
                )
            }
        }
    }

    private fun sendImage(uri: String) {
        val safe = JSONObjectQuote(uri)
        runOnUiThread {
            webView.evaluateJavascript(
                "window.AZNResult && window.AZNResult.image($safe);",
                null
            )
        }
    }

    private fun sendMusic(name: String) {
        val safe = JSONObjectQuote(name)
        runOnUiThread {
            webView.evaluateJavascript(
                "window.AZNResult && window.AZNResult.music($safe);",
                null
            )
        }
    }

    private fun sendFile(name: String) {
        val safe = JSONObjectQuote(name)
        runOnUiThread {
            webView.evaluateJavascript(
                "window.AZNResult && window.AZNResult.file($safe);",
                null
            )
        }
    }

    private fun JSONObjectQuote(value: String): String {
        return org.json.JSONObject.quote(value)
    }

    override fun onDestroy() {
        try {
            mediaPlayer?.release()
            mediaPlayer = null
            webView.removeJavascriptInterface("AZNNative")
            webView.destroy()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
