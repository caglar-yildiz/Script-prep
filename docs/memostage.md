# memostage.com içeriği

Memo Everything’in sitesi `https://memostage.com` (20 Aralık 2026’dan beri yayında). Bu belge sitede ne olduğunu
uygulama tarafı için listeler: tiratlar, oyunlar, sahneler, ısınma programları, tiyatro tarihi, rehberler ve blog.
Sitenin kaynağı `C:\Code\memostage` deposunda (gizli GitHub deposu `caglar-yildiz/memostage`). Metinlerin tamamı
oradaki `src/` klasöründe; bu liste `dist/` içindeki yayımlanmış sayfalardan üretildi. Site değişirse liste eskir.

Özet: Türkçe: 35 tirat, 7 oyun, 4 ısınma · English: 30 tirat, 6 oyun, 3 ısınma · Italiano: 28 tirat, 8 oyun, 4 ısınma.

## Siteden uygulamaya geçiş

- Uygulama bugün yalnızca `memoeverything://join` linkini tanıyor; metin linki yok. Sitedeki "Memo’da prova et" düğmesi metni
  panoya kopyalar, mağaza düğmesini ve üç adımı gösterir: uygulamayı aç, türü seç (tirat için "Şiir veya monolog", sahne için
  "Rol provası"), "Metni yapıştır".
- Sahne ve oyun metinleri `KARAKTER: replik` biçiminde kopyalanır; yönergeler parantez içinde kalır. Uygulamanın rolleri bu biçimden bulması gerekir.
- Mağaza linkleri kaynağı ölçmek için `&referrer=utm_source%3Dmemostage%26utm_medium%3Dweb%26utm_campaign%3D<sayfa>` taşır.
  Play Console’da “memostage” kaynağı siteden gelen kurulumlardır.
- Ana sayfalarda ve iki kişilik sahnede **canlı prova** var: ziyaretçi rolünü seçer, site karşı repliği uygulamanın stüdyo sesiyle
  okur ve bekler. Ses dosyaları sitenin `static/audio/{en,tr,it}/` klasöründe (her dilde bir sahne, Ece ile Mert ve karşılıkları).
- Gizlilik, şartlar ve destek linkleri bu depodaki worker sayfalarına gider (`memo-studio.cayildiz01.workers.dev`); İtalyancası yok.

Oyunlar, sahneler ve tiratlar artık uygulamanın **Hazır metin** sekmesinde de var (Türkçe, İngilizce ve İtalyanca; öbür
dillerde İngilizcesi görünür). Metinler uygulamanın içinde gelmez, siteden çekilir (`ReadyStore`): uygulama açılınca
`https://memostage.com/app/ready/index.json` dosyasına ve o dilin listesine bakar, bir oyunun ya da sahnenin metnini de
açılınca indirir. İnen dosyalar telefonda kalır; bir kez açılan metin internetsiz de çalışır. İlk açılışta internet yoksa liste
yerine "Yeniden dene" düğmesi çıkar. Yalnızca değişen dosyalar yeniden iner ve her dosya özetiyle (SHA-256) denetlenir. Siteden
kaldırılan metin listeden de kalkar, kullanıcının kitaplığındaki kopyası kalır. Site bu dosyaları vermezse uygulamada hazır metin
olmaz; sitede `/app/ready/` adresini değiştirme. Testlerin okuduğu kopya (`app/src/test/resources/ready/`)
`node tools/ready-texts/export.mjs ../memostage` ile yenilenir. Isınma programları uygulamada yok; içerik oradan alınabilir. Telif durumu
her metnin altında "Kaynak" satırında yazar; kendi çevirilerimiz henüz bir oyuncunun sesli okumasından geçmedi.

## Türkçe (`/tr/`)

### Tiratlar (35)

