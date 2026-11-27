package com.mooncrown04.fontplugin

import android.content.Context
import android.os.Build
import java.util.Locale

/**
 * Eklentinin destekledigi arayuz dilleri.
 *
 * Cihazin (veya uygulamanin) dili bu dillerden biriyse o dil kullanilir; diger
 * butun dillerde Ingilizce gosterilir. Boylece eklenti her cihazda okunabilir
 * kalir, ceviri eksik olsa bile Ingilizce'ye duser.
 */
enum class Lang(val locale: Locale) {
    TR(Locale.forLanguageTag("tr")),
    EN(Locale.forLanguageTag("en")),
    DE(Locale.forLanguageTag("de")),
    ES(Locale.forLanguageTag("es")),
}

object I18n {

    /** Cihaz/uygulama dili; desteklenmeyen dillerde Ingilizce. */
    fun lang(context: Context?): Lang = when (deviceLanguage(context)) {
        "tr" -> Lang.TR
        "de" -> Lang.DE
        "es" -> Lang.ES
        else -> Lang.EN
    }

    /** Cihaz dili kodu (ornegin "tr", "en", "pt"). */
    fun deviceLanguage(context: Context?): String {
        val configuration = context?.resources?.configuration
        val language = if (configuration != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                configuration.locales.get(0)?.language
            } else {
                @Suppress("DEPRECATION")
                configuration.locale.language
            }
        } else {
            null
        }
        return (language ?: Locale.getDefault().language).lowercase(Locale.ROOT)
    }
}

/** Cihaz diline gore metin. `%1$s` gibi yer tutucular [args] ile doldurulur. */
fun Context.s(str: Str, vararg args: Any?): String {
    val lang = I18n.lang(this)
    val text = str.value(lang)
    return if (args.isEmpty()) text else String.format(lang.locale, text, *args)
}

/**
 * Butun arayuz metinleri.
 *
 * Her satir dort dilde yazilir: Turkce, Ingilizce, Almanca, Ispanyolca.
 * Yer tutucular String.format ile doldurulur; bu yuzden `%1$s` yazilir.
 */
