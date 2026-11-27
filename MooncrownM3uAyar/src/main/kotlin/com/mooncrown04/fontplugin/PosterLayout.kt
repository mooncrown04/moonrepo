package com.mooncrown04.fontplugin

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.util.Log
import android.view.View
import android.view.ViewGroup
import com.lagradost.cloudstream3.MainActivity
import java.util.WeakHashMap

/**
 * Afis (poster) duzeni: genis (16:9) / normal (dikey) / varsayilan.
 *
 * Uygulamanin kendi ayarinda boyle bir secenek yok; kartlarin genis mi dikey mi
 * olacagina her ana sayfa bolumu (HomePageList) karar veriyor. Bu yuzden eklenti
 * tercihi kendisi tutar ve ana sayfadaki bolum listelerini calisma aninda ayarlar:
 *
 *  - Bolumun listesinde HomeChildItemAdapter varsa `setHorizontal(...)` cagrilir;
 *    uygulama bu cagride kart olcusunu yeniden hesaplar.
 *  - Gorunen kartlar hemen yeni olcuye alinir, liste de yeniden baglanir.
 *
 * RecyclerView sinifi derleme yolunda olmadigi icin butun liste islemleri
 * yansima (reflection) ile yapilir; boylece APK'da ek yama gerekmez.
 */
object PosterLayout {

    private const val TAG = "MooncrownPlugin"

    /** Eklentinin kendi tercih dosyasi (SettingsBackup bunu oldugu gibi yedekler). */
    private const val PREFS = "cloudstream_font_plugin"
    private const val KEY = "poster_layout_mode"

    /** Uygulamanin ana sayfa kart adaptoru, liste sinifi ve kart gorunumunun kimligi. */
    private const val ADAPTER_CLASS = "com.lagradost.cloudstream3.ui.home.HomeChildItemAdapter"
    private const val RECYCLER_CLASS = "androidx.recyclerview.widget.RecyclerView"
    private const val CARD_ID = "backgroundCard"

    /** Ayni karede tekrar tekrar dolasmayi onlemek icin kisa bekleme. */
    private const val THROTTLE_MS = 350L

    enum class Mode(val value: String, val label: Str) {
        DEFAULT("default", Str.PL_DEFAULT),
        WIDE("wide", Str.PL_WIDE),
        NORMAL("normal", Str.PL_NORMAL);

        companion object {
            fun fromValue(value: String?): Mode =
                values().firstOrNull { it.value.equals(value, ignoreCase = true) } ?: DEFAULT
        }
    }

