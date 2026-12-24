# PaperTabs

By [LIECOSYS](https://liecosys.xyz).

**Private, offline-first sticky notes and checklists for Android.**

PaperTabs is built around a simple idea: your notes belong on your device, not on someone else's server. It pairs a tactile, distraction-free desk interface with Keystore-protected encryption, home-screen widgets, and encrypted local backups — with zero network permissions.

## Features

- **Notes, Checklists & Lists** — Write plain notes, interactive checklists (with optional auto-sort for completed items), bulleted lists, and numbered lists.
- **Tactile Desk & Folders** — Organize notes in two-level encrypted folders, pin priorities, reorder via drag-and-drop in grid or list view, and search with instant highlighting.
- **Quick Capture Anywhere** — Jot down notes from a translucent pop-up via the Quick Settings tile (`New PaperTab`), launcher shortcut (`New Note`), or Android share sheet (`Quick Note`).
- **Home-Screen Widgets** — Pin individual notes or a scrollable board to your home screen with per-widget theme (`System`, `Light`, `Dark`) and adjustable background opacity (`25%–100%`).
- **Reminders & Self-Destruct Timers** — Schedule exact local reminders or automatic note expiration, plus configurable Trash retention (`7–90 days`).
- **Import, Export & Sharing** — Export and restore encrypted `.ptabs` backups (including app settings), import or open `.txt` / `.md` files safely, export Markdown `.zip` archives, or share notes as PNGs.
- **Themes & Typography** — Warm Light and Warm Dark themes with 6 pastel note colors, matching adaptive launcher icons, and 3 bundled fonts (`Comic Neue`, `Plus Jakarta Sans`, `Caveat`).

## Security & Privacy

PaperTabs works offline by design. It declares no network permissions, so the app cannot send notes, metadata, or telemetry over the network:

- **Zero Network Access** — `INTERNET` and `ACCESS_NETWORK_STATE` are not declared anywhere in `AndroidManifest.xml`, and system cloud backups (`allowBackup`) are disabled.
  Every release build also runs a check in the public GitHub Actions workflow: the build fails if the finished APK declares a network permission.
- **Keystore-Protected Vault** — Note titles, lines, and folder names are encrypted at rest with three stacked ciphers (`XChaCha20-Poly1305`, `Serpent-256-GCM`, `AES-256-GCM`) under a random key that only the Android Keystore can unwrap (StrongBox when available).
- **Encrypted `.ptabs` Backups** — Passphrase-protected exports use Argon2id key derivation (`t=3`, `64 MiB`, `p=1`) and cascaded `XChaCha20-Poly1305` → `AES-256-GCM`, checked by decrypting again after export.
- **App & Note Locks** — Optional biometric or device-credential lock for the whole app or single notes. Screenshot and screen-recording blocking (`FLAG_SECURE`) is on by default and can be turned off in Settings.

See [SECURITY.md](SECURITY.md) for the cryptographic design, what is not protected (including unencrypted metadata), and how to report vulnerabilities.

## Known Limitations

- The interface is English only; strings are not yet translatable.
- Note metadata (colors, pin and lock flags, which folder a note is in, timestamps, reminder times) is stored unencrypted. Folder names themselves are encrypted. See [SECURITY.md](SECURITY.md).
- Markdown .zip exports and PNG shares are not encrypted; only .ptabs backups are.

## Permissions

| Permission | Purpose |
| --- | --- |
| `HIDE_OVERLAY_WINDOWS` | Hides other apps' bubbles and overlays while PaperTabs is open, so nothing can cover its buttons |
| `POST_NOTIFICATIONS` | Show scheduled note reminders and self-destruct alerts |
| `USE_EXACT_ALARM` | Deliver reminders and self-destruct timers on time. Android grants it at install, so there is nothing to allow. |
| `RECEIVE_BOOT_COMPLETED` | Reschedule active reminders after a device reboot |
| `WAKE_LOCK` | Lets widget updates finish in the background (added by WorkManager, used by the widgets) |
| `FOREGROUND_SERVICE` | Lets a backup or restore finish after you leave the app. It stops as soon as that is done. |
| `USE_BIOMETRIC` | Fingerprint or face unlock for the optional app and note locks |
| `USE_FINGERPRINT` | Added by the Biometric library for older Android versions. Not used on Android 13 and newer. |

## Installing

Download the latest APK from [papertabs.liecosys.xyz](https://papertabs.liecosys.xyz/releases/) or this repository's [Releases](https://github.com/LIECOSYS-TECH/PaperTabs/releases) page and install it. Android will ask you to allow installs from your browser or file manager the first time. Each release lists its changes. Release APKs are built and published by this repository's public GitHub Actions workflows, and the build fails if the finished APK asks for any permission that isn't in the table above. From v0.1.2 on, `gh attestation verify PaperTabs-vX.Y.Z-release.apk --repo LIECOSYS-TECH/PaperTabs` shows that this repository's workflow made the file.

## Verifying a download

Every release is signed with the same key. To check an APK before you install it, run `apksigner` from the Android SDK build-tools:

```bash
apksigner verify --print-certs PaperTabs-vX.Y.Z-release.apk
```

The line that ends in `certificate SHA-256 digest` must read:

`75364f733540dd569791773f444bab1d2385b25f3f1824811879b4579a0c8d1c`

If it doesn't match, don't install the APK. Each release's notes show the same value.

## Device Support

Android 13 (API 33) or newer.

v0.1.1 is the last version for Android 8 to 12. It stays available on the [Releases](https://github.com/LIECOSYS-TECH/PaperTabs/releases) page, and a `.ptabs` backup made with it can be restored on a newer phone.

## Building from Source

### Requirements

- **JDK:** 21
- **Android SDK:** `compileSdk` 37 (minor 2), `targetSdk` 36, `minSdk` 33
- **Toolchain:** Android Gradle Plugin `9.5.3`, Kotlin `2.5.0`, KSP `2.3.15`, Gradle `9.9.3`
- **Git:** `2.29+` (this repository uses **SHA-256** object format)

### Build

```bash
./gradlew assembleDebug
```

### Tests

```bash
./gradlew testDebugUnitTest   # unit tests (run on your computer, no phone needed)
```

## License & Credits

- **License:** [LICENSE.md](LICENSE.md) — Source-Available (Copyright © 2026 [LIECOSYS](https://liecosys.xyz)). This is not an open-source license: you may view, audit, and compile the code for personal use and install official release builds; redistribution and commercial use require prior permission.
- **Terms and privacy:** PaperTabs is covered by its [Terms](https://papertabs.liecosys.xyz/legal/#terms), [Privacy Policy](https://papertabs.liecosys.xyz/legal/#privacy) and [Acceptable Use Policy](https://papertabs.liecosys.xyz/legal/#aup). LICENSE.md covers the source code.
- **Third-Party Notices:** [CREDITS.md](CREDITS.md) — Open-source libraries (AndroidX, Jetpack Compose, Room, Glance, Kotlin, Kotlinx Coroutines, Bouncy Castle), Lucide icons (`ISC`), and bundled fonts (`SIL OFL 1.1`) remain under their respective licenses.
- **Issues & feedback:** [CONTRIBUTING.md](CONTRIBUTING.md) — bug reports and feature requests are welcome; pull requests are not accepted.
- **Changelog:** [CHANGELOG.md](CHANGELOG.md) — what changed in each release, in plain words. It is written when a release is published.

## Contact

Open a [GitHub Issue](https://github.com/LIECOSYS-TECH/PaperTabs/issues) for bugs and feature requests (see [CONTRIBUTING.md](CONTRIBUTING.md) for what to include). Report security vulnerabilities privately through the repository's **Security** tab, not as a public issue.
