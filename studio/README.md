# Revanss Studio 1.7

Android oyunlarından imzalı Türkçe APK ve çeviri paketi hazırlamak için bağımsız bir Android uygulaması. Android 8.0 ve üstünü destekler. Paket kimliği `tr.revanss` olduğu için eski Revanss ile birlikte kurulabilir. Eski uygulamanın verilerini doğrudan okuyamaz.

## Kurulu oyunu seç

Ana ekranda **Kurulu oyunu seç** düğmesine dokunun. Oyunlar önce listelenir. Oyun kategorisi belirtilmeyen uygulamaları ad veya paket kimliği ile arayabilirsiniz. Android’in bu profilde gösterdiği başlatılabilir uygulamalar listelenir. Liste cihaz dışına gönderilmez.

Studio seçilen oyunun ana APK’sını ve Android’in bildirdiği tüm kurulu APK parçalarını okur. Uygun parçalar özel önbellekte birleştirilir. Cihaza indirilmemiş parçalar, OBB dosyaları ve oyun kayıtları alınmaz. Dinamik özellik modülleri desteklenmez. Oyun güncellendiyse yeniden seçin. İmzalanmış çıktıyı **Paket** bölümünden ayrı kaydedin. Farklı imzalı bir oyunun üstüne kurulum yapılamaz. Kayıtlarınızı korumak için ayrı bir cihaz kullanın.

## React Native ve Hermes

Aynı APK’yı yeniden seçerek önceki projeye yeni tarama sonuçlarını ekleyebilirsiniz. **Çeviri** ekranındaki **React Native JSON** filtresi desteklenen sohbet, seçenek, posta ve seslendirme alanlarını gösterir. Onaylı JSON satırları tek APK oluşturulurken doğrudan değiştirilir ve bütün dilleri etkileyebilir.

**Hermes** filtresi `assets/index.android.bundle` içindeki HBC 98 dize tablosundan adayları listeler. Kod çalıştırılmaz. Teknik metinler kalabilir ve bazı diyaloglar eksik olabilir. TMX ile taslak içe aktarılabilir. Onaylı çeviriler TMX ve XLIFF olarak dışa aktarılır. Studio onaylı HBC 98 dizelerini özgün dize kimliklerini koruyarak yeniden yazar, dosya özetini yeniler ve sonucu tekrar okur. Aynı dizeyi kullanan tüm sahneler etkilenebilir. Desteklenmeyen sürümlere yazılmaz.

## İlk proje

1. **Dosyadan aç** ile tek APK veya eksiksiz APKS, XAPK ya da ZIP arşivi açın. Uygulama uygun parçaları birleştirir, metinleri bulur, kaynak dili tahmin eder ve bellekteki tam eşleşmeleri taslaklara aktarır. Kaynak dilini kontrol edin.
2. **Çeviri dosyası yükle** ile TMX veya XLIFF dosyası seçin ya da **Boş metinleri çevir** üzerinden isteğe bağlı yapay zekâyı kullanın. Elle düzenleme için **Çeviri** sekmesini açın.
3. **Taslakları denetle ve onayla** ile biçim hatası ve uyarı bulunmayan uygun satırları topluca onaylayın. Tek sözcüklü veya teknik görünümlü bazı Hermes satırları taslak kalır. Bu denetim anlam doğruluğunu ölçmez. Taslakları ve önemli diyalogları elle inceleyin.
4. **Paket** sekmesinde imzalı APK oluşturun. Birleştirilmiş arşivde onaylı metin yoksa yalnızca birleştirme ve imzalama da yapılabilir. [Destek, imza ve kurulum](OYUN.md).
5. ZIP çıktısında kalite raporu, TMX, XLIFF ve uygun Android dizeleri bulunur. Bu ZIP kurulamaz.

Kaynak dosya korunur. Tek APK veya arşiv en fazla 512 MiB olabilir. Arşivde en fazla 32 APK ve toplam 512 MiB APK verisi desteklenir. Taramada 5.000 genel adaya ek olarak JSON ve Hermes için 25.000 satır ayrılır. [Tarama sınırları](scan.md).

