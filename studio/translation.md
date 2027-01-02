# Çeviri iş akışı

## Bağlam ve ikinci kontrol

Bir satırı açın ve **Çeviri önerisi al** seçeneğini kullanın. Sahne ve üslup notu yalnızca o işlemde gönderilir. Örneğin iki kardeşin tartıştığını ve birbirlerine sen dediklerini yazabilirsiniz. Toplu işlemde not bütün gruba uygulanır. Farklı sahneleri içeren gruplara tek karakterin özelliklerini vermeyin.

- **Bağlam ekle** seçeneği varsayılan olarak kapalıdır. Açtığınızda desteklenen JSON seçimleri için bağlı soru, numaralı metinler için aynı gruptaki en yakın önceki ve sonraki satırlar eklenebilir. Komşu seçenekler konuşma sırası olarak kullanılmaz. Kaynak başına sınır 300 karakterdir. Eşleşen onaylı Türkçe metin en fazla 400 karakter olabilir.
- Ayrıca aynı proje ve aynı kaynaktan ortak sözcük sayısı en yüksek bir onaylı örnek seçilebilir. Hermes tablosunun sırası konuşma sırasını kanıtlamaz. Hermes için bu yüzden komşu dizeler gönderilmez. Sözcük benzerliği aynı sahneyi garanti etmez. Bağlam kapalıyken ek satırlar gönderilmez.
- **Yalnızca şüpheli çevirileri yeniden kontrol et** varsayılan olarak açıktır. İlk çeviri yerel denetimden hatasız ve uyarısız geçerse ikinci istek yapılmaz. Sorun varsa taslak, bulgular ve ilk istekteki alanlar aynı modele gönderilir. Metin başına en çok iki, 50 metin için en çok 100 istek yapılır. İlk yanıt biçim hatası içeriyorsa yalnızca biçimi geçerli bir düzeltme kabul edilir. İlk yanıt geçerliyse ikinci yanıt ancak yeni uyarı eklemeden uyarı sayısını azaltırsa kullanılır. Bağlantı hatası işlemdeki satırı yarıda bırakabilir. İkinci kontrolü kapatmak yerel denetimleri kapatmaz.
- Yaygın alan adı uzantılarında adres değişikliği biçim hatası sayılır. Bu denetim bağlantının tüm yolunu veya bulmacanın anlamını doğrulamaz.
- Kullanıcı tarafından daha önce yazılmış taslak gönderilmez. Yeni öneriyi mevcut taslakla karşılaştırabilirsiniz. Kabul edilen öneri de taslak kalır. Onaylı satırlar toplu işlemde değiştirilmez.
- Sayı, hitap, satır sonu, tekrarlanan sözcük, soru işareti ve olası çevrilmemiş ifadeler için uyarılar yereldir. İçe aktarılan TMX dosyalarına da uygulanır. Özel adlar, kasıtlı tekrar ve Türkçeye uygun yeniden ifade etme yanlış uyarılara yol açabilir.

## Kaliteyi ölçme

Aynı model, aynı sözlük ve aynı satırlarla bağlam kapalı, bağlam açık ve ikinci kontrol açık sürümleri karşılaştırın. İsimler ve ipuçları, olumsuzluk, konuşan kişi, eksik bilgi, doğal Türkçe ve terim tutarlılığını sahneyi bilen bir okuyucuya sürüm adlarını gizleyerek değerlendirtin. Bulmacanın çözümünü veya seçimin anlamını değiştiren hataları ayrı sayın. Uyarı sayısı doğruluk yüzdesi vermez.

Tasarım için [Voita ve diğerlerinin bağlam çalışması](https://aclanthology.org/P19-1116/), [Kim ve diğerlerinin kısa bağlam incelemesi](https://aclanthology.org/D19-6503/) ve [Freitag ve diğerlerinin uzman değerlendirmesi](https://aclanthology.org/2021.tacl-1.87/) dikkate alındı. Bu çalışmalar Studio'nun Türkçe başarısını ölçmez. Yerel testler sağlayıcı yanıtlarını taklit ederek veri seçimini ve karar kurallarını doğrular.


## Kullanım

Bir kaynağı Türkçeye çevirip onaylayın. Aynı kaynak metin başka bir projede de açıldığında çeviri belleği eşleşmesi görünür. Bellek her kaynak için son onaylanan karşılığı tutar. Aynı yazım farklı oyunlarda başka anlamlara gelebileceği için önerileri tek tek kontrol edin. Bir onayı kaldırmak önceki bellek kaydını silmez. Bellek ekranından kaydı değiştirebilir veya silebilirsiniz.

Sözlüğe örneğin “healing potion” ve “şifa iksiri” ekleyin. Tam sözcük ve sözcük grubu eşleşmeleri editörde gösterilir. Sözlük, çekimli karşılıkları zorunlu tutmaz. Veriler uygulama alanında saklanır. Bellek ve sözlük metinleri şifrelenmez. Uygulamayı kaldırmak yerel verileri siler.

Sağlayıcı isteğe bağlıdır. Ayarlara güvendiğiniz servisin tam sohbet adresini, model kimliğini ve API anahtarını girin. Örnek adresler:

- OpenRouter `https://openrouter.ai/api/v1/chat/completions`
- NVIDIA `https://integrate.api.nvidia.com/v1/chat/completions`

Adres, Android Keystore anahtarıyla yapılan AES-GCM şifrelemesine ek doğrulama verisi olarak bağlanır. Değişiklikte yeni anahtar gerekir. Anahtar yeniden ekranda gösterilmez. Otomatik HTTP yönlendirmeleri kapalıdır. Bir metin veya grup için gönderimi onayladığınızda her kaynak, kaynak dil kodu ve ilgili sözlük terimleri ayrı istekle iletilir. Sağlayıcının fiyatlarını ve veri saklama politikasını kontrol edin.

Toplu bellek kullanımı, boş hedefleri yerel olarak doldurur. Çevrimiçi toplu işlem bellekte bulunmayan, en fazla 4096 karakterlik varsayılan olarak ilk 50 boş Android, React Native JSON veya Hermes metnini seçer. **Tümünü çevir** seçildiğinde uygun satırların tamamı sırayla gönderilir. Uzun işlemlerde her 50 satırda proje kaydedilir. İlk bağlantı veya yanıt hatasında işlem durur. Durdur düğmesi tamamlanmış taslakları korur. Gönderilmiş talepleri geri alamaz. Etkinlik işlem sürerken yok edilirse tamamlanmamış oturum kaybolabilir.

## NVIDIA ayarları ve bağlantı kontrolü

Yeni kurulumlarda NVIDIA ve Qwen 4 seçilidir. Kayıtlı sağlayıcılar korunur. El ile geçmek için **Ayarlar** bölümündeki HTTPS adresine `https://integrate.api.nvidia.com/v1/chat/completions` ve model alanına `qwen/qwen4-35b-a3b` girin. Kendi anahtarınızı cihazda kaydedin. Canlı denemede bu model Türkçe “Puan” karşılığını ve `%1$d` yer tutucusunu birlikte döndürdü. Model erişimi ve kota hesaba göre değişebilir. Ayarları kaydetmek kendiliğinden istek göndermez.

Yerel yanıt kontrolü için `python3 tests/provider.py` çalıştırın. Ayrı bir canlı bağlantı denemesi için NVIDIA_API_KEY ortam değişkenini güvenli bir gizli değer yöneticisiyle sağlayın ve `python3 tests/provider.py --model qwen/qwen4-35b-a3b` komutunu kullanın. Yalnızca örnek skor metni gider. Bu komut uygulamanın telefon üzerindeki ağ katmanını test etmez.