| Tirat | Kaynak | Süre ve rol | Adres |
|---|---|---|---|
| Ağzı Çiçekli Adam tiradı: “Üstünüzde ölüm var” | Luigi Pirandello, Ağzı Çiçekli Adam. Çeviren: Memo Everything | Yaklaşık 2 dakika, Erkek, Dram | `/tr/tiratlar/agzi-cicekli-adam-cicek/` |
| Ağzı Çiçekli Adam tiradı: hayatın tadı | Luigi Pirandello, Ağzı Çiçekli Adam. Çeviren: Memo Everything | Yaklaşık 2 dakika, Erkek, Dram | `/tr/tiratlar/agzi-cicekli-adam-hayatin-tadi/` |
| Antigone’nin veda tiradı: “Ey mezar” | Sofokles, Antigone. Çeviren: Sabahattin Ali (1941) | Yaklaşık 2 dakika, Kadın, Dram | `/tr/tiratlar/antigone-veda/` |
| Antigone tiradı: Kreon’un karşısında | Sofokles, Antigone. Çeviren: Sabahattin Ali (1941) | 1–1,5 dakika, Kadın, Dram | `/tr/tiratlar/antigone/` |
| Arkadina tiradı: “Sen benimsin… benimsin” | Anton Çehov, Martı, 3. perde. Çeviren: Memo Everything | Yaklaşık 1,5 dakika, Kadın, Dram | `/tr/tiratlar/arkadina/` |
| Bottom’ın rüyası: “Çok ender bir düş gördüm” | William Shakespeare, Bir Yaz Gecesi Rüyası, 4. perde 1. sahne. Çeviren: Memo Everything | Yaklaşık 1 dakika, Her oyuncu, Komedi | `/tr/tiratlar/bottom-un-ruyasi/` |
| Cimri tiradı: “Hırsız var!” | Molière, Cimri, 4. perde 7. sahne. Çeviri: Memo Everything | Yaklaşık 2 dakika, Erkek, Komedi | `/tr/tiratlar/cimri-harpagon/` |
| Haberci tiradı: “Her şeyden önce gönül rahatı” | Sofokles, Antigone. Çeviren: Sabahattin Ali (1941) | Yaklaşık 1 dakika, Her oyuncu, Dram | `/tr/tiratlar/haberci/` |
| Haimon tiradı: babasına karşı | Sofokles, Antigone. Çeviren: Sabahattin Ali (1941) | Yaklaşık 2 dakika, Erkek, Dram | `/tr/tiratlar/haimon/` |
| Hamlet tiradı: “Olmak ya da olmamak” | William Shakespeare, Hamlet, 3. perde 1. sahne. Çeviren: Memo Everything | Yaklaşık 2 dakika, Erkek, Dram | `/tr/tiratlar/hamlet-olmak-ya-da-olmamak/` |
| İsmene tiradı: “Ah kardeşim, düşün bir kere” | Sofokles, Antigone. Çeviren: Sabahattin Ali (1941) | Yaklaşık 1 dakika, Kadın, Dram | `/tr/tiratlar/ismene/` |
| Juliet tiradı: dadıyı beklerken | William Shakespeare, Romeo ve Juliet, 2. perde 5. sahne. Çeviren: Memo Everything | Yaklaşık 1 dakika, Kadın, Komedi | `/tr/tiratlar/juliet-dadiyi-beklerken/` |
| Juliet tiradı: geceyi beklerken | William Shakespeare, Romeo ve Juliet, 3. perde 2. sahne. Çeviri: Memo Everything | Yaklaşık 2 dakika, Kadın, Dram | `/tr/tiratlar/juliet/` |
| Kreon tiradı: “Her şeyde itaat edilmelidir” | Sofokles, Antigone. Çeviren: Sabahattin Ali (1941) | Yaklaşık 2 dakika, Erkek, Dram | `/tr/tiratlar/kreon/` |
| Lady Bracknell tiradı: Bay Bunbury’nin sağlığı | Oscar Wilde, Ciddi Olmanın Önemi, 1. perde. Çeviren: Memo Everything | Yaklaşık 1 dakika, Kadın, Komedi | `/tr/tiratlar/lady-bracknell/` |
| Lady Macbeth tiradı: “Çık, lanet leke!” | William Shakespeare, Macbeth, 5. perde 1. sahne; yalnızca onun sözleri. Çeviren: Memo Everything | Yaklaşık 1 dakika, Kadın, Dram | `/tr/tiratlar/lady-macbeth-leke/` |
| Lady Macbeth tiradı: “Gelin, siz ruhlar” | William Shakespeare, Macbeth, 1. perde 5. sahne. Çeviren: Memo Everything | Yaklaşık 1 dakika, Kadın, Dram | `/tr/tiratlar/lady-macbeth/` |
| Lomov tiradı: teklif etmeden bir dakika önce | Anton Çehov, Evlenme Teklifi. Çeviren: Memo Everything | Yaklaşık 1 dakika, Erkek, Komedi | `/tr/tiratlar/lomov-titriyor/` |
| Macbeth tiradı: “Bu önümde gördüğüm bir hançer mi?” | William Shakespeare, Macbeth, 2. perde 1. sahne. Çeviren: Memo Everything | Yaklaşık 2 dakika, Erkek, Dram | `/tr/tiratlar/macbeth-hancer/` |
| Macbeth tiradı: “Yarın, sonra yarın, sonra yine yarın” | William Shakespeare, Macbeth, 5. perde 5. sahne. Çeviren: Memo Everything | 1 dakikadan kısa, Erkek, Dram | `/tr/tiratlar/macbeth-yarin/` |
| Nina tiradı: “Ben martıyım… Yo, değil. Ben oyuncuyum” | Anton Çehov, Martı, 4. perde. Çeviren: Memo Everything | Yaklaşık 2 dakika, Kadın, Dram | `/tr/tiratlar/marti-nina/` |
| Medea tiradı: Korinthoslu kadınlara | Euripides, Medea, 214–266. dizeler. Çeviri: Memo Everything | Yaklaşık 2,5 dakika, Kadın, Dram | `/tr/tiratlar/medea/` |
| Muhafız tiradı: kötü haber getiren adam | Sofokles, Antigone. Çeviren: Sabahattin Ali (1941) | Yaklaşık 2 dakika, Her oyuncu, Komedi | `/tr/tiratlar/muhafiz/` |
| Nina tiradı: “İnsanlar, aslanlar, kartallar ve keklikler” | Anton Çehov, Martı, 1. perde. Çeviren: Memo Everything | Yaklaşık 2 dakika, Kadın, Dram | `/tr/tiratlar/nina-dunya-ruhu/` |
| Nyuhin tiradı: “Kaçmak, arkama bakmadan kaçmak” | Anton Çehov, Tütünün Zararları. Çeviren: Memo Everything | Yaklaşık 2 dakika, Erkek, Dram | `/tr/tiratlar/nyuhin-kacmak/` |
| Nyuhin tiradı: tütün, krepler ve karım | Anton Çehov, Tütünün Zararları. Çeviren: Memo Everything | Yaklaşık 2 dakika, Erkek, Komedi | `/tr/tiratlar/nyuhin-konferans/` |
| Popova tiradı: “Erkek aşkta sadık ve sebatlıymış!” | Anton Çehov, Ayı. Çeviren: Memo Everything | Yaklaşık 1 dakika, Kadın, Komedi | `/tr/tiratlar/popova/` |
| Smirnov tiradı: kimse borcunu ödemiyor | Anton Çehov, Ayı. Çeviren: Memo Everything | Yaklaşık 1 dakika, Erkek, Komedi | `/tr/tiratlar/smirnov-borc/` |
| Smirnov tiradı: kadınlar üzerine | Anton Çehov, Ayı. Çeviren: Memo Everything | Yaklaşık 2 dakika, Erkek, Komedi | `/tr/tiratlar/smirnov-kadinlar/` |
| Svetlovidov tiradı: gece, boş bir tiyatro | Anton Çehov, Kuğu Şarkısı. Çeviren: Memo Everything | Yaklaşık 2 dakika, Erkek, Dram | `/tr/tiratlar/svetlovidov-bos-tiyatro/` |
| Svetlovidov tiradı: “Sahneyi bırakın!” | Anton Çehov, Kuğu Şarkısı. Çeviren: Memo Everything | Yaklaşık 2 dakika, Erkek, Dram | `/tr/tiratlar/svetlovidov-sahneyi-birakin/` |
| Treplev tiradı: “Yeni biçimler gerek” | Anton Çehov, Martı, 1. perde. Çeviren: Memo Everything | Yaklaşık 2 dakika, Erkek, Dram | `/tr/tiratlar/treplev-yeni-bicimler/` |
| Trigorin tiradı: “Yazmalıyım, yazmalıyım” | Anton Çehov, Martı, 2. perde. Çeviren: Memo Everything | 2–2,5 dakika, Erkek, Dram | `/tr/tiratlar/trigorin-yazmaliyim/` |
| Sonya tiradı: “Yaşayacağız Vanya Dayı” | Anton Çehov, Vanya Dayı, 4. perde. Çeviren: Memo Everything | Yaklaşık 1,5 dakika, Kadın, Dram | `/tr/tiratlar/vanya-dayi-sonya/` |
| Yedek Anahtar: kısa komedi tiradı | Memo Everything için yazılmış özgün metin | Yaklaşık 1 dakika, Kadın, Komedi, Kullanımı serbest | `/tr/tiratlar/yedek-anahtar/` |

### Tam oyunlar (7)

- **Ağzı Çiçekli Adam, iki kişilik kısa oyun**: Eli kolu paket dolu bir adam trenini kaçırmıştır. Yan masadaki yabancı ona tezgâhtarların nasıl paket yaptığını anlatır, uzun uzun, hayran hayran. Yirmi dakika sonra nedenini öğreniriz. `/tr/oyunlar/agzi-cicekli-adam/`
- **Antigone, oyunun tamamı**: Kral, savaşta ölen kardeşlerden birinin gömülmesini yasaklar. Kız kardeşleri Antigone yasağı çiğner. Oyun bir günde geçer ve kimse o günden sağlam çıkmaz. `/tr/oyunlar/antigone/`
- **Ayı, tek perdelik komedi**: Popova ölen kocasına sonsuza kadar sadık kalmaya yeminlidir. Smirnov ise kocasının yulaf borcunu bugün almaya. Yarım saat sonra düello edeceklerdir. Kulüplerin ve sınıfların en sevdiği kısa oyunlardan biri. `/tr/oyunlar/ayi/`
- **Evlenme Teklifi, tek perdelik komedi**: Lomov frakını giyip komşunun kızını istemeye gelir. Kız evet demeye dünden razıdır. Ama söz önce bir çayıra, sonra iki köpeğe gelir ve kimse haklı olmaktan vazgeçemez. `/tr/oyunlar/evlenme-teklifi/`
- **Kuğu Şarkısı, iki kişilik kısa oyun**: Kendi gecesinin ardından sarhoş uyuyakalan Svetlovidov, uyandığında tiyatroda yapayalnızdır. Kırk beş yıllık çukura bakar. Tiyatrocuların tiyatro hakkında oynayabileceği en güzel on beş dakikalardan biri. `/tr/oyunlar/kugu-sarkisi/`
- **Martı, oyunun tamamı**: Genç Treplev göl kıyısında yeni bir tiyatro denemesi yapar; oyunu sevdiği kız, Nina oynar. Annesi ünlü bir oyuncu, annesinin sevgilisi ünlü bir yazar. O akşamdan sonra kimse yerinde kalamaz. Çehov buna komedi demişti. `/tr/oyunlar/marti/` (4 perde, her biri ayrı sayfada)
- **Tütünün Zararları, tek kişilik oyun**: Nyuhin, karısı istediği için tütünün zararlarını anlatmaya çıkar. Anlatamaz. On beş dakikada otuz üç yıl dökülür. Komik başlayan, sonra insanın boğazına oturan bir tek kişilik oyun. `/tr/oyunlar/tutunun-zararlari/`

### Sahneler

