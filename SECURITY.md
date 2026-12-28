# Security

## Supported versions

Only the latest published release receives security fixes. PaperTabs has no network access, so it cannot tell you about updates. New versions are announced on the [releases page](https://papertabs.liecosys.xyz/releases/).

## Privacy & offline design

PaperTabs (`xyz.liecosys.papertabs`) declares no network permissions:

- `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are removed from the merged manifest, even if a library asks for them, and the build fails if the finished APK has them. The app itself cannot send data over the network.
- `android:allowBackup="false"`, `android:fullBackupContent="false"`, and `android:usesCleartextTraffic="false"` are set, and the data-extraction rules exclude all app data from cloud backup and device transfer.
- `FLAG_SECURE` screen-capture protection is on by default and can be turned off in Settings. Biometric / device-credential locking is optional and can be turned on in Settings.

Data leaves the device only when you choose to export, share, or back it up. Privacy questions go to [privacy@liecosys.xyz](mailto:privacy@liecosys.xyz?subject=PaperTabs%20privacy).

## Cryptographic design

- **Vault key:** a random 96-byte master key, split into three 256-bit keys (one per cipher). It is stored only after being wrapped with `AES-256-GCM` by a non-exportable Android Keystore key (StrongBox when the device has it, otherwise the device's default Keystore).
- **Per-note and per-folder encryption:** note titles, note lines, and folder names are encrypted with cascaded AEAD (`XChaCha20-Poly1305` → `Serpent-256-GCM` → `AES-256-GCM`) using domain-separated AAD (`note:<id>:title`, `note:<id>:line`, `folder:<id>:name`).
- **Note and folder details:** color, pin, lock flag, folder, order, all times, reminders, self-destruct, and the order, kind and checked state of every line are one encrypted block per note (`note:<id>:meta`), folder details another (`folder:<id>:meta`), with the same three ciphers. Blocks are padded to steps of 256 bytes. The update to 0.1.7 encrypts what older versions stored in the clear. It checks every note before it finishes, and either completes or changes nothing. A copy of the old database stays inside the app until PaperTabs starts the next time or a note is deleted for good. In that copy the details are still readable. If such a block is ever damaged, the app shows the note as unreadable and leaves everything stored of it as it is, until you delete that note yourself.
- **Pictures:** each one is a file of its own inside the app, encrypted with `ChaCha20-Poly1305` inside `AES-256-GCM` under a random key used for that file only. The key, size and your drawings are part of the note line, so they are protected like text, and a second time in a locked note. A picture is decoded and saved again when you add it (PNG stays PNG, everything else becomes JPEG), which removes location, camera details and anything else the file carried.
- **Drawing boards:** each one is stored exactly like a picture: a file of its own with its own random key, which is part of the note line. Its text, labels and the pictures placed on it are all inside that file. Every save writes a new file, and the old one is deleted at a later start of the app. If you leave the app while drawing, the unsaved drawing is kept as a draft in the same encrypted form.
- **Voice notes:** each one is a file of its own with its own random key, encrypted with the same two ciphers as a picture, in pieces of about two seconds while you record. A recording is never written to storage unencrypted. The key, length, wave, bookmarks and moments are part of the note line, so they are protected like text, and a second time in a locked note. An audio file you add is decoded and encoded again, which removes its title, artist, cover and other details.
- **Recording into a locked note** goes on when you leave the app, although the note itself closes. The finished recording then waits outside the note, encrypted with the vault key only, and gets the second lock when you open the note again. The same goes for pictures and audio files that you add to a locked note and that are not done before it closes.
- **Shared drawings (`.ptdraw`):** you choose each time. An open file is not encrypted: anyone who gets it can read it, and a `SHA-256` fingerprint only shows accidental damage. A file with a passphrase is encrypted like a backup, with a key from Argon2id (`t=3`, `64 MiB`, `p=1`) and `XChaCha20-Poly1305` inside `AES-256-GCM`; the app warns about a weak passphrase but accepts it. The file holds the whole drawing with its texts, pictures, board color and saved spots, but nothing else of the note. A line that was erased only partly is still whole inside it. Received files are checked before anything is shown: size, number of points, positions, text lengths and pictures all have limits, and nothing is stored before you tap Add. Versions before 0.1.12 can't open these files, and can't show drawings that use the fill bucket or a board color. A drawing that holds parts from a newer version opens to look at only. Its original file is passed on unchanged when you share, duplicate or back it up.
- **Encrypted backups (`.ptabs`):** passphrase-derived key via Argon2id (`t=3`, `64 MiB`, `p=1`, NFKC-normalized passphrase; minimum 12 characters), encrypted with cascaded `XChaCha20-Poly1305` → `AES-256-GCM`. The start of the file names its format and key settings in the clear, and both layers protect it against changes. A file that asks for more than 256 MiB, 10 rounds or 4 lanes is refused. A backup with pictures carries their encrypted files after the encrypted part, which holds their keys and `SHA-256` fingerprints. A picture that does not match is refused. Backups are checked after writing. Versions before 0.1.9 cannot open a backup with pictures, versions before 0.1.10 cannot open one with drawings, and versions before 0.1.11 cannot open one with voice notes, and versions before 0.1.12 cannot open one with a drawing that uses the fill bucket or a board color (they say that the backup is newer), but all of them since 0.1.6 can open a text-only one. Backups from versions before 0.1.6 still open, but those versions cannot open new ones.
- **Deleted notes:** when a note is deleted for good, by you, by Trash or by self-destruct, SQLite overwrites its (encrypted) text in the database file, and the write-ahead log is emptied. The phone's flash storage may still hold old copies that no app can reach.

Protection of data at rest depends on the Android Keystore key that wraps the vault key. 256-bit symmetric keys are considered safe against known quantum attacks.

## What is not protected

- **Some things can be counted without decrypting.** The local database shows how many notes, folders and lines there are, which lines belong to the same note, and roughly how long each text is. Notes, lines and folders carry a number that grows with each new one, and a random ID. A Quick Capture draft shows its color and the time it was saved. Everything else about a note is encrypted since version 0.1.7. The settings of a widget hold the number of the note it shows, and Android itself knows when the next reminder or self-destruct is due, because it has to wake the app.
- **The number and size of your pictures, drawings and voice notes** (and so roughly how long a voice note is) can be seen in the app's storage without decrypting them.
- **A photo taken from inside PaperTabs** is written unencrypted by the camera app into PaperTabs' private cache, and deleted as soon as it is added. It does not go to the gallery, unless your camera app saves its own copy. If the app is closed in between, it is deleted at a later start.
- **Playing and recording go on in the background.** While a voice note plays or records, its key and about two seconds of sound at a time are in memory, also after you leave the app and while it is locked. A voice note in a locked note stops as soon as you leave the app. The notification says "Voice note" or the recording time, never the note's name. How far you listened is stored beside the notes, without the note's name.
- **An audio file you add** stays where it was. PaperTabs keeps its own encrypted copy.
- **A picture you pick from the gallery** stays in the gallery. PaperTabs keeps its own encrypted copy.
- **A compromised device is out of scope:** root access, malware running as the app, or a debugger can read data while the app is unlocked, because plaintext exists in memory when notes are shown.
- **Home-screen widgets show note text on the home screen** by design, and pictures and drawings too if you turn that on. With app lock on they show "Locked", except a widget for which you verified yourself and picked one note while app lock was on.
- **The vault key works while the phone is locked.** It is not tied to your screen lock, so reminders can be delivered and ordinary notes decrypted in the background. The app-lock screen itself is enforced by the app.
- **You choose how soon the app locks again:** immediately, which is the default, after 1 or 5 minutes, or when the screen turns off. Turning the screen off always locks. Until the app locks, anyone who holds the unlocked phone can open it, and the text of ordinary notes can stay in memory. Locked notes do not wait: they close when you leave the app.
- **Locked notes have a second, screen-lock-bound key.** The lines of a locked note are wrapped again with a key that a non-exportable Android Keystore key (`AES-256-GCM`, user authentication required, 15-second window, biometric class 3 or device credential) has to unwrap. The app can only open that key in the seconds after you verify with your fingerprint, face (class 3) or PIN. It keeps the key while you use the app, and forgets it when the app goes to the background, or at most 10 seconds after you leave it to share, pick a file or open system settings. If you leave while the phone is still asking for your fingerprint or PIN, it can take up to a minute. Turning the screen off always ends it. Locked-note titles are protected by the vault key only; "Hide locked titles", on by default, keeps them off the board, search and notifications.
- **Removing your phone's screen lock destroys the locked-note key.** Android deletes screen-lock-bound keys when the screen lock is removed. Locked notes then cannot be opened again on that phone. Keep an encrypted `.ptabs` backup if you rely on locked notes. Enrolling a new fingerprint does not affect the key.
- **An open drawing board of an ordinary note stays in memory** until you close it, like the text of the note. In a locked note it is saved and removed from memory when you leave the app. What you copied on a board is forgotten then in every case.
- **Recently opened notes are cached in memory as plaintext** while you use the app. The cache is cleared when the app goes to the background, when the screen turns off and when storage is erased.
- **What you open from a note leaves the app.** Opening a link, number or email hands it to your browser, dialer or mail app. "Add to calendar" hands the date and the note's title to your calendar app, after a warning. Nothing is sent until you choose it on the card.
- **Text copied from a locked note, and a copied backup passphrase,** are marked as private and cleared from the clipboard after one minute. A keyboard that keeps its own clipboard history may still hold it.
- **Restoring a backup adds its notes** to what is already there. By default only notes that are missing are added.
- **Trash is not in the backup.** Deleted notes stay on this phone until they are removed for good.
- **Screenshots and screen recording** are blocked by `FLAG_SECURE`, which is on by default; if you turn it off in Settings, screenshots and the recent-apps preview show note content. With app lock on, or while a locked note is open, the recent-apps preview is blank.
- **A weak backup passphrase weakens the backup**, whatever the cipher stack. Weak passphrases are refused when you export, and the app can suggest a strong one.
- **Plain exports are not encrypted.** Markdown .zip exports, PNG shares, shared pictures, drawings (SVG, PDF, PNG, and `.ptdraw` without a passphrase), voice notes (AAC) and shared text leave the app as ordinary files that other apps can read. PaperTabs deletes its own copy of a shared picture or drawing at the next share, or when PaperTabs is open or locked and 10 minutes have passed.
- **Reminder notifications show a note's first lines** for unlocked notes while the app lock is off. They stay on this phone and are not copied to a watch or other paired device.
- **Other apps cannot draw over PaperTabs.** Chat bubbles and screen dimmers disappear while PaperTabs is in front, and the buttons that destroy data ignore taps through a covering window.

## Release signing

Official APKs are signed with one release key. Its certificate SHA-256 fingerprint is:

`75364f733540dd569791773f444bab1d2385b25f3f1824811879b4579a0c8d1c`

`README.md` shows how to check it with `apksigner`. An APK signed with any other key is not an official build. If the certificate ever changes, this file and the website change together.

## Reporting a vulnerability

Please report security or cryptographic issues **privately**: email [security@liecosys.xyz](mailto:security@liecosys.xyz?subject=PaperTabs%20security%20report) with "PaperTabs" in the subject, or open this repository's **Security** tab and choose **Report a vulnerability**. Email is not end-to-end encrypted, so never send real note contents or backup files. Include the affected version, reproduction steps, and potential impact. Do not open a public issue.

The goal is to acknowledge reports within 7 days and ship a fix or mitigation within 90 days. Please keep the details private until then.
