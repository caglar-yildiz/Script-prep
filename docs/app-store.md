# Putting Memo Everything on the App Store

Everything you fill in on App Store Connect for the iPhone app: what goes where, and the store texts in all 7 languages, ready to paste.

## Status (2 December 2026)

Run GitHub → Actions → **App Store status** for the current state: it lists every upload and build, each purchase that is not approved yet with what Apple still wants for it, and what the iOS version still lacks before it can be submitted.

Done:
- [x] **Build 1.0 (11)** is processed (VALID) and in internal TestFlight testing (group *memo*, 3 testers). Builds 6–10 were refused (ITMS-90208, see below).
- [x] `memo_premium_monthly` is complete (READY_TO_SUBMIT); the subscription group has English and Turkish display names.
- [x] The App Store purchase key is in the Worker, so studio voices check App Store purchases.
- [x] The iOS 1.0 version has its name, privacy policy URL and price.

Still to do (from the report):
1. `memo_premium_yearly`: **Availability** is not set (choose the countries, as for the monthly one). Names, price and review screenshot are done.
2. `memo_extra_script`: **Price Schedule**, **Review screenshot** (the purchase screen) and **Availability** are missing. Names are done.
3. iOS 1.0 version page:
   - **Build**: choose 1.0 (11).
   - **en-US texts**: description, keywords, support URL (§8, §3).
   - **Screenshots**: iPhone 6.9" (§7).
   - **App Review Information**: contact (§6).
   - **App Information**: primary category (§3) and **age rating** (§5).
   - **App Privacy** (§4) and the three purchases in *In-App Purchases and Subscriptions* on the version page (§2). The API does not show these, so check them by hand.
4. Test build 11 on a real iPhone (§9) before *Add for Review*.
5. There is also a **macOS 1.0** version in *Prepare for Submission*. It is not needed and is never sent unless you submit it, so leave it.
6. Apple's warning ITMS-90725 on every upload: from **April 2027** uploads must be built with the iOS 27 SDK (Xcode 27). The *iOS TestFlight* workflow needs a runner image with Xcode 27 by then.

## Replacing 1.0 in review with the new design (1.0.1)

The version waiting for review (25 December 2026) is 1.0 with build 11, which still has the old design. To send the new design instead:

1. Try the new build on a real iPhone in TestFlight first (the list in §9).
2. App Store Connect → the app → **iOS App 1.0** → *Remove this version from review*. It goes back to an editable state; its place in the queue is lost.
3. On the same page set the **Version** to `1.0.1`, as in the build, and choose the new build.
4. **Screenshots**, iPhone 6.9": the files in `marketing/store-screenshots/ios/out/en` and `…/out/tr`, in number order. Remove the old ones.
5. Paste the **description** again (§8, English and Turkish: they now mention the ready texts) and the **review notes** (§6: the old ones describe the old screens).
6. **App Information → Content Rights**: change the answer (§3).
7. **In-App Purchases and Subscriptions** on the version page: check that they are all still ticked, and add `memo_premium_monthly` (it was not sent with 1.0). Also add `memo_premium_plus_monthly` and `memo_premium_plus_yearly`.
8. *Add for Review* → *Submit*.

## 0. What is already done

- Business: Paid Apps agreement, bank account, tax form and the DSA trader declaration.
- The App ID `com.memoeverything.app` and the app record (SKU `memo-everything`).
- The App Store Connect API key in the GitHub secrets `ASC_KEY_ID`, `ASC_ISSUER_ID` and `ASC_KEY_P8`.
- **Builds:** GitHub → Actions → *iOS TestFlight* → *Run workflow* (on `main`). Each run builds a signed app and sends it to App Store Connect; the build number is the run number. After 10–30 minutes it appears under **TestFlight**.
- **A build that never shows up:** "Upload succeeded" in the workflow only means Apple received it. If Apple's processing then refuses it, the build is not listed in TestFlight and the reason comes by e-mail to the Account Holder. Run GitHub → Actions → *App Store status* to see each upload's state with Apple's error codes, plus the purchases, versions and tester groups. Builds 6–10 were refused with ITMS-90208 for the copy of `onnxruntime.framework` Xcode put in `Frameworks/` (the library is linked statically); the TestFlight workflow now leaves such unused copies out before uploading.
- **Ensemble rehearsal** works in the build only once the Firebase file is a secret: Firebase console → Project settings → your iOS app (`com.memoeverything.app`) → download `GoogleService-Info.plist` → open it in a text editor → copy everything → GitHub secret **`GOOGLE_SERVICE_INFO_PLIST`**. For Sign in with Apple: Firebase console → Authentication → Sign-in method → **Apple** → Enable (no other fields needed for the iPhone app).

