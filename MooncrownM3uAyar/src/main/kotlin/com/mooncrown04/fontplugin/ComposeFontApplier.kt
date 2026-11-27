package com.mooncrown04.fontplugin

import android.graphics.Typeface
import android.util.Log
import android.view.View
import android.view.ViewGroup
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap

/**
 * Compose ekranlarindaki (ana sayfa, kitaplik, ayarlar, detay) yazilari da
 * secilen fonta ve tema rengine cevirir.
 *
 * Neden gerekli: CloudStream 4.x arayuzu Compose ile cizilir. Compose yazilari
 * TextView degil, kendi `TextStyle` nesnesiyle render edilir; bu yuzden
 * FontApplier'in `TextView.typeface` mudahalesi bu ekranlarda gorunmez.
 *
 * Yapilan is (CSM eklentisinin kullandigi yolun aynisi):
 *  1. View agacinda `androidx.compose.ui.platform.AndroidComposeView` bulunur,
 *  2. `root()` / `root` alani ile Compose'un kok `LayoutNode`'u alinir,
 *  3. `nodes -> head -> child/next` zincirindeki metin dugumleri dolasilir,
 *  4. dugumun `style` alanindaki `TextStyle` kopyalanip `fontFamily` (ve secili
 *     palet varsa `color`) degistirilir,
 *  5. `setStyleAndInvalidate` (yoksa `style` alani) ile yazilir; orijinal stil
 *     saklanir, ayar kapaninca geri konur.
 *
 * Compose kutuphanesi derleme yolunda olmadigi icin butun cagrilar yansima
 * (reflection) ile yapilir; sinif bulunamazsa sessizce devre disi kalir.
 *
 * Onemli ayrinti: `TextStyle.copy$default` icindeki maske biti, parametre
 * sirasindan BIR EKSIKTIR (parametre 1 -> bit 0). Onceki surumde bit kaydigi
 * icin font/renk yerine baska alanlar sifirlaniyor, yazi hic degismiyordu.
 */
object ComposeFontApplier {

    private const val TAG = "MooncrownCompose"

    private const val TEXT_STYLE = "androidx.compose.ui.text.TextStyle"
    private const val FONT_FAMILY = "androidx.compose.ui.text.font.FontFamily"

    private val textNodeNames = setOf(
        "androidx.compose.foundation.text.modifiers.TextStringSimpleNode",
        "androidx.compose.foundation.text.modifiers.TextAnnotatedStringNode",
    )

    private val familyClasses = listOf(
        "androidx.compose.ui.text.font.AndroidTypeface_androidKt",
        "androidx.compose.ui.text.font.AndroidTypeface",
    )

    /** Son tarama sonucu (ayar ekranindaki tanilama satiri icin). */
    data class Report(val views: Int, val texts: Int, val styled: Int, val error: String? = null)

    @Volatile
    var lastReport: Report? = null
        private set

    private class State(val original: Any, val applied: Any)

    private val states = WeakHashMap<Any, State>()
    private val fieldCache = HashMap<String, Field?>()
    private val methodCache = HashMap<String, Method?>()

    private var familyFactory: Method? = null
    private var familyTried = false
    private var warned = false

    /** Font/renk tercihi degistiginde eski dugum kayitlarini atar. */
    fun forget() {
        states.clear()
    }

    /**
     * [typeface] null ise font degismez, [textColor] null ise renk degismez.
     * Ikisi de null ise onceki mudahale geri alinir.
     */
    fun apply(root: View?, typeface: Typeface?, textColor: Int?) {
        root ?: return
        if (typeface == null && textColor == null) {
            restore(root)
            return
        }

        val family = typeface?.let { composeFamily(it, root.javaClass.classLoader) }

        var views = 0
        var texts = 0
        var styled = 0
        var error: String? = null

        try {
            forEachComposeView(root) { view ->
                views++
                val layoutRoot = layoutRoot(view) ?: return@forEachComposeView
                traverse(layoutRoot, 0) { node ->
                    texts++
                    if (transform(node, family, textColor)) styled++
                }
            }
        } catch (t: Throwable) {
            error = t.javaClass.simpleName
        }

        lastReport = Report(views, texts, styled, error)

        if (!warned && texts > 0 && styled == 0) {
            warned = true
            Log.w(TAG, "Compose metin dugumu bulundu ama stil yazilamadi (ekran=$views, dugum=$texts)")
        } else if (!warned && views > 0 && texts == 0) {
            warned = true
            Log.w(TAG, "Compose ekrani bulundu ama metin dugumu yok (ekran=$views)")
        } else if (!warned && views == 0) {
            warned = true
            Log.w(TAG, "Bu ekranda Compose gorunumu yok")
        }
    }

