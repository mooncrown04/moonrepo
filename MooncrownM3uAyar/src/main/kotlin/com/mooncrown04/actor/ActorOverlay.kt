package com.mooncrown04.actor

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Log
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.lagradost.cloudstream3.MainActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Oyuncu (aktor) ekrani.
 *
 * CloudStream'in detay sayfasinda oyuncu kartlari ActorAdaptor ile cizilir ve
 * orijinal kodda karta basmak (TV duzeninde) hicbir sey yapmaz. Bu nesne
 * kartlarin tiklamasini devralir:
 *
 *  - Normal basma : tam ekran filmografi penceresi (fotograf + biyografi +
 *                 filtreler + poster izgarasi). Postere basinca CloudStream
 *                 aramasi acilir.
 *  - Uzun basma   : oyuncu bilgisi (portre + biyografi), kucuk pencere.
 *
 * Veri once TMDB'den alinir; TMDB yanit vermezse IMDb yedegi devreye girer.
 *
 * Filmografi TMDB'nin combined_credits ucundan tek istekle, tam olarak alinir;
 * tur/dil/puan/kategori/yil/siralama filtreleri yerelde uygulanir. Veri kaynagi
 * olarak discover kullanilmaz, boylece sayfa siniri olmadan butun liste gelir.
 *
 * API anahtari ve IMDb uc adresleri eklentinin icinde sabittir; ayar ekrani
 * gerektirmez.
 */
object ActorOverlay {

    private const val TAG = "MooncrownActor"

    /**
     * Oyuncu adini ve resmini tutan view'larin kaynak kimlikleri.
     *
     * CloudStream'in cast_item.xml yerlesiminde kimlikler snake_case yazilir
     * (actor_name / actor_image); ViewBinding bunlari actorName / actorImage
     * alanlarina cevirir. Eklenti view'in kaynak adini okudugu icin iki yazim
     * da denenir, boylece surum farki olsa da kart bulunur.
     */
    private val NAME_IDS = listOf("actor_name", "actorName")
    private val IMAGE_IDS = listOf("actor_image", "actorImage")
    private const val SEARCH_ID = "navigation_search"
    private const val SEARCH_ARG = "search_query"

    private const val THROTTLE_MS = 500L
    private const val MAX_DEPTH = 40
    private const val CACHE_SIZE = 8

    private const val API = "https://api.themoviedb.org/3"
    private const val IMAGE = "https://image.tmdb.org/t/p/w185"
    private const val POSTER = "https://image.tmdb.org/t/p/w342"
    private const val USER_AGENT = "MooncrownPlugin/13 (CloudStream; actor filmography)"

    /**
     * Deneme icin gomulu TMDB anahtari. Simdilik burada; ileride ayarlardan
     * girilebilir yapilacak.
     */
    private const val TMDB_API_KEY = "500330721680edb6d5f7f12ba7cd9023"

    /**
     * IMDb yedegi. TMDB filmografisi alinamazsa ayni veriler IMDb'den okunur:
     * kisi kimligi IMDb oneri ucundan, biyografi/fotograf/filmografi ise IMDb
     * GraphQL'inden gelir.
     */
    private const val IMDB_SUGGEST_URL = "https://v3.sg.media-imdb.com/suggestion/x/"
    private const val IMDB_GRAPHQL_URL = "https://api.graphql.imdb.com/"
    private const val IMDB_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0 Safari/537.36"

    /** IMDb'de film/dizi sayilan yapim turleri. */
    private val IMDB_TYPES =
        setOf("movie", "short", "video", "tvMovie", "tvSeries", "tvMiniSeries", "tvSpecial", "tvShort")

    /** Once Turkce, biyografi bos gelirse Ingilizce denenir. */
    private val languages = listOf("tr-TR", "en-US")

    // Filtre sabitleri.
    private const val TYPE_ALL = 0
    private const val TYPE_MOVIE = 1
    private const val TYPE_TV = 2

    private const val SORT_POPULAR = 0
    private const val SORT_RATED = 1
    private const val SORT_NEWEST = 2
    private const val SORT_OLDEST = 3
    private const val SORT_AZ = 4

    private val handler = Handler(Looper.getMainLooper())
    private val lastScan = WeakHashMap<Activity, Long>()
    private val idNames = HashMap<Int, String?>()
    private val idCache = HashMap<String, Int>()
    private val people = LinkedHashMap<String, PersonInfo>()
    private val genreCache = HashMap<String, List<Pair<Int, String>>>()
    private val posterCache = LruCache<String, Bitmap>(64)
    private val posterPool = Executors.newFixedThreadPool(4)

    private var dialog: Dialog? = null
    private var requestToken = 0

    // ------------------------------------------------------------------ kartlar

    /**
     * Acik ekrandaki oyuncu kartlarina kendi tiklamamizi kurar. Her yerlesim
     * degisiminde ve birkac saniyede bir cagrilir; bu yuzden hem frekans
     * sinirlidir hem de islem zararsizdir.
     */
    fun applyTo(activity: Activity): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false

        val now = System.currentTimeMillis()
        val last = lastScan[activity]
        if (last != null && now - last < THROTTLE_MS) return false
        lastScan[activity] = now

        val root = activity.window?.decorView as? ViewGroup ?: return false
        val found = ArrayList<CastCard>()

        runCatching { collect(root, found, 0) }
            .onFailure { Log.d(TAG, "Oyuncu kartlari taranamadi: ${it.message}") }

