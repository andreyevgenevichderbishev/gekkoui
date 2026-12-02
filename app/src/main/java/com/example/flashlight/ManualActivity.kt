package com.example.flashlight

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.os.ConfigurationCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.MaterialToolbar
import java.util.Locale

class ManualActivity : AppCompatActivity() {
    companion object { const val EXTRA_APP_HELP = "show_app_help" }
    private lateinit var webView: WebView

    override fun attachBaseContext(newBase: Context) {
        val language = ConfigurationCompat.getLocales(newBase.resources.configuration)[0]?.language
        val locale = Locale.forLanguageTag(if (language == "ru") "ru" else "en")
        val configuration = Configuration(newBase.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        super.attachBaseContext(newBase.createConfigurationContext(configuration))
    }

    @SuppressLint("SetJavaScriptEnabled") // The bundled manual uses JS for language and section selection.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.ui_background))
        }
        val appHelp = intent.getBooleanExtra(EXTRA_APP_HELP, false)
        val toolbar = MaterialToolbar(this).apply {
            setTitle(if (appHelp) R.string.app_help else R.string.gekko_manual)
            setTitleTextColor(ContextCompat.getColor(context, R.color.ui_text))
            setNavigationIcon(R.drawable.ic_back)
            setNavigationContentDescription(R.string.return_to_app)
            setNavigationOnClickListener { finish() }
        }
        root.addView(toolbar, LinearLayout.LayoutParams(-1, (64 * resources.displayMetrics.density).toInt()))
        webView = WebView(this).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.ui_background))
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            webViewClient = WebViewClient()
        }
        root.addView(webView, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
        if (savedInstanceState == null || webView.restoreState(savedInstanceState) == null) {
            val language = ConfigurationCompat.getLocales(resources.configuration)[0]?.language ?: "en"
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
