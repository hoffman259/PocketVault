# PocketVault

A privacy-first, standalone **Android** personal finance app where all financial data lives exclusively on your phone inside an **AES-256 SQLCipher encrypted database**.

## Download on Your Android Phone

1. Open the **[Releases page](https://github.com/hoffman259/PocketVault/releases)** on your Android phone.
2. Tap **`PocketVault.apk`** under **Assets** to download it.
3. Tap the downloaded APK in your notifications or Files app (allow *"Install unknown apps"* for your browser/Files app if prompted).
4. Open **PocketVault**, set your master passphrase, and optionally check **"Load 6 months of sample data"** to explore right away.

## Features

- **100% On-Device Encrypted Storage**: SQLCipher AES-256 local database, passphrase-locked with optional Android Biometric unlock, Android cloud backup disabled, and one-tap encrypted database backup export.
- **Live Bank & Investment Sync (SimpleFIN Bridge)**: Connect US checking, savings, credit card, and brokerage accounts directly from your phone via HTTPS.
- **Document Importer (CSV, Excel `.xlsx`, PDF)**: Load bank/credit card CSVs, Excel exports, and monthly PDF statements on-device with preview and automatic duplicate detection.
- **Offline Rules Engine + Optional LAN Ollama**: Built-in US merchant rules, tap-to-recategorize with *"Always apply to this merchant"*, and optional home-Wi-Fi Ollama integration (disabled by default, restricted to private LAN IPs).
- **Analytics & Alerts**:
  - Spending breakdown by category & merchant (`1M`, `3M`, `1Y`)
  - **Increasing Spend Detector**: Category creep, recurring/subscription price hikes, and unusual charge alerts
  - Net worth history, investment holdings & asset allocation
  - 6-month cash flow & savings rate (excluding internal transfers)
  - Monthly budgets with pacing indicators

## Build Locally

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
