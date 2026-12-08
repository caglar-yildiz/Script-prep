# Google Play'e yayın rehberi

Bu belge Memo Everything'i (`com.memoeverything.app`) Google Play'e çıkarmak için gereken adımları sırayla listeler. Kod tarafı hazır; aşağıdaki işlerin çoğu Play Console'da senin yapman gereken adımlar. Play Console İngilizce kullanıldığı için menü adları İngilizce yazıldı.

## Durum (8 Aralık 2026)

**Üretim erişimi onaylandı (8 Aralık).** Üretime çıkacak AAB: **1.0.0 (113)**, *Build Play Store bundle* #13 (`main` 1e79f96; ondan sonra uygulama kodu değişmedi). Kalan iş §6.2 ve §6.3.

Tamam:
- [x] Kapalı test (**Closed testing – Alpha**) açık; **12 test eden 10 gündür** kesintisiz katılımda. 14 gün yaklaşık **6 Aralık**'ta doluyor.
- [x] AAB **111** (main'deki *Build Play Store bundle* #11; arka planda prova düzeltmesi dahil) kapalı teste yüklendi ve ön plan hizmeti beyanıyla birlikte incelemeye gönderildi (2 Aralık).
- [x] Ön plan hizmeti beyanı: Media playback, Microphone, Data sync; iki video (bkz. §5).
- [x] Ürünler: `memo_premium` (`monthly`, `yearly`; 20 Kasım'dan beri aktif) ve `memo_extra_script` (2 Aralık).
- [x] Firebase'e Play'in uygulama imzalama anahtarının SHA-1 ve SHA-256'sı eklendi (Google ile giriş için).
- [x] `memo-studio` servis hesabı Play Console'a davet edildi (finansal veriler + sipariş/abonelik yönetimi).
- [x] Lisans testi: geliştirici hesabının Gmail'i zaten lisans test edeni (hesap düzeyinde, bütün uygulamalara geçerli).

- [x] Testers Community raporu geldi (3 Aralık): hata yok, dört öneri (mağaza metinlerinde ASO, yeni kullanıcıya tanıtım, özellik anlatan ekran görüntüleri, e-postayla giriş). Hepsi yapıldı; ayrıca Ayarlar'a *Geri bildirim gönder*, *Memo Everything'i değerlendir* ve *Uygulama turu* eklendi (bkz. §6.1, 8. soru).

Sırada:
1. Firebase Console → **Authentication → Sign-in method → Email/Password** → *Enable* (bkz. `docs/ensemble-setup.md` 3. adım). Açılmazsa uygulamadaki e-postayla giriş hata verir.
2. Geri bildirim değişikliklerini kapalı teste yükle: *Build Play Store bundle* → yeni AAB → Closed testing – Alpha. Testçiler 14 güne kadar katılımda kalsın.
3. Play'den yeni sürüme güncelle ve §4'teki **test listesini** uygula (e-postayla giriş, tanıtım ve ipuçları dahil).
4. **Store presence → Main store listing**: §7'deki metinleri her dile yapıştır; ekran görüntülerini `marketing/store-screenshots/out/<dil>/` altındaki dosyalarla değiştir (§5, *Görseller*).
5. 14 gün dolunca **Apply for production** (§6.1, cevaplar hazır; köşeli parantezli yerleri düzelt).
6. Üretim sürümü (§6.2): *Build Play Store bundle*'dan 1.0.0 adlı yeni bir AAB, sürüm notları (§6.3), kademeli yayın.

## 0. Özet takvim

1. Yükleme anahtarı oluştur ve GitHub'a ekle (15 dk).
2. İlk imzalı AAB'yi üret, Play Console'da uygulamayı oluşturup **Dahili test**e yükle (1 saat).
3. Abonelik ürününü oluştur, lisans test kullanıcısıyla satın almayı dene (1 saat).
4. Mağaza sayfası, gizlilik politikası, Data safety, içerik derecelendirmesi (2–3 saat).
5. **Kapalı test**: en az 12 test kullanıcısı, kesintisiz 14 gün (zorunlu, kişisel hesap).
6. Üretime erişim başvurusu → onay → yayın.

## 1. Yükleme anahtarı (upload key)

Kendi bilgisayarında bir kez çalıştır ve dosyayı güvenli bir yerde yedekle. Bu anahtar kaybolursa Play Console'dan sıfırlama istemek gerekir.

```sh
keytool -genkeypair -v -keystore memo-upload.jks -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 memo-upload.jks > memo-upload.b64   # macOS: base64 -i memo-upload.jks -o memo-upload.b64
```

GitHub → depo → Settings → **Environments → play-signing** → **Add environment secret** (iş akışları bu ortamı kullanır):

| Secret | Değer |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | `memo-upload.b64` dosyasının içeriği |
| `RELEASE_KEYSTORE_PASSWORD` | keystore parolası |
| `RELEASE_KEY_ALIAS` | `upload` |
| `RELEASE_KEY_PASSWORD` | anahtar parolası |

Play Console'da **Play App Signing** açık kalsın (varsayılan): Google asıl imzalama anahtarını saklar, sen yalnızca yükleme anahtarını kullanırsın.

## 2. İmzalı App Bundle (AAB)

- GitHub → Actions → **Build Play Store bundle** (`main.yml`, yalnızca `main` dalında) → *Run workflow*.
- İş bitince **Artifacts** altından `Memo-Everything-release` zip'ini indir; içindeki `.aab` Play'e yüklenir.
- Sürüm kodu her çalıştırmada otomatik artar (`100 + çalıştırma numarası`): #10 → 110, #11 → 111. Play her yüklemede bir öncekinden büyük kod ister.
- **Release bundle** (`release.yml`, `v*` etiketi) kendi çalıştırma numarasını kullanır, yani sürüm kodu 101'den başlar ve Play bunu reddeder (111 zaten yüklü). Şimdilik yalnızca `main.yml` kullan.
- **Sürüm adı** *Run workflow* penceresindeki **Version name** alanından girilir (varsayılan `1.0.0`, iOS ile aynı). 111'e kadarki AAB'ler bu alan yokken derlendiği için `0.3.0` adını taşıyor. Her yeni mağaza sürümünde artır (`1.0.1`, `1.1.0` …); sürüm kodu kendiliğinden artıyor.

## 3. Play Console'da uygulama

1. **Uygulama oluştur**: ad *Memo Everything*, varsayılan dil İngilizce (ya da Türkçe), Uygulama, Ücretsiz.
2. **Test ve yayın → Dahili test** → yeni sürüm → AAB'yi yükle. Paket adı ilk yüklemeyle `com.memoeverything.app` olarak kalıcı hale gelir.
3. Kendini dahili test kullanıcısı olarak ekle ve test bağlantısıyla uygulamayı Play'den kur.
4. **Google ile giriş için imza parmak izleri** (yapıldı, 2 Aralık): Play'den kurulan uygulamayı Google kendi anahtarıyla imzalar; Firebase bu anahtarı tanımazsa Play sürümünde **Google ile giriş** çalışmaz.
   - Play Console → **Protected with Play** → **Play Store protection** satırını aç (˅) → *Protect app signing key* → **Manage Play app signing** → **App signing key certificate** kutusundaki **SHA-1** ve **SHA-256** (eski *App integrity* sayfası buraya taşındı).
   - Firebase konsolu → ⚙ → **Project settings** → **General** → *Your apps* → Android (`com.memoeverything.app`) → **Add fingerprint** (ikisi için ayrı ayrı).
   - Listede olması gerekenler: Play SHA-1, Play SHA-256 ve debug SHA-1 `87:A0:6B:18:E8:D2:E6:77:B5:C9:F5:7B:DA:D7:85:26:AF:50:31:C7` (debug APK için).
   - Yükleme anahtarını (`01:3F:98:…`) eklemek gerekmiyor: kullanıcıya giden her sürümü Play yeniden imzalıyor.
   - `google-services.json`'ı yeniden indirmek ve yeni derleme gerekmiyor: uygulama yalnızca web client ID'sini kullanıyor (`Ensemble.java`), o değişmiyor.

## 4. Abonelik ve ek metin ürünleri

Ürünler ancak Billing iznine sahip bir AAB yüklendikten sonra oluşturulabilir. İkisi de oluşturuldu ve aktif.

**Monetize with Play → Products → Subscriptions → Create subscription**

| Alan | Değer |
| --- | --- |
| Product ID | `memo_premium` |
| Name | Memo Everything Premium |
| Base plan 1 | ID `monthly`, *Auto-renewing*, billing period 1 month, 149,99 TRY (*Backwards compatible*) |
| Base plan 2 | ID `yearly`, *Auto-renewing*, billing period 1 year, 1.199,99 TRY |
| Tax and policy settings | Digital app sales, Service |

Kimlikler kodla birebir aynı olmalı (`Billing.java`). Fiyatı Türkiye için gir, diğer ülkeleri Play çevirir. İstersen bir temel plana **Add offer** ile ücretsiz deneme ekle (ör. 7 gün); uygulama bunu kendisi algılar ve "7 gün ücretsiz deneme" yazar. *Benefits* alanı isteğe bağlı (kullanıcı aboneliğini yönetirken görür), ör. `Studio voices for your scripts`, `Hands-free rehearsal`, `Voice cast for every role`.

**Ek metin** (stüdyo sesleri için aylık hakkın üstüne bir metin daha): **Monetize with Play → Products → One-time products → Create one-time product**

| Alan | Değer |
| --- | --- |
| Product ID | `memo_extra_script` |
| Name | Extra studio voices script |
| Description | Prepare studio voices for one more script this month. |
| Purchase option | *Buy*, 49,99 TRY (App Store ile aynı), **Backwards compatible** işaretli |

Uygulama `getOneTimePurchaseOfferDetails()` ile yalnızca *Backwards compatible* satın alma seçeneğini görür; işaret yoksa ürün uygulamada görünmez. Ayrı bir "consumable" ayarı yok: uygulama ürünü satın alındıktan sonra tüketir (`Billing.consume`), yani tekrar tekrar alınabilir.

**Lisans testi:** **Manage account** → **Play apps settings** (˅) → **License testing** → e-posta listesi, *License response* `RESPOND_NORMALLY`. Hesap düzeyinde bir ayar, bütün uygulamalara geçerli; geliştirici hesabının Gmail'i zaten listede. Bu hesapla yapılan satın almalarda ödeme ekranında "Test card, always approves" görünür, ücret alınmaz; test abonelikleri dakikalar içinde yenilenir ve birkaç yenilemeden sonra biter. Test siparişleri **Manage account → Play apps order management**'ta "Test: …" diye listelenir; iptal ve iade buradan.

**Sunucu doğrulaması** (yapıldı, 2 Aralık): Stüdyo sesleri açılmadan önce Worker satın almayı Google Play Developer API ile doğrular (`ENFORCE_PURCHASES = "true"`). Bunu `GCP_SERVICE_ACCOUNT_JSON` secret'ındaki **`memo-studio`** servis hesabı yapıyor (stüdyo seslerini de üreten hesap, Google Cloud'daki *Memo Everything* projesinde).

1. Google Cloud Console (`console.cloud.google.com`, Play Console değil) → proje *Memo Everything* → **APIs & Services → Library** → **Google Play Android Developer API** → *Enable*. Hesabın e-postası **IAM & Admin → Service Accounts**'ta.
2. Play Console → **Manage account → Users and permissions → Invite new users** → servis hesabının e-postası → **App permissions → Add app** → Memo Everything → **View financial data, orders, and cancellation survey responses** ve **Manage orders and subscriptions** → *Apply* → *Invite user*.

Yetkinin API'ye yansıması 24 saati bulabilir (bir ürünü düzenleyip kaydetmek hızlandırır). O zamana kadar ya da davet yoksa Premium alan Android kullanıcısı stüdyo seslerini açamaz (Worker 503 `store_unavailable` ya da Google'ın reddini döner).