        for (card in found) attach(activity, card)
        return found.isNotEmpty()
    }

    fun forget(activity: Activity) {
        lastScan.remove(activity)
        if (dialog?.isShowing != true) dialog = null
    }

    /** Bir oyuncu karti: tiklamayi devralacagimiz kok view ve oyuncu adi. */
    private class CastCard(val root: View, val name: String)

    private fun collect(view: View, out: MutableList<CastCard>, depth: Int) {
        if (depth > MAX_DEPTH) return

        if (view is TextView && nameOf(view)?.let { it in NAME_IDS } == true) {
            val name = cleanName(view.text?.toString())
            if (name.isNotEmpty()) {
                val root = itemRoot(view)
                if (root != null) out.add(CastCard(root, name))
            }
        }

        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                collect(view.getChildAt(index), out, depth + 1)
            }
        }
    }

    /** Oyuncu adi TextView'inin bulundugu liste ogesinin kok view'i. */
    private fun itemRoot(view: View): View? {
        var current: View = view
        var fallback: View? = null
        var depth = 0

        while (depth < 12) {
            val parent = current.parent as? View ?: break
            if (parent.javaClass.name.endsWith("RecyclerView")) return current
            if (parent.javaClass.name.endsWith("CardView") && fallback == null) fallback = parent
            current = parent
            depth++
        }

        return fallback ?: (view.parent as? View)
    }

    private fun attach(activity: Activity, card: CastCard) {
        if (activity.isFinishing || activity.isDestroyed) return

        val photo = photoOf(card.root)

        // Normal basma: tam ekran filmografi penceresi (filtreler + posterler).
        card.root.setOnClickListener {
            show(activity, card.name, photo)
        }

        // Uzun basma: yalnizca fotograf + biyografi (kucuk pencere).
        card.root.setOnLongClickListener {
            showInfo(activity, card.name, photo)
            true
        }

        Log.d(TAG, "Oyuncu kartı bağlandı: ${card.name}")
    }

    private fun photoOf(root: View): Drawable? {
        for (name in IMAGE_IDS) {
            val id = idOf(root, name)
            if (id == 0) continue
            val drawable = runCatching {
                root.findViewById<ImageView>(id)?.drawable
            }.getOrNull()
            if (drawable != null) return drawable
        }
        return null
    }

    private fun nameOf(view: View): String? {
        val id = view.id
        if (id == View.NO_ID) return null

        synchronized(idNames) {
            if (idNames.containsKey(id)) return idNames[id]
        }

        val name = runCatching { view.resources.getResourceEntryName(id) }.getOrNull()
        synchronized(idNames) { idNames[id] = name }
        return name
    }

    /**
     * getIdentifier pahali bir kaynak aramasi; tarama 0,5 saniyede bir calistigi
     * icin sonuc ad basina bir kez aranip saklanir.
     */
    private fun idOf(view: View, name: String): Int {
        synchronized(idCache) { if (idCache.containsKey(name)) return idCache[name] ?: 0 }

        val id = runCatching {
            view.resources.getIdentifier(name, "id", view.context.packageName)
        }.getOrDefault(0)

        synchronized(idCache) { idCache[name] = id }
        return id
    }

    /**
     * Oyuncu adini listeleme icin sadelestirir: bazi saglayicilar ada rol
     * bilgisi ekliyor ("Ad Soyad (rol)") ya da basina etiket koyuyor.
     */
    private fun cleanName(raw: String?): String {
        var name = raw?.trim().orEmpty()
        if (name.isEmpty()) return name

        name = name.replace(Regex("\\s*\\(.*\\)\\s*$"), "")
        name = name.replace(Regex("^(oyuncu|actor|cast)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE), "")
        return name.trim()
    }

    // ------------------------------------------------------------------ pencereler

    private fun show(activity: Activity, name: String, photo: Drawable?) {
        if (activity.isFinishing || activity.isDestroyed) return

        dialog?.let { if (it.isShowing) it.dismiss() }
        val myToken = ++requestToken

        val screen = FilmographyWindow(activity, name, photo)

        // Tam ekran icin AlertDialog degil, tam ekran temali bir Dialog
        // kullanilir: TV'lerde AlertDialog sabit genislikli bir kutu olarak
        // aciliyor ve posterler dar bir alanda kaliyordu.
        val alert = Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar)
        runCatching { alert.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE) }
        alert.setContentView(screen.build())
        alert.setCanceledOnTouchOutside(false)

        alert.setOnDismissListener {
            screen.stop()
            if (dialog === alert) dialog = null
            if (requestToken == myToken) requestToken++
        }

        alert.setOnShowListener { fullscreen(alert) }
        runCatching {
            alert.window?.setBackgroundDrawable(ColorDrawable(screen.backgroundColor))
        }
        alert.show()
        fullscreen(alert)

        screen.attach(alert)
        screen.start()
        dialog = alert
    }

    /**
     * Pencereyi gercekten tam ekran yapar: hem pencere olcusu hem de sistem
     * cubuklari zorlanir. Bazi TV cihazlari show() sonrasinda pencereyi yeniden
     * olceklendirdigi icin bir kare sonra bir kez daha uygulanir.
     */
    private fun fullscreen(dialog: Dialog) {
        val apply = {
            runCatching {
                val window = dialog.window
                if (window != null) {
                    val attributes = window.attributes
                    attributes.width = WindowManager.LayoutParams.MATCH_PARENT
                    attributes.height = WindowManager.LayoutParams.MATCH_PARENT
                    attributes.dimAmount = 0f
                    window.attributes = attributes
                    window.setLayout(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT,
                    )
                    window.decorView.systemUiVisibility = (
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                            View.SYSTEM_UI_FLAG_FULLSCREEN or
                            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        )
                }
            }
        }

        apply()
        handler.postDelayed({ if (dialog.isShowing) apply() }, 300)
    }

    /** Kisa basma: portre + biyografi (kucuk pencere, ActorInfoDialog karsiligi). */
    private fun showInfo(activity: Activity, name: String, photo: Drawable?) {
        if (activity.isFinishing || activity.isDestroyed) return

        val primary = themeColor(activity, android.R.attr.textColorPrimary, Color.WHITE)
        val secondary = themeColor(activity, android.R.attr.textColorSecondary, Color.GRAY)
        val accent = themeColor(activity, android.R.attr.colorAccent, Color.parseColor("#FDB912"))

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(activity, 16), dp(activity, 16), dp(activity, 16), dp(activity, 8))
        }

        val portrait = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(activity, blend(accent, 0.30f), 8)
            if (photo != null) setImageDrawable(photo)
        }
        row.addView(
            portrait,
            LinearLayout.LayoutParams(dp(activity, 100), dp(activity, 150))
                .apply { rightMargin = dp(activity, 16) },
        )

        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            isFocusable = true
            isFocusableInTouchMode = true
        }
        val bio = TextView(activity).apply {
            text = "Oyuncu bilgisi yükleniyor…"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(primary)
            setLineSpacing(dp(activity, 2).toFloat(), 1f)
        }
        scroll.addView(bio)
        row.addView(
            scroll,
            LinearLayout.LayoutParams(0, dp(activity, 240), 1f),
        )

        val alert = AlertDialog.Builder(activity)
            .setTitle(name)
            .setView(row)
            .setPositiveButton("Kapat", null)
            .create()
        alert.show()
        runCatching { alert.window?.setLayout((activity.resources.displayMetrics.widthPixels * 0.9f).roundToInt(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT) }

        val cached = people[name]
        if (cached != null) {
            bio.text = actorInfoText(cached)
            if (photo == null) loadInto(portrait, cached.photoUrl)
            return
        }

        Thread {
            val loaded = runCatching { fetchPerson(name) }
                .getOrElse { PersonLoaded(null, "Beklenmeyen hata: ${it.message}") }
            handler.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                if (!alert.isShowing) return@post

                val info = loaded.person
                if (info == null) {
                    bio.setTextColor(secondary)
                    bio.text = loaded.error ?: "TMDB'de bu oyuncu bulunamadı."
                } else {
                    bio.text = actorInfoText(info)
                    if (photo == null) loadInto(portrait, info.photoUrl)
                }
            }
        }.start()
    }

    private fun loadInto(view: ImageView, url: String?) {
        if (url.isNullOrBlank()) return
        Thread {
            val bitmap = runCatching { downloadBitmap(url) }.getOrNull() ?: return@Thread
            handler.post { view.setImageBitmap(bitmap) }
        }.start()
    }

    /** Filmografi penceresinin tum gorunumu ve durumu. */
    private class FilmographyWindow(
        private val activity: Activity,
        private val actorName: String,
        private val photo: Drawable?,
    ) {
        private val primary = themeColor(activity, android.R.attr.textColorPrimary, Color.WHITE)
        private val secondary = themeColor(activity, android.R.attr.textColorSecondary, Color.GRAY)
        private val accent = themeColor(activity, android.R.attr.colorAccent, Color.parseColor("#FDB912"))

        /** Tam ekran pencerenin arka plani (tema arka plani). */
        val backgroundColor = themeColor(
            activity,
            android.R.attr.colorBackground,
            Color.parseColor("#1B0A10"),
        )

        private val filters = Filters()

        private lateinit var alert: Dialog
        private lateinit var nameView: TextView
        private lateinit var photoView: ImageView
        private lateinit var bioView: TextView
        private lateinit var grid: GridView
        private lateinit var loading: ProgressBar
        private lateinit var status: TextView
        private lateinit var retry: TextView

        private val chips = LinkedHashMap<String, TextView>()
        private val adapter = CardAdapter()

        /** Kumandayla secili kart (izgara odagi kendi uzerinde tutar). */
        private var selectedCard: View? = null

        /** Ayni yapimin iki kez acilmasini engeller. */
        private var opening = false

        /** Izgara secimi degistiginde kart cercevesini tazeler. */
        private val selectionListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                if (view === selectedCard) return

                selectedCard?.let { old ->
                    old.background = cardBackground()
                    old.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                }

                selectedCard = view
                view?.let { new ->
                    new.background = selectedCardBackground()
                    new.animate().scaleX(1.05f).scaleY(1.05f).setDuration(120).start()
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                selectedCard?.let { old ->
                    old.background = cardBackground()
                    old.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                }
                selectedCard = null
            }
        }

        private var person: PersonInfo? = null
        private var credits: List<Title> = emptyList()
        private var availableGenres: List<String> = emptyList()
        private var hasLoaded = false
        private var failed = false
        private var generation = 0

        /** Poster yuksekligi; ekrana sigacak sekilde hesaplanir. */
        private var posterHeight = 0

        /** Poster boyunun hesaplandigi izgara yuksekligi. */
        private var measuredHeight = 0

        fun build(): View {
            val root = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(backgroundColor)
                clipChildren = false
                clipToPadding = false
                setPadding(dp(activity, 26), dp(activity, 14), dp(activity, 26), dp(activity, 8))
            }

            // ---- baslik
            val header = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            nameView = TextView(activity).apply {
                text = actorName
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(accent)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            header.addView(nameView)

            val close = TextView(activity).apply {
                text = "Kapat"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(chipTextColors())
                setPadding(dp(activity, 16), dp(activity, 8), dp(activity, 16), dp(activity, 8))
                background = chipBackground()
                isFocusable = true
                isFocusableInTouchMode = true
                setOnClickListener { alert.dismiss() }
            }
            header.addView(close)
            root.addView(header)

            // ---- fotograf + biyografi
            val infoRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(activity, 10), 0, dp(activity, 4))
            }

            photoView = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = rounded(activity, blend(accent, 0.30f), 8)
                if (photo != null) setImageDrawable(photo)
                visibility = if (photo != null) View.VISIBLE else View.GONE
            }
            infoRow.addView(
                photoView,
                LinearLayout.LayoutParams(dp(activity, 110), dp(activity, 165))
                    .apply { rightMargin = dp(activity, 18) },
            )

            // Biyografi, referans yerlesimdeki gibi sabit yukseklikte kaydirilabilir
            // bir alanda gosterilir; kumandayla odaklanip asagi-yukari kaydirilir.
            val bioScroll = ScrollView(activity).apply {
                isFillViewport = true
                isFocusable = true
                isFocusableInTouchMode = true
                clipToPadding = false
                // Odak bu alana geldiginde cerceve gorunur; boylece kumandayla
                // nerede oldugumuz belli olur.
                background = focusFrame()
                setPadding(dp(activity, 6), dp(activity, 6), dp(activity, 6), dp(activity, 6))
                layoutParams = LinearLayout.LayoutParams(0, dp(activity, 130), 1f)
            }

            bioView = TextView(activity).apply {
                text = "Biyografi yükleniyor…"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(if (photo != null) primary else secondary)
                setLineSpacing(dp(activity, 2).toFloat(), 1f)
            }
            bioScroll.addView(
                bioView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
            infoRow.addView(bioScroll)
            root.addView(infoRow)

            // ---- filtre cubugu
            val filterScroll = HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
            }
            val filterBar = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(activity, 6), 0, dp(activity, 6))
            }
            chips["type"] = filterChip("Tür") { pickType() }
            chips["language"] = filterChip("Dil") { pickLanguage() }
            chips["rating"] = filterChip("Puan") { pickRating() }
            chips["genres"] = filterChip("Kategori") { pickGenres() }
            chips["year"] = filterChip("Yıl") { pickYear() }
            chips["sort"] = filterChip("Sıralama") { pickSort() }
            chips["reset"] = filterChip("Sıfırla") { resetFilters() }
            for (chip in chips.values) filterBar.addView(chip)
            filterScroll.addView(filterBar)
            root.addView(filterScroll)
            renderChips()

            // ---- izgara
            val gridHolder = FrameLayout(activity)
            grid = GridView(activity).apply {
                id = View.generateViewId()
                numColumns = 6
                horizontalSpacing = dp(activity, 10)
                verticalSpacing = dp(activity, 10)
                stretchMode = GridView.STRETCH_COLUMN_WIDTH
                clipToPadding = false
                clipChildren = false
                // Varsayilan kutu secimi yerine kartin kendi cercevesi.
                selector = ColorDrawable(Color.TRANSPARENT)
                setPadding(0, dp(activity, 6), 0, dp(activity, 6))
                // TV'de kumanda gezinmesi izgaranin kendi secimi uzerinden yurur.
                // Kartlar odaklanabilir oldugunda odak bir kartta kilitli kaliyor
                // ve filmler arasinda gezilemiyordu; izgara odagi kendi uzerinde
                // tutunca yon tuslari posterleri tek tek dolasir, OK secili yapimi
                // acar.
                isFocusable = true
                isFocusableInTouchMode = true
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                adapter = this@FilmographyWindow.adapter
                onItemSelectedListener = selectionListener
                setOnItemClickListener { _, _, position, _ ->
                    pick(this@FilmographyWindow.adapter.items.getOrNull(position))
                }
            }
            gridHolder.addView(
                grid,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )

            // Kumanda gezinme sirasi: filtre cipleri / kapat -> posterler.
            close.nextFocusDownId = grid.id
            chips.values.forEach { chip -> chip.nextFocusDownId = grid.id }
            grid.nextFocusUpId = chips["type"]?.id ?: View.NO_ID

            loading = ProgressBar(activity).apply {
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(dp(activity, 40), dp(activity, 40))
                    .apply { gravity = Gravity.CENTER }
            }
            gridHolder.addView(loading)

            status = TextView(activity).apply {
                text = ""
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(activity, 60))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(secondary)
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { gravity = Gravity.CENTER }
            }
            gridHolder.addView(status)

            retry = TextView(activity).apply {
                text = "Yeniden dene"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(chipTextColors())
                setPadding(dp(activity, 20), dp(activity, 10), dp(activity, 20), dp(activity, 10))
                background = chipBackground()
                isFocusable = true
                isFocusableInTouchMode = true
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { gravity = Gravity.CENTER }
                setOnClickListener { load() }
            }
            gridHolder.addView(retry)

            root.addView(
                gridHolder,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f,
                ),
            )

            return root
        }

        fun attach(dialog: Dialog) {
            alert = dialog
            // Pencere tam ekran acildiktan sonra izgaranin gercek olcusu
            // bilinir; poster boyu buna gore hesaplanir.
            grid.post { measureGrid() }

            // Pencere tam oturmadan ilk olcum sifir yukseklikle yapilabilir;
            // gercek yukseklik gelince poster boyu bir kez daha hesaplanir.
            handler.postDelayed({
                if (alert.isShowing && grid.width > 0 && grid.height > measuredHeight) {
                    measureGrid()
                }
            }, 350)
        }

        /**
         * Sutun sayisini ve poster yuksekligini ekrana gore hesaplar.
         *
         * Onceden poster boyu yalnizca genislige gore buyutuluyordu; yukseklik
         * yetmedigi icin satirlarin altlari kesiliyordu. Simdi bir satirin
         * tamami (poster + baslik) gorunur alana sigacak sekilde sinirlanir.
         */
        private fun measureGrid() {
            val width = grid.width
            if (width <= 0) return

            val height = if (grid.height > 0) grid.height else dp(activity, 360)
            measuredHeight = grid.height
            val spacing = grid.horizontalSpacing
            val titleBlock = dp(activity, 46) // baslik satiri + kart dolgusu
            val maxPosterHeight = (height - titleBlock - grid.verticalSpacing)
                .coerceAtLeast(dp(activity, 120))

            var columns = (width / dp(activity, 210)).coerceIn(2, 6)
            var cell = (width - spacing * (columns - 1)) / columns

            // Poster gorunur alana sigmiyorsa sutun eklenir: poster kuculur,
            // satir tam gorunur.
            while (columns < 6 && cell * 1.5f > maxPosterHeight) {
                columns++
                cell = (width - spacing * (columns - 1)) / columns
            }

            if (columns != grid.numColumns) grid.numColumns = columns

            posterHeight = minOf((cell * 1.5f).toInt(), maxPosterHeight)
                .coerceAtLeast(dp(activity, 110))

            adapter.notifyDataSetChanged()
            grid.post { focusFirstCard() }
        }

        /**
         * Odagi izgaraya (ilk postere) verir. Baska bir oge odakliysa
         * dokunulmaz: filtre degistirirken odak cipte kalir.
         */
        private fun focusFirstCard() {
            if (grid.visibility != View.VISIBLE || grid.childCount == 0) return

            // Baska bir oge (cip, biyografi, kapat) odakliysa dokunulmaz; filtre
            // degistirirken odak cipte kalir.
            val focused = grid.rootView.findFocus()
            if (focused != null && focused !== grid) return

            if (grid.selectedItemPosition < 0) grid.setSelection(0)
            grid.requestFocus()
        }

        /** Secilen yapimi arar: pencere kapanir, CloudStream aramasi acilir. */
        private fun pick(title: Title?) {
            if (title == null || opening) return
            opening = true
            alert.dismiss()
            openSearch(activity, title.name)
        }

        fun start() {
            person = people[actorName]
            val known = person
            if (known != null) {
                fillPerson(known)
                load()
            } else {
                bioView.text = "TMDB'de oyuncu aranıyor…"
                loadPerson()
            }
        }

        fun stop() {
            generation++
        }

        // ---------------------------------------------------------- kisi

        private fun loadPerson() {
            val gen = generation
            Thread {
                val loaded = runCatching { fetchPerson(actorName) }
                    .getOrElse { PersonLoaded(null, "Beklenmeyen hata: ${it.message}") }

                handler.post {
                    if (gen != generation) return@post
                    if (!alert.isShowing) return@post

                    val info = loaded.person
                    if (info != null) {
                        person = info
                        fillPerson(info)
                        load()
                    } else {
                        bioView.text = loaded.error ?: "TMDB'de bu oyuncu bulunamadı."
                        bioView.setTextColor(secondary)
                        showStatus("Filmografi alınamadı", retryVisible = true)
                    }
                }
            }.start()
        }

        private fun fillPerson(info: PersonInfo) {
            nameView.text = info.name.ifBlank { actorName }
            bioView.setTextColor(primary)
            bioView.text = actorBio(info)
            if (photo == null) loadPhoto(info.photoUrl)
        }

        private fun loadPhoto(url: String?) {
            if (url.isNullOrBlank()) return

            Thread {
                val bitmap = runCatching { downloadBitmap(url) }.getOrNull() ?: return@Thread
                handler.post {
                    if (activity.isFinishing || activity.isDestroyed) return@post
                    if (!alert.isShowing) return@post
                    photoView.setImageBitmap(bitmap)
                    photoView.visibility = View.VISIBLE
                }
            }.start()
        }

        // ---------------------------------------------------------- filmografi

        /**
         * Filmografiyi tek istekte (combined_credits) yukler. Liste tamdir;
         * filtreler bu listenin uzerinde yerelde calisir.
         */
        private fun load() {
            val info = person ?: return

            generation++
            val gen = generation
            hasLoaded = false
            failed = false
            credits = emptyList()
            availableGenres = emptyList()
            adapter.items.clear()
            adapter.notifyDataSetChanged()
            loading.visibility = View.VISIBLE
            status.visibility = View.GONE
            retry.visibility = View.GONE

            Thread {
                var list = runCatching { fetchCredits(info.personId) }.getOrNull()

                // TMDB filmografisi gelmezse (anahtar, limit ya da servis
                // sorunu) IMDb yedegi denenir.
                if (list == null) {
                    val imdbId = info.imdbId ?: findImdbNameId(actorName)
                    if (imdbId != null) {
                        list = runCatching { fetchImdbCredits(imdbId) }
                            .onFailure { Log.d(TAG, "IMDb yedeği başarısız: ${it.message}") }
                            .getOrNull()
                    }
                }

                handler.post {
                    if (gen != generation) return@post
                    loading.visibility = View.GONE

                    if (list == null) {
                        failed = true
                        showStatus("Filmografi yüklenemedi", retryVisible = true)
                        return@post
                    }

                    credits = list
                    availableGenres = list.asSequence()
                        .flatMap { it.genres.asSequence() }
                        .filter { it.isNotBlank() }
                        .distinct()
                        .sorted()
                        .toList()

                    // Secili kategoriler yeni listede yoksa dusurulur.
                    filters.genres = filters.genres
                        .filter { selected -> availableGenres.any { it.equals(selected, true) } }
                        .toSet()

                    hasLoaded = true
                    renderChips()
                    applyFilter()
                }
            }.start()
        }

        /** Secili filtreleri uygular ve izgarayi tazeler. */
        private fun applyFilter() {
            if (!hasLoaded) return

            val yearFrom = filters.yearFrom
            val yearTo = filters.yearTo
            val language = filters.language?.lowercase(Locale.US)

            var list = when (filters.type) {
                TYPE_MOVIE -> credits.filter { !it.tv }
                TYPE_TV -> credits.filter { it.tv }
                else -> credits
            }

            list = list.filter { title ->
                filters.rating <= 0 || title.rating >= filters.rating
            }

            if (language != null) {
                list = list.filter { title ->
                    val own = title.language?.lowercase(Locale.US)
                    own != null && (own == language || own.startsWith(language))
                }
            }

            if (yearFrom != null) list = list.filter { (it.year ?: 0) >= yearFrom }
            if (yearTo != null) list = list.filter { (it.year ?: 0) in 1..yearTo }

            if (filters.genres.isNotEmpty()) {
                list = list.filter { title ->
                    title.genres.any { tag ->
                        filters.genres.any { selected -> tag.equals(selected, ignoreCase = true) }
                    }
                }
            }

            list = when (filters.sort) {
                SORT_NEWEST -> list.sortedWith(
                    compareByDescending<Title> { it.year ?: 0 }.thenBy { it.name }
                )
                SORT_OLDEST -> list.sortedWith(
                    compareBy<Title> { it.year ?: Int.MAX_VALUE }.thenBy { it.name }
                )
                SORT_RATED -> list.sortedWith(
                    compareByDescending<Title> { it.rating }.thenBy { it.name }
                )
                SORT_AZ -> list.sortedBy { it.name.lowercase(Locale.getDefault()) }
                else -> list
            }

            adapter.items.clear()
            adapter.items.addAll(list)
            adapter.notifyDataSetChanged()

            grid.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
            if (list.isEmpty()) {
                showStatus(
                    if (credits.isEmpty()) "Filmografi bulunamadı" else "Bu filtrelerle yapım bulunamadı",
                    retryVisible = false,
                )
            } else {
                status.visibility = View.GONE
                retry.visibility = View.GONE
            }

            renderChips()
            grid.post { focusFirstCard() }
        }

        private fun showStatus(message: String, retryVisible: Boolean) {
            status.text = message
            status.visibility = View.VISIBLE
            retry.visibility = if (retryVisible) View.VISIBLE else View.GONE
            loading.visibility = View.GONE
        }

        // ---------------------------------------------------------- filtreler

        private fun filterChip(label: String, onClick: () -> Unit): TextView =
            TextView(activity).apply {
                id = View.generateViewId()
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(chipTextColors())
                setPadding(dp(activity, 14), dp(activity, 7), dp(activity, 14), dp(activity, 7))
                background = chipBackground()
                isFocusable = true
                isFocusableInTouchMode = true
                setOnClickListener { onClick() }
                val params = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                params.rightMargin = dp(activity, 6)
                layoutParams = params
            }

        private fun renderChips() {
            chips["type"]?.text = when (filters.type) {
                TYPE_MOVIE -> "Film ▾"
                TYPE_TV -> "Dizi ▾"
                else -> "Tümü ▾"
            }
            chips["language"]?.text = languageLabel(filters.language) + " ▾"
            chips["rating"]?.text =
                if (filters.rating <= 0) "Puan: Tümü ▾" else "Puan: ${filters.rating}+ ▾"
            chips["genres"]?.text = if (filters.genres.isEmpty()) {
                "Kategori ▾"
            } else {
                "Kategori: ${filters.genres.size} ▾"
            }
            chips["year"]?.text = yearLabel(filters.yearFrom, filters.yearTo) + " ▾"
            chips["sort"]?.text = sortLabel(filters.sort) + " ▾"
            chips["reset"]?.visibility = if (filters.isDefault) View.GONE else View.VISIBLE
        }

        private fun resetFilters() {
            filters.reset()
            renderChips()
            applyFilter()
        }

        private fun pickType() {
            val labels = arrayOf("Tümü", "Film", "Dizi")
            pickOne("Tür", labels, filters.type) {
                filters.type = it
                applyFilter()
            }
        }

        private fun pickLanguage() {
            val codes = arrayOf<String?>(null, "tr", "en", "de", "ru", "az")
            val labels = codes.map { languageLabel(it) }.toTypedArray()
            pickOne("Özgün dil", labels, codes.indexOf(filters.language).coerceAtLeast(0)) {
                filters.language = codes[it]
                applyFilter()
            }
        }

        private fun pickRating() {
            val values = intArrayOf(0, 5, 6, 7, 8, 9)
            val labels = values.map { if (it == 0) "Tümü" else "$it+" }.toTypedArray()
            pickOne("En düşük puan", labels, values.indexOf(filters.rating).coerceAtLeast(0)) {
                filters.rating = values[it]
                applyFilter()
            }
        }

        private fun pickSort() {
            val labels = (0..4).map { sortLabel(it) }.toTypedArray()
            pickOne("Sıralama", labels, filters.sort) {
                filters.sort = it
                applyFilter()
            }
        }

        private fun pickGenres() {
            if (availableGenres.isEmpty()) {
                Toast.makeText(activity, "Bu oyuncu için kategori yok", Toast.LENGTH_SHORT).show()
                return
            }

            val options = availableGenres
            val pending = filters.genres.toMutableSet()
            val checked = options.map { anyMatch(pending, it) }.toBooleanArray()

            val picker = AlertDialog.Builder(activity)
                .setTitle("Kategori")
                .setMultiChoiceItems(options.toTypedArray(), checked) { _, which, isChecked ->
                    val name = options[which]
                    if (isChecked) pending.add(name)
                    else pending.removeAll { it.equals(name, ignoreCase = true) }
                }
                .setPositiveButton("Uygula") { _, _ ->
                    filters.genres = pending
                    applyFilter()
                }
                .setNegativeButton("İptal", null)
                .setNeutralButton("Temizle", null)
                .create()

            picker.show()
            picker.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                pending.clear()
                for (index in options.indices) picker.listView.setItemChecked(index, false)
            }
        }

        private fun anyMatch(set: Set<String>, value: String): Boolean =
            set.any { it.equals(value, ignoreCase = true) }

        private fun pickYear() {
            val year = Calendar.getInstance().get(Calendar.YEAR)
            val ranges = arrayOf(
                null to null,
                year to year,
                (year - 1) to (year - 1),
                2020 to 2029,
                2015 to 2019,
                2010 to 2019,
                2000 to 2009,
                1990 to 1999,
                1980 to 1989,
                1970 to 1979,
            )

            val labels = ranges.map { yearLabel(it.first, it.second) }.toMutableList()
            labels.add("Özel aralık…")

            val current = ranges.indexOfFirst {
                it.first == filters.yearFrom && it.second == filters.yearTo
            }

            pickOne("Yıl", labels.toTypedArray(), if (current >= 0) current else 0) { which ->
                if (which >= ranges.size) {
                    pickCustomYear()
                } else {
                    filters.yearFrom = ranges[which].first
                    filters.yearTo = ranges[which].second
                    applyFilter()
                }
            }
        }

        private fun pickCustomYear() {
            val years: List<Int?> = listOf(null) +
                (Calendar.getInstance().get(Calendar.YEAR) downTo 1960).toList()
            val labels = years.map { it?.toString() ?: "Tümü" }.toTypedArray()

            pickOne(
                "Başlangıç yılı",
                labels,
                years.indexOf(filters.yearFrom).takeIf { it >= 0 } ?: 0,
            ) { fromIndex ->
                val from = years[fromIndex]
                pickOne(
                    "Bitiş yılı",
                    labels,
                    years.indexOf(filters.yearTo).takeIf { it >= 0 } ?: 0,
                ) { toIndex ->
                    var start = from
                    var end = years[toIndex]
                    if (start != null && end != null && start > end) {
                        val temp = start
                        start = end
                        end = temp
                    }
                    filters.yearFrom = start
                    filters.yearTo = end
                    applyFilter()
                }
            }
        }

        private fun pickOne(
            title: String,
            labels: Array<String>,
            selected: Int,
            onPick: (Int) -> Unit,
        ) {
            AlertDialog.Builder(activity)
                .setTitle(title)
                .setSingleChoiceItems(labels, selected) { picker, which ->
                    picker.dismiss()
                    onPick(which)
                }
                .setNegativeButton("İptal", null)
                .show()
        }

        // ---------------------------------------------------------- izgara

        private inner class CardAdapter : BaseAdapter() {
            val items = ArrayList<Title>()

            override fun getCount(): Int = items.size
            override fun getItem(position: Int): Any = items[position]
            override fun getItemId(position: Int): Long = position.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val card: LinearLayout
                val holder: Holder

                if (convertView == null) {
                    card = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        isFocusable = true
                        isFocusableInTouchMode = true
                        setPadding(dp(activity, 3), dp(activity, 3), dp(activity, 3), dp(activity, 3))
                        // Kart odaklanmaz; secim izgaranin kendisindedir (TV'de
                        // odak satirlar arasinda ilerleyebilsin diye). Secili
                        // kartin cercevesi selectionListener'da boyanir.
                        isFocusable = false
                        isFocusableInTouchMode = false
                        background = cardBackground()
                    }

                    // Poster alani: 1:1.5 oran, ust sagda puan/yil rozetleri,
                    // altta kategoriler (referans search_result_grid yerlesimi).
                    val poster = FrameLayout(activity).apply {
                        background = rounded(activity, blend(accent, 0.18f), 6)
                        clipToOutline = true
                    }

                    val image = ImageView(activity).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                    }
                    poster.addView(
                        image,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        ),
                    )

                    val badges = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.END
                        setPadding(dp(activity, 4), dp(activity, 4), dp(activity, 4), 0)
                    }

                    val rating = badge()
                    val year = badge()
                    badges.addView(rating)
                    badges.addView(year)
                    poster.addView(
                        badges,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.TOP or Gravity.END,
                        ),
                    )

                    // Film / dizi etiketi: posterin sol ustunde renkli rozet.
                    val typeBadge = TextView(activity).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                        setPadding(dp(activity, 5), dp(activity, 2), dp(activity, 5), dp(activity, 2))
                        maxLines = 1
                    }
                    poster.addView(
                        typeBadge,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.TOP or Gravity.START,
                        ).apply {
                            leftMargin = dp(activity, 4)
                            topMargin = dp(activity, 4)
                        },
                    )

                    val genres = TextView(activity).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        setTextColor(Color.WHITE)
                        setShadowLayer(2f, 0f, 1f, 0x80000000.toInt())
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(dp(activity, 4), 0, dp(activity, 4), dp(activity, 6))
                    }
                    poster.addView(
                        genres,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.BOTTOM,
                        ),
                    )

                    card.addView(
                        poster,
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            posterHeight.takeIf { it > 0 } ?: dp(activity, 200),
                        ),
                    )

                    val title = TextView(activity).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        setTextColor(primary)
                        gravity = Gravity.CENTER
                        maxLines = 2
                        minLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(dp(activity, 4), dp(activity, 4), dp(activity, 4), dp(activity, 4))
                    }
                    card.addView(title)

                    holder = Holder(image, title, rating, year, genres, typeBadge)
                    card.tag = holder
                } else {
                    card = convertView as LinearLayout
                    holder = convertView.tag as Holder
                }

                // Poster yuksekligi ekran olcusune gore degisebilir; geri
                // donusen kartlar da guncellenir.
                if (posterHeight > 0 && card.childCount > 0) {
                    val posterParams = card.getChildAt(0).layoutParams
                    if (posterParams != null && posterParams.height != posterHeight) {
                        posterParams.height = posterHeight
                        card.getChildAt(0).layoutParams = posterParams
                    }
                }

                val item = items[position]

                // Dokunma (mouse/telefon): ayni islem. TV'de OK tusu izgaranin
                // oge tiklamasini tetikler.
                card.setOnClickListener {
                    pick(items.getOrNull(position))
                }

                // Geri donen kart secili kart olabilir; durumu tazele.
                val isSelected = position == grid.selectedItemPosition && grid.isFocused
                card.background = if (isSelected) selectedCardBackground() else cardBackground()
                val scale = if (isSelected) 1.05f else 1f
                card.scaleX = scale
                card.scaleY = scale

                holder.title.text = item.name

                holder.type.text = if (item.tv) "DİZİ" else "FİLM"
                holder.type.background = rounded(
                    activity,
                    if (item.tv) Color.parseColor("#8E24AA") else Color.parseColor("#1E88E5"),
                    4,
                )

                holder.rating.text = String.format(Locale.US, "%.1f", item.rating)
                holder.rating.visibility = if (item.rating > 0.0) View.VISIBLE else View.GONE

                holder.year.text = item.year?.toString().orEmpty()
                holder.year.visibility = if (item.year == null) View.GONE else View.VISIBLE

                val genres = item.genres.take(2).joinToString(" • ")
                holder.genres.text = genres
                holder.genres.visibility = if (genres.isEmpty()) View.GONE else View.VISIBLE

                loadPoster(holder.image, item.poster)
                return card
            }

            private fun badge(): TextView = TextView(activity).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setTextColor(Color.WHITE)
                setPadding(dp(activity, 4), dp(activity, 1), dp(activity, 4), dp(activity, 1))
                background = rounded(activity, blend(Color.BLACK, 0.55f), 4)
                maxLines = 1
            }
        }

        private class Holder(
            val image: ImageView,
            val title: TextView,
            val rating: TextView,
            val year: TextView,
            val genres: TextView,
            val type: TextView,
        )

        private fun loadPoster(view: ImageView, url: String?) {
            if (url.isNullOrBlank()) {
                view.tag = null
                view.setImageDrawable(null)
                return
            }

            view.tag = url
            val cached = posterCache.get(url)
            if (cached != null) {
                view.setImageBitmap(cached)
                return
            }

            view.setImageDrawable(null)
            posterPool.execute {
                val bitmap = runCatching { downloadBitmap(url) }.getOrNull()
                if (bitmap != null) posterCache.put(url, bitmap)
                handler.post {
                    if (view.tag == url && bitmap != null) view.setImageBitmap(bitmap)
                }
            }
        }

        /** Secili olmayan kart: ince, soluk cerceve. */
        private fun cardBackground(): Drawable = rounded(activity, Color.TRANSPARENT, 8).apply {
            setStroke(dp(activity, 1), blend(accent, 0.20f))
        }

        /** Kumandayla secili kart: kalin aksan cercevesi ve dolgu. */
        private fun selectedCardBackground(): Drawable =
            rounded(activity, blend(accent, 0.26f), 8).apply {
                setStroke(dp(activity, 3), accent)
            }

        /**
         * Filtre cipleri / dugmeler: odaktayken aksan rengiyle dolu, normalde
         * ince cerceveli. Kumandayla gezerken secili ogenin nerede oldugu
         * boylece net gorunur.
         */
        private fun chipBackground(): StateListDrawable {
            val focused = rounded(activity, accent, 18).apply {
                setStroke(dp(activity, 2), Color.WHITE)
            }
            val normal = rounded(activity, blend(accent, 0.12f), 18).apply {
                setStroke(dp(activity, 1), blend(accent, 0.50f))
            }
            return StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), focused)
                addState(intArrayOf(android.R.attr.state_pressed), focused)
                addState(intArrayOf(), normal)
            }
        }

        /** Odakliyken aksan cercevesi olan, dolgusuz cerceve. */
        private fun focusFrame(): StateListDrawable {
            val focused = rounded(activity, blend(accent, 0.10f), 8).apply {
                setStroke(dp(activity, 2), accent)
            }
            val normal = rounded(activity, Color.TRANSPARENT, 8).apply {
                setStroke(dp(activity, 1), blend(primary, 0.10f))
            }
            return StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), focused)
                addState(intArrayOf(), normal)
            }
        }

        /** Ciplerin metin rengi: odaktayken koyu (aksana basilmis), normalde acik. */
        private fun chipTextColors(): ColorStateList = ColorStateList(
            arrayOf(
                intArrayOf(android.R.attr.state_focused),
                intArrayOf(android.R.attr.state_pressed),
                intArrayOf(),
            ),
            intArrayOf(
                Color.parseColor("#1A1013"),
                Color.parseColor("#1A1013"),
                primary,
            ),
        )

        private fun languageLabel(code: String?): String = when (code) {
            null -> "Dil: Tümü"
            "tr" -> "Dil: Türkçe"
            "en" -> "Dil: İngilizce"
            "de" -> "Dil: Almanca"
            "ru" -> "Dil: Rusça"
            "az" -> "Dil: Azerice"
            else -> "Dil: $code"
        }

        private fun sortLabel(sort: Int): String = when (sort) {
            SORT_RATED -> "Puan"
            SORT_NEWEST -> "En yeni"
            SORT_OLDEST -> "En eski"
            SORT_AZ -> "A-Z"
            else -> "Popülerlik"
        }

        private fun yearLabel(from: Int?, to: Int?): String = when {
            from == null && to == null -> "Yıl: Tümü"
            from != null && to == from -> "Yıl: $from"
            from != null && to == null -> "Yıl: $from+"
            from == null && to != null -> "Yıl: ≤$to"
            from != null && to != null && to == from + 9 && from % 10 == 0 ->
                if (from >= 2000) "Yıl: ${from}'ler" else "Yıl: ${from % 100}'ler"
            else -> "Yıl: $from–$to"
        }
    }

    // ------------------------------------------------------------------ filtreler

    /** Ekrandaki filtre durumu; degistiginde liste yerelde yeniden suzulur. */
    private class Filters {
        var type = TYPE_ALL
        var language: String? = null
        var rating = 0
        var genres: Set<String> = emptySet()
        var yearFrom: Int? = null
        var yearTo: Int? = null
        var sort = SORT_POPULAR

        val isDefault: Boolean
            get() = type == TYPE_ALL && language == null && rating == 0 &&
                genres.isEmpty() && yearFrom == null && yearTo == null && sort == SORT_POPULAR

        fun reset() {
            type = TYPE_ALL
            language = null
            rating = 0
            genres = emptySet()
            yearFrom = null
            yearTo = null
            sort = SORT_POPULAR
        }
    }

    // ------------------------------------------------------------------ veri

    /** Bir yapim: film ya da dizi. */
    private class Title(
        val id: Int,
        val tv: Boolean,
        val name: String,
        val year: Int?,
        val rating: Double,
        val popularity: Double,
        val language: String?,
        val poster: String?,
        val genres: List<String>,
    )

    private class PersonInfo(
        val name: String,
        val bio: String,
        val photoUrl: String?,
        val personId: Int,
        val department: String,
        val birthday: String,
        val deathday: String,
        val place: String,
        /** IMDb kisi kimligi (nm...); veri IMDb yedeginden geldiyse doludur. */
        val imdbId: String? = null,
    )

    /** Basarili sonuc ya da kullaniciya gosterilecek hata metni. */
    private class PersonLoaded(val person: PersonInfo?, val error: String?)

    /**
     * Filmografi penceresindeki biyografi: metin varsa o, yoksa meslek/dogum/
     * olum satirlari " • " ile birlestirilir (referans ekranin davranisi).
     */
    private fun actorBio(info: PersonInfo): String {
        if (info.bio.isNotBlank()) return info.bio

        val lines = ArrayList<String>(4)
        if (info.department.isNotBlank()) lines.add("Meslek: ${translateDepartment(info.department)}")
        if (info.place.isNotBlank()) lines.add("Doğum Yeri: ${info.place}")
        if (info.birthday.isNotBlank()) {
            val age = ageOf(info.birthday, info.deathday)
            val formatted = formatDate(info.birthday)
            lines.add(
                if (age != null) {
                    val suffix =
                        if (info.deathday.isBlank()) "$age yaşında" else "$age yaşında vefat etti"
                    "Doğum Tarihi: $formatted ($suffix)"
                } else {
                    "Doğum Tarihi: $formatted"
                }
            )
        }
        if (info.deathday.isNotBlank()) lines.add("Ölüm Tarihi: ${formatDate(info.deathday)}")

        return if (lines.isEmpty()) "TMDB'de biyografi girilmemiş." else lines.joinToString(" • ")
    }

    /**
     * Uzun basma penceresi icin satirli metin: meslek, dogum, olum, yas, dogum
     * yeri ve sonunda biyografi (ActorInfoDialog ile ayni duzen).
     */
    private fun actorInfoText(info: PersonInfo): String {
        val lines = ArrayList<String>(6)
        if (info.department.isNotBlank()) lines.add(translateDepartment(info.department))
        if (info.birthday.isNotBlank()) lines.add("Doğum: ${info.birthday}")
        if (info.deathday.isNotBlank()) lines.add("Ölüm: ${info.deathday}")
        ageOf(info.birthday, info.deathday)?.let { age ->
            lines.add(
                if (info.deathday.isBlank()) "Yaş: $age" else "Ölüm yaşı: $age"
            )
        }
        if (info.place.isNotBlank()) lines.add("Doğum yeri: ${info.place}")

        val bio = info.bio.takeIf { it.isNotBlank() } ?: "Biyografi yok."
        return (if (lines.isEmpty()) "" else lines.joinToString("\n") + "\n\n") + bio
    }

    private fun translateDepartment(department: String): String = when (department) {
        "Acting" -> "Oyuncu"
        "Directing" -> "Yönetmen"
        "Writing" -> "Senarist"
        "Production" -> "Yapımcı"
        "Sound" -> "Müzik"
        else -> department
    }

    private fun fetchCredits(personId: Int): List<Title> {
        val response = request("$API/person/$personId/combined_credits?api_key=$TMDB_API_KEY&language=${languages.first()}")
        check(response.code in 200..299) { "combined_credits ${response.code}" }
        val body = response.body ?: error("combined_credits empty")

        val cast = JSONObject(body).optJSONArray("cast") ?: JSONArray()
        val catalogue = genreCatalogue()

        val map = LinkedHashMap<String, Title>()
        for (index in 0 until cast.length()) {
            val item = cast.optJSONObject(index) ?: continue

            val mediaType = text(item, "media_type")
            if (mediaType != "movie" && mediaType != "tv") continue
            if (item.optBoolean("adult", false)) continue

            val id = item.optInt("id", 0)
            if (id <= 0) continue

            val isTv = mediaType == "tv"
            val name = text(item, if (isTv) "name" else "title")
            if (name.isEmpty()) continue

            val key = "$mediaType:$id"
            if (map.containsKey(key)) continue

            val date = text(item, if (isTv) "first_air_date" else "release_date")
            val posterPath = text(item, "poster_path")
            val language = text(item, "original_language").takeIf { it.isNotEmpty() }

            val genreArray = item.optJSONArray("genre_ids")
            val genres = ArrayList<String>(2)
            if (genreArray != null) {
                for (genreIndex in 0 until genreArray.length()) {
                    val genreName = catalogue[genreArray.optInt(genreIndex, 0)]
                    if (!genreName.isNullOrBlank() && genreName !in genres) genres.add(genreName)
                }
            }

            map[key] = Title(
                id = id,
                tv = isTv,
                name = name,
                year = date.take(4).toIntOrNull(),
                rating = item.optDouble("vote_average", 0.0),
                popularity = item.optDouble("popularity", 0.0),
                language = language,
                poster = if (posterPath.isEmpty()) null else POSTER + posterPath,
                genres = genres,
            )
        }

        // Referans akis: once populerlik, sonra yil (yeniden eskiye).
        return map.values.sortedWith(
            compareByDescending<Title> { it.popularity }
                .thenByDescending { it.year ?: 0 },
        )
    }

    /** Film + dizi kategori kataloglari tek haritada (kategori kimlikleri cakismaz). */
    private fun genreCatalogue(): Map<Int, String> {
        val catalogue = HashMap<Int, String>()
        for (type in listOf("movie", "tv")) {
            val list = genreCache[type] ?: runCatching { fetchGenres(type) }
                .getOrElse { emptyList() }
                .also { if (it.isNotEmpty()) genreCache[type] = it }

            for ((id, name) in list) catalogue.putIfAbsent(id, name)
        }
        return catalogue
    }

    /** Kategori listesi (film ya da dizi katalogu). */
    private fun fetchGenres(type: String): List<Pair<Int, String>> {
        val response = request(
            "$API/genre/$type/list?api_key=$TMDB_API_KEY&language=${languages.first()}",
        )
        if (response.code !in 200..299 || response.body == null) return emptyList()

        val genres = runCatching {
            JSONObject(response.body).optJSONArray("genres")
        }.getOrNull() ?: return emptyList()

        val out = ArrayList<Pair<Int, String>>()
        for (index in 0 until genres.length()) {
            val item = genres.optJSONObject(index) ?: continue
            val id = item.optInt("id", 0)
            val name = text(item, "name")
            if (id > 0 && name.isNotEmpty()) out.add(id to name)
        }
        return out
    }

    /**
     * Oyuncu bilgisini once TMDB'den, olmazsa IMDb'den
     * yukler; boylece TMDB anahtari/limiti sorun cikarsa ekran bos kalmaz.
     */
    private fun fetchPerson(name: String): PersonLoaded {
        val tmdb = fetchPersonTmdb(name)
        if (tmdb.person != null) return tmdb

        Log.d(TAG, "TMDB başarısız (${tmdb.error}), IMDb yedeği deneniyor: $name")
        val imdb = runCatching { fetchImdbPerson(name) }
            .getOrElse { PersonLoaded(null, "IMDb'de \"$name\" bulunamadı") }

        imdb.person?.let { cachePerson(name, it) }
        return imdb.person?.let { imdb } ?: tmdb
    }

    /** TMDB'den oyuncu bilgisi (biyografi dili once Turkce). */
    private fun fetchPersonTmdb(name: String): PersonLoaded {
        if (TMDB_API_KEY.isBlank()) {
            return PersonLoaded(null, "TMDB anahtarı tanımlı değil")
        }

        val personId = findPersonId(name)
            ?: return PersonLoaded(null, "TMDB'de \"$name\" bulunamadı")

        var lastError: String? = null

        for (language in languages) {
            val response = request(
                "$API/person/$personId?api_key=$TMDB_API_KEY&language=$language",
            )

            if (response.code == 401 || response.code == 403) {
                return PersonLoaded(null, "TMDB anahtarı geçersiz (${response.code})")
            }
            if (response.code !in 200..299 || response.body == null) {
                lastError = "TMDB'ye ulaşılamadı (${response.code})"
                continue
            }

            val json = runCatching { JSONObject(response.body) }.getOrNull()
            if (json == null) {
                lastError = "TMDB yanıtı okunamadı"
                continue
            }

            val info = toPersonInfo(json, personId)
            if (info.bio.isNotBlank() || language == languages.last()) {
                cachePerson(name, info)
                return PersonLoaded(info, null)
            }
        }

        return PersonLoaded(null, lastError)
    }

    private fun toPersonInfo(json: JSONObject, personId: Int): PersonInfo {
        val photo = text(json, "profile_path")

        return PersonInfo(
            name = text(json, "name"),
            bio = text(json, "biography"),
            photoUrl = if (photo.isEmpty()) null else IMAGE + photo,
            personId = personId,
            department = text(json, "known_for_department"),
            birthday = text(json, "birthday"),
            deathday = text(json, "deathday"),
            place = text(json, "place_of_birth"),
        )
    }

    private fun parseDate(value: String): Date? = runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(value)
    }.getOrNull()

    private fun formatDate(value: String): String {
        val parsed = parseDate(value) ?: return value
        return SimpleDateFormat("dd.MM.yyyy", Locale.US).format(parsed)
    }

    /**
     * Yas hesabi java.time kullanmadan yapilir; eklenti minSdk 21 ile derlendigi
     * icin API 26 sinifi cagirmak eski cihazlarda cokerdi.
     */
    private fun ageOf(birthday: String, deathday: String): Int? {
        val born = parseDate(birthday) ?: return null
        val end = parseDate(deathday) ?: Date()
        if (born.after(end)) return null

        val bornCal = Calendar.getInstance().apply { time = born }
        val endCal = Calendar.getInstance().apply { time = end }

        var years = endCal.get(Calendar.YEAR) - bornCal.get(Calendar.YEAR)
        val beforeBirthday = endCal.get(Calendar.MONTH) < bornCal.get(Calendar.MONTH) ||
            (endCal.get(Calendar.MONTH) == bornCal.get(Calendar.MONTH) &&
                endCal.get(Calendar.DAY_OF_MONTH) < bornCal.get(Calendar.DAY_OF_MONTH))
        if (beforeBirthday) years--
        return years.takeIf { it >= 0 }
    }

    /** Oyuncu adindan TMDB kisi kimligini bulur; tam ad eslesmesi tercih edilir. */
    private fun findPersonId(name: String): Int? {
        val response = request(
            "$API/search/person?api_key=$TMDB_API_KEY&language=${languages.first()}" +
                "&include_adult=false&query=" + encode(name),
        )
        if (response.code !in 200..299 || response.body == null) return null

        val results = runCatching {
            JSONObject(response.body).optJSONArray("results")
        }.getOrNull() ?: return null
        if (results.length() == 0) return null

        var fallback: Int? = null
        for (index in 0 until results.length()) {
            val item = results.optJSONObject(index) ?: continue
            val id = item.optInt("id", 0)
            if (id <= 0) continue
            if (fallback == null) fallback = id

            val found = text(item, "name")
            if (found.equals(name, ignoreCase = true)) return id
        }
        return fallback
    }

    /**
     * JSON alanini metin olarak okur.
     *
     * Android'in org.json surumunde optString, alan JSON null ise "null"
     * dondurebiliyor; boyle degerler bos kabul edilir.
     */
    private fun text(item: JSONObject, key: String): String {
        val value = item.opt(key) ?: return ""
        if (value == JSONObject.NULL) return ""
        val result = value.toString().trim()
        return if (result == "null") "" else result
    }

    /** Ic nesne null olabilecegi icin guvenli metin okuma. */
    private fun nestedText(item: JSONObject?, key: String): String =
        if (item == null) "" else text(item, key)

    /** Oyuncu bilgisi onbellegine ekler (en eski kayit dusurulur). */
    private fun cachePerson(name: String, info: PersonInfo) {
        people[name] = info
        while (people.size > CACHE_SIZE) {
            people.remove(people.keys.first())
        }
    }

    // ------------------------------------------------------------------ imdb

    /** IMDb'de ada gore kisi kimligini (nm...) bulur. */
    private fun findImdbNameId(name: String): String? {
        val query = encodePath(name)
        if (query.isEmpty()) return null

        val response = request(IMDB_SUGGEST_URL + query + ".json", IMDB_AGENT)
        if (response.code !in 200..299 || response.body == null) return null

        val results = runCatching {
            JSONObject(response.body!!).optJSONArray("d")
        }.getOrNull() ?: return null

        var fallback: String? = null
        for (index in 0 until results.length()) {
            val item = results.optJSONObject(index) ?: continue
            val id = text(item, "id")
            if (!id.startsWith("nm")) continue
            if (fallback == null) fallback = id
            if (text(item, "l").equals(name, ignoreCase = true)) return id
        }
        return fallback
    }

    /** IMDb'den oyuncu bilgisi: fotograf, biyografi, dogum/olum bilgileri. */
    private fun fetchImdbPerson(name: String): PersonLoaded {
        val imdbId = findImdbNameId(name)
            ?: return PersonLoaded(null, "IMDb'de \"$name\" bulunamadı")

        val query = "query { name(id: \"$imdbId\") { nameText { text } " +
            "bio { text { plainText } } primaryImage { url } " +
            "birthDate { date } deathDate { date } birthLocation { text } } }"

        val response = graphql(query)
        if (response.code !in 200..299 || response.body == null) {
            return PersonLoaded(null, "IMDb yanıtı alınamadı (${response.code})")
        }

        val node = runCatching {
            JSONObject(response.body!!).getJSONObject("data").getJSONObject("name")
        }.getOrNull() ?: return PersonLoaded(null, "IMDb'de \"$name\" bulunamadı")

        val photo = imdbImage(nestedText(node.optJSONObject("primaryImage"), "url"))

        return PersonLoaded(
            PersonInfo(
                name = nestedText(node.optJSONObject("nameText"), "text").ifBlank { name },
                bio = nestedText(node.optJSONObject("bio")?.optJSONObject("text"), "text"),
                photoUrl = photo.takeIf { it.isNotBlank() },
                personId = 0,
                department = "",
                birthday = nestedText(node.optJSONObject("birthDate"), "date"),
                deathday = nestedText(node.optJSONObject("deathDate"), "date"),
                place = nestedText(node.optJSONObject("birthLocation"), "text"),
                imdbId = imdbId,
            ),
            null,
        )
    }

    /**
     * IMDb filmografisi. IMDb sayfa basina en fazla 250 kayit dondurur; liste
     * tam gelsin diye sayfalar sirayla okunur (en fazla 8 sayfa = 2000 yapim).
     */
    private fun fetchImdbCredits(imdbId: String): List<Title> {
        val map = LinkedHashMap<String, Title>()
        var cursor: String? = null
        var pages = 0

        while (pages < 8) {
            val after = cursor?.let { ", after: \"$it\"" }.orEmpty()
            val query = "query { name(id: \"$imdbId\") { credits(first: 250$after) { " +
                "pageInfo { hasNextPage endCursor } edges { node { title { " +
                "id titleText { text } releaseYear { year } " +
                "ratingsSummary { aggregateRating } titleType { id } " +
                "primaryImage { url } } } } } } }"

            val response = graphql(query)
            if (response.code !in 200..299 || response.body == null) {
                if (map.isEmpty()) error("IMDb filmografisi alınamadı (${response.code})")
                break
            }

            val credits = runCatching {
                JSONObject(response.body!!)
                    .getJSONObject("data")
                    .getJSONObject("name")
                    .getJSONObject("credits")
            }.getOrNull() ?: break

            val edges = credits.optJSONArray("edges") ?: JSONArray()
            for (index in 0 until edges.length()) {
                val title = edges.optJSONObject(index)
                    ?.optJSONObject("node")
                    ?.optJSONObject("title") ?: continue

                val id = text(title, "id")
                if (id.isEmpty() || map.containsKey("imdb:$id")) continue

                val type = nestedText(title.optJSONObject("titleType"), "id")
                if (type !in IMDB_TYPES) continue

                val titleName = nestedText(title.optJSONObject("titleText"), "text")
                if (titleName.isEmpty()) continue

                val year = title.optJSONObject("releaseYear")?.optInt("year", 0) ?: 0
                val rating = title.optJSONObject("ratingsSummary")
                    ?.optDouble("aggregateRating", 0.0) ?: 0.0
                val poster = imdbImage(nestedText(title.optJSONObject("primaryImage"), "url"))

                map["imdb:$id"] = Title(
                    id = map.size + 1,
                    tv = type.startsWith("tv"),
                    name = titleName,
                    year = year.takeIf { it > 0 },
                    rating = if (rating.isNaN()) 0.0 else rating,
                    popularity = 0.0,
                    language = null,
                    poster = poster.takeIf { it.isNotBlank() },
                    genres = emptyList(),
                )
            }

            val pageInfo = credits.optJSONObject("pageInfo")
            if (pageInfo?.optBoolean("hasNextPage", false) != true) break
            cursor = text(pageInfo, "endCursor").takeIf { it.isNotEmpty() } ?: break
            pages++
        }

        return map.values.sortedWith(
            compareByDescending<Title> { it.year ?: 0 }.thenBy { it.name },
        )
    }

    /** IMDb GraphQL istegi (POST + zorunlu basliklar). */
    private fun graphql(query: String): HttpResponse {
        val body = JSONObject().put("query", query).toString()
        return requestPost(IMDB_GRAPHQL_URL, body)
    }

    /** Poster boyutunu kuculten IMDb gorsel adresi (yoksa adres aynen doner). */
    private fun imdbImage(url: String): String =
        if (url.isBlank()) url else url.replace("_V1_", "_V1_QL75_UX342_")

    // ------------------------------------------------------------------ arama

    /** Etkinlikteki NavController'i bulur (androidx derleme yolunda olmadigi icin yansima). */
    private fun findNavController(activity: Activity): Any? {
        val manager = runCatching {
            activity.javaClass.getMethod("getSupportFragmentManager").invoke(activity)
        }.getOrNull() ?: return null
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

    /**
     * CloudStream'in QuickSearchFragment.pushSearch(activity, sorgu) cagrisi.
     * Eklenti API'sinde bu sinif bulunmayabilecegi icin yansimayla denenir.
     */
    private fun pushQuickSearch(activity: Activity, query: String): Boolean {
        val cls = runCatching {
            Class.forName("com.lagradost.cloudstream3.ui.quicksearch.QuickSearchFragment")
        }.getOrNull() ?: return false

        // pushSearch, eslik nesnesinde (Companion) ya da @JvmStatic ile sinifin
        // kendisinde olabilir; ilk parametresi Activity ya da FragmentActivity
        // olarak tanimlanmis olabilir. Bu yuzden imza tahmin edilmez, taranir.
        val targets = listOfNotNull(
            runCatching { cls.getField("Companion").get(null) }.getOrNull(),
            cls,
        )

        // Gercek imza: pushSearch(Activity, String, Array<String>?) — saglayici
        // listesi ucuncu parametredir. Eski surumlerde iki parametreli kisaltmasi
        // bulunur; ikisi de denenir. Ucuncu parametre icin once null, olmazsa bos
        // dizi gonderilir ("tum saglayicilarda ara" anlamina gelir).
        for (target in targets) {
            val methods = target.javaClass.methods.filter { candidate ->
                candidate.name == "pushSearch" &&
                    candidate.parameterTypes.size in 2..3 &&
                    candidate.parameterTypes[0].isAssignableFrom(activity.javaClass) &&
                    candidate.parameterTypes[1] == String::class.java
            }

            for (method in methods) {
                val pushed = runCatching {
                    method.isAccessible = true
                    if (method.parameterTypes.size == 2) {
                        method.invoke(target, activity, query)
                    } else {
                        method.invoke(target, activity, query, null)
                    }
                    true
                }.getOrElse {
                    Log.d(TAG, "pushSearch(${method.parameterTypes.size}) çağrılamadı: ${it.message}")
                    false
                }
                if (pushed) return true

                if (method.parameterTypes.size == 3) {
                    val withEmpty = runCatching {
                        method.invoke(target, activity, query, emptyArray<String>())
                        true
                    }.getOrDefault(false)
                    if (withEmpty) return true
                }
            }
        }

        Log.d(TAG, "QuickSearchFragment.pushSearch bulunamadı, yedek yol denenecek")
        return false
    }

    /**
     * CloudStream'in arama ekranini verilen sorguyla acar. Once uygulamanin
     * kendi girisimi (QuickSearchFragment.pushSearch), sonra NavController +
     * "search_query" argumani, en son MainActivity.nextSearchQuery denenir.
     */
    private fun openSearch(activity: Activity, query: String) {
        val text = query.trim()
        if (text.isEmpty()) return
        if (activity.isFinishing || activity.isDestroyed) return

        runCatching { MainActivity.nextSearchQuery = text }

        if (pushQuickSearch(activity, text)) return

        val controller = findNavController(activity)
        val id = runCatching {
            activity.resources.getIdentifier(SEARCH_ID, "id", activity.packageName)
        }.getOrDefault(0)

        if (controller == null || id == 0) {
            Toast.makeText(activity, "Arama: $text", Toast.LENGTH_SHORT).show()
            return
        }

        val args = Bundle().apply { putString(SEARCH_ARG, text) }
        val opened = runCatching {
            controller.javaClass
                .getMethod("navigate", Integer.TYPE, Bundle::class.java)
                .invoke(controller, id, args)
            true
        }.getOrElse {
            Log.d(TAG, "Arama yönlendirmesi (argümanlı) başarısız: ${it.message}")
            false
        }

        if (!opened) {
            runCatching {
                controller.javaClass.getMethod("navigate", Integer.TYPE).invoke(controller, id)
            }.onFailure { Log.w(TAG, "Arama ekranı açılamadı", it) }
        }
    }

    // ------------------------------------------------------------------ ag

    private class HttpResponse(val code: Int, val body: String?)

    private fun request(url: String, agent: String = USER_AGENT): HttpResponse {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 15000
                requestMethod = "GET"
                setRequestProperty("User-Agent", agent)
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                Log.d(TAG, "TMDB yanıtı $code: $url")
                HttpResponse(code, null)
            } else {
                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                HttpResponse(code, body)
            }
        } catch (t: Throwable) {
            Log.d(TAG, "TMDB isteği başarısız: ${t.message}")
            HttpResponse(-1, null)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    /** IMDb GraphQL icin JSON govdeli POST istegi. */
    private fun requestPost(url: String, body: String): HttpResponse {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 20000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("User-Agent", IMDB_AGENT)
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("x-imdb-client-name", "imdb-web-next")
                setRequestProperty("Origin", "https://www.imdb.com")
                setRequestProperty("Referer", "https://www.imdb.com/")
            }

            connection.outputStream.use { stream ->
                stream.write(body.toByteArray(Charsets.UTF_8))
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                Log.d(TAG, "IMDb yanıtı $code: $url")
                HttpResponse(code, null)
            } else {
                val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                HttpResponse(code, text)
            }
        } catch (t: Throwable) {
            Log.d(TAG, "IMDb isteği başarısız: ${t.message}")
            HttpResponse(-1, null)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun downloadBitmap(url: String): Bitmap? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 12000
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { BitmapFactory.decodeStream(it) }
        } catch (t: Throwable) {
            Log.d(TAG, "Görsel indirilemedi: ${t.message}")
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun encode(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault(value)

    /** Yol parcasi kodlamasi: bosluklar + degil %20 olur (IMDb oneri ucu). */
    private fun encodePath(value: String): String =
        encode(value).replace("+", "%20")

    // ------------------------------------------------------------------ renk

    private fun themeColor(context: Context, attr: Int, fallback: Int): Int {
        val typed = context.obtainStyledAttributes(intArrayOf(attr))
        return try {
            typed.getColor(0, fallback)
        } finally {
            typed.recycle()
        }
    }

    private fun blend(color: Int, alpha: Float): Int = Color.argb(
        (255 * alpha).roundToInt().coerceIn(0, 255),
        Color.red(color),
        Color.green(color),
        Color.blue(color),
    )

    private fun rounded(context: Context, color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
        }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
