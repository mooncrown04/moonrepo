package com.mooncrown04.fontplugin

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.widget.Toast
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainActivity
import com.mooncrown04.m3u.M3UStore
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.WeakHashMap

/**
 * TV kumandasi kisayollari.
 *
 * Her tusun ayri bir ac/kapat anahtari ve islemi vardir. Bolum islemleri
 * CloudStream'in GeneratorPlayer.prevEpisode()/nextEpisode() metotlarini,
 * gezinme islemleri host'un NavController'ini kullanir. Boylece uygulamanin
 * kendi akisi korunur.
 */
object RemoteShortcuts {

    private const val TAG = "FontPlugin"
    private const val ACTION_PREFIX = "font_plugin_key_action_"
    private const val ENABLED_PREFIX = "font_plugin_key_enabled_"
    private const val DIGITS_PREFIX = "font_plugin_digit_jump"

    /** Kumandadan sonradan tanitilan tuslar ve tus simgeleri. */
    private const val CUSTOM_KEYS = "font_plugin_custom_keys"
    private const val ICON_PREFIX = "font_plugin_key_icon_"

    /** Sayi tuslariyla kanal numarasina atlama ayarlari. */
    private const val DIGIT_TIMEOUT_MS = 1400L
    private const val MAX_DIGITS = 4

    /**
     * Host'da loadThisEpisode(index) varsa atlama tek cagrida olur. Yoksa (eski
     * surumler) kanallar tek tek gecildigi icin mesafe sinirli tutulur.
     */
    private const val MAX_STEP_JUMP = 30
    private const val STEP_POLL_MS = 70L
    private const val STEP_TIMEOUT_MS = 4000L

    /**
     * Kullaniciya gosterilen tuslar.
     *
     * Her tusun IKI varsayilani var: video oynarken ve ana sayfada (video yok).
     * Video: geri sar = onceki kanal, ileri sar = sonraki kanal, oynat/duraklat =
     * sayisal kanal girisi (ekran tus takimi). Ana sayfa: geri sar = genel
     * ayarlar, ileri sar = depo/eklentiler, oynat/duraklat = ana sayfa.
     *
     * Renkli tuslar iki profilde de doludur. Video: kirmizi = favori, yesil =
     * kaynak degistir, sari = altyazi/ses, mavi = kanal/bolum listesi. Ana sayfa:
     * kirmizi = ana sayfa, yesil = arama, sari = ayarlar, mavi = hesap.
     *
     * DPAD yukari/asagi varsayilan olarak KAPALI gelir: host'un kendi odak
     * gezinmesini bozmaz, istenirse ayardan acilip islem atanabilir. Menü (☰)
     * ve ayarlar tusu iki profilde ORIGINAL gelir: eklenti karismaz, CloudStream
     * ne yapiyorsa (yayinda kanal/bolum listesi) aynen o calisir.
     */
    val keys: List<KeySpec> = listOf(
        KeySpec(
            KeyEvent.KEYCODE_PROG_RED, "Kırmızı tuş", Str.KEY_RED,
            videoAction = KeyAction.FAVORITE, homeAction = KeyAction.HOME,
        ),
        KeySpec(
            KeyEvent.KEYCODE_PROG_GREEN, "Yeşil tuş", Str.KEY_GREEN,
            videoAction = KeyAction.SOURCE, homeAction = KeyAction.SEARCH,
        ),
        KeySpec(
            KeyEvent.KEYCODE_PROG_YELLOW, "Sarı tuş", Str.KEY_YELLOW,
            videoAction = KeyAction.TRACKS, homeAction = KeyAction.SETTINGS,
        ),
        KeySpec(
            KeyEvent.KEYCODE_PROG_BLUE, "Mavi tuş", Str.KEY_BLUE,
            videoAction = KeyAction.EPISODE_LIST, homeAction = KeyAction.ACCOUNT,
        ),
        KeySpec(
            KeyEvent.KEYCODE_DPAD_UP, "DPAD yukarı", Str.KEY_DPAD_UP,
            videoAction = KeyAction.PREV_EPISODE, homeAction = KeyAction.NONE,
            videoEnabled = false, homeEnabled = false,
        ),
        KeySpec(
            KeyEvent.KEYCODE_DPAD_DOWN, "DPAD aşağı", Str.KEY_DPAD_DOWN,
            videoAction = KeyAction.NEXT_EPISODE, homeAction = KeyAction.NONE,
            videoEnabled = false, homeEnabled = false,
        ),
        KeySpec(
            KeyEvent.KEYCODE_MEDIA_REWIND, "Geri sar", Str.KEY_REWIND,
            videoAction = KeyAction.PREV_EPISODE, homeAction = KeyAction.GENERAL_SETTINGS,
        ),
        KeySpec(
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, "İleri sar", Str.KEY_FORWARD,
            videoAction = KeyAction.NEXT_EPISODE, homeAction = KeyAction.EXTENSIONS,
        ),
        KeySpec(
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Oynat / duraklat", Str.KEY_PLAY_PAUSE,
            videoAction = KeyAction.CHANNEL_PAD, homeAction = KeyAction.HOME,
        ),
        KeySpec(
            KeyEvent.KEYCODE_INFO, "Bilgi tuşu", Str.KEY_INFO,
            videoAction = KeyAction.FAVORITE, homeAction = KeyAction.NONE,
        ),
        // ☰ / SETTINGS: varsayilan olarak ORIGINAL. Tus ilk kurulumda eklenti
        // tarafindan ele alinmaz; host'un kendi davranisi (yayinda kanal/bolum
        // listesi) aynen calisir. Kullanici ayardan degistirirse uygulanir.
        KeySpec(
            KeyEvent.KEYCODE_MENU, "Menü tuşu (☰)", Str.KEY_MENU,
            videoAction = KeyAction.ORIGINAL, homeAction = KeyAction.ORIGINAL,
            videoEnabled = true, homeEnabled = true,
        ),
        KeySpec(
            KeyEvent.KEYCODE_SETTINGS, "Ayarlar tuşu", Str.KEY_SETTINGS,
            videoAction = KeyAction.ORIGINAL, homeAction = KeyAction.ORIGINAL,
            videoEnabled = true, homeEnabled = true,
        ),
    )

