# Smart CashBook

An offline-first Android cashbook and service-center ledger built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room**, and optional **Firebase Authentication + Cloud Firestore** backup sync.

> **Transparency Note:** This application was created through AI-assisted development using Google AI Studio and refined through manual review and automated testing. It is a portfolio project — not published on Google Play and not audited by a third-party security firm.

---

## Features

- **CashBook & Daily Entries:** Track income and expenses with payment modes, notes, dates/times, and optional receipt attachments via Android's zero-permission Photo Picker (`PickVisualMedia`).
- **Sub-Ledgers & Monthly Budget:** Organize daily entries under custom sub-ledgers and track spending against a configurable monthly budget.
- **Service Templates & Customer Ledger:** Save reusable service fee/cost templates, record customer transactions, and view customer summaries.
- **Analytics & Cash Counter:** Visual breakdowns for income, expenses, and profits plus a built-in Indian currency denomination cash counter.
- **PDF & CSV Exports:** Generate formatted PDF and formula-safe CSV reports inside scoped app cache and share them via `FileProvider`.
- **Guest Mode & Cloud Sync:** Use the app fully offline in Guest mode, or sign in with Google (via Jetpack Credential Manager) for per-user Cloud Firestore backup/restore using the v4 JSON backup format (preserving sub-ledgers, entry types, monthly budget, display name, transactions, and templates).
- **App Lock PIN:** Optional 4-digit PIN lock hashed with PBKDF2-HMAC-SHA256, wrapped with Android Keystore AES-256-GCM, protected by progressive lockout backoff, and guarded by `FLAG_SECURE` when enabled.

## Screenshots

_Add screenshots captured from a physical device or emulator before publishing:_

| Splash / Welcome | CashBook | Analytics | Reports & Tools |
|---|---|---|---|
| `docs/screenshots/welcome.png` | `docs/screenshots/cashbook.png` | `docs/screenshots/analytics.png` | `docs/screenshots/tools.png` |

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose, Material Design 3
- **Architecture:** MVVM (`ViewModel`, `StateFlow`, `collectAsStateWithLifecycle`)
- **Local Persistence:** Room (schema version `6`, per-user scoped databases: `csc_manager_db_<scope>`)
- **Cloud Backend (Optional):** Firebase Authentication (Google Sign-In via Jetpack Credential Manager) & Cloud Firestore (`/csc_users/{userId}`)
- **Security:** Android Keystore AES-256-GCM, PBKDF2-HMAC-SHA256 (100,000 iterations), strict `firestore.rules`, CSV formula neutralization, canonical path checks, R8 minification in release builds
- **Testing:** JUnit 4, Robolectric, Roborazzi, `@firebase/rules-unit-testing` with Firestore Emulator

## Project Structure

```text
├── app/
│   ├── build.gradle.kts              # Module build, R8, Secrets plugin, Google Services
│   ├── proguard-rules.pro            # R8 keep rules for Room, models, release log stripping
│   ├── src/main/
│   │   ├── AndroidManifest.xml       # allowBackup=false, usesCleartextTraffic=false, FileProvider
│   │   ├── java/com/example/
│   │   │   ├── CscApplication.kt     # Graceful background Firebase initialization
│   │   │   ├── MainActivity.kt       # Edge-to-edge UI, FLAG_SECURE when locked
│   │   │   ├── data/local/           # Room AppDatabase, DAOs, Entities
│   │   │   ├── data/models/          # Transaction, ServiceTemplate, CustomerSummary
│   │   │   ├── data/repository/      # CscRepository (v4 backup/restore), CloudSyncManager
│   │   │   ├── ui/screens/           # Welcome, Splash, PinLock, CashBook, Customers, Analytics, Templates, Tools
│   │   │   ├── ui/viewmodel/         # CscViewModel (per-account isolation & sync mutexes)
│   │   │   └── utils/                # SecurityUtils, AuthHelper, FirebaseInitHelper, CSVExporter, PdfExporter
│   │   └── res/xml/                  # network_security_config, backup_rules, data_extraction_rules, file_paths
│   └── src/test/                     # CloudBackupRestoreTest, ExampleRobolectricTest, Screenshot test
├── firestore.rules                   # Default-deny, owner-only, schema-validated Firestore rules
├── firestore.test.js                 # Local Firestore Emulator security rules test suite
├── firebase-blueprint.json           # Firestore document schema documentation
├── firebase.json                     # Firebase Emulator & rules target configuration
├── .env.example                      # Safe placeholder config keys for Secrets Gradle Plugin
└── settings.gradle.kts               # Root project name: "Smart CashBook"
```