- **İki kişilik kısa tiyatro metni: Ece ile Mert** (sesli canlı prova): Prömiyere on dakika var, Mert kuliste uyuyor. Memo Everything’in özgün sahnesi. `/tr/sahneler/iki-kisilik-komedi/`
- **Şair Evlenmesi: “Yan cebime ko”** (rol seçip metni kopyalama): Şinasi, 1860. Yedinci sahneden `/tr/sahneler/sair-evlenmesi/`
- Ayı: Alacaklı: Adam borcunu istiyor, kadın yasını tutuyor. İkisi de inatçı. · Kadın ve erkek, kısa bir uşak rolü · komedi `/tr/oyunlar/ayi/metin/#1-2`
- Ayı: Kadınlar ve erkekler: Aşkta kim sadık? İki tirat ve bir kavga. · Kadın ve erkek, kısa bir uşak rolü · komedi `/tr/oyunlar/ayi/metin/#1-4`
- Martı: Nina dönüyor: İki yıl sonra bir gece, cama biri vuruyor. · Kadın ve erkek · dram `/tr/oyunlar/marti/perde-4/#4-3`
- Martı: Sargı: Anne oğlunun yarasını sarıyor. Sonra kavga başlıyor. · Anne ve oğul · dram `/tr/oyunlar/marti/perde-3/#3-2`
- Martı: “Gel ve al onu”: Adam ayrılmak istiyor, kadın buna izin vermeyecek. · Kadın ve erkek · dram `/tr/oyunlar/marti/perde-3/#3-3`
- Evlenme Teklifi: Öküz Çayırı: Evlenecekler, ama önce bu çayır kimin? · Kadın ve erkek · komedi `/tr/oyunlar/evlenme-teklifi/metin/#1-3`
- Evlenme Teklifi: Bilgiç mi, Fişek mi?: Barıştılar. Keşke köpeklerden söz açmasalardı. · Kadın ve erkek · komedi `/tr/oyunlar/evlenme-teklifi/metin/#1-6`
- Evlenme Teklifi: Fraklı komşu: Baba borç isteneceğini sanıyor. · İki erkek · komedi `/tr/oyunlar/evlenme-teklifi/metin/#1-1`
- Kuğu Şarkısı: İki ihtiyar: Gece yarısı, boş bir tiyatro, bir oyuncu ve suflörü. · İki erkek · dram `/tr/oyunlar/kugu-sarkisi/metin/#1-2`
- Kuğu Şarkısı: Yetenek yaşlanmaz: Üç dakikada Lear, Hamlet ve bütün bir meslek. · İki erkek · dram `/tr/oyunlar/kugu-sarkisi/metin/#1-4`
- Ağzı Çiçekli Adam: Çiçek: Bir yabancı, bir sokak lambası ve tatlı bir sözcük. · İki erkek · dram `/tr/oyunlar/agzi-cicekli-adam/metin/#1-5`
- Antigone: İki kız kardeş: Biri gömmeye kararlı, öbürü kardeşini kaybetmek istemiyor. · İki kadın · dram `/tr/oyunlar/antigone/metin/#1-1`
- Antigone: Haimon babasına karşı: Bir oğul, kral olan babasını ikna etmeye çalışıyor. · İki erkek, koro başı · dram `/tr/oyunlar/antigone/metin/#1-5`

### Isınma programları (4)

#### Diksiyon tekerlemeleri

Diksiyon için tekerlemeler, zorlandığın harfe göre sıralı. Nasıl çalışılacağı ve 5 dakikalık günlük program ile. `/tr/sahneye-cikmadan/diksiyon-tekerlemeleri/`

Bölümler: Nasıl çalışılır? · B ve P: dudaklar · S ve Ş: ıslık · D ve T: dil ucu · K ve R: sertlik ve titreşim · Ç ve S yan yana · H: yutulan harf · Beş dakikalık günlük program · Şimdi dene: mantarsız · Hızlı metin isteyene · Tekerlemeden repliğe

#### Oyuna 5 dakika kala

Nefes, ses, diksiyon, beden, odak. Her birine bir dakika. Telefonu makyaj aynasına daya, gerisini sayaç söylesin. `/tr/sahneye-cikmadan/oyuna-5-dakika-kala/`

- **Nefes**: Ayaklarını omuz genişliğinde aç. Bir elini karnına koy. / Burnundan al, 4’e kadar say. Elin öne gelsin, omuzların kalkmasın. / “Fff” diye uzun uzun ver, 8’e kadar say.
- **Ses**: Ağzın kapalı, “mmm” de. Titreşimi dudaklarında ara. / Aynı sesi aç: mmma, mmme, mmmi, mmmo. / Esner gibi yukarıdan aşağı kay. Zorlamadan.
- **Diksiyon**: “Şu köşe yaz köşesi, şu köşe kış köşesi, ortada su şişesi.” / “Bir berber bir berbere, bre berber beri gel demiş.” / İlk repliğin. Alçak sesle, son heceleri yutmadan.
- **Beden**: Omuzlarını kulaklarına çek, üç saniye tut, bırak. / Başını yavaşça sağa, sonra sola eğ. / Yerinde birkaç kez yaylan. Dur, ayaklarını hisset.
- **Odak**: Gözlerini kapat. Binadaki en uzak sesi bul. / Sahneye girmeden hemen önce neredeydin? / İlk sözünü kime söylüyorsun? Ondan ne istiyorsun?

#### Seçmeye 10 dakika kala

Koridor dolu, herkes aynı kâğıda bakıyor. Sen oturduğun yerden, kimse fark etmeden hazırlan. `/tr/sahneye-cikmadan/secme-oncesi/`

- **Yerleş**: Kâğıdı bırak. İki ayağın yerde, sırtın sandalyede. / Nefesini pipetten verir gibi uzun uzun ver. Halkayı izle. / Odadaki en eski eşyayı bul. Kim bilir neler görmüştür?
- **Ses**: Yalnız senin duyacağın kadar mırıldan. / Ağzın kapalı, kocaman bir lokum çiğne. / İlk sayfanı sessizce, dudaklarını abartarak söyle.
- **Sahne**: Karşında kim var? Ondan ne istiyorsun? / İlk cümleden bir dakika önce ne oldu? / Parçanı içinden bir kez hızlıca geç. Hiçbir şeyi düzeltme.
- **İlk söz**: Yalnız ilk cümlen. Fısıltıyla, üç ayrı niyetle. / Tonu unut, niyeti sakla.
- **Kapı**: Kalk, omuzlarını çevir, dizlerini yumuşat. / İçeri girince önce selam ver. Acele yok, sen gelince başlıyor.

#### Ses açma egzersizleri

Gevşe, nefes al, mırıldan, kay, söyle. Sıra önemli: her adım bir sonrakinin kapısını açıyor. `/tr/sahneye-cikmadan/ses-acma-egzersizleri/`

- **Gevşeme**: Omuzlarını geriye doğru çevir. Ellerini silkele. / Çene eklemini parmak uçlarınla ov. Ağzın hafif açık kalsın. / Esne. Zorlamadan, sesli sesli.
- **Nefes**: Elini karnına koy. Nefes alırken elin öne gelsin. / “Sss” diye verirken içinden 8’e kadar say. Sonrakinde 12’ye. / Kesik kesik ver: “ss, ss, ss”. Karnın her seferinde kımıldasın.
- **Mırıltı**: Ağzın kapalı “mmm”. Dudakların gıdıklanmalı. / Titreşimi gezdir: dudak, burun, alın, göğüs. / Heceye aç: ma, me, mı, mi, mo, mö, mu, mü.
- **Aralık**: Dudaklarını at gibi titret, sesi yukarı aşağı kaydır. / “Nnn” ile pesten tize çık, rahat ettiğin yerden dön. / Birden ona kadar say: her sayıda bir basamak yukarı, sonra geri.
- **Tekerleme**: “Kartal kalkar dal sarkar, dal sarkar kartal kalkar.” / “Şu yoğurdu sarımsaklasak da mı saklasak, sarımsaklamasak da mı saklasak?” / Aynısını abartılı dudaklarla, yarım hızda.
- **Metin**: Tiradının ilk cümlesi. Alçak sesle, son heceye kadar. / Aynı cümleyi salonun en arkasındaki kişiye söyle. Bağırma, ulaştır.

### Tiyatro tarihi dizisi (6)

