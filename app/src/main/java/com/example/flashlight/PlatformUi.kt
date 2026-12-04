package com.example.flashlight

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import java.util.Locale

internal fun Context.localizedContext(): Context {
    val language = if (resources.configuration.locales[0]?.language == "ru") "ru" else "en"
    val locale = Locale.forLanguageTag(language)
    return createConfigurationContext(Configuration(resources.configuration).apply {
        setLocale(locale)
        setLayoutDirection(locale)
    })
}

@Suppress("DEPRECATION") // Use the legacy system UI flags only before WindowInsetsController.
internal fun Window.fitContent(root: View, onKeyboardVisibility: ((Boolean) -> Unit)? = null) {
    val night = (root.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    if (Build.VERSION.SDK_INT >= 30) {
        setDecorFitsSystemWindows(false)
        val lightNavigation = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        insetsController?.setSystemBarsAppearance(if (night) 0 else lightNavigation, lightNavigation)
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsets.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            onKeyboardVisibility?.invoke(insets.isVisible(WindowInsets.Type.ime()))
            insets
        }
        root.requestApplyInsets()
    } else {
        // Older Android versions fit the system bars and resize the window for the keyboard.
        if (Build.VERSION.SDK_INT >= 26) {
            val lightNavigation = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val flags = decorView.systemUiVisibility
            decorView.systemUiVisibility = if (night) flags and lightNavigation.inv() else flags or lightNavigation
        } else {
            navigationBarColor = Color.BLACK
        }
        if (onKeyboardVisibility != null) {
            val visibleFrame = Rect()
            val threshold = 100 * root.resources.displayMetrics.density
            var largestVisibleHeight = 0
            root.viewTreeObserver.addOnGlobalLayoutListener {
                root.getWindowVisibleDisplayFrame(visibleFrame)
                val height = visibleFrame.height()
                if (height > 0) {
                    largestVisibleHeight = maxOf(largestVisibleHeight, height)
                    val availableHeight = maxOf(root.rootView.height, largestVisibleHeight)
                    onKeyboardVisibility(availableHeight - height > threshold)
                }
            }
        }
    }
}
