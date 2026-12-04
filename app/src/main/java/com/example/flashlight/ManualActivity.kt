package com.example.flashlight

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.Toolbar

class ManualActivity : Activity() {
    companion object { const val EXTRA_APP_HELP = "show_app_help" }
    private lateinit var webView: WebView

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.localizedContext())
    }

    @SuppressLint("SetJavaScriptEnabled") // The bundled manual uses JS for language and section selection.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(context.getColor(R.color.ui_background))
        }
        val appHelp = intent.getBooleanExtra(EXTRA_APP_HELP, false)
        val toolbar = Toolbar(this).apply {
            setTitle(if (appHelp) R.string.app_help else R.string.gekko_manual)
            setTitleTextColor(context.getColor(R.color.ui_text))
            setNavigationIcon(R.drawable.ic_back)
            setNavigationContentDescription(R.string.return_to_app)
            setNavigationOnClickListener { finish() }
        }
        root.addView(toolbar, LinearLayout.LayoutParams(-1, (64 * resources.displayMetrics.density).toInt()))
        webView = WebView(this).apply {
            setBackgroundColor(context.getColor(R.color.ui_background))
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            webViewClient = WebViewClient()
        }
        root.addView(webView, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        window.fitContent(root)
        if (savedInstanceState == null || webView.restoreState(savedInstanceState) == null) {
            val language = resources.configuration.locales[0]?.language ?: "en"
            val asset = if (appHelp) "gekko-app-help.html" else "gekko-manual.html"
            webView.loadUrl("file:///android_asset/$asset?lang=$language")
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}