- **Çehov**: Çehov’un insanları çay içer, kâğıt oynar, havadan söz eder. Bu sırada hayatları yıkılır ya da kurulur. Oyuncudan istediği şey az: söyle, dinle ve asıl derdini göstermemeye çalış. `/tr/tiyatro-tarihi/cehov/`
- **Molière**: Önce oyuncuydu. Topluluk yönetti, oyuncularına göre roller yazdı, zor komik rolleri kendine ayırdı. Onun komedisinde sahnedeki hiç kimse durumu komik bulmaz. `/tr/tiyatro-tarihi/moliere/`
- **Orta oyunu ve Karagöz**: Biri perdede deriden tasvirlerle, diğeri meydanda canlı oyuncuyla oynanır. İkisinin de kalbinde aynı şey var: birbirini anlamayan iki kişinin bitmeyen atışması. `/tr/tiyatro-tarihi/orta-oyunu-ve-karagoz/`
- **Shakespeare’in sahnesi**: Öğleden sonra, açık havada, neredeyse boş bir sahnede ve üç yanı seyirciyle çevrili oynanırdı. Metinlerdeki pek çok tuhaflık, kendini o sahneye koyunca anlaşılır. `/tr/tiyatro-tarihi/shakespeare/`
- **Şinasi ve Şair Evlenmesi**: Batı tarzında yazılmış ilk Türkçe oyun sayılan Şair Evlenmesi, 1860’ta bir gazetede bölüm bölüm yayımlandı. Kısa, hızlı ve hâlâ komik: çünkü rüşveti, mahalle baskısını ve görücü usulünü tanıyoruz. `/tr/tiyatro-tarihi/sinasi-ve-sair-evlenmesi/`
- **Antik Yunan: trajedi nedir?**: Trajedi nedir, özellikleri neler ve Antik Yunan’da nasıl oynanırdı? Antigone ve Medea’dan tiratlarla, oyuncular için. `/tr/tiyatro-tarihi/trajedi/`

### Ezber ve uygulama rehberleri (3)

- **Bir oyunun var, nasıl çalışırsın?**: Oyun metnini provaya dönüştür: PDF, Word ya da sayfa fotoğrafını ekle, rolleri kontrol et, kendi rolünü seç ve çalışmaya başla. `/tr/ezber/oyununu-yukle/`
- **Sahneyi tek başına nasıl çalışırsın?**: Partnerin yok mu? Rolünü seç, karşı replikleri sesli dinle, kendi repliklerini adım adım gizle ve takıldığın yere geri dön. `/tr/ezber/sahneyi-tek-basina-calis/`
- **Replik ezberleme uygulamaları**: Memo Everything’i biz yapıyoruz; bunu bilerek oku. Bazı durumlarda başka bir uygulama sana daha uygun, onları da yazdık. `/tr/ezber/uygulamalar/`

### Blog (3)

- **Metot oyunculuğu nedir?**: Metot oyunculuğu nedir, Stanislavski’nin çalışmasından nasıl doğdu, nerede yanlış anlaşılıyor? Deneyebileceğin güvenli bir alıştırmayla. `/tr/blog/metot-oyunculugu/`
- **Oyuncu nasıl olunur?**: Oyuncu olmak isteyenler için yol haritası: konservatuvar, kurs, amatör tiyatro, ilk seçme ve dolandırıcı ajanslardan korunma. `/tr/blog/oyuncu-nasil-olunur/`
- **Tirat nedir?**: Tirat nedir, monologdan farkı ne? Kısa cevap, örnekler ve bir tiradı eline aldığında ilk yapacağın üç şey. `/tr/blog/tirat-nedir/`

### Ekipler

- **Ekibinle evde de prova yap**: Salon haftada iki gün, oyuna üç hafta var ve birileri hep eksik. Herkes repliğini bir kez kaydetsin; eksik olan da evde, ekibin sesiyle çalışsın. `/tr/ekipler/`

## English (`/en/`)

### Tiratlar (30)

| Tirat | Kaynak | Süre ve rol | Adres |
|---|---|---|---|
| Algernon: why I can’t dine with Aunt Augusta | Oscar Wilde, The Importance of Being Earnest, Act 1 | About 1 minute, Man, Comedy | `/en/monologues/algernon-dining-with-relations/` |
| Bottom: “I have had a most rare vision” | William Shakespeare, A Midsummer Night’s Dream, Act 4, Scene 1 | About 1½ minutes, Any actor, Comedy | `/en/monologues/bottoms-dream/` |
| Claudius: “O, my offence is rank” | William Shakespeare, Hamlet, Act 3, Scene 3 | About 2 minutes, Man, Drama | `/en/monologues/claudius-my-offence-is-rank/` |
| Gertrude: “There is a willow grows aslant a brook” | William Shakespeare, Hamlet, Act 4, Scene 7 | About 1 minute, Woman, Drama | `/en/monologues/gertrude-there-is-a-willow/` |
| Hamlet: “O what a rogue and peasant slave am I!” | William Shakespeare, Hamlet, Act 2, Scene 2 | About 3½ minutes, Man, Drama | `/en/monologues/hamlet-rogue-and-peasant-slave/` |
| Hamlet: “To be, or not to be” | William Shakespeare, Hamlet, Act 3, Scene 1 | About 2 minutes, Man, Drama | `/en/monologues/hamlet-to-be-or-not-to-be/` |
| Hamlet: “O that this too too solid flesh would melt” | William Shakespeare, Hamlet, Act 1, Scene 2 | About 2 minutes, Man, Drama | `/en/monologues/hamlet-too-too-solid-flesh/` |
| Helena: “How happy some o’er other some can be” | William Shakespeare, A Midsummer Night’s Dream, Act 1, Scene 1 | About 1½ minutes, Woman, Comedy | `/en/monologues/helena-how-happy-some/` |
| Helena: “Lo, she is one of this confederacy!” | William Shakespeare, A Midsummer Night’s Dream, Act 3, Scene 2 | About 1½ minutes, Woman, Drama and comedy | `/en/monologues/helena-lo-she-is-one/` |
| Juliet: “Gallop apace” | William Shakespeare, Romeo and Juliet, Act 3, Scene 2 | About 2 minutes, Woman, Drama | `/en/monologues/juliet-gallop-apace/` |
| Juliet: “Thou knowest the mask of night is on my face” | William Shakespeare, Romeo and Juliet, Act 2, Scene 2 | About 1½ minutes, Woman, Drama and comedy | `/en/monologues/juliet-mask-of-night/` |
| Juliet: “What if it be a poison?” | William Shakespeare, Romeo and Juliet, Act 4, Scene 3 | About 2 minutes, Woman, Drama | `/en/monologues/juliet-potion-speech/` |
| Juliet: “The clock struck nine when I did send the Nurse” | William Shakespeare, Romeo and Juliet, Act 2, Scene 5 | About 1 minute, Woman, Comedy | `/en/monologues/juliet-the-clock-struck-nine/` |
| Lady Bracknell: on Mr. Bunbury’s health | Oscar Wilde, The Importance of Being Earnest, Act 1 | About 1 minute, Woman, Comedy | `/en/monologues/lady-bracknell-mr-bunbury/` |
| Lady Macbeth: “Out, damned spot!” | William Shakespeare, Macbeth, Act 5, Scene 1. Her lines only | About 1½ minutes, Woman, Drama | `/en/monologues/lady-macbeth-out-damned-spot/` |
| Lady Macbeth: “Unsex me here” | William Shakespeare, Macbeth, Act 1, Scene 5 | About 1 minute, Woman, Drama | `/en/monologues/lady-macbeth-unsex-me-here/` |
| Macbeth: “If it were done when ’tis done” | William Shakespeare, Macbeth, Act 1, Scene 7 | About 1½ minutes, Man, Drama | `/en/monologues/macbeth-if-it-were-done/` |
| Macbeth: “Is this a dagger” | William Shakespeare, Macbeth, Act 2, Scene 1 | About 2 minutes, Man, Drama | `/en/monologues/macbeth-is-this-a-dagger/` |
| The Porter: “Knock, knock, knock. Who’s there?” | William Shakespeare, Macbeth, Act 2, Scene 3 | About 1½ minutes, Any actor, Comedy | `/en/monologues/macbeth-porter-knock-knock/` |
| Macbeth: “Tomorrow, and tomorrow, and tomorrow” | William Shakespeare, Macbeth, Act 5, Scene 5 | Under 1 minute, Man, Drama | `/en/monologues/macbeth-tomorrow-and-tomorrow/` |
| Mercutio: the Queen Mab speech | William Shakespeare, Romeo and Juliet, Act 1, Scene 4 | About 2½ minutes, Man, Comedy turning dark | `/en/monologues/mercutio-queen-mab/` |
| Nora: “I have been your doll-wife” | Henrik Ibsen, A Doll’s House, Act 3. Translated by R. Farquharson Sharp | About 1½ minutes, Woman, Drama | `/en/monologues/nora-doll-wife/` |
| Nora: “I have waited so patiently for eight years” | Henrik Ibsen, A Doll’s House, Act 3. Translated by R. Farquharson Sharp | About 1½ minutes, Woman, Drama | `/en/monologues/nora-the-wonderful-thing/` |
| The Nurse: “Even or odd, of all days in the year” | William Shakespeare, Romeo and Juliet, Act 1, Scene 3 | About 2 minutes, Woman, Comedy | `/en/monologues/nurse-romeo-and-juliet/` |
| Ophelia: “O, what a noble mind is here o’erthrown!” | William Shakespeare, Hamlet, Act 3, Scene 1 | Under 1 minute, Woman, Drama | `/en/monologues/ophelia-noble-mind/` |
| Puck: “My mistress with a monster is in love” | William Shakespeare, A Midsummer Night’s Dream, Act 3, Scene 2 | Under 2 minutes, Any actor, Comedy | `/en/monologues/puck-my-mistress-with-a-monster/` |
| Romeo: “But soft, what light through yonder window breaks?” | William Shakespeare, Romeo and Juliet, Act 2, Scene 2 | About 1½ minutes, Man, Drama | `/en/monologues/romeo-but-soft/` |
| Romeo: “’Tis torture, and not mercy” | William Shakespeare, Romeo and Juliet, Act 3, Scene 3 | About 1½ minutes, Man, Drama | `/en/monologues/romeo-tis-torture-and-not-mercy/` |
| The Plant Sitter: a one-minute comedy | An original monologue by Memo Everything | About 1 minute, Woman, Comedy, Free to use | `/en/monologues/the-plant-sitter/` |
| Titania: “These are the forgeries of jealousy” | William Shakespeare, A Midsummer Night’s Dream, Act 2, Scene 1 | About 2 minutes, Woman, Drama | `/en/monologues/titania-forgeries-of-jealousy/` |