**Test listesi** (Play'den kurulan sürümle, lisans test hesabıyla):
- [ ] Ekip provası → **Google ile giriş** (Firebase parmak izleri).
- [ ] Premium → aylık plan satın al (test kartı).
- [ ] **Stüdyo seslerini hazırla**: Worker satın almayı doğrulayıp sesleri üretmeli.
- [ ] `memo_extra_script` satın al; ikinci kez de alınabilmeli.
- [ ] Prova sırasında başka uygulamaya geç: ses ve sesle ilerleme devam etmeli, bildirimde *Durdur* çalışmalı.
- [ ] Uzun bir taranmış PDF'i içe aktarırken uygulamadan çık: bildirimde ilerleme, bitince "Metnin hazır".
- [ ] **Ayarlar → Hesabı sil**.
- [ ] Uygulamayı kaldırıp yeniden kur: ilk açılışta **tanıtım** (5 sayfa) çıkmalı; *Atla* her sayfada çalışmalı, son sayfadaki *Örnek sahneyi aç* örneği açmalı.
- [ ] İlk metinde prova ayarları ve provada **ipuçları** birer kez çıkmalı; *İpuçlarını atla* hepsini kapatmalı. **Ayarlar → Uygulama turu** tanıtımı ve ipuçlarını yeniden açmalı.
- [ ] Ekip provası → **E-postayla giriş yap** → *Hesabın yok mu? Oluştur*: doğrulama e-postası gelmeli (Gönderen: Memo Everything); bağlantıya dokunduktan sonra Ayarlar'daki *E-postanı doğrula* satırı kaybolmalı.
- [ ] Başka bir cihazda (ya da uygulamayı silip) aynı e-postayla **Giriş yap**: gruplar geri gelmeli. Yanlış şifre "E-posta ya da şifre yanlış." demeli.
- [ ] **Şifreni mi unuttun?** → sıfırlama e-postası gelmeli, yeni şifreyle giriş yapılabilmeli.
- [ ] E-posta hesabıyla **Hesabı sil**: şifre sorulmalı, yanlış şifrede hesap silinmemeli.
- [ ] **Ayarlar → Geri bildirim gönder** e-posta uygulamasını adres, konu ve sürüm bilgisiyle açmalı; **Memo Everything'i değerlendir** Play sayfasını açmalı.

## 5. Mağaza sayfası ve politikalar

- **Gizlilik politikası URL'si** zorunlu (mikrofon/kamera izni): `https://memo-studio.cayildiz01.workers.dev/privacy`. Worker ile `main`'den yayınlanır (`worker/src/legal.ts`); eski `https://caglar-yildiz.github.io/Script-prep/` adresi buraya yönlendirir.
- **Uygulama erişimi**: giriş gerekmez. Ekip provası hesap istemiyor (ad yazılıyor, anonim kimlik); Google hesabı ya da e-posta ve şifre bağlamak isteğe bağlı. İnceleme için bir davet kodu verilebilir. Premium özellikleri inceleyici satın alma yapmadan görmek isterse: ana ekrandaki örnek sahne stüdyo seslerini satın almadan çalar.
- **Hesap silme** (Data safety formu soruyor): uygulama içinde **Ayarlar → Hesabı sil**; web bağlantısı `https://memo-studio.cayildiz01.workers.dev/delete-account` (uygulama olmadan silme isteği, silinen ve saklanan veriler).
- **Ön plan hizmeti izinleri** (**App content → Foreground service permissions**; gönderildi, 2 Aralık). Her tür için görevler seçilir ve özelliği gösteren bir video istenir. Yeni bir tür eklenirse ya da kullanım değişirse beyan güncellenmeli.

  | Tür | Hizmet | Seçilen görev | Video |
  | --- | --- | --- | --- |
  | Media playback | `RehearsalService` | **Media playback** | 1 |
  | Microphone | `RehearsalService` (sesle ilerleme) | **Background audio input** (ya da *Other* + açıklama) | 1 |
  | Data sync | `StudioService`, `ImportService` | **Network processing → Other** ve **Local processing → Importing, exporting** (açıklama istemiyor) | 2 |

  - **Video 1, prova:** Premium (debug APK'da Ayarlar → Premium → *Test modu*) → rol provası metni → rol seç → *Sesle otomatik ilerleme* açık → **Provayı başlat** → partner repliği okunurken Ana ekrana dön → ses sürüyor, sıra gelince replik söyleniyor ve prova ilerliyor → bildirim çubuğunda "Prova sürüyor" → *Durdur*.
  - **Video 2, içe aktarma:** yeni metin → birkaç sayfalık taranmış PDF → içe aktarma sürerken başka uygulamaya geç → bildirimde "Metin içe aktarılıyor" ve ilerleme → "Metnin hazır" bildirimine dokun. Sayfalar telefonda okunuyor (ML Kit; *Local processing*), okunan metin düzeltilmek için sunucuya gidiyor (*Network processing*). Stüdyo seslerini videoda göstermek gerekmiyor (Worker gerçek bir satın alma istiyor).
  - Ekran kaydında ses kaynağı **cihaz sesi** olmalı; videolar YouTube'a **Liste dışı** (Özel değil) yüklenir, linkteki `?si=…` silinebilir.
  - *Other* seçilince istenen açıklamalar:

    Media playback:
    ```
    Memo Everything is a script rehearsal app. When the user starts a rehearsal, the app reads the scene partner's lines aloud. This foreground service keeps that audio playing when the user switches to another app or turns the screen off, so they can keep rehearsing with the phone in their pocket. It runs only while the rehearsal the user started is open, shows an ongoing notification with a Stop button, and ends when the user leaves the rehearsal or taps Stop.
    ```

    Microphone:
    ```
    With hands-free cues turned on, after each partner line the app listens through the microphone for the user's own line and moves the rehearsal on when they finish speaking. Listening continues when the user switches to another app or turns the screen off during a rehearsal they started, and stops when they leave the rehearsal or tap Stop in the ongoing notification. The task must run immediately and cannot be paused or deferred: a rehearsal is a live, turn-by-turn exchange, the user speaks their line right after the partner line, and the next partner line can only play once the app has heard them finish. The app does not store this audio.
    ```

    Data sync:
    ```
    Two tasks the user starts use this service: (1) importing a long scanned PDF or a set of page photos, where the app reads every page and turns it into a script; (2) preparing studio voices, where the app downloads the audio for every line of the script from our server. Both can take several minutes, so the service keeps them running when the user switches to another app. A notification shows the progress and has a Stop button, and the service ends as soon as the task finishes.
    ```
- **Reklamlar**: yok.
- **İçerik derecelendirmesi** anketi: şiddet/kumar vb. yok → genelde "Herkes/3+" çıkar.
- **Hedef kitle**: 13+ (uygulama çocuklara yönelik değil).
- **Data safety** (önerilen yanıtlar, son kararı Play'in açıklamalarına bakarak ver):
  - Toplanan/paylaşılan veri: yalnızca **ekip provası** kullanılırsa, Firebase'de (Google) kullanıcının yazdığı ad, anonim kullanıcı kimliği, Google hesabı ya da e-posta ve şifre bağlanırsa e-posta adresi (**E-posta adresleri**; hesap yönetimi, uygulama işlevi; e-postayla girişte şifre Firebase Authentication'da tutuluyor, geliştirici görmüyor), paylaşılan metin (diğer kullanıcı içeriği) ve replik ses kayıtları (ses kayıtları, uygulama işlevi). Hepsi isteğe bağlı; satılmıyor, reklam için kullanılmıyor.
  - Ses: konuşma tanıma için cihazın Google hizmeti kullanılıyor; uygulama bu sesi saklamıyor veya göndermiyor. Ekip provasında kaydedilen replikler ise grup üyeleri dinlesin diye Firebase'e yükleniyor.
  - Fotoğraf/video: yalnızca cihazda saklanıyor.
  - Stüdyo sesleri (Premium): kullanıcı hazırlığı başlattığında (ekranda Gemini'ye gönderildiği yazıyor) metin, yönetmen notları ve replik sesleri hazırlansın diye Worker üzerinden Google Gemini'ye gönderiliyor (**Diğer kullanıcı içeriği**, uygulama işlevi; metin sunucuda saklanmıyor, yalnızca anonim kimlik başına aylık sayılar ve geri çevrilemeyen metin parmak izi tutuluyor). Bu kimlik **Kullanıcı kimlikleri** altında (uygulama işlevi) bildirilmeli.
  - Satın alma doğrulaması: mağazanın satın alma kimliği Worker'a gönderilip Google Play ile doğrulanıyor (**Satın alma geçmişi**, uygulama işlevi).
  - Taranmış PDF ve sayfa fotoğrafları: metin ML Kit ile cihazda okunuyor, görüntüler gönderilmiyor. Okunan metin düzenlenmek için sunucumuz (Cloudflare Worker) üzerinden Google Gemini'ye gönderiliyor (**Diğer kullanıcı içeriği**, uygulama işlevi; aktarımda şifreli, sunucuda saklanmıyor, yalnızca anonim kimlik başına aylık sayfa sayısı tutuluyor). ML Kit Google'a tanılama/performans verisi gönderebilir. Formu doldurmadan önce Google'ın [ML Kit Data safety rehberine](https://developers.google.com/ml-kit/android-data-disclosure) bak ve oradaki "App info and performance" yanıtlarını ekle.
  - Satın alma geçmişi: Google Play Billing üzerinden; Play'in kendi işlediği veriler.
  - *Geri bildirim gönder*: kullanıcının kendi e-posta uygulamasında, kendi göndereceği bir e-posta taslağı açılıyor (sürüm, Android sürümü, telefon modeli, dil yazılı); uygulama bir şey göndermiyor.
  - Veriler aktarım sırasında şifreleniyor: evet (HTTPS). Kullanıcı verilerin silinmesini isteyebilir: evet (uygulamada Ayarlar → Hesabı sil, web'de `/delete-account`).
  - Yedekleme: metinler ve ayarlar Android'in kendi yedeğine (Google hesabı) giriyor; bu, geliştiricinin veri toplaması sayılmaz. Kullanıcı ayrıca dosyaya dışa aktarabiliyor.
- **Görseller**: uygulama simgesi 512×512, öne çıkan görsel 1024×500, en az 2 telefon ekran görüntüsü (her dil için ayrı yüklenebilir). Her dil için 1080×1920 hazır ekran görüntüleri `marketing/store-screenshots/out/<dil>/` altında (bkz. o klasörün README'si); her biri bir özelliği başlığıyla anlatıyor. Sıra: dosya adındaki numara.

## 6. Kapalı test (kişisel hesap şartı)

- **Test and release → Testing → Closed testing** → *Alpha* kanalı; sürüm orada oluşturulur ve AAB yüklenir. Taslak bir sürüm varken yenisi açılamaz: taslağı yayınla ya da sil.
- En az **12 test eden** katılmalı ve **14 gün kesintisiz** katılımda kalmalı. Durum **Dashboard → Apply for production** kartında görünür ("12 testers have currently been opted in for N days continuously").
- Sayı 12'nin altına düşerse sayaç baştan başlayabilir: süre dolana kadar kimse testten çıkmasın.
- Sürüm uyarıları (boyut artışı, *deobfuscation file*, *native debug symbols*) yayını engellemez.

### 6.1 Üretime erişim başvurusu (Apply for production)

14 gün dolunca Dashboard'daki **Apply for production** açılır. Sorular Testers Community'nin hazırladığı *Production Access Questionnaire* ile aynı (Google değiştirebilir). Aşağıdaki cevaplar o belgedeki örnekleri temel alıyor ama genel ifadeler yerine kapalı testten sonra gerçekten yapılan değişiklikleri sayıyor. Cevaplar İngilizce; köşeli parantezli yerleri gerçek test deneyimine göre düzelt ya da sil, olmayan bir şeyi yazma. Google'ın asıl baktığı şey testçilerin uygulamayı gerçekten kullandığı ve geri bildirimle uygulamanın değiştiği.

Testers Community raporunun (*Testers Feedback Report*) özeti: çökme ya da hata bulunmadı; dört öneri geldi: (1) mağaza açıklamasında ASO, (2) yeni kullanıcı için adım adım tanıtım, (3) özellikleri gösteren mağaza ekran görüntüleri, (4) e-postayla giriş (doğrulama ve şifre sıfırlama ile). Ek öneriler: uygulama içi geri bildirim, erişilebilirlik, yerelleştirme. Dördü de ve uygulama içi geri bildirim yapıldı (aşağıda 8. soru).

**1) How did you recruit users for your closed test?**
```
We used a paid testing provider (Testers Community) so the app was tested on many different devices and Android versions and we got a structured feedback report. [We also shared the test link with actors and drama students we know, the people the app is made for, to hear how they use it for real rehearsals.]
```

**2) How easy was it to recruit testers for your app?** → gerçeğe göre seç (örnek cevap: *Easy*).

**3) Describe the engagement you received from testers during your closed test**
```
Testers stayed opted in for the whole 14 days and used the main flows on their own phones: adding scripts (typed, pasted, imported from PDF), picking a role and rehearsing with the read-aloud partner, the practice and listen modes, and hiding lines to memorize them. The testing provider ran the app on a range of devices and Android versions and checked crashes, bugs, UI consistency and store compliance. [Add what you saw yourself, e.g. numbers from Statistics or messages from actors.]
```

**4) Provide a summary of the feedback that you received from testers. Include how you collected the feedback.**
```
We collected feedback through the testing provider's written report, which summed up what testers found on their devices, [and through direct messages with the actors who tried it]. No crashes or functional bugs were reported. The suggestions were: optimize the store description with relevant keywords (ASO), add a step-by-step walkthrough for new users with a skip option and tips on key features, replace plain screenshots with ones that show the features, and add sign-in with email, with email verification and password recovery. Testers also suggested an in-app way to send feedback, attention to accessibility, and continued localization.
```

**5) Who is the intended audience for your app?**
```
Actors, drama students and theatre groups, people preparing auditions and self-tapes, and anyone who has to learn a text by heart, such as a speech, a presentation or a poem. Teenagers and adults; the app is not made for children. The app and its store listing are available in English, Turkish, Spanish, German, French, Portuguese and Italian.
```

