package com.mooncrown04.fontplugin

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import java.util.WeakHashMap

/**
 * Ayarlar ekraninin altinda kucuk bir \"eklenti ayarlari\" dugmesi.
 *
 * CloudStream 4.x ayarlari Compose ile cizildigi icin preference satiri
 * eklenemiyor. Bu yuzden ayarlar ekrani acikken decorView'a odaklanabilir bir
 * TextView eklenir; basinca birlesik ayar penceresi acilir. Ekrandan cikinca
 * dugme kaldirilir, baska ekranlarda gorunmez.
 *
 * TV kutusunda ulasim: Compose kendi odak agacini yonettigi icin DPAD ile
 * dugmeye inmek her zaman mumkun olmuyordu. Iki yol eklendi:
 *  1. Islenmeyen DPAD tuslari (decorView'in OnKeyListener'i ve API 28+
 *     OnUnhandledKeyEventListener) dugmeye odak verir; yukari/sol ile odak
 *     Compose ekranina geri doner.
 *  2. Ayarlar ekraninda kumandanin MENU (☰) tusu eklenti ayarlarini dogrudan
 *     acar (RemoteShortcuts uzerinden, tus host'a gitmeden yakalanir).
 */
object SettingsShortcut {

    private const val TAG_KEY = "mooncrown_settings_shortcut"

    private var opener: ((Context) -> Unit)? = null
    private val installed = WeakHashMap<Activity, TextView>()
    private val keyHooks = WeakHashMap<Activity, View.OnKeyListener>()

    fun setOpener(block: (Context) -> Unit) {
        opener = block
    }

    /** Her activity uygulamasinda cagrilir: ayarlar ekraninda gorunur, digerlerinde gizlenir. */
    fun sync(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) {
            hide(activity)
            return
        }
        if (isSettingsScreen(activity)) show(activity) else hide(activity)
    }

    /**
     * Ayarlar ekraninda MENU (☰) / SETTINGS tusu ile eklenti ayarlarini acar.
     * [RemoteShortcuts] tus olayini host'a vermeden once buraya sorar.
     */
    fun handleKey(activity: Activity, event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (event.keyCode != KeyEvent.KEYCODE_MENU && event.keyCode != KeyEvent.KEYCODE_SETTINGS) {
            return false
        }
        val bar = installed[activity] ?: return false
        if (bar.parent == null) return false
        if (!isSettingsScreen(activity)) return false

        val block = opener ?: return false
        block(activity)
        return true
    }

    // -------------------------------------------------------------- ekran

    private fun isSettingsScreen(activity: Activity): Boolean {
        if (activity.javaClass.name.contains("Settings", true)) return true

        val manager = runCatching {
            activity.javaClass.getMethod("getSupportFragmentManager").invoke(activity)
        }.getOrNull() ?: return false
        return hasSettingsFragment(manager, 0)
    }

    private fun hasSettingsFragment(manager: Any, depth: Int): Boolean {
        if (depth > 6) return false

        val fragments = runCatching {
            manager.javaClass.getMethod("getFragments").invoke(manager) as? List<*>
        }.getOrNull() ?: return false

        for (fragment in fragments) {
            if (fragment == null) continue
            if (fragment.javaClass.simpleName.contains("Settings", true)) return true

            val child = runCatching {
                fragment.javaClass.getMethod("getChildFragmentManager").invoke(fragment)
            }.getOrNull() ?: continue
            if (hasSettingsFragment(child, depth + 1)) return true
        }
        return false
    }

    // --------------------------------------------------------------- dugme

    private fun show(activity: Activity) {
        val existing = installed[activity]
        if (existing != null && existing.parent != null) return

        val decor = activity.window?.decorView as? ViewGroup ?: return
        decor.findViewWithTag<View>(TAG_KEY)?.let { found ->
            installed[activity] = found as? TextView ?: return
            installKeyFallback(activity, decor, found)
            return
        }

        val palette = runCatching { CustomThemes.active(activity) }.getOrNull()
        val surface = palette?.item ?: Color.parseColor("#CC1F1F1F")
        val textColor = palette?.text ?: Color.WHITE
        val stroke = palette?.icon ?: Color.parseColor("#66FFFFFF")

        val bar = TextView(activity).apply {
            tag = TAG_KEY
            // ☰ simgesi: TV kutusunda bu tusla da acildigini hatirlatir.
            text = activity.s(Str.FE_SHORTCUT) + "  ☰"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setTextColor(textColor)
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(activity, 16), dp(activity, 10), dp(activity, 16), dp(activity, 10))
            background = GradientDrawable().apply {
                cornerRadius = dp(activity, 12).toFloat()
                setColor(surface)
                setStroke(dp(activity, 1), stroke)
            }
            setOnClickListener { opener?.invoke(activity) }
            onFocusChangeListener = View.OnFocusChangeListener { view, hasFocus ->
                view.alpha = if (hasFocus) 1f else 0.85f
                view.scaleX = if (hasFocus) 1.06f else 1f
                view.scaleY = if (hasFocus) 1.06f else 1f
            }
        }

        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            setMargins(dp(activity, 16), 0, dp(activity, 16), dp(activity, 76))
        }

        runCatching { decor.addView(bar, params) }
            .onSuccess {
                installed[activity] = bar
                bar.bringToFront()
                installKeyFallback(activity, decor, bar)
            }
    }

    /**
     * Compose odak agaci DPAD tuslarini yuttugunda dugmeye inemiyorduk.
     * View agacinda islenmeden kalan tuslar decorView'a ulasir; burada dugmeye
     * odak verilir. Dugme odaktayken yukari/sol tusu odagi Compose ekranina
     * geri verir, boylece gezinme kilitlenmez.
     */
    private fun installKeyFallback(activity: Activity, decor: ViewGroup, bar: View) {
        if (keyHooks.containsKey(activity)) return

        val listener = View.OnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@OnKeyListener false
            if (bar.parent == null) return@OnKeyListener false

            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (bar.hasFocus()) {
                        if (keyCode == KeyEvent.KEYCODE_DPAD_UP ||
                            keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                        ) {
                            bar.clearFocus()
                            composeView(decor)?.requestFocus()
                            return@OnKeyListener true
                        }
                        return@OnKeyListener false
                    }
                    if (!isSettingsScreen(activity)) return@OnKeyListener false
                    bar.requestFocus()
                    true
                }

                else -> false
            }
        }

        decor.setOnKeyListener(listener)
        keyHooks[activity] = listener
    }

    private fun composeView(root: View): View? {
        val name = root.javaClass.name
        if (name == "androidx.compose.ui.platform.AndroidComposeView" || name.endsWith(".AndroidComposeView")) {
            return root
        }
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                composeView(root.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun hide(activity: Activity) {
        val view = installed.remove(activity) ?: return
        (view.parent as? ViewGroup)?.removeView(view)
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
