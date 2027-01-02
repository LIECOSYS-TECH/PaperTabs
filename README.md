# PaperTabs

<picture>
<source media="(prefers-color-scheme: dark) and (prefers-reduced-motion: reduce)" srcset="showcase/welcome-dark-still.webp">
<source media="(prefers-reduced-motion: reduce)" srcset="showcase/welcome-light-still.webp">
<source media="(prefers-color-scheme: dark)" srcset="showcase/welcome-dark.webp">
<img src="showcase/welcome-light.webp" width="100%" alt="PaperTabs, sticky notes that stay yours. Five notes with a drawing, a voice note, a checklist, a reminder and a picture">
</picture>

By [LIECOSYS](https://papertabs.liecosys.xyz).

**Private, offline-first sticky notes and checklists for Android.**

Your notes stay on your phone. PaperTabs has no network permission at all, so it can't send them anywhere, even if it wanted to. You write on paper-like notes, put them on your home screen, draw, record, set reminders and back everything up to an encrypted file.

## A look inside

The moving pictures the app greets you with at its first start.

<table>
<tr>
<td>
<picture>
<source media="(prefers-color-scheme: dark) and (prefers-reduced-motion: reduce)" srcset="showcase/write-dark-still.webp">
<source media="(prefers-reduced-motion: reduce)" srcset="showcase/write-light-still.webp">
<source media="(prefers-color-scheme: dark)" srcset="showcase/write-dark.webp">
<img src="showcase/write-light.webp" width="100%" alt="One note with ticked checkboxes, a picture, a drawing and a voice note that plays">
</picture>
</td>
<td>
<picture>
<source media="(prefers-color-scheme: dark) and (prefers-reduced-motion: reduce)" srcset="showcase/arrange-dark-still.webp">
<source media="(prefers-reduced-motion: reduce)" srcset="showcase/arrange-light-still.webp">
<source media="(prefers-color-scheme: dark)" srcset="showcase/arrange-dark.webp">
<img src="showcase/arrange-light.webp" width="100%" alt="A finger drags a note to the first place, then drops another one in the bin">
</picture>
</td>
<td>
<picture>
<source media="(prefers-color-scheme: dark) and (prefers-reduced-motion: reduce)" srcset="showcase/reach-dark-still.webp">
<source media="(prefers-reduced-motion: reduce)" srcset="showcase/reach-light-still.webp">
<source media="(prefers-color-scheme: dark)" srcset="showcase/reach-dark.webp">
<img src="showcase/reach-light.webp" width="100%" alt="A home screen with both widgets, a reminder, and a quick note opened from the + on the board widget">
</picture>
</td>
</tr>
<tr>
<td>
<picture>
<source media="(prefers-color-scheme: dark) and (prefers-reduced-motion: reduce)" srcset="showcase/protect-dark-still.webp">
<source media="(prefers-reduced-motion: reduce)" srcset="showcase/protect-light-still.webp">
<source media="(prefers-color-scheme: dark)" srcset="showcase/protect-dark.webp">
<img src="showcase/protect-light.webp" width="100%" alt="A padlock closes and the lines of a diary turn into unreadable characters">
</picture>
</td>
<td>
<picture>
<source media="(prefers-color-scheme: dark) and (prefers-reduced-motion: reduce)" srcset="showcase/look-dark-still.webp">
<source media="(prefers-reduced-motion: reduce)" srcset="showcase/look-light-still.webp">
<source media="(prefers-color-scheme: dark)" srcset="showcase/look-dark.webp">
<img src="showcase/look-light.webp" width="100%" alt="Notes in all six colors">
</picture>
</td>
<td>
<picture>
<source media="(prefers-color-scheme: dark) and (prefers-reduced-motion: reduce)" srcset="showcase/keep-dark-still.webp">
<source media="(prefers-reduced-motion: reduce)" srcset="showcase/keep-light-still.webp">
<source media="(prefers-color-scheme: dark)" srcset="showcase/keep-dark.webp">
<img src="showcase/keep-light.webp" width="100%" alt="Three notes slide into a backup">
</picture>
</td>
</tr>
</table>

## Contents

- [At a glance](#at-a-glance)
- [Features](#features): [Write](#write) · [Pictures](#pictures) · [Drawing board](#drawing-board) · [Voice notes](#voice-notes) · [Organize](#organize) · [Search](#search) · [Capture](#capture) · [Widgets](#widgets) · [Remind and expire](#remind-and-expire) · [Lock and hide](#lock-and-hide) · [Back up, import and share](#back-up-import-and-share) · [Make it yours](#make-it-yours) · [Accessibility and keyboards](#accessibility-and-keyboards)
- [Security and privacy](#security-and-privacy)
- [File formats](#file-formats)
- [Known limitations](#known-limitations)
- [Permissions](#permissions)
- [Install and update](#install-and-update) · [Verify a download](#verify-a-download)
- [Build from source](#build-from-source)
- [License and credits](#license-and-credits) · [Contact](#contact)

## At a glance

| | |
| --- | --- |
| **Network** | None. The app has no network permission, no account, no ads and no tracking |
| **Encryption** | Three stacked ciphers for everything you write, two for pictures, drawings and voice notes, a second key for locked notes |
| **Needs** | Android 13 or newer |
| **Backups** | One encrypted `.ptabs` file, where you want it |
| **Leaving** | Every note can be exported as Markdown or plain text at any time |
| **Language** | English. You can write in any language, from left to right and from right to left |

## Features

### Write

- **Five kinds of lines:** plain text, headings, checkboxes, bullets and numbers, mixed freely in one note. Pick the kind from a menu, or type `- `, `1. ` or `[] ` at the start of any row. In a longer text only the row with the cursor changes, or all rows if you say so.
- **Headings and indented rows:** make a row a heading, or move it in under the row above. Indented rows travel with the row they belong to, when you drag it or when it's ticked and moves down.
- **Checklists:** tick, uncheck everything at once, clear what's done, and let finished items move to the bottom of their section by themselves if you like.
- **Undo and redo** word by word for up to 200 steps, including moved lines and colors. The note scrolls to what changed.
- **Tools at the bottom of a note,** right above the keyboard: undo, redo, line type, add, color, reminder, pin and lock.
- **Reorder lines** by holding their handle, or with Move up and Move down in the line menu. The note scrolls along at the edge of the screen.
- **Long notes:** notes with thousands of lines open at once and stay fast to type in.
- **Saved while you type.** There is no Save button to forget.
- **Right to left:** a line, a title and a widget follow the direction of what you write, with the box and the handle on the matching side.
- **Links, phone numbers, emails and dates are tappable.** A small card shows the full address first, with Open, Copy and Edit. While you write in that line, a tap moves the cursor instead. A written date can fill a reminder or go to your calendar app.
- **Duplicate** a note, **move** it by tapping the folder under its title, and see words, characters, created and last edited in **Note info**.

### Pictures

- **Add pictures** from your gallery, the camera, the clipboard, the share menu of another app, or by dragging them over in split screen, up to 20 at a time. PaperTabs asks for no camera or storage permission.
- **Each picture is its own line,** which you can drag like any other.
- **Full screen** with pinch to zoom and swiping between the pictures of a note.
- **Crop, rotate and draw** with a pen, a highlighter and an eraser. The original stays, so a change can be taken back later. If Android closes the app meanwhile, your unsaved changes come back.
- **Location and camera details are removed.** Pictures are made smaller by default, and PNG stays PNG. With "Full quality" turned on in Settings, PaperTabs asks for each picture.
- **On the board and widgets** a mark shows that a note has pictures. Showing the picture itself is a separate setting for each, and locked notes never show one.

### Drawing board

- **A drawing board is its own line in a note.** Tap it to draw on the full screen.
- **Room without edges:** zoom far in, draw there, zoom out again. Lines and text stay sharp and everything stays where it was. The closest view is more than 100,000 times nearer than the farthest.
- **Draw roughly and hold:** the line becomes a straight line, an arrow (single, double or curved), a circle, box, diamond, triangle, polygon, star, speech bubble, cloud or cylinder. It follows your finger until you let go. One undo brings your own line back.
- **Arrows stick to shapes** and follow them when you move them.
- **Text anywhere,** bold if you like, left, in the middle or right, and labels inside shapes that move along.
- **Hold to pick up or to move:** hold a thing with any drawing tool to pick it up, or hold an empty spot and drag to move the board with one finger.
- **Select** a whole drawing with a tap, one line of it with a second tap, or several things by drawing around them. Then move, resize, turn, flip, color, fill, group, lock, order, copy, paste, duplicate or delete them, also from one board to another. What you move stops where it lines up with other things.
- **Pen, highlighter and eraser:** four sizes each for pen and highlighter, solid, dashed or dotted lines, and a highlighter that lies behind your writing. The eraser takes a part, a whole line or only highlighter.
- **Stylus:** while a pen draws, a resting hand does nothing. Pressure can change the width of a line, and fingers can be set to only move the board.
- **Fill bucket:** tap inside a closed line and it fills under the line, also when several strokes form it or a small gap is left. Tap a line and the whole line takes the color. Drag to fill several areas. If a line is still open, the board shows where.
- **Any color:** six quick ones, a color wheel, and your last own colors within reach. Or take a color right from a picture on the board, with a magnifier that shows the exact spot.
- **Pictures on the board,** from your phone, the camera or the note itself, which you can crop, turn, make see-through or lock to draw over them.
- **Dots, lines, squares or plain paper,** in light and dark, or a board in your own color.
- **Find your way:** see how far you zoomed, go back to 100% or show everything with one tap, and save spots with names. The board remembers where you left it.
- **Undo says what it took back** and shows you the place. Hold it to go back faster. Clear empties the board, and Undo brings it back.
- **Share a drawing** as PNG, PDF or SVG, whole, only what you picked or only what you see, with or without a background. Or as a PaperTabs file (`.ptdraw`) that others open and change in their own PaperTabs, open or locked with a passphrase. A drawing you get is shown first and kept only when you add it.
- **Your way of drawing:** lines that change with your speed or pressure, steadier lines, undo with a two-finger tap. Each is a switch in the board's options. Tools, sizes and colors stay as you left them.

### Voice notes

- **Record right in a note** and keep writing while you do. Recording goes on when you leave the app or turn the screen off, with the time, Pause and Stop in the notification. Other apps are asked to pause their sound, and when a call takes the microphone, the recording waits for it.
- **Start from anywhere:** the + in a note's toolbar, the Quick Settings tile, the app icon's shortcut, Quick Capture or the board widget. With app lock on, you unlock first.
- **Lines you write while recording remember their moment.** Tap the time beside a line to hear it.
- **Record more** at the end of a voice note. The microphone listens from the first second, also after a long recording. You can add audio files from your phone or another app, too.
- **Play** with speed, jumps of 5, 10, 15 or 30 seconds, skipped silence, bookmarks, louder sound, a loop and a sleep timer. It remembers where you stopped, and moves to the earpiece when you hold the phone to your ear.
- **Cut a recording:** set where a part begins and ends, listen to it, then keep only that part or cut it out. Undo brings the whole recording back.
- **Headset buttons** play and pause. Your headset and the lock screen only ever see the words "Voice note".
- **A small pill** stays in reach when you scroll away or open another note, to play, pause or stop.
- **On the board** a card shows a small wave you can play, which you can turn off. Widgets only show the length.

### Organize

- **Folders in two levels,** with encrypted names, in the order you drag them to. When two folders share a name, the outer folder is shown with it.
- **A section for every folder on the board:** pinned notes first, then each folder under its own name, then the notes without a folder. All cards in the grid have the same size.
- **Pin** what matters. Pinned notes always come first, in their own section, with a word on their tape.
- **Six note colors:** blue, yellow, pink, mint, peach and lavender, with a default for new notes.
- **Tick boxes right on the board** without opening the note, with Undo. You can switch this off in Settings.
- **Drag anything to the bin:** hold the two small lines on a note, line, picture, drawing or voice note, or hold a folder, and the bar at the bottom becomes a bin. Undo brings it back.
- **Grid or list,** with the note you edited last on top of its section, or sorted by date created, oldest edit, title or color. Hold and drag a note to move it within its section. Manual keeps an order of your own.
- **Filters** for checklists, reminders, overdue notes, pictures, voice notes and color.
- **Select several notes** to pin, color, move, share or delete them together, also in search results. Drag one of them to the bin and all of them go, after a question.
- **Two halves on a tablet:** on a wide screen the board stays on the left and the open note stands beside it.
- **Undo** deleting, moving, pinning and coloring right away. Several deleted notes come back one by one.
- **Trash** keeps deleted notes for 7, 14, 30, 60 or 90 days. Read them, search them, or select several before you restore or delete them. A restored note goes back to its folder.

### Search

- **On the board:** type several words in any order, and a note is found when all of them are in its title or text. It opens at the first match, with every match lit up.
- **Forgiving:** capitals, accents and vowel marks of Latin and Arabic letters don't matter, and neither does the keyboard you typed Urdu or Arabic on. Other scripts are compared letter by letter, with their vowel signs. Digits are found in every script: `2027` finds `۲۰۲۷`.
- **Voice notes** are found by typing "voice note".
- **Find in note** follows the same rules, with a count and arrows to jump between the matches.
- **The text of locked notes is never searched.**

### Capture

- **Quick Capture** opens a small sheet over whatever you're doing, with color, line type and folder. Your draft is kept, encrypted, until you save or discard it.
- **Start it from anywhere:** the Quick Settings tile, the app icon's shortcut, the + on a widget, the share menu of any app, or the menu that appears when you select text. All of them are called `New note`.
- **Add to a note:** what you write or share goes to the end of a note you already have, instead of a new one.
- **Lists you share** arrive as real bullets, numbers and checkboxes.
- **Text files:** open or share `.txt` and `.md` files. In Markdown, the first heading becomes the title, and headings, lists, indented rows and ticks are kept.

### Widgets

- **Note widget:** one note on your home screen. Tick its checkboxes without opening the app.
- **Board widget:** your board, or a single folder, on the home screen, with checklist counts and a tap to the rest in PaperTabs.
- **Each widget has its own look:** system, light or dark, with 60–100% background opacity.
- **Locked notes never appear on a widget.** With app lock on, only a note you picked after unlocking is shown.

### Remind and expire

- **Reminders at the exact time,** once, daily, on weekdays, weekly, monthly, yearly or every few hours, days or weeks.
- **Snooze** for 15 minutes or 1 hour, or mark as done, right from the notification.
- **An overdue reminder stays visible** on the note and in the list until you mark it as done, also when notifications were off. A repeating one moves on to its next time as soon as it rings.
- **Keep a list in your notifications:** a shopping list stays there with its open boxes, and a button ticks the first one after the phone is unlocked. Ticked everything? It goes by itself. It isn't shown on the lock screen.
- **When your time zone changes,** PaperTabs asks once whether your reminders follow it.
- **Self-destruct:** a note deletes itself after 15 minutes, 1 hour, 24 hours, 7 days or at any date and time you pick, and burns away from its edges if you are watching.
- **A warning first,** with a button to keep the note. You choose how long before, or turn it off.
- **One list** of all active reminders and timers.

### Lock and hide

- **App lock** with fingerprint, face, or your phone's PIN, pattern or password. You turn it on yourself, at the first start or in Settings. It locks again immediately, after 1 or 5 minutes, or when the screen turns off, as you choose. With a later lock, the board's menu has Lock now.
- **Lock single notes.** A locked note has its own second key. Its text is hidden the moment you lock it, and again when you leave the app or the screen turns off.
- **Hidden titles:** by default, the title of a locked note stays out of the board, search and notifications.
- **Lowering the protection asks for you first:** turning a lock or the screenshot block off, or locking later, needs your fingerprint, face or PIN.
- **Screenshots and screen recording are blocked** by default, and other apps can't draw over PaperTabs.
- **Private keyboard:** asks your keyboard not to learn what you type. Locked notes always ask for it.
- **Text copied from a locked note, and a copied backup passphrase,** are marked as private and cleared from the clipboard after a minute.

### Back up, import and share

- **Encrypted backups** (`.ptabs`) of your notes, pictures, drawings, voice notes, folders and settings, protected by a passphrase. Each backup asks: with pictures, drawings and voice notes (up to 2 GB of them) or text only. Each one is checked after writing, and PaperTabs then shows its file name.
- **Strong passphrases:** PaperTabs can suggest one, and refuses those that are easy to guess.
- **A reminder to back up,** every week or month if you like, as a small card on the board. Settings always shows the date of your last backup and what it left out.
- **Look before you restore:** PaperTabs shows what is in a backup, whether pictures or locked notes are missing from it, and can add only what you don't have. It never lowers the protection on your phone, and locked notes stay locked.
- **From Google Keep:** choose the `.zip` file from Google Takeout. Titles, text, checklists, pictures, recordings, colors, pins and dates come along, and labels become folders. It all happens on your phone.
- **Export** one note as Markdown or plain text, or all of them as a Markdown `.zip` with your folders. A note with pictures, drawings or voice notes asks whether to take them along. Drawings can go as SVG, PDF or PNG, voice notes as AAC.
- **Share** a note as text or as a picture (PNG) that looks like the note, or copy it as text. Several chosen notes go as one text or as a Markdown `.zip`. Locked ones are left out of both.
- **Nothing is given up quietly:** if a locked note can never be opened again, PaperTabs offers to back up all the others and says how many are missing. A damaged notes file is never deleted. You can save it and start again with your backup.
- **Clear all data** erases everything PaperTabs keeps on your phone, after your screen lock (if you have one), a list of what goes, the offer of a backup and typing the word ERASE.

### Make it yours

- **Warm light and warm dark themes.** A new installation follows your phone, and you can fix either one in Settings.
- **Three fonts:** Comic Neue, Plus Jakarta Sans and Caveat, with a matching font for Urdu and Arabic.
- **Six app icon colors.**
- **Haptic feedback** when you tick, move or save something, which you can turn off.
- **A first start in seven moving pictures** shows what fits in a note, dragging, widgets, app lock and backups. Pick your theme and font on the way, or bring back a backup.
- **If PaperTabs stopped:** a list in Settings shows when and why the app closed unexpectedly. It holds no note text and goes nowhere unless you share it.
- **A quiet reminder to update:** PaperTabs can't look for updates itself. When a version is about three months old, the board says so once, with a link you can open.

### Accessibility and keyboards

- **TalkBack** names every button, reads ticks and states, and moves notes, lines and folders without dragging.
- **Readable:** text keeps enough contrast on every note color in both themes, and layouts follow your font size.
- **Calm:** "Remove animations" in Android is respected everywhere.
- **Hard keyboards:**

| Keys | What they do |
| --- | --- |
| `Ctrl` + `N` | New note, on the board |
| `Ctrl` + `F` | Search on the board, or find in the open note |
| `Ctrl` + `Z`, `Ctrl` + `Shift` + `Z` or `Ctrl` + `Y` | Undo, redo in a note |
| `Ctrl` + `Enter` | The main button of a sheet, and Save in Quick Capture |
| `Tab` and `Enter` on the board | Go from note to note and open one |
| `Tab`, `Shift` + `Tab` and the arrows in a note | Run through the whole note |
| `Esc` | Back |

## Security and privacy

PaperTabs works offline by design. It declares no network permission, so the app itself cannot send notes, metadata or telemetry anywhere.

- **No network access:** `INTERNET` and `ACCESS_NETWORK_STATE` are removed from the merged manifest, and the build fails if the finished APK has them. System cloud backups (`allowBackup`) are disabled.
- **A vault for everything you write:** titles, lines, folder names and every detail of a note (color, folder, order, times, reminders, ticks) are encrypted at rest with three stacked ciphers (`XChaCha20-Poly1305`, `Serpent-256-GCM`, `AES-256-GCM`) under a random key that only the Android Keystore can unwrap (StrongBox when available).
- **Pictures, drawings and voice notes** are single files, each encrypted with `ChaCha20-Poly1305` inside `AES-256-GCM` under a key of its own. A recording is never written to storage unencrypted.
- **Locked notes** are encrypted a second time under a key that opens only after you verify with your phone's screen lock.
- **Backups** use Argon2id (`t=3`, `64 MiB`, `p=1`) and `XChaCha20-Poly1305` → `AES-256-GCM`, and are decrypted again after export to check them.
- **Screen protection** (`FLAG_SECURE`) is on by default.

[SECURITY.md](SECURITY.md) has the whole design, **what is not protected**, and how to report a vulnerability.

## File formats

| File | What it is | Encrypted | Opens in |
| --- | --- | --- | --- |
| `.ptabs` | Backup of everything except Trash | Always, with your passphrase | PaperTabs |
| `.ptdraw` | One drawing that stays changeable | Only if you set a passphrase | PaperTabs 0.1.12 or newer |
| `.md`, `.txt` | One note | No | Any text editor |
| `.zip` | Notes as Markdown with their folders, and pictures, drawings and recordings if you want them | No | Any file manager |
| `.png`, `.pdf`, `.svg` | A note as a picture (PNG), or a drawing | No | Any viewer |
| `.aac` | A voice note | No | Any audio player |

What older versions can open is written in [SECURITY.md](SECURITY.md#which-version-opens-what).

## Known limitations

- The interface is in English only. It can't be translated yet.
- The number of notes, folders and lines, and roughly how long each text is, can be seen in the database without decrypting it. So can which lines belong together, the order in which notes were made, and the color and time of a Quick Capture draft. See [SECURITY.md](SECURITY.md#what-is-not-protected).
- Exports and shares, pictures, drawings and voice notes included, are not encrypted. Only `.ptabs` backups and `.ptdraw` drawings with a passphrase are.
- There is no sync between phones and no automatic backup. Notes in Trash are not part of a backup.
- Search and Find in note do not look at text on a drawing board.
- A shape is guessed from your line, and the guess can be wrong.
- PDF and PNG do not keep the finest details of a drawing that was zoomed in very far. SVG keeps more, but not every app can show it.
- What you copy on a drawing board is forgotten when you leave the app.
- The part you erase from a shape or a filled color is only hidden. Someone who gets the drawing as a PaperTabs file still has all of it.
- Rows can be indented by one step, not more. PaperTabs 0.1.12 and older restore a backup with headings and indented rows, but show them as ordinary rows.
- A moving picture (GIF) keeps its first frame.
- Voice notes are not turned into text. One recording lasts 6 hours at most.
- Added audio files are saved again in one channel.
- From Google Keep, notes in its trash are left out, and only the first label of a note becomes its folder.

## Permissions

PaperTabs asks you for two permissions, and only when you use what needs them: notifications and the microphone. The rest is granted by Android at install.

| Permission | Purpose |
| --- | --- |
| `POST_NOTIFICATIONS` | Show note reminders, self-destruct alerts and lists you keep in your notifications. Asked when you first use one of them |
| `RECORD_AUDIO` | Record voice notes. Asked at your first recording. Android shows its microphone sign the whole time |
| `USE_EXACT_ALARM` | Deliver reminders and self-destruct timers on time |
| `RECEIVE_BOOT_COMPLETED` | Set active reminders again after a restart of the phone |
| `USE_BIOMETRIC` | Fingerprint or face unlock for the optional app and note locks |
| `HIDE_OVERLAY_WINDOWS` | Hides other apps' bubbles and overlays while PaperTabs is open, so nothing can cover its buttons |
| `WAKE_LOCK` | Lets widget updates finish in the background (added by WorkManager, used by the widgets), and turns the screen off while you hold a voice note to your ear |
| `FOREGROUND_SERVICE` | Lets a backup, a restore, a recording or a voice note go on after you leave the app. It stops as soon as that is done |
| `FOREGROUND_SERVICE_MICROPHONE` | Lets a recording you started go on when you leave the app or turn the screen off |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Lets a voice note play on after you leave the app |
| `MODIFY_AUDIO_SETTINGS` | Moves the sound to the earpiece when you hold the phone to your ear |
| `USE_FINGERPRINT` | Added by the Biometric library for older Android versions. Not used on Android 13 and newer |
| `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | The app's own permission, added by AndroidX. It keeps other apps from sending messages to parts of PaperTabs that are only meant for itself |

The build fails if the finished APK asks for any permission that isn't in this table.

## Install and update

1. Download the latest APK from [papertabs.liecosys.xyz](https://papertabs.liecosys.xyz/releases/) or this repository's [Releases](https://github.com/LIECOSYS-TECH/PaperTabs/releases) page.
2. [Check it](#verify-a-download) if you like.
3. Open it. The first time, Android asks you to allow installs from your browser or file manager.

To update, install the new APK over the old one. Your notes stay. A fresh `.ptabs` backup beforehand is always a good idea. Each release lists what changed, and so does [CHANGELOG.md](CHANGELOG.md).

v0.1.1 is the last version for Android 8 to 12. It stays available on the Releases page, and a `.ptabs` backup made with it can be restored on a newer phone.

## Verify a download

**The signature.** Every release is signed with the same key. Run `apksigner` from the Android SDK build-tools:

```bash
apksigner verify --print-certs PaperTabs-vX.Y.Z.apk
```

The line that ends in `certificate SHA-256 digest` must read:

`75364f733540dd569791773f444bab1d2385b25f3f1824811879b4579a0c8d1c`

If it doesn't match, don't install the APK. Each release's notes show the same value.

**The origin.** Release APKs are built and published by this repository's public GitHub Actions workflows. From v0.1.2 on, this shows that they made the file:

```bash
gh attestation verify PaperTabs-vX.Y.Z.apk --repo LIECOSYS-TECH/PaperTabs
```

Up to v0.1.5 the files end in `-release.apk`.

## Build from source

You may build PaperTabs for yourself. The [license](LICENSE.md) says what else is allowed.

| | |
| --- | --- |
| **JDK** | 21 |
| **Android SDK** | `compileSdk` 37 (minor 2), `targetSdk` 36, `minSdk` 33 |
| **Toolchain** | Android Gradle Plugin `9.5.3`, Kotlin `2.5.0`, KSP `2.3.15`, Gradle `9.9.4` |
| **Git** | `2.29` or newer (this repository uses the **SHA-256** object format) |

```bash
./gradlew assembleDebug       # the app
./gradlew testDebugUnitTest   # the tests, on your computer, no phone needed
```

A build you make yourself calls itself version 0.1.0 (1). Only the release workflow sets the real version. Every downloaded library is checked against `gradle/verification-metadata.xml`.

## License and credits

- **License:** [LICENSE.md](LICENSE.md), source-available (Copyright © 2026-present [LIECOSYS](https://liecosys.xyz)). This is not an open-source license. Any person may install and use the official releases for any purpose, including their own paid work. You may view, audit and compile the code for personal use. Rolling the app out in a company, redistributing it, and any commercial use of its code, design or assets need permission first.
- **Terms and privacy:** PaperTabs is covered by its [Terms](https://papertabs.liecosys.xyz/legal/#terms), [Privacy Policy](https://papertabs.liecosys.xyz/legal/#privacy) and [Acceptable Use Policy](https://papertabs.liecosys.xyz/legal/#aup). LICENSE.md covers the source code.
- **Third-party notices:** [CREDITS.md](CREDITS.md). Open-source libraries (AndroidX, Jetpack Compose, Room, Glance, Kotlin, Kotlinx Coroutines, Bouncy Castle), Lucide icons (`ISC` and `MIT`) and bundled fonts (`SIL OFL 1.1`) remain under their own licenses. The full texts are also in the app, under About.
- **Issues and feedback:** [CONTRIBUTING.md](CONTRIBUTING.md). Bug reports and ideas are welcome, pull requests are not accepted. The [code of conduct](CODE_OF_CONDUCT.md) applies.

## Contact

Put "PaperTabs" in the subject of an email.

| For | Write to |
| --- | --- |
| Help, bugs and ideas | [support@liecosys.xyz](mailto:support@liecosys.xyz?subject=PaperTabs%20help), or open a [GitHub issue](https://github.com/LIECOSYS-TECH/PaperTabs/issues) |
| Security vulnerabilities | [security@liecosys.xyz](mailto:security@liecosys.xyz?subject=PaperTabs%20security%20report), or privately through the repository's **Security** tab. Never as a public issue |
| Privacy | [privacy@liecosys.xyz](mailto:privacy@liecosys.xyz?subject=PaperTabs%20privacy) |
| License and permission requests | [legal@liecosys.xyz](mailto:legal@liecosys.xyz?subject=PaperTabs%20license) |

Email is not end-to-end encrypted. Never send real note contents or backup files.