enum class Str(
    private val tr: String,
    private val en: String,
    private val de: String,
    private val es: String,
) {

    // ------------------------------------------------------------- profiller
    MODE_VIDEO("Video oynarken", "While playing video", "Während der Wiedergabe", "Mientras se reproduce"),
    MODE_HOME("Ana sayfa (video yok)", "Home (no video)", "Startseite (kein Video)", "Inicio (sin vídeo)"),

    // -------------------------------------------------------------- islemler
    ACT_ORIGINAL("Orijinal (uygulamanın kendi tuşu)", "Original (the app's own key)", "Original (eigene Taste der App)", "Original (tecla propia de la app)"),
    ACT_NONE("Kapalı (işlem yok)", "Off (no action)", "Aus (keine Aktion)", "Desactivado (sin acción)"),
    ACT_HOME("Ana sayfa", "Home", "Startseite", "Inicio"),
    ACT_SEARCH("Arama", "Search", "Suche", "Buscar"),
    ACT_QUICK_SEARCH("Hızlı arama", "Quick search", "Schnellsuche", "Búsqueda rápida"),
    ACT_SETTINGS("Ayarlar", "Settings", "Einstellungen", "Ajustes"),
    ACT_GENERAL_SETTINGS("Genel ayarlar", "General settings", "Allgemeine Einstellungen", "Ajustes generales"),
    ACT_EXTENSIONS("Depo / eklentiler", "Repository / extensions", "Repository / Erweiterungen", "Repositorio / extensiones"),
    ACT_ACCOUNT("Hesap", "Account", "Konto", "Cuenta"),
    ACT_PREV_EPISODE("Önceki bölüm", "Previous episode", "Vorherige Folge", "Episodio anterior"),
    ACT_NEXT_EPISODE("Sonraki bölüm", "Next episode", "Nächste Folge", "Episodio siguiente"),
    ACT_FAVORITE("Favoriye ekle / çıkar", "Add / remove favourite", "Favorit hinzufügen / entfernen", "Añadir / quitar favorito"),
    ACT_EPISODE_LIST("Kanal / bölüm listesi", "Channel / episode list", "Kanal- / Folgenliste", "Lista de canales / episodios"),
    ACT_SOURCE("Kaynak değiştir (mirror)", "Change source (mirror)", "Quelle wechseln (Mirror)", "Cambiar fuente (mirror)"),
    ACT_TRACKS("Altyazı / ses parçası", "Subtitles / audio track", "Untertitel / Tonspur", "Subtítulos / pista de audio"),
    ACT_PLAY_PAUSE("Oynat / duraklat (yayın)", "Play / pause (live)", "Wiedergabe / Pause (live)", "Reproducir / pausar (en vivo)"),
    ACT_CHANNEL_PAD("Sayısal kanal girişi (tuş takımı)", "Numeric channel entry (keypad)", "Numerische Kanaleingabe (Tastenfeld)", "Entrada numérica de canal (teclado)"),

    // ----------------------------------------------------------- tus adlari
    KEY_RED("Kırmızı tuş", "Red key", "Rote Taste", "Tecla roja"),
    KEY_GREEN("Yeşil tuş", "Green key", "Grüne Taste", "Tecla verde"),
    KEY_YELLOW("Sarı tuş", "Yellow key", "Gelbe Taste", "Tecla amarilla"),
    KEY_BLUE("Mavi tuş", "Blue key", "Blaue Taste", "Tecla azul"),
    KEY_DPAD_UP("DPAD yukarı", "DPAD up", "DPAD oben", "DPAD arriba"),
    KEY_DPAD_DOWN("DPAD aşağı", "DPAD down", "DPAD unten", "DPAD abajo"),
    KEY_REWIND("Geri sar", "Rewind", "Zurückspulen", "Rebobinar"),
    KEY_FORWARD("İleri sar", "Fast forward", "Vorspulen", "Avance rápido"),
    KEY_PLAY_PAUSE("Oynat / duraklat", "Play / pause", "Wiedergabe / Pause", "Reproducir / pausar"),
    KEY_INFO("Bilgi tuşu", "Info key", "Info-Taste", "Tecla info"),
    KEY_MENU("Menü tuşu (☰)", "Menu key (☰)", "Menü-Taste (☰)", "Tecla menú (☰)"),
    KEY_SETTINGS("Ayarlar tuşu", "Settings key", "Einstellungen-Taste", "Tecla ajustes"),
    KEY_UNKNOWN("Tuş %1\$d", "Key %1\$d", "Taste %1\$d", "Tecla %1\$d"),

    // --------------------------------------------------- kumanda tus ayarlari
    KS_TITLE("KUMANDA TUŞLARI", "REMOTE KEYS", "FERNBEDIENUNGSTASTEN", "TECLAS DEL MANDO"),
    KS_SUBTITLE(
        "▲▼ tuşlarıyla gezin, OK ile aç/kapat veya işlem seç.\nVideo ve ana sayfa atamaları ayrıdır; işlem listesi seçili profile göre süzülür (video oynarken hesap/ana sayfa, ana sayfada oynatıcı panelleri çıkmaz).\nTuş tanımla ile kumandadan yeni tuş ekleyebilir, her tuşa simge seçebilirsin.",
        "Navigate with ▲▼; press OK to switch a key on/off or pick its action.\nVideo and home assignments are separate; the action list follows the selected profile (no account/home while playing, no player panels on home).\n\"Define key\" adds a new remote key and you can pick an icon for every key.",
        "Mit ▲▼ navigieren; OK schaltet eine Taste ein/aus oder wählt ihre Aktion.\nVideo- und Startseiten-Zuweisungen sind getrennt; die Aktionsliste folgt dem Profil (kein Konto/Startseite bei Wiedergabe, keine Player-Panels auf der Startseite).\n\"Taste definieren\" fügt eine neue Fernbedienungstaste hinzu; für jede Taste ist ein Symbol wählbar.",
        "Navega con ▲▼; pulsa OK para activar/desactivar o elegir la acción.\nLas asignaciones de vídeo e inicio son independientes; la lista de acciones sigue el perfil (sin cuenta/inicio al reproducir, sin paneles del reproductor en el inicio).\n\"Definir tecla\" añade una tecla nueva del mando y puedes elegir un icono para cada tecla.",
    ),
    KS_STATUS_EMPTY("▸ %1\$s  •  ▲▼ ile tuş seç", "▸ %1\$s  •  pick a key with ▲▼", "▸ %1\$s  •  Taste mit ▲▼ wählen", "▸ %1\$s  •  elige una tecla con ▲▼"),
    KS_STATUS("▸ %1\$s  •  %2\$s%3\$s  •  %4\$s  •  %5\$s", "▸ %1\$s  •  %2\$s%3\$s  •  %4\$s  •  %5\$s", "▸ %1\$s  •  %2\$s%3\$s  •  %4\$s  •  %5\$s", "▸ %1\$s  •  %2\$s%3\$s  •  %4\$s  •  %5\$s"),
    KS_ON("AÇIK", "ON", "EIN", "SÍ"),
    KS_OFF("KAPALI", "OFF", "AUS", "NO"),
    KS_DIGITS_TITLE("Sayı tuşları", "Number keys", "Zahlentasten", "Teclas numéricas"),
    KS_DIGITS_ON(
        "Yayında 1-2-3 yazıp ~1,5 sn bekle: o numaralı kanal hemen açılır",
        "On live TV type 1-2-3 and wait ~1.5 s: that channel opens right away",
        "Im Live-TV 1-2-3 tippen und ~1,5 s warten: der Kanal öffnet sofort",
        "En directo escribe 1-2-3 y espera ~1,5 s: ese canal se abre al momento",
    ),
    KS_DIGITS_OFF(
        "Kapalı: sayı tuşları uygulamaya bırakılır",
        "Off: number keys are left to the app",
        "Aus: Zahlentasten bleiben bei der App",
        "Desactivado: las teclas numéricas quedan para la app",
    ),
    KS_DIGITS_STATUS("▸ Sayı tuşları  •  %1\$s", "▸ Number keys  •  %1\$s", "▸ Zahlentasten  •  %1\$s", "▸ Teclas numéricas  •  %1\$s"),
    KS_ADD_KEY("＋ Tuş tanımla (kumandadan bas)", "＋ Define key (press on remote)", "＋ Taste definieren (auf der Fernbedienung drücken)", "＋ Definir tecla (pulsa en el mando)"),
    KS_ACTION("İşlem  ▸  %1\$s", "Action  ▸  %1\$s", "Aktion  ▸  %1\$s", "Acción  ▸  %1\$s"),
    KS_ACTION_ORIGINAL("İşlem  ▸  Orijinal (uygulamanın kendi tuşu)", "Action  ▸  Original (the app's own key)", "Aktion  ▸  Original (eigene Taste der App)", "Acción  ▸  Original (tecla propia de la app)"),
    KS_ACTION_NONE("İşlem  ▸  Kapalı (işlem yok)", "Action  ▸  Off (no action)", "Aktion  ▸  Aus (keine Aktion)", "Acción  ▸  Desactivado (sin acción)"),
    KS_ICON("Simge  ▸  %1\$s", "Icon  ▸  %1\$s", "Symbol  ▸  %1\$s", "Icono  ▸  %1\$s"),
    KS_ICON_NONE("yok", "none", "keine", "ninguno"),
    KS_REMOVE("Kaldır", "Remove", "Entfernen", "Quitar"),
    KS_KEY_META("keyCode %1\$d%2\$s • varsayılan: %3\$s", "keyCode %1\$d%2\$s • default: %3\$s", "keyCode %1\$d%2\$s • Standard: %3\$s", "keyCode %1\$d%2\$s • predeterminado: %3\$s"),
    KS_KEY_META_ADDED(" • eklendi", " • added", " • hinzugefügt", " • añadida"),
    KS_SUMMARY_KEYS(
        "%1\$s: %2\$d / %3\$d tuş etkin • Sayı tuşları: %4\$s • Eklenen tuş: %5\$d",
        "%1\$s: %2\$d / %3\$d keys on • Number keys: %4\$s • Added keys: %5\$d",
        "%1\$s: %2\$d / %3\$d Tasten aktiv • Zahlentasten: %4\$s • Hinzugefügte Tasten: %5\$d",
        "%1\$s: %2\$d / %3\$d teclas activas • Teclas numéricas: %4\$s • Teclas añadidas: %5\$d",
    ),
    KS_SUMMARY_PROFILE(
        "İşlem listesi bu profile göre süzülür: %1\$d seçenek (Orijinal ve Kapalı dahil).",
        "The action list follows this profile: %1\$d options (including Original and Off).",
        "Die Aktionsliste folgt diesem Profil: %1\$d Optionen (inkl. Original und Aus).",
        "La lista de acciones sigue este perfil: %1\$d opciones (incluye Original y Desactivado).",
    ),
    KS_SUMMARY_ORIGINAL(
        "Orijinal = eklenti karışmaz, uygulamanın kendi tuş davranışı çalışır.",
        "Original = the plugin stays out; the app's own key behaviour runs.",
        "Original = das Plugin greift nicht ein; die App-Tastenbelegung läuft.",
        "Original = el plugin no interviene; se usa el comportamiento propio de la app.",
    ),
    KS_RESET("Varsayılanlar", "Defaults", "Standard", "Predeterminados"),
    KS_CLOSE("Kapat", "Close", "Schließen", "Cerrar"),
    KS_PICKER_ORIGINAL("Orijinal (uygulamanın kendi tuşu)  —  eklenti karışmaz", "Original (the app's own key)  —  plugin stays out", "Original (eigene Taste der App)  —  Plugin greift nicht ein", "Original (tecla propia de la app)  —  el plugin no interviene"),
    KS_PICKER_NONE("Kapalı (işlem yok)  —  tuş yok sayılır", "Off (no action)  —  key is ignored", "Aus (keine Aktion)  —  Taste wird ignoriert", "Desactivado (sin acción)  —  la tecla se ignora"),
    KS_PICKER_TITLE(
        "%1\$s • %2\$s\nYalnız bu profilde geçerli işlemler listelenir",
        "%1\$s • %2\$s\nOnly actions valid in this profile are listed",
        "%1\$s • %2\$s\nNur in diesem Profil gültige Aktionen werden angezeigt",
        "%1\$s • %2\$s\nSolo se listan las acciones válidas en este perfil",
    ),
    KS_ICON_TITLE("Simge • %1\$s", "Icon • %1\$s", "Symbol • %1\$s", "Icono • %1\$s"),
    KS_ICON_NONE_LABEL("Simge yok", "No icon", "Kein Symbol", "Sin icono"),
    KS_CANCEL("Vazgeç", "Cancel", "Abbrechen", "Cancelar"),

    // ------------------------------------------------------- tus tanimlama
    CAPTURE_TITLE("Tuş tanımla • %1\$s", "Define key • %1\$s", "Taste definieren • %1\$s", "Definir tecla • %1\$s"),
    CAPTURE_INFO(
        "Kumandadan bir tuşa bas…\n(Örneğin bir renkli tuş, INFO, MENU veya kumandanın kullanmadığın bir tuşu)\n\nSayı tuşları kanal girişi için ayrıdır.",
        "Press a key on the remote…\n(For example a colour key, INFO, MENU or any key you do not use)\n\nNumber keys are reserved for channel entry.",
        "Drücke eine Taste auf der Fernbedienung…\n(Zum Beispiel eine Farbtaste, INFO, MENU oder eine ungenutzte Taste)\n\nZahlentasten sind für die Kanaleingabe reserviert.",
        "Pulsa una tecla del mando…\n(Por ejemplo una tecla de color, INFO, MENU o cualquier tecla que no uses)\n\nLas teclas numéricas están reservadas para el canal.",
    ),
    CAPTURE_DIGITS(
        "Sayı tuşları kanal numarası girişi için ayrılmış.\nLütfen başka bir tuşa bas.",
        "Number keys are reserved for channel entry.\nPlease press another key.",
        "Zahlentasten sind für die Kanaleingabe reserviert.\nBitte eine andere Taste drücken.",
        "Las teclas numéricas están reservadas para el canal.\nPulsa otra tecla.",
    ),
    CAPTURE_PRESSED("Basılan tuş: %1\$s (keyCode %2\$d)", "Pressed key: %1\$s (keyCode %2\$d)", "Gedrückte Taste: %1\$s (keyCode %2\$d)", "Tecla pulsada: %1\$s (keyCode %2\$d)"),
    CAPTURE_FAILED("Tuş eklenemedi", "Key could not be added", "Taste konnte nicht hinzugefügt werden", "No se pudo añadir la tecla"),
    CAPTURE_ALREADY("Bu tuş zaten eklendi", "This key is already added", "Diese Taste ist bereits hinzugefügt", "Esta tecla ya está añadida"),
    CAPTURE_BUILTIN(
        "%1\$s hazır listede; mevcut tuşun işlemi değişecek",
        "%1\$s is already in the list; the action of the existing key changes",
        "%1\$s ist bereits in der Liste; die Aktion der vorhandenen Taste ändert sich",
        "%1\$s ya está en la lista; cambiará la acción de esa tecla",
    ),

    // --------------------------------------------------------- font ayarlari
    FD_SECTION_ALL("Font ve tema", "Font & theme", "Schrift & Design", "Fuente y tema"),
    FD_SECTION_FONT("Yazı tipi", "Font", "Schriftart", "Tipo de letra"),
    FD_SECTION_THEME("Tema", "Theme", "Design", "Tema"),
    FD_SAMPLE(
        "Örnek yazı: Kaliteli Türkçe altyazı 0123",
        "Sample text: The quick brown fox 0123",
        "Beispieltext: Franz jagt im Taxi 0123",
        "Texto de ejemplo: El veloz murciélago 0123",
    ),
    FD_FONT("Font: %1\$s", "Font: %1\$s", "Schrift: %1\$s", "Fuente: %1\$s"),
    FD_THEME("Tema: %1\$s", "Theme: %1\$s", "Design: %1\$s", "Tema: %1\$s"),
    FD_KEYS(
        "Kumanda tuşları (%1\$d tuş, video + ana sayfa)",
        "Remote keys (%1\$d keys, video + home)",
        "Fernbedienungstasten (%1\$d Tasten, Video + Startseite)",
        "Teclas del mando (%1\$d teclas, vídeo + inicio)",
    ),
    FD_NOTE_BASE(
        "Not: Font ve özel temalar yalnızca klasik (View tabanlı) ekranlarda uygulanır; Compose ekranları etkilenmez.",
        "Note: fonts and custom themes apply only to classic (View based) screens; Compose screens are not affected.",
        "Hinweis: Schriften und eigene Designs gelten nur für klassische (View-basierte) Bildschirme; Compose-Bildschirme sind nicht betroffen.",
        "Nota: las fuentes y los temas propios solo se aplican a las pantallas clásicas (basadas en View); las pantallas Compose no se ven afectadas.",
    ),
    FD_NOTE_THEME(
        " Yerleşik tema seçimi CloudStream'in kendi tema ayarını değiştirir, özel temalar eklentinin kendi renkleridir.",
        " Built-in theme choices change CloudStream's own theme setting; custom themes are the plugin's own colours.",
        " Eingebaute Designs ändern die Theme-Einstellung von CloudStream; eigene Designs sind die Farben des Plugins.",
        " Los temas integrados cambian el ajuste de tema de CloudStream; los temas propios son los colores del plugin.",
    ),
    FD_NOTE_KEYS(
        " Kumanda tuşları düğmesinden her tuşu ayrı aç/kapat ve işlemini değiştir. DPAD üst/alt yalnızca oynatıcı açıkken ve kontroller gizliyken bölüm değiştirir.",
        " Use the remote keys button to switch each key on/off and change its action. DPAD up/down change episode only while the player is open and controls are hidden.",
        " Über die Fernbedienungstasten schaltest du jede Taste ein/aus und änderst ihre Aktion. DPAD hoch/runter wechselt die Folge nur bei offenem Player und ausgeblendeten Bedienelementen.",
        " Con el botón de teclas del mando activas/desactivas cada tecla y cambias su acción. DPAD arriba/abajo cambia de episodio solo con el reproductor abierto y los controles ocultos.",
    ),
    FD_SAVE("Kaydet", "Save", "Speichern", "Guardar"),
    FD_RESET("Sıfırla", "Reset", "Zurücksetzen", "Restablecer"),
    FD_CLOSE("Kapat", "Close", "Schließen", "Cerrar"),
    FD_CANCEL("Vazgeç", "Cancel", "Abbrechen", "Cancelar"),
    FD_SAVED("%1\$s ayarı kaydedildi", "%1\$s settings saved", "%1\$s gespeichert", "Ajustes de %1\$s guardados"),
    FD_RESET_DONE("Varsayılan fonta dönüldü", "Back to the default font", "Zur Standardschrift zurückgekehrt", "Vuelto a la fuente predeterminada"),
    FD_THEME_PICK("Tema seç", "Choose theme", "Design wählen", "Elegir tema"),
    FD_FONT_PICK("Font seç", "Choose font", "Schrift wählen", "Elegir fuente"),
    FD_SYSTEM_FONT("Sistem varsayılanı", "System default", "Systemstandard", "Predeterminada del sistema"),
    FD_FILE_ITEM("Dosya: %1\$s", "File: %1\$s", "Datei: %1\$s", "Archivo: %1\$s"),
    FD_FILE_PATH_ITEM("Dosya yolundan yükle (.ttf / .otf)…", "Load from a file path (.ttf / .otf)…", "Aus Dateipfad laden (.ttf / .otf)…", "Cargar desde una ruta (.ttf / .otf)…"),
    FD_URI_ITEM("content:// URI ile içe aktar…", "Import via content:// URI…", "Über content:// URI importieren…", "Importar mediante URI content://…"),
    FD_FONT_PATH_TITLE("Font dosyası yolu", "Font file path", "Pfad der Schriftdatei", "Ruta del archivo de fuente"),
    FD_LOAD("Yükle", "Load", "Laden", "Cargar"),
    FD_PATH_EMPTY("Yol boş olamaz", "Path cannot be empty", "Pfad darf nicht leer sein", "La ruta no puede estar vacía"),
    FD_ONLY_TTF("Yalnızca .ttf veya .otf destekleniyor", "Only .ttf or .otf is supported", "Nur .ttf oder .otf wird unterstützt", "Solo se admite .ttf o .otf"),
    FD_FONT_LOAD_FAIL(
        "Font yüklenemedi; yolu ve dosya iznini kontrol et",
        "Font could not be loaded; check the path and file permission",
        "Schrift konnte nicht geladen werden; Pfad und Dateiberechtigung prüfen",
        "No se pudo cargar la fuente; revisa la ruta y el permiso del archivo",
    ),
    FD_URI_TITLE("content:// URI ile içe aktar", "Import via content:// URI", "Über content:// URI importieren", "Importar mediante URI content://"),
    FD_IMPORT("İçe aktar", "Import", "Importieren", "Importar"),
    FD_URI_EMPTY("URI boş olamaz", "URI cannot be empty", "URI darf nicht leer sein", "El URI no puede estar vacío"),
    FD_URI_FAIL(
        "Font içe aktarılamadı; URI erişimini kontrol et",
        "Font could not be imported; check URI access",
        "Schrift konnte nicht importiert werden; URI-Zugriff prüfen",
        "No se pudo importar la fuente; revisa el acceso al URI",
    ),
    FD_IMPORTED_FONT("İçe aktarılan font", "Imported font", "Importierte Schrift", "Fuente importada"),

    // -------------------------------------------------------------- temalar
    TH_SYSTEM("Sistem", "System", "System", "Sistema"),
    TH_LIGHT("Açık", "Light", "Hell", "Claro"),
    TH_DARK("Koyu", "Dark", "Dunkel", "Oscuro"),
    TH_DEFAULT("CloudStream varsayılanı", "CloudStream default", "CloudStream-Standard", "Predeterminado de CloudStream"),
    TH_CUSTOM("Özel: %1\$s", "Custom: %1\$s", "Eigene: %1\$s", "Personalizado: %1\$s"),
    TH_UNKNOWN("CloudStream teması (%1\$s)", "CloudStream theme (%1\$s)", "CloudStream-Design (%1\$s)", "Tema de CloudStream (%1\$s)"),

    // ----------------------------------------------------------- afis duzeni
    PL_TITLE("Afiş düzeni", "Poster layout", "Poster-Layout", "Diseño de carátulas"),
    PL_DEFAULT("Varsayılan (sağlayıcı kararı)", "Default (provider decides)", "Standard (Anbieter entscheidet)", "Predeterminado (decide el proveedor)"),
    PL_WIDE("Geniş format (16:9 yatay)", "Wide format (16:9 landscape)", "Breites Format (16:9 quer)", "Formato ancho (16:9 horizontal)"),
    PL_NORMAL("Normal format (dikey afiş)", "Normal format (vertical poster)", "Normales Format (vertikales Poster)", "Formato normal (carátula vertical)"),
    PL_CLOSE("Kapat", "Close", "Schließen", "Cerrar"),

    // ------------------------------------------------------ ayar giris noktasi
    FE_TITLE("Font ayarları", "Font settings", "Schrift-Einstellungen", "Ajustes de fuente"),
    FE_SUMMARY("Yazı tipi ve uygulama teması", "Font and app theme", "Schriftart und App-Design", "Fuente y tema de la app"),
    FE_SHORTCUT(
        "Eklenti ayarları",
        "Plugin settings",
        "Plugin-Einstellungen",
        "Ajustes del plugin",
    ),

    // ------------------------------------------------------- kanal tus takimi
    CP_TITLE("KANAL NUMARASI", "CHANNEL NUMBER", "KANALNUMMER", "NÚMERO DE CANAL"),
    CP_NOW("Şu an: %1\$s", "Now: %1\$s", "Jetzt: %1\$s", "Ahora: %1\$s"),
    CP_COUNT("%1\$d kanal", "%1\$d channels", "%1\$d Kanäle", "%1\$d canales"),
    CP_NEED_NUMBER("Önce kanal numarasını gir", "Enter the channel number first", "Zuerst die Kanalnummer eingeben", "Primero introduce el número de canal"),
    CP_OUT_OF_RANGE("Bu listede %1\$d kanal var", "This list has %1\$d channels", "Diese Liste hat %1\$d Kanäle", "Esta lista tiene %1\$d canales"),
    CP_GO("✔ Git", "✔ Go", "✔ Los", "✔ Ir"),
    CP_CLOSE("Kapat", "Close", "Schließen", "Cerrar"),
    CP_HINT(
        "Yön tuşlarıyla seç, OK ile basamak ekle • Geri tuşu kapatır",
        "Pick with the arrows, OK adds a digit • Back closes",
        "Mit den Pfeilen wählen, OK fügt eine Ziffer hinzu • Zurück schließt",
        "Elige con las flechas, OK añade un dígito • Atrás cierra",
    ),

    // ---------------------------------------------------------- ust bilgi
    OV_CHANGING("değiştiriliyor…", "changing…", "wird gewechselt…", "cambiando…"),
    OV_CHANGED("Bölüm değiştirildi", "Episode changed", "Folge gewechselt", "Episodio cambiado"),

    // ---------------------------------------------------- tus islemleri
    RS_CHANNEL("KANAL %1\$s", "CHANNEL %1\$s", "KANAL %1\$s", "CANAL %1\$s"),
    RS_CHANNEL_SHORT("KANAL", "CHANNEL", "KANAL", "CANAL"),
    RS_CHANNEL_NUMBER("KANAL NUMARASI", "CHANNEL NUMBER", "KANALNUMMER", "NÚMERO DE CANAL"),
    RS_ALREADY_THERE("Zaten bu kanaldasın", "You are already on this channel", "Du bist bereits auf diesem Kanal", "Ya estás en este canal"),
    RS_WAITING("%1\$s  •  bekleniyor…", "%1\$s  •  waiting…", "%1\$s  •  warte…", "%1\$s  •  esperando…"),
    RS_NUMBER_UNREAD("Kanal numarası okunamadı", "Channel number could not be read", "Kanalnummer konnte nicht gelesen werden", "No se pudo leer el número de canal"),
    RS_STEP_LIMIT(
        "Bu sürümde en fazla %1\$d kanal atlanabilir",
        "This version can skip at most %1\$d channels",
        "Diese Version kann höchstens %1\$d Kanäle überspringen",
        "Esta versión puede saltar como máximo %1\$d canales",
    ),
    RS_TOTAL("Bu listede %1\$d kanal var", "This list has %1\$d channels", "Diese Liste hat %1\$d Kanäle", "Esta lista tiene %1\$d canales"),
    RS_CHANNEL_FAIL("Kanal değiştirilemedi", "Channel could not be changed", "Kanal konnte nicht gewechselt werden", "No se pudo cambiar de canal"),
    RS_LIVE_ONLY("Yalnız yayında çalışır", "Works on live TV only", "Funktioniert nur im Live-TV", "Solo funciona en directo"),
    RS_PAD_LIVE_ONLY("Sayısal giriş yalnız yayında açılır", "Numeric entry opens on live TV only", "Numerische Eingabe nur im Live-TV", "La entrada numérica solo se abre en directo"),
    RS_PREV("ÖNCEKİ BÖLÜM", "PREVIOUS EPISODE", "VORHERIGE FOLGE", "EPISODIO ANTERIOR"),
    RS_NEXT("SONRAKİ BÖLÜM", "NEXT EPISODE", "NÄCHSTE FOLGE", "EPISODIO SIGUIENTE"),
    RS_FIRST("İlk bölümdesin", "This is the first episode", "Du bist bei der ersten Folge", "Estás en el primer episodio"),
    RS_LAST("Son bölümdesin", "This is the last episode", "Du bist bei der letzten Folge", "Estás en el último episodio"),
    RS_PLAY_FAIL("Oynatıcıya ulaşılamadı", "Could not reach the player", "Player nicht erreichbar", "No se pudo acceder al reproductor"),
    RS_FAV("FAVORİ", "FAVOURITE", "FAVORIT", "FAVORITO"),
    RS_FAV_NO_CHANNEL("Önce bir M3U kanalı aç", "Open an M3U channel first", "Zuerst einen M3U-Kanal öffnen", "Abre primero un canal M3U"),
    RS_FAV_NOT_M3U("Bu kanal M3U listesinden değil", "This channel is not from an M3U list", "Dieser Kanal stammt nicht aus einer M3U-Liste", "Este canal no es de una lista M3U"),
    RS_FAV_SAVE_FAIL("Kaydedilemedi", "Could not be saved", "Konnte nicht gespeichert werden", "No se pudo guardar"),
    RS_FAV_ADDED("FAVORİLERE EKLENDİ", "ADDED TO FAVOURITES", "ZU FAVORITEN HINZUGEFÜGT", "AÑADIDO A FAVORITOS"),
    RS_FAV_REMOVED("FAVORİLERDEN ÇIKARILDI", "REMOVED FROM FAVOURITES", "AUS FAVORITEN ENTFERNT", "QUITADO DE FAVORITOS"),
    RS_CHANNEL_FALLBACK("Kanal", "Channel", "Kanal", "Canal"),

    // -------------------------------------------------- birlesik ayar ekrani
    MS_HEADER_SUB(
        "Sürüm %1\$s • Font, tema, kumanda, M3U ve afiş düzeni",
        "Version %1\$s • Font, theme, remote, M3U and poster layout",
        "Version %1\$s • Schrift, Design, Fernbedienung, M3U und Poster-Layout",
        "Versión %1\$s • Fuente, tema, mando, M3U y carátulas",
    ),
    MS_SECTION_LOOK("GÖRÜNÜM", "APPEARANCE", "DARSTELLUNG", "APARIENCIA"),
    MS_SECTION_LIVE("YAYIN", "LIVE TV", "LIVE-TV", "EN DIRECTO"),
    MS_SECTION_BACKUP("YEDEK", "BACKUP", "SICHERUNG", "COPIA"),
    MS_NOW("Şu an: %1\$s", "Now: %1\$s", "Aktuell: %1\$s", "Ahora: %1\$s"),
    MS_KEYS_TITLE("Kumanda tuşları", "Remote keys", "Fernbedienungstasten", "Teclas del mando"),
    MS_KEYS_SUB(
        "Video oynarken ve ana sayfa için ayrı atamalar",
        "Separate assignments for video and home",
        "Getrennte Zuweisungen für Video und Startseite",
        "Asignaciones separadas para vídeo e inicio",
    ),
    MS_POSTER_TITLE("Afiş düzeni", "Poster layout", "Poster-Layout", "Diseño de carátulas"),
    MS_POSTER_SUB(
        "Ana sayfa kartları: geniş (16:9) veya dikey afiş",
        "Home cards: wide (16:9) or vertical poster",
        "Startseiten-Karten: breit (16:9) oder vertikal",
        "Tarjetas del inicio: ancho (16:9) o vertical",
    ),
    MS_POSTER_NORMAL_SHORT("Dikey", "Vertical", "Hochformat", "Vertical"),
    MS_POSTER_DEFAULT_SHORT("Varsayılan", "Default", "Standard", "Predeterminado"),
    MS_M3U_TITLE("M3U listeleri", "M3U lists", "M3U-Listen", "Listas M3U"),
    MS_M3U_NONE(
        "Henüz liste yok • liste ekle ve kanalları aç",
        "No list yet • add a list and open its channels",
        "Noch keine Liste • Liste hinzufügen und Kanäle öffnen",
        "Aún no hay lista • añade una y abre sus canales",
    ),
    MS_M3U_COUNT(
        "%1\$d liste • ekle, sil, yenile",
        "%1\$d lists • add, delete, refresh",
        "%1\$d Listen • hinzufügen, löschen, aktualisieren",
        "%1\$d listas • añadir, borrar, actualizar",
    ),
    MS_BACKUP_TITLE(
        "Yedekleme ve geri yükleme",
        "Backup and restore",
        "Sichern und wiederherstellen",
        "Copia de seguridad y restauración",
    ),
    MS_BACKUP_SUB(
        "Eklenti ayarları + CloudStream depoları ve ayarları • tek seferde tümü",
        "Plugin settings + CloudStream repos and settings • everything at once",
        "Plugin-Einstellungen + CloudStream-Repos und Einstellungen • alles auf einmal",
        "Ajustes del plugin + repos y ajustes de CloudStream • todo de una vez",
    ),
    MS_BACKUP_NOTE(
        "Yedek iki gruptan oluşur: Mooncrown eklentisi ayarları (M3U listeleri, favoriler, font, tema, kumanda tuşları, afiş düzeni) ve CloudStream'in orijinal ayarları (depo adresleri, yüklü eklentiler, oynatıcı, altyazı, görünüm, indirme).",
        "The backup has two groups: Mooncrown plugin settings (M3U lists, favourites, font, theme, remote keys, poster layout) and CloudStream's original settings (repositories, installed extensions, player, subtitles, appearance, downloads).",
        "Die Sicherung hat zwei Gruppen: Mooncrown-Plugin-Einstellungen (M3U-Listen, Favoriten, Schrift, Design, Fernbedienungstasten, Poster-Layout) und die Original-Einstellungen von CloudStream (Repos, installierte Erweiterungen, Player, Untertitel, Darstellung, Downloads).",
        "La copia tiene dos grupos: ajustes del plugin Mooncrown (listas M3U, favoritos, fuente, tema, teclas del mando, carátulas) y los ajustes originales de CloudStream (repos, extensiones instaladas, reproductor, subtítulos, apariencia, descargas).",
    ),
    MS_CLOSE("Kapat", "Close", "Schließen", "Cerrar"),

    // -------------------------------------------------- yedekleme ekrani
    BK_INTRO(
        "İstediğin bölümleri seç, yalnızca onları yedekle veya geri yükle. Eklentinin kendi ayarları ile CloudStream'in orijinal ayarları ayrı gruplarda.",
        "Pick the sections you want and back up or restore only those. The plugin's own settings and CloudStream's original settings are in separate groups.",
        "Wähle die gewünschten Bereiche und sichere oder restore nur diese. Plugin-Einstellungen und Original-Einstellungen von CloudStream liegen in getrennten Gruppen.",
        "Elige las secciones que quieras y haz copia o restaura solo esas. Los ajustes del plugin y los originales de CloudStream están en grupos separados.",
    ),
    BK_SECTION_ONCE("TEK SEFERDE", "ALL AT ONCE", "ALLES AUF EINMAL", "TODO DE UNA VEZ"),
    BK_SECTION_SELECTED("SEÇİLENLER", "SELECTED", "AUSGEWÄHLT", "SELECCIONADOS"),
    BK_BACKUP_ALL("Tüm ayarları yedekle", "Back up all settings", "Alle Einstellungen sichern", "Copiar todos los ajustes"),
    BK_BACKUP_ALL_SUB(
        "%1\$d kayıt • %2\$d bölümün tamamı tek yedek dosyasına kaydedilir",
        "%1\$d records • all %2\$d sections are saved into one backup file",
        "%1\$d Einträge • alle %2\$d Bereiche werden in einer Sicherungsdatei gespeichert",
        "%1\$d registros • las %2\$d secciones se guardan en un solo archivo de copia",
    ),
    BK_RESTORE_ALL("Tümünü geri yükle", "Restore everything", "Alles wiederherstellen", "Restaurar todo"),
    BK_RESTORE_ALL_SUB(
        "Kaydedilmiş bir yedek dosyasını seç ve tüm ayarları geri yükle",
        "Pick a saved backup file and restore all settings",
        "Eine gespeicherte Sicherungsdatei wählen und alle Einstellungen wiederherstellen",
        "Elige un archivo de copia guardado y restaura todos los ajustes",
    ),
    BK_COPY("Kopyala", "Copy", "Kopieren", "Copiar"),
    BK_SAVE("Kaydet", "Save", "Speichern", "Guardar"),
    BK_RESTORE("Geri yükle", "Restore", "Wiederherstellen", "Restaurar"),
    BK_NONE("Hiçbiri", "None", "Keine", "Ninguna"),
    BK_ALL("Tümü", "All", "Alle", "Todo"),
    BK_NO_SECTION("Bölüm seçilmedi", "No section selected", "Kein Bereich gewählt", "Ninguna sección seleccionada"),
    BK_SELECTION(
        "%1\$d bölüm • %2\$d kayıt seçili",
        "%1\$d sections • %2\$d records selected",
        "%1\$d Bereiche • %2\$d Einträge gewählt",
        "%1\$d secciones • %2\$d registros seleccionados",
    ),
    BK_SELECT_GROUP(
        "Bu grubun tümünü seç",
        "Select this whole group",
        "Ganze Gruppe auswählen",
        "Seleccionar todo el grupo",
    ),
    BK_GROUP_PLUGIN_SUB(
        "Bu eklentinin kendi ayarları",
        "The plugin's own settings",
        "Die eigenen Einstellungen des Plugins",
        "Los ajustes propios del plugin",
    ),
    BK_GROUP_CLOUD_SUB(
        "CloudStream depoları ve orijinal ayarları",
        "CloudStream repositories and original settings",
        "CloudStream-Repos und Original-Einstellungen",
        "Repos y ajustes originales de CloudStream",
    ),
    BK_BACKUP_SELECTED("Seçilenleri yedekle", "Back up selected", "Ausgewählte sichern", "Copiar seleccionados"),
    BK_BACKUP_SELECTED_SUB(
        "Yalnızca işaretli bölümler tek yedek dosyasına kaydedilir",
        "Only the ticked sections are saved into one backup file",
        "Nur die markierten Bereiche werden in eine Sicherungsdatei gespeichert",
        "Solo se guardan en un archivo de copia las secciones marcadas",
    ),
    BK_RESTORE_SELECTED(
        "Seçilenleri geri yükle",
        "Restore selected",
        "Ausgewählte wiederherstellen",
        "Restaurar seleccionados",
    ),
    BK_RESTORE_SELECTED_SUB(
        "Yalnızca işaretli bölümler yedekten yazılır",
        "Only the ticked sections are written from the backup",
        "Nur die markierten Bereiche werden aus der Sicherung geschrieben",
        "Solo se escriben desde la copia las secciones marcadas",
    ),
    BK_RECORDS("%1\$d kayıt", "%1\$d records", "%1\$d Einträge", "%1\$d registros"),
    BK_NO_RECORDS("kayıt yok", "no records", "keine Einträge", "sin registros"),
    BK_NOTE(
        "Mooncrown bölümleri eklentinin kendi ayarları; CloudStream bölümleri uygulamanın depoları ve orijinal ayar ekranındaki seçenekleridir. Hesap/oturum bilgileri (token, kullanıcı adı) ve dosya yolları güvenlik için yedeğe girmez. Yedekler cihazda .json dosyası olarak saklanır; dosyayı bir dosya yöneticisiyle bulup başka cihaza kopyalayabilirsin. Geri yüklemeden sonra depo, tema ve fontun tam uygulanması için uygulamayı bir kez kapatıp aç.",
        "Mooncrown sections are the plugin's own settings; CloudStream sections are the app's repositories and the options in its original settings screen. Account/session data (token, username) and file paths are not included for security. Backups are stored on the device as .json files; find them with a file manager and copy them to another device. After restoring, close and reopen the app once so repositories, theme and font apply fully.",
        "Mooncrown-Bereiche sind die Einstellungen des Plugins; CloudStream-Bereiche sind die Repos der App und die Optionen im Original-Einstellungsbildschirm. Konto-/Sitzungsdaten (Token, Benutzername) und Dateipfade sind aus Sicherheitsgründen nicht enthalten. Sicherungen liegen als .json-Dateien auf dem Gerät; mit einem Dateimanager finden und auf ein anderes Gerät kopieren. Nach dem Wiederherstellen die App einmal schließen und neu öffnen, damit Repos, Design und Schrift vollständig greifen.",
        "Las secciones Mooncrown son los ajustes del plugin; las de CloudStream son los repos de la app y las opciones de su pantalla de ajustes original. Los datos de cuenta/sesión (token, usuario) y las rutas de archivo no se incluyen por seguridad. Las copias se guardan en el dispositivo como archivos .json; encuéntralas con un gestor de archivos y cópialas a otro dispositivo. Tras restaurar, cierra y vuelve a abrir la app una vez para que repos, tema y fuente se apliquen del todo.",
    ),
    BK_PICK_FIRST("Önce en az bir bölüm seç", "Select at least one section first", "Zuerst mindestens einen Bereich wählen", "Selecciona al menos una sección"),
    BK_CREATE_FAIL("Yedek oluşturulamadı", "Backup could not be created", "Sicherung konnte nicht erstellt werden", "No se pudo crear la copia"),
    BK_EMPTY_SELECTION(
        "Seçilen bölümlerde kayıtlı ayar yok",
        "The selected sections have no saved settings",
        "Die gewählten Bereiche enthalten keine gespeicherten Einstellungen",
        "Las secciones seleccionadas no tienen ajustes guardados",
    ),
    BK_CLIPBOARD_UNAVAILABLE("Pano kullanılamıyor", "Clipboard is not available", "Zwischenablage nicht verfügbar", "El portapapeles no está disponible"),
    BK_COPIED(
        "%1\$d bölüm, %2\$d ayar panoya kopyalandı",
        "%1\$d sections, %2\$d settings copied to the clipboard",
        "%1\$d Bereiche, %2\$d Einstellungen in die Zwischenablage kopiert",
        "%1\$d secciones, %2\$d ajustes copiados al portapapeles",
    ),
    BK_CLIPBOARD_EMPTY("Pano boş; önce yedeği kopyala", "Clipboard is empty; copy a backup first", "Zwischenablage leer; zuerst eine Sicherung kopieren", "El portapapeles está vacío; copia primero una copia"),
    BK_NOT_MATCH(
        "Panodaki yedek seçilen bölümler için uygun değil",
        "The clipboard backup does not match the selected sections",
        "Die Sicherung in der Zwischenablage passt nicht zu den gewählten Bereichen",
        "La copia del portapapeles no coincide con las secciones seleccionadas",
    ),
    BK_CONFIRM_TITLE("Geri yükleme onayı", "Confirm restore", "Wiederherstellung bestätigen", "Confirmar restauración"),
    BK_CONFIRM_MESSAGE(
        "Panodaki yedek:\n\n%1\$s\n\nSeçilen %2\$d bölüm mevcut ayarların üzerine yazılacak. Devam edilsin mi?",
        "Backup on the clipboard:\n\n%1\$s\n\nThe %2\$d selected sections will overwrite the current settings. Continue?",
        "Sicherung in der Zwischenablage:\n\n%1\$s\n\nDie %2\$d gewählten Bereiche überschreiben die aktuellen Einstellungen. Fortfahren?",
        "Copia en el portapapeles:\n\n%1\$s\n\nLas %2\$d secciones seleccionadas sobrescribirán los ajustes actuales. ¿Continuar?",
    ),
    BK_LINE("• %1\$s: %2\$d kayıt", "• %1\$s: %2\$d records", "• %1\$s: %2\$d Einträge", "• %1\$s: %2\$d registros"),
    BK_RESTORED(
        "%1\$d ayar geri yüklendi. Depo/tema/font için uygulamayı yeniden aç.",
        "%1\$d settings restored. Reopen the app for repositories/theme/font.",
        "%1\$d Einstellungen wiederhergestellt. App für Repos/Design/Schrift neu öffnen.",
        "%1\$d ajustes restaurados. Vuelve a abrir la app para repos/tema/fuente.",
    ),
    BK_RESTORE_FAIL("Geri yüklenemedi: %1\$s", "Restore failed: %1\$s", "Wiederherstellung fehlgeschlagen: %1\$s", "Error al restaurar: %1\$s"),
    BK_CLIP_LABEL("MooncrownPlugin ayar yedeği", "MooncrownPlugin settings backup", "MooncrownPlugin-Einstellungssicherung", "Copia de ajustes de MooncrownPlugin"),
    BK_FILE_FOLDER(
        "Yedek klasörü: %1\$s",
        "Backup folder: %1\$s",
        "Sicherungsordner: %1\$s",
        "Carpeta de copias: %1\$s",
    ),
    BK_FILES_TITLE("Yedek dosyaları", "Backup files", "Sicherungsdateien", "Archivos de copia"),
    BK_FILES_EMPTY(
        "Henüz yedek dosyası yok; önce yedekle",
        "No backup files yet; back up first",
        "Noch keine Sicherungsdateien; zuerst sichern",
        "Aún no hay archivos de copia; haz una copia primero",
    ),
    BK_FILE_SAVED_TITLE("Yedek kaydedildi", "Backup saved", "Sicherung gespeichert", "Copia guardada"),
    BK_FILE_SAVED_MSG(
        "Dosya: %1\$s\n%2\$d ayar kaydedildi.\n\nKlasör: %3\$s\nBoyut: %4\$s",
        "File: %1\$s\n%2\$d settings saved.\n\nFolder: %3\$s\nSize: %4\$s",
        "Datei: %1\$s\n%2\$d Einstellungen gespeichert.\n\nOrdner: %3\$s\nGröße: %4\$s",
        "Archivo: %1\$s\n%2\$d ajustes guardados.\n\nCarpeta: %3\$s\nTamaño: %4\$s",
    ),
    BK_FILE_SAVE_FAIL(
        "Yedek dosyası yazılamadı; depolama iznini kontrol et",
        "The backup file could not be written; check storage permission",
        "Die Sicherungsdatei konnte nicht geschrieben werden; Speicherberechtigung prüfen",
        "No se pudo escribir el archivo de copia; revisa el permiso de almacenamiento",
    ),
    BK_FILE_READ_FAIL(
        "Yedek dosyası okunamadı",
        "The backup file could not be read",
        "Die Sicherungsdatei konnte nicht gelesen werden",
        "No se pudo leer el archivo de copia",
    ),
    BK_CONFIRM_FILE(
        "Dosya: %1\$s\n\n%2\$s\n\nSeçilen %3\$d bölüm mevcut ayarların üzerine yazılacak. Devam edilsin mi?",
        "File: %1\$s\n\n%2\$s\n\nThe %3\$d selected sections will overwrite the current settings. Continue?",
        "Datei: %1\$s\n\n%2\$s\n\nDie %3\$d gewählten Bereiche überschreiben die aktuellen Einstellungen. Fortfahren?",
        "Archivo: %1\$s\n\n%2\$s\n\nLas %3\$d secciones seleccionadas sobrescribirán los ajustes actuales. ¿Continuar?",
    ),
    BK_CANCEL("Vazgeç", "Cancel", "Abbrechen", "Cancelar"),
    BK_CLOSE("Kapat", "Close", "Schließen", "Cerrar"),

    // -------------------------------------------------- yedek bolumleri
    SB_GROUP_PLUGIN_TITLE("MOONCROWN EKLENTİSİ", "MOONCROWN PLUGIN", "MOONCROWN-PLUGIN", "PLUGIN MOONCROWN"),
    SB_GROUP_PLUGIN_DESC("Bu eklentinin kendi ayarları", "The plugin's own settings", "Die eigenen Einstellungen des Plugins", "Los ajustes propios del plugin"),
    SB_GROUP_CLOUD_TITLE("CLOUDSTREAM (ORİJİNAL APK)", "CLOUDSTREAM (ORIGINAL APP)", "CLOUDSTREAM (ORIGINAL-APP)", "CLOUDSTREAM (APP ORIGINAL)"),
    SB_GROUP_CLOUD_DESC(
        "Uygulamanın depoları ve kendi ayar ekranındaki seçenekler",
        "The app's repositories and the options in its own settings screen",
        "Die Repos der App und die Optionen im eigenen Einstellungsbildschirm",
        "Los repos de la app y las opciones de su propia pantalla de ajustes",
    ),
    SB_PLAYLISTS_TITLE("M3U listeleri", "M3U lists", "M3U-Listen", "Listas M3U"),
    SB_PLAYLISTS_DESC("Kayıtlı liste adları ve adresleri", "Saved list names and addresses", "Gespeicherte Listennamen und Adressen", "Nombres y direcciones de listas guardadas"),
    SB_CHANNELS_TITLE("Favoriler ve son izlenenler", "Favourites and recently watched", "Favoriten und zuletzt gesehen", "Favoritos y vistos recientemente"),
    SB_CHANNELS_DESC(
        "Favori kanallar, son izlenenler, son açılan kanal",
        "Favourite channels, recently watched, last opened channel",
        "Lieblingskanäle, zuletzt gesehen, zuletzt geöffneter Kanal",
        "Canales favoritos, vistos recientemente, último canal abierto",
    ),
    SB_FONT_TITLE("Yazı tipi", "Font", "Schriftart", "Fuente"),
    SB_FONT_DESC("Seçili yazı tipi ve içe aktarılan yazı tipi", "Selected font and imported font", "Gewählte und importierte Schrift", "Fuente seleccionada y fuente importada"),
    SB_THEME_TITLE("Tema ve renk paleti", "Theme and colour palette", "Design und Farbpalette", "Tema y paleta de colores"),
    SB_THEME_DESC("CloudStream teması ve özel renk paleti", "CloudStream theme and custom colour palette", "CloudStream-Design und eigene Farbpalette", "Tema de CloudStream y paleta propia"),
    SB_KEYS_TITLE("Kumanda tuşları", "Remote keys", "Fernbedienungstasten", "Teclas del mando"),
    SB_KEYS_DESC("Tuş atamaları ve rakamla kanal geçişi", "Key assignments and numeric channel jump", "Tastenzuweisungen und Kanalwechsel per Zahl", "Asignaciones de teclas y salto de canal numérico"),
    SB_POSTERS_TITLE("Afiş düzeni", "Poster layout", "Poster-Layout", "Diseño de carátulas"),
    SB_POSTERS_DESC("Geniş (16:9) veya dikey afiş seçimi", "Wide (16:9) or vertical poster choice", "Breites (16:9) oder vertikales Poster", "Elección de carátula ancha (16:9) o vertical"),
    SB_REPOS_TITLE("Depo adresleri", "Repository addresses", "Repo-Adressen", "Direcciones de repos"),
    SB_REPOS_DESC("Eklenen depo (repo) bağlantıları ve adları", "Added repository links and names", "Hinzugefügte Repo-Links und Namen", "Enlaces y nombres de repos añadidos"),
    SB_EXT_TITLE("Yüklü depolar ve eklentiler", "Installed repositories and extensions", "Installierte Repos und Erweiterungen", "Repos y extensiones instalados"),
    SB_EXT_DESC(
        "Depolara bağlı yüklü eklentiler, sürüm ve durum bilgileri",
        "Extensions installed from repositories, with version and state",
        "Aus Repos installierte Erweiterungen mit Version und Status",
        "Extensiones instaladas desde repos, con versión y estado",
    ),
    SB_PLAYER_TITLE("Oynatıcı ve altyazı", "Player and subtitles", "Player und Untertitel", "Reproductor y subtítulos"),
    SB_PLAYER_DESC(
        "Oynatıcı, kalite, hız, altyazı ve ses tercihleri",
        "Player, quality, speed, subtitle and audio preferences",
        "Player, Qualität, Geschwindigkeit, Untertitel und Ton",
        "Reproductor, calidad, velocidad, subtítulos y audio",
    ),
    SB_LOOK_TITLE("Görünüm ve dil", "Appearance and language", "Darstellung und Sprache", "Apariencia e idioma"),
    SB_LOOK_DESC(
        "Düzen, afiş boyutu, bilgi satırları ve uygulama dili",
        "Layout, poster size, info rows and app language",
        "Layout, Postergröße, Infozeilen und App-Sprache",
        "Diseño, tamaño de carátula, filas de información e idioma de la app",
    ),
    SB_DOWNLOADS_TITLE("İndirme, ağ ve güncelleme", "Downloads, network and updates", "Downloads, Netzwerk und Updates", "Descargas, red y actualizaciones"),
    SB_DOWNLOADS_DESC(
        "İndirme, DNS/ağ, eklenti ve uygulama güncelleme tercihleri",
        "Download, DNS/network and extension/app update preferences",
        "Download-, DNS-/Netzwerk- und Update-Einstellungen",
        "Ajustes de descargas, DNS/red y actualizaciones",
    ),
    SB_OTHER_TITLE("Diğer CloudStream ayarları", "Other CloudStream settings", "Weitere CloudStream-Einstellungen", "Otros ajustes de CloudStream"),
    SB_OTHER_DESC(
        "Yukarıdakilere girmeyen geri kalan tüm uygulama tercihleri",
        "All remaining app preferences not covered above",
        "Alle übrigen App-Einstellungen, die oben nicht enthalten sind",
        "El resto de preferencias de la app no incluidas arriba",
    ),

    // ------------------------------------------------------- M3U ayarlari
    M3U_TITLE("M3U ayarları", "M3U settings", "M3U-Einstellungen", "Ajustes M3U"),
    M3U_INTRO(
        "Her eklediğin M3U listesi, sağlayıcı listesinde ayrı bir eklenti girdisi olur. Listenin her kategorisi ana sayfada bir dizi kartı gibi görünür; kategoriye girince kanallar bölüm listesi olur. Yayındayken kumandada yukarı/aşağı (FontPlugin'de önceki/sonraki bölüm) kanal değiştirir.",
        "Every M3U list you add becomes a separate entry in the provider list. Each category of the list appears on home like a series card; opening a category lists its channels as episodes. On live TV, remote up/down (previous/next episode in FontPlugin) changes the channel.",
        "Jede hinzugefügte M3U-Liste wird ein eigener Eintrag in der Anbieterliste. Jede Kategorie erscheint auf der Startseite wie eine Serienkarte; in der Kategorie sind die Kanäle die Folgenliste. Im Live-TV wechselt oben/unten auf der Fernbedienung (vorherige/nächste Folge in FontPlugin) den Kanal.",
        "Cada lista M3U que añadas aparece como una entrada propia en la lista de proveedores. Cada categoría se ve en el inicio como una tarjeta de serie; al abrirla, los canales son los episodios. En directo, arriba/abajo del mando (episodio anterior/siguiente en FontPlugin) cambia de canal.",
    ),
    M3U_ADD("＋ Yeni M3U listesi ekle", "＋ Add a new M3U list", "＋ Neue M3U-Liste hinzufügen", "＋ Añadir una lista M3U"),
    M3U_REFRESH("⟳ Listeleri yenile", "⟳ Refresh lists", "⟳ Listen aktualisieren", "⟳ Actualizar listas"),
    M3U_REFRESHED(
        "Listeler yenilendi; ekran birazdan güncellenir",
        "Lists refreshed; the screen updates shortly",
        "Listen aktualisiert; der Bildschirm aktualisiert sich gleich",
        "Listas actualizadas; la pantalla se actualizará en breve",
    ),
    M3U_EMPTY(
        "Henüz liste eklenmedi. Örnek: https://.../liste.m3u",
        "No list added yet. Example: https://.../list.m3u",
        "Noch keine Liste hinzugefügt. Beispiel: https://.../liste.m3u",
        "Aún no hay listas. Ejemplo: https://.../lista.m3u",
    ),
    M3U_DELETE("Sil", "Delete", "Löschen", "Borrar"),
    M3U_DELETED("\"%1\$s\" silindi", "\"%1\$s\" deleted", "\"%1\$s\" gelöscht", "\"%1\$s\" borrada"),
    M3U_NOTE(
        "Not: Liste adresi http(s) linki, file:// yolu veya /sdcard/... gibi yerel bir dosya yolu olabilir. Liste 10 dakika önbelleğe alınır; hemen yenilemek için \"Listeleri yenile\"ye bas. Liste indirilemezse ana sayfada hata nedeni yazar.",
        "Note: the list address can be an http(s) link, a file:// path or a local path such as /sdcard/... The list is cached for 10 minutes; press \"Refresh lists\" to reload now. If the list cannot be downloaded, the reason appears on home.",
        "Hinweis: Die Listenadresse kann ein http(s)-Link, ein file://-Pfad oder ein lokaler Pfad wie /sdcard/... sein. Die Liste wird 10 Minuten zwischengespeichert; für sofortiges Neuladen \"Listen aktualisieren\" drücken. Ist die Liste nicht erreichbar, steht der Grund auf der Startseite.",
        "Nota: la dirección puede ser un enlace http(s), una ruta file:// o una ruta local como /sdcard/... La lista se guarda en caché 10 minutos; pulsa \"Actualizar listas\" para recargarla ya. Si no se puede descargar, el motivo aparece en el inicio.",
    ),
    M3U_NAME_LABEL("Liste adı", "List name", "Listenname", "Nombre de la lista"),
    M3U_URL_LABEL("M3U adresi", "M3U address", "M3U-Adresse", "Dirección M3U"),
    M3U_NAME_HINT("Liste adı (ör. Spor)", "List name (e.g. Sports)", "Listenname (z. B. Sport)", "Nombre de la lista (p. ej. Deportes)"),
    M3U_NEW_TITLE("Yeni M3U listesi", "New M3U list", "Neue M3U-Liste", "Nueva lista M3U"),
    M3U_NAME_EMPTY("Liste adı boş olamaz", "List name cannot be empty", "Listenname darf nicht leer sein", "El nombre de la lista no puede estar vacío"),
    M3U_URL_INVALID(
        "Geçerli bir http(s) linki veya dosya yolu gir",
        "Enter a valid http(s) link or file path",
        "Gültigen http(s)-Link oder Dateipfad eingeben",
        "Introduce un enlace http(s) o una ruta válida",
    ),
    M3U_EXISTS("Bu isimde bir liste zaten var", "A list with this name already exists", "Eine Liste mit diesem Namen existiert bereits", "Ya existe una lista con ese nombre"),
    M3U_ADDED("\"%1\$s\" eklendi", "\"%1\$s\" added", "\"%1\$s\" hinzugefügt", "\"%1\$s\" añadida"),
    M3U_SAVE("Kaydet", "Save", "Speichern", "Guardar"),
    M3U_CANCEL("Vazgeç", "Cancel", "Abbrechen", "Cancelar"),
    M3U_CLOSE("Kapat", "Close", "Schließen", "Cerrar"),
    M3U_TOAST_NO_LIST(
        "M3U: liste eklemek için eklenti ayarlarını (dişli) açın",
        "M3U: open the plugin settings (gear) to add a list",
        "M3U: zum Hinzufügen einer Liste die Plugin-Einstellungen (Zahnrad) öffnen",
        "M3U: abre los ajustes del plugin (engranaje) para añadir una lista",
    ),
    M3U_HEALTH_TITLE(
        "Kanal sağlık taraması",
        "Channel health check",
        "Kanal-Gesundheitsprüfung",
        "Comprobación de canales",
    ),
    M3U_HEALTH_NEVER(
        "Henüz tarama yapılmadı. Tara ile kanalların gerçekten açılıp açılmadığını öğren.",
        "No scan yet. Run a scan to see which channels really open.",
        "Noch keine Prüfung. Starte eine Prüfung, um zu sehen, welche Kanäle wirklich öffnen.",
        "Aún no se ha comprobado. Inicia una comprobación para ver qué canales abren.",
    ),
    M3U_HEALTH_SUMMARY(
        "Açılmayan kanal: %1\$d · son tarama: %2\$s",
        "Channels that did not open: %1\$d · last scan: %2\$s",
        "Nicht geöffnete Kanäle: %1\$d · letzte Prüfung: %2\$s",
        "Canales que no abrieron: %1\$d · última comprobación: %2\$s",
    ),
    M3U_HEALTH_SCAN(
        "⚡ Kanalları tara (açık / kapalı)",
        "⚡ Scan channels (working / dead)",
        "⚡ Kanäle prüfen (geht / tot)",
        "⚡ Comprobar canales (activo / caído)",
    ),
    M3U_HEALTH_HIDE(
        "Ölü kanalları listelerde gizle",
        "Hide dead channels in lists",
        "Tote Kanäle in Listen ausblenden",
        "Ocultar canales caídos en las listas",
    ),
    M3U_HEALTH_CLEAR(
        "Tarama sonuçlarını temizle",
        "Clear scan results",
        "Prüfergebnisse löschen",
        "Borrar resultados de la comprobación",
    ),
    M3U_HEALTH_CLEARED(
        "Tarama sonuçları silindi",
        "Scan results cleared",
        "Prüfergebnisse gelöscht",
        "Resultados borrados",
    ),
    M3U_HEALTH_SCANNING(
        "Kanallar taranıyor",
        "Scanning channels",
        "Kanäle werden geprüft",
        "Comprobando canales",
    ),
    M3U_HEALTH_PROGRESS(
        "%1\$d / %2\$d adres denendi",
        "%1\$d / %2\$d addresses tried",
        "%1\$d / %2\$d Adressen geprüft",
        "%1\$d / %2\$d direcciones probadas",
    ),
    M3U_HEALTH_DONE(
        "Tarama bitti: %1\$d kanal açık, %2\$d kanal açılmadı",
        "Scan finished: %1\$d working, %2\$d dead",
        "Prüfung fertig: %1\$d Kanäle gehen, %2\$d nicht",
        "Comprobación lista: %1\$d funcionan, %2\$d no",
    ),
    M3U_HEALTH_CANCELLED(
        "Tarama iptal edildi",
        "Scan cancelled",
        "Prüfung abgebrochen",
        "Comprobación cancelada",
    ),
    M3U_HEALTH_EMPTY(
        "Taranacak kanal bulunamadı; önce listelerin yüklenmesini bekle",
        "No channels to scan; wait for the lists to load first",
        "Keine Kanäle zum Prüfen; warte, bis die Listen geladen sind",
        "No hay canales que comprobar; espera a que carguen las listas",
    ),
    M3U_HEALTH_NOTE(
        "Tarama her adrese kısa bir bağlantı denemesi yapar; yedek adresler de denenir. Açılmayan kanallar listede \"⚠\" ile işaretlenir, gizleme açıksa hiç gösterilmez. Aynı kanal birden çok listede/adreste varsa tek kartta birleşir ve oynatırken sırayla denenir. Tarama ilk 2000 adresi kapsar.",
        "The scan makes a short connection attempt to every address, including backup addresses. Channels that do not open are marked with \"⚠\" and hidden completely when hiding is on. A channel found in several lists/addresses is merged into one card and its addresses are tried in turn during playback. The scan covers the first 2000 addresses.",
        "Die Prüfung macht einen kurzen Verbindungsversuch zu jeder Adresse, auch zu Ersatzadressen. Nicht öffnende Kanäle werden mit \"⚠\" markiert und bei aktivem Ausblenden ganz versteckt. Ein Kanal aus mehreren Listen/Adressen wird zu einer Karte zusammengefasst; beim Abspielen werden die Adressen der Reihe nach versucht. Die Prüfung umfasst die ersten 2000 Adressen.",
        "La comprobación hace un intento corto de conexión a cada dirección, incluidas las de respaldo. Los canales que no abren se marcan con \"⚠\" y se ocultan del todo si la ocultación está activa. Un canal presente en varias listas/direcciones se une en una tarjeta y sus direcciones se prueban en orden al reproducir. La comprobación cubre las primeras 2000 direcciones.",
    ),

    // ------------------------------------------------------------- takip
    MS_SECTION_FOLLOW("TAKİP", "TRACKING", "VERFOLGEN", "SEGUIMIENTO"),
    MS_FOLLOW_TITLE("Takip listem", "My watchlist", "Meine Merkliste", "Mi lista"),
    MS_FOLLOW_SUB(
        "%1\$d dizi • %2\$d tanesi son 7 günde güncellendi",
        "%1\$d titles • %2\$d updated in the last 7 days",
        "%1\$d Titel • %2\$d in den letzten 7 Tagen aktualisiert",
        "%1\$d títulos • %2\$d actualizados en los últimos 7 días",
    ),
    MS_FOLLOW_SUB_EMPTY(
        "Kitaplık boş • CloudStream'de dizi/film ekleyince burada görünür",
        "Library empty • titles you add in CloudStream appear here",
        "Bibliothek leer • in CloudStream hinzugefügte Titel erscheinen hier",
        "Biblioteca vacía • los títulos que añadas en CloudStream aparecen aquí",
    ),
    FL_TITLE("TAKİP LİSTEM", "MY WATCHLIST", "MEINE MERKLISTE", "MI LISTA"),
    FL_NOTE(
        "CloudStream kitaplığındaki dizi ve filmler. Bir satıra basınca uygulamanın kendi detay sayfası açılır; yeni bölümler oradaki listede görünür.",
        "Series and movies from the CloudStream library. Pressing a row opens the app's own detail page, where new episodes appear.",
        "Serien und Filme aus der CloudStream-Bibliothek. Ein Druck auf eine Zeile öffnet die Detailseite der App; neue Folgen erscheinen dort.",
        "Series y películas de la biblioteca de CloudStream. Al pulsar una fila se abre la página de detalle de la app, donde aparecen los episodios nuevos.",
    ),
    FL_EMPTY(
        "Takip listesi boş. CloudStream'de bir dizi veya filmi kitaplığa ekle.",
        "The watchlist is empty. Add a series or movie to the library in CloudStream.",
        "Die Merkliste ist leer. Füge in CloudStream eine Serie oder einen Film zur Bibliothek hinzu.",
        "La lista está vacía. Añade una serie o película a la biblioteca en CloudStream.",
    ),
    FL_OPEN_FAIL(
        "Detay sayfası açılamadı; CloudStream'de kitaplıktan aç",
        "The detail page could not be opened; open it from the library in CloudStream",
        "Die Detailseite konnte nicht geöffnet werden; öffne sie in CloudStream aus der Bibliothek",
        "No se pudo abrir la página de detalle; ábrela desde la biblioteca en CloudStream",
    ),
    FL_EPISODE("bölüm %1\$d", "episode %1\$d", "Folge %1\$d", "episodio %1\$d"),
    FL_UPDATED("güncellendi: %1\$s", "updated: %1\$s", "aktualisiert: %1\$s", "actualizado: %1\$s"),
    FL_TOTAL("%1\$d dizi", "%1\$d titles", "%1\$d Titel", "%1\$d títulos"),
    WT_WATCHING("İzleniyor", "Watching", "Am Ansehen", "Viendo"),
    WT_COMPLETED("Bitirdim", "Completed", "Abgeschlossen", "Completado"),
    WT_ONHOLD("Beklemede", "On hold", "Angehalten", "En pausa"),
    WT_DROPPED("Bıraktım", "Dropped", "Abgebrochen", "Abandonado"),
    WT_PLANTOWATCH("İzlenecek", "Plan to watch", "Geplant", "Por ver"),

    // ------------------------------------------- M3U saglayici metinleri
    M3U_CATEGORIES("Kategoriler", "Categories", "Kategorien", "Categorías"),
    M3U_GROUP_ALL("Tüm kanallar", "All channels", "Alle Kanäle", "Todos los canales"),
    M3U_GROUP_OTHER("Diğer", "Other", "Sonstige", "Otros"),
    M3U_CARD_FAVORITES("⭐ Favoriler", "⭐ Favourites", "⭐ Favoriten", "⭐ Favoritos"),
    M3U_CARD_RECENT("🕘 Son izlenenler", "🕘 Recently watched", "🕘 Zuletzt gesehen", "🕘 Vistos recientemente"),
    M3U_CHANNEL("Kanal", "Channel", "Kanal", "Canal"),
    M3U_LOAD_FAIL("Liste yüklenemedi: %1\$s", "The list could not be loaded: %1\$s", "Die Liste konnte nicht geladen werden: %1\$s", "No se pudo cargar la lista: %1\$s"),
    M3U_EMPTY_LIST("Liste boş", "The list is empty", "Die Liste ist leer", "La lista está vacía"),
    M3U_ERR_EMPTY(
        "Liste boş veya kanal bulunamadı",
        "The list is empty or no channel was found",
        "Die Liste ist leer oder es wurde kein Kanal gefunden",
        "La lista está vacía o no se encontró ningún canal",
    ),
    M3U_ERR_DNS(
        "Adres bulunamadı (internet bağlantısı?)",
        "Address not found (internet connection?)",
        "Adresse nicht gefunden (Internetverbindung?)",
        "No se encontró la dirección (¿conexión a internet?)",
    ),
    M3U_ERR_TIMEOUT("Bağlantı zaman aşımı", "Connection timed out", "Zeitüberschreitung der Verbindung", "Se agotó el tiempo de conexión"),
    M3U_ERR_CONNECT("Sunucuya bağlanılamadı", "Could not connect to the server", "Verbindung zum Server fehlgeschlagen", "No se pudo conectar al servidor"),
    M3U_PLOT_EMPTY(
        "Bu listede kanal bulunamadı.",
        "No channel was found in this list.",
        "In dieser Liste wurde kein Kanal gefunden.",
        "No se encontró ningún canal en esta lista.",
    ),
    M3U_PLOT_COUNT(
        "%1\$d canlı kanal • yukarı/aşağı kanal değiştirir, sayı tuşları kanal numarasına atlar",
        "%1\$d live channels • up/down changes the channel, number keys jump to a channel",
        "%1\$d Live-Kanäle • hoch/runter wechselt den Kanal, Zahlentasten springen zur Kanalnummer",
        "%1\$d canales en directo • arriba/abajo cambia de canal, las teclas numéricas saltan al canal",
    ),

    ;

    fun value(lang: Lang): String = when (lang) {
        Lang.TR -> tr
        Lang.EN -> en
        Lang.DE -> de
        Lang.ES -> es
    }
}