    /** Butun Compose yazilarini ilk haline dondurur (sifirla). */
    fun restore(root: View?) {
        root ?: return
        if (states.isEmpty()) return

        runCatching {
            forEachComposeView(root) { view ->
                val layoutRoot = layoutRoot(view) ?: return@forEachComposeView
                traverse(layoutRoot, 0) { node ->
                    val state = states.remove(node) ?: return@traverse
                    writeStyle(node, state.original)
                }
            }
        }
        lastReport = null
    }

    // ---------------------------------------------------------------- metin

    private fun transform(node: Any, family: Any?, textColor: Int?): Boolean {
        val styleField = field(node.javaClass, "style") ?: return false
        val current = runCatching { styleField.get(node) }.getOrNull() ?: return false
        if (current.javaClass.name != TEXT_STYLE) return false

        val state = states[node]
        val original = when {
            state == null -> current
            // Compose stili bizim yazdigimiz degerle ayni: orijinali koru.
            current === state.applied -> state.original
            // Ekran yeniden compose edildi, yeni stil geldi: onu taban al.
            else -> current
        }

        val transformed = copyStyle(original, family, textColor) ?: return false
        if (transformed == current) return false

        if (!writeStyle(node, transformed)) return false
        states[node] = State(original, transformed)
        return true
    }

    /**
     * `TextStyle.copy$default` yansima ile cagrilir.
     *
     * Kopya metodu 25+ parametrelidir; maske "hepsini orijinalden al" (-1) ile
     * baslar, yalnizca fontFamily ve/veya renk bitleri acilir. Bit numarasi
     * parametre sirasindan bir eksiktir: `copy$default(style, p1, p2, ...)`.
     */
    private fun copyStyle(style: Any, family: Any?, textColor: Int?): Any? {
        val copy = copyMethod(style.javaClass) ?: return null
        val params = copy.parameterTypes
        val maskIndex = params.size - 2
        if (maskIndex < 2) return null
        if (params[maskIndex] != java.lang.Integer.TYPE) return null

        val familyIndex = params.indexOfFirst { it.name == FONT_FAMILY }
        val colorIndex = params.indexOfFirst { it == java.lang.Long.TYPE }
        if (familyIndex < 0 && colorIndex < 0) return null

        val args = arrayOfNulls<Any?>(params.size)
        for (index in params.indices) {
            args[index] = primitiveDefault(params[index])
        }

        var mask = -1

        fun setParam(index: Int, value: Any) {
            if (index <= 0 || index >= maskIndex) return
            args[index] = value
            val bit = index - 1
            if (bit in 0..30) mask = mask and (1 shl bit).inv()
        }

        if (family != null && familyIndex > 0) setParam(familyIndex, family)
        if (textColor != null && colorIndex > 0) setParam(colorIndex, composeColor(textColor))
        if (mask == -1) return null

        args[0] = style
        args[maskIndex] = mask

        return runCatching { copy.invoke(null, *args) }.getOrNull()
    }

    private fun primitiveDefault(type: Class<*>): Any? {
        if (!type.isPrimitive) return null
        return when (type) {
            java.lang.Long.TYPE -> 0L
            java.lang.Integer.TYPE -> 0
            java.lang.Float.TYPE -> 0f
            java.lang.Double.TYPE -> 0.0
            java.lang.Boolean.TYPE -> false
            java.lang.Character.TYPE -> ' '
            else -> 0
        }
    }

    /** Android ARGB -> Compose Color (inline class, long olarak tasinir). */
    private fun composeColor(argb: Int): Long =
        (argb.toLong() and 0xFFFFFFFFL) shl 32

    private fun writeStyle(node: Any, style: Any): Boolean {
        val target = method(node.javaClass, "setStyleAndInvalidate") { it.parameterCount == 1 }
        if (target != null && runCatching { target.invoke(node, style) }.isSuccess) return true

        // Bazi Compose surumlerinde setter yok; alan dogrudan yazilir.
        val fallback = field(node.javaClass, "style") ?: return false
        return runCatching { fallback.set(node, style); true }.getOrDefault(false)
    }

    // ------------------------------------------------------------- compose

    /** Typeface -> Compose FontFamily. */
    private fun composeFamily(typeface: Typeface, loader: ClassLoader?): Any? {
        if (!familyTried) {
            familyTried = true
            val loaders = listOfNotNull(
                loader,
                Typeface::class.java.classLoader,
                ComposeFontApplier::class.java.classLoader,
            )

            for (name in familyClasses) {
                for (candidateLoader in loaders) {
                    val found = runCatching {
                        Class.forName(name, false, candidateLoader).declaredMethods.firstOrNull { method ->
                            method.name == "FontFamily" &&
                                method.parameterCount == 1 &&
                                method.parameterTypes[0] == Typeface::class.java &&
                                method.returnType.name == FONT_FAMILY
                        }?.apply { isAccessible = true }
                    }.getOrNull()

                    if (found != null) {
                        familyFactory = found
                        break
                    }
                }
                if (familyFactory != null) break
            }
        }
        val factory = familyFactory ?: return null
        return runCatching { factory.invoke(null, typeface) }.getOrNull()
    }

