# APK incelemesi ve metin kapsamı

## Nelerin çıktıya girebildiği

- `Scanner.java` dosyası SHA-256 özetini alır, APK envanterini ve motor ipuçlarını çıkarır. Bir motor izinin görülmesi, motorun paket biçiminin çözüldüğü anlamına gelmez.
- `AndroidData.java` derlenmiş XML, kaynak tablosu ve DEX dize kayıtlarını okur. Varsayılan, doğrudan ve stilsiz Android metinlerinin kaynağı `res` olur. Türkçe varyant bulunursa kullanıcı birleştirme öncesinde uyarılır. Derlenmiş tabloda özgün `translatable` bayrağı güvenle geri getirilemez. Kullanıcının teknik sabitleri onaylamaması gerekir.
- `TextFiles.java` XML yanında TXT, INI, properties, ARB ve JSON metin adaylarını tarar. JSON taraması anahtarları atlar ve dize sabitlerini ayıklar. Sözdizimi doğrulaması yapmaz. Kaynak dosya ve konum korunur. Bu adaylar ile DEX ve düzen metinleri elle uygulanır.
- İşaretli oyun arşivleri, şifreli içerik, yerel kod ve betikler çalıştırılmaz veya değiştirilmez. Tarama bir kurulum, güvenilirlik ya da imza doğrulaması değildir.

## Sınırlar ve doğrulama

APK en fazla 512 MiB, merkez dizini 8 MiB ve 40.000 girdi olabilir. Bildirilen açılmış boyut tek girdide 256 MiB, toplamda 1 GiB, sıkıştırma oranı en fazla 1.000 kat olabilir. ZIP64 desteklenmez. ARSC ve DEX için dosya başına 24 MiB, diğer seçilen girdiler için 2 MiB ve taranan içerik için toplam 96 MiB ayrılır. En çok 4.096 seçili dosya, 5.000 metin, metin başına 2.048 UTF-16 birimi ve toplam bir milyon birim saklanır. Teknik metin filtresi ve boyut sınırları yüzünden bazı çeviriler görünmeyebilir.

`bash tests/scan-apk.sh` Android 35 araçlarıyla örnek APK üretir ve JVM üzerinde okur. Testler özgün dizeleri, Türkçe varyant uyarısını, yerleşim, dizi, çoğul, stil, emoji ve Japonca metin ayrımını doğrular. Ayrıca sentetik DEX, bozuk ikili dosya, XML bildirimi, yinelenen yol, dizin geçişi, sıkıştırma oranı, iptal ve SHA-256 senaryoları çalışır. Gerçek Android cihazında farklı üreticilerin ZIP ve SAX uygulamaları ayrıca sınanmalıdır.

## APK için Türkçe kaynak tablosu oluşturma

`Localize.apply` tek paketli bir ARSC tablosunu bellekte işler. Yalnızca `res` olarak işaretlenmiş onaylı metinleri seçer. Kalite hatası, yinelenen ad, eksik anahtar, değişen kaynak veya onaysız proje işlem yapılmadan reddedilir. Kaynak APK özetini eşleştirmek çağıran oluşturma akışının görevidir.

Ortak dize havuzunun sonuna yeni metinler eklenir. Mevcut kimlikler korunur. Genel `tr` yapılandırması yoksa oluşturulur. Varsa yalnız seçilen girdiler değiştirilir. Diğer Türkçe çeviriler kalır. `tr-rTR`, ekran veya sürüm niteleyicileri gibi daha özel yapılandırmalar korunur ve Android bunları genel çeviriye tercih edebilir. Bu yöntem oyunun kendi dil seçimi veya harici veri paketleri üzerinde etkili olmayabilir. Yeni tablo tekrar açılarak varsayılan grubun baytları, dil bayrakları, değiştirilmiş kayıtların kimlikleri ve hedef metinler doğrulanır. Uygulamaya ait kod ve varlıklar bu adımda düzenlenmez.

`LocalizeTest` AAPT2 ile derlenmiş bir tabloya Türkçe metin ekler, aynı kayıtları ikinci kez günceller ve önceki Türkçe başlığın korunmasını kontrol eder. Bozuk girdi, eski kaynak metni, çakışan adlar, eksik yer tutucu ve yalnız DEX onayı senaryoları da kapsanır. Ayrı denemelerde AAPT2 ile oluşturulan sıkıştırılmış girişler, seyrek dizinler ve stilli dize havuzu incelendi. Fiziksel cihaz üzerinde kurulum ve oyun içinde dil seçimi ayrıca doğrulanmalıdır.

## React Native ve Hermes 98

Yukarıdaki genel tarama sınırlarına ek olarak JSON diyalogları ve Hermes adayları için toplam 25.000 satır ve iki milyon UTF-16 birimi ayrılır. Standart Android bundle yolu için boyut sınırı 32 MiB’dir. Hermes özellik adları atlanır. Dize kimliği korunur. Dil ve teknik metin filtreleri özellikle tek sözcüklerde eksik veya hatalı sonuç üretebilir. Dosya adları ve alanları tanınan JSON dosyalarında metinler JSON Pointer ile eşleştirilir. Yeniden paketlemede kaynak metin ve işaretçi eşleşmezse işlem durur.