    private val originals = WeakHashMap<Activity, Window.Callback>()
    private val wrappers = WeakHashMap<Activity, Window.Callback>()
    private val consumed = WeakHashMap<Activity, MutableSet<Int>>()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var digitBuffer = ""
    private var digitOwner: Activity? = null
    private var digitPlayer: Any? = null
    private val digitCommit = Runnable { commitDigits() }

    /** Video ve ana sayfa profilleri icin ayri anahtar adlari. */
    private fun actionKey(spec: KeySpec, mode: KeyMode): String =
        ACTION_PREFIX + mode.id + "_" + spec.code

    private fun enabledKey(spec: KeySpec, mode: KeyMode): String =
        ENABLED_PREFIX + mode.id + "_" + spec.code

    fun action(context: Context, spec: KeySpec, mode: KeyMode): KeyAction {
        val saved = prefs(context).getString(actionKey(spec, mode), null)
        return KeyAction.fromId(saved) ?: spec.defaultAction(mode)
    }

    fun setAction(context: Context, spec: KeySpec, mode: KeyMode, action: KeyAction) {
        prefs(context).edit().putString(actionKey(spec, mode), action.id).apply()
    }

    fun isKeyEnabled(context: Context, spec: KeySpec, mode: KeyMode): Boolean =
        prefs(context).getBoolean(enabledKey(spec, mode), spec.defaultEnabled(mode))

    fun setKeyEnabled(context: Context, spec: KeySpec, mode: KeyMode, enabled: Boolean) {
        prefs(context).edit().putBoolean(enabledKey(spec, mode), enabled).apply()
    }

    // ------------------------------------------------ kumandadan tus tanitma

    /** Kullanicinin kumandadan tanittigi ek tus (yalniz kod + ad saklanir). */
    data class CustomKey(val code: Int, val label: String) {
        fun spec(): KeySpec = KeySpec(
            code = code,
            label = label,
            videoAction = KeyAction.ORIGINAL,
            homeAction = KeyAction.ORIGINAL,
            videoEnabled = false,
            homeEnabled = false,
            custom = true,
        )
    }

