# Revanss arayüz ve teslim incelemesi

İncelenen kaynak [revan44555/Revanss, 7c6b60e](https://github.com/revan44555/Revanss/tree/7c6b60e216e6c4930effc40ce7528dbc8417c944). Bulgular kaynak koduna, test senaryolarına ve XML dosyalarının yapısal incelemesine dayanıyor. Eski uygulamada cihaz, CI veya canlı ağ testi yapılmadı. Kotlin dosyaları için kök yol `app/src/main/java/com/revanss/app`.

## Öncelikli bulgular

| Öncelik | Gözlem | Etki ve doğrulama |
| --- | --- | --- |
| Yüksek | `MainActivity.kt:1013–1125` içindeki bellek aktarımı, yeni kayıt eklendiğinde kayıtlı anahtarla `runAutoTranslation` çağırabiliyor. `AutoTranslation.kt` dil çiftine göre bekleyen kaynak taslaklarını seçiyor. | Düğmenin adı yalnızca belleğe aktarımı bildiriyor. Önceki projeden taslaklar da ücretli servise gidebilir. İki oyunla deneyip gönderilen metinleri yerel test sunucusunda sayın. Gönderim için ayrıca izin alın ve kapsamı açık projeyle sınırlayın. |
| Yüksek | `MainActivity.kt:117–127, 850–876, 1179` mevcut Türkçe XML'i `MainViewModel` içinde tutuyor. Yeni APK seçildiğinde taslak çıktı kuyruğu temizlenirken bu alan sıfırlanmıyor. | A projesiyle yüklenen XML, B projesinin birleştirmesinde kalabilir. İki farklı APK ve ayırt edici bir kaynak adıyla test edin. Birleştirme girdisini APK özetine bağlayın. |
| Yüksek | `MainActivity.kt:221–266, 1191–1196` dosyaları sırayla ve aynı ad varsa üzerine yazar. Yedek, varsa önceden yüklenen XML'den gelir ve sıranın sonundadır. | Hedef klasördeki önceki çıktılar her durumda yedeklenmez. Disk dolarsa klasör iki sürüm içerebilir. `values/strings.xml` içindeki `patch_exported` mesajı gereğinden güçlü bir güvence verir. Her dışa aktarmaya ayrı dosya veya klasör ayırın. |
| Orta | `analysis/ProjectMetadataEntity.kt` tek satır saklar. `ProjectMetadataRepository.update` okuma ve yazmayı tek işlemde birleştirmez. `ProjectMetadataDao` tam satırı değiştirir. | Eşzamanlı klasör ve tarama güncellemelerinden biri kaybolabilir. `ProjectMetadataRepositoryTest` sıralı işlemleri sahte DAO ile sınar. Gerçek Room üzerinde paralel güncelleme ve proje değişimi eklenmeli. |
| Orta | `TranslationMemoryActivity.kt:308–348` ve `GlossaryActivity.kt:121–165` her kayıt için ayrı görünüm ağacı oluşturur. | Büyük taramalarda ilk çizim ve kaydırma maliyeti artar. 10 bin kayıtla ölçün. Görünür satırları yeniden kullanan bir liste tercih edin. |
| Orta | `WorkflowStep.kt` taramadan hemen sonra yama hazırlamayı önerir. `WorkflowStepsTest` bu sırayı doğrular. | Henüz onaylı çevirisi olmayan projede hazırlama başarısız olabilir. Sonraki adımı bekleyen taslak ve onay sayısına bağlayın. |

## Durum yönetimi ve ekranlar

- `ApkScanWorker.kt` dosyayı arka planda okur, ilerleme bildirir ve küçük bir sonuç döndürür. Asıl rapor `ApkScanResultHolder.kt` içinde iş kimliğine göre en çok dört kayıtla süreç belleğinde kalır. `ApkScanWorkSelector.kt` geçerli iş kimliği biliniyorsa eski sonuca dönmez. `ScanRecoveryPolicy.kt` aynı kurtarma işinin tekrarını sınırlar. İlgili iki test sınıfı bu kararları sınar. İşlem sonlandırma, belge izninin geri alınması ve yeni taramanın eskisini iptal etmesi cihazda ayrıca doğrulanmalı. `MainActivity.kt:527–566` iptal durumunu ayrı göstermiyor.
- `SourceLocaleDialogFragment.kt` dil etiketini doğrular ve bekleyen eylemi geri döndürür. `ScanLogDialogFragment.kt` ile `ModelPickerDialogFragment.kt` ilerleme ve model seçimini ayrı yönetir. `MainViewModel.kt` bekleyen dosyaları ekran döndürme boyunca tutar. Süreç sonlanırsa bu kuyruk kaybolabilir.
- `AndroidManifest.xml` altı etkinliğin yalnızca açılış ekranını dışa açar. `RevanssApplication.kt` cihaz modeli, dil ve sürümü günlüğe ekler. Tanı kaydı paylaşılırken cihaz bilgileri de paylaşılabilir. `SplashActivity.kt` sabit 900 ms bekler. Android 12 ve üzerindeki sistem açılışıyla birlikte ikinci bir bekleme oluşabilir.
- `app/src/main/res` altındaki 15 çizim, yedi düzen ve beş değer XML'i ayrıştırıldı. Dört arka plan, on bir vektör, `UiTheme.kt`, koyu renk paleti ve API 31 açılış stili ortak görünümü sağlıyor. Ana ekran, sözlük, bellek ve ayarlar kaydırılabilir. Günlük ve tarama penceresi ayrı düzenler kullanıyor. `styles.xml` içindeki 50 dp sabit düğme yüksekliğini büyük yazı tipi ve dar ekranda deneyin.
- Varsayılan 287 dize adından 33'ü Türkçe kaynakta mevcut. 254 ad varsayılana düşüyor. `app/lint.xml` tüm eksik çeviri uyarılarını bastırıyor. Bu sayım sabit Kotlin metinlerini veya çevrilmesi gerekmeyen adları ayırmıyor.

## Derleme, test ve kapsam

`settings.gradle.kts` tek uygulama modülü tanımlıyor. Kök ve uygulama Gradle betikleri, `gradle/libs.versions.toml` ve `gradle.properties` birlikte AGP 8.7.3, Kotlin 2.0.21, Java 17, KSP, Room 2.6.1, WorkManager 2.10.5 ve ARSCLib 1.4.0 kullanıyor. Eski sürüm API 24–35 hedefli. Küçültme kapalı ve `proguard-rules.pro` yorumdan ibaret. `.gitignore` yerel anahtarları, ortam dosyalarını ve APK çıktılarını dışarıda tutuyor. Depoda Gradle wrapper bulunmuyor.

`.github/workflows/revanss-android-verification.yml` Gradle 8.9 ile JVM testlerini, lint ve debug derlemesini çalıştıracak şekilde ayarlanmış. `build-worker.yml` çağıran depo sahibini kontrol ediyor, yalnızca okuma izni istiyor, çıktının SHA-256 özetini alıyor ve dosyaları yedi gün tutuyor. Gradle proje betiklerini çalıştırdığı için bu iş güvenilmeyen projeler için yalıtım sağlamaz. Yama dizini olduğunda uyarı verir. Yama uygulama, yüklenen oyunu yeniden paketleme ve yayın imzası bu akışta yapılmaz.

## Belgelerin kodla karşılaştırması

- `README.md` temel amacı açıklıyor. `ROADMAP.md` içindeki son güncellemeler ve `MainActivity.kt` bellek aktarımı ile yama hazırlamanın README'nin erken durum özetinden ileride olduğunu gösteriyor. Bölünmüş APK adlarını sınıflandırmak tüm dil paketlerini taramaya yetmiyor.
- `docs/apk-pipeline.md`, `docs/apk-parser-research.md`, `docs/native-android-survey.md` ve `docs/game-engine-text-survey.md` birlikte okunduğunda tarama başarısı oyundaki tüm konuşmaların bulunduğu anlamına gelmiyor. Yerel kaynak tablosu, kod dizgileri, bölünmüş paketler ve oyun motoru arşivleri ayrı değerlendirilmelidir.
- `docs/arastirma.md`, `docs/architecture.md`, `docs/phase4-8-research.md` ve `docs/phase6-build-worker-design.md` kaynak projeyle çalışma, yalıtım ve yayınlama seçenekleri içeriyor. Bunlar tasarım hedefleridir. Kullanılabilir işlevleri belirlerken giriş seçicisini ve üretilen dosyaları esas alın.
- `docs/real-device-verification.md` bir deneme planı sunuyor. Yeni sürümü doğrularken oradaki eski düğme adlarını ve API 24 tabanını güncelleyin. İzin iptali, bellek doluluğu, erişilebilirlik, çevrimdışı kullanım, ekran döndürme ve gerçek cihazda ağ onayı ayrıca denenmeli.