    private fun forEachComposeView(view: View, action: (View) -> Unit) {
        val name = view.javaClass.name
        if (name == "androidx.compose.ui.platform.AndroidComposeView" ||
            name.endsWith(".AndroidComposeView")
        ) {
            action(view)
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                forEachComposeView(view.getChildAt(index), action)
            }
        }
    }

    /**
     * Kok `LayoutNode`: once sifir parametreli `LayoutNode` donduren erisimci
     * (getRoot / getRoot$ui_release), sonra `root` alani.
     */
    private fun layoutRoot(view: View): Any? {
        var current: Class<*>? = view.javaClass
        while (current != null && current != View::class.java) {
            val type = current

            for (candidate in type.declaredMethods) {
                if (candidate.parameterCount != 0) continue
                if (!candidate.name.contains("Root", true)) continue
                if (!candidate.returnType.name.endsWith("LayoutNode")) continue
                candidate.isAccessible = true
                runCatching { candidate.invoke(view) }.getOrNull()?.let { return it }
            }

            val field = runCatching { type.getDeclaredField("root") }.getOrNull()
            if (field != null) {
                field.isAccessible = true
                runCatching { field.get(view) }.getOrNull()?.let { return it }
            }

            current = type.superclass
        }
        return null
    }

    /** LayoutNode agacini dolasir; metin dugumlerini [action]'a verir. */
    private fun traverse(layoutNode: Any, depth: Int, action: (Any) -> Unit) {
        if (depth > 64) return

        val chain = field(layoutNode.javaClass, "nodes")
            ?.let { runCatching { it.get(layoutNode) }.getOrNull() }
        if (chain != null) {
            var node = field(chain.javaClass, "head")
                ?.let { runCatching { it.get(chain) }.getOrNull() }
            var guard = 0
            while (node != null && guard++ < 4096) {
                if (isTextNode(node)) action(node)
                node = nextNode(node)
            }
        }

        childrenOf(layoutNode).forEach { child ->
            if (child != null) traverse(child, depth + 1, action)
        }
    }

    private fun childrenOf(layoutNode: Any): List<Any?> {
        val children = runCatching {
            method(layoutNode.javaClass, "children") { it.parameterCount == 0 }?.invoke(layoutNode)
        }.getOrNull() as? Iterable<*> ?: return emptyList()
        return children.toList()
    }

    private fun isTextNode(node: Any): Boolean {
        if (textNodeNames.contains(node.javaClass.name)) return true
        if (!node.javaClass.simpleName.contains("Text")) return false
        return field(node.javaClass, "style") != null
    }

    /** NodeChain baglantisi: `child` (eski) veya `next` (yeni). */
    private fun nextNode(node: Any): Any? {
        for (name in listOf("child", "next")) {
            val field = field(node.javaClass, name) ?: continue
            val value = runCatching { field.get(node) }.getOrNull() ?: continue
            return value
        }
        return null
    }

    // ------------------------------------------------------------- yansima

    private fun field(type: Class<*>, name: String): Field? {
        val key = "${type.name}#$name"
        if (fieldCache.containsKey(key)) return fieldCache[key]

        var current: Class<*>? = type
        var found: Field? = null
        while (current != null && current != Any::class.java) {
            found = runCatching { current!!.getDeclaredField(name) }.getOrNull()
            if (found != null) break
            current = current.superclass
        }
        found?.isAccessible = true
        fieldCache[key] = found
        return found
    }

    private fun method(type: Class<*>, name: String, check: (Method) -> Boolean): Method? {
        val key = "${type.name}#$name"
        if (methodCache.containsKey(key)) return methodCache[key]

        var current: Class<*>? = type
        var found: Method? = null
        while (current != null && current != Any::class.java) {
            found = runCatching {
                current!!.declaredMethods.firstOrNull { it.name.contains(name) && check(it) }
            }.getOrNull()
            if (found != null) break
            current = current.superclass
        }
        found?.isAccessible = true
        methodCache[key] = found
        return found
    }

    /** TextStyle'in statik `copy...$default` metodu. */
    private fun copyMethod(type: Class<*>): Method? {
        val key = "${type.name}#copy"
        if (methodCache.containsKey(key)) return methodCache[key]

        val found = runCatching {
            type.declaredMethods.firstOrNull { candidate ->
                candidate.name.startsWith("copy") &&
                    candidate.parameterCount >= 4 &&
                    candidate.parameterTypes[0] == type &&
                    candidate.parameterTypes[candidate.parameterCount - 2] == java.lang.Integer.TYPE &&
                    candidate.parameterTypes[candidate.parameterCount - 1] == Any::class.java
            }
        }.getOrNull()

        found?.isAccessible = true
        methodCache[key] = found
        return found
    }
}
