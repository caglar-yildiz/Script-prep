# ASO: anahtar kelime araştırması

App Store ve Google Play'de hangi aramalarda bulunabileceğimizi ölçen küçük bir araç. Ücretli bir ASO servisi kullanmadan, mağazaların herkese açık sayfalarından çalışır. API anahtarı ve bağımlılık gerekmez; Node 22.18 veya üzeri `.ts` dosyalarını doğrudan çalıştırır.

```sh
node marketing/aso/aso.ts check                          # mağaza metinlerini kurallara göre denetle
node marketing/aso/aso.ts audit tr en                    # denetle + hedef kelimeleri iki mağazada ölç
node marketing/aso/aso.ts keywords ios us "line learner" "script reader"
node marketing/aso/aso.ts suggest android tr "ezber" --deep   # mağazanın önerdiği aramalar
```

`check` ve `audit` komutları `listings.json`'u okur. Bu dosyada her dil için mağazada aramanın okuduğu metinler (iOS: ad, alt başlık, anahtar kelimeler; Play: başlık, kısa açıklama) ve `targets` adı altında bulunmak istediğimiz aramalar var. Dosyayı `docs/app-store.md` ve `docs/play-store.md` ile aynı tut. Yeni bir metni mağazaya koymadan önce denemek için `--listings=taslak.json` ver.

Ölçümler `history.csv`'ye eklenir (`--no-save` ile eklenmez). Aynı kelimeleri birkaç haftada bir ölçersen, uygulamanın sırası (`our_rank`) ve kelimelerin değişimi buradan izlenir.

## Sütunlar

| Sütun | Anlamı |
| --- | --- |
| **Pop.** (5–100) | Ne kadar aranıyor. Mağaza, kelimeyi kaç harf yazılınca öneriyor ona bakar: az harfte çıkan kelime çok aranıyordur. Hiç önerilmeyen kelime 5 alır. |
| **Shown after** | Kelimenin ilk göründüğü yazım ve listedeki sırası (kanıt). |
| **Diff.** (0–100) | İlk 10'a girmek ne kadar zor: oradaki uygulamaların yorum sayısı (Play'de indirme de) ve kaçının adında bu kelime geçtiği. |
| **Title** | İlk 10'dan kaçının adında kelime geçiyor. |
| **Weak spot** | Az yorumlu (100'den az) bir uygulamanın tuttuğu ilk sıra: oraya girmek kolay. |
| **Us** | Memo Everything'in o aramadaki sırası (iOS ~50, Play ~30 sonuca kadar). |

## Ne kadar güvenilir

- **Sıralama ve rakipler** mağazanın kendi arama sırasıyla birebir aynı (Aralık 2026'da ücretli bir servisle karşılaştırıldı).
- **Popülerlik** kaba ve görecelidir: kelimeleri birbiriyle karşılaştırmak için (yüksek, orta, düşük) kullan, kesin sayı gibi okuma. Apple'ın kendi popülerlik puanıyla 5 ABD kelimesinde karşılaştırıldı: ilk üç ve son ikinin sırası tuttu. Apple'ın gerçek puanı yalnızca Apple Search Ads panelinde görülür.
- **Zorluk** bizim formülümüz; büyük uygulamaların olduğu aramaları (ör. "teleprompter") ayırmak için yeterli.
- Mağazalar sayfa yapısını değiştirirse ayrıştırma bozulabilir; o zaman `stores.ts`'deki desenleri güncelle.

## iOS ve Play farkı

- **App Store** ad, alt başlık ve anahtar kelime alanındaki kelimeleri birleştirerek arar; her kelime bir kez sayılır. Bu yüzden anahtar kelime alanında adda ya da alt başlıkta geçen kelimeyi tekrarlama, virgülden sonra boşluk bırakma. Açıklama aramada sayılmaz.
- **Google Play** başlığa, kısa açıklamaya ve tam açıklamaya bakar; kelime öbekleri olduğu gibi geçince daha güçlüdür. Anahtar kelime alanı yoktur.
