# Google Play ekran görüntüleri

Mağaza için 1080×1920 (9:16) ekran görüntüleri; her biri tek bir özelliği başlığıyla anlatıyor. Telefonun içindeki ekranlar uygulamanın **gerçek ekran görüntüleri** (emülatörde, uygulamanın kendi dilinde ve örnek sahneyle çekildi); yalnızca durum çubuğu temizlendi ve gezinme çubuğu yerine ince bir hareket çubuğu kondu. Başlıklar uygulamanın renkleri ve markasıyla `frame.html`'de çiziliyor.

Hazır dosyalar: `out/<dil>/NN-<ad>.jpg` (en, tr, es, de, fr, pt, it). Play Console → **Store presence → Main store listing → Phone screenshots** → her dil için o dilin klasöründeki dosyalar, numara sırasıyla.

| # | Ad | Ekran | Başlık (en) |
| --- | --- | --- | --- |
| 1 | `rehearse` | Prova, sıra sende (örnek sahne) | Rehearse with a scene partner |
| 2 | `hide` | Replik görünümü seçimi | Hide your lines, step by step |
| 3 | `handsfree` | Prova ayarları, *Sesle otomatik ilerleme* ipucu | Hands-free cues (Premium) |
| 4 | `import` | Metnini ekle: PDF, fotoğraf, dosya, yapıştır | Import any script |
| 5 | `studio` | Karşı replik, stüdyo sesi okuyor | Studio voices (Premium, örnek sahnede ücretsiz) |
| 6 | `practice` | Prova ayarları: Dinle / Çalış, kaldığın yerden devam | Practice or just listen |
| 7 | `cast` | Ekip provası: Google ya da e-postayla giriş | Rehearse with your cast |

Premium gerektiren özelliklerin başlığında bu yazıyor; görüntülerde uygulamada olmayan bir şey yok.

## Yeniden üretmek

```sh
node marketing/store-screenshots/render.js          # bütün diller
node marketing/store-screenshots/render.js en tr    # yalnızca bunlar
```

Başlıklar `frame.html`'deki `CAPTIONS` sözlüğünde. Uzun bir başlık telefona yaklaşırsa yazı kendiliğinden küçülüyor; yine de değiştirdikten sonra çıktıya bak.

## Ekranları yeniden çekmek

Uygulama arayüzü değişince `screens/<dil>/<ad>.png` dosyaları yenilenmeli (1080×2400, örn. Pixel 7 emülatörü ya da gerçek telefon). Uygulamanın dili `adb` ile seçilir:

```sh
adb shell pm clear com.memoeverything.app              # tanıtım ve ipuçları yeniden çıksın
adb shell cmd locale set-app-locales com.memoeverything.app --locales tr-TR
adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER \
  -n com.memoeverything.app/com.scriptprep.app.MainActivity
adb exec-out screencap -p > marketing/store-screenshots/screens/tr/rehearse.png
```

Sıra: tanıtımın son sayfasında **Örnek sahneyi aç** → ipuçlarından üçüncüsü `handsfree` → **Provayı başlat**, ipuçlarını geç → **Devam et**: karşı replik `studio`, sonraki sıra sende `rehearse` → çıkınca ayarlar `practice` → **Replik görünümü** `hide` → ana ekran → **İlk metnini oluştur → Rol provası** `import` → **Ekip provası** `cast`.

Bir ekran yoksa o görüntü atlanır: örneğin bir self-tape ekranı eklemek için `SHOTS` listesine ve `CAPTIONS`'a yeni bir ad ekleyip ekranı gerçek bir telefonda çekmek yeterli (emülatörün gerçek kamerası olmadığı için self-tape bu sete girmedi).

## App Store (iPhone 6,9")

`ios/` klasörü App Store'un istediği 1320×2868 görüntüleri üretir: `ios/screens/<dil>/` GitHub Actions'taki *iOS app* işinin `screenshots` çıktısından alınan gerçek ekranlar, `ios/out/<dil>/` yüklenecek dosyalar (en, tr). Başlıklar `ios/frame.html` içinde.

```sh
node marketing/store-screenshots/ios/render.js
```

Simülatörde Firebase dosyası olmadığı için alt çubukta **Ekip** sekmesi görünmez; gerçek uygulamada vardır.
