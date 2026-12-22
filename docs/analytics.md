# Kullanım ölçümü ve çökme raporları (Android)

Android uygulaması Firebase projesi `memo-70a45` üzerinden **Google Analytics for Firebase** ve **Firebase Crashlytics** kullanır. Amaç: reklamdan önce yeni kullanıcıların kurulumdan ilk provaya kadar hangi adımda kaldığını ve uygulamanın nerede çöktüğünü görmek.

- Kod: `app/src/main/java/com/scriptprep/app/Analytics.java` (olaylar), `Walkthrough.java` (tur olayları), `MainActivity.java` (metin ve prova olayları).
- Gradle: `firebase-analytics` ve `firebase-crashlytics-ndk` (Firebase BoM), Crashlytics Gradle eklentisi. İkisi de yalnızca `app/google-services.json` varken devreye girer; dosya yoksa uygulama derlenir ve hiçbir şey ölçülmez.
- Reklam kimliği okunmaz: manifestte `AD_ID` izni kaldırıldı, `google_analytics_adid_collection_enabled` ve `google_analytics_default_allow_ad_personalization_signals` kapalı.
- Olaylara metin, başlık, karakter adı, replik ya da kayıt **hiç girmez**; yalnızca adımın türü.

## Olaylar

| Olay | Ne zaman | Parametreler |
|---|---|---|
| `first_open` | İlk açılış (Firebase kendisi gönderir) | — |
| `tutorial_begin` | Tanıtım turu açıldı | `source`: `first_launch` ya da `settings` |
| `tutorial_complete` | Tur son sayfada bir seçimle bitti | `ending`: `sample` (örnek sahne) ya da `first_text` (ilk metni ekle) |
| `tutorial_skip` | Tur Atla ya da Geri ile kapatıldı | `page`: hangi sayfada (1–5) |
| `first_text_added` | Bu kurulumun kaydettiği ilk metin (bir kez) | `source`: `editor`, `pdf_part`, `line_edit`, `ready_text` (hazır metinden); `category` |
| `first_rehearsal_start` | Bu kurulumun başlattığı ilk prova (bir kez) | `mode`: `practice` ya da `listen`; `category` |
| `rehearsal_start` | Her prova başlangıcı | `mode`, `category` |
| `rehearsal_complete` | Prova son repliğe kadar gitti | `mode`, `category` |

Eski sürümden güncelleyen ve zaten metni olan kullanıcıda `first_text_added` ve `first_rehearsal_start` hiç gönderilmez (ilk açılışta işaretlenir), böylece "ilk" olaylar yalnızca yeni kullanıcıları sayar.

Huni (GA4 → Keşfet → Huni keşfi): `first_open` → `tutorial_complete` ya da `tutorial_skip` → `first_text_added` → `first_rehearsal_start`.

## Konsolda yapılacaklar

1. **Analytics**: Firebase projesi zaten GA4'e bağlı (mülk `memo-70a45`). Yeni `google-services.json` gerekmiyor.
2. **Crashlytics**: Firebase konsolu → *Run* → **Crashlytics** → Android uygulaması `com.memoeverything.app`. Bir *Enable Crashlytics* düğmesi görürsen bas. İlk rapor yeni sürüm açıldıktan sonra gelir.
3. **Saklama süresi** (isteğe bağlı): GA4 → Yönetici → *Veri toplama ve değiştirme* → **Veri saklama** → 14 ay. Varsayılan 2 ay.
4. **Önemli etkinlik** (Google Ads için, isteğe bağlı): GA4 → Yönetici → *Etkinlikler* → `first_rehearsal_start`'ı **önemli etkinlik** olarak işaretle. Olay ilk kez geldikten sonra listede görünür.
5. Olaylar GA4'te **Gerçek zamanlı** raporda birkaç dakika içinde, diğer raporlarda 24 saate kadar görünür.

## Gizlilik

- Gizlilik politikası `worker/src/legal.ts` içinde güncellendi ("Kullanım istatistikleri ve çökme raporları (Android)" bölümü). `worker/**` main'e birleşince Worker yeniden yayımlanır.
- Play **Data safety** formu ve **Reklam kimliği** beyanı için bkz. `docs/play-store.md` → Data safety.
- iOS uygulamasında Analytics/Crashlytics yok.