**6) Describe how your app provides value to the users.**
```
Memo Everything is a rehearsal partner. The user adds a script (typed, pasted, imported from a PDF, Word or Final Draft file, or photographed), picks their role, and the app reads the other characters' lines aloud and waits for theirs, so they can rehearse alone at any time. They can hide their lines step by step (first words, first letters, nothing) to memorize them, rehearse in the background, share a script with their cast and rehearse with each other's recorded lines, and with Premium use hands-free cues, self-tape practice and natural studio voices directed for each line.
```

**7) How many installs do you expect your app to have in your first year?** → gerçekçi bir aralık seç (örnek cevap: *10K – 100K*).

**8) What changes did you make to your app based on what you learned during your closed test?**
```
- Store listing (ASO): we rewrote the title, short and full descriptions in all 7 languages around the terms people search for (learn lines, memorize lines, script rehearsal, audition, self-tape), with every feature and the problems it solves.
- Walkthrough: new users now get a five-page tour with a Skip button on every page, ending with the sample scene or adding their first text, and one-time tips that point at the key controls the first time they open the rehearsal setup and the rehearsal. The tour can be replayed from Settings.
- Screenshots: new Play Store screenshots built from the real app screens, each with a caption about one feature (rehearsing with a scene partner, hiding lines step by step, hands-free cues, importing scripts, studio voices, practice or listen, rehearsing with the cast), in all 7 languages and in the app's colors.
- Sign in with email: besides Google, users can now create an account or sign in with an email and password, with an email verification link and a "Forgot your password?" reset link. Deleting an email account asks for its password.
- In-app feedback: Settings now has "Send feedback" (an email with the app version and phone model filled in) and "Rate the app".
- Earlier in the test we also made the rehearsal keep playing in the background, made long scanned imports continue in the background with progress, and added account deletion in the app and on the web.
```

