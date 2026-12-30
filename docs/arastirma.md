# Android ekran çeviri uygulaması: teknik ve politika araştırması

30 Ara 2026 · @Revan

**Proje yapılabilir.** Önerilen yol MediaProjection + overlay + ML Kit; bulut çeviri isteğe bağlı. En büyük belirsizlik oyun ekranlarında OCR ve Türkçe çeviri kalitesi, bu yüzden önce küçük bir prototiple ölçün.

Bilgiler 30 Aralık 2026 itibarıyladır. “Doğrulanamadı” güvenilir kaynak bulamadığım noktaları gösterir. “Öneri”, “tahmin” ve “çıkarım” diye işaretlenenler benim değerlendirmemdir. Bazı kaynaklar blog ve derleme sitesidir; para veya yayın kararından önce resmi sayfadan teyit edin.

## 1. Teknik mimari

**Özet:** Yakalama için MediaProjection, çizim için katman penceresi yeterli. Her oturumda onay kaçınılmaz. Erişilebilirlik servisi teknik olarak daha rahat, ama Play ve Android 17 tarafında daha risklidir.

### MediaProjection kuralları

- Her oturumdan önce kullanıcı onayı gerekir. Bir oturum tek bir `createVirtualDisplay()` çağrısıdır; Android 14+ üzerinde onay Intent’ini veya `MediaProjection` nesnesini yeniden kullanmak `SecurityException` atar ([resmi Media projection kılavuzu](https://developer.android.com/media/grow/media-projection), güncelleme 23.12.2026).
- Manifestte `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION` izinleri ve `foregroundServiceType="mediaProjection"` gerekir (aynı kaynak). Android 13+ bildirim izni de istenir ([Fora Soft](https://forasoft.medium.com/android-screen-share-call-startforeground-before-getmediaprojection-b96788d0ca33)).
- Android 15 QPR1+ sürümlerinde ekran kilitlenince projeksiyon durur ve durum çubuğunda tek dokunuşla durdurma çipi görünür ([resmi kılavuz](https://developer.android.com/media/grow/media-projection)). Devam etmek için yeni onay gerekir.
- `MediaProjection.Callback.onStop()` kaydedilmelidir; kayıt yoksa `createVirtualDisplay()` hata verir. Başka bir projeksiyonun başlaması da oturumu bitirir (aynı kaynak).
- **Çelişki:** Bazı rehberler servisin onaydan önce başlatılmasını söylüyor ([eski rehber](https://www.forasoft.com/blog/article/android-webrtc-screen-sharing)). Daha yeni yazıdaki sıra onay → `startForeground()` → `getMediaProjection()` şeklindedir ([Fora Soft, Aralık 2026](https://forasoft.medium.com/android-screen-share-call-startforeground-before-getmediaprojection-b96788d0ca33)). İkincisini esas alın ve cihazda test edin.
- Android 16 ve 17’ye özgü yeni bir MediaProjection kısıtı **doğrulanamadı**. Sürüm davranış değişikliği sayfaları ayrıca taranmalı.

### Tek uygulama ve tam ekran

- Android 14+ varsayılan olarak ikisini de sunar. Tek uygulama modunda yalnızca seçilen uygulamanın içeriği gelir; durum çubuğu, gezinme çubuğu ve bildirimler hariçtir ([resmi kılavuz](https://developer.android.com/media/grow/media-projection)).
- Boyut döndürmede veya pencere seçiminde değişebilir; `onCapturedContentResize()` ile VirtualDisplay yeniden boyutlandırılmalıdır (aynı kaynak).
- `createConfigForDefaultDisplay()` ile yalnızca tam ekran istenebilir, ancak üreticiler bunu geçersiz kılabilir (aynı kaynak).
- **Çıkarım (test edilmeli):** Tek uygulama modunda kendi overlay’iniz yakalanmamalı. Bu, çevirinin tekrar OCR’a girmesi döngüsünü önler. Bölünmüş ekranda pencerenin ekrandaki konumu için hizalama ayrıca sınanmalı.

### Overlay: SYSTEM\_ALERT\_WINDOW ve AccessibilityService

| Ölçüt | SYSTEM\_ALERT\_WINDOW + MediaProjection | AccessibilityService |
| --- | --- | --- |
| Ekran görüntüsü | Her oturumda onay, foreground service | `takeScreenshot()` API 30+ ([referans](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService.TakeScreenshotCallback)); ayarlardan bir kez açılır |
| Sıklık | Sürekli kare akışı | Çok sık çağrı `INTERVAL_TIME_SHORT` hatası verir (aynı kaynak); kesin süre doğrulanamadı |
| Dokunma geçişi | Geçirgen pencerenin opaklığı en fazla 0,8 ([Android 12 değişiklikleri](https://developer.android.com/about/versions/12/behavior-changes-all)) | Erişilebilirlik katmanı bu engelden muaf ([Android Developers yazısı](https://medium.com/androiddevelopers/untrusted-touch-events-2c0e0b9c374c)) |
| Play riski | Daha düşük | Beyan, belirgin açıklama ve onay zorunlu ([Play politikası](https://support.google.com/googleplay/android-developer/answer/10964491)) |
| Android 17 | Bilinen ek engel yok (doğrulanamadı) | Gelişmiş Koruma modunda erişilebilirlik aracı olmayan uygulamalar engellenir ([The Hacker News](https://thehackernews.com/2026/03/android-17-blocks-non-accessibility.html)) |

Oyun çevirisi için ilk tercih SYSTEM\_ALERT\_WINDOW + MediaProjection olmalı. Play, mümkünse daha dar kapsamlı API kullanılmasını ister ([politika](https://support.google.com/googleplay/android-developer/answer/13986130?hl=en)). Erişilebilirlik yolu kişisel sürümde isteğe bağlı mod olarak düşünülebilir.

### Önerilen hat

1. Onay ekranı, ardından `mediaProjection` tipli foreground service.
2. `VirtualDisplay` → `ImageReader` (RGBA). Her zaman yalnızca en yeni kare alınır (`acquireLatestImage`).
3. Küçültülmüş karede değişim tespiti; değişmediyse hiçbir şey yapılmaz.
4. Değiştiyse ve sahne durulduysa OCR, satırları metin bloklarına birleştirme.
5. Blok başına dil tespiti, önbellek, sözlük, çeviri.
6. `WindowManager` üzerinde tek, tam ekran, dokunma geçirgen bir View; kutular yakalama koordinatından ekran koordinatına ölçeklenir.

Tam ekran modunda overlay de yakalanır. Çözüm: OCR’dan önce kendi kutu bölgelerini maskelemek veya kare alırken katmanı kısa süre gizlemek. Bu, tasarım önerisidir.

## 2. OCR ve dil tespiti

**Özet:** MVP için ML Kit yeterli bir başlangıç. İki önemli sınırı var: Kiril ve Arap alfabelerini okumuyor, oyun ekranlarındaki doğruluğu için de güvenilir bir ölçüm bulunamadı.

### OCR seçenekleri

| Motor | Kapsam | Artı | Eksi |
| --- | --- | --- | --- |
| ML Kit Text Recognition v2 | Latin, Çince, Devanagari, Japonca, Korece ([derleme](https://intuitionlabs.ai/articles/non-llm-ocr-technologies)) | Cihaz içi; satır ve blok kutuları, güven skoru | Kiril (Rusça), Arapça, Tayca yok |
| PaddleOCR | 100+ dil, Kiril dahil ([aynı derleme](https://intuitionlabs.ai/articles/non-llm-ocr-technologies)) | Süslü metinde alternatif olabilir | Model paketleme, ONNX entegrasyonu ve ayar sizde |
| Tesseract 5 | 100+ dil (aynı derleme) | Olgun, cihaz içi | Oyun sahneleri için beklentim düşük, ölçümle doğrulanmadı |
| Bulut OCR | Sağlayıcıya göre | Zor görüntülerde potansiyel | Gecikme, ücret, tüm ekranın dışarı gönderilmesi |

- **Oyun ekranı doğruluğu: doğrulanamadı.** Süslü yazı tipi, arka plan ve animasyon altında bu motorları karşılaştıran tekrarlanabilir bir ölçüm bulamadım. Bir açık kaynak proje PaddleOCR paketini stilize oyun ve çizgi roman metni için sunuyor ([Bubble Android](https://github.com/AprionoN-Officials/Bubble-Android/wiki/Features-Guide)); bu geliştirici beyanıdır.
- Güncel paketler: gömülü `com.google.mlkit:text-recognition` 16.0.1; Play Services üzerinden `play-services-mlkit-text-recognition` 19.0.2, Ekim 2026’da yeniden derlendi ([ML Kit sürüm notları](https://developers.google.com/ml-kit/release-notes)).
- Kendi testiniz: 5 oyundan 200 ekran görüntüsü, elle doğru metin, karakter hata oranı. Ön işleme (kırpma, 2x büyütme, kontrast) açık ve kapalı ayrı ölçülmeli.

### Dil tespiti

- ML Kit 100’den fazla dili tanır. Varsayılan güven eşiği 0,5’tir; altında `und` döner ([resmi Android kılavuzu](https://developers.google.com/ml-kit/language/identification/android)).
- Güven skoru metnin tamamı içindir; tek bir metinde birden fazla dil ayrıştırılmaz (aynı kaynak).
- **Kısa metinde güvenilirlik (“Start”, “OK”, “Menu”): doğrulanamadı.** Resmi bir doğruluk oranı bulamadım; kısa parçalarda hata beklemek makul.

Önerilen mantık: ekrandaki tüm metni birleştirip baskın dili bulun. Parça `und` dönerse bu dili kullanın. Kullanıcıya oyun başına “kaynak dil” sabitleme seçeneği verin. Alfabe (Kana, Hangul, Han) ön filtre olarak işe yarar.

## 3. Çeviri

**Özet:** Varsayılan motor ML Kit olsun: ücretsiz, anahtarsız, cihaz içi. Bulut, kullanıcının isteğe bağlı açtığı kalite modu olsun.

### ML Kit on-device çeviri

- Türkçe (`tr`) desteklenir ([ML Kit dil listesi örneği](https://www.npmjs.com/package/@capacitor-mlkit/translation)).
- **30 MB iddiası doğrulandı (yaklaşık):** dil modeli başına yaklaşık 30 MB; bellekte bir çevirmen 30–150 MB yer tutabilir ([Google kılavuzu](https://developers.google.com/ml-kit/language/translation/ios), iOS sayfası).
- Modeller İngilizceye ve İngilizceden eğitilmiştir. Japonca→Türkçe gibi çiftlerde İngilizce ara dil olur ve kalite etkilenebilir. Google bu API’yi basit, gündelik çeviri için tanımlar ([sınırlamaları aktaran paket belgesi](https://pub.dev/documentation/learning_translate)).
- **Oyun terimlerinde Türkçe kalitesi: doğrulanamadı.** Ölçüm bulamadım. 100–200 gerçek oyun cümlesiyle kör karşılaştırma yapın.
- Güncel sürüm `com.google.mlkit:translate` 17.0.3 ([sürüm notları](https://developers.google.com/ml-kit/release-notes)).
- **Zorunluluk:** Google Cloud Translation atıf kuralları (düzen, Google atfı, marka) ML Kit çevirisi kullanan uygulamalar için de geçerlidir. API yalnız telefon, tablet ve bilgisayarda kullanılabilir ([kullanım kuralları](https://developers.google.com/ml-kit/language/translation/translation-terms), güncelleme 14.12.2026).

### Bulut seçenekleri (Aralık 2026, liste fiyatları)

| Servis | Ücretsiz | Sonrası | Not |
| --- | --- | --- | --- |
| Google Cloud Translation | Ayda 500 bin karakter | 20 $ / 1 milyon | [karşılaştırma, fiyat sayfası 29.10.2026’da okunmuş](https://getreadystack.com/tools/page-and-text-translator-browser-extension-cost) |
| Azure Translator | F0: ayda 2 milyon | S1: 10 $ / 1 milyon | F0 dolunca çeviri durur ([kaynak](https://chatscontrol.com/blog/translation-api-free-tier-2026-deepl-google-azure)) |
| DeepL API | Developer: toplam 1 milyon, yenilenmez | Growth: yıllık ödemede 26 $/ay | [DeepL yardım merkezi](https://support.deepl.com/hc/en-us/articles/360021200939-DeepL-API-plans), [fiyat özeti](https://www.usagepricing.com/blueprint/deepl) |
| LibreTranslate | Kendi sunucunda ücretsiz | Barındırılan: 29 $/aydan | [derleme](https://startupperks.co/best/free-translation-apis); sunucu bakımı sizde |

- **Çelişki (DeepL):** Eski yazılardaki “ayda 500 bin ücretsiz” planı artık satılmıyor. Güncel olan DeepL’in kendi yardım sayfasıdır.
- **Çelişki (Azure):** [Bir yazı](https://chatscontrol.com/blog/translation-api-pricing-2026-deepl-google-azure) 2 milyonun yalnız ilk yıl olduğunu söylüyor; diğer kaynaklar süresiz diyor. Azure fiyat sayfasından teyit edin.
- **Gecikme: doğrulanamadı.** Kendi ağınızda p50 ve p95 ölçün.
- **Gizlilik:** Bulutta ekran metni üçüncü tarafa gider. Sağlayıcıların saklama ve eğitim kullanımı koşullarını bu araştırmada doğrulamadım.
- **Hacim tahmini (varsayım: dakikada 500 yeni karakter):** ayda Google ücretsiz kotası yaklaşık 16 saat, Azure F0 yaklaşık 66 saat, DeepL Developer toplamda yaklaşık 33 saat oyun eder.

Kişisel kullanımda ilk bulut denemesi Azure F0 (en geniş kota). Kalite için DeepL ve Google’ı aynı test cümleleriyle karşılaştırıp karar verin.

### Sözlük ve bağlam

Bunlar tasarım önerisidir:

1. Oyun paket adına göre sözlük: “HP”, “Quest”, “Loot”, karakter adları. Uzun terim önce eşleşir.
2. Korunacak terimleri çeviriden önce yer tutucuyla değiştirin, sonra geri koyun. ML Kit’in yer tutucuyu bozmadığını test edin.
3. Tek kelimelik arayüz etiketleri için elle hazırlanmış sabit tablo (“Back” → “Geri”).
4. Aynı kutudaki satırları birleştirip cümle olarak çevirin.
5. Önbellek anahtarı: oyun, kaynak dil, hedef dil, normalize metin, sözlük sürümü.

## 4. Oyunlara özgü sorunlar

**Özet:** Bir oyun yakalamayı engelleyebilir veya algılayabilir. Uygulama bunu aşmaya çalışmamalı; kullanıcıya açıkça söylemeli.

### Siyah ekran (FLAG\_SECURE, DRM)

- `FLAG_SECURE` pencereleri MediaProjection görüntüsünde siyah çıkar ([Ostorlab](https://blog.ostorlab.co/understanding-android-flag-secure-screen-security.html)). Erişilebilirlik ekran görüntüsünde güvenli pencere için ayrı bir hata kodu vardır ([.NET Android referansı](https://learn.microsoft.com/en-us/dotnet/api/android.accessibilityservice.accessibilityservice.takescreenshoterror?view=net-android-36.0)).
- Tipik örnekler bankacılık, ödeme ve DRM’li video uygulamalarıdır. **Hangi oyunların etkilendiğine dair liste doğrulanamadı.**
- Tespit (öneri): art arda karelerde piksellerin neredeyse tamamı siyahsa uyarın. Yükleme ekranıyla karışmaması için birkaç saniye bekleyin. Kesin bir “güvenli pencere” sinyali MediaProjection yolunda doğrulanamadı.

### SurfaceView, Vulkan, OpenGL

- MediaProjection, birleştirilmiş ekran çıktısını kopyalar. Bu yüzden çizim API’sinden bağımsız çalışması beklenir. Bu bir teknik çıkarımdır; Vulkan ve OpenGL oyunlarında cihazda test edin.
- `FLAG_SECURE` bazı WebView ve SurfaceView oynatıcıları karartır ([paket belgesi](https://pub.dev/packages/detect_screenshot)).
- Overlay oyunun dosyasına veya sürecine girmez. Yine de ek katman, ekran birleştirmeye yük bindirebilir; FPS etkisini ölçün.

### Algılama ve anti-cheat

| Mekanizma | Oyun ne yapabilir | Sizin için sonuç |
| --- | --- | --- |
| `setHideOverlayWindows(true)`, API 31+ | Üçüncü taraf katmanları gizler ([Ostorlab](https://blog.ostorlab.co/understanding-android-flag-secure-screen-security.html)) | Çeviri görünmez |
| `addScreenRecordingCallback`, API 35+ | Kayıt edildiğini öğrenir (aynı kaynak) | Oyun uyarı verebilir veya kendini kısıtlayabilir |
| Play Integrity “app access risk” | Ekranı yakalayabilecek veya katman çizebilecek uygulamaları görür ([resmi doküman](https://developer.android.com/google/play/integrity/app-access-risk)) | Oyun girişi veya bazı özellikleri engelleyebilir |
| Kendi anti-cheat çözümü | Oyuna göre değişir | Hesap yaptırımı riski **doğrulanamadı** |

- Hangi popüler oyunların bunları uyguladığı **doğrulanamadı**.
- Rekabetçi çevrimiçi oyunlarda kullanmadan önce oyunun kullanım koşullarını okuyun. İlk testleri tek oyunculu oyunlarla yapın.
- Engellenen durumda davranış: yakalamayı durdurun, nedeni gösterin, atlatma yöntemi eklemeyin.

## 5. Performans ve pil

**Özet:** Sürekli OCR yerine “ekran değişti ve duruldu” tetiklemesi gerekir. Bu tür uygulama için güvenilir pil ölçümü bulunamadı.

### Yayımlanmış ölçümler

| Ölçüm | Değer | Koşul ve kaynak |
| --- | --- | --- |
| Japonca OCR turu | 46 ms, 3,2 Hz | POCO X3 NFC, Android 12; proje ekranındaki tek ölçüm ([CameraTranslate](https://github.com/bayurifkialghifari/cameratranslate)) |
| OCR geçişi | 0,35–0,8 s | Geliştirici testi ([TranslateR](https://github.com/xenouno/TranslateR)) |
| ML Kit ja→zh ilk çeviri / 12 çeviri | 0,32 s / 2,68 s | Tek örnek ([overlay-translator](https://github.com/ciddwd/overlay-translator/blob/main/README.en.md)) |

Bunlar geliştirici beyanıdır; farklı cihaz ve koşullardadır, birbiriyle kıyaslanamaz. **Oyun FPS kaybı, CPU/GPU yükü ve pil tüketimi: doğrulanamadı.**

### Strateji (tasarım önerisi)

- Başlangıç: saniyede 2 kare incele, en fazla saniyede 1 OCR. Sonra ölçüme göre ayarlayın.
- Değişim tespiti: kareyi küçük gri görüntüye indirip fark veya algısal özet karşılaştırın. Yalnız değişen bölgeyi OCR’a verin.
- Durulma: daktilo efektli diyaloglarda metin 300–500 ms aynı kalınca çevirin.
- Kullanıcıya “yalnız bu alanı çevir” (diyalog kutusu) ve “düğmeye basınca çevir” modları sunun. İkincisi en az pil harcayan seçenektir.
- İki katmanlı önbellek: bellek içi LRU ve kalıcı Room tablosu.
- Cihaz ısınınca tarama sıklığını düşürün (`PowerManager` termal durumu).

### Ölçüm planı

Aynı oyun sahnesinde 30 dakika, parlaklık sabit, üç koşul: uygulama kapalı, yalnız yakalama, tam hat. Perfetto ile CPU ve kare süresi, `dumpsys batterystats` ile enerji ölçün.

## 6. Yasal ve politika konuları

**Özet:** MediaProjection + overlay ile Play’e koymak mümkün görünüyor, ama onay garantisi yok. Bu bölüm genel bilgidir, hukuki tavsiye değildir.

### Google Play koşulları

| Konu | Gereken | Kaynak |
| --- | --- | --- |
| Foreground service | Play Console’da tür beyanı, açıklama ve kullanım videosu | [Play yardım](https://support.google.com/googleplay/android-developer/answer/13392821) |
| Erişilebilirlik (kullanılırsa) | Ayrı belirgin açıklama, onay, beyan ve video; `isAccessibilityTool` işaretlenmemeli | [Play politikası](https://support.google.com/googleplay/android-developer/answer/10964491) |
| Erişilebilirlikle otomasyon | Kendi başına karar verip eylem yürütme yasak | [aynı konuda derleme](https://ppc.land/accessibility-permission/) |
| Hedef API | Yeni uygulamalar Android 16 (API 36) hedeflemeli | [CatDoes](https://catdoes.com/blog/how-to-publish-app-on-google-play) |
| Yeni kişisel hesap | 25 $ tek sefer; 12 test kullanıcısıyla 14 gün kapalı test | [derleme](https://goingstellar.ro/research/google-play-developer-account-2026-personal-vs-organization/) |

- **Dikkat:** `mediaProjection` servisi için listelenen kullanım “yansıtma, yayın, kayıt” odaklıdır. Ekran çevirisi adıyla geçmiyor; inceleme ekibinin soru sorabileceğini varsayın.
- SYSTEM\_ALERT\_WINDOW için bu amaca özgü bir Play kuralı **doğrulanamadı**.
- Öneri: ilk açılışta ekranın ne zaman okunduğunu, görüntünün saklanmadığını ve bulut modunda hangi metnin gönderildiğini açıkça gösterin. Gizlilik politikası ve Veri Güvenliği formunu buna göre doldurun. ML Kit için Google’ın [veri beyanı sayfasını](https://developers.google.com/ml-kit/android-data-disclosure) inceleyin.

### Telif ve oyun koşulları

- Türk hukukunda eseri işleme (çeviri dahil) hakkı eser sahibine aittir (FSEK m.21) ([inceleme](https://dergipark.org.tr/en/download/article-file/199324)).
- Şahsi kullanım istisnası (m.38) kâr amacı ve yayımlama olmadan **çoğaltmaya** ilişkindir; bilgisayar programları için ayrı hükümler vardır ([aktarım](https://www.r10.net/1060590092-post5.html), forum kaynağı, zayıf). Anlık ekran çevirisine uygulanıp uygulanmadığı **doğrulanamadı**.
- Risk azaltma: çevirileri topluca paylaşmayın, oyun metni veya görsel dağıtmayın, mağaza sayfasında oyun adı ve görselini izinsiz kullanmayın.
- Bazı oyunların kullanım koşulları üçüncü taraf araçları yasaklayabilir. Oyun bazında okuyun.

### Kişisel kullanım ve yayınlama

|  | Kişisel | Yayınlama |
| --- | --- | --- |
| Play incelemesi | Yok | Var |
| Anahtar yönetimi | Kendi anahtarınız yeterli | Proxy veya kullanıcı anahtarı |
| Sorumluluk | Sınırlı kullanım | Gizlilik, atıf, telif şikâyetleri |
| Dağıtım kuralı | Geliştirici doğrulaması yaygınlaşıyor | Play hesabı doğrulaması |

Android geliştirici doğrulaması Play dışı kurulumları da kapsıyor. 30 Eylül 2026’da Brezilya, Endonezya, Singapur ve Tayland’da başladı; 2027’de küresel olacak ([resmi sayfa](https://developer.android.com/developer-verification/guides)). `adb` ile kendi cihazınıza kurulum doğrulama istemez ([resmi SSS](https://developer.android.com/developer-verification/guides/faq?hl=en)). En fazla 20 cihaz için ücretsiz sınırlı dağıtım hesabı vardır ([resmi sayfa](https://developer.android.com/developer-verification)). Türkiye için kesin tarih **doğrulanamadı**. Bazı derlemeler Ocak 2027 diyor; resmi sayfa yalnız “2027” diyor, onu esas alın.

## 7. Mevcut açık kaynak projeler

**Özet:** Fikir defalarca uygulanmış ve kodlar incelenebiliyor. En yararlı başlangıç noktaları overlay-translator (Apache-2.0) ve AutoScreenTranslator (maske yaklaşımı).

| Proje | Teknoloji | Durum ve ders | Lisans |
| --- | --- | --- | --- |
| [overlay-translator](https://github.com/ciddwd/overlay-translator) | ML Kit, PaddleOCR, çevrimiçi OCR; ML Kit, yerel LLM, DeepL, Google | Geniş kapsamlı; video çevirisi hâlâ geliştiriliyor | Apache-2.0 (model lisansları ayrı) |
| [AutoScreenTranslator](https://github.com/andri-andreal/AutoScreenTranslator) | Kotlin Multiplatform, ML Kit OCR, dil tespiti, çeviri | Overlay kutularını OCR’dan önce maskeler; döndürme ve bulut sağlayıcı depoda ayrıca not edilmiş | Doğrulanamadı |
| [Translate-Your-Screen](https://github.com/kilkproduct/Translate-Your-Screen) | Compose, ML Kit OCR, ONNX, Rust ile karo farkı | Depo, kullanılabilir çeviri paketi olmadığını ve cihazda derlenmediğini belirtiyor | GPL-3.0 |
| [aidanpark/screen-translator](https://github.com/aidanpark/screen-translator) | MediaProjection, ML Kit, PP-OCRv5 | Takılabilir OCR mimarisi iyi örnek | 23.09.2026 sonrası ticari kullanım yasak; öncesi Apache-2.0 |
| [mzalhariz/screen-translator](https://github.com/mzalhariz/screen-translator) | AccessibilityService metin ağacı, ML Kit | OCR’sız, kaydırmayı izler; çoğu oyunda metin ağacı bulunmaz | MIT |
| [TranslateR](https://github.com/xenouno/TranslateR) | Metin ağacı + OCR yedeği | Oyunlar yalnız OCR ile; saniyede en fazla bir yakalama | Doğrulanamadı |
| [ervareza/screen-translator](https://github.com/ervareza/screen-translator) | ML Kit, erişilebilirlik | Manga odaklı; hareketsizlikte çevirir | MIT |
| [Bubble Android](https://github.com/AprionoN-Officials/Bubble-Android/wiki/Features-Guide) | ML Kit, PaddleOCR, Tesseract, Opus-MT | Üç OCR motorlu hibrit örneği | Doğrulanamadı |

- GPL-3.0 koddan parça alıp dağıtırsanız uygulamanızın kaynağını da GPL ile açmanız gerekir. Lisansı “doğrulanamadı” olan depodan kod kopyalamayın.
- Kodları çalıştırıp denemedim; tablo depo açıklamalarına dayanır.

## 8. API anahtarları ve yapılandırma

**Özet:** ML Kit OCR, dil tespiti ve cihaz içi çeviri API anahtarı istemez. Anahtar yalnız bulut servislerinde gerekir ve APK’ya gömülen her anahtar çıkarılabilir kabul edilmelidir.

- ML Kit’in anahtarsız çalıştığını açık kaynak projeler doğruluyor ([AutoScreenTranslator](https://github.com/andri-andreal/AutoScreenTranslator), [mzalhariz](https://github.com/mzalhariz/screen-translator)). İlk model indirmesi için internet gerekir.

### Saklama yöntemleri

| Yöntem | Ne sağlar | Ne sağlamaz | Öneri |
| --- | --- | --- | --- |
| `local.properties` + `BuildConfig` | Anahtar Git’e girmez | APK’dan çıkarılabilir | Yalnız kendi cihazınızdaki sürüm |
| Kullanıcının kendi anahtarını girmesi, Keystore anahtarıyla şifreli saklama | APK’da sır yok, fatura kullanıcının | Root’lu cihazda tam koruma yok | Açık kaynak veya küçük dağıtım |
| Sunucu üzerinden proxy | Sır sunucuda kalır, kota ve iptal sizde | Sunucu maliyeti, kimlik doğrulama gerekir | Play’de ortak anahtarla dağıtım |

Android Keystore rastgele bir API metnini “gizlemez”; şifreleme anahtarını korur. Proxy kullanırsanız uç noktayı Play Integrity, hız sınırı ve kullanıcı başına kota ile koruyun.

### Git’e girmemesi için

```
# .gitignore
local.properties
secrets.properties
*.jks
*.keystore
.env
```

Derlemede önce `local.properties`, yoksa ortam değişkeni (ör. `AZURE_TRANSLATOR_KEY`) okunsun, o da yoksa boş metin kullanılsın. CI’da gizli değişken kullanın. Anahtar bir kez commit edildiyse silmek yetmez, iptal edip yenileyin.

### Kısıtlama ve faturalandırma

- Google anahtarlarında Android uygulaması (paket adı + SHA-1), API kısıtı ve sunucu için IP kısıtı tanımlanabilir ([Google Cloud kimlik doğrulama dokümanı](https://docs.cloud.google.com/docs/authentication/api-keys)). Play App Signing kullanıyorsanız Play’in imza parmak izini de ekleyin.
- Android kısıtı HTTP başlıklarıyla denetlenir (`X-Android-Package`, `X-Android-Cert`). Başlıklar taklit edilebileceğinden bunu tek koruma saymayın.
- **Bütçe uyarısı harcamayı durdurmaz** ([Google güvenlik rehberi](https://developers.google.com/maps/api-security-best-practices)). Ayrıca API kota sınırı koyun.
- DeepL ve Azure anahtarlarında paket adı kısıtı olup olmadığı **doğrulanamadı**; proxy varsayın. DeepL Developer planı ücret çıkaramaz, kota bitince durur ([TranslateRocket](https://translaterocket.com/api-keys/deepl-api-key/)).

### Yedekleme (fallback) mantığı

1. Anahtar yoksa doğrudan ML Kit.
2. Anahtar varsa: önbellek → bulut (kısa zaman aşımı, ör. 1,5 s) → hata halinde ML Kit.
3. 401/403: bulutu kapat, kullanıcıya bildir. 429 veya kota bitti: bir süre ML Kit’te kal.
4. ML Kit modeli de inmemişse orijinal metni gösterin ve indirme isteyin.

Bu yüzden `Translator` adında tek bir arayüz ve arkasında değiştirilebilir sağlayıcılar kullanın.

## 9. Geliştirme yol haritası ve araçlar

**Özet:** Kotlin, minSdk 29, targetSdk 36 ve ML Kit ile tek geliştirici için kişisel kullanılabilir bir MVP yaklaşık 4–6 haftada çıkabilir. Süre bir planlama tahminidir, doğrulanmış veri değildir.

### Teknoloji yığını

| Alan | Öneri |
| --- | --- |
| Dil ve eşzamanlılık | Kotlin, Coroutines, Flow (güncel kararlı sürümler) |
| Arayüz | Ayarlar: Jetpack Compose; overlay: tek özel `View` + Canvas |
| OCR | `com.google.mlkit:text-recognition` 16.0.1 (+ Japonca, Çince, Korece paketleri) |
| Dil tespiti | `com.google.mlkit:language-id` 17.0.6 |
| Çeviri | `com.google.mlkit:translate` 17.0.3 |
| Veri | DataStore (ayar), Room (önbellek, sözlük) |
| SDK | minSdk 29 (öneri), targetSdk en az 36; Android 17 cihazda ayrıca test |

Sürümler [ML Kit sürüm notlarından](https://developers.google.com/ml-kit/release-notes) alındı. 8 Aralık 2026 güncellemesi ML Kit ortak kütüphanesinin asgari SDK’sını 23’e çıkardı; minSdk 29 bunu karşılar.

### MVP adımları (tahmini)

| Adım | İçerik | Süre |
| --- | --- | --- |
| 1 | Onay, foreground service, `ImageReader`’dan tek kare | 3–5 gün |
| 2 | Düğmeyle OCR, kutuları overlay’de doğru konumda gösterme | 1 hafta |
| 3 | ML Kit çeviri, dil seçimi, model indirme | 3–5 gün |
| 4 | Değişim tespiti, önbellek, otomatik mod | 1 hafta |
| 5 | Döndürme, tek uygulama modu, kilit ve durdurma, sözlük | 1 hafta |
| 6 | Gerçek cihaz testi ve ayar | 1 hafta |

Play’de yayın buna ek olarak en az 14 günlük kapalı test ve inceleme süresi ister.

### Test stratejisi

- **Sürümler:** Android 10–11 (eski davranış), 14, 15 QPR1+, 16, 17.
- **Cihazlar:** bir Pixel, bir Samsung, bir Xiaomi; düşük ve orta sınıf; bir tablet.
- **Oyun türleri:** görsel roman, sıra tabanlı RPG, piksel yazı tipli oyun, Japonca oyun, Rusça arayüz (Kiril sınırını görmek için), Unity ve Unreal tabanlı 3B oyun.
- **Senaryolar:** döndürme, bölünmüş ekran, çentik, kilitleme, başka bir ekran kaydının başlaması, uçak modu, dokunmanın oyuna geçmesi.
- **Otomatik:** kayıtlı ekran görüntüsü seti üzerinde OCR ve yerleşim regresyon testi.

### Maliyetler

| Kalem | Tutar |
| --- | --- |
| Android Studio, ML Kit | Ücretsiz |
| Play Console | 25 $ tek sefer ([derleme](https://goingstellar.ro/research/google-play-developer-account-2026-personal-vs-organization/)) |
| Bulut çeviri | İsteğe bağlı; bölüm 3’teki kotalar |
| Proxy sunucu | Sağlayıcıya göre; doğrulanmadı |
| Test cihazları | Eldekine göre |

## Özet tablo

Kaynak bağlantıları ilgili bölümlerdedir.

### Kesin bilinenler

| Bulgu | Bölüm |
| --- | --- |
| Android 14+ her projeksiyon oturumunda onay ister; `mediaProjection` foreground service zorunlu | 1 |
| Android 15 QPR1+ kilitlenince projeksiyon durur | 1 |
| Geçirgen overlay en fazla 0,8 opaklıkta dokunmayı geçirir | 1 |
| ML Kit OCR Kiril ve Arap alfabesini kapsamaz | 2 |
| Dil tespiti varsayılan eşiği 0,5 | 2 |
| Dil modeli yaklaşık 30 MB; İngilizce ara dil; Google atfı zorunlu | 3 |
| ML Kit için API anahtarı gerekmez | 8 |
| `FLAG_SECURE` içerik siyah çıkar; oyun overlay’i gizleyebilir veya algılayabilir | 4 |

### Doğrulanması gerekenler

| Konu | Nasıl doğrulanır |
| --- | --- |
| Oyun ekranlarında OCR doğruluğu | 200 görüntülük kendi test seti |
| Kısa metinde dil tespiti | Aynı setin etiketli parçaları |
| Türkçe oyun çevirisi kalitesi | Kör karşılaştırma: ML Kit, DeepL, Google, Azure |
| Pil, CPU, FPS etkisi | 30 dakikalık A/B ölçümü |
| Tek uygulama modunda overlay hizalaması | Android 14+ cihazda deneme |
| Android 16 ve 17’ye özgü MediaProjection değişiklikleri | Davranış değişikliği sayfaları |
| Hedef oyunların anti-cheat ve koşulları | Oyun bazında okuma ve deneme |
| Azure F0 süresi, bulut gizlilik koşulları, gecikme | Sağlayıcıların resmi sayfaları, ölçüm |

### Riskler

| Risk | Olasılık (yargım) | Önlem |
| --- | --- | --- |
| Süslü yazıda OCR yetersiz | Yüksek | Takılabilir OCR, PaddleOCR denemesi, alan seçimi |
| ML Kit Türkçe kalitesi düşük | Orta | Sözlük, isteğe bağlı bulut |
| Isınma ve pil | Orta | Tetiklemeli tarama, manuel mod |
| Play incelemesinde ret veya soru | Orta | Erişilebilirliksiz sürüm, net açıklama ve video |
| Oyun yakalamayı veya katmanı engeller | Oyuna bağlı | Açık uyarı, atlatma yok |
| Bulut anahtarının çalınması | Gömülürse yüksek | Proxy veya kullanıcı anahtarı, kota |

## İlk 3 somut adım

1. **Yakalama ve overlay prototipi (3–5 gün, tahmin):** onay, foreground service, tek kare yakalama, ML Kit kutularını ekrana çizme. Android 14+ cihazda tam ekran ve tek uygulama modunu deneyin.
2. **Ölçüm seti:** oynamak istediğiniz 5 oyundan 200 görüntü toplayın; ML Kit ve PaddleOCR hata oranını ve ML Kit çeviri kalitesini puanlayın.
3. **Dağıtım kararı:** yalnız kişisel mi, Play mi? Play ise erişilebilirliksiz mimariyle gidin ve beyan ile 12 kişilik testi baştan planlayın.
