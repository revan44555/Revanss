# Çeviri iş akışı

## Kullanım

Bir kaynağı Türkçeye çevirip onaylayın. Aynı kaynak metin başka bir projede de açıldığında çeviri belleği eşleşmesi görünür. Bellek her kaynak için son onaylanan karşılığı tutar. Aynı yazım farklı oyunlarda başka anlamlara gelebileceği için önerileri tek tek kontrol edin. Bir onayı kaldırmak önceki bellek kaydını silmez. Bellek ekranından kaydı değiştirebilir veya silebilirsiniz.

Sözlüğe örneğin “healing potion” ve “şifa iksiri” ekleyin. Tam sözcük ve sözcük grubu eşleşmeleri editörde gösterilir. Sözlük, çekimli karşılıkları zorunlu tutmaz. Veriler uygulama alanında saklanır. Bellek ve sözlük metinleri şifrelenmez. Uygulamayı kaldırmak yerel verileri siler.

Sağlayıcı isteğe bağlıdır. Ayarlara güvendiğiniz servisin tam sohbet adresini, model kimliğini ve API anahtarını girin. Örnek adresler:

- OpenRouter `https://openrouter.ai/api/v1/chat/completions`
- NVIDIA `https://integrate.api.nvidia.com/v1/chat/completions`

Adres, Android Keystore anahtarıyla yapılan AES-GCM şifrelemesine ek doğrulama verisi olarak bağlanır. Değişiklikte yeni anahtar gerekir. Anahtar yeniden ekranda gösterilmez. Otomatik HTTP yönlendirmeleri kapalıdır. Bir metin veya grup için gönderimi onayladığınızda her kaynak, kaynak dil kodu ve ilgili sözlük terimleri ayrı istekle iletilir. Sağlayıcının fiyatlarını ve veri saklama politikasını kontrol edin.

Toplu bellek kullanımı, boş hedefleri yerel olarak doldurur. Çevrimiçi toplu işlem bellekte bulunmayan, en fazla 4096 karakterlik ilk 50 boş Android, React Native JSON veya Hermes metnini seçer. İlk bağlantı veya yanıt hatasında durur. Durdur düğmesi tamamlanmış taslakları korur. Gönderilmiş talepleri geri alamaz. Etkinlik işlem sürerken yok edilirse tamamlanmamış oturum kaybolabilir.

## Önceki uygulamanın incelenmesi

İncelenen sürüm `7c6b60e`. Aşağıdaki dosyalar `app/src/main/java/com/revanss/app` ve `analysis` altında, testler karşılık gelen test dizinindedir.

- `BatchTranslationCoordinator.kt` önbellek anahtarında sağlayıcı, diller ve kaynak metin var. Kaynak kimliği ve bağlam yalnızca segment kimliğinde. Örneğin “Save” başka bir ekranda başka bir anlam taşısa da yanıt tekrar kullanılabilir. `BatchTranslationCoordinatorTest` aynı metin için farklı kimliği denetler. Bağlama göre farklı yanıt ayrıca sınanmalı.
- `OpenRouterTranslationProvider.kt` zaman aşımı ve 429/503 durumlarında yeniden dener. Koordinatör hatayı tekrar deneyebildiğinden toplam istek sayısı artabilir. `OpenRouterProtocol`, `ProviderModelsClient`, `NvidiaCatalogParser`, `ProviderConfig` ve ilgili testlerde yanıt, model kataloğu ve kimlik bilgisi işleme ayrılmış. Yeni sürümde model elle seçilir ve ücretli istekler otomatik yinelenmez.
- `AutoTranslation.kt` ilk 10 kaynağın en az %80'i geçerse kalanlara devam eder. `TranslationQualityGate` metin biçimini sınar. Anlam doğruluğunun insan tarafından incelenmesi gerekir. Yeni işlemler yalnızca taslak üretir.
- `TranslationMemoryDao`, `TranslationMemoryEngine`, `TranslationMemoryRepository` dil, yer tutucu, işaretleme ve bağlam bilgileriyle adayları sıralar. `ScanToTranslationMemoryMapper` kullanım yerlerini ayırır. `GlossaryEngine` yasak varyant ve harf duyarlılığı kurallarını destekler. Yeni sürümün belleği küçük koleksiyonlarda Türkçe hedef için birebir metin arar. Yaklaşık arama, kategori, sürümleme ve yasak varyantlar taşınmadı.
- `SettingsActivity.kt` kayıtlı anahtarı yeniden giriş alanına yazar. `SecureKeyStore` diskte şifreleme yapar. `AppLog`, `LogRecord`, `LogActivity` hataları saklar ve dışa aktarır. `LogRecordTest` belirli belirteçleri maskeler. Serbest biçimli hata metinlerinde farklı gizli değerler kalabileceğinden yeni araç yanıt gövdelerini günlüğe yazmaz.

`TerminologyTest` sözcük sınırlarını, boş girdiyi ve birleşik Unicode karakterlerini sınar. Telefon üzerinde canlı hizmet, ağ kesintisi, API anahtarı saklama ve ekran döndürme senaryoları ayrıca denenmelidir.

## NVIDIA ayarları ve bağlantı kontrolü

**Ayarlar** bölümündeki HTTPS adresine `https://integrate.api.nvidia.com/v1/chat/completions` ve model alanına `qwen/qwen4-35b-a3b` girin. Kendi anahtarınızı cihazda kaydedin. Canlı denemede bu model Türkçe “Puan” karşılığını ve `%1$d` yer tutucusunu birlikte döndürdü. Model erişimi ve kota hesaba göre değişebilir. Ayarları kaydetmek kendiliğinden istek göndermez.

Yerel yanıt kontrolü için `python3 tests/provider.py` çalıştırın. Ayrı bir canlı bağlantı denemesi için NVIDIA_API_KEY ortam değişkenini güvenli bir gizli değer yöneticisiyle sağlayın ve `python3 tests/provider.py --model qwen/qwen4-35b-a3b` komutunu kullanın. Yalnızca örnek skor metni gider. Bu komut uygulamanın telefon üzerindeki ağ katmanını test etmez.