## Setup & Configuration

### Prerequisites

- Android Studio (with JDK 11+ / Gradle wrapper included)
- Android SDK 36 (`minSdk = 24`, `targetSdk = 36`)
- Optional: Node.js 22+ and Firebase CLI (for running Firestore security rules tests locally)

### Environment Variables (`.env`)

Copy `.env.example` to `.env` if you want to override Firebase options via `BuildConfig` instead of `google-services.json`:

```bash
cp .env.example .env
```

All `.env` values are optional when `app/google-services.json` is configured. Never commit `.env` or real signing credentials.

### Firebase Configuration

1. Create or select a Firebase project and enable **Authentication (Google provider)** and **Cloud Firestore**.
2. Register your Android app with package name **`com.aistudio.cscmanager.dqpxlz`** and add your **debug and release SHA-1 / SHA-256** fingerprints.
3. Download `google-services.json` into `app/google-services.json`.
   - `google-services.json` contains **public Firebase client configuration** (not a service-account private key). Restrict the Firebase Android API key in Google Cloud Console to your package name and SHA-1 fingerprint(s).
4. **Firestore Database Target:** Smart CashBook uses your Firebase project's **Standard `(default)` Firestore database** via `FirebaseFirestore.getInstance()`. Any separate AI Studio-provisioned Enterprise database is intentionally left unused by the app so usage stays isolated from the AI Shared Quota group.
5. **App Check (Recommended):** Enable Firebase App Check with Play Integrity for production deployments to protect your Firestore endpoint from unauthorized clients.

### Deploying Firestore Security Rules

`firebase.json` is configured to target `(default)`. Deploy the rules strictly to the `(default)` database with:

```bash
firebase deploy --only firestore:rules
```

Confirm in **Firebase Console → Firestore Database → (default) → Rules** that the deployed rules match `firestore.rules`.

## Testing

### Android Unit & Robolectric Tests

```bash
./gradlew :app:testDebugUnitTest --tests com.example.CloudBackupRestoreTest --tests com.example.ExampleRobolectricTest
```

### Firestore Security Rules Tests (Emulator)

Requires Firebase CLI and `@firebase/rules-unit-testing`:

```bash
firebase emulators:exec --only firestore --project demo-no-project "node --test firestore.test.js"
```

The test suite verifies:
- Unauthenticated `get`, `list`, `create`, `update`, and `delete` are denied.
- Authenticated owners can `create`, `get`, full-overwrite (`set`), partial `update`, store v4 backup payloads, write up to the exact 900,000-character limit, and `delete` their own document.
- Cross-user `get`, `set`, `update`, `delete`, collection listing, and access to other collections are denied.
- Unexpected fields, spoofed emails, unverified or missing `email_verified` claims, empty/oversized (`>900,000` chars) backups, invalid `lastUpdated` / `updatedAt` types, future timestamps, and malformed/overlong document IDs are rejected.

## Building

### Debug Build

```bash
./gradlew :app:assembleDebug
```

