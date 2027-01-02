# Security

How PaperTabs protects your notes, where that protection ends, and how to report a problem. Every statement here describes the code in this repository.

## Contents

- [Supported versions](#supported-versions)
- [In short](#in-short)
- [Privacy and offline design](#privacy-and-offline-design)
- [Cryptographic design](#cryptographic-design): [keys](#keys) · [notes and folders](#notes-and-folders) · [pictures, drawings and voice notes](#pictures-drawings-and-voice-notes) · [locked notes](#locked-notes) · [backups](#encrypted-backups-ptabs) · [shared drawings](#shared-drawings-ptdraw) · [deleting](#deleting)
- [Files from others](#files-from-others)
- [What is not protected](#what-is-not-protected)
- [Which version opens what](#which-version-opens-what)
- [Releases and signing](#releases-and-signing)
- [Reporting a vulnerability](#reporting-a-vulnerability)

## Supported versions

Only the latest published release receives security fixes. PaperTabs has no network access, so it cannot look for updates. New versions are announced on the [releases page](https://papertabs.liecosys.xyz/releases/). When an installed version is about three months old, the board says once that a newer one may fix security problems.

## In short

| What | How it is stored | What opens it |
| --- | --- | --- |
| Titles, lines, folder names, details of notes | `XChaCha20-Poly1305` → `Serpent-256-GCM` → `AES-256-GCM` | The vault key, unwrapped by the Android Keystore |
| Lines of a locked note | The same, and a second layer | A second key that the Keystore opens only after you verify |
| Pictures, drawings, voice notes | `ChaCha20-Poly1305` inside `AES-256-GCM`, a random key for each file | A key that is part of the note's line |
| `.ptabs` backups, `.ptdraw` with a passphrase | `XChaCha20-Poly1305` and `AES-256-GCM` | Your passphrase, through Argon2id |
| Settings, last place on a drawing board, last place in a voice note | Not encrypted, in the app's private storage | – |
| Exports and shared files | Not encrypted | Anyone who has the file |

Protection of data at rest depends on the Android Keystore key that wraps the vault key. 256-bit symmetric keys are considered safe against known quantum attacks.

## Privacy and offline design

PaperTabs (`xyz.liecosys.papertabs`) declares no network permissions:

- `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are removed from the merged manifest, even if a library asks for them, and the build fails if the finished APK has them. The app itself cannot send data over the network.
- `android:allowBackup="false"`, `android:fullBackupContent="false"` and `android:usesCleartextTraffic="false"` are set, and the data-extraction rules exclude all app data from cloud backup and device transfer.
- `FLAG_SECURE` screen-capture protection is on by default. App lock and note locks are optional. Turning a protection off, or choosing a later lock, asks for your screen lock first.
- There is no account, no analytics, no crash reporting and no advertising code.

Data leaves the device only when you choose to export, share or back it up, or when you open a link, a number, an email address or a date from a note. Privacy questions go to [privacy@liecosys.xyz](mailto:privacy@liecosys.xyz?subject=PaperTabs%20privacy).

## Cryptographic design

### Keys

- **Vault key:** a random 96-byte master key, split into three 256-bit keys, one for each cipher. It is stored only after being wrapped with `AES-256-GCM` by a non-exportable Android Keystore key (StrongBox when the device has it, otherwise the device's default Keystore).
- **Never replaced while something depends on it.** When the Keystore does not answer, PaperTabs says so and changes nothing.

### Notes and folders

- **Text:** note titles, note lines and folder names are encrypted with the three ciphers in a row, with domain-separated associated data (`note:<id>:title`, `note:<id>:line`, `folder:<id>:name`), so one stored text cannot be swapped for another.
- **Details:** color, pin, lock flag, folder, order, all times, reminders, self-destruct, and the order, kind and checked state of every line are one encrypted block per note (`note:<id>:meta`), folder details another (`folder:<id>:meta`), with the same three ciphers. Blocks are padded to steps of 256 bytes.
- **The update to 0.1.7** encrypted what older versions stored in the clear. It checks every note before it finishes, and either completes or changes nothing. A copy of the old database stays inside the app until PaperTabs starts the next time or a note is deleted for good. In that copy the details are still readable.
- **Damage:** if a block is ever damaged, the app shows the note as unreadable and leaves everything stored of it as it is, until you delete that note yourself.
- **Quick Capture drafts** are encrypted with the vault key. Only their color and the time they were saved can be seen.

### Pictures, drawings and voice notes

- **Each one is a file of its own,** encrypted with `ChaCha20-Poly1305` inside `AES-256-GCM` under a random key used for that file only. The key is part of the note line, so it is protected like text, and a second time in a locked note.
- **Pictures** are decoded and saved again when you add them (PNG stays PNG, everything else becomes JPEG), which removes location, camera details and anything else the file carried. If you leave the app while cropping or drawing on a picture, the unsaved change is kept as one encrypted draft.
- **Drawing boards:** text, labels and the pictures on a board are all inside its file. Every save writes a new file, and the old one is deleted at a later start of the app. An unsaved drawing is kept as an encrypted draft when you leave.
- **Voice notes** are encrypted in pieces of about two seconds while you record. A recording is never written to storage unencrypted. Length, wave, bookmarks and moments are part of the note line. An audio file you add is decoded and encoded again, which removes its title, artist, cover and other details.
- **Recording more** writes the old part and the new one into a new file. If the old part can't be read, it stays as it is and the new part becomes a recording of its own.
- **Cutting a recording** writes a new file with a new key. The old one stays until Undo no longer needs it, and is deleted at a later start of the app.

### Locked notes

- **A second key.** The lines of a locked note are wrapped again with a key that a non-exportable Android Keystore key (`AES-256-GCM`, user authentication required, 15-second window, biometric class 3 or device credential) has to unwrap. The app can only open that key in the seconds after you verify with your fingerprint, face (class 3), PIN, pattern or password.
- **How long it stays open:** the app keeps the key while you use it, and forgets it when the app goes to the background, or at most 10 seconds after you leave it to share, pick a file or open system settings. If you leave while the phone is still asking for your fingerprint or PIN, it can take up to a minute. Turning the screen off always ends it.
- **Fails closed:** a note is never stored as locked without its second layer. Without the key there is an error, never a silent fallback.
- **Locking hides the text at once,** not only when you leave the note.
- **Things that arrive later:** recording into a locked note goes on when you leave the app, although the note itself closes. The finished recording waits outside the note, encrypted with the vault key only, and gets the second layer when you open the note again. The same goes for pictures and audio files that were not done before the note closed. When a note burns, or a locked note is deleted for good, a running recording and everything that waits for that note goes with it.

### Encrypted backups (`.ptabs`)

- **Key:** Argon2id (`t=3`, `64 MiB`, `p=1`) from your NFKC-normalized passphrase of at least 12 characters. Weak passphrases are refused.
- **Content:** encrypted with `XChaCha20-Poly1305` → `AES-256-GCM`. The start of the file names its format and key settings in the clear, and both layers protect it against changes. A file that asks for more than 256 MiB, 10 rounds or 4 lanes is refused.
- **Pictures, drawings and voice notes:** their encrypted files follow after the encrypted part, which holds their keys and `SHA-256` fingerprints. A file that does not match is refused.
- **Checked:** every backup is read and decrypted again after writing.
- **Restoring** never lowers the protection on your phone. Locked notes stay locked.

### Shared drawings (`.ptdraw`)

- **You choose each time.** An open file is not encrypted: anyone who gets it can read it, and a `SHA-256` fingerprint only shows accidental damage. A file with a passphrase is encrypted with a key from Argon2id (`t=3`, `64 MiB`, `p=1`) and `XChaCha20-Poly1305` inside `AES-256-GCM`. The app warns about a weak passphrase but accepts it.
- **What is inside:** the whole drawing with its texts, pictures, board color, saved spots with their names, and the place where you left the board, but nothing else of the note. If you share only what you picked, no spots and no place go along. The part you erased from a line is gone, but a shape or a color that was erased only partly is still whole inside the file.
- **From a newer version:** the drawing opens to look at only. Its original file is passed on unchanged when you share, duplicate or back it up.

### Deleting

When a note is deleted for good, by you, by Trash or by self-destruct, SQLite overwrites its (encrypted) text in the database file, and the write-ahead log is emptied. The phone's flash storage may still hold old copies that no app can reach.

## Files from others

What comes in from outside is treated as untrusted:

- **Nothing opens by itself.** PaperTabs takes files only through Android's own file, share and open screens, and refuses addresses that point to its own storage.
- **Received drawings** are checked before anything is shown: size, number of points, positions, text lengths and pictures all have limits, and nothing is stored before you tap Add.
- **Text files** may be up to 512 KB, must be plain text, and lose control characters and characters that turn the direction of a text around.
- **Google Keep files** are read from the `.zip` with limits on the number of notes and on every size. Only notes, pictures and audio are taken from it. Pictures and audio are decoded and saved again like any other. For audio, a readable copy lies in the app's private cache for the moment it takes to read it.
- **Links** show their full address on a card before anything opens.

## What is not protected

**On the phone**

- **A compromised device is out of scope:** root access, malware running as the app, or a debugger can read data while the app is unlocked, because plaintext exists in memory when notes are shown.
- **Some things can be counted without decrypting.** The local database shows how many notes, folders and lines there are, which lines belong to the same note, and roughly how long each text is. Notes, lines and folders carry a number that grows with each new one, and a random ID. A Quick Capture draft shows its color and the time it was saved. The settings of a widget hold the number of the note it shows, and Android itself knows when the next reminder or self-destruct is due, because it has to wake the app.
- **The number and size of your pictures, drawings and voice notes** (and so roughly how long a voice note is) can be seen in the app's storage without decrypting them.
- **Some things are stored without encryption** in the private storage of the app: your settings, with the tools, sizes and last colors you used on a board, where you left each drawing board (two coordinates and a zoom level, never what is drawn), how far you listened to a voice note, and the date of your last backup, with a note whether it left out pictures or locked notes. Also the numbers of the notes you keep in your notifications, and of the folder a widget shows.
- **The vault key works while the phone is locked.** It is not tied to your screen lock, so reminders can be delivered and ordinary notes decrypted in the background. The app-lock screen itself is enforced by the app.
- **Recently opened notes are cached in memory as plaintext** while you use the app. The cache is cleared when the app goes to the background, when the screen turns off and when storage is erased.
- **You choose how soon the app locks again:** immediately, which is the default, after 1 or 5 minutes, or when the screen turns off. Turning the screen off always locks. Until the app locks, anyone who holds the unlocked phone can open it, and the text of ordinary notes can stay in memory. Locked notes do not wait: they close when you leave the app.
- **An open drawing board of an ordinary note stays in memory** until you close it, like the text of the note. In a locked note it is saved and removed from memory when you leave the app. What you copied on a board is forgotten then in every case.
- **Playing and recording go on in the background.** While a voice note plays or records, its key and about two seconds of sound at a time are in memory, also after you leave the app and while it is locked. A voice note in a locked note stops as soon as you leave the app.

**Locked notes**

- **Titles of locked notes** are protected by the vault key only. "Hide locked titles", on by default, keeps them off the board, search and notifications.
- **Removing your phone's screen lock destroys the locked-note key.** Android deletes screen-lock-bound keys when the screen lock is removed. Locked notes then cannot be opened again on that phone. Keep an encrypted `.ptabs` backup if you rely on locked notes. Enrolling a new fingerprint does not affect the key.

**On the screen**

- **Home-screen widgets show note text on the home screen** by design, and pictures and drawings too if you turn that on. With app lock on they show "Locked", except a widget for which you verified yourself and picked one note while app lock was on.
- **Reminder notifications show a note's first lines** for unlocked notes while the app lock is off. Turning app lock on hides the text of those already showing. They stay on this phone and are not copied to a watch or other paired device.
- **A list you keep in your notifications** shows its title and open boxes there, because you asked for it. It is marked as secret, so a secure lock screen doesn't show it, and ticking from it needs the phone unlocked. It disappears while app lock is on and when the note is locked or deleted. Locked notes can't be kept there.
- **The notification and the headset controls of a voice note** say "Voice note" or the recording time, never the note's name.
- **Screenshots and screen recording** are blocked by `FLAG_SECURE`, which is on by default. If you turn it off in Settings, screenshots and the recent-apps preview show note content. With app lock on, or while a locked note is open, the recent-apps preview is blank.
- **Accessibility apps:** on Android 14 and later, PaperTabs asks Android to show its content only to apps that declare themselves accessibility tools, such as TalkBack. An app that declares this falsely, or any accessibility app on Android 13, can still read what is on the screen.
- **Other apps cannot draw over PaperTabs.** Chat bubbles and screen dimmers disappear while PaperTabs is in front, and the buttons that destroy data ignore taps through a covering window.

**What leaves the app**

- **"If PaperTabs stopped" in Settings** reads the list that Android itself keeps about closed apps. Shared, it holds the times, the reasons, the memory used, the app and Android version and the model of your phone. No note text, and nothing is sent by itself.
- **Plain exports are not encrypted.** Markdown and text files, `.zip` exports, notes shared as PNG, shared pictures, drawings (SVG, PDF, PNG, and `.ptdraw` without a passphrase), voice notes (AAC) and shared text leave the app as ordinary files that other apps can read. PaperTabs deletes its own copy of a shared file at the next share, or when PaperTabs is open or locked and 10 minutes have passed.
- **What you open from a note leaves the app.** Opening a link, number or email hands it to your browser, dialer or mail app. "Add to calendar" hands the date and the note's title to your calendar app, after a warning. Nothing is sent until you choose it on the card.
- **Text copied from a locked note, and a copied backup passphrase,** are marked as private and cleared from the clipboard after one minute. A keyboard that keeps its own clipboard history may still hold it.
- **Originals stay where they were.** A picture you pick from the gallery stays in the gallery, an audio file stays in its folder, and so does the `.zip` from Google Takeout. PaperTabs keeps its own encrypted copy. Delete the originals yourself if they are private.
- **A photo taken from inside PaperTabs** is written unencrypted by the camera app into PaperTabs' private cache, and deleted as soon as it is added. It does not go to the gallery, unless your camera app saves its own copy. If the app is closed in between, it is deleted at a later start.

**Backups**

- **A weak backup passphrase weakens the backup,** whatever the cipher stack. The app can suggest a strong one. Nobody can recover a lost passphrase.
- **Trash is not in the backup.** Deleted notes stay on this phone until they are removed for good.
- **Restoring a backup adds its notes** to what is already there. By default only notes that are missing are added.
- **A backup without the locked notes** is offered only when the key for locked notes is lost for good. PaperTabs says how many notes are missing.
- **A damaged notes file is kept.** If Android reports that the database is damaged, PaperTabs stops, changes nothing and offers to save the file. If you start again, the file moves aside inside the app, still encrypted, with all pictures and recordings. It is removed after a backup was restored, or with "Clear all data".

## Which version opens what

| File | Versions that can open it |
| --- | --- |
| Backup with text only | 0.1.6 and newer |
| Backup with pictures | 0.1.9 and newer |
| Backup with drawings | 0.1.10 and newer |
| Backup with voice notes | 0.1.11 and newer |
| Backup with a drawing that uses fills, a board color or anything else new in 0.1.12 | 0.1.12 and newer |
| `.ptdraw` drawing | 0.1.12 and newer |
| Backup made before 0.1.6 | Every version since |

An older version refuses such a file and changes nothing. Headings and indented rows don't need a newer version: 0.1.12 and older restore them as ordinary rows. From 0.1.12 on, a drawing with parts from a newer version opens to look at.

## Releases and signing

- **One key.** Official APKs are signed with one release key. Its certificate SHA-256 fingerprint is:

  `75364f733540dd569791773f444bab1d2385b25f3f1824811879b4579a0c8d1c`

  An APK signed with any other key is not an official build. If the certificate ever changes, this file and the website change together.
- **Public builds.** Releases are built by this repository's GitHub Actions workflows, and GitHub attests which workflow made a file. [README.md](README.md#verify-a-download) shows both checks.
- **Checked parts.** Every downloaded library is compared with `gradle/verification-metadata.xml`, and the build fails if the finished APK asks for a permission that is not in the README.

## Reporting a vulnerability

Please report security or cryptographic issues **privately**: email [security@liecosys.xyz](mailto:security@liecosys.xyz?subject=PaperTabs%20security%20report) with "PaperTabs" in the subject, or open this repository's **Security** tab and choose **Report a vulnerability**. Do not open a public issue.

Include:

1. the affected version, and the Android version and phone,
2. the steps that show the problem,
3. what someone could do with it.

Email is not end-to-end encrypted, so never send real note contents or backup files.

The goal is to acknowledge reports within 14 days and ship a fix or mitigation within 120 days. Please keep the details private until then, or until an earlier date we agree on, never less than 90 days.
