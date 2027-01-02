# Türkçe oyun APK’sı oluşturma

## Telefonda

1. Android 8 veya üstünde Studio 1.9 uygulamasını açın. **Kurulu oyunu seç** veya **Dosyadan aç** ile izinli oyunu seçin. Bölünmüş oyunlarda ana APK ve yapılandırma parçaları aynı arşivde olmalı.
2. Kaynak dili kontrol edin. TMX veya XLIFF aktarın, oyun metinlerini düzenleyin ya da çevrimiçi çeviriye izin verin. **Taslakları denetle ve onayla** ile toplu denetimi çalıştırın. Kalanları **Taslakları incele** ekranında kontrol edin.
3. **Paket** sekmesinde imzalanacak çeviri sayısını kontrol edin. Çevrilmeyen ve taslak kalan satırlar özgün hâliyle korunur. Uygun arşivlerde hiç çeviri eklemeden de tek APK oluşturabilirsiniz.
4. Uygulama yeniden açıldıysa özgün APK’yı yeniden seçmeniz istenebilir. SHA-256 özeti farklıysa işlem durur. Çıktı doğrulandıktan sonra Android dosya seçicisinden **yeni bir dosya** kaydedin.
5. Kurulum dosyasını test cihazında açın. Android'in kurulum ekranında gösterdiği uygulama kimliğini ve izinleri kontrol edin. Türkçe dilinde oyunu çalıştırıp her ekranı kontrol edin. Desteklenen cihazlarda oyun Android'in dil ayarını izlemelidir. Oyunun kendi dil seçimi veya daha özel bir bölge kaynağı farklı metin gösterebilir.

## İmzalar ve veriler

Oyun paket adı aynı kalır. Android, farklı sertifikalı bir APK ile yüklü uygulamanın güncellenmesine izin vermez. Kayıtlarınızı kaybetmemek için mevcut oyunu silmeyin. Testi özgün oyunun kurulu olmadığı ayrı bir cihaz veya emülatörde yapın.

Revanss aynı özgün dosyadan üretilen APK'ları, aynı kurulumda aynı Android Keystore anahtarıyla imzalar. Farklı kaynak APK özetlerine ayrı anahtarlar atanır. Bu anahtarlar oyun yayıncısına ait değildir. Anahtarlar dışa aktarılmaz. Uygulamanın kaldırılması veya verilerinin silinmesi halinde aynı imzayla güncelleme mümkün olmayabilir. Yayın ve mağaza güncellemeleri için yetkili orijinal kaynak projesini ve oyun sahibinin imzalama sürecini kullanın.

## İşlemin kapsamı

- APK'nın derlenmiş Android kaynak tablosuna genel Türkçe yapılandırması eklenir veya güncellenir. Onaylanmamış satırlar ve varsayılan dil korunur. Destek, düz ve doğrudan tanımlı string girdileriyle sınırlıdır.
- Desteklenen JSON alanlarında onaylı metinler doğrudan değiştirilir. Yalnızca hedeflenen dize değerleri güncellenir. Bu işlem her dildeki görünümü etkileyebilir. Hermes 98 dize tablosu da güncellenebilir. Dize kimliği, kaynak metni veya dosya özeti uyuşmazsa yazma durur.
- Kod yeniden derlenmez. Paketleyici DEX ve hedef dışı oyun içeriğini korur, kaynak tablosunu değiştirir, eski imza verilerini ayırır ve ZIP dizinini yeniden yazar. Sıkıştırılmamış kaynaklar 4 bayta, yerel kitaplıklar 16 KiB'a hizalanır. Android Open Source Project tarafından geliştirilen apksig 8.5.2 ile v2 ve v3 imzaları üretilir ve doğrulanır.
- Aynı paket adına, sürüm koduna ve imza sertifikalarına sahip v2 imzalı ana APK ile kod içermeyen config parçaları desteklenir. Gerekli parça türleri denetlenir. OBB, özel sınıf yükleyicisi veya ek Android bileşeni gerektiren modüller, birden çok ana APK, çakışan dosyalar ve çok paketli kaynak tabloları desteklenmez. DEX, oyun motoru dosyaları, diziler, çoğullar, biçimlendirilmiş stil metinleri ve diğer adaylar yalnızca çeviri paketine aktarılır. Eksik oyun verisi, cihaz mimarisi, minimum SDK, çevrimiçi servisler ve yayıncı sertifikası gereksinimleri kurulumu veya çalışmayı engelleyebilir. Lisans, bütünlük ve erişim denetimleri değiştirilmez.
- İmzalama bir güvenlik taraması değildir. Yalnızca güvenilir oyunları kullanın. Kaynak APK ve geçici imzalı ve imzasız dosyalar aynı anda yer kaplayabilir. Yeterli boş alan bırakın.

## Örnek oyun ve testler

`demo` klasöründeki özgün **Star Garden** 4×4 bulmacasında bütün yıldızları yakmaya çalışın. Bir yıldıza dokunmak komşularını da değiştirir. İlk bölümü sol üst ve sağ alt yıldızlara dokunarak tamamlayabilirsiniz.

`./test.sh` önce uygulamayı, ardından İngilizce örneği derler. `demo/translations.tsv` içindeki 11 karşılığı onaylanmış girdi olarak işleyip uygulamayla aynı kaynak güncelleme, paketleme ve imzalama kodunu çalıştırır. Masaüstü testi kendi geçici deneme sertifikasını kullanır. İmzayı, kaynakları ve hizalamayı kontrol eder. Üretilen dosyalar `build/game.apk` ve `build/game-tr.apk` olur.

Ayrı bir Android test emülatörü açıkken ve adb erişimi varken `bash tests/device.sh` çalıştırılabilir. Bu komut uygulama ve test APK'larını kurar. Cihaz üzerinde İngilizce oyunu tarayıp kaydeder, Android Keystore anahtarı üretir, Türkçe APK oluşturur ve iki dildeki başlıkları Android'in kaynak okuyucusuyla kontrol eder. Başarı durumunda APK'yı `build/device-tr.apk` olarak alır, imzayı ve hizalamayı tekrar denetler, ardından oyunu kurup başlatır. Emülatörde başka sertifikayla imzalanmış aynı paket adları bulunmamalıdır.

## Özellik modülleri

Studio, aynı yayıncıya ve sürüme ait uyumlu özellik modüllerini birleştirir. Ek DEX dosyaları, ana APK’nın sınıf sırasını koruyacak şekilde numaralandırılır. Kod içeren yapılandırma parçaları, DEX sınıf çakışmaları, yalıtılmış modüller ve açık modül bağımlılıkları reddedilir. Bu işlemde her DEX için 32 MiB, toplam 100 DEX ve 200.000 sınıf sınırı uygulanır. Yeni bileşen bildirimi veya farklı kaynak paketi gerektiren özellikler desteklenmez.

**Orijinal APK parçalarını kaydet** kurulu sürümü o anki hâliyle yedekler. ZIP oyun kayıtlarını veya çevirileri içermez. Yalnızca dağıtım izniniz olan dosyaları paylaşın.