> **Fresh-Clone Debug Build Procedure:** `app/build.gradle.kts` references `${rootDir}/debug.keystore` for `debugConfig` so automated cloud builds share a consistent debug SHA-1 with Google Sign-In. On a fresh clone (where `debug.keystore` is intentionally excluded by `.gitignore`), generate a local throwaway debug keystore without modifying tracked Gradle files:
>
> ```bash
> keytool -genkeypair -v \
>   -keystore debug.keystore \
>   -storepass android -keypass android \
>   -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
>   -dname "CN=Android Debug,O=Android,C=US"
> ```
>
> Never commit `debug.keystore`, `*.jks`, or `*.keystore` files. If you want Google Sign-In to work with your own Firebase project, register this local keystore's SHA-1 and SHA-256 fingerprints in **Firebase Console → Project Settings → Your Apps**.

### Legacy Database Conflict Recovery

During upgrade from legacy single-database storage (`csc_manager_database`) to per-account scoped databases (`csc_manager_db_<scope>`), if **both** the legacy database and the active target database already exist:

- Neither file is overwritten or deleted, and any legacy SQLite sidecars (`-wal`, `-shm`, `-journal`) remain preserved.
- Migration is sealed so subsequent accounts never accidentally inherit legacy data.
- Conflict details are persisted in global preferences and observable via `AppDatabase.getLegacyMigrationConflict(context)` (`legacy_db_migration_conflict`, `legacy_db_migration_conflict_target`, and `legacy_db_migration_conflict_timestamp`).

Safe manual recovery steps:
1. Export a JSON backup from the active account in **Settings → Offline Backup & Recovery** before touching any database files.
2. Back up `databases/csc_manager_database` (plus any `-wal`, `-shm`, `-journal` files) and `databases/csc_manager_db_<scope>` from app storage to a secure offline copy.
3. Inspect the legacy database offline (for example using DB Browser for SQLite) to confirm which user/account owns it.
4. Only after confirming ownership, import the desired records deliberately into that exact account — never assign legacy data automatically to another account or overwrite an existing scoped database.

### Release Build

Release builds require externally supplied signing credentials (never committed to git):

```bash
export KEYSTORE_PATH=/path/to/upload-key.jks
export STORE_PASSWORD=your_store_password
export KEY_PASSWORD=your_key_password
./gradlew :app:bundleRelease
```

## Security & Privacy Notes

- No private keys, service-account JSON files, passwords, or access tokens are stored in source control.
- Local Room databases, preferences, and receipt directories are isolated per signed-in UID hash (or `guest`).
- Device Auto Backup is disabled (`android:allowBackup="false"`), and network traffic is HTTPS-only (`android:usesCleartextTraffic="false"`).
- Firestore backup payloads are limited to 900 KB UTF-8 client-side and 900,000 characters rules-side.
- When `AndroidKeyStore` is unavailable (JVM unit test environments only), `SecurityUtils.putEncryptedString` falls back to plaintext storage inside test prefs; real Android devices use hardware/OS-backed AES-256-GCM encryption.

## Known Limitations & Future Improvements

- **Single-document cloud backup:** Backups are stored as one JSON document per user (`/csc_users/{userId}`), capped at ~900 KB. Very large ledgers with embedded Base64 receipts can exceed this limit; moving receipts to Firebase Storage and splitting entries into subcollections is recommended for long-term scale.
- **Standalone GitHub debug signing:** `debugConfig` in `app/build.gradle.kts` expects a root `debug.keystore` that is intentionally excluded via `.gitignore`.
- **Release build signing guard:** Adding an explicit Gradle configuration error when `KEYSTORE_PATH` is missing on release tasks is recommended for CI/CD pipelines.
- **UI & API modernization:** Migrate remaining deprecated Compose icons (`AutoMirrored`) and `LocalLifecycleOwner` imports as part of routine maintenance.
- **App Check & automated CI:** Add Firebase App Check (Play Integrity) and a GitHub Actions workflow for unit tests, rules tests, and debug APK builds.
- **Receipt encryption at rest:** Encrypt local receipt images on disk with Keystore-derived keys if sharing devices is a concern.

## License

No license has been selected yet. All rights reserved by the repository author until a license file (e.g., MIT or Apache 2.0) is added.