    private val lastRun = WeakHashMap<Activity, Long>()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        PREFS,
        Context.MODE_PRIVATE
    )

    fun mode(context: Context): Mode =
        Mode.fromValue(prefs(context).getString(KEY, null))

    /**
     * Secimi kaydeder ve acik ekrana hemen uygular. Varsayilana donuste uygulamanin
     * kendi karari geri gelsin diye ana sayfa yeniden yuklenir.
     */
    fun setMode(context: Context, mode: Mode) {
        prefs(context).edit().putString(KEY, mode.value).commit()

        val activity = context as? Activity
        if (mode == Mode.DEFAULT) {
            runCatching { MainActivity.reloadHomeEvent.invoke(true) }
            if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                runCatching { activity.recreate() }
                    .onFailure { Log.w(TAG, "Ekran yeniden oluşturulamadı: ${it.message}") }
            }
            return
        }

        if (activity != null) {
            lastRun.remove(activity)
            applyTo(activity)
        }
        runCatching { MainActivity.reloadHomeEvent.invoke(true) }
    }

    fun showModeDialog(context: Context, onSelected: (Mode) -> Unit = {}) {
        val modes = Mode.values()
        AlertDialog.Builder(context)
            .setTitle(context.s(Str.PL_TITLE))
            .setSingleChoiceItems(
                modes.map { context.s(it.label) }.toTypedArray(),
                modes.indexOf(mode(context))
            ) { dialog, which ->
                val selected = modes[which]
                setMode(context, selected)
                onSelected(selected)
                dialog.dismiss()
            }
            .setNegativeButton(context.s(Str.PL_CLOSE), null)
            .show()
    }

    /**
     * Acik ekrandaki ana sayfa bolumlerini secime gore ayarlar. FontController
     * tarafindan her yerlesim degisiminde ve birkac saniyede bir cagrilir; islem
     * idempotenttir, yalnizca gercekten farkli olan listelere dokunur.
     */
    fun applyTo(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return

        val horizontal = when (mode(activity)) {
            Mode.WIDE -> true
            Mode.NORMAL -> false
            Mode.DEFAULT -> return
        }

        val now = System.currentTimeMillis()
        val last = lastRun[activity]
        if (last != null && now - last < THROTTLE_MS) return
        lastRun[activity] = now

        val root = activity.window?.decorView as? ViewGroup ?: return
        runCatching { walk(root, horizontal) }
            .onFailure { Log.d(TAG, "Afiş düzeni uygulanamadı: ${it.message}") }
    }

    private fun walk(view: View, horizontal: Boolean) {
        if (isRecycler(view)) {
            val adapter = runCatching {
                view.javaClass.getMethod("getAdapter").invoke(view)
            }.getOrNull()

            if (adapter != null && adapter.javaClass.name == ADAPTER_CLASS) {
                applyAdapter(view, adapter, horizontal)
            }
        }

        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                walk(view.getChildAt(index), horizontal)
            }
        }
    }

    private fun isRecycler(view: View): Boolean {
        var type: Class<*>? = view.javaClass
        while (type != null) {
            if (type.name == RECYCLER_CLASS) return true
            type = type.superclass
        }
        return false
    }

    private fun applyAdapter(recyclerView: View, adapter: Any, horizontal: Boolean) {
        // Saglayici her baglamada kendi kararini yaziyor; her geciste kontrol edilir.
        if (currentHorizontal(adapter) != horizontal) {
            val applied = runCatching {
                adapter.javaClass
                    .getMethod("setHorizontal", Boolean::class.javaPrimitiveType)
                    .invoke(adapter, horizontal)
            }.isSuccess

            if (!applied) return

            // Uygulama yeni olculeri baglama sirasinda uyguluyor; listeyi yenile.
            runCatching {
                recyclerView.post {
                    runCatching {
                        adapter.javaClass.getMethod("notifyDataSetChanged").invoke(adapter)
                    }
                }
            }
        }

        resizeVisibleCards(recyclerView as ViewGroup, adapter)
    }

    private fun currentHorizontal(adapter: Any): Boolean? = runCatching {
        var type: Class<*>? = adapter.javaClass
        while (type != null) {
            val field = runCatching { type.getDeclaredField("isHorizontal") }.getOrNull()
            if (field != null) {
                field.isAccessible = true
                return field.getBoolean(adapter)
            }
            type = type.superclass
        }
        null
    }.getOrNull()

    /** Gorunen kartlari beklemeden yeni olcuye alir (liste yenilenene kadar). */
    private fun resizeVisibleCards(recyclerView: ViewGroup, adapter: Any) {
        val width = intGetter(adapter, "getSetWidth")
        val height = intGetter(adapter, "getSetHeight")
        if (width <= 0 || height <= 0) return

        val cardId = runCatching {
            recyclerView.resources.getIdentifier(CARD_ID, "id", recyclerView.context.packageName)
        }.getOrDefault(0)

        for (index in 0 until recyclerView.childCount) {
            val item = recyclerView.getChildAt(index)
            val target = if (cardId != 0) item.findViewById<View>(cardId) ?: item else item
            val params = target.layoutParams ?: continue
            if (params.width == width && params.height == height) continue
            params.width = width
            params.height = height
            target.layoutParams = params
        }
    }

    private fun intGetter(adapter: Any, name: String): Int {
        var type: Class<*>? = adapter.javaClass
        while (type != null) {
            val method = runCatching { type.getDeclaredMethod(name) }.getOrNull()
            if (method != null) {
                return runCatching {
                    method.isAccessible = true
                    (method.invoke(adapter) as? Int) ?: 0
                }.getOrDefault(0)
            }
            type = type.superclass
        }
        return 0
    }
}
