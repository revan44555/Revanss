# Denetim ve teslim

## Teslim paketini kullanma

ZIP içindeki `plan.txt` kaynak APK'nin SHA-256 özetini, kapsamı ve uygulama adımlarını verir. `qa.tsv` her girdinin durumunu, hataları ve uyarıları gösterir. Elektronik tablo uygulamalarının formül çalıştırmasını önlemek için köken ve anahtarların başına tek tırnak eklenir.

1. Geçerli, onaylı ve tekil varsayılan Android dizgilerini `res/values-tr/revanss.xml` içinde bulun. Aynı anahtarı ikinci kez tanımlamadan yetkili kaynak projesinin Türkçe kaynaklarına birleştirin. Varsayılan dilde bulunmayan anahtarlar derleme sırasında elenebilir.
2. DEX ve varlık metinleri için `translations.xlf` içindeki köken ve anahtar notlarını kullanın. Bunların kaynakta uygulanacağı yerler oyuna bağlıdır. Paket girdi APK'sini değiştirmez. Çevirileri ayrı bir dalda tutarak geri alabilirsiniz.
3. `memory.tmx` ve XLIFF 2.0 dosyaları tüm kökenlerin geçerli ve onaylı karşılıklarını taşır. Kaynak dil seçilmemişse `und` kullanılır. Oyun metinlerini içerdiğinden ZIP'i yalnızca ilgili kişilerle paylaşın.

Düz metinli UTF-8 TMX 1.4, XLIFF 1.2 ve 2.0/2.1 dosyalarında Türkçe hedefler okunur. Bir kaynak için birden fazla farklı karşılık, iç içe biçimlendirme kodları veya açıkça çevrilemez işareti olan kayıtlar atlanır. İçe aktarma onay vermez. SAX okuyucu DTD ve dış varlıkları reddeder. Sınırlar 16.777.216 UTF-16 kod birimi, 300.000 öğe, 64 katman, öğe başına 128 öznitelik ve alan başına 16.384 kod birimidir. Çok büyük dışa aktarımlar bu sınırları aşabilir.

## Kapsam ve doğrulama

`Quality` boş çeviriyi, kayıp veya değişmiş yer tutucuları, baştaki ve sondaki boşlukları, etiket sırasını ve geçersiz XML karakterlerini denetler. Numaralı printf argümanları yeniden sıralanabilir. Uzunluk, teknik adlar ve kaynakla aynı çeviri için insan kararı gerekir. Karmaşık ICU kalıpları tam olarak ayrıştırılmaz. Çoğullar, diziler, stil aralıkları ve kaynak öznitelikleri otomatik yeniden kurulmaz. Kaynak XML'e yazılan metinler kaçışlanır. `formatted="false"` biçim denetimini derleme aşamasında kapattığı için kaynak projenin özgün özniteliklerini gözden geçirin.

`tests/ExportTest.java` hatalı çeviriler, onay, yinelenen anahtarlar, biçim karakterleri, ZIP içeriği, iki biçimde karşılıklı aktarım, çakışmalar, DTD ve bozuk XML örneklerini sınar. İsteğe bağlı ilk argüman üretilen örnek XML'in yazılacağı yoldur. Örnek, Android Build Tools 35 ile derlendi ve varsayılan kaynakları içeren deneme paketine bağlandı. AAPT2 çıktısında Türkçe metin, tırnak, emoji ve baştaki @ işareti doğrulandı. Cihazda görüntüleme ve karmaşık oyun metinlerinin anlam denetimi bu testin dışında kalır.

## Önceki sürümde incelenen bileşenler

`7c6b60e` sürümünün analiz katmanındaki aşağıdaki bileşenler ve karşılık gelen JVM testleri yeni tasarımın sınırlarını belirledi.

- `TranslationQualityGate` numarasız printf parametrelerini de sıraladığı için tipleri farklı iki parametre yer değiştirdiğinde eşit sayabiliyor. `ResourceQaAnalyzer` ise numarasız parametrelerin sırasını koruyor. Yeni sürüm editörde ve teslimde tek denetim kullanıyor.
- `ResourcePatchPlanner` aynı kaynak metnini ve türünü eşleştirirken kaynak kimliğini zorunlu tutmuyor. Örneğin iki farklı menüdeki “Save” için alternatif onaylar çakışabilir. Yeni XML yazıcısı doğrudan incelemesi yapılan satırı kullanır. Eski `ResourceMergeEngine` mevcut hedef XML'i ve yedeğini işleyebiliyor. APK içinden özgün kaynak proje alınamadığı için yeni paket birleştirmeyi kaynak proje sahibine bırakır.
- `ValuesResourceParser`, `AndroidLocaleQualifier` ve `LocaleConfigGenerator` kaynak ağaçlarındaki dizi, çoğul, bölge ve yapılandırma ayrımlarına odaklanıyor. Derlenmiş APK'den aynı bilgileri eksiksiz çıkarmak mümkün olmayabilir. `ManifestDiffEngine`, `BoundedContextBuilder` ve `ReviewFlagEngine` sırasıyla sürümler arası karşılaştırma, sınırlı bağlam ve insan denetimi işaretleri sağlıyor. Yeni paket tek bir APK özetiyle ilişkilidir.
- `SafeXmlPullParser` SAX olaylarını bellekte saklıyor. Yeni okuyucu yalnızca geçerli çiftleri, çakışmaları ve o anki ayrıştırma durumunu saklar. `SafeXmlSerializer`, `TmxCodec`, `XliffCodec` ve `Xliff2Codec` testlerindeki kaçışlama ve iç içe kodları atlama davranışları korundu. Eski özel üstverilerin tümü ve UTF-16 aktarımı desteklenmiyor.
- `PatchBundle.fromJson` liste olmayan dosya alanını boş listeye, eksik şema sürümünü varsayılan sürüme dönüştürebiliyor. `docs/phase6-build-worker-design.md` ve `.github/workflows/build-worker.yml` güvenilen kaynak deposunda debug derlemesini tarif ediyor. İş akışı yamayı otomatik uygulamıyor. Yeni teslim dosyası sabit ZIP yolları kullanıyor ve dışarıdan Gradle kodu çalıştırmıyor. Eski JSON sözleşmesiyle uyumlu değildir.