### Tam oyunlar (6)

- **A Doll’s House, the whole play**: Nora once broke the law to save her husband’s life and has been quietly proud of it ever since. Then the man who lent her the money comes to call. Nearly every scene is for two. `/en/plays/a-dolls-house/` (3 perde, her biri ayrı sayfada)
- **A Midsummer Night’s Dream, the whole play**: Everybody goes into the wood wanting something sensible. A good first Shakespeare for a school or a club: many roles, none too long, and a play within the play that’s meant to be bad. `/en/plays/a-midsummer-nights-dream/` (5 perde, her biri ayrı sayfada)
- **Hamlet, the whole play**: A prince is asked by his dead father to take revenge and spends five acts finding out what that costs. Read it through, or go straight to your scene. `/en/plays/hamlet/` (5 perde, her biri ayrı sayfada)
- **Macbeth, the whole play**: Three witches tell Macbeth he’ll be king. His wife tells him how. It’s the shortest of the great tragedies and it never slows down. `/en/plays/macbeth/` (5 perde, her biri ayrı sayfada)
- **Romeo and Juliet, the whole play**: They meet on Sunday and are dead by Thursday. Read how much of it is funny, and how close it comes to ending well. `/en/plays/romeo-and-juliet/` (5 perde, her biri ayrı sayfada)
- **The Importance of Being Earnest, the whole play**: Jack is Ernest in town and Jack in the country. His friend thinks that’s an excellent idea and borrows it. Nine roles, and every one of them gets good lines. `/en/plays/the-importance-of-being-earnest/` (3 perde, her biri ayrı sayfada)

### Sahneler

- **Beatrice and Benedick: the church scene** (rol seçip metni kopyalama): William Shakespeare, Much Ado About Nothing, Act 4, Scene 1 `/en/scenes/beatrice-and-benedick/`
- **Gwendolen and Cecily: a comedy scene for two women** (rol seçip metni kopyalama): Oscar Wilde, The Importance of Being Earnest, Act 2. Abridged. `/en/scenes/earnest-gwendolen-and-cecily/`
- **A short modern comedy scene for two actors** (sesli canlı prova): Ece and Mert, backstage, ten minutes before opening night. An original scene by Memo Everything. `/en/scenes/modern-comedy-for-two/`
- Macbeth and Lady Macbeth: “We will proceed no further in this business.” She disagrees. · Woman and man · drama · after the soliloquy `/en/plays/macbeth/act-1/#1-7`
- After the murder: Whispers, noises and two daggers that shouldn’t be here. · Woman and man · drama `/en/plays/macbeth/act-2/#2-2`
- The balcony: Two quick minds trying to agree on something. · Woman and man · drama and comedy `/en/plays/romeo-and-juliet/act-2/#2-3`
- Juliet and the Nurse: Juliet wants one word. The Nurse has a headache. · Two women · comedy `/en/plays/romeo-and-juliet/act-2/#2-6`
- Nora and Krogstad: He’s polite and he has a piece of paper. · Woman and man · drama `/en/plays/a-dolls-house/act-1/#1-5`
- Nora and Doctor Rank: She needs a favour. He has a secret. · Woman and man · drama `/en/plays/a-dolls-house/act-2/#2-4`
- Krogstad and Mrs Linde: Two people who hurt each other years ago. · Woman and man · drama `/en/plays/a-dolls-house/act-3/#3-1`
- Nora and Torvald: Their first serious talk in eight years. · Woman and man · drama `/en/plays/a-dolls-house/act-3/#3-5`
- Hamlet and Ophelia: “Get thee to a nunnery.” Someone is listening. · Woman and man · drama · second half of the scene `/en/plays/hamlet/act-3/#3-1`
- Hamlet and his mother: He’s come to tell her what he thinks. It goes wrong at once. · Woman and man · drama `/en/plays/hamlet/act-3/#3-4`

### Isınma programları (3)

#### Ten minutes before an audition

For a chair in a corridor with six other people holding the same sides. Nobody will notice you’re doing it. `/en/warm-ups/before-an-audition/`

- **Arrive**: Both feet on the floor. Put the sides down. / Breathe out slowly, as if through a straw. Follow the circle. / Look around. Name five things in the room that are blue, or red, or ugly.
- **Voice**: Hum so quietly that only you can feel it. / Chew an imaginary toffee. Big, slow, mouth closed. / Mouth your first page without sound. Every consonant.
- **The scene**: Where are you? Who’s in front of you? What do you want from them? / What happened one minute before the first line? / Run the scene in your head once, at speed. Don’t fix anything.
- **First line**: Only the first line. Say it under your breath, three different ways. / Choose none of them. Keep the reason you’re saying it.
- **Go**: Stand up, roll your shoulders, unlock your knees. / Walk in to do the scene, not to be judged. Say hello first.

#### Five minutes before the show

Five steps, one minute each, quiet enough for the wings. Put your phone where you can see it and press start. `/en/warm-ups/five-minutes-before-the-show/`

- **Breath**: Stand tall. Breathe all the way out first. / Breathe in, counting to 4. Breathe out on a soft “sss”, counting to 8. / Keep going. Shoulders stay out of it.
- **Voice**: Hum low and easy. Lips closed, teeth apart. / Slide the hum up and down like a slow siren. / Flutter your lips on one breath. Comfortable notes only.
- **Diction**: “Red leather, yellow leather.” Slow, then quicker. / “The lips, the teeth, the tip of the tongue.” / Your first line, quietly, with every consonant.
- **Body**: Roll your shoulders back. Five slow circles. / Shake out your hands, your arms, then each leg. / Stand still. Feel both feet. Let your jaw hang.
- **Focus**: Look at one object. Find three things you hadn’t noticed. / Where have you just come from? What happened there? / What do you want from the first person you meet?

#### Vocal warm-ups for actors

Breath first, then sound, then words. Ten minutes in an order that lets each part help the next one. `/en/warm-ups/vocal-warm-ups-for-actors/`

