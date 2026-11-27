// Her yayinda artir; CloudStream guncellemeyi buna gore algilar.
version = 25

cloudstream {
    description = "Font, tema ve kumanda tuslari (tum arayuz TR/EN/DE/ES dillerinde, cihaz dili desteklenmiyorsa Ingilizce; tam boy tus kartlari ve kaydirilabilir panel, alt dugmeler sabit, MENU/SETTINGS tuslari varsayilan Orijinal, kanal listesi host'un kendi akisiyla, video/ana sayfa profillerine gore suzulen islem listesi, Orijinal=uygulamanin kendi tusu secenegi, kumandadan tus tanitma ve tus simgeleri) + M3U listeleri (ayni kanalin coklu/yedek kaynaklari tek kartta birlestirilir, oynatirken sirayla denenir; kanal saglik taramasi acilmayanlari isaretler ve istenirse gizler; ayarlar yedegi panoya degil cihazda .json dosyasina yazilir, dosyadan geri yuklenir; saglayici ve hata metinleri de TR/EN/DE/ES) + Compose ekranlari (ana sayfa, kitaplik, ayarlar, detay) icin de font ve tema rengi (Compose Text dugumlerine yansima ile yazilir, TextView'lara ek olarak) ve ayarlar ekraninin altinda cikan eklenti ayarlari kisayol dugmesi (TV kutusunda DPAD ile ulasilir, ayarlar ekraninda MENU tusu de acar; renk paletleri tek palete indirildi: Galatasaray) + takip listesi (CloudStream kitapligindaki diziler/filmler, son izlenen bolum ve guncelleme tarihiyle listelenir; satira basinca uygulamanin kendi detay sayfasi acilir) + oyuncu filmografisi (detay sayfasinda oyuncu kartina normal basinca tam ekran biyografi/filmografi, postere basinca CloudStream aramasi; uzun basinca kucuk bilgi penceresi)."
    authors = listOf("MoOnCrOwN")

    // 0 = Down, 1 = Ok, 2 = Slow, 3 = Beta-only
    status = 1
    tvTypes = listOf("Others", "TvSeries", "Movie")
    language = "tr"
    iconUrl = "https://www.google.com/s2/favicons?domain=cloudstream.miraheze.org&sz=%size%"
}

android {
    namespace = "com.mooncrown04.mooncrown"
}
