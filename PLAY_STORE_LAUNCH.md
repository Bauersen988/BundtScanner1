# Google Play Launch Guide — BundtScanner (`v1.1.0` / `versionCode 3`)

Your app is configured for Google Play official release with permanent Application ID **`com.bauersen.bundtscanner`**, version **`1.1.0` (`versionCode = 3`)**, clean full-bleed launcher icons + Android 13+ themed monochrome icon, native debug symbol packaging (`debugSymbolLevel = "FULL"`), and **100% offline processing** (zero internet permission, zero OAuth/login friction, 🟢 Play Policy Compliant).

---

## Step 1: Generate Your Signed Release App Bundle (`.aab`)

Google Play requires a **signed Android App Bundle (`.aab`)** signed with your private upload key. Keep your keystore file and passwords backed up safely (Google Play App Signing will manage the final distribution key, while your upload key is used for future updates).

### Option A — Directly in Android Studio (Easiest)
1. Click **Build → Generate Signed App Bundle / APK...**
2. Select **Android App Bundle** → **Next**.
3. Click **Create new...** to create your upload keystore (e.g. `C:\Users\Bauer\bundtscanner-upload.jks`, key alias `upload`, validity `25`+ years).
   - **Important:** Store the `.jks` file outside the project (or note that `*.jks` and `keystore.properties` are already gitignored so they are never pushed to GitHub).
4. Choose build variant **`release`** and click **Create**.
5. Android Studio outputs the signed bundle at `app/release/app-release.aab`.

### Option B — Command Line (Repeatable Builds)
1. Copy `keystore.properties.example` to `keystore.properties` (gitignored) and fill in your keystore path, alias, and passwords.
2. Run:
   ```powershell
   .\gradlew.bat :app:bundleRelease
   ```
3. Upload `app/build/outputs/bundle/release/app-release.aab` to Play Console.

---

## Step 2: Publish Your Privacy Policy URL (Required by Google Play)

A ready-to-host Danish + English privacy policy is already included at `docs/privacy-policy.html`.

**Host it free in 30 seconds with GitHub Pages:**
1. Commit and push `docs/privacy-policy.html` to your GitHub repository (`BundtScanner1`).
2. On GitHub, open **Settings → Pages**.
3. Under **Build and deployment → Source**, choose **Deploy from a branch**, select your default branch (`master` or `main`) and folder **`/docs`**, then click **Save**.
4. Your live Privacy Policy URL will be:
   `https://bauersen988.github.io/BundtScanner1/privacy-policy.html`
   *(Note: if your repo is Private on a free GitHub plan, you can host that single HTML file on a tiny public repo or Google Sites instead.)*

---

## Step 3: Fill Out Google Play Console Declarations

Create a new app in [Google Play Console](https://play.google.com/console/) named **BundtScanner** (Default language: **Danish — `da-DK`**), then complete **App content**:

| Play Console Section | Recommended Answer for BundtScanner v1.1.0 |
| :--- | :--- |
| **Privacy Policy** | Paste your hosted `privacy-policy.html` URL |
| **App Access** | **All functionality is available without special access** *(no login required)* |
| **Ads** | **No**, my app does not contain ads |
| **Content Rating** | Category: **Utility / Productivity** → No violence, no social/UGC, no location sharing → receives **PEGI 3 / Everyone** |
| **Target Audience** | Select **18 and over** (or **13–15, 16–17, 18+**) — avoid under-13 to skip Families Policy review |
| **Data Safety** | *"Does your app collect or share any of the required user data types?"* → **No** *(100% offline on-device ML Kit OCR, no internet permission, no analytics, no data transmission)* |
| **Government Apps** | **No** |
| **Financial Features** | **My app doesn't provide any financial features** |
| **Health Apps** | **My app does not have any health features** |

---

## Step 4: Store Listing Copy & Assets

### Ready-to-Use Danish Release Notes (*Produktbemærkning*, under 500 chars)
```text
BundtScanner v1.1.0 — officiel udgivelse:
• Guidet bundt-for-bundt scanning med fokuseret kameraramme
• Indtast rute, postnummer, antal bundter og ugens aviser
• Hurtig verifikation med redigering og indsættelse af adresser mellem stop
• Kopiér semikolon-separeret CSV direkte til udklipsholderen (100% offline)
• Opdateret appikon og stabilitetsforbedringer
```

### Ready-to-Use Danish Store Listing
- **App-navn**: `BundtScanner`
- **Kort beskrivelse** *(max 80 chars)*:
  `Scan bundtoverliggere med kamera og eksportér adresser som CSV i præcis orden.`
- **Fuld beskrivelse**:
  ```
  BundtScanner gør det hurtigt og nemt for avis- og reklameomdelere at digitalisere adresser fra bundtoverliggere — 100% offline på din telefon.

  Funktioner:
  • Guidet bundt-for-bundt scanning: Indtast rutenummer, postnummer, antal bundter og ugens aviser før scanning.
  • Fokuseret kameraramme: Beskærer automatisk til adresseblokken for høj OCR-præcision uden støj fra logoer og stregkoder.
  • Flere fotos pr. bundt: Tag nemt flere billeder for lange lister og tilføj løbende adresserne i rækkefølge.
  • Hurtig verifikation: Gennemse, ret eller indsæt manglende adresser mellem eksisterende stop før du går videre til næste bundt.
  • Variable ugekolonner: Tilpas leveringskolonnerne uge for uge (aviser og reklamesæt).
  • Klar til Multistop Navigation: Kopiér hele leveringslisten som semikolon-separeret CSV direkte til udklipsholderen eller del som CSV-fil.

  Privatliv:
  Al billedgenkendelse sker lokalt på enheden uden internetforbindelse. Ingen data indsamles eller deles.
  ```

### Required Graphic Assets (Ready in `play-store-assets/`)
- **App Icon (512×512 PNG)**: `play-store-assets/app-icon-512x512.png`
- **Feature Graphic (1024×500 PNG)**: `play-store-assets/feature-graphic-1024x500.png`
- **Phone Screenshots (1080×1920 PNG, GDPR-safe)**:
  - `play-store-assets/screenshot-1-adresser.png`
  - `play-store-assets/screenshot-2-eksport-csv.png`

---

## Step 5: Upload to Internal Testing / Closed Testing

1. **Fastest way to test with colleagues right now (Internal Testing — available within minutes, no review wait):**
   - Go to **Test and release → Testing → Internal testing → Create new release**.
   - Upload your signed `app-release.aab`.
   - Under **Testers**, create an email list with your Google account and your colleagues' Gmail addresses, copy the **opt-in link**, and send it to them!
2. **Closed Testing (required if you later want to publish publicly on a personal developer account):**
   - Go to **Test and release → Testing → Closed testing → Manage track → Create new release** (you can promote the exact same bundle from Internal Testing with one click!).
   - Add your testers and submit for Google Play review.

---

## Updating Future Versions
For every future release uploaded to Google Play, increment `versionCode` (e.g. `1` → `2`) and update `versionName` (e.g. `"1.0.0"` → `"1.0.1"`) in `app/build.gradle.kts`.