- **Release**: Roll your shoulders. Let your head hang and swing a little. / Massage the hinge of your jaw with your fingertips. / Yawn. A real one, if it comes.
- **Breath**: Hands on your lower ribs. Breathe into your hands. / Out on a long “fff”. Wait until you need the next breath. / Breathe out on “sss”, counting to 8. Next time to 12, then 16.
- **Hum**: Hum on one easy note. Look for the buzz in your lips. / Move the buzz: lips, nose, forehead, chest. / Open the hum: “mmm-ah”, “mmm-oh”, “mmm-ee”.
- **Range**: Lip trills, sliding up and down like a toy car. / Sirens on “ng”, from comfortable low to comfortable high. / Count from one to ten, starting low and climbing. Then back.
- **Twisters**: “Unique New York, you know you need unique New York.” / “Red leather, yellow leather.” Five times, clean before fast. / “She stood on the balcony, inexplicably mimicking him hiccuping.”
- **Text**: Your first speech on a whisper of sound, all consonants. / Now to someone at the back of the room. Reach, don’t push.

### Tiyatro tarihi dizisi (6)

- **Ancient Greek theatre**: How ancient Greek theatre worked for the people on stage: the chorus, masks, the space and the voice, and what actors can use from it. `/en/theatre-history/ancient-greek-theatre/`
- **Commedia dell’arte**: Professional companies, a handful of characters everyone knew, a plot on a sheet of paper, and the rest made up in front of the audience. For about two hundred years, it was the comedy Europe wanted. `/en/theatre-history/commedia-dell-arte/`
- **Ibsen and Chekhov**: Kings left the stage and people with bills moved in. The furniture became real, the speeches got shorter, and the most important thing in a scene was often the one nobody mentioned. `/en/theatre-history/ibsen-and-chekhov/`
- **Molière**: He was an actor first. He ran a company, wrote parts to fit its members, and kept the difficult comic ones for himself. The result is a kind of comedy where nobody on stage thinks anything is funny. `/en/theatre-history/moliere/`
- **Shakespeare’s stage**: An open-air playhouse in the afternoon, a platform with almost nothing on it, and up to 3,000 people who can see you seeing them. Nearly everything strange about the plays makes sense once you stand there. `/en/theatre-history/shakespeares-stage/`
- **Stanislavski**: A rich amateur who was never satisfied with his own acting spent forty years asking one question: how can you be alive on stage every night, and not only when you’re in the mood? Most acting classes are still working on his answers. `/en/theatre-history/stanislavski/`

### Ezber ve uygulama rehberleri (3)

- **Got a play? Start here**: Turn a PDF, Word file or photos of your script into a rehearsal: add it, check the roles, pick yours and start running lines. `/en/learn-lines/add-your-play/`
- **The best apps to learn lines**: We make Memo Everything, so read this with that in mind. There are good reasons to choose one of the others, and we’ve written them down. `/en/learn-lines/best-apps/`
- **How to rehearse a scene alone**: No partner tonight? Pick your role, hear the other lines read aloud, hide yours bit by bit and fix the spots where you get stuck. `/en/learn-lines/rehearse-a-scene-alone/`

### Blog (3)

- **How to cry on command**: How actors cry on cue without hurting themselves or faking it: physical ways in, honest ways in, and what to do when tears won’t come. `/en/blog/how-to-cry-on-command/`
- **What is method acting?**: What method acting is, how it grew out of Stanislavski’s work, what people get wrong about it and one safe exercise to try yourself. `/en/blog/method-acting/`
- **Stage fright: what actors can do**: Practical ways for actors to handle stage fright: what to do the week before, the hour before and in the moment you forget a line. `/en/blog/stage-fright/`

### Ekipler

- **Rehearse with your whole cast, even at home**: One of you shares the script. Everyone records their own lines once. After that, anybody can run any scene with the real voices, at midnight, in the kitchen. `/en/for-groups/`

## Italiano (`/it/`)

### Tiratlar (28)

| Tirat | Kaynak | Süre ve rol | Adres |
|---|---|---|---|
| Amleto: «Che cosa è Ecuba per lui?» | William Shakespeare, Amleto, atto II, scena II. Traduzione di Carlo Rusconi | Circa 3 minuti e mezzo, Uomo, Drammatico | `/it/monologhi/amleto-che-cosa-e-ecuba/` |
| Amleto: «Essere o non essere» | William Shakespeare, Amleto, atto III, scena I. Traduzione di Carlo Rusconi | Circa 2 minuti, Uomo, Drammatico | `/it/monologhi/amleto-essere-o-non-essere/` |
| Amleto: «Un mese appena!» | William Shakespeare, Amleto, atto I, scena II. Traduzione di Carlo Rusconi | Circa 2 minuti, Uomo, Drammatico | `/it/monologhi/amleto-fragilita/` |
| Beatrice: «Morto è Florindo, morto è il mio bene» | Carlo Goldoni, Il servitore di due padroni, atto III, scena III | Circa 1 minuto, Donna, Drammatico | `/it/monologhi/beatrice-morto-e-florindo/` |
| Ciampa: «Volti la pagina, signora!» | Luigi Pirandello, Il berretto a sonagli, atto II, scena V | Circa 1 minuto e mezzo, Uomo, Drammatico | `/it/monologhi/ciampa-il-berretto-a-sonagli/` |
| Ciampa: la corda seria, la civile, la pazza | Luigi Pirandello, Il berretto a sonagli, atto I, scena IV | Circa 1 minuto e mezzo, Uomo, Comico e amaro | `/it/monologhi/ciampa-le-tre-corde/` |
| Ciampa: «Pupi siamo, caro signor Fifí!» | Luigi Pirandello, Il berretto a sonagli, atto I, scena IV | Circa 1 minuto, Uomo, Comico e amaro | `/it/monologhi/ciampa-pupi-siamo/` |
| Re Claudio: «La colpa mia è atroce» | William Shakespeare, Amleto, atto III, scena III. Traduzione di Carlo Rusconi | Circa 2 minuti e mezzo, Uomo, Drammatico | `/it/monologhi/claudio-la-colpa-mia-e-atroce/` |
| Giulietta: «Affrettatevi, corsieri» | William Shakespeare, Giulietta e Romeo, atto III, scena II. Traduzione di Carlo Rusconi | Circa 2 minuti, Donna, Drammatico | `/it/monologhi/giulietta-affrettatevi-corsieri/` |
| Giulietta: «Erano le nove quando inviai la nutrice» | William Shakespeare, Giulietta e Romeo, atto II, scena V. Traduzione di Carlo Rusconi | Circa 1 minuto, Donna, Comico | `/it/monologhi/giulietta-erano-le-nove/` |
| Giulietta al balcone: «Mi ami, Romeo?» | William Shakespeare, Giulietta e Romeo, atto II, scena II. Traduzione di Carlo Rusconi | Circa 1 minuto e mezzo, Donna, Drammatico e leggero | `/it/monologhi/giulietta-il-velo-di-tenebre/` |
| Giulietta: la fiala | William Shakespeare, Giulietta e Romeo, atto IV, scena III. Traduzione di Carlo Rusconi | Circa 2 minuti e mezzo, Donna, Drammatico | `/it/monologhi/giulietta-la-fiala/` |
| Il Direttore: «E sbatta le uova!» | Luigi Pirandello, Sei personaggi in cerca d’autore (1921), prima parte | Circa 1 minuto, Qualsiasi interprete, Comico | `/it/monologhi/il-direttore-le-uova/` |
| Il pacco: monologo comico moderno | Testo originale scritto per Memo Everything | Circa 1 minuto, Qualsiasi interprete, Comico, Uso libero | `/it/monologhi/il-pacco/` |
| Il Padre: «Il dramma per me è tutto qui» | Luigi Pirandello, Sei personaggi in cerca d’autore (1921), prima parte | Circa 1 minuto e mezzo, Uomo, Drammatico | `/it/monologhi/il-padre-il-dramma-e-tutto-qui/` |
| L’uomo dal fiore in bocca: «Un nome dolcissimo» | Luigi Pirandello, L’uomo dal fiore in bocca (1923) | Circa 1 minuto e mezzo, Uomo, Drammatico | `/it/monologhi/l-uomo-dal-fiore-epitelioma/` |
| L’uomo dal fiore in bocca: il gusto della vita | Luigi Pirandello, L’uomo dal fiore in bocca (1923) | Circa 2 minuti, Uomo, Drammatico | `/it/monologhi/l-uomo-dal-fiore-il-gusto-della-vita/` |
| La Figliastra: «Che è il palcoscenico?» | Luigi Pirandello, Sei personaggi in cerca d’autore (1921), seconda parte | Circa 2 minuti, Donna, Drammatico | `/it/monologhi/la-figliastra-alla-bambina/` |
| La Figliastra: «Prenderò il volo!» | Luigi Pirandello, Sei personaggi in cerca d’autore (1921), prima parte | Circa 2 minuti, Donna, Drammatico | `/it/monologhi/la-figliastra-prendero-il-volo/` |
| Mercuzio: la fata dei sogni | William Shakespeare, Giulietta e Romeo, atto I, scena IV. Traduzione di Carlo Rusconi | Circa 2 minuti, Uomo, Comico, poi inquieto | `/it/monologhi/mercuzio-la-fata-dei-sogni/` |
| Mirandolina: «Sono nel brutto impegno!» | Carlo Goldoni, La locandiera, atto III, scena XIII | Circa 1 minuto, Donna, Comico | `/it/monologhi/mirandolina-il-brutto-impegno/` |
| Mirandolina: «Mi piace l’arrosto, e del fumo non so che farne» | Carlo Goldoni, La locandiera, atto I, scena IX | Circa 2 minuti, Donna, Comico | `/it/monologhi/mirandolina-mi-piace-l-arrosto/` |
| La Nutrice: «Oh memoria! oh buon cervello che è il mio!» | William Shakespeare, Giulietta e Romeo, atto I, scena III. Traduzione di Carlo Rusconi | Circa 2 minuti, Donna, Comico | `/it/monologhi/nutrice-giulietta-e-romeo/` |
| Ofelia: «Oh qual nobile anima» | William Shakespeare, Amleto, atto III, scena I. Traduzione di Carlo Rusconi | Circa 1 minuto, Donna, Drammatico | `/it/monologhi/ofelia-nobile-anima/` |
| Romeo: «Qual luce scende da quel verone?» | William Shakespeare, Giulietta e Romeo, atto II, scena II. Traduzione di Carlo Rusconi | Circa 1 minuto e mezzo, Uomo, Drammatico | `/it/monologhi/romeo-qual-luce/` |
| Santuzza: «L’amore antico non si scorda più» | Giovanni Verga, Cavalleria rusticana, scena I | Circa 2 minuti, Donna, Drammatico | `/it/monologhi/santuzza-cavalleria-rusticana/` |
| Smeraldina: «Le leggi le hanno fatte gli uomini» | Carlo Goldoni, Il servitore di due padroni, atto II, scena VIII | Meno di 1 minuto, Donna, Comico | `/it/monologhi/smeraldina-le-voci-e-le-noci/` |
| Truffaldino: «Son stuffo d’aspettar» | Carlo Goldoni, Il servitore di due padroni, atto I, scena VI. In veneziano | Circa 1 minuto e mezzo, Qualsiasi interprete, Comico | `/it/monologhi/truffaldino-la-fame/` |

