# Google Sheets OAuth Setup Guide (BundtScanner)

Because **BundtScanner** writes directly to your Google Sheet using your Google account (via Google Identity `AuthorizationClient` and the Google Sheets API v4), you need a one-time free setup in Google Cloud Console (~3 minutes).

---

## Step 1: Get your Android Debug SHA-1 Fingerprint

Run this command in Android Studio's Terminal (or PowerShell in the project root):

```powershell
.\gradlew.bat :app:signingReport
```

Under `Variant: debug`, copy the **SHA1** fingerprint (looks like `AB:CD:12:34:...`).

---

## Step 2: Enable the Google Sheets API

1. Go to [Google Cloud Console](https://console.cloud.google.com/).
2. Create a new project (e.g., `BundtScanner`) or select an existing one.
3. Open **APIs & Services -> Library**.
4. Search for **Google Sheets API** and click **Enable**.

---

## Step 3: Configure the OAuth Consent Screen

1. Go to **Google Auth Platform -> Branding / Audience** (or **APIs & Services -> OAuth consent screen**).
2. Choose **External** user type and fill in an app name (e.g. `BundtScanner`) and your email address.
3. Under **Audience -> Test users**, click **Add users** and add the **exact Gmail / Google account** you use on your phone and for your Google Sheet.
   - Keeping the app in **Testing** mode is completely free and never requires Google verification for personal use.

---

## Step 4: Create an Android OAuth 2.0 Client ID

1. Go to **Google Auth Platform -> Clients** (or **APIs & Services -> Credentials -> Create Credentials -> OAuth client ID**).
2. Application type: **Android**.
3. **Package name**: `com.example.myapplication`
   *(If you later change `applicationId` in `app/build.gradle.kts`, update it here too.)*
4. **SHA-1 certificate fingerprint**: paste the SHA-1 from Step 1.
5. Click **Create**.
   - Note: You do **not** need to paste any Client Secret into the Android app—Google Play Services verifies your app automatically using its package name + SHA-1 signature.

---

## Step 5: Link Your Master Google Sheet in the App

1. Open your master Google Sheet in a browser and copy its URL (e.g. `https://docs.google.com/spreadsheets/d/1AbC.../edit`).
2. In **BundtScanner**, open the **Google Sheets** tab and paste the link into **Google Sheet URL or Spreadsheet ID**.
3. Scan your weekly bundle labels (`1 af 3`, `2 af 3`, `3 af 3`), review/adjust columns or notes if needed, and tap **Export to Google Sheets**.
4. On the first export, approve access to Google Sheets in the Google Sign-In prompt. A brand-new formatted tab (e.g., `Rute 86 - Uge 51`) will be added automatically to your spreadsheet!
