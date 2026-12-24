# Gerin Chat

<p align="center">
  <img src="store/logo.png" alt="Gerin Chat logo" width="240">
</p>

Gerin Chat is a decentralized, anonymous I2P chat application for Android with
Gerin integration and end-to-end encryption. It is the **Official Gerin app
channel** for Android, distinct from the Gerin web interface. Chats have no
central company server, registration, or chat cloud.

[![Download the latest release](https://img.shields.io/github/v/release/Jerry256254/GerinChat?label=Download&style=for-the-badge&color=C8282B)](https://github.com/Jerry256254/GerinChat/releases/latest)

**[Download the latest release](https://github.com/Jerry256254/GerinChat/releases/latest)**
— no registration, no store, just one file to download (one universal APK that
works on ordinary phones, with no architecture selection). Allow installation
from unknown sources on the phone; the app is not on Play Store.

Current release metadata: versionName **0.46.27**, versionCode **80**.
The applicationId is `cz.kuclab.gerinchat`; the Kotlin namespace remains
`cz.kuclab.hertzchat`.

## Migration from Hertz Chat

Version 0.44.0 uses a new applicationId, so Android treats Gerin Chat as a
separate installation rather than an in-place update of Hertz Chat. Export the
sensitive identity QR from the old app's profile and import it only on a fresh,
database-free Gerin Chat installation. Old chats, sessions and prekeys are not
mixed into the new installation; keep the old app until you have verified the
QR migration.

## Features

- **A local network with no servers** — when both devices are on the same Wi-Fi
  or hotspot, they find each other through mDNS (the same mechanism used by
  printers) and connect directly by IP address. This path needs no I2P,
  bootstrap, or infrastructure and works even without internet. The app uses it
  automatically whenever it is available.
- **Decentralized connections over I2P** — two devices find and connect through
  the public [I2P](https://geti2p.net/) network (each device opens its own
  "destination", the I2P equivalent of an address). I2P is free, decentralized,
  not owned by anyone, and requires no account or registration. It also handles
  NAT/router traversal and hides each party's real IP address from the other.
  Volunteer I2P routers carry the traffic; this is not a central Gerin Chat
  server, and message content remains end-to-end encrypted. The router runs
  inside the app as Java code, not as a separate process. I2P speed and
  availability therefore cannot be guaranteed at the level of centralized
  messengers.
- **End-to-end encrypted** — text, images, videos, and voice messages are
  encrypted with the Signal Protocol (X3DH + Double Ratchet). Media also has its
  own one-time key delivered over the same encrypted path, so it can be
  transferred in chunks without unnecessarily loading the ratchet.
- **Messages are retried** — when the recipient is unavailable, the message
  stays stored on the sender's device and the app uses limited concurrent
  sending with progressively longer intervals. Actual delivery depends on both
  devices, the network, and I2P.
- **No read receipts** — opening a conversation never notifies the other party.
  Legacy delivered/read database values remain only for wire compatibility and
  are not shown. Only active pending/sending work displays a progress spinner;
  unread watermarks and badges stay local.
- **Media gallery** — all photos and videos from a conversation in one place,
  with swipe browsing, pinch/double-tap zoom, video thumbnails and a player, and
  a one-tap download for every attachment.
- **Camera, editor, and bulk attachments** — take photos directly from chat,
  crop/draw/apply mosaics in the editor, and select multiple photos or files at
  once. Text and multiple attachments form one logical message with a gallery
  and shared delivery state; transfers use a limited pool of two concurrent
  tasks.
- **Photo quality defaults** — new installs default to **BALANCED** photo
  quality. Existing explicit ORIGINAL, HIGH, or BALANCED choices remain intact.
- **Hold-to-record voice messages** — recording lasts only while the button is
  held, followed by a preview where you can listen, send, or delete and retry.
- **Built-in file viewer** — text, Markdown, and PDF open directly in the app,
  without downloading or leaving the device.
- **Conversation search and chat cleanup** — find a word, sentence, or phrase
  with links to occurrences; clear history locally without deleting the contact.
- **Profile photos** — your own and your contacts', transferred as encrypted
  media like other attachments.
- **Automatic, zero-config ntfy wake-up** — wake-up pings are enabled
  automatically by default through ntfy (default `https://ntfy.sh`). Only empty
  wake-up pings are sent, never message or media content. The ntfy provider may
  see IP address, request timing, and random-topic metadata; the random topic is
  shared with contacts so they can wake you up. No server setup dialog is
  offered. Existing custom URLs remain honored in code, and the feature can be
  turned off. Background delivery remains subject to Android restrictions.
- **Identity without a phone number** — no phone number, e-mail, or Gerin Chat
  account is required. A new identity is a cryptographic key created only during
  fresh onboarding and stored on your device, with an optional nickname (or a
  randomly generated anonymous one). Reading an existing identity never
  generates a replacement.
- **Add contacts by ID, not by browsing strangers** — without a central
  directory there is no "see who is online" browsing. Instead, share your
  **Gerin ID** (QR code or text string) with a friend outside the app; they scan
  or paste it and send a friend request directly to your I2P address. Automatic
  acceptance of requests can be enabled in Settings.
- **Control reachability** — turning off **Be reachable** really stops the I2P
  network and background service when you do not want to be available; no app
  silently keeps running and consuming extra battery.
- **Update checks inside the app** — Settings can check GitHub for the latest
  version and offer the download directly.
- **Chat management** — pin chats, block users, and keep message history
  encrypted on disk (SQLCipher, with a key tied to Android Keystore).
- **QR identity import on a fresh install** — you can export a sensitive
  identity QR code from an existing device, but import is intentionally
  restricted to a fresh, database-free install. This prevents old sessions and
  prekeys from being mixed with a new identity; identity reads never create a
  replacement.
- **Open-source Gerin Chat** — the application is available under MIT; external
  services such as Gerin have their own terms.
- **Gerin integration** — the **Official Gerin app channel** opens
  `https://heygerin.com/app/` in a retained Android WebView with origin-scoped
  localStorage/cookies, multi-file uploads, and explicit camera/microphone
  permissions. Gerin is not a local model or part of the E2E chats: text,
  sign-in data, and files you submit are processed by Gerin's servers and any
  embedded providers. WebView data can be explicitly cleared in Gerin. No
  background push behavior is promised for the WebView integration; Gerin
  notifications are separate from Gerin Chat message notifications.
- **Group chats** — each member receives the message separately encrypted with
  their own key (there is no shared group key); the app automatically arranges
  mutual friendship between members who do not yet know each other.
- **@mentions** — mention people in groups, with name suggestions and a
  highlighted notification when you are mentioned.

## Version 0.46.12 highlights

- Mitigates a Compose 1.6.x IME race that could crash during drawing when the
  app was paused while a text-field keyboard was opening. `MainActivity` now
  force-clears Compose/view focus and hides the soft keyboard before the
  framework pause, closing the input session before later layout callbacks.
  Draft text is preserved.

## Version 0.46.11 highlights

- Fixes the I2P connection status becoming illegible: its glass chrome is now a
  sibling of the Haze source, so only the content behind the banner is blurred
  and the status text stays sharp. The list reserves the measured banner height
  instead of letting the floating status cover its first row.

## Version 0.46.10 highlights

- Restores the uniform 12-second send timeout on reused, mutex-winner and fresh
  sockets. Interactive payloads no longer redial after the shorter 4-second
  cached-socket timeout introduced in 0.46.7.
- Transient results now use compact glass pills below the top bar instead of
  bottom snackbars over the composer. In-layout screens use bounded Haze blur;
  Gerin WebView and the separate fullscreen media window use bounded internal
  blur without blurring or dimming their surroundings.
- Media download results are mirrored into the fullscreen viewer, contact
  request info uses the same glass host, and the persistent I2P status card is
  compacted into the shared glass material.

## Version 0.46.9 highlights

- Fullscreen photo chrome (close, page counter and download) now uses the shared
  Haze glass blur. Each photo owns its blur state and chrome follows the settled
  page; mixed video pages keep the static scrim and PlayerView never enters Haze.
- Blocked contacts remain on Home as well as in Contacts, sorted to the bottom
  with shared diagonal hatching, a gray strikethrough nickname and direct Unblock.
  Blocked rows cannot be opened, pinned or badged and stay out of group creation
  and incoming friend requests.

## Version 0.46.8 highlights

- Active and blocked contacts share one searchable Contacts list and one stable
  key space. Blocked rows stay visible with a gray strikethrough nickname and
  an explicit Unblock action; group creation still uses active contacts only.
- Settings has one consistent section rhythm, no repeated header/row icons,
  full-width media/update actions, a blocked-users entry, and a confirmed,
  disabled-at-zero Clear downloaded media action.
- The photo editor uses the shared bounded internal glass blur and neutral
  controls. The file viewer lets text scroll beneath its glass bar and adds a
  frosted PDF page-control island without applying Haze to external surfaces.

## Version 0.46.7 highlights

- Message notifications open the exact conversation and message, including a
  cold start or a tap while another screen is open.
- Reading visible messages dismisses only their notifications; unread badges
  use the full local history, count each attachment batch once, and no longer
  clear merely because a chat ViewModel exists.
- Scroll-down buttons snap immediately to the newest message. Stale cached
  sockets get a shorter interactive-payload timeout before redialing, while
  fresh connections and media chunks retain the full timeout and all
  identity/security gates remain unchanged.
- Read state remains local only; no peer read receipts were added.

## Version 0.46.6 highlights

- Replaces the ambient gradient with a flat dark background and removes the
  offline queued-message snackbar; pending messages use a shared circular
  sending indicator instead.
- Camera permission denial is handled without crashing, attachment remove
  controls are no longer clipped, and staged attachments leave the composer as
  soon as their batch is handed off while source files remain alive until IO
  completes.
- Contact details use shared grid-based ID/action and QR cards. Idle retry work
  backs off without skipping stale-transfer cleanup or event-driven flushes.
- Hardens friend-response validation, group authorization, media path handling
  and bounded incoming transfers following security review.

## Version 0.46.5 highlights

- Fresh onboarding starts the P2P service immediately, and every startup path
  shares the same identity/reachability gate with exception-safe service starts.
- Copy ID now places the complete Gerin ID JSON on the clipboard; unavailable
  IDs stay disabled instead of copying a partial or literal `null` payload.
- Profile QR payloads refresh after a committed nickname change, nickname writes
  run off the main thread, and push-topic creation is serialized.
- Open-thread notification tracking follows Compose visibility, so navigating
  to a file or another screen cannot leave the previous thread marked visible.

## Version 0.46.4 highlights

- Popup windows set neither Android `BLUR_BEHIND` nor `DIM_BEHIND`. Menus,
  dialogs and sheets use half-size `PixelCopy` activity snapshots, blurred only
  inside their own clipped glass bounds; content and the surrounding activity
  stay sharp and at their original brightness.
- A shared popup position provider aligns menu edges with their anchors, and
  profile, create-group and group-members layouts use compact shared geometry.

## Version 0.46.3 highlights

- Settings media and update rows use one spacing grid, content-width actions and
  aligned status icons instead of duplicated padding and half-width controls.
- The shared chat composer keeps a static resting edge while typing, with 40 dp
  visual action discs inside unchanged 48 dp touch targets and a 56 dp island.

## Version 0.46.2 highlights

- The shared language picker now wraps its value to the content and aligns it
  to the trailing edge instead of stretching a centered label across half the
  row. The same correction applies to Onboarding and Settings.

## Version 0.46.1 highlights

- The system-language choice is localized in every shipped locale instead of
  showing the hardcoded mixed label `Podle systému / System`. Onboarding and
  Settings share the same corrected picker, verified on an Android 14 emulator.

## Version 0.46.0 highlights

- Neutral transparent glass across menus, dialogs and sheets without dimming the
  content behind them, plus shared spacing, concentric radii and bounded,
  scrolling menu layouts.
- A permanent Gerin contact with the supplied mascot, manual pin/move support,
  block guards and a Close action that cannot be confused with WebView history.
- Space-efficient profile and contact-detail rows, generic ID copying and QR
  states that distinguish actual loading from a static unavailable result.
- Message status UI is limited to an active sending spinner. Voice messages use
  bounded discrete waveform bars, and batch media keeps concentric corners.
- Gerin invalidates stale asynchronous callbacks on disposal and newer
  navigation. APK packaging no longer deletes files behind AGP's incremental
  state; publication uses a clean build and verifies the actual artifact.

## Design

Jetpack Compose and Material 3 share a transparent glass/blur system: one
surface, shape, color, icon, and motion token set for lists, messages, menus,
dialogs, sheets, and the composer. The app is **dark-only**, with background
`#0C0C0D`, action red `#C8282B`, and transparent blur surfaces. Light and system
themes are not selectable. Reduced-motion behavior and a readable fallback for
Android versions without real-time blur are retained.

## Build from source

You need JDK 17, Android SDK platform 34 and build-tools 34.0.0, plus the
side-by-side NDK `26.1.10909125` for `llvm-strip`. The Gradle wrapper is
included in the repository. Release packaging strips native debug sections.
Publication builds start from `clean`, then verify the APK's ZIP entries and
signature; package tasks never delete the previous APK behind AGP's incremental
state.

```bash
./gradlew assembleDebug
```

The resulting package is in `app/build/outputs/apk/debug/`.

For a signed release candidate, run `./gradlew clean testDebugUnitTest
assembleRelease`, then verify the APK content and signature before publishing.

For release signing, the keystore password is no longer stored in the
repository. Set `HERTZ_KEYSTORE_PASSWORD` as an environment variable or Gradle
property, or `hertz.keystore.password` in gitignored `local.properties`. These
legacy internal signing names are intentionally unchanged. A release task
without the keystore or password fails instead of silently producing an unsigned APK. Treat
the old password previously present in Git history as compromised; removing it
from the current file does not change history.

## Technologies

Kotlin, Jetpack Compose, Signal Protocol (`libsignal-android`) for E2E
encryption, embedded I2P router (`net.i2p:router`) for decentralized P2P,
Room/SQLCipher for local storage, and Haze plus bounded PixelCopy overlay blur
for the glass UI.

## License

[MIT](LICENSE)