    fun customKeys(context: Context): List<CustomKey> {
        val raw = prefs(context).getString(CUSTOM_KEYS, null)
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val code = item.optInt("code", 0)
                if (code <= 0) return@mapNotNull null
                val label = item.optString("label").trim()
                    .ifBlank { context.s(Str.KEY_UNKNOWN, code) }
                CustomKey(code, label)
            }
        }.getOrDefault(emptyList())
    }

    /** Gomulu tuslar + kullanicinin ekledigi tuslar. */
    fun allKeys(context: Context): List<KeySpec> =
        keys + customKeys(context).map { it.spec() }

    fun isCustomKey(context: Context, code: Int): Boolean =
        customKeys(context).any { it.code == code }

    /**
     * Kumandadan basilan tusu listeye ekler.
     *
     * Gomulu bir tus ise tekrar eklenmez (false doner); yalniz islem atanir.
     */
    fun addCustomKey(context: Context, code: Int, label: String): Boolean {
        if (code <= 0) return false
        if (keys.any { it.code == code }) return false
        if (isCustomKey(context, code)) return false

        val updated = customKeys(context) + CustomKey(
            code,
            label.ifBlank { context.s(Str.KEY_UNKNOWN, code) },
        )
        saveCustomKeys(context, updated)
        return true
    }

    fun removeCustomKey(context: Context, code: Int) {
        if (!isCustomKey(context, code)) return
        saveCustomKeys(context, customKeys(context).filterNot { it.code == code })

        val editor = prefs(context).edit()
        KeyMode.entries.forEach { mode ->
            editor.remove(ACTION_PREFIX + mode.id + "_" + code)
            editor.remove(ENABLED_PREFIX + mode.id + "_" + code)
        }
        editor.remove(ICON_PREFIX + code)
        editor.apply()
    }

    private fun saveCustomKeys(context: Context, list: List<CustomKey>) {
        val array = JSONArray()
        list.forEach { key ->
            array.put(JSONObject().put("code", key.code).put("label", key.label))
        }
        prefs(context).edit().putString(CUSTOM_KEYS, array.toString()).apply()
    }

    // ---------------------------------------------------------- tus simgeleri

    /** Tusun simgesi (emoji). Kullanici secmemisse gomulu varsayilan doner. */
    fun icon(context: Context, code: Int): String {
        val name = ICON_PREFIX + code
        if (prefs(context).contains(name)) return prefs(context).getString(name, "").orEmpty()
        return defaultIcon(code)
    }

    fun setIcon(context: Context, code: Int, icon: String) {
        prefs(context).edit().putString(ICON_PREFIX + code, icon.trim()).apply()
    }

    /** Gomulu tuslerin hazir simgeleri. */
    fun defaultIcon(code: Int): String = when (code) {
        KeyEvent.KEYCODE_PROG_RED -> "🔴"
        KeyEvent.KEYCODE_PROG_GREEN -> "🟢"
        KeyEvent.KEYCODE_PROG_YELLOW -> "🟡"
        KeyEvent.KEYCODE_PROG_BLUE -> "🔵"
        KeyEvent.KEYCODE_DPAD_UP -> "⬆️"
        KeyEvent.KEYCODE_DPAD_DOWN -> "⬇️"
        KeyEvent.KEYCODE_MEDIA_REWIND -> "⏪"
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "⏩"
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "⏯️"
        KeyEvent.KEYCODE_INFO -> "ℹ️"
        KeyEvent.KEYCODE_MENU -> "☰"
        KeyEvent.KEYCODE_SETTINGS -> "⚙️"
        else -> ""
    }

    /** Yayinda sayi tuslariyla kanal numarasina atlama acik mi (varsayilan: acik). */
    fun isDigitJumpEnabled(context: Context): Boolean =
        prefs(context).getBoolean(DIGITS_PREFIX, true)

    fun setDigitJumpEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(DIGITS_PREFIX, enabled).apply()
    }

    fun resetBindings(context: Context) {
        val editor = prefs(context).edit()
        KeyMode.entries.forEach { mode ->
            keys.forEach { spec ->
                editor.remove(actionKey(spec, mode))
                editor.remove(enabledKey(spec, mode))
            }
        }
        // Eski surumlerin tek profilli anahtarlari da temizlenir.
        keys.forEach { spec ->
            editor.remove(ACTION_PREFIX + spec.code)
            editor.remove(ENABLED_PREFIX + spec.code)
        }
        editor.remove(DIGITS_PREFIX)
        editor.remove(CUSTOM_KEYS)
        keys.forEach { spec -> editor.remove(ICON_PREFIX + spec.code) }
        editor.apply()
    }

    /** Her activity'nin window callback'ini sarar; tekrar cagrilmasi zararsizdir. */
    fun install(activity: Activity) {
        try {
            val window = activity.window ?: return
            val current = window.callback ?: return
            val existing = wrappers[activity]

            if (current === existing) return

            val original = current
            originals[activity] = original

            val wrapper = Proxy.newProxyInstance(
                activity.classLoader,
                arrayOf(Window.Callback::class.java),
            ) { _, method, args ->
                if (method.name == "dispatchKeyEvent" && args?.size == 1 && args[0] is KeyEvent) {
                    if (handle(activity, args[0] as KeyEvent)) {
                        true
                    } else {
                        invoke(original, method, args)
                    }
                } else {
                    invoke(original, method, args)
                }
            } as Window.Callback

            wrappers[activity] = wrapper
            runCatching { window.callback = wrapper }
                .onFailure { Log.w(TAG, "Key callback could not be installed", it) }
        } catch (t: Throwable) {
            Log.w(TAG, "Key callback could not be installed", t)
        }
    }

    fun forget(activity: Activity) {
        originals.remove(activity)
        wrappers.remove(activity)
        consumed.remove(activity)
        if (digitOwner === activity) {
            digitBuffer = ""
            digitOwner = null
            digitPlayer = null
            mainHandler.removeCallbacks(digitCommit)
        }
        ChannelPad.dismiss()
        KeyOverlay.forget(activity)
    }

    private fun handle(activity: Activity, event: KeyEvent): Boolean {
        // Ayarlar ekraninda MENU (☰) tusu eklenti ayarlarini acar. Bu yol, TV
        // kutusunda ekrandaki kisayol dugmesine DPAD ile inilemediginde de calisir.
        if (SettingsShortcut.handleKey(activity, event)) return true

        val specs = allKeys(activity)
        val known = specs.any { it.code == event.keyCode }
        val digit = isDigitKey(event.keyCode)
        if (!known && !digit) return false

        // Hangi profil gecerli: oynatici acikken "video", degilse "ana sayfa".
        val player = findPlayerFragment(activity)
        val mode = if (player != null) KeyMode.VIDEO else KeyMode.HOME

        // Sayi tuslari: yayinda kanal numarasi girisi (1-2-3 ...).
        if (digit) {
            if (mode == KeyMode.VIDEO && isDigitJumpEnabled(activity)) {
                if (handleDigit(activity, event, player)) return true
            }
            return false
        }

        val spec = specs.firstOrNull { it.code == event.keyCode } ?: return false
        if (!isKeyEnabled(activity, spec, mode)) return false

        val action = action(activity, spec, mode)
        if (action == KeyAction.NONE) return false

        return when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount > 0) {
                    consumed[activity]?.contains(spec.code) == true
                } else {
                    val handled = perform(activity, spec, action, mode, player)
                    if (handled) {
                        consumed.getOrPut(activity) { mutableSetOf() }.add(spec.code)
                    }
                    handled
                }
            }

            KeyEvent.ACTION_UP -> consumed[activity]?.remove(spec.code) == true
            else -> false
        }
    }

    private fun isDigitKey(code: Int): Boolean = code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9

    /** Kumandada sayi tusu yoksa kullanilan ekran tus takimi (varsayilan: mavi tus). */
    private fun openChannelPad(activity: Activity, player: Any) {
        val current = episodeNumber(player)
        val total = episodeCount(player)

        ChannelPad.show(activity, current, total) { target ->
            if (jumpDirect(activity, player, target)) return@show

            // Eski host: hedefe tek tek gidilir.
            val now = episodeNumber(player) ?: return@show
            if (target == now) {
                KeyOverlay.message(
                    activity,
                    activity.s(Str.RS_CHANNEL, label(target)),
                    activity.s(Str.RS_ALREADY_THERE),
                )
                return@show
            }
            step(activity, player, target - now)
        }
    }

    /**
     * Sayi tuslariyla kanal numarasi girisi.
     *
     * Basamaklar biriktirilir; ~1,4 saniye beklenince girilen numarali kanala
     * atlanir. Yalniz bolum/kanal listesi olan oynatida calisir, boylece arama
     * klavyesi gibi ekranlarda sayi tuslari host'a kalir.
     */
    private fun handleDigit(activity: Activity, event: KeyEvent, player: Any?): Boolean {
        if (player == null || isPlayerUiShowing(player)) return false

        return when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) {
                    if (digitBuffer.length >= MAX_DIGITS) digitBuffer = ""
                    digitOwner = activity
                    digitPlayer = player
                    digitBuffer += (event.keyCode - KeyEvent.KEYCODE_0).toString()
                    KeyOverlay.message(
                        activity,
                        activity.s(Str.RS_CHANNEL_NUMBER),
                        activity.s(Str.RS_WAITING, digitBuffer.padStart(3, '0')),
                    )
                    mainHandler.removeCallbacks(digitCommit)
                    mainHandler.postDelayed(digitCommit, DIGIT_TIMEOUT_MS)
                }
                true
            }

            KeyEvent.ACTION_UP -> true
            else -> false
        }
    }

    private fun commitDigits() {
        val buffer = digitBuffer
        val activity = digitOwner
        val player = digitPlayer
        digitBuffer = ""
        digitOwner = null
        digitPlayer = null

        if (buffer.isEmpty() || activity == null || player == null) return
        if (activity.isFinishing || activity.isDestroyed) return
        if (isPlayerUiShowing(player)) return

        val target = buffer.toIntOrNull() ?: return
        if (target <= 0) return

        val current = episodeNumber(player)
        if (current == null) {
            KeyOverlay.message(
                activity,
                activity.s(Str.RS_CHANNEL, label(target)),
                activity.s(Str.RS_NUMBER_UNREAD),
            )
            return
        }
        if (current == target) {
            KeyOverlay.message(
                activity,
                activity.s(Str.RS_CHANNEL, label(target)),
                activity.s(Str.RS_ALREADY_THERE),
            )
            return
        }

        // Hizli yol: host'un bolum listesinde dogrudan hedefe atla (sinir yok).
        if (jumpDirect(activity, player, target)) return

        // Eski host: kanallari tek tek gecmek gerekir.
        val distance = target - current
        if (distance > MAX_STEP_JUMP || distance < -MAX_STEP_JUMP) {
            KeyOverlay.message(
                activity,
                activity.s(Str.RS_CHANNEL, label(target)),
                activity.s(Str.RS_STEP_LIMIT, MAX_STEP_JUMP),
            )
            return
        }

        step(activity, player, distance)
    }

    /**
     * PlayerGeneratorViewModel.loadThisEpisode(index) ile hedef kanala tek adimda
     * gecer. Boylece 30 kanal siniri kalkar ve zapping beklemesiz olur.
     */
    private fun jumpDirect(activity: Activity, player: Any, target: Int): Boolean {
        val viewModel = readProperty(player, "viewModel") ?: return false
        val index = target - 1

        val total = episodeCount(player)
        if (total != null) {
            if (index >= total) {
                KeyOverlay.message(
                    activity,
                    activity.s(Str.RS_CHANNEL, label(target)),
                    activity.s(Str.RS_TOTAL, total),
                )
                return true
            }
            if (index < 0) return true
        }

        val method = viewModel.javaClass.methods.firstOrNull {
            it.name == "loadThisEpisode" && it.parameterCount == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType
        } ?: return false

        return try {
            method.invoke(viewModel, index)
            KeyOverlay.episodeChange(
                activity,
                activity.s(Str.RS_CHANNEL, label(target)),
            ) { episodeTitle(player) }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "loadThisEpisode failed", t)
            false
        }
    }

    /** Oynatilan listedeki toplam kanal/bolum sayisi (okunamazsa null). */
    private fun episodeCount(player: Any): Int? {
        val viewModel = readProperty(player, "viewModel") ?: return null
        val generator = readProperty(viewModel, "generator") ?: return null
        val videos = readProperty(generator, "videos") as? List<*> ?: return null
        return videos.size
    }

    /**
     * Eski host icin: her adimda sabit sure beklemek yerine bolum numarasinin
     * degismesini bekler; boylece gecisler host'un hiziyla sinirli kalir.
     */
    private fun step(activity: Activity, player: Any, distance: Int) {
        var remaining = distance

        fun arrived() {
            KeyOverlay.episodeChange(activity, activity.s(Str.RS_CHANNEL_SHORT)) {
                episodeTitle(player)
            }
        }

        fun next() {
            if (remaining == 0) {
                arrived()
                return
            }

            val before = episodeNumber(player)
            val forward = remaining > 0
            remaining += if (forward) -1 else 1
            if (!invokeEpisode(player, if (forward) "nextEpisode" else "prevEpisode")) {
                KeyOverlay.message(
                    activity,
                    activity.s(Str.RS_CHANNEL_SHORT),
                    activity.s(Str.RS_CHANNEL_FAIL),
                )
                return
            }

            waitForChange(activity, player, before) { changed ->
                if (!changed) {
                    KeyOverlay.message(
                        activity,
                        activity.s(Str.RS_CHANNEL_SHORT),
                        activity.s(Str.RS_CHANNEL_FAIL),
                    )
                    return@waitForChange
                }
                if (remaining == 0) {
                    arrived()
                } else {
                    mainHandler.postDelayed({ next() }, STEP_POLL_MS)
                }
            }
        }

        next()
    }

    /** Bolum numarasi [before] degerinden farkli olana kadar kisa araliklarla bakar. */
    private fun waitForChange(
        activity: Activity,
        player: Any,
        before: Int?,
        done: (Boolean) -> Unit,
    ) {
        val started = System.currentTimeMillis()

        fun poll() {
            if (activity.isFinishing || activity.isDestroyed) return

            val now = episodeNumber(player)
            if (before != null && now != null && now != before) {
                done(true)
                return
            }
            if (before == null) {
                // Numara okunamiyorsa eski davranisa don: sabit kisa bekleme.
                done(true)
                return
            }
            if (System.currentTimeMillis() - started > STEP_TIMEOUT_MS) {
                done(false)
                return
            }
            mainHandler.postDelayed({ poll() }, STEP_POLL_MS)
        }

        mainHandler.postDelayed({ poll() }, STEP_POLL_MS)
    }

    /** Oynatilan kanal/bolum numarasi (M3U tarafinda episode alani). */
    private fun episodeNumber(player: Any): Int? {
        val meta = readProperty(player, "currentMeta") ?: return null
        return (readProperty(meta, "episode") as? Number)?.toInt()
    }

    private fun label(number: Int): String = number.toString().padStart(3, '0')

    private fun perform(
        activity: Activity,
        spec: KeySpec,
        action: KeyAction,
        mode: KeyMode,
        player: Any?,
    ): Boolean {
        // Orijinal: tusu eklenti ele almaz, uygulamanin kendi davranisi calisir.
        if (action == KeyAction.ORIGINAL) return false

        if (action == KeyAction.FAVORITE) return toggleFavorite(activity, player)

        // Hesap secimi bir penceredir: yayin surerken de acilabilir.
        if (action == KeyAction.ACCOUNT) return showAccountSelect(activity)

        // Oynatıcı panelleri ve oynat/duraklat yalnız yayında anlamlıdır.
        if (action == KeyAction.EPISODE_LIST ||
            action == KeyAction.SOURCE ||
            action == KeyAction.TRACKS ||
            action == KeyAction.PLAY_PAUSE
        ) {
            if (player == null) {
                KeyOverlay.message(
                    activity,
                    activity.s(action.label).uppercase(),
                    activity.s(Str.RS_LIVE_ONLY),
                )
                return true
            }
            if (activity.isFinishing || activity.isDestroyed) return false
            return when (action) {
                KeyAction.EPISODE_LIST -> episodesOverlay(player)

                KeyAction.SOURCE -> playerPanel(player, "showMirrorsDialogue")

                KeyAction.TRACKS -> playerPanel(player, "showTracksDialogue")

                else -> togglePlayPause(activity, player)
            }
        }

        // Ekran tus takimi (sayisal kanal girisi): yalnizca oynatida anlamli.
        if (action == KeyAction.CHANNEL_PAD) {
            if (player == null) {
                KeyOverlay.message(
                    activity,
                    activity.s(Str.RS_CHANNEL_NUMBER),
                    activity.s(Str.RS_PAD_LIVE_ONLY),
                )
                return true
            }
            if (activity.isFinishing || activity.isDestroyed) return false
            runCatching { openChannelPad(activity, player) }
                .onFailure { Log.w(TAG, "Kanal tus takimi acilamadi", it) }
            return true
        }

        if (action.episode != null) {
            if (player == null) return false
            if (isDpad(spec) && isPlayerUiShowing(player)) return false

            val isPrev = action.episode == EpisodeDirection.PREV
            val label = activity.s(if (isPrev) Str.RS_PREV else Str.RS_NEXT)

            // 4.91-pre akışı: GeneratorPlayer.nextEpisode() -> viewModel.loadLinksNext().
            // Son/ilk bölümde boşa basmamak için önce hasNextEpisode()/hasPrevEpisode() sorulur.
            if (hasEpisode(player, isPrev) == false) {
                KeyOverlay.message(
                    activity,
                    label,
                    activity.s(if (isPrev) Str.RS_FIRST else Str.RS_LAST),
                )
                return true
            }

            val handled = invokeEpisode(player, if (isPrev) "prevEpisode" else "nextEpisode")
            if (handled) {
                // Bölüm adı host tarafında biraz sonra güncellenir; banner bunu bekler.
                KeyOverlay.episodeChange(activity, label) { episodeTitle(player) }
            }
            return handled
        }

        val destination = action.navId ?: return false

        // Video oynarken gezinme tuslari videoyu kazara kapatmasin.
        if (player != null) return false

        val handled = navigateTo(activity, destination)
        if (handled) {
            // Hangi tusa basildigini ve ne yaptigini kullaniciya bildir.
            toast(
                activity,
                "${spec.title(activity)} → ${activity.s(action.label)} (${activity.s(mode.label)})",
            )
        }
        return handled
    }

    /**
     * Hesap secme penceresi.
     *
     * Host'un kendi yardimcisi (AccountHelper.showAccountSelectLinear) cagrilir;
     * boylece hesap listesi, PIN ve hesap degistirme akisi uygulamanin kendi
     * kodundaki gibi calisir. Yardimci bulunamazsa normal hesap ekranina gidilir.
     */
    private fun showAccountSelect(activity: Activity): Boolean {
        val shown = runCatching {
            val helper = Class.forName("com.lagradost.cloudstream3.ui.account.AccountHelper")
            val instance = helper.getField("INSTANCE").get(null)
            helper.getMethod("showAccountSelectLinear", Activity::class.java)
                .invoke(instance, activity)
        }.isSuccess

        if (shown) return true
        return navigateTo(activity, "navigation_settings_account")
    }

    /**
     * Kanal/bölüm listesini host'un kendi ☰ tuşuyla aynı şekilde açar.
     *
     * FullScreenPlayer.showEpisodesOverlay() yalnız listeyi doldurur; paneli
     * görünür yapan, yayını duraklatan ve DPAD gezinmesini açan adım host'un
     * private toggleEpisodesOverlay(true) metodudur. O çağrılmadığı için eski
     * sürümde liste açılmıyor/içinde gezinilemiyordu.
     */
    private fun episodesOverlay(player: Any): Boolean {
        // Host da tek bölümlü içerikte listeyi açmaz; aynı davranış korunur.
        if (callFlag(player, "isThereEpisodes") == false) return false
        if (toggleHostEpisodes(player)) return true
        // Eski host: bayrak/metot yoksa en azından listeyi doldur.
        return playerPanel(player, "showEpisodesOverlay")
    }

    /** Host'un private toggleEpisodesOverlay(Boolean) metodunu çağırır. */
    private fun toggleHostEpisodes(player: Any): Boolean {
        var cls: Class<*>? = player.javaClass
        while (cls != null) {
            val method = cls.declaredMethods.firstOrNull {
                it.name == "toggleEpisodesOverlay" &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == Boolean::class.javaPrimitiveType
            }
            if (method != null) {
                return runCatching {
                    method.isAccessible = true
                    method.invoke(player, true)
                    true
                }.getOrElse {
                    Log.w(TAG, "toggleEpisodesOverlay failed", it)
                    false
                }
            }
            cls = cls.superclass
        }
        return false
    }

    /**
     * Oynatıcının kendi panellerini açar (kaynak seçimi, altyazı/ses).
     *
     * Başarısız olursa false döner; tuş host'a bırakılır, böylece eklenti
     * olmayan bir davranışı yutup "tuş çalışmıyor" durumuna yol açmaz.
     */
    private fun playerPanel(player: Any, methodName: String): Boolean {
        val method = player.javaClass.methods.firstOrNull {
            it.name == methodName && it.parameterCount == 0
        } ?: return false

        return runCatching { method.invoke(player); true }
            .getOrElse {
                Log.w(TAG, "$methodName failed", it)
                false
            }
    }

    /**
     * Yayında oynat/duraklat.
     *
     * Host'un kendi oynat-duraklat düğmesi tıklanır; böylece hem oynatıcı hem de
     * arayüzdeki simge güncellenir. Düğme yoksa PlayerView üzerindeki
     * playWhenReady değeri ters çevrilir.
     */
    private fun togglePlayPause(activity: Activity, player: Any): Boolean {
        val button = readProperty(player, "playerPausePlay") as? View
        if (button != null && runCatching { button.performClick() }.getOrDefault(false)) {
            return true
        }

        val view = readProperty(player, "playerView") as? View
        val inner = view?.let { readProperty(it, "player") }
        val playing = inner?.let { readProperty(it, "playWhenReady") as? Boolean }
        if (inner != null && playing != null) {
            val applied = runCatching {
                inner.javaClass.methods
                    .firstOrNull { it.name == "setPlayWhenReady" && it.parameterCount == 1 }
                    ?.invoke(inner, !playing)
            }.getOrNull()
            if (applied != null) return true
        }

        KeyOverlay.message(
            activity,
            activity.s(Str.ACT_PLAY_PAUSE).uppercase(),
            activity.s(Str.RS_PLAY_FAIL),
        )
        return true
    }

    /**
     * 4.91-pre (2dcc25c) icinde GeneratorPlayer guncel bolumu
     * `private val currentMeta get() = viewModel.state.generatorState?.meta` uzerinden tutar.
     * Meta bir ResultEpisode'dir; kullaniciya gosterilecek ad `name` alanindadir.
     */
    private fun episodeTitle(player: Any): String? {
        val meta = readProperty(player, "currentMeta")
            ?: listOf("currentEpisode", "episode", "currentEpisodeData")
                .firstNotNullOfOrNull { readProperty(player, it) }
            ?: return null

        val name = readProperty(meta, "name") as? String
        val header = readProperty(meta, "headerName") as? String
        return listOfNotNull(name, header, readProperty(meta, "title") as? String)
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
    }

    /** PlayerGeneratorViewModel.hasNextEpisode()/hasPrevEpisode(); bilinmiyorsa null. */
    private fun hasEpisode(player: Any, prev: Boolean): Boolean? {
        val viewModel = readProperty(player, "viewModel") ?: return null
        val methodName = if (prev) "hasPrevEpisode" else "hasNextEpisode"
        return callFlag(viewModel, methodName)
    }

    private fun callFlag(target: Any, methodName: String): Boolean? =
        runCatching {
            target.javaClass.methods
                .firstOrNull { it.name == methodName && it.parameterCount == 0 }
                ?.invoke(target) as? Boolean
        }.getOrNull()

    private fun readProperty(target: Any, name: String): Any? {
        val capitalized = name.replaceFirstChar { it.uppercase() }
        for (methodName in listOf("get$capitalized", "is$capitalized", name)) {
            runCatching { target.javaClass.getMethod(methodName).invoke(target) }
                .getOrNull()?.let { return it }
        }

        var cls: Class<*>? = target.javaClass
        while (cls != null) {
            for (methodName in listOf("get$capitalized", name)) {
                val method = runCatching { cls!!.getDeclaredMethod(methodName) }.getOrNull()
                if (method != null && method.parameterCount == 0) {
                    method.isAccessible = true
                    runCatching { method.invoke(target) }.getOrNull()?.let { return it }
                }
            }

            val field = runCatching { cls!!.getDeclaredField(name) }.getOrNull()
            if (field != null) {
                field.isAccessible = true
                return runCatching { field.get(target) }.getOrNull()
            }
            cls = cls.superclass
        }
        return null
    }

    private fun toast(activity: Activity, message: String) {
        runCatching {
            Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
        }
    }

    /** O an oynayan kanali favorilere ekler/cikarir; host'a islem birakilmaz. */
    private fun toggleFavorite(activity: Activity, player: Any?): Boolean {
        if (player == null) return false

        val data = M3UStore.currentChannel()
        if (data == null) {
            KeyOverlay.message(
                activity,
                activity.s(Str.RS_FAV),
                activity.s(Str.RS_FAV_NO_CHANNEL),
            )
            return true
        }

        val name = M3UStore.currentChannelName().orEmpty()
        val playing = episodeTitle(player)
        if (name.isNotEmpty() && playing != null && !playing.contains(name)) {
            KeyOverlay.message(
                activity,
                activity.s(Str.RS_FAV),
                activity.s(Str.RS_FAV_NOT_M3U),
            )
            return true
        }

        val added = runCatching { M3UStore.toggleFavorite(data) }.getOrNull()
        if (added == null) {
            KeyOverlay.message(
                activity,
                activity.s(Str.RS_FAV),
                activity.s(Str.RS_FAV_SAVE_FAIL),
            )
            return true
        }

        KeyOverlay.message(
            activity,
            activity.s(if (added) Str.RS_FAV_ADDED else Str.RS_FAV_REMOVED),
            name.ifBlank { activity.s(Str.RS_CHANNEL_FALLBACK) },
        )

        runCatching { APIHolder.initAll() }
        runCatching { MainActivity.reloadHomeEvent.invoke(true) }
        return true
    }

    private fun isDpad(spec: KeySpec): Boolean =
        spec.code == KeyEvent.KEYCODE_DPAD_UP || spec.code == KeyEvent.KEYCODE_DPAD_DOWN

    private fun invokeEpisode(fragment: Any, methodName: String): Boolean {
        val method = fragment.javaClass.methods.firstOrNull {
            it.name == methodName && it.parameterCount == 0
        } ?: return false

        return try {
            method.invoke(fragment)
            true
        } catch (t: InvocationTargetException) {
            val cause = t.targetException
            if (cause !is NotImplementedError) {
                Log.w(TAG, "$methodName failed", cause)
            }
            false
        } catch (t: Throwable) {
            Log.w(TAG, "$methodName failed", t)
            false
        }
    }

    private fun navigateTo(activity: Activity, destinationName: String): Boolean {
        val id = runCatching {
            activity.resources.getIdentifier(destinationName, "id", activity.packageName)
        }.getOrDefault(0)
        if (id == 0) return false

        val controller = findNavController(activity) ?: return false
        return try {
            controller.javaClass
                .getMethod("navigate", Integer.TYPE)
                .invoke(controller, id)
            true
        } catch (t: InvocationTargetException) {
            Log.w(TAG, "Navigation to $destinationName failed", t.targetException)
            false
        } catch (t: Throwable) {
            Log.w(TAG, "Navigation to $destinationName failed", t)
            false
        }
    }

    private fun findPlayerFragment(activity: Activity): Any? {
        val manager = supportFragmentManager(activity) ?: return null
        return findPlayerInManager(manager, 0)
    }

    private fun findPlayerInManager(manager: Any, depth: Int): Any? {
        if (depth > 10) return null

        val fragments = runCatching {
            manager.javaClass.getMethod("getFragments").invoke(manager) as? List<*>
        }.getOrNull() ?: return null

        var fallback: Any? = null
        for (fragment in fragments) {
            if (fragment == null) continue
            val name = fragment.javaClass.name

            if (hasEpisodeMethod(fragment) && isFragmentActive(fragment)) {
                if (name.contains("GeneratorPlayer")) return fragment
                if (name.contains("Player") &&
                    !name.contains("Result") &&
                    !name.contains("Trailer")
                ) {
                    fallback = fallback ?: fragment
                }
            }

            val childManager = runCatching {
                fragment.javaClass.getMethod("getChildFragmentManager").invoke(fragment)
            }.getOrNull()
            if (childManager != null) {
                findPlayerInManager(childManager, depth + 1)?.let { return it }
            }
        }

        return fallback
    }

    private fun findNavController(activity: Activity): Any? {
        val manager = supportFragmentManager(activity) ?: return null
        return findNavControllerIn(manager, 0)
    }

    private fun findNavControllerIn(manager: Any, depth: Int): Any? {
        if (depth > 10) return null

        val fragments = runCatching {
            manager.javaClass.getMethod("getFragments").invoke(manager) as? List<*>
        }.getOrNull() ?: return null

        for (fragment in fragments) {
            if (fragment == null) continue

            if (fragment.javaClass.name.contains("NavHostFragment")) {
                val controller = runCatching {
                    fragment.javaClass.getMethod("getNavController").invoke(fragment)
                }.getOrNull()
                if (controller != null) return controller
            }

            val childManager = runCatching {
                fragment.javaClass.getMethod("getChildFragmentManager").invoke(fragment)
            }.getOrNull()
            if (childManager != null) {
                findNavControllerIn(childManager, depth + 1)?.let { return it }
            }
        }

        return null
    }

    private fun supportFragmentManager(activity: Activity): Any? =
        runCatching {
            activity.javaClass.getMethod("getSupportFragmentManager").invoke(activity)
        }.getOrNull()

    private fun hasEpisodeMethod(fragment: Any): Boolean =
        fragment.javaClass.methods.any {
            (it.name == "prevEpisode" || it.name == "nextEpisode") && it.parameterCount == 0
        }

    private fun isFragmentActive(fragment: Any): Boolean {
        val visible = runCatching {
            fragment.javaClass.getMethod("isVisible").invoke(fragment) as? Boolean
        }.getOrNull() ?: true
        val resumed = runCatching {
            fragment.javaClass.getMethod("isResumed").invoke(fragment) as? Boolean
        }.getOrNull() ?: true
        return visible && resumed
    }

    /**
     * 4.91-pre: FullScreenPlayer.isUIShowing() kontrolleri, isDialogOpen() ise bolum
     * listesi/kalite gibi ust duzey panelleri bildirir. Ikisi de acikken DPAD bolum
     * degistirmemeli; host'un kendi odak gezinmesi calismali.
     */
    private fun isPlayerUiShowing(fragment: Any): Boolean {
        if (callFlag(fragment, "isUIShowing") == true) return true
        if (callFlag(fragment, "isDialogOpen") == true) return true
        // Kanal/bolum listesi acikken DPAD listeyi gezmeli, bolum degistirmemeli.
        return readProperty(fragment, "isShowingEpisodeOverlay") as? Boolean == true
    }

    private fun invoke(target: Any, method: java.lang.reflect.Method, args: Array<Any?>?): Any? {
        return try {
            method.invoke(target, *(args ?: emptyArray()))
        } catch (t: InvocationTargetException) {
            throw t.targetException
        }
    }

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
}