## 1. TestFlight testers

App Store Connect → your app → **TestFlight**:
- **Internal testing** (people on your App Store Connect team, up to 100): the build is available right away.
- **External testing** (anyone with an e-mail address or a public link, up to 10,000): the first build of each version needs a short Beta App Review (usually under a day). Fill in *Test Information* (what to test, a contact e-mail).

Testers install **TestFlight** from the App Store and accept the invite.

## 2. In-app purchases

The app looks for exactly these product IDs.

**Subscriptions** (App Store Connect → your app → *Monetization → Subscriptions*):
1. Create a subscription group: Reference name `Memo Premium`.
2. In it, create four subscriptions. Premium gives studio voices for 2 scripts a month, Premium Plus for 5. Put Premium Plus on a **higher level** than Premium in the group (drag it above in *Subscription Group → levels*), so moving to it is an upgrade that starts at once. Premium Plus costs twice Premium; use the nearest prices on Apple's list.

| Reference name | Product ID | Duration | Price (Türkiye) | Level |
|---|---|---|---|---|
| Premium Plus Monthly | `memo_premium_plus_monthly` | 1 month | 199,99 TL | 1 |
| Premium Plus Yearly | `memo_premium_plus_yearly` | 1 year | 1.999,99 TL | 1 |
| Premium Monthly | `memo_premium_monthly` | 1 month | 99,99 TL | 2 |
| Premium Yearly | `memo_premium_yearly` | 1 year | 999,99 TL | 2 |

   The prices are the same as on Google Play. They live in `ios/scripts/app_store_products.json` (with the American ones, from which Apple works out the other countries); GitHub → Actions → *App Store products* shows what differs (`plan`) and sets it (`apply`). All four were created and priced this way on 25 December 2026.
3. Each needs a display name and description (localization), and a **review screenshot** (a screenshot of the Premium screen) for the reviewer.
4. Optional: an introductory offer (e.g. a 7-day free trial). The app shows it automatically.

**Extra script** (*Monetization → In-App Purchases*):

| Type | Reference name | Product ID | Price |
|---|---|---|---|
| **Consumable** | Extra Script | `memo_extra_script` | 49,99 TL |

Display name: "Extra studio voices script". Description: "Prepare studio voices for one more script this month." It counts for the month it is bought in only.

The **first** in-app purchases must be submitted **together with an app version**: on the version page, in the *In-App Purchases and Subscriptions* section, add all five before *Add for Review*.

## 3. App information

| Field | Value |
|---|---|
| Category | Primary: **Education**; secondary: **Entertainment** |
| Content rights | **Yes**, it contains third-party content, and you have the rights: since 1.0.1 the app carries ready plays, scenes and monologues. They are public-domain texts, but check the translations first: Sabahattin Ali's Antigone (1941) is free in Türkiye, and may be protected in the United States until the end of 2036. |
| Age rating | See section 5 |
| Privacy Policy URL | `https://memo-studio.cayildiz01.workers.dev/privacy` |
| Terms of Use (EULA) | Use Apple's standard EULA (default). Our own terms are linked from the app and the description. |
| Support URL | `https://memo-studio.cayildiz01.workers.dev/support` |
| Marketing URL | (empty) |
| Copyright | `2026 Çağlar Yıldız` |

The privacy/terms/support pages are deployed with the Worker from `main`, so merge before submitting.

## 4. App Privacy (the "nutrition label")

App Store Connect → your app → **App Privacy** → *Get Started*. "Do you or your third-party partners collect data from this app?" → **Yes**. Then tick:

| Data type | Used for | Linked to the user? | Tracking? |
|---|---|---|---|
| Contact Info → **Name** (the name typed for ensemble groups) | App Functionality | Yes | No |
| Contact Info → **Email Address** (only when an Apple/Google account is linked) | App Functionality | Yes | No |
| User Content → **Audio Data** (lines recorded for a group) | App Functionality | Yes | No |
| User Content → **Other User Content** (texts shared with a group; scripts sent for studio voices) | App Functionality | Yes | No |
| Identifiers → **User ID** (anonymous Firebase id) | App Functionality | Yes | No |
| Purchases → **Purchase History** (purchase ids checked by our server) | App Functionality | Yes | No |