### Tam oyunlar (8)

- **Amleto, testo completo in italiano**: Tutta la tragedia in italiano, nella versione in prosa che Carlo Rusconi pubblicò nell’Ottocento. La lingua è antica ma scorre, e puoi tagliarla, copiarla e portarla in scena senza chiedere a nessuno. `/it/opere/amleto/` (5 perde, her biri ayrı sayfada)
- **Cavalleria rusticana, atto unico**: È il dramma, non l’opera di Mascagni, che venne dopo. Santuzza è stata tradita da Turiddu, Turiddu ama Lola, Lola ha un marito. In un atto solo, e in una sola mattina, si arriva al duello. `/it/opere/cavalleria-rusticana/`
- **Giulietta e Romeo, testo completo in italiano**: Si conoscono di domenica e giovedì sono morti. Nella prosa di Carlo Rusconi, con la grafia dell’Ottocento, tutto il testo da leggere, tagliare e provare. `/it/opere/giulietta-e-romeo/` (5 perde, her biri ayrı sayfada)
- **Il berretto a sonagli, testo completo**: Beatrice fa arrestare il marito con l’amante, che è la moglie dello scrivano Ciampa. Ha ragione lei. Ma in un paese della Sicilia la ragione non basta, e Ciampa trova un rimedio che non ha ucciso nessuno. `/it/opere/il-berretto-a-sonagli/` (2 perde, her biri ayrı sayfada)
- **Il servitore di due padroni, testo completo**: Truffaldino, l’Arlecchino di Goldoni, si mette a servizio da due padroni insieme per mangiare due volte. Non sa che i due si stanno cercando. Il testo alterna l’italiano e il veneziano. `/it/opere/il-servitore-di-due-padroni/` (3 perde, her biri ayrı sayfada)
- **L’uomo dal fiore in bocca, atto unico**: Un viaggiatore carico di pacchetti ha perso il treno. Al tavolino accanto, un uomo gli chiede come i commessi fanno i nodi. Venti minuti dopo sapremo perché. Due attori, due sedie, un lampione. `/it/opere/l-uomo-dal-fiore-in-bocca/`
- **La locandiera, testo completo**: Mirandolina ha una locanda, tre spasimanti e nessuna voglia di sposarsi. Quando arriva un cavaliere che la tratta male, si mette in testa di farlo innamorare entro domani. Ci riesce, ed è lì che cominciano i guai. `/it/opere/la-locandiera/` (3 perde, her biri ayrı sayfada)
- **Sei personaggi in cerca d’autore, testo completo**: Una compagnia prova una commedia che nessuno capisce. Entrano sei persone in lutto e chiedono di essere rappresentate. È il testo della prima edizione, quella del 1921, più breve della versione che si recita di solito. `/it/opere/sei-personaggi-in-cerca-d-autore/` (3 perde, her biri ayrı sayfada)

### Sahneler

- **Una scena comica per due attori** (sesli canlı prova): Giulia e Marco, dietro le quinte, dieci minuti prima del debutto. Scena originale di Memo Everything. `/it/scene/commedia-per-due/`
- Mirandolina e il cavaliere: la biancheria: Lei porta le lenzuola e comincia il gioco. · Donna e uomo · comico · La locandiera `/it/opere/la-locandiera/atto-1/#1-15`
- Mirandolina e il cavaliere: il ferro: Adesso è lui che supplica. · Donna e uomo · comico · La locandiera `/it/opere/la-locandiera/atto-3/#3-6`
- Smeraldina e Truffaldino: la lettera: Nessuno dei due sa leggere. Nessuno lo dice. · Donna e uomo · comico · Goldoni `/it/opere/il-servitore-di-due-padroni/atto-2/#2-17`
- Beatrice e Clarice: L’uomo che odia è una donna. · Due donne · Goldoni `/it/opere/il-servitore-di-due-padroni/atto-1/#1-20`
- Turiddu e Santuzza: Lei prega, lui nega. · Donna e uomo · drammatico · Verga `/it/opere/cavalleria-rusticana/testo/#1-2`
- Santuzza e compar Alfio: Una frase che non si può più ritirare. · Donna e uomo · drammatico · Verga `/it/opere/cavalleria-rusticana/testo/#1-5`
- Beatrice e il delegato: Lei vuole una denuncia, lui vuole scappare. · Donna e uomo · comico · Pirandello `/it/opere/il-berretto-a-sonagli/atto-1/#1-5`
- Il Padre e la Figliastra: Rifanno il loro incontro davanti a tutti. · Uomo e donna · drammatico · Pirandello `/it/opere/sei-personaggi-in-cerca-d-autore/atto-2/#2-3`
- Il balcone: Due menti veloci nel buio. · Donna e uomo · Shakespeare `/it/opere/giulietta-e-romeo/atto-2/#2-2`
- Giulietta e la nutrice: Una vuole una parola, l’altra ha mal di testa. · Due donne · comico · Shakespeare `/it/opere/giulietta-e-romeo/atto-2/#2-5`
- Amleto e la madre: È venuto a dirle quello che pensa. · Uomo e donna · drammatico · Shakespeare `/it/opere/amleto/atto-3/#3-4`

