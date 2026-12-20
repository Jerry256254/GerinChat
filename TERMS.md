# Gerin Chat Terms of Use

## 1. Nature of the application

Gerin Chat is a decentralized, anonymous I2P chat application with Gerin
integration and end-to-end encryption. It is the **Official Gerin app channel**,
an official application channel rather than the Gerin web interface. This does
not claim exclusivity or that it is the only way to communicate with Gerin.
Gerin Chat does not operate a central company server for storing or reading
your messages. Connections happen directly on a local network or through the
public I2P network, whose volunteer routers carry encrypted network traffic.
The availability and speed of that network are not guaranteed.

## 2. Identity and account

Gerin Chat does not require registration through a phone number, e-mail, or
other personal identification. An identity is a cryptographic key stored on the
device. A new identity is created only during fresh onboarding; reading an existing identity never generates a replacement. QR
identity import is intentionally restricted to a fresh, database-free install
so old sessions and prekeys cannot be mixed with a new identity. You are
responsible for its backup, migration, and QR-code protection; see
[PRIVACY.md](PRIVACY.md).

## 3. Responsibility for content

You are responsible for the content you send and for having the right to share
files and media. The author of Gerin Chat does not operate central moderation
of P2P conversations and has no access to their end-to-end encrypted content.
You may not use the application to violate the law or the rights of others.

## 4. Gerin and other external services

The **Official Gerin app channel** integrates `https://heygerin.com/app/` in an
Android WebView; it is not merely the Gerin web interface. Web content,
availability, data processing, sign-in, uploads, and any notifications are
governed by the terms of their providers, not by these terms. The WebView uses
origin-scoped localStorage/cookies, supports uploads, and requires explicit
permission for camera/microphone access. No background push behavior is
promised for the WebView integration.

The same applies to automatic, zero-config ntfy wake-up (default
`https://ntfy.sh`; only empty pings, with provider metadata as described in the
privacy policy), GitHub update checks at
`https://github.com/Jerry256254/GerinChat`, Google sign-in, and external links.
No ntfy server setup dialog is offered; existing custom URLs remain honored in
code. By using these features, you acknowledge the separate data processing
described in the privacy policy.

## 5. Group chats

A group is technically a set of individual 1:1 encrypted connections. A message
is encrypted and sent separately to each member with that member's own key;
there is no shared group key. Membership and automatic friend requests between
members can be influenced by the user in Settings and group management.

## 6. Open source

Gerin Chat is open-source software distributed under the [MIT](LICENSE)
license. Its source code is publicly available for audit at
`https://github.com/Jerry256254/GerinChat`. External services such as Gerin,
I2P, ntfy, and GitHub have their own licenses and terms.

## 7. Security notice

The application uses X3DH and Double Ratchet, SQLCipher, and Android Keystore,
but no software is absolutely unbreakable. You are responsible for securing
your device, system permissions, and shared identity QR codes.

## 8. Changes to these terms

These terms may change in future versions. The current wording is part of the
source code in this repository, and a simplified text is available directly in
the app.