Scanned PDF pages and page photos are read on the phone (Vision); only the text read is sent through the Worker to Gemini to be tidied, and only for that request: the Worker stores no text (only a monthly page count per anonymous id, covered by **User ID**). Apple does not count data processed only in real time and not retained as collected, so no extra row is needed; say so in the review notes if asked.

Everything else: not collected. "Used for tracking": **No** for all. No IDFA, no App Tracking Transparency prompt.

## 5. Age rating questionnaire

Answer **None / No** to all violence, sexual content, profanity, drugs, gambling, horror and medical questions. Then:
- Unrestricted web access: **No**
- User-generated content / messaging: **Yes** — texts and recordings are shared, but only inside invite-only groups. (Apple may rate the app 13+ for this, which is fine for the audience.)
- Contests, loot boxes, gambling: **No**

## 6. App Review information

- **Sign-in required:** No (leave the demo account empty). Apple's review once asked for a demo account anyway (Guideline 2.1, Information Needed), most likely because of the Sign in with Apple and Google buttons on the ensemble screen and in Settings; the notes below now say up front that there is no login and that those buttons are optional. If it is asked again, reply in App Review with the same text.
- **Contact:** your name, phone and e-mail (only Apple sees these).
- **Notes** (paste):

> Memo Everything helps actors and students learn their lines. The app has no login and needs no account: every feature works without signing in, so there is no demo account to provide.
>
> To try it: tap "Try the sample scene first" on the Practise tab, or pick a play, scene or monologue in the Ready texts tab, choose your role and start rehearsing; the other characters' lines are read aloud. You can also add your own text with "Add your own text".
>
> Premium (auto-renewable subscription, memo_premium_monthly / memo_premium_yearly; studio voices for 2 scripts a month) and Premium Plus (memo_premium_plus_monthly / memo_premium_plus_yearly; 5 scripts a month) unlock hands-free cues, video practice and "studio voices": the script is sent to Google's Gemini AI through our server to prepare director's notes and natural voices for each line. The app asks for consent before a script is sent. The bundled sample scene (on the Practise tab) plays studio voices without a purchase.
>
> memo_extra_script is a consumable: one more studio voices script this month, beyond the monthly allowance.
>
> Ensemble rehearsal (optional, the Team tab) lets a cast share a text through an invite code. It needs no account either: type any name and tap "Start" (the app makes an anonymous identity on the device), then tap "Share a text" and pick a text (or "Try with the sample scene" when no text has been added yet) to create a group and rehearse in it. The "Sign in with Apple" and "Sign in with Google" buttons (on that screen under "Used it on another device?", and in the Profile tab under "Account") are optional; they only bring the same groups to another device, and any Apple ID works with them, including your own. Once started, the account can be deleted in the Profile tab → Delete account.

## 7. Screenshots

Required: **iPhone 6.9"** (1320 × 2868 portrait), 3–10 images. Apple scales them down for the smaller iPhones. The *iOS app* workflow in GitHub Actions takes screenshots of the main screens in the simulator (artifact `screenshots`); the ones for the store, with captions, are in `marketing/store-screenshots/ios/out` (English and Turkish; how to make them again: `marketing/store-screenshots/README.md`).

## 8. Version page texts

Name ≤ 30 characters, subtitle ≤ 30, promotional text ≤ 170, keywords ≤ 100 (comma-separated, no spaces needed), description ≤ 4000.

The name, subtitle and keywords are the only texts App Store search reads, and each language has its own (the name too). They were chosen from measured searches in each country (December 2026); see `marketing/aso/README.md` to measure again. Keywords never repeat a word from the name or subtitle: Apple counts each word once.

### English (U.S.) — primary

- **Name:** Memo Everything: Scene Partner
- **Subtitle:** Memorize Lines & Script Reader
- **Promotional text:** Studio voices are here: an AI director reads every line of your script with the right feeling, in natural voices for each character.
- **Keywords:** line,learner,learn,run,monologue,audition,acting,actor,theater,rehearse,self tape,drama,cue,play
- **Description:**

