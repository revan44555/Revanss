# Revanss Studio 1.5

Android oyunlarından imzalı Türkçe APK ve çeviri paketi hazırlamak için bağımsız bir Android uygulaması. Android 8.0 ve üstünü destekler. Paket kimliği `tr.revanss` olduğu için eski Revanss ile birlikte kurulabilir. Eski uygulamanın verilerini doğrudan okuyamaz.

## React Native ve Hermes

Aynı APK’yı yeniden seçerek önceki projeye yeni tarama sonuçlarını ekleyebilirsiniz. **Çeviri** ekranındaki **React Native JSON** filtresi desteklenen sohbet, seçenek, posta ve seslendirme alanlarını gösterir. Onaylı JSON satırları tek APK oluşturulurken doğrudan değiştirilir ve bütün dilleri etkileyebilir.

**Hermes** filtresi `assets/index.android.bundle` içindeki HBC 98 dize tablosundan adayları listeler. Kod çalıştırılmaz. Teknik metinler kalabilir ve bazı diyaloglar eksik olabilir. TMX ile taslak içe aktarılabilir. Onaylı çeviriler TMX ve XLIFF olarak dışa aktarılır. Hermes bayt koduna yazma ve eksik bölünmüş paketlerden kurulum dosyası oluşturma desteklenmez.

## İlk proje

1. **Proje → APK seç** ile çeviri yapma izniniz olan tek bir APK açın. Kaynak dil önerisini kontrol edin. Tahmin sınırlı sözcük listelerine ve yazı sistemine dayanır. Emin değilseniz **Belirsiz** seçin.
2. **Çeviri** sekmesinde önce Android kaynaklarını filtreleyin. Satıra dokunup Türkçe karşılığı girin. Örneğin `Score: %1$d` için `Puan: %1$d` yazın. Taslak kaydı sonradan düzenlenebilir. Onay, metni ortak belleğe de ekler.
3. **Araçlar** bölümünde sözlük ve belleği yönetin. TMX veya XLIFF dosyasındaki uygun eşleşmeler boş hedeflere taslak olarak aktarılır. Aynı yazılıştaki terimlerin farklı bağlamlardaki anlamını kontrol edin.
4. **Paket → İmzalı APK oluştur** üzerinden yerel imzalı oyunu kaydedin. Son Android metnini onayladığınızda bu işlem otomatik önerilir. [Desteklenen oyunlar, kurulum ve imza bilgileri](OYUN.md).
5. **Paket** bölümünde uyarıları inceleyin ve ZIP dosyasını kaydedin. `qa.tsv` her satırın durumunu gösterir. `res/values-tr/revanss.xml` uygun ve onaylı tekil Android dizelerini, `translations.xlf` ve `memory.tmx` onaylanmış metinleri içerir. `plan.txt` uygulama yolunu açıklar.
6. Kaynaktan derleme için oyunun yetkili kaynak projesinde mevcut Türkçe dosyaları yedekleyin. XML'i anahtarlara göre birleştirin. Aynı anahtarı iki kez tanımlamayın. DEX, varlık, stil, dizi ve çoğul kayıtlarını kendi bağlamlarında elle uygulayın. Oyunun normal derleme ve imzalama sürecini kullanın.

Özgün dosyaya dokunulmaz. Türkçe APK ayrı kaydedilir. Dışa aktarılan ZIP bir kurulum paketi değildir. Kapalı oyun arşivleri, bölünmüş APK setleri ve her oyun motorunun özel biçimleri desteklenmez. Tarayıcı en çok 512 MiB boyutunda APK ve genel taramada 5.000 aday metin işler. JSON diyalogları ve Hermes için ayrıca 25.000 satır ayrılır. Diğer sınırlar [tarama notlarında](scan.md) açıklanıyor.

## Gizlilik ve kayıt

Tarama ve elle çeviri çevrimdışı çalışır. Geçici APK kopyası işlem bitince silinir. Kesintiden kalan kopyalar sonraki açılışta temizlenir. Aynı APK içeriği aynı yerel projeyi açar. Kaydedilen metinler ve sözlük uygulamanın özel alanındadır ve ayrıca şifrelenmez. Android yedeklemesi kapalıdır. Proje silinince ortak bellek kalır. Bellek kayıtları ayrıca silinebilir.

Yapay zekâ isteğe bağlıdır. Yeni kurulumlarda NVIDIA üzerinden Qwen 4 (`qwen/qwen4-35b-a3b`) seçilidir. Kendi API anahtarınızı girin. Önceden kaydedilen sağlayıcı ve model korunur. Anahtar Android Keystore ile korunur. Gönderim onayı kaynak metni, dil kodunu ve ilgili sözlük terimlerini kapsar. İsterseniz sahne notu girebilir ve kısa bağlam ekleyebilirsiniz. Varsayılan ikinci kontrol, yalnızca yerel denetimde hata veya uyarı çıkan taslakları aynı servise yeniden gönderir. Her çevrimiçi toplu işlem en fazla 50 Android, React Native JSON veya Hermes metni seçer. Servis ücret alabilir. [Çeviri notları](translation.md) saklama ve iptal davranışını açıklar.

## Derleme ve doğrulama

Linux üzerinde JDK 21, Android SDK Platform 35, Build Tools 35.0.0, Bash, curl, sha256sum, zip ve unzip gerekir. ANDROID_HOME SDK kökünü göstermelidir. Alternatif olarak BT ve ANDROID_JAR değişkenlerini doğrudan ayarlayın.

```sh
sdkmanager "platforms;android-35" "build-tools;35.0.0"
./test.sh
```

Yalnızca APK üretmek için `./build.sh` çalıştırın. Çıktı `build/revanss.apk` yerel deneme anahtarıyla imzalanır. Dağıtım anahtarı kullanılmadı. Yeni bir derleme ortamı farklı bir deneme anahtarı üretir. Farklı imzalarla kurulumda eski uygulama verilerini kaybetmemek için önce çevirilerinizi dışa aktarın.

`test.sh` uygulamayı derler, imzasını doğrular, uygulamanın APK'sını okur ve JVM testlerini çalıştırır. AAPT2 ile örnek paketler üretir, kaydedilen çeviriyi TMX ve XLIFF üzerinden doğrular, Türkçe XML'i örnek APK'ya bağlar ve sonucu kaynak tablosundan okur. GitHub Actions iş akışı aynı betiği çağırır. Android Keystore ve cihazda kurulum için [emülatör testi](OYUN.md) ayrıca çalıştırılır. Canlı sağlayıcı ve uzak CI bu yerel kontrollerin dışındadır. Uzun işlemler uygulama süreci kapatılınca otomatik sürdürülmez.

## İnceleme

[Özgün 171 dosya](envanter.md) · [Arayüz ve iş akışları](ui-review.md) · [Tarama](scan.md) · [Çeviri](translation.md) · [Kalite ve teslim](export.md)

Özgün depo 7c6b60e sürümünde incelendi. Bu proje Java, Android platform API'leri ve Apache 2.0 lisanslı [apksig](assets/apksig-LICENSE.txt) kullanır. İlk derlemede apksig Google Maven deposundan indirilir ve SHA-256 özeti doğrulanır. Özgün Kotlin projesine, Room veritabanına veya Gradle modüllerine bağımlılığı yoktur. Özellik farkları ilgili inceleme notlarında belgelenmiştir.
