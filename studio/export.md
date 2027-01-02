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