```
Memo Everything is your scene partner. Add a script, pick your role, and rehearse: the app reads everyone else's lines out loud and waits for yours.

READY TEXTS
• Plays, scenes and monologues inside the app: pick one, choose your role and start
• Learn a monologue part by part

REHEARSE YOUR WAY
• Paste text, open a PDF, or photograph script pages
• Pick your role and hear the other characters read their lines
• Hide your lines word by word until you know them by heart
• Practice results show which lines still need work

STUDIO VOICES (PREMIUM)
• An AI director reads the whole play first: the story, the characters and their relationships
• Every line gets a note on how to play it — anger, a whisper, a laugh, a pause
• Natural, distinct voices for each character, male and female, in 7 languages
• Don't like a line? Ask for it angrier, softer, slower, or in your own words

HANDS-FREE
• Hands-free cues: the next line plays as soon as you finish yours
• Keeps rehearsing with the screen off or in another app

ENSEMBLE REHEARSAL
• Share a script with your cast with an invite code
• Everyone records their own lines; rehearse with your real partners' voices

SELF-TAPES
• Record a self-tape with a teleprompter and save it to Photos

Works in English, Turkish, Spanish, German, French, Portuguese and Italian.

Premium is an auto-renewable subscription (monthly or yearly). Payment is charged to your Apple ID; it renews automatically unless cancelled at least 24 hours before the end of the period. Manage or cancel it in your Apple ID settings.
Terms of Use: https://memo-studio.cayildiz01.workers.dev/terms
Privacy Policy: https://memo-studio.cayildiz01.workers.dev/privacy
```

### Türkçe

- **Ad:** Memo Everything: Ezber Provası
- **Alt başlık:** Replik, şiir ve sunum ezberle
- **Tanıtım metni:** Stüdyo sesleri geldi: yapay zekâ yönetmen senaryondaki her repliği doğru duyguyla, her karaktere özel doğal seslerle okur.
- **Anahtar kelimeler:** uygulaması,ezberleme,tiyatro,senaryo,oyunculuk,oyuncu,monolog,prova,seçme,drama,metin,self tape
- **Açıklama:**

```
Memo Everything sahne partnerin. Senaryonu ekle, rolünü seç ve prova et: uygulama diğer herkesin repliklerini sesli okur, seninkini bekler.

HAZIR METİNLER
• Uygulamanın içinde oyunlar, sahneler ve tiratlar: birini aç, rolünü seç, başla
• Tiradı bölüm bölüm ezberle

İSTEDİĞİN GİBİ PROVA
• Metni yapıştır, PDF aç ya da senaryo sayfalarının fotoğrafını çek
• Rolünü seç, diğer karakterlerin repliklerini dinle
• Repliklerini kelime kelime gizleyerek ezberle
• Çalışma sonuçları hangi repliklerin daha çalışılması gerektiğini gösterir

STÜDYO SESLERİ (PREMIUM)
• Yapay zekâ yönetmen önce tüm oyunu okur: hikâyeyi, karakterleri ve aralarındaki ilişkileri
• Her replik için nasıl oynanacağına dair not: öfke, fısıltı, kahkaha, duraksama
• Her karaktere özel, doğal kadın ve erkek sesleri, 7 dilde
• Bir replik içine sinmedi mi? Daha öfkeli, daha yumuşak, daha yavaş ya da kendi sözlerinle iste

ELLER SERBEST
• Eller serbest ipuçları: sen bitirince sıradaki replik kendiliğinden gelir
• Ekran kapalıyken ya da başka bir uygulamadayken de prova devam eder

EKİP PROVASI
• Senaryoyu davet koduyla kadronla paylaş
• Herkes kendi repliklerini kaydeder; gerçek partnerlerinin sesiyle prova edersin

SELF-TAPE
• Teleprompter ile self-tape kaydet, Fotoğraflar'a kaydet

Türkçe, İngilizce, İspanyolca, Almanca, Fransızca, Portekizce ve İtalyanca.

Premium otomatik yenilenen bir aboneliktir (aylık ya da yıllık). Ödeme Apple Kimliği hesabından alınır; dönem bitmeden en az 24 saat önce iptal edilmezse otomatik yenilenir. Apple Kimliği ayarlarından yönetebilir ya da iptal edebilirsin.
Kullanım Koşulları: https://memo-studio.cayildiz01.workers.dev/terms?lang=tr
Gizlilik Politikası: https://memo-studio.cayildiz01.workers.dev/privacy?lang=tr
```

### Español (México and Spain)

