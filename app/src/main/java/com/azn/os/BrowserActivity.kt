
package com.azn.os

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import android.view.inputmethod.EditorInfo

class BrowserActivity : Activity() {

    private lateinit var browser: WebView
    private lateinit var address: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 16, 12, 8)
            setBackgroundColor(Color.rgb(5, 20, 40))
        }

        val header = TextView(this).apply {
            text = "AZN Browser"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(4, 8, 4, 12)
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        address = EditText(this).apply {
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            hint = "آدرس سایت یا عبارت جست‌وجو"
            imeOptions = EditorInfo.IME_ACTION_GO
            setText(intent.getStringExtra("url") ?: "https://www.google.com")
        }

        val go = Button(this).apply {
            text = "برو"
        }

        bar.addView(
            address,
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )
        bar.addView(go)

        browser = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
        }

        go.setOnClickListener {
            loadAddress()
        }

        address.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_GO) {
                loadAddress()
                true
            } else {
                false
            }
        }

        root.addView(header)
        root.addView(bar)
        root.addView(
            browser,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        setContentView(root)
        loadAddress()
    }

    private fun loadAddress() {
        var value = address.text.toString().trim()

        if (value.isBlank()) return

        if (!value.contains("://")) {
            value = if (value.contains(" ") || !value.contains(".")) {
                "https://www.google.com/search?q=" +
                    java.net.URLEncoder.encode(value, "UTF-8")
            } else {
                "https://$value"
            }
        }

        if (!value.startsWith("https://") &&
            !value.startsWith("http://")
        ) {
            value = "https://www.google.com"
        }

        address.setText(value)
        browser.loadUrl(value)
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (::browser.isInitialized && browser.canGoBack()) {
            browser.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::browser.isInitialized) {
            browser.stopLoading()
            browser.destroy()
        }
        super.onDestroy()
    }
}
