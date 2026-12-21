# Security Summary

**Reviewed Files**: 26
**Issues Resolved**: 13

### Issues Resolved
| Area | File | Line | What Was Happening | Impact | Status | How It Was Fixed |
|---|---|---|---|---|---|---|
| Hardcoded Dummy Keys & Secrets Hygiene | `app/src/main/java/com/example/utils/FirebaseInitHelper.kt` & `.env.example` | 26 | Fallback dummy Firebase API keys (`AIzaSy...`) and an unused `GEMINI_API_KEY` entry existed in source and environment templates. | Medium | Fixed | Removed all hardcoded fallback credentials, cleaned `.env.example`, and switched to synchronized `BuildConfig` / `google-services.json` resource initialization. |
| Plaintext App PIN & Fallback Bypass | `app/src/main/java/com/example/utils/SecurityUtils.kt` | 246 | The 4-digit security PIN was stored in plaintext `SharedPreferences`, could be disabled without verifying the current PIN, and defaulted to `"0000"`. | High | Fixed | Migrated and wiped legacy plaintext PINs, enforced PBKDF2-HMAC-SHA256 (100,000 iterations + 16-byte random salt + constant-time comparison) wrapped in Android Keystore AES-256-GCM encryption, required current-PIN confirmation to disable App Lock, and removed `"0000"` fallback. |
| Extended Lockout After Reboot & Misleading Counter | `app/src/main/java/com/example/utils/SecurityUtils.kt` & `app/src/main/java/com/example/ui/screens/PinLockScreen.kt` | 339 | `SystemClock.elapsedRealtime()` resets on reboot, which could leave an exaggerated remaining lockout duration, and the wrapped modulo counter misreported remaining attempts after reaching the threshold. | Low | Fixed | Clamped remaining lockout time to `MAX_LOCKOUT_MS` (480 seconds) and updated `PinLockScreen` to warn that the next wrong attempt locks the app once `failedAttempts >= limit`. |
| Repository Secret Hygiene | `.gitignore` | 18 | `debug.keystore.base64`, `*.jks`, `*.keystore`, `*.p12`, `*.pem`, and release APK/AAB outputs were not ignored. | Medium | Fixed | Added signing bundle, key, certificate, and release artifact exclusion patterns to `.gitignore`. |
| Shared Local Storage Across Accounts | `app/src/main/java/com/example/data/local/AppDatabase.kt` & `app/src/main/java/com/example/ui/viewmodel/CscViewModel.kt` | 50 | All users and Guest sessions shared a single Room database, preferences file, and receipt directory on the device. | High | Fixed | Scoped Room databases (`csc_manager_db_<scope>`), preferences, receipts, and Compose UI state (`key(activeScopeKey)`) per signed-in UID hash vs. Guest mode. |
| Cloud Database Access Rules & Target | `firestore.rules`, `firebase.json` & `CloudSyncManager.kt` | 1 | App previously used an AI Studio-provisioned Enterprise database (`ai-studio-android-smartcas-...`), and `(default)` database rules could not be read remotely from the build container. | High | Needs Follow-Up | Switched `CloudSyncManager` and `firebase.json` exclusively to the Standard `(default)` database, removed `firebase_applet_config.xml`, verified `firestore.rules` locally in the Firestore Emulator (4/4 expanded tests passing), and left `(default)` deployment for Firebase Console / Firebase CLI verification. |
| Unbounded Cloud Backup Payload & Legacy Auth | `app/src/main/java/com/example/utils/AuthHelper.kt` & `app/src/main/java/com/example/data/repository/CloudSyncManager.kt` | 64 | Used deprecated Google Sign-In APIs and had unvalidated cloud payload sizes without `serverTimestamp()` validation. | Medium | Fixed | Migrated to Jetpack Credential Manager with cryptographic `SecureRandom` nonces, `NonCancellable` credential clearing on sign-out, and a 900 KB UTF-8 payload guard. |
| Device Backup & Cleartext Transport Exposure | `app/src/main/AndroidManifest.xml` & `app/src/main/res/xml/network_security_config.xml` | 12 | App allowed full Android Auto Backup (`allowBackup="true"`) and relied on default platform cleartext behavior. | Medium | Fixed | Set `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, added strict backup/extraction exclusions, and pinned HTTPS-only transport in `network_security_config.xml`. |
| Missing Screen-Capture Guard While Locked | `app/src/main/java/com/example/MainActivity.kt` | 70 | Financial balances could appear in Android recent-apps thumbnails or screenshots even when App Lock was enabled. | Medium | Fixed | Dynamically applies `WindowManager.LayoutParams.FLAG_SECURE` whenever App Lock is enabled or the app is locked. |
| Brittle JSON Backup Parsing & Path Handling | `app/src/main/java/com/example/data/repository/CscRepository.kt` | 178 | Backups used manual string splitting without size caps or attachment byte validation, risking crashes, OOM, or unsafe writes. | Medium | Fixed | Replaced with `org.json` parsing (v4 format preserving sub-ledgers, entry types, monthly budget, and display name), enforced a 10 MB stream cap on restore, validated Base64 receipt magic bytes (JPEG/PNG/WEBP) <= 5 MB, and confined output to per-user directories. |
| Spreadsheet Formula Injection & Filename Traversal | `app/src/main/java/com/example/utils/CSVExporter.kt` & `app/src/main/java/com/example/utils/PdfExporter.kt` | 22 | Exported labels and ledger fields were written into filenames and CSV cells without neutralizing formula prefixes or path separators. | Medium | Fixed | Sanitized export filenames, verified canonical `cacheDir` confinement, and neutralized CSV formula characters (`=`, `+`, `-`, `@`, `\t`, `\r`). |
| Unvalidated Receipt File Picker & Public Export | `app/src/main/java/com/example/ui/screens/CashBookScreen.kt` | 2124 | Receipt import/export did not enforce image magic bytes, file size caps, or canonical internal-storage confinement. | Low | Fixed | Switched to Android zero-permission Photo Picker (`PickVisualMedia`), enforced JPEG/PNG/WEBP + 5 MB limits, and verified canonical paths before reading/exporting. |
| Release Binary Obfuscation & Unused Libraries | `app/build.gradle.kts` & `app/proguard-rules.pro` | 43 | Release builds shipped unobfuscated (`isMinifyEnabled = false`) with unused network/AI dependencies included. | Low | Fixed | Enabled R8 minification & resource shrinking with Room/Firebase `@Keep` rules, stripped debug logs in release, updated OkHttp, and commented out unused dependencies. |

### Safeguards Verified
| Area | File | How It's Protected |
|---|---|---|
| Cloud Database Isolation | `firestore.rules` | Restricts `/csc_users/{userId}` reads, creates, updates, and deletes on `(default)` to the matching authenticated UID with verified email parity, strict key allowlists, 900,000-character max backup size, `allow list: if false`, and `updatedAt <= request.time`. Verified via `firestore.test.js` (4/4 tests passing against `(default)` in emulator). |
| App Lock & Cryptographic Storage | `app/src/main/java/com/example/utils/SecurityUtils.kt` | Hashes PINs with 100,000-round PBKDF2-HMAC-SHA256 and random salts, encrypts stored security metadata with Android Keystore AES-256-GCM, and enforces clamped monotonic + wall-clock exponential backoff (30s–480s) on failed attempts. |
| Google Sign-In & Session Isolation | `app/src/main/java/com/example/utils/AuthHelper.kt` & `app/src/main/java/com/example/data/local/AppDatabase.kt` | Authenticates via Jetpack Credential Manager (`GetSignInWithGoogleOption`), isolates Room DBs/prefs/receipts per user scope, and resets UI state when switching accounts. |
| Export & Import Hardening | `app/src/main/java/com/example/utils/CSVExporter.kt` & `app/src/main/java/com/example/data/repository/CscRepository.kt` | Neutralizes CSV spreadsheet formulas, caps local backup restores at 10 MB, and validates receipt images against magic-byte headers before writing to scoped internal directories. |

## PoC Verification

### Unauthenticated & Cross-User Cloud Backup Access
#### Summary
| Field | Value |
|---|---|
| Issue Type | Cross-User & Unauthenticated Cloud Access |
| Impact | High |
| Affected File | `firestore.rules:47` |
| Test Scenario | Authenticated `alice_uid_123` attempts `.get()`, `.set()`, `.delete()` on `/csc_users/bob_uid_456`, collection `.get()` scraping, or ghost-field / oversized `900001`-byte writes. |

#### How It Was Fixed
Added a default-deny catch-all at `/databases/{database}/documents` and enforced UID ownership, verified token email parity, exact allowlisted keys, and payload bounds inside `isValidCscUserBackup(incoming())`.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Cross-user or malformed request hits `/csc_users/{userId}` | Enters Firestore rules evaluation |
| 2 | Checked against `isSignedIn() && isValidId(userId) && request.auth.uid == userId && isValidCscUserBackup(incoming())` at `firestore.rules:35-65` | Ownership, email verification, key allowlist, or 900,000-byte size check fails |
| 3 | Evaluated in local Firestore Emulator (`firestore.test.js`, 4/4 tests passing) | **Handled Safely (`PERMISSION_DENIED`)** |

#### Conclusion
**Fix Verified** - Only the authenticated owner with a verified email matching their token can read or write their own schema-valid backup document, and collection listing is blocked.

### Plaintext PIN Bypass & Brute-Force Tampering
#### Summary
| Field | Value |
|---|---|
| Issue Type | Weak PIN Storage & Missing Verification on Disable |
| Impact | High |
| Affected File | `app/src/main/java/com/example/utils/SecurityUtils.kt:145` |
| Test Scenario | Caller checks stored preferences for plaintext PIN, attempts to disable PIN Lock without knowing the PIN, or advances wall-clock time to bypass attempt lockout. |

#### How It Was Fixed
PINs are salted and hashed with PBKDF2-HMAC-SHA256 inside Android Keystore AES-GCM encrypted preferences, disabling PIN Lock requires verifying the current PIN first, and lockouts track both `SystemClock.elapsedRealtime()` and wall-clock time.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | User toggles App Lock off in `ReportsToolsScreen.kt:854` or submits a PIN guess at `PinLockScreen.kt:193` | Prompts for current PIN or verifies guess |
| 2 | `SecurityUtils.verifyAppPin` (`SecurityUtils.kt:311`) decrypts Keystore salt/hash, runs 100k PBKDF2, and compares via `MessageDigest.isEqual` | Fails without leaking timing or plaintext; increments progressive backoff (`30s`–`480s`) |
| 3 | Final result | **Handled Safely** |

#### Conclusion
**Fix Verified** - No plaintext PIN or `"0000"` default exists on disk, and lockouts resist clock manipulation and unauthorized disabling.

### Spreadsheet Formula Injection & Path Traversal in Exports
#### Summary
| Field | Value |
|---|---|
| Issue Type | CSV Formula Injection & Unsafe Export File Names |
| Impact | Medium |
| Affected File | `app/src/main/java/com/example/utils/CSVExporter.kt:22` |
| Test Scenario | Export label `../../evil` and ledger note `=CMD('calc')` exported via `CSVExporter.exportExpensesToCSV`. |

#### How It Was Fixed
Export labels are stripped to safe characters and canonically checked inside `context.cacheDir`, while CSV cells beginning with `=`, `+`, `-`, `@`, `\t`, or `\r` are prefixed with `'` before CSV quoting.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Export called with traversal label and formula note at `CSVExporter.kt:15` | Enters export pipeline |
| 2 | `SecurityUtils.sanitizeFileName` + `resolveSafeChildFile` (`SecurityUtils.kt:48-69`) and `sanitizeCsvCell` (`SecurityUtils.kt:107-126`) process inputs | Traversal strips to `evil` inside `cacheDir`; formula becomes `'=CMD('calc')` |
| 3 | Final result | **Handled Safely** |

#### Conclusion
**Fix Verified** - Exported files stay strictly inside the app cache directory and spreadsheet formulas cannot execute when opened.