- **Nombre:** Memo Everything: Memorizar
- **Subtítulo:** Ensaya tu guion para casting
- **Texto promocional:** Llegan las voces de estudio: un director con IA lee cada línea de tu guion con la emoción justa y voces naturales para cada personaje.
- **Palabras clave:** textos,texto,teatro,monólogo,actuación,actor,ensayar,obra,drama,self tape,escena,papel,diálogo
- **Descripción:** Translate the English one; the first paragraph: "Memo Everything es tu compañero de escena. Añade un guion, elige tu papel y ensaya: la app lee en voz alta las líneas de los demás y espera las tuyas."

### Deutsch

- **Name:** Memo Everything: Text lernen
- **Untertitel:** Theater-Texte auswendig üben
- **Werbetext:** Neu: Studiostimmen. Eine KI-Regie liest jede Zeile deines Skripts mit dem richtigen Gefühl – mit natürlichen Stimmen für jede Figur.
- **Schlüsselwörter:** schauspiel,skript,casting,monolog,rolle,probe,drama,self tape,stichwort,schauspieler,szene,app
- **Beschreibung:** first paragraph: "Memo Everything ist dein Szenenpartner. Füge ein Skript hinzu, wähle deine Rolle und probe: Die App liest die Zeilen der anderen laut vor und wartet auf deine."

### Français

- **Nom :** Memo Everything: Par Cœur
- **Sous-titre :** Monologue et texte de théâtre
- **Texte promotionnel :** Voici les voix studio : un metteur en scène IA lit chaque réplique de ton script avec la bonne émotion et une voix naturelle par personnage.
- **Mots-clés :** apprendre,coeur,casting,comédien,répéter,réplique,script,mémoriser,rôle,self tape,acteur,scène
- **Description :** first paragraph: "Memo Everything est ton partenaire de scène. Ajoute un script, choisis ton rôle et répète : l'app lit à voix haute les répliques des autres et attend les tiennes."

### Português (Brasil)

- **Nome:** Memo Everything: Atuação
- **Subtítulo:** Decorar texto, roteiro, teatro
- **Texto promocional:** Chegaram as vozes de estúdio: um diretor com IA lê cada fala do seu roteiro com a emoção certa e vozes naturais para cada personagem.
- **Palavras-chave:** falas,memorizar,ensaiar,monólogo,ator,atriz,drama,self tape,cena,papel,teste,elenco,peça
- **Descrição:** first paragraph: "Memo Everything é seu parceiro de cena. Adicione um roteiro, escolha seu papel e ensaie: o app lê em voz alta as falas dos outros e espera as suas."

### Italiano

- **Nome:** Memo Everything: Teatro
- **Sottotitolo:** Impara le battute del copione
- **Testo promozionale:** Arrivano le voci da studio: un regista IA legge ogni battuta del copione con l'emozione giusta e voci naturali per ogni personaggio.
- **Parole chiave:** memorizzare,recitazione,monologo,provino,attore,imparare,provare,testi,memoria,self tape,scena,parte
- **Descrizione:** first paragraph: "Memo Everything è il tuo partner di scena. Aggiungi un copione, scegli il tuo ruolo e prova: l'app legge ad alta voce le battute degli altri e aspetta le tue."

For Spanish, German, French, Portuguese and Italian, the full description is the English one translated with the same sections; ask Claude for the full text of any language when you add it.

## 9. Before you press "Add for Review"

- [x] The Worker on `main` has `ENFORCE_PURCHASES = "true"`, `MONTHLY_SCRIPTS = "2"` and the App Store purchase key (`APPSTORE_KEY_ID`, `APPSTORE_ISSUER_ID`, `APPSTORE_PRIVATE_KEY` GitHub secrets). Make the key in App Store Connect → **Users and Access → Integrations → In-App Purchase** → *Generate In-App Purchase Key*; its Key ID goes in `APPSTORE_KEY_ID` and the downloaded `.p8` file's text in `APPSTORE_PRIVATE_KEY`, then run the *Studio voice worker* workflow. Without them the Worker answers `store_unavailable` and a Premium buyer cannot open studio voices — the reviewer would see that.
- [ ] `SUPPORT_EMAIL` in `worker/wrangler.toml` is set, and the privacy/terms/support pages open.
- [ ] Firebase: Apple sign-in enabled; `GOOGLE_SERVICE_INFO_PLIST` secret added.
- [ ] A TestFlight build tested on a real iPhone: rehearsal, studio voices, a sandbox purchase, restore, sign in with Apple, delete account.
- [ ] Subscriptions and the extra script added to the version; screenshots, texts, privacy answers and age rating done.
