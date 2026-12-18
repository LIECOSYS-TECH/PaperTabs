# Security

## Supported versions

Only the latest published release receives security fixes.

## Privacy & offline design

PaperTabs (`xyz.liecosys.papertabs`) declares no network permissions:

- `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are absent from `AndroidManifest.xml`, so the app itself cannot send data over the network.
- `android:allowBackup="false"`, `android:fullBackupContent="false"`, and `android:usesCleartextTraffic="false"` are set, and the data-extraction rules exclude all app data from cloud backup and device transfer.
- `FLAG_SECURE` screen-capture protection is on by default and can be turned off in Settings. Biometric / device-credential locking is optional and can be turned on in Settings.

Data leaves the device only when you choose to export, share, or back it up.

## Cryptographic design

- **Vault key:** a random 96-byte master key, split into three 256-bit keys (one per cipher). It is stored only after being wrapped with `AES-256-GCM` by a non-exportable Android Keystore key (StrongBox when the device has it, otherwise the device's default Keystore).
- **Per-note and per-folder encryption:** note titles, note lines, and folder names are encrypted with cascaded AEAD (`XChaCha20-Poly1305` → `Serpent-256-GCM` → `AES-256-GCM`) using domain-separated AAD (`note:<id>:title`, `note:<id>:line`, `folder:<id>:name`).
- **Encrypted backups (`.ptabs`):** passphrase-derived key via Argon2id (`t=3`, `64 MiB`, `p=1`, NFKC-normalized passphrase; minimum 12 characters), encrypted with cascaded `XChaCha20-Poly1305` → `AES-256-GCM`. Backups are decrypted again and checked after writing.

Protection of data at rest depends on the Android Keystore key that wraps the vault key. 256-bit symmetric keys are considered safe against known quantum attacks.

## What is not protected

- **Metadata is stored unencrypted** in the local database: note color, pinned and locked flags, folder assignment, sort order, creation and update times, reminder and self-destruct times, line count and line types, and checklist state. Encrypted backups contain this metadata inside the encrypted payload only.
- **A compromised device is out of scope:** root access, malware running as the app, or a debugger can read data while the app is unlocked, because plaintext exists in memory when notes are shown.
- **Home-screen widgets show note text on the home screen** by design.
- **The vault key works while the phone is locked.** It is not tied to your screen lock, so reminders can be delivered and ordinary notes decrypted in the background. The app-lock screen itself is enforced by the app.
- **Locked notes have a second, screen-lock-bound key.** The lines of a locked note are wrapped again with a key that a non-exportable Android Keystore key (`AES-256-GCM`, user authentication required, 15-second window, biometric class 3 or device credential) has to unwrap. The app can only read them in the seconds after you verify with your fingerprint, face (class 3) or PIN, and forgets the key when the app goes to the background. Locked-note titles are protected by the vault key only; turn on "Hide locked titles" to keep them off the board and notifications.
- **Removing your phone's screen lock destroys the locked-note key.** Android deletes screen-lock-bound keys when the screen lock is removed. Locked notes then cannot be opened again on that phone. Keep an encrypted `.ptabs` backup if you rely on locked notes. Enrolling a new fingerprint does not affect the key.
- **Recently opened notes are cached in memory as plaintext** while you use the app. The cache is cleared when the app lock engages and when storage is erased.
- **Restoring a backup adds its notes** to what is already there. Restoring the same backup twice creates duplicates.
- **Screenshots and screen recording** are blocked by `FLAG_SECURE`, which is on by default; if you turn it off in Settings, screenshots and the recent-apps preview show note content.
- **A weak backup passphrase weakens the backup**, whatever the cipher stack. Use a long passphrase.
- **Plain exports are not encrypted.** Markdown .zip exports, PNG shares and shared text leave the app as ordinary files that other apps can read.
- **Reminder notifications show a note's first lines** for unlocked notes while the app lock is off.

## Release signing

Official APKs are signed with one release key. Its certificate SHA-256 fingerprint is:

`75364f733540dd569791773f444bab1d2385b25f3f1824811879b4579a0c8d1c`

`README.md` shows how to check it with `apksigner`. An APK signed with any other key is not an official build.

## Reporting a vulnerability

Please report security or cryptographic issues **privately** through GitHub: open this repository's **Security** tab and choose **Report a vulnerability**. Include the affected version, reproduction steps, and potential impact. Do not open a public issue.

The goal is to acknowledge reports within 7 days and ship a fix or mitigation within 90 days. Please keep the details private until then.