## Gizlilik ve kayıt

Tarama ve elle çeviri çevrimdışı çalışır. Tekrar seçim gerekmemesi için açık oyunun geçici kopyası özel önbellekte tutulur. Proje değişince veya silinince kaldırılır. Kesintiden kalan kopyalar sonraki açılışta temizlenir. Aynı APK içeriği aynı yerel projeyi açar. Kaydedilen metinler ve sözlük uygulamanın özel alanındadır ve ayrıca şifrelenmez. Android yedeklemesi kapalıdır. Proje silinince ortak bellek kalır. Bellek kayıtları ayrıca silinebilir.

Yapay zekâ isteğe bağlıdır. Yeni kurulumlarda NVIDIA üzerinden Qwen 4 (`qwen/qwen4-35b-a3b`) seçilidir. Kendi API anahtarınızı girin. Önceden kaydedilen sağlayıcı ve model korunur. Anahtar Android Keystore ile korunur. Gönderim onayı kaynak metni, dil kodunu ve ilgili sözlük terimlerini kapsar. İsterseniz sahne notu girebilir ve kısa bağlam ekleyebilirsiniz. Varsayılan ikinci kontrol, yalnızca yerel denetimde hata veya uyarı çıkan taslakları aynı servise yeniden gönderir. Varsayılan gönderim 50 satırla sınırlıdır. Tümünü çevir seçeneği uygun boş satırları sırayla işler. Servis ücret alabilir. [Çeviri notları](translation.md) saklama ve iptal davranışını açıklar.

## Derleme ve doğrulama

Linux üzerinde JDK 21, Android SDK Platform 35, Build Tools 35.0.0, Bash, curl, sha256sum, zip ve unzip gerekir. ANDROID_HOME SDK kökünü göstermelidir. Alternatif olarak BT ve ANDROID_JAR değişkenlerini doğrudan ayarlayın.

```sh
sdkmanager "platforms;android-35" "build-tools;35.0.0"
./test.sh
```

Yalnızca APK üretmek için `./build.sh` çalıştırın. Çıktı `build/revanss.apk` yerel deneme anahtarıyla imzalanır. Dağıtım anahtarı kullanılmadı. Yeni bir derleme ortamı farklı bir deneme anahtarı üretir. Farklı imzalarla kurulumda eski uygulama verilerini kaybetmemek için önce çevirilerinizi dışa aktarın.

`test.sh` uygulamayı derler, imzasını doğrular, uygulamanın APK'sını okur ve JVM testlerini çalıştırır. AAPT2 ile örnek paketler üretir, kaydedilen çeviriyi TMX ve XLIFF üzerinden doğrular, Türkçe XML'i örnek APK'ya bağlar ve sonucu kaynak tablosundan okur. Studio testleri eski Gradle projesinin GitHub Actions işinden bağımsızdır. Android Keystore ve cihazda kurulum için [emülatör testi](OYUN.md) ayrıca çalıştırılır. Canlı sağlayıcı ve uzak CI bu yerel kontrollerin dışındadır. Uzun işlemler uygulama süreci kapatılınca otomatik sürdürülmez.

## İnceleme

[Özgün 171 dosya](envanter.md) · [Arayüz ve iş akışları](ui-review.md) · [Tarama](scan.md) · [Çeviri](translation.md) · [Kalite ve teslim](export.md)

Özgün depo 7c6b60e sürümünde incelendi. Bu proje Java, Android platform API'leri ve Apache 2.0 lisanslı [apksig](assets/apksig-LICENSE.txt) kullanır. İlk derlemede apksig Google Maven deposundan ve [ARSCLib 1.4.0](assets/arsclib-NOTICE.txt) Maven Central üzerinden indirilir. İki SHA-256 özeti de doğrulanır. Özgün Kotlin projesine, Room veritabanına veya Gradle modüllerine bağımlılığı yoktur. Özellik farkları ilgili inceleme notlarında belgelenmiştir.
