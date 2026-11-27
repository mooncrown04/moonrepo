package com.mooncrown04.actor

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewTreeObserver
import java.util.WeakHashMap

/**
 * Eklentinin tek kancasi: activity yasam dongusu.
 *
 * CloudStream'in resmi API'sinde detay sayfasindaki oyuncu kartlari icin hook
 * yok. Bu yuzden her activity'nin decorView'u izlenir ve yerlesim her
 * degistiginde (liste baglandiginda, ekran kaydiginda) ActorOverlay kartlari
 * tarayip tiklamayi devralir. Ayrica sayfa gec yuklendigi icin resume'dan
 * sonra birkac kez daha denenir.
 */
object ActorHooks {

    private const val TAG = "MooncrownActor"

    /** Resume sonrasi gec yuklenen sayfalar icin tekrar deneme gecikmeleri. */
    private val retryDelays = longArrayOf(400L, 1200L, 2600L)

    /**
     * Liste kaydirilirken RecyclerView kartlari yeniden baglar ve uygulamanin
     * kendi tiklama dinleyicisi geri gelir; bu yuzden ekran acik kaldikca
     * duzenli araliklarla yeniden uygulanir (ActorOverlay kendi icinde frekans
     * siniri uygular).
     */
    private const val POLL_MS = 1500L

    /**
     * Ekranda oyuncu karti yokken daha seyrek taranir: filmografi olmayan
     * ekranlarda (ana sayfa, oynatici, ayarlar) uygulama bos yere yorulmaz.
     */
    private const val IDLE_POLL_MS = 5000L

    private var ticker: Runnable? = null
    private var installed = false

    private val observers = WeakHashMap<Activity, ViewTreeObserver.OnGlobalLayoutListener>()

    /** Bekleyen tarama istegi; ayni activity icin ayni anda tek istek tutulur. */
    private val pendingScan = WeakHashMap<Activity, Boolean>()

    private val handler = Handler(Looper.getMainLooper())

    fun install(context: Context) {
        if (installed) return

        val application = context.applicationContext as? Application ?: return
        installed = true

        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                attach(activity)
            }

            override fun onActivityStarted(activity: Activity) {}

            override fun onActivityResumed(activity: Activity) {
                attach(activity)
                apply(activity)
                scheduleRetries(activity)
                startTicker(activity)
            }

            override fun onActivityPaused(activity: Activity) {
                stopTicker()
            }

            override fun onActivityStopped(activity: Activity) {}

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

            override fun onActivityDestroyed(activity: Activity) {
                stopTicker()
                detach(activity)
                ActorOverlay.forget(activity)
            }
        })

        // Eklenti, uygulama acikken yuklendiyse mevcut ekrana da uygula.
        (context as? Activity)?.let { activity ->
            attach(activity)
            apply(activity)
            scheduleRetries(activity)
        }
    }

    private fun apply(activity: Activity): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        return runCatching { ActorOverlay.applyTo(activity) }
            .onFailure { Log.d(TAG, "Oyuncu kartlari uygulanamadi: ${it.message}") }
            .getOrDefault(false)
    }

    private fun startTicker(activity: Activity) {
        stopTicker()

        val runnable = object : Runnable {
            override fun run() {
                if (activity.isFinishing || activity.isDestroyed) return
                val found = apply(activity)
                handler.postDelayed(this, if (found) POLL_MS else IDLE_POLL_MS)
            }
        }

        ticker = runnable
        handler.postDelayed(runnable, POLL_MS)
    }

    private fun stopTicker() {
        ticker?.let { handler.removeCallbacks(it) }
        ticker = null
    }

    private fun scheduleRetries(activity: Activity) {
        retryDelays.forEach { delay ->
            handler.postDelayed({
                if (activity.isFinishing || activity.isDestroyed) return@postDelayed
                apply(activity)
            }, delay)
        }
    }

    private fun attach(activity: Activity) {
        if (observers.containsKey(activity)) return

        val decor = activity.window?.decorView ?: return
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            if (activity.isFinishing || activity.isDestroyed) return@OnGlobalLayoutListener
            // Kaydirma sirasinda yerlesim kare kare tetikleniyor; her kare icin ayri
            // gorev kuyruga eklemek yerine tek bekleyen tarama tutulur.
            if (pendingScan.containsKey(activity)) return@OnGlobalLayoutListener
            pendingScan[activity] = true
            // Yerlesim sirasinda listener degistirmemek icin bir sonraki kareye birak.
            handler.post {
                pendingScan.remove(activity)
                apply(activity)
            }
        }

        runCatching { decor.viewTreeObserver.addOnGlobalLayoutListener(listener) }
            .onSuccess { observers[activity] = listener }
            .onFailure { Log.d(TAG, "Yerlesim dinleyicisi eklenemedi: ${it.message}") }
    }

    private fun detach(activity: Activity) {
        pendingScan.remove(activity)
        val listener = observers.remove(activity) ?: return
        val decor = activity.window?.decorView ?: return

        if (decor.viewTreeObserver.isAlive) {
            runCatching { decor.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
        }
    }
}
