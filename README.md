# Sahfee Android Share Extension

Verify or protect any photo directly from your native Android **Camera**, **Google Photos**, **Samsung Gallery**, **WhatsApp**, **Facebook Marketplace**, or **Chrome** using the standard Android Share Sheet.

No custom camera app required. Zero visible watermarks or badges stamped onto your photos.

---

## How It Works

When installed, Sahfee registers two native Android Share Sheet targets:

1. **Check with Sahfee** (for buyers & investigators)
   - Screenshot or save any listing photo in WhatsApp, Facebook Marketplace, Jiji, or Chrome.
   - Tap **Share → Check with Sahfee**.
   - Sahfee checks any invisible `SAHFEE:v1:` Ed25519 receipt **offline** first, then computes the 64-bit DCT perceptual fingerprint (`pHash`) on-device and queries Sahfee Server to catch stolen photos, screenshots, seller mismatches, items **In Transit**, or **Reported Stolen** alerts.

2. **Protect with Sahfee** (for sellers & photographers)
   - Shoot photos normally with your phone's native Camera (or import photos from a DSLR/mirrorless camera to your Gallery).
   - Tap **Share → Protect with Sahfee**.
   - Sahfee seals an invisible Ed25519 proof inside the JPEG header (`COM` segment), registers its 64-bit visual fingerprint, saves your private `ownerSecret` in Android's hardware-backed `EncryptedSharedPreferences`, and lets you **Share Clean Protected Photo** onward to any marketplace or save it to `Pictures/Sahfee`.

3. **Proof Vault & Courier Delivery Handover** (companion app)
   - Open the **Sahfee** app to see your protected photos.
   - Tap **Courier Handover** to lock an item to `in_transit`, generate a private 6-digit buyer delivery PIN, and share it privately with the buyer (or cancel and unlock at any time).
   - Tap **Stolen** to flag a missing item across the registry instantly.

---

## Architecture

- **`app/src/main/java/tech/sahfee/android/crypto/`**
  - `PerceptualHash.kt` — Exact 64-bit DCT perceptual hash matching Sahfee Server (`32x32` BT.601 grayscale → `8x8` DCT → AC median).
  - `JpegProofExtractor.kt` — Extracts invisible `SAHFEE:v1:` JPEG `COM` (`0xFF 0xFE`) segments and produces alphabetical canonical JSON manifests.
  - `Ed25519Verifier.kt` — Offline Ed25519 signature verification via BouncyCastle (works on Android 8.0 / API 26+ with zero network calls).
- **`app/src/main/java/tech/sahfee/android/data/`**
  - `SahfeeApiClient.kt` — OkHttp client for Sahfee REST API v1 (`/.well-known/sahfee-keys.json`, `/api/v1/proofs`, `/api/v1/verify`, `/api/v1/proofs/{id}/transfer`, `DELETE /api/v1/claims/{token}`, `PATCH /api/v1/proofs/{id}`).
  - `ProofVaultStore.kt` — AES256-GCM encrypted on-device storage for `ownerSecret`s, seller handle, server URL, and cached public JWKS.
  - `ImageHelper.kt` — EXIF-aware image loader, clean MediaStore saver (`Pictures/Sahfee`), and `FileProvider` exporter.
- **`app/src/main/java/tech/sahfee/android/ui/`**
  - `ShareSheetActivity.kt` — Translucent Compose bottom sheet sliding over any app on `ACTION_SEND` / `ACTION_SEND_MULTIPLE`.
  - `MainActivity.kt` — Proof vault, Courier Handover (`in_transit` + 6-digit buyer PIN), Reported Stolen toggle, and Settings dialog.

---

## Build & Run

### Option 1: Android Studio (Recommended)

1. Open the `sahfee-android` folder in **Android Studio** (Meerkat or newer with JDK 17 & Android SDK 36).
2. Let Gradle sync.
3. Click **Run** to install on an Android Emulator or physical Android device (API 26+).

### Option 2: GitHub Actions (Zero Local Android SDK Needed)

Push this repository to GitHub — the included [android-ci.yml](.github/workflows/android-ci.yml) workflow automatically runs `./gradlew testDebugUnitTest assembleDebug bundleRelease` and uploads both `app-debug.apk` and `app-release.aab` as downloadable build artifacts.

### Versioning & Google Play Release Builds

Version metadata is controlled from a single source of truth in [version.properties](version.properties):

```properties
VERSION_MAJOR=0
VERSION_MINOR=1
VERSION_PATCH=0
VERSION_BUILD=0
```

- `versionName` = `MAJOR.MINOR.PATCH` (`0.x.y` for Internal/Closed Testing; `1.0.0` for Public Play Store launch).
- `versionCode` = `MAJOR * 1_000_000 + MINOR * 10_000 + PATCH * 100 + BUILD` (strictly increasing across all Google Play tracks; increment `VERSION_BUILD` if re-uploading a rejected build and reset to `0` on the next SemVer bump).
- To sign a Play Store `.aab` locally, copy [keystore.properties.example](keystore.properties.example) to `keystore.properties` (gitignored) — or set `SAHFEE_KEYSTORE_PATH`, `SAHFEE_KEYSTORE_PASSWORD`, `SAHFEE_KEY_ALIAS`, and `SAHFEE_KEY_PASSWORD` in CI — then run:

```bash
./gradlew testDebugUnitTest bundleRelease
```

The signed bundle is written to `app/build/outputs/bundle/release/app-release.aab`.

### Testing Against a Local Sahfee Server

1. Start the open-source `sahfee` server locally (`npm run dev` on port `3000`).
2. Open the **Sahfee** app on Android, tap the **Settings** gear icon, and set **Sahfee Server URL** to:
   - **Android Emulator:** `http://10.0.2.2:3000`
   - **Physical Phone (same Wi-Fi):** `http://<your-computer-lan-ip>:3000`
3. Open **Gallery** or **Camera**, pick any photo, and tap **Share → Protect with Sahfee** or **Check with Sahfee**.

---

## License

MIT — see [LICENSE](LICENSE).