**9) How did you decide that your app is ready for production?**
```
The testing provider found no crashes or functional bugs across the devices and Android versions they used, and every main flow worked: adding and importing scripts, rehearsing with and without hands-free cues, ensemble rehearsal, purchases with test accounts and account deletion. We then made the changes testers asked for, checked them in a new closed testing release [version name / code], and confirmed in Android vitals that there were no crashes or ANRs [adjust to what you see].
```

**10) What did you do differently this time?** (yalnızca daha önce reddedilmiş bir başvurudan sonra soruluyor; ilk başvuruda boş kalır ya da görünmez)
```
This time we acted on a structured feedback report from testers: we optimized the store listing for search, added a guided walkthrough and feature tips for new users, made feature-focused screenshots, added email sign-in with verification and password recovery, and added a way to send feedback from the app. We tested these in a new closed testing release before applying.
```

Onay genelde birkaç gün sürüyor; sonuç e-postayla gelir.

### 6.2 Üretim sürümü

1. AAB: **1.0.0 (113)** hazır (*Build Play Store bundle* #13). Uygulama kodu değişirse GitHub → Actions → **Build Play Store bundle** → *Run workflow* → **Version name** `1.0.0` ile yenisini üret (§2).
2. **Test and release → Production → Create new release**:
   - 113 kapalı testte yayındaysa **Add from library** ile onu seç (ya da Closed testing'de **Promote release → Production**). Aynı AAB'yi yeniden yüklemek "version code 113 has already been used" hatası verir.
   - Değilse **Upload** ile `Memo-Everything-1.0.0-113.aab`'yi yükle.
   - 111 ve öncesi `0.3.0` adını taşıyor; üretime 112 ya da 113 (`1.0.0`) çıksın.
3. Sürüm notları: §6.3.
4. **Countries / regions**: kapalı testtekiyle aynı (178 ülke) ya da önce yalnızca Türkiye.
5. İlk üretim sürümünde **staged rollout yok**: Play yüzde seçeneğini göstermez, uygulama seçilen ülkelerdeki herkese açılır ve ilk sürüm durdurulamaz (*halt*). Yayının kapsamını yalnızca ülke seçimi belirler. Kademeli yayın sonraki güncellemelerde kullanılabilir.
6. **Save → Review release** (hata varsa düzelt; uyarılar engellemez) → **Start rollout to Production**. Sürüm Google'ın incelemesine girer; durumu **Publishing overview** sayfasında *Changes in review* altında görünür. İnceleme birkaç saat ile birkaç gün sürer.
7. Onaydan sonra: **Managed publishing** kapalıysa (varsayılan) uygulama kendiliğinden yayına girer. Açıksa değişiklik *Changes ready to publish* altına düşer; **Publish changes** ile yayımla. Mağazada aramada görünmesi birkaç saat sürebilir.

### 6.3 Sürüm notları (Release notes, 1.0.0)

Play'in biçimiyle, olduğu gibi *Release notes* kutusuna yapıştırılır (her dil ≤ 500 karakter; mağaza sayfasının 7 dili). Terimler mağaza metinleri ve uygulamanın kendi yazılarıyla aynı (*Ayarlar*, *Geri bildirim gönder*…).

```
<en-US>
Welcome to Memo Everything!
• Add a script, pick your role and rehearse: the app reads the other lines aloud and waits for yours.
• Import scripts from PDFs, scans and photos.
• A short tour and tips to get you started.
• Rehearse together as a cast; sign in with Google or email.
• Send feedback right from Settings.
• Premium: hands-free cues, self-tape practice and studio voices.
</en-US>
<tr-TR>
Memo Everything'e hoş geldin!
• Metnini ekle, rolünü seç ve prova et: uygulama diğer replikleri sesli okur, seninkini bekler.
• PDF, taranmış sayfa ve fotoğraftan metin içe aktarma.
• Başlarken kısa bir tanıtım ve ipuçları.
• Ekip olarak birlikte prova; Google ya da e-postayla giriş.
• Ayarlar'dan doğrudan geri bildirim gönder.
• Premium: eller serbest prova, self-tape çalışması ve stüdyo sesleri.
</tr-TR>
<es-ES>
¡Te damos la bienvenida a Memo Everything!
• Añade un guion, elige tu papel y ensaya: la app lee las demás réplicas en voz alta y espera la tuya.
• Importa guiones desde PDF, páginas escaneadas y fotos.
• Un recorrido corto y consejos para empezar.
• Ensaya con tu elenco; inicia sesión con Google o con tu correo.
• Envía comentarios directamente desde Ajustes.
• Premium: avance por voz, práctica de self-tape y voces de estudio.
</es-ES>
<de-DE>
Willkommen bei Memo Everything!
• Skript hinzufügen, Rolle wählen und proben: Die App liest die anderen Repliken vor und wartet auf deine.
• Skripte aus PDFs, Scans und Fotos importieren.
• Eine kurze Tour und Tipps für den Einstieg.
• Gemeinsam als Ensemble proben; Anmeldung mit Google oder E-Mail.
• Feedback direkt aus den Einstellungen senden.
• Premium: weiter per Stimme, Self-Tape-Übung und Studiostimmen.
</de-DE>
<fr-FR>
Bienvenue dans Memo Everything !
• Ajoute un texte, choisis ton rôle et répète : l'app lit les autres répliques à voix haute et attend la tienne.
• Importe des textes depuis un PDF, des pages scannées ou des photos.
• Une courte visite et des conseils pour bien démarrer.
• Répète avec ta troupe ; connecte-toi avec Google ou par e-mail.
• Envoie un avis directement depuis les Réglages.
• Premium : avance à la voix, entraînement au self-tape et voix studio.
</fr-FR>
<pt-BR>
Boas-vindas ao Memo Everything!
• Adicione um roteiro, escolha seu papel e ensaie: o app lê as outras falas em voz alta e espera a sua.
• Importe roteiros de PDFs, páginas escaneadas e fotos.
• Um tour rápido e dicas para começar.
• Ensaie com seu elenco; entre com o Google ou com seu e-mail.
• Envie feedback direto das Configurações.
• Premium: avanço por voz, prática de self-tape e vozes de estúdio.
</pt-BR>
<it-IT>
Ti diamo il benvenuto in Memo Everything!
• Aggiungi un copione, scegli il tuo ruolo e prova: l'app legge ad alta voce le altre battute e aspetta la tua.
• Importa copioni da PDF, pagine scansionate e foto.
• Un breve tour e suggerimenti per iniziare.
• Prova con la tua compagnia; accedi con Google o con l'email.
• Invia un feedback direttamente dalle Impostazioni.
• Premium: avanzamento a voce, esercizio di self-tape e voci da studio.
</it-IT>
```

## 7. Mağaza metinleri (ASO)

Başlık ≤ 30, kısa açıklama ≤ 80, tam açıklama ≤ 4000 karakter. Uzunluklar aşağıdaki tabloda; metinler olduğu gibi yapıştırılır.

Kapalı testteki geri bildirim, açıklamanın kısa olduğunu ve anahtar kelime içermediğini söylüyordu. Metinler buna göre yeniden yazıldı:

- **Arama terimleri:** Kullanıcıların aradığı ifadeler (aşağıda dil dil) başlıkta, kısa açıklamada ve tam açıklamanın ilk iki cümlesinde doğal cümle içinde geçiyor. Google Play'in kuralları gereği tekrar eden kelime listesi, başka uygulamaların adı, "en iyi / #1" gibi iddialar ve kaynağı belirsiz kullanıcı yorumları yok.
- **Kullanıcının derdi:** İkinci paragraf üç somut sorunla açılıyor (birlikte çalışacak kimse yok, replik aklında kalmıyor, PDF'i baştan yazmak gerekiyor) ve uygulamanın bunları nasıl çözdüğünü söylüyor.
- **Bütün özellikler:** İçe aktarma biçimleri (taranmış PDF, fotoğraf, DOCX, FDX, Fountain), sahne akışı, arka planda prova, ekip provası, e-postayla giriş, karşılama turu ve Premium'un her parçası. Premium özellikler ayrı başlık altında; stüdyo seslerinin aylık hakkı (2 metin) açıkça yazılı.
- **Kısa açıklama** tam açıklamanın ilk cümlesini tekrar etmiyor (Google'ın önerisi).
- Yayından sonra **Play Console → Grow users → Store listing experiments** ile kısa açıklama ve ekran görüntüleri A/B denenebilir; **Statistics → Store listing acquisition** hangi arama terimlerinden gelindiğini gösterir.

| Dil | Başlık | Kısa | Tam |
| --- | --- | --- | --- |
| en-US | 30 | 78 | 2603 |
| tr-TR | 30 | 80 | 2622 |
| es-ES | 26 | 75 | 2713 |
| de-DE | 28 | 78 | 2944 |
| fr-FR | 24 | 79 | 2820 |
| pt-BR | 24 | 73 | 2696 |
| it-IT | 28 | 80 | 2777 |

### English (en-US)

*Hedef arama terimleri:* memorize lines, scene partner, line learner, script reader, monologue, audition, acting, learn lines, run lines, self-tape, speech, poem

**Title:** Memo Everything: Scene Partner

**Short description:** Memorize lines with a voice scene partner. Line learner and script reader app.

**Full description:**

```
Memo Everything is a voice scene partner that helps you memorize lines and learn them by heart. It reads the other characters aloud and waits for your line, so you can run lines for a play, a film or TV audition, a monologue, a speech or a poem on your own, whenever you have a few minutes.

No one to read with at midnight? Lines that won't stick before a self-tape? A PDF script you'd have to retype? Memo Everything takes care of all three.

★ Add your script in seconds
• Import a PDF script, even a scanned one: the pages are read on your phone
• Take photos of the pages of a printed script
• Open Word (DOCX), Final Draft (FDX), Fountain and TXT files, or paste and type
• Characters, scenes and stage directions are found for you; fix a role or merge two spellings of a name in one tap

★ Run lines with a voice partner
• Pick your role: the other parts are read aloud and the app waits for you
• Listen mode reads the whole scene, so you can learn it by ear
• Skip to a few lines before your next cue, or open the scene overview and start anywhere
• Rehearse a whole play, one act or a single scene
• The rehearsal keeps going with the screen off or in another app

★ Memorize lines step by step
• Show your whole line, only the first words, only the first letters, or nothing
• Stuck? Reveal the line or go back to the cue and try again
• A short tour and tips on each screen show you around the first time

★ Rehearse together with your cast
• Share a script with an invite code; everyone picks their own roles
• Record your lines once and your cast rehearses with your voice
• Free and no account needed; sign in with Google or email to use it on more devices

★ Premium
• Studio voices: an AI director reads the whole play and gives every line the right feeling, with a natural voice for each character (2 scripts a month, more can be added)
• Natural AI voices made on your phone, a different one for each character
• Hands-free cues: the app listens and moves on when you finish your line
• Self-tape practice with a teleprompter and the partner lines read aloud
• Detailed results: see where you stumbled and rehearse just those lines

Made for actors, drama students and theatre groups, for audition and self-tape prep, and for anyone who has to learn a text by heart: a presentation, a wedding speech or a poem for school.

Works in English, Turkish, Spanish, German, French, Portuguese and Italian. No ads, no tracking. Questions or ideas? Use Settings → Send feedback.

Premium is a subscription billed through Google Play. It renews automatically until you cancel it in Google Play.
```

### Türkçe (tr-TR)

*Hedef arama terimleri:* ezber uygulaması, ezberleme uygulaması, ezber, tiyatro, senaryo, monolog, şiir ezberleme, prova, oyunculuk, replik, sunum, konuşma

**Başlık:** Memo Everything: Ezber Provası

**Kısa açıklama:** Ezber uygulaması: sesli partnerle replik ezberle. Tiyatro, senaryo, şiir, sunum.

**Tam açıklama:**

```
Memo Everything, sesli prova partneriyle replik, monolog ve şiir ezberlemeni sağlayan bir ezber uygulaması. Diğer karakterlerin repliklerini sesli okur ve senin repliğini bekler; böylece tiyatro oyunu, dizi ya da film seçmesi, monolog, sunum veya şiir için istediğin an tek başına prova yaparsın.

Gece yarısı birlikte çalışacak kimse yok mu? Self-tape öncesi replikler aklında kalmıyor mu? PDF metni baştan yazmak mı gerekiyor? Memo Everything üçünü de çözer.

★ Metnini saniyeler içinde ekle
• PDF metni içe aktar, taranmış olsa bile: sayfalar telefonunda okunur
• Basılı metnin sayfalarının fotoğrafını çek
• Word (DOCX), Final Draft (FDX), Fountain ve TXT dosyalarını aç; ya da yapıştır, yaz
• Karakterler, sahneler ve sahne yönergeleri otomatik bulunur; bir rolü düzelt ya da aynı adın iki yazımını tek dokunuşla birleştir

★ Sesli partnerle replik çalış
• Rolünü seç: diğer roller sesli okunur, uygulama seni bekler
• Dinle modu bütün sahneyi okur, kulaktan ezberlersin
• Sıradaki repliğinin birkaç replik öncesine atla ya da sahne akışını açıp istediğin yerden başla
• Bütün oyunu, bir perdeyi ya da tek bir sahneyi çalış
• Ekran kapalıyken ya da başka uygulamadayken prova sürer

★ Adım adım ezberle
• Repliğinin tamamını, ilk kelimelerini, ilk harflerini göster ya da tamamen gizle
• Takıldın mı? Repliği aç ya da önceki repliğe dönüp yeniden dene
• İlk açılışta kısa bir tur ve her ekranda ipuçları yolunu gösterir

★ Ekibinle birlikte prova yap
• Metni davet koduyla paylaş; herkes kendi rolünü seçer
• Repliklerini bir kez kaydet, ekip arkadaşların senin sesinle prova etsin
• Ücretsiz, hesap gerekmez; birden fazla cihazda kullanmak için Google ya da e-postayla giriş yap

★ Premium
• Stüdyo sesleri: yapay zekâ yönetmen bütün oyunu okur, her repliği doğru duyguyla, her karaktere özel doğal sesle seslendirir (ayda 2 metin, ek metin alınabilir)
• Telefonunda üretilen doğal yapay zekâ sesleri, her karaktere ayrı ses
• Sesle ilerleme: repliğini bitirince uygulama kendiliğinden devam eder
• Teleprompter ve sesli partner replikleriyle self-tape çalışması
• Ayrıntılı sonuçlar: takıldığın yerleri gör, yalnızca o replikleri çalış

Tiyatro oyuncuları, konservatuvar ve drama öğrencileri, tiyatro toplulukları, seçmelere ve self-tape'e hazırlananlar; ayrıca sunum, düğün konuşması ya da okul için şiir ezberlemesi gereken herkes için.

Türkçe, İngilizce, İspanyolca, Almanca, Fransızca, Portekizce ve İtalyanca. Reklam yok, takip yok. Soru ya da öneri için: Ayarlar → Geri bildirim gönder.

Premium, Google Play üzerinden faturalandırılan bir aboneliktir ve Google Play'den iptal edene kadar otomatik yenilenir.
```

### Español (es-ES)

*Hedef arama terimleri:* memorizar, memorizar textos, guion, monólogo, actuación, teatro, casting, ensayar

**Título:** Memo Everything: Memorizar

**Descripción breve:** Memorizar textos con compañero de voz: guion, monólogo, teatro y actuación.

**Descripción completa:**

```
Memo Everything es un compañero de ensayo que te ayuda a memorizar textos y aprenderlos de memoria. Lee en voz alta a los demás personajes y espera tu réplica, para que ensayes solo una obra de teatro, un casting de cine o televisión, un monólogo, un discurso o un poema cuando tengas unos minutos.

¿Nadie con quien pasar texto a medianoche? ¿Réplicas que no se quedan antes de un self-tape? ¿Un guion en PDF que tendrías que volver a escribir? Memo Everything se ocupa de las tres cosas.

★ Añade tu guion en segundos
• Importa un guion en PDF, aunque esté escaneado: las páginas se leen en tu teléfono
• Haz fotos de las páginas de un guion impreso
• Abre archivos de Word (DOCX), Final Draft (FDX), Fountain y TXT, o pega y escribe
• Personajes, escenas y acotaciones se detectan solos; corrige un papel o une dos grafías de un nombre con un toque

★ Pasa texto con un compañero de voz
• Elige tu papel: los demás se leen en voz alta y la app te espera
• El modo escuchar lee toda la escena para aprenderla de oído
• Salta a unas réplicas antes de tu próximo pie o abre la vista de la escena y empieza donde quieras
• Ensaya la obra entera, un acto o una sola escena
• El ensayo sigue con la pantalla apagada o en otra app

★ Memoriza paso a paso
• Muestra la réplica entera, solo las primeras palabras, las iniciales o nada
• ¿Te trabaste? Muestra la réplica o vuelve al pie y repite
• Un recorrido corto y consejos en cada pantalla te guían la primera vez

★ Ensaya con tu elenco
• Comparte un guion con un código de invitación; cada uno elige sus papeles
• Graba tus réplicas una vez y tu elenco ensaya con tu voz
• Gratis y sin cuenta; inicia sesión con Google o con tu correo para usarlo en más dispositivos

★ Premium
• Voces de estudio: un director con IA lee toda la obra y da a cada réplica la emoción justa, con una voz natural para cada personaje (2 guiones al mes, se pueden añadir más)
• Voces naturales de IA generadas en tu teléfono, una distinta para cada personaje
• Avance por voz: la app escucha y avanza cuando terminas tu réplica
• Práctica de self-tape con teleprompter y las réplicas del compañero en voz alta
• Resultados detallados: ve dónde te trabaste y ensaya solo esas réplicas

Para actores y actrices, estudiantes de arte dramático y compañías de teatro, para preparar castings y self-tapes, y para cualquiera que tenga que aprenderse un texto: una presentación, un discurso de boda o un poema para clase.

En español, inglés, turco, alemán, francés, portugués e italiano. Sin anuncios ni seguimiento. ¿Dudas o ideas? Ajustes → Enviar comentarios.

Premium es una suscripción facturada a través de Google Play que se renueva automáticamente hasta que la canceles en Google Play.
```

### Deutsch (de-DE)

*Hedef arama terimleri:* auswendig lernen, texte auswendig lernen, theater text lernen, auswendig lernen app, schauspiel, theater, skript, monolog, casting, text lernen

**Titel:** Memo Everything: Text lernen

**Kurzbeschreibung:** Theater-Text auswendig lernen mit Sprechpartner: Schauspiel, Monolog, Casting.

**Vollständige Beschreibung:**

```
Memo Everything ist dein Probenpartner, um Text auswendig zu lernen. Die App liest die anderen Figuren vor und wartet auf deine Replik – so probst du allein für ein Theaterstück, ein Film- oder TV-Casting, einen Monolog, eine Rede oder ein Gedicht, wann immer du ein paar Minuten hast.

Niemand da, der um Mitternacht mit dir Text durchgeht? Repliken, die vor dem Self-Tape nicht sitzen? Ein PDF-Skript, das du abtippen müsstest? Memo Everything löst alle drei.

★ Skript in Sekunden hinzufügen
• PDF-Skript importieren, auch eingescannt: Die Seiten werden auf deinem Telefon gelesen
• Seiten eines gedruckten Skripts fotografieren
• Word- (DOCX), Final-Draft- (FDX), Fountain- und TXT-Dateien öffnen oder Text einfügen und tippen
• Figuren, Szenen und Regieanweisungen werden erkannt; korrigiere eine Rolle oder führe zwei Schreibweisen eines Namens mit einem Tipp zusammen

★ Text durchgehen mit Sprechpartner
• Wähle deine Rolle: Die anderen werden vorgelesen, die App wartet auf dich
• Der Anhörmodus liest die ganze Szene, damit du sie nach Gehör lernst
• Spring ein paar Repliken vor dein nächstes Stichwort oder starte in der Szenenübersicht, wo du willst
• Probe das ganze Stück, einen Akt oder eine einzelne Szene
• Die Probe läuft weiter, auch bei ausgeschaltetem Bildschirm oder in einer anderen App

★ Schritt für Schritt auswendig lernen
• Zeige die ganze Replik, nur die ersten Wörter, nur die Anfangsbuchstaben oder nichts
• Hängst du? Zeige die Replik oder geh zum Stichwort zurück und versuch es noch einmal
• Eine kurze Tour und Tipps auf jedem Bildschirm zeigen dir beim ersten Mal alles

★ Mit dem Ensemble proben
• Teile ein Skript mit einem Einladungscode; jede und jeder wählt die eigenen Rollen
• Nimm deine Repliken einmal auf, und dein Ensemble probt mit deiner Stimme
• Kostenlos und ohne Konto; melde dich mit Google oder E-Mail an, um es auf mehreren Geräten zu nutzen

★ Premium
• Studiostimmen: Eine KI-Regie liest das ganze Stück und gibt jeder Replik das richtige Gefühl, mit einer natürlichen Stimme für jede Figur (2 Skripte im Monat, mehr hinzubuchbar)
• Natürliche KI-Stimmen direkt auf deinem Telefon, für jede Figur eine eigene
• Weiter per Stimme: Die App hört zu und geht weiter, wenn du deine Replik beendet hast
• Self-Tape-Übung mit Teleprompter und vorgelesenen Partnerrepliken
• Detaillierte Ergebnisse: Sieh, wo du gehangen hast, und probe nur diese Repliken

Für Schauspielerinnen und Schauspieler, Schauspielstudierende und Theatergruppen, für Casting- und Self-Tape-Vorbereitung und für alle, die einen Text auswendig lernen müssen: eine Präsentation, eine Hochzeitsrede oder ein Gedicht für die Schule.

Auf Deutsch, Englisch, Türkisch, Spanisch, Französisch, Portugiesisch und Italienisch. Keine Werbung, kein Tracking. Fragen oder Ideen? Einstellungen → Feedback senden.

Premium ist ein über Google Play abgerechnetes Abo, das sich automatisch verlängert, bis du es in Google Play kündigst.
```

### Français (fr-FR)

*Hedef arama terimleri:* théâtre, réplique, répéter, monologue, casting, apprendre par coeur, mémoriser par coeur, comédien

**Titre:** Memo Everything: Théâtre

**Description courte:** Répéter tes répliques de théâtre avec un partenaire vocal : monologue, casting.

**Description complète:**

```
Memo Everything est un partenaire de répétition qui t'aide à apprendre ton texte par cœur. L'app lit les autres personnages à voix haute et attend ta réplique : tu répètes seul une pièce de théâtre, un casting cinéma ou télé, un monologue, un discours ou un poème, dès que tu as quelques minutes.

Personne pour te donner la réplique à minuit ? Un texte qui ne rentre pas avant un self-tape ? Un PDF qu'il faudrait retaper ? Memo Everything règle les trois.

★ Ajoute ton texte en quelques secondes
• Importe un texte en PDF, même scanné : les pages sont lues sur ton téléphone
• Prends en photo les pages d'un texte imprimé
• Ouvre des fichiers Word (DOCX), Final Draft (FDX), Fountain et TXT, ou colle et tape le texte
• Personnages, scènes et didascalies sont repérés pour toi ; corrige un rôle ou fusionne deux graphies d'un nom en un geste

★ Répète avec un partenaire vocal
• Choisis ton rôle : les autres sont lus à voix haute et l'app t'attend
• Le mode écouter lit toute la scène pour l'apprendre à l'oreille
• Saute quelques répliques avant ta prochaine réplique d'appel, ou ouvre la vue de la scène et commence où tu veux
• Répète toute la pièce, un acte ou une seule scène
• La répétition continue écran éteint ou dans une autre app

★ Mémorise pas à pas
• Affiche la réplique entière, seulement les premiers mots, les premières lettres, ou rien
• Tu bloques ? Affiche la réplique ou reviens à la réplique d'appel et recommence
• Une courte visite et des conseils sur chaque écran te guident la première fois

★ Répète avec ta troupe
• Partage un texte avec un code d'invitation ; chacun choisit ses rôles
• Enregistre tes répliques une fois et ta troupe répète avec ta voix
• Gratuit et sans compte ; connecte-toi avec Google ou par e-mail pour l'utiliser sur plusieurs appareils

★ Premium
• Voix studio : un metteur en scène IA lit toute la pièce et donne à chaque réplique la bonne émotion, avec une voix naturelle par personnage (2 textes par mois, d'autres en option)
• Voix IA naturelles générées sur ton téléphone, une différente par personnage
• Avance à la voix : l'app écoute et avance quand tu as fini ta réplique
• Entraînement au self-tape avec téléprompteur et répliques du partenaire lues à voix haute
• Résultats détaillés : vois où tu as bloqué et travaille seulement ces répliques

Pour les comédiennes et comédiens, les élèves de cours de théâtre et les troupes, pour préparer castings et self-tapes, et pour tous ceux qui doivent apprendre un texte : une présentation, un discours de mariage ou une récitation.

En français, anglais, turc, espagnol, allemand, portugais et italien. Sans publicité ni pistage. Une question, une idée ? Réglages → Envoyer un avis.

Premium est un abonnement facturé via Google Play, renouvelé automatiquement jusqu'à ce que tu le résilies dans Google Play.
```

### Português (pt-BR)

*Hedef arama terimleri:* atuação, teatro, roteiro, monólogo, memorizar texto, decorar texto, decorar falas

**Título:** Memo Everything: Atuação

**Descrição curta:** Memorizar texto com parceiro de voz: roteiro, monólogo, teatro e atuação.

**Descrição completa:**

```
O Memo Everything é um parceiro de ensaio que ajuda você a memorizar texto e decorar suas falas. Ele lê em voz alta os outros personagens e espera a sua fala, para você ensaiar sozinho uma peça de teatro, um teste de elenco para cinema ou TV, um monólogo, um discurso ou um poema sempre que tiver alguns minutos.

Ninguém para passar o texto com você à meia-noite? Falas que não fixam antes de um self-tape? Um roteiro em PDF que você teria que digitar de novo? O Memo Everything resolve as três coisas.

★ Adicione seu roteiro em segundos
• Importe um roteiro em PDF, mesmo escaneado: as páginas são lidas no seu celular
• Fotografe as páginas de um roteiro impresso
• Abra arquivos do Word (DOCX), Final Draft (FDX), Fountain e TXT, ou cole e digite
• Personagens, cenas e rubricas são encontrados para você; corrija um papel ou junte duas grafias de um nome com um toque

★ Passe o texto com um parceiro de voz
• Escolha seu papel: os outros são lidos em voz alta e o app espera você
• O modo ouvir lê a cena inteira para você decorar de ouvido
• Pule para algumas falas antes da sua próxima deixa ou abra a visão da cena e comece de onde quiser
• Ensaie a peça inteira, um ato ou uma única cena
• O ensaio continua com a tela apagada ou em outro app

★ Decore passo a passo
• Mostre a fala inteira, só as primeiras palavras, só as iniciais ou nada
• Travou? Mostre a fala ou volte para a deixa e tente de novo
• Um tour rápido e dicas em cada tela mostram o caminho na primeira vez

★ Ensaie com seu elenco
• Compartilhe um roteiro com um código de convite; cada um escolhe seus papéis
• Grave suas falas uma vez e seu elenco ensaia com a sua voz
• Grátis e sem conta; entre com o Google ou com seu e-mail para usar em mais dispositivos

★ Premium
• Vozes de estúdio: um diretor com IA lê a peça inteira e dá a cada fala a emoção certa, com uma voz natural para cada personagem (2 roteiros por mês, dá para adicionar mais)
• Vozes naturais de IA geradas no seu celular, uma diferente para cada personagem
• Avanço por voz: o app escuta e avança quando você termina sua fala
• Prática de self-tape com teleprompter e falas do parceiro em voz alta
• Resultados detalhados: veja onde travou e ensaie só essas falas

Feito para atores e atrizes, estudantes de teatro e grupos de teatro, para preparar testes e self-tapes, e para quem precisa decorar um texto: uma apresentação, um discurso de casamento ou um poema para a escola.

Em português, inglês, turco, espanhol, alemão, francês e italiano. Sem anúncios e sem rastreamento. Dúvidas ou ideias? Configurações → Enviar feedback.

O Premium é uma assinatura cobrada pelo Google Play e renovada automaticamente até você cancelar no Google Play.
```

### Italiano (it-IT)

*Hedef arama terimleri:* recitazione, teatro, copione, memorizzare, monologo, provino, imparare battute

**Titolo:** Memo Everything: Recitazione

**Descrizione breve:** Impara le battute del copione con un partner vocale. Teatro, monologhi, provini.

**Descrizione completa:**

```
Memo Everything è un partner di prova che ti aiuta a imparare il testo a memoria. Legge ad alta voce gli altri personaggi e aspetta la tua battuta, così provi da solo uno spettacolo teatrale, un provino per cinema o TV, un monologo, un discorso o una poesia quando hai qualche minuto.

Nessuno con cui ripassare le battute a mezzanotte? Battute che non restano in testa prima di un self-tape? Un copione in PDF da ribattere? Memo Everything risolve tutte e tre le cose.

★ Aggiungi il copione in pochi secondi
• Importa un copione in PDF, anche scansionato: le pagine vengono lette sul telefono
• Fotografa le pagine di un copione stampato
• Apri file Word (DOCX), Final Draft (FDX), Fountain e TXT, oppure incolla e scrivi
• Personaggi, scene e didascalie vengono trovati per te; correggi un ruolo o unisci due grafie di un nome con un tocco

★ Ripassa con un partner vocale
• Scegli il tuo ruolo: gli altri vengono letti ad alta voce e l'app ti aspetta
• La modalità ascolto legge tutta la scena per impararla a orecchio
• Salta a qualche battuta prima del tuo prossimo attacco o apri la panoramica della scena e parti da dove vuoi
• Prova lo spettacolo intero, un atto o una sola scena
• La prova continua a schermo spento o in un'altra app

★ Memorizza passo passo
• Mostra la battuta intera, solo le prime parole, solo le iniziali o niente
• Ti sei bloccato? Mostra la battuta o torna all'attacco e riprova
• Un breve tour e suggerimenti su ogni schermata ti guidano la prima volta

★ Prova con la tua compagnia
• Condividi un copione con un codice di invito; ognuno sceglie i suoi ruoli
• Registra le tue battute una volta e la compagnia prova con la tua voce
• Gratis e senza account; accedi con Google o con l'email per usarlo su più dispositivi

★ Premium
• Voci da studio: un regista IA legge tutto il copione e dà a ogni battuta l'emozione giusta, con una voce naturale per ogni personaggio (2 copioni al mese, se ne possono aggiungere altri)
• Voci IA naturali generate sul telefono, una diversa per ogni personaggio
• Avanzamento a voce: l'app ascolta e va avanti quando finisci la battuta
• Esercizio di self-tape con gobbo e battute del partner lette ad alta voce
• Risultati dettagliati: scopri dove ti sei bloccato e ripassa solo quelle battute

Pensato per attrici e attori, allievi di recitazione e compagnie teatrali, per preparare provini e self-tape, e per chiunque debba imparare un testo a memoria: una presentazione, un discorso di nozze o una poesia per la scuola.

In italiano, inglese, turco, spagnolo, tedesco, francese e portoghese. Niente pubblicità, niente tracciamento. Domande o idee? Impostazioni → Invia un feedback.

Premium è un abbonamento fatturato tramite Google Play che si rinnova automaticamente finché non lo annulli in Google Play.
```
