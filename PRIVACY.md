# Gerin Chat Privacy Policy

Gerin Chat is a decentralized, anonymous I2P chat application with Gerin
integration and end-to-end encryption.

## 1. Message data and identity

Gerin Chat has no central company server on which it stores your messages,
contacts, or media. The chat database on the device is encrypted with SQLCipher,
using a key tied to Android Keystore. Android app backup is disabled
(`allowBackup=false`).

Draft messages and settings are in the app's private storage
(SharedPreferences). Drafts are not part of the encrypted chat database; they
are protected by Android's sandbox and permissions, not by separate app-level
encryption. Content you send to contacts is end-to-end encrypted with the
Signal Protocol.

An identity is a cryptographic key on the device; Gerin Chat does not require a
phone number or e-mail. A new identity is created only during fresh onboarding. Reading an existing identity never generates a replacement.
A migration QR code contains sensitive identity data, including the private
key. Anyone who obtains it can use the identity, so share it only with a trusted
device and keep it away from unauthorized people. QR identity import is
intentionally restricted to a fresh, database-free install so old sessions and
prekeys cannot be mixed with a new identity.

## 2. P2P connections, local networks, and I2P

- On the same Wi-Fi/hotspot, devices can find each other through mDNS and
  connect directly. A contact on the local network can then see your local IP
  address.
- Internet connections use the decentralized [I2P](https://geti2p.net/)
  network. Volunteer I2P routers carry the traffic; this is not a central
  Gerin Chat server. Routers process network traffic and metadata needed for
  routing, but message and media content is additionally end-to-end encrypted
  with the Signal Protocol.
- A **Gerin ID** contains the information needed to establish a connection,
  including the I2P destination. Send it only to people you want to communicate
  with.

P2P speed and availability depend on the local network, I2P, NAT, and the state
of both devices. The app therefore cannot guarantee the latency of common
centralized messengers.

## 3. Wake-up through ntfy

Wake-up is automatic and zero-config, enabled by default through ntfy; the
default server is `https://ntfy.sh`. Only empty wake-up pings are sent. Message
and media content is not sent to ntfy. The ntfy provider may nevertheless see
the IP address, request timing, and random-topic metadata used to deliver the
empty pings. The topic is shared with contacts so they can wake you up.

No server setup dialog is offered. Existing custom URLs remain honored in code,
and the feature can be turned off in Settings. ntfy also cannot guarantee
delivery under every Android background restriction.

## 4. Gerin integration and external web content

Gerin Chat is the **Official Gerin app channel**, an official application
channel rather than the Gerin web interface; this does not claim exclusivity or
that it is the only way to communicate with Gerin. The Gerin integration opens
`https://heygerin.com/app/` in an Android WebView. It is not a local model or
part of Gerin Chat's end-to-end encrypted chats.

When you use Gerin, web requests, sign-in credentials, text, files, and other
content you enter or upload are processed by Gerin's servers and any embedded
providers. Their own terms and privacy policies apply. If you choose Google
sign-in, Google also processes the relevant data. Connections to these services
are established only after you open Gerin.

The WebView stores cookies, localStorage, and cache separately by web origin so
that Gerin sign-in and settings persist. It supports multi-file uploads.
Camera/microphone access is granted to the web content only after explicit
consent and the corresponding system permission. Gerin web data can be
explicitly cleared in Gerin; cookies from any Google sign-in are cleared too.
Downloads from Gerin use Android DownloadManager into app-specific external
storage and pass the appropriate WebView cookie with the request.

No background push behavior is promised for the Android WebView integration;
Gerin notifications are not the same as Gerin Chat message notifications.

## 5. Updates and external links

Update checks contact GitHub at
`https://github.com/Jerry256254/GerinChat`; downloading a version connects to
the listed download server. External links open in an external browser. These
services may process technical data under their own policies.

## 6. Control over reachability and data

Turning off **Be reachable** stops background listening and P2P wake-up.
Messages waiting to be sent may remain unfinished until you enable
reachability again. Media and history can be deleted locally; Gerin web data is
cleared separately directly in Gerin.
