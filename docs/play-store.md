# Google Play'e yayın rehberi

Bu belge Memo Everything'i (`com.memoeverything.app`) Google Play'e çıkarmak için gereken adımları sırayla listeler. Kod tarafı hazır; aşağıdaki işlerin çoğu Play Console'da senin yapman gereken adımlar. Play Console İngilizce kullanıldığı için menü adları İngilizce yazıldı.

## Durum (2 Aralık 2026)

Tamam:
- [x] Kapalı test (**Closed testing – Alpha**) açık; **12 test eden 10 gündür** kesintisiz katılımda. 14 gün yaklaşık **6 Aralık**'ta doluyor.
- [x] AAB **111** (main'deki *Build Play Store bundle* #11; arka planda prova düzeltmesi dahil) kapalı teste yüklendi ve ön plan hizmeti beyanıyla birlikte incelemeye gönderildi (2 Aralık).
- [x] Ön plan hizmeti beyanı: Media playback, Microphone, Data sync; iki video (bkz. §5).
- [x] Ürünler: `memo_premium` (`monthly`, `yearly`; 20 Kasım'dan beri aktif) ve `memo_extra_script` (2 Aralık).
- [x] Firebase'e Play'in uygulama imzalama anahtarının SHA-1 ve SHA-256'sı eklendi (Google ile giriş için).
- [x] `memo-studio` servis hesabı Play Console'a davet edildi (finansal veriler + sipariş/abonelik yönetimi).
- [x] Lisans testi: geliştirici hesabının Gmail'i zaten lisans test edeni (hesap düzeyinde, bütün uygulamalara geçerli).

Sırada:
1. İnceleme bitince telefonda Play'den 111'e güncelle (önce debug APK'yı kaldır) ve §4'teki **test listesini** uygula.
2. 14 gün dolunca **Apply for production** (§6.1, cevap taslakları hazır).
3. Üretim sürümü (§6.2): *Build Play Store bundle*'dan 1.0.0 adlı yeni bir AAB, sürüm notları (§6.3), kademeli yayın.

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

## 5. Mağaza sayfası ve politikalar

- **Gizlilik politikası URL'si** zorunlu (mikrofon/kamera izni): `https://memo-studio.cayildiz01.workers.dev/privacy`. Worker ile `main`'den yayınlanır (`worker/src/legal.ts`); eski `https://caglar-yildiz.github.io/Script-prep/` adresi buraya yönlendirir.
- **Uygulama erişimi**: giriş gerekmez. Ekip provası hesap istemiyor (ad yazılıyor, anonim kimlik); Google hesabı bağlamak isteğe bağlı. İnceleme için bir davet kodu verilebilir. Premium özellikleri inceleyici satın alma yapmadan görmek isterse: ana ekrandaki örnek sahne stüdyo seslerini satın almadan çalar.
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
  - Toplanan/paylaşılan veri: yalnızca **ekip provası** kullanılırsa, Firebase'de (Google) kullanıcının yazdığı ad, anonim kullanıcı kimliği, Google hesabı bağlanırsa e-posta (hesap yönetimi, uygulama işlevi), paylaşılan metin (diğer kullanıcı içeriği) ve replik ses kayıtları (ses kayıtları, uygulama işlevi). Hepsi isteğe bağlı; satılmıyor, reklam için kullanılmıyor.
  - Ses: konuşma tanıma için cihazın Google hizmeti kullanılıyor; uygulama bu sesi saklamıyor veya göndermiyor. Ekip provasında kaydedilen replikler ise grup üyeleri dinlesin diye Firebase'e yükleniyor.
  - Fotoğraf/video: yalnızca cihazda saklanıyor.
  - Stüdyo sesleri (Premium): kullanıcı hazırlığı başlattığında (ekranda Gemini'ye gönderildiği yazıyor) metin, yönetmen notları ve replik sesleri hazırlansın diye Worker üzerinden Google Gemini'ye gönderiliyor (**Diğer kullanıcı içeriği**, uygulama işlevi; metin sunucuda saklanmıyor, yalnızca anonim kimlik başına aylık sayılar ve geri çevrilemeyen metin parmak izi tutuluyor). Bu kimlik **Kullanıcı kimlikleri** altında (uygulama işlevi) bildirilmeli.
  - Satın alma doğrulaması: mağazanın satın alma kimliği Worker'a gönderilip Google Play ile doğrulanıyor (**Satın alma geçmişi**, uygulama işlevi).
  - Taranmış PDF ve sayfa fotoğrafları: metin ML Kit ile cihazda okunuyor, görüntüler gönderilmiyor. Okunan metin düzenlenmek için sunucumuz (Cloudflare Worker) üzerinden Google Gemini'ye gönderiliyor (**Diğer kullanıcı içeriği**, uygulama işlevi; aktarımda şifreli, sunucuda saklanmıyor, yalnızca anonim kimlik başına aylık sayfa sayısı tutuluyor). ML Kit Google'a tanılama/performans verisi gönderebilir. Formu doldurmadan önce Google'ın [ML Kit Data safety rehberine](https://developers.google.com/ml-kit/android-data-disclosure) bak ve oradaki "App info and performance" yanıtlarını ekle.
  - Satın alma geçmişi: Google Play Billing üzerinden; Play'in kendi işlediği veriler.
  - Veriler aktarım sırasında şifreleniyor: evet (HTTPS). Kullanıcı verilerin silinmesini isteyebilir: evet (uygulamada Ayarlar → Hesabı sil, web'de `/delete-account`).
  - Yedekleme: metinler ve ayarlar Android'in kendi yedeğine (Google hesabı) giriyor; bu, geliştiricinin veri toplaması sayılmaz. Kullanıcı ayrıca dosyaya dışa aktarabiliyor.
- **Görseller**: uygulama simgesi 512×512, öne çıkan görsel 1024×500, en az 2 telefon ekran görüntüsü (her dil için ayrı yüklenebilir).

## 6. Kapalı test (kişisel hesap şartı)

- **Test and release → Testing → Closed testing** → *Alpha* kanalı; sürüm orada oluşturulur ve AAB yüklenir. Taslak bir sürüm varken yenisi açılamaz: taslağı yayınla ya da sil.
- En az **12 test eden** katılmalı ve **14 gün kesintisiz** katılımda kalmalı. Durum **Dashboard → Apply for production** kartında görünür ("12 testers have currently been opted in for N days continuously").
- Sayı 12'nin altına düşerse sayaç baştan başlayabilir: süre dolana kadar kimse testten çıkmasın.
- Sürüm uyarıları (boyut artışı, *deobfuscation file*, *native debug symbols*) yayını engellemez.

### 6.1 Üretime erişim başvurusu (Apply for production)

14 gün dolunca Dashboard'daki **Apply for production** açılır. Google'ın sorduğu sorular aşağı yukarı şunlar (değişebilir); cevap taslakları İngilizce. Köşeli parantezli yerleri gerçek test deneyimine göre doldur, olmayan bir şeyi yazma.

**About your closed test**
- *How easy was it to recruit testers?* → gerçeğe göre seç.
- *Describe the engagement you received from testers:*
  ```
  Our testers are actors, drama students and teachers, the people the app is made for. During the closed test they [added their own scripts / rehearsed scenes with the read-aloud partner / tried hands-free rehearsal and studio voices / imported scanned scripts / rehearsed together as a cast]. [Add numbers or examples you know of.]
  ```
- *Summarise the feedback you received and how you collected it:*
  ```
  We collected feedback [in person at rehearsals / through a WhatsApp group / by e-mail]. The main points were: [e.g. the rehearsal should keep going when switching apps; long scanned scripts took a long time to import; ...].
  ```

**About your app**
- *Intended audience:*
  ```
  Actors, drama students, people preparing for auditions, and anyone who has to learn a text by heart (speeches, presentations, poems). Teenagers and adults; the app is not made for children.
  ```
- *How does your app provide value to users?*
  ```
  Memo Everything is a rehearsal partner. The user adds a script (typed, pasted, imported from a PDF or photographed), picks their role, and the app reads the other characters' lines aloud and waits for theirs, so they can rehearse alone at any time. It can listen and move on hands-free, keep rehearsing in the background, record self-tape videos, let a cast share a script and recorded lines, and with Premium prepare natural "studio voices" directed for each line.
  ```
- *Expected installs in the first year* → gerçekçi bir aralık seç.

**Your production readiness**
- *What changes did you make based on what you learned during the closed test?* (kapalı test sırasında yapılanlar, git geçmişinden):
  ```
  - The rehearsal now keeps playing and listening when the user switches to another app or turns the screen off.
  - Importing long scanned scripts continues in the background with progress in a notification, and the text read from the pages is tidied (covers and prefaces left out, broken lines joined).
  - Studio voices: a director reads the whole play, then each line gets natural voices; preparation continues in the background, a failed line is skipped instead of stopping everything, and a single line can be redone.
  - Users can delete their account in the app and from a web page.
  - A splash screen while the app opens, clearer import progress, and many smaller fixes.
  ```
- *How did you decide your app is ready for production?*
  ```
  Testers used every main flow on their own phones for over two weeks: adding and importing scripts, rehearsing with and without hands-free, studio voices, purchases with test accounts, ensemble rehearsal and account deletion. The issues they found were fixed and checked in a new closed testing release, and the app has had no crashes we know of since. [Adjust to what you saw in Statistics / Android vitals.]
  ```

Onay genelde birkaç gün sürüyor; sonuç e-postayla gelir.

### 6.2 Üretim sürümü

1. GitHub → Actions → **Build Play Store bundle** → *Run workflow* → **Version name** `1.0.0` → yeni AAB'yi indir (§2).
2. **Test and release → Production → Create new release** → AAB'yi yükle (ya da kapalı testteki sürümü **Promote release → Production** ile taşı; o zaman sürüm adı 0.3.0 kalır).
3. Sürüm notları: §6.3.
4. **Countries / regions**: kapalı testtekiyle aynı (178 ülke) ya da önce yalnızca Türkiye.
5. İlk yayında **staged rollout** (ör. %20) seçilebilir; sorun çıkmazsa **Increase rollout** ile %100.
6. **Save → Review release → Start rollout to Production**. Üretim incelemesi birkaç saat ile birkaç gün sürer.

### 6.3 Sürüm notları (Release notes, 1.0.0)

Play'in biçimiyle, olduğu gibi yapıştırılır (her dil ≤ 500 karakter):

```
<en-US>
Welcome to Memo Everything!
• Add a script, pick your role and rehearse: the app reads the other lines aloud and waits for yours.
• Import scripts from PDFs, scans and photos.
• Hands-free rehearsal that keeps going in the background.
• Self-tape video practice and rehearsing together as a cast.
• Premium: studio voices directed for every line.
</en-US>
<tr-TR>
Memo Everything'e hoş geldin!
• Metnini ekle, rolünü seç ve prova et: uygulama diğer replikleri sesli okur, seninkini bekler.
• PDF, taranmış sayfa ve fotoğraftan metin içe aktarma.
• Arka planda da süren, eller serbest prova.
• Self-tape video çalışması ve ekip olarak birlikte prova.
• Premium: her replik için yönetilmiş stüdyo sesleri.
</tr-TR>
```

## 7. Mağaza metinleri

Başlık ≤ 30, kısa açıklama ≤ 80, tam açıklama ≤ 4000 karakter.

### English (en-US)

**Title:** Memo Everything: Learn Lines

**Short description:** Rehearse your lines with a voice partner. Scripts, speeches and poems.

**Full description:**

Memo Everything is your rehearsal partner for learning lines by heart.

Add your script as a PDF or TXT, paste it or type it. The app finds the characters and scenes for you. Pick your role, and the other characters are read aloud while the app waits for your line.

• Practice and listen modes for scenes, speeches and poems
• Hide your lines, show only the first word or the first letters
• Reveal a line when you get stuck and go back to the cue
• Works in Turkish, English, Spanish, German, French, Portuguese and Italian
• No account needed, no ads

Premium
• Studio voices: an AI director gives every line the right feeling, with a natural voice for each character
• Natural AI voices generated on your phone, with a different voice for each character
• Hands-free cues: the next line starts when you finish speaking
• Detailed results: see where you stumbled and practise just those lines
• Self-tape recording with a teleprompter and spoken partner lines

Premium is a subscription billed through Google Play. It renews automatically until you cancel.

### Türkçe (tr-TR)

**Başlık:** Memo Everything: Ezber Provası

**Kısa açıklama:** Repliklerini sesli bir partnerle çalış. Oyun, konuşma ve şiir ezberle.

**Tam açıklama:**

Memo Everything, replik ezberlemek için prova partnerin.

Metnini PDF ya da TXT olarak ekle, yapıştır veya yaz. Uygulama karakterleri ve sahneleri senin için bulur. Rolünü seç; diğer karakterlerin replikleri sesli okunur, sıra sana geldiğinde uygulama seni bekler.

• Sahneler, konuşmalar ve şiirler için çalış ve dinle modları
• Repliğini gizle, yalnızca ilk kelimeyi ya da ilk harfleri göster
• Takıldığında repliği aç, ipucu repliğine geri dön
• Türkçe, İngilizce, İspanyolca, Almanca, Fransızca, Portekizce ve İtalyanca
• Hesap gerekmez, reklam yok

Premium
• Stüdyo sesleri: yapay zekâ yönetmen her repliği doğru duyguyla, her karaktere özel doğal sesle okur
• Telefonunda üretilen doğal yapay zekâ sesleri, her karaktere ayrı ses
• Sesle ilerleme: repliğini bitirince sıradaki replik başlar
• Ayrıntılı sonuçlar: takıldığın yerleri gör, yalnızca onları çalış
• Teleprompter ve sesli partner replikleriyle self-tape çekimi

Premium, Google Play üzerinden faturalandırılan bir aboneliktir ve iptal edene kadar otomatik yenilenir.

### Español (es-ES)

**Título:** Memo Everything: Ensaya Texto

**Descripción breve:** Ensaya tus réplicas con un compañero de voz. Guiones, discursos y poemas.

**Descripción completa:**

Memo Everything es tu compañero de ensayo para aprender texto de memoria.

Añade tu guion en PDF o TXT, pégalo o escríbelo. La app detecta los personajes y las escenas. Elige tu papel: los demás personajes se leen en voz alta y la app espera tu réplica.

• Modos ensayar y escuchar para escenas, discursos y poemas
• Oculta tus réplicas o muestra solo la primera palabra o las iniciales
• Muestra la réplica cuando te trabes y vuelve al pie
• En turco, inglés, español, alemán, francés, portugués e italiano
• Sin cuenta y sin anuncios

Premium
• Voces de estudio: un director con IA da a cada réplica la emoción justa, con una voz natural para cada personaje
• Voces IA naturales generadas en tu teléfono, una distinta para cada personaje
• Avance por voz: la siguiente réplica empieza cuando terminas de hablar
• Resultados detallados: ve dónde te trabaste y ensaya solo esas réplicas
• Grabación de self-tape con teleprompter y réplicas del compañero en voz alta

Premium es una suscripción facturada a través de Google Play que se renueva automáticamente hasta que la canceles.

### Deutsch (de-DE)

**Titel:** Memo Everything: Text lernen

**Kurzbeschreibung:** Probe deine Repliken mit einem Sprechpartner. Skripte, Reden und Gedichte.

**Vollständige Beschreibung:**

Memo Everything ist dein Probenpartner, um Text auswendig zu lernen.

Füge dein Skript als PDF oder TXT hinzu, kopiere es hinein oder tippe es ab. Die App erkennt Figuren und Szenen. Wähle deine Rolle: Die anderen Figuren werden vorgelesen, und die App wartet auf deine Replik.

• Proben- und Anhörmodus für Szenen, Reden und Gedichte
• Blende deine Repliken aus oder zeige nur das erste Wort oder die Anfangsbuchstaben
• Zeige die Replik, wenn du hängst, und geh zum Stichwort zurück
• Auf Türkisch, Englisch, Spanisch, Deutsch, Französisch, Portugiesisch und Italienisch
• Kein Konto nötig, keine Werbung

Premium
• Studiostimmen: Eine KI-Regie gibt jeder Replik das richtige Gefühl, mit einer natürlichen Stimme für jede Figur
• Natürliche KI-Stimmen direkt auf deinem Telefon, für jede Figur eine eigene
• Weiter per Stimme: Die nächste Replik startet, wenn du fertig gesprochen hast
• Detaillierte Ergebnisse: Sieh, wo du gehangen hast, und übe nur diese Repliken
• Self-Tape-Aufnahme mit Teleprompter und vorgelesenen Partnerrepliken

Premium ist ein über Google Play abgerechnetes Abo, das sich automatisch verlängert, bis du kündigst.

### Français (fr-FR)

**Titre :** Memo Everything: Répétitions

**Description courte :** Répète ton texte avec un partenaire vocal. Pièces, discours et poèmes.

**Description complète :**

Memo Everything est ton partenaire de répétition pour apprendre ton texte par cœur.

Ajoute ton texte en PDF ou TXT, colle-le ou tape-le. L'app repère les personnages et les scènes. Choisis ton rôle : les autres personnages sont lus à voix haute et l'app attend ta réplique.

• Modes répéter et écouter pour les scènes, discours et poèmes
• Masque tes répliques ou affiche seulement le premier mot ou les premières lettres
• Affiche la réplique quand tu bloques et reviens à la réplique d'appel
• En turc, anglais, espagnol, allemand, français, portugais et italien
• Sans compte, sans publicité

Premium
• Voix studio : un metteur en scène IA donne à chaque réplique la bonne émotion, avec une voix naturelle par personnage
• Voix IA naturelles générées sur ton téléphone, une voix différente par personnage
• Avance à la voix : la réplique suivante démarre quand tu as fini de parler
• Résultats détaillés : vois où tu as bloqué et travaille seulement ces répliques
• Self-tape avec téléprompteur et répliques du partenaire lues à voix haute

Premium est un abonnement facturé via Google Play, renouvelé automatiquement jusqu'à résiliation.

### Português (pt-BR)

**Título:** Memo Everything: Decorar Falas

**Descrição curta:** Ensaie suas falas com um parceiro de voz. Roteiros, discursos e poemas.

**Descrição completa:**

O Memo Everything é seu parceiro de ensaio para decorar o texto.

Adicione seu roteiro em PDF ou TXT, cole ou digite. O app encontra os personagens e as cenas. Escolha seu papel: os outros personagens são lidos em voz alta e o app espera a sua fala.

• Modos ensaiar e ouvir para cenas, discursos e poemas
• Oculte suas falas ou mostre só a primeira palavra ou as iniciais
• Mostre a fala quando travar e volte para a deixa
• Em turco, inglês, espanhol, alemão, francês, português e italiano
• Sem conta e sem anúncios

Premium
• Vozes de estúdio: um diretor com IA dá a cada fala a emoção certa, com uma voz natural para cada personagem
• Vozes naturais de IA geradas no seu celular, uma diferente para cada personagem
• Avanço por voz: a próxima fala começa quando você termina de falar
• Resultados detalhados: veja onde travou e pratique só essas falas
• Gravação de self-tape com teleprompter e falas do parceiro em voz alta

O Premium é uma assinatura cobrada pelo Google Play e renovada automaticamente até você cancelar.

### Italiano (it-IT)

**Titolo:** Memo Everything: Prova Battute

**Descrizione breve:** Prova le tue battute con un partner vocale. Copioni, discorsi e poesie.

**Descrizione completa:**

Memo Everything è il tuo partner di prova per imparare il testo a memoria.

Aggiungi il copione in PDF o TXT, incollalo o scrivilo. L'app riconosce personaggi e scene. Scegli il tuo ruolo: gli altri personaggi vengono letti ad alta voce e l'app aspetta la tua battuta.

• Modalità prova e ascolto per scene, discorsi e poesie
• Nascondi le tue battute o mostra solo la prima parola o le iniziali
• Mostra la battuta quando ti blocchi e torna all'attacco
• In turco, inglese, spagnolo, tedesco, francese, portoghese e italiano
• Nessun account, nessuna pubblicità

Premium
• Voci da studio: un regista IA dà a ogni battuta l'emozione giusta, con una voce naturale per ogni personaggio
• Voci IA naturali generate sul telefono, una diversa per ogni personaggio
• Avanzamento a voce: la battuta successiva parte quando finisci di parlare
• Risultati dettagliati: scopri dove ti sei bloccato e ripassa solo quelle battute
• Registrazione di self-tape con gobbo e battute del partner lette ad alta voce

Premium è un abbonamento fatturato tramite Google Play che si rinnova automaticamente finché non lo annulli.
