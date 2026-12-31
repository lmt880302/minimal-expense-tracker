# Minimal

A simple, fast, private Android expense tracker.

Open the app, enter an amount, choose a category, save.

- Expense only. No income, accounts, payment methods, or transfers.
- No login. No cloud sync. All data stays on your phone (Room database).
- Monthly and yearly overview, history, and statistics.
- Full CSV export (all records, monthly, or yearly) and CSV import with preview.
- Optional Google Drive backup, only if you connect it.
- Light / Dark / System appearance. English UI. Black, white, gray.

## Screenshots

<!-- Add screenshots here after first run. -->

## Install the APK

1. Download `app-debug.apk` from the GitHub Release (tag builds) or from the
   latest GitHub Actions run artifact `minimal-debug-apk`.
2. Copy it to your Android phone and open it.
3. Allow "Install unknown apps" for your file manager/browser if Android asks.
4. Install and open **Minimal**.

This is a debug-signed APK for personal use. It is not on Google Play.

## Build

Requirements: JDK 17, Android SDK platform 35, build-tools 35.

```bash
./gradlew testDebugUnitTest   # unit tests
./gradlew assembleDebug       # APK at app/build/outputs/apk/debug/app-debug.apk
```

Or open the project in Android Studio and press Run.

CI: every push/PR runs unit tests and builds the debug APK as a workflow
artifact. Pushing a tag like `v1.0.0` also publishes the APK to GitHub Releases.

## Features

- **Overview** — Monthly/Yearly total, record count, today, daily/monthly
  average, highest month, category summary, recent records, 1–12 month view
  including zero months.
- **History** — grouped by day (monthly) or expandable months (yearly),
  search notes, filter by category, month, and year.
- **Statistics** — donut chart, category bars with percentages, 12-month bar
  chart, tap a month to see its detail.
- **Date range query** — History and Statistics have a Range mode next to
  Monthly/Yearly. Pick start and end dates, or use quick presets (Last 7
  days, Last 30 days, This month, This year, All time). Shows the range
  total, record count, daily average, category summary with percentages, and
  the matching records grouped by day, with search and category filter. The
  last selected range is remembered. Range results export to CSV as
  `Expenses_YYYY-MM-DD_YYYY-MM-DD.csv` from History or Settings.
- **Categories** — Bills, Clothing, Entertainment, Family, Food, Healthcare,
  Miscellaneous, Personal Care, Transportation, Travel. Custom categories can
  be added and renamed; a category with records cannot be deleted.
- **Settings** — currency (TWD default, USD, JPY, KRW, EUR, HKD), appearance,
  Decimals follow the currency: TWD, JPY and KRW are whole numbers only
  (integer input, no decimals shown or exported, rounded half-up), while
  USD, EUR and HKD keep two decimals. Amounts are stored precisely, so
  switching currency only changes display and input, never the data.
  CSV export and import, record count, Google Drive backup, about.

## CSV export

Settings → Export CSV → All Records / Monthly / Yearly / Date Range.

- Header: `Date,Amount,Category,Note`
- UTF-8 with BOM (Excel-friendly), RFC 4180 quoting, `YYYY-MM-DD` dates,
  sorted oldest to newest, complete records (not just what is on screen).
- Saved through Android's Storage Access Framework, then offered via the
  native share sheet. File names: `Expenses_All_Records.csv`,
  `Expenses_2026-12.csv`, `Expenses_2026.csv`,
  `Expenses_2026-12-01_2026-12-31.csv` (date range).

## CSV import

Settings → Import CSV → choose a file. A preview shows valid and invalid
rows, the total amount and date range before anything is imported.

- Same format as export: `Date,Amount,Category,Note`, for example:

  ```csv
  Date,Amount,Category,Note
  2026-12-01,120,Food,Lunch
  2026-12-02,850,Transportation,Taxi
  ```

- A file exported by Minimal imports back as it is. The header is optional;
  when present, columns may be in any order. UTF-8 with or without BOM,
  RFC 4180 quoting (commas, quotes and newlines inside fields), `YYYY-MM-DD`
  or `YYYY/MM/DD` dates, and amounts with thousands separators or currency
  symbols are accepted.
- Invalid rows (bad date, bad amount, missing category) are listed in the
  preview and ignored. Unknown categories are created automatically;
  existing categories are matched case-insensitively.
- **Skip duplicates** is on by default: rows with the same date, amount,
  category and note as an existing record (or an earlier row in the file)
  are skipped. After importing, the app reports imported, skipped and
  invalid counts.

## Google Drive backup (optional)

Settings → Google Drive → Connect Google Account → Upload Backup / Restore.

- Uploads `minimal-backup.json` (full backup: expenses, categories, settings)
  and `Expenses_All_Records.csv` to a **Minimal** folder in your Drive.
- Restore downloads the JSON and lets you **Merge** (keep current records,
  add missing ones) or **Replace** (delete current expenses first).
- Least-privilege `drive.file` scope: the app can only access files it created.
- Fully optional. The app works 100% offline without connecting, and no data
  leaves the device until you tap Upload.

### One-time Google Cloud setup (required for Drive backup)

Google requires every Android app using Drive to have its own OAuth client.
This takes about 5 minutes and is free:

1. Go to [Google Cloud Console](https://console.cloud.google.com/) and create
   a project (for example `Minimal`).
2. **APIs & Services → Library** → enable **Google Drive API**.
3. **APIs & Services → OAuth consent screen** → External → fill in app name
   `Minimal` and your email → add scope
   `https://www.googleapis.com/auth/drive.file` → add yourself as a test user.
4. **APIs & Services → Credentials → Create Credentials → OAuth client ID**
   → Application type **Android** →
   - Package name: `com.lo.minimal`
   - SHA-1 certificate fingerprint:
     `A1:C6:02:19:F1:25:0F:8F:1F:FC:A7:10:A7:0B:3E:B3:72:12:52:3C`
5. Wait a few minutes, then use Connect in the app.

About the SHA-1: this repo commits a fixed **debug** keystore
(`debug.keystore`) so local builds and GitHub Actions produce APKs with the
same SHA-1 above. That is convenient for personal use, but a committed debug
key must never be used for a public/release build. If you ever build with a
different key, get its SHA-1 with:

```bash
./gradlew signingReport
# or
keytool -list -v -keystore your.keystore -alias your_alias
```

and add another Android OAuth client with that SHA-1.

Note: Drive upload can only be tested end-to-end after this OAuth setup,
because Google must recognize the app's package name and signing key.

## Privacy

- Expenses are stored only in the on-device Room database.
- No analytics, no ads, no account.
- Network is used only for the optional Google Drive backup you start.

## Architecture

Kotlin, Jetpack Compose, Material 3, Room, MVVM, Coroutines/Flow,
Navigation Compose. Amounts are stored as minor units (cents) to avoid
floating-point errors; dates as epoch days. Pure aggregation/CSV/backup logic
lives in `domain/` and is covered by JVM unit tests.

```
app/src/main/java/com/lo/minimal/
  MainActivity.kt        navigation + bottom bar + FAB
  data/                  Room entities, DAOs, repository, settings
  domain/                money, aggregation, CSV, backup JSON (pure, tested)
  drive/                 Google Drive authorization + REST backup
  ui/                    Overview, History, Statistics, editor, Settings
  viewmodel/             MainViewModel (StateFlow)
  util/                  CSV save/share helpers
```

Versions: Kotlin 2.0.21, AGP 8.7.3, Compose BOM 2024.12.01, Room 2.6.1,
Navigation Compose 2.8.5, minSdk 26, targetSdk 35.