### Isınma programları (4)

#### Cinque minuti all’inizio

Cinque passi da un minuto, abbastanza silenziosi per le quinte. Appoggia il telefono dove lo vedi e premi Inizia. `/it/riscaldamento/cinque-minuti/`

- **Fiato**: In piedi. Prima di tutto butta fuori l’aria, tutta. / Inspira contando fino a 4. Espira su una «sss» contando fino a 8. / Continua così. Le spalle non lavorano.
- **Voce**: Canticchia a bocca chiusa una nota comoda. Denti staccati. / Fai salire e scendere la nota come una sirena lenta. / Fai vibrare le labbra, come un cavallo stanco.
- **Dizione**: «Tre tozzi di pan secco in tre strette tasche stanno.» Piano. / «Sopra la panca la capra campa.» Tre volte, pulito. / La tua prima battuta, sottovoce, con tutte le consonanti.
- **Corpo**: Spalle indietro, cinque giri lenti. / Scuoti le mani, le braccia, poi una gamba e l’altra. / Fermo. Senti i due piedi. Lascia cadere la mascella.
- **Testa**: Guarda un oggetto. Trova tre cose che non avevi notato. / Da dove arriva il tuo personaggio? Che cosa è appena successo? / Che cosa vuoi dalla prima persona che incontri?

#### Dieci minuti prima del provino

Per una sedia in un corridoio, con altre sei persone che hanno in mano le stesse pagine. Non se ne accorgerà nessuno. `/it/riscaldamento/prima-del-provino/`

- **Arriva**: I due piedi a terra. Appoggia le pagine. / Espira piano, come da una cannuccia. Segui il cerchio. / Guardati intorno. Trova cinque cose blu, o rosse, o brutte.
- **Voce**: Canticchia così piano che lo senti solo tu. / Mastica una caramella mou che non c’è. Grande, lenta, a bocca chiusa. / Di’ la prima pagina senza suono. Tutte le consonanti.
- **La scena**: Dove sei? Chi hai davanti? Che cosa vuoi da lui, o da lei? / Che cosa è successo un minuto prima della prima battuta? / Passa la scena nella testa una volta, veloce. Non correggere niente.
- **Attacco**: Solo la prima battuta, sottovoce, in tre modi diversi. / Non sceglierne nessuno. Tieni il motivo per cui la dici.
- **Vai**: In piedi. Sciogli le spalle e le ginocchia. / Entra per fare la scena, non per farti giudicare. Prima, saluta.

#### Scioglilingua per attori

Non servono a essere veloci. Servono a scoprire dove la lingua fa la furba. Scegli la consonante che ti dà problemi, vai piano, e accelera solo quando è pulito. `/it/riscaldamento/scioglilingua/`

Bölümler: Come si usano · Per la R e la TR · Per la S e la SS · Per P, B e le doppie · Per GL, GN, SC · Per il fiato lungo · Prova adesso: con un tappo, e poi senza · La prossima fatica è la memoria

#### Riscaldare la voce

Prima il fiato, poi il suono, poi le parole. Dieci minuti in un ordine in cui ogni parte prepara la successiva. `/it/riscaldamento/voce/`

- **Sciogli**: Gira le spalle. Lascia dondolare la testa in avanti. / Massaggia l’attacco della mascella con le dita. / Sbadiglia. Uno vero, se arriva.
- **Fiato**: Mani sulle ultime costole. Respira dentro le mani. / Fuori con una «fff» lunga. Aspetta di avere bisogno d’aria. / Espira su «sss» contando fino a 8. Poi fino a 12, poi a 16.
- **Bocca chiusa**: «Mmm» su una nota comoda. Cerca il formicolio alle labbra. / Sposta il formicolio: labbra, naso, fronte, petto. / Apri: «mmm-a», «mmm-o», «mmm-e».
- **Estensione**: Labbra che vibrano, su e giù come una macchinina. / Sirene su «ng», dal basso comodo all’alto comodo. / Conta da uno a dieci salendo. Poi torna giù.
- **Parole**: «Trentatré trentini entrarono a Trento, tutti e trentatré trotterellando.» / «Apelle, figlio di Apollo, fece una palla di pelle di pollo.» Cinque volte. / Solo vocali: di’ la tua prima battuta senza consonanti. Poi rimettile.
- **Testo**: La prima battuta con un filo di voce, tutta consonanti. / Adesso a qualcuno in fondo alla stanza. Arrivaci, non spingere.

### Tiyatro tarihi dizisi (6)

- **La commedia dell’arte**: «Arte» qui vuol dire mestiere. Erano professionisti che vivevano di teatro: poche maschere conosciute da tutti, una trama scritta su un foglio, e il resto fatto sul momento davanti al pubblico. `/it/storia-del-teatro/commedia-dell-arte/`
- **Goldoni**: Goldoni chiese agli attori una cosa che non avevano mai fatto: imparare la parte a memoria. In cambio diede loro personaggi nuovi, con un lavoro, un passato e il diritto di cambiare idea. `/it/storia-del-teatro/goldoni/`
- **Pirandello**: I personaggi di Pirandello ragionano moltissimo perché soffrono moltissimo. Se reciti la filosofia, il pubblico si addormenta. Se reciti la persona che si difende con la filosofia, non respira più. `/it/storia-del-teatro/pirandello/`
- **Stanislavskij**: Un dilettante ricco, mai contento di come recitava, passò quarant’anni su una domanda sola: come si fa a essere vivi in scena ogni sera, e non soltanto quando si è ispirati? Quasi tutte le scuole lavorano ancora sulle sue risposte. `/it/storia-del-teatro/stanislavskij/`
- **La tragedia greca**: La tragedia racconta una persona importante che, per una propria scelta, va incontro alla rovina. La recitavano al massimo tre attori mascherati, accanto a un coro che cantava e danzava, all’aperto e alla luce del giorno. `/it/storia-del-teatro/tragedia-greca/`
- **Verga e la Duse**: La sera del 14 gennaio 1884, a Torino, il pubblico vide una piazza di paese con la biancheria stesa e sentì parlare gente vera. Santuzza era Eleonora Duse, venticinque anni. Recitare non fu più la stessa cosa. `/it/storia-del-teatro/verga-e-la-duse/`

### Ezber ve uygulama rehberleri (3)

- **App per imparare le battute**: Memo Everything lo facciamo noi, quindi leggi sapendolo. Ci sono buone ragioni per scegliere una delle altre, e le abbiamo scritte. `/it/memoria/app/`
- **Hai un copione? Comincia da qui**: Da un PDF, un file Word o le foto delle fotocopie a una prova: aggiungi il copione, controlla i personaggi, scegli la parte e comincia. `/it/memoria/carica-il-copione/`
- **Provare una scena da soli**: Il partner non c’è? Scegli la tua parte, ascolta le altre battute lette ad alta voce, nascondi le tue e sistema i punti in cui ti blocchi. `/it/memoria/provare-da-soli/`

### Blog (4)

- **Che cos’è un monologo?**: Che cos’è un monologo, in che cosa è diverso da un soliloquio e da una tirata, e tre domande per scegliere quello giusto per un provino. `/it/blog/che-cos-e-un-monologo/`
- **Dizione: e aperta, e chiusa**: Pèsca o pésca? Le regole di dizione che un attore usa davvero: e e o aperte e chiuse, s e z, raddoppiamenti. Con un esercizio. `/it/blog/dizione/`
- **Paura del palcoscenico**: Che cosa può fare un attore contro la paura del palcoscenico: la settimana prima, l’ora prima, e il secondo in cui si dimentica la battuta. `/it/blog/paura-del-palcoscenico/`
- **Provino e self-tape**: Come preparare un provino o un self-tape: che cosa portare, come girarsi a casa, quali errori evitare e come riconoscere un’agenzia falsa. `/it/blog/provino-e-self-tape/`

### Ekipler

- **Provare tutti insieme, anche da casa**: Uno condivide il copione. Ognuno registra una volta le proprie battute. Da quel momento chiunque può ripassare qualsiasi scena con le voci vere, a mezzanotte, in cucina. `/it/compagnie/`

