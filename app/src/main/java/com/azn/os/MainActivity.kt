package com.azn.os

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.PhoneNumberUtils
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var webView: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this)

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = true
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = WebViewClient()

        webView.addJavascriptInterface(AZNNative(this), "AZNNative")

        setContentView(webView)
        webView.loadUrl("file:///android_asset/www/index.html")
    }

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    class AZNNative(private val activity: Activity) {

        private fun toast(message: String) {
            activity.runOnUiThread {
                Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
            }
        }

        private fun launch(intent: Intent, message: String) {
            try {
                if (intent.resolveActivity(activity.packageManager) != null) {
                    activity.startActivity(intent)
                } else {
                    toast(message)
                }
            } catch (e: Exception) {
                toast("امکان اجرای این قابلیت وجود ندارد")
            }
        }

        @JavascriptInterface
        fun openBrowser(url: String) {
            val address = if (
                url.startsWith("https://") || url.startsWith("http://")
            ) url else "https://www.google.com/search?q=" +
                Uri.encode(url)

            activity.runOnUiThread {
                val intent = Intent(activity, BrowserActivity::class.java)
                intent.putExtra("url", address)
                activity.startActivity(intent)
            }
        }

        @JavascriptInterface
        fun openDialer() {
            launch(
                Intent(Intent.ACTION_DIAL),
                "برنامه تماس در دسترس نیست"
            )
        }

        @JavascriptInterface
        fun openContacts() {
            launch(
                Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI),
                "مخاطبین در دسترس نیست"
            )
        }

        @JavascriptInterface
        fun openFiles() {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            launch(intent, "مدیریت فایل در دسترس نیست")
        }

        @JavascriptInterface
        fun openGallery() {
            launch(
                Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
                "گالری در دسترس نیست"
            )
        }

        @JavascriptInterface
        fun openCamera() {
            launch(
                Intent(MediaStore.ACTION_IMAGE_CAPTURE),
                "دوربین در دسترس نیست"
            )
        }

        @JavascriptInterface
        fun composeSms() {
            launch(
                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                "برنامه پیامک در دسترس نیست"
            )
        }

        @JavascriptInterface
        fun openCalendar() {
            launch(
                Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI),
                "تقویم در دسترس نیست"
            )
        }

        @JavascriptInterface
        fun openMusic() {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
            }
            launch(intent, "فایل صوتی پیدا نشد")
        }

        @JavascriptInterface
        fun openVideo() {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
            }
            launch(intent, "فایل ویدئویی پیدا نشد")
        }

        @JavascriptInterface
        fun showBattery() {
            try {
                val manager = activity.getSystemService(
                    Context.BATTERY_SERVICE
                ) as BatteryManager

                val level = manager.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_CAPACITY
                )

                val status = manager.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_STATUS
                )

                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL

                val message = "شارژ باتری: $level درصد\n" +
                    if (charging) "وضعیت: در حال شارژ" else "وضعیت: بدون شارژ"

                activity.runOnUiThread {
                    AlertDialog.Builder(activity)
                        .setTitle("وضعیت باتری AZN")
                        .setMessage(message)
                        .setPositiveButton("باشه", null)
                        .show()
                }
            } catch (e: Exception) {
                toast("خواندن وضعیت باتری ممکن نشد")
            }
        }

        @JavascriptInterface
        fun showStorage() {
            try {
                val stat = StatFs(Environment.getDataDirectory().path)
                val total = stat.totalBytes / (1024 * 1024 * 1024)
                val free = stat.availableBytes / (1024 * 1024 * 1024)
                val used = total - free

                activity.runOnUiThread {
                    AlertDialog.Builder(activity)
                        .setTitle("حافظه دستگاه")
                        .setMessage(
                            "کل حافظه: $total گیگابایت\n" +
                            "مصرف‌شده: $used گیگابایت\n" +
                            "فضای خالی: $free گیگابایت"
                        )
                        .setPositiveButton("تنظیمات حافظه") { _, _ ->
                            launch(
                                Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
                                "تنظیمات حافظه در دسترس نیست"
                            )
                        }
                        .setNegativeButton("بستن", null)
                        .show()
                }
            } catch (e: Exception) {
                toast("اطلاعات حافظه قابل دریافت نیست")
            }
        }

        @JavascriptInterface
        fun showSecurity() {
            activity.runOnUiThread {
                AlertDialog.Builder(activity)
                    .setTitle("AZN Shield")
                    .setMessage(
                        "مرکز امنیت دستگاه\n\n" +
                        "این نسخه تنظیمات امنیتی اندروید را باز می‌کند. " +
                        "هنوز موتور آنتی‌ویروس یا اسکن بدافزار ندارد."
                    )
                    .setPositiveButton("تنظیمات امنیتی") { _, _ ->
                        launch(
                            Intent(Settings.ACTION_SECURITY_SETTINGS),
                            "تنظیمات امنیتی در دسترس نیست"
                        )
                    }
                    .setNegativeButton("اطلاعات برنامه") { _, _ ->
                        launch(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(Uri.parse("package:${activity.packageName}")),
                            "تنظیمات برنامه در دسترس نیست"
                        )
                    }
                    .setNeutralButton("بستن", null)
                    .show()
            }
        }

        @JavascriptInterface
        fun deviceInfo(): String {
            return "سازنده: ${android.os.Build.MANUFACTURER}\n" +
                "مدل: ${android.os.Build.MODEL}\n" +
                "نسخه اندروید: ${android.os.Build.VERSION.RELEASE}\n" +
                "نسخه AZN OS: 2.0"
        }

        @JavascriptInterface
        fun showDeviceInfo() {
            activity.runOnUiThread {
                AlertDialog.Builder(activity)
                    .setTitle("درباره دستگاه")
                    .setMessage(deviceInfo())
                    .setPositiveButton("بستن", null)
                    .show()
            }
        }

        @JavascriptInterface
        fun openSettings() {
            launch(
                Intent(Settings.ACTION_SETTINGS),
                "تنظیمات اندروید در دسترس نیست"
            )
        }

        @JavascriptInterface
        fun openAppSettings() {
            launch(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:${activity.packageName}")),
                "تنظیمات برنامه در دسترس نیست"
            )
        }
    }
}
