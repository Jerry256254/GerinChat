Terms of Use of Gerin Chat

1. Nature of the application
Gerin Chat is a decentralized anonymous I2P chat application with Gerin
integration and end-to-end encryption. It is the official Gerin app channel
(“Official Gerin app channel”), not a web interface; it is neither an exclusive
nor the only possible way to communicate with Gerin. It has no central company
server for storing or reading messages. Connections run directly on the local
network or through the public I2P network, whose volunteer routers relay
encrypted traffic. Network availability and speed are not guaranteed.

2. Identity and account
Gerin Chat does not require a phone number or e-mail. An identity is a
cryptographic key on the device. A new identity is created only during the
first setup; reading a stored identity never generates a replacement. Importing
an identity from a QR code is intentionally limited to a clean install without
a database, so that old sessions and prekeys are not mixed with the new
identity. The user is responsible for backup, migration and protection of the
QR code.

3. Responsibility for content
The user is responsible for the content they send and for the right to share
files and media. The author does not run central moderation of P2P
conversations and has no access to their end-to-end encrypted content.

4. Gerin and external services
The Gerin integration in the official Gerin Chat app channel opens
https://heygerin.com/app/ in an Android WebView with origin-scoped
localStorage/cookies, file uploads and explicit permissions. Content, sign-in,
data processing, uploaded files and notifications are governed by the terms of
the operators of these services. The same applies to automatic zero-config
ntfy wake-up (default https://ntfy.sh; existing custom URLs remain honored,
with no server setup dialog), GitHub updates, Google sign-in and external
links.

5. Group chats
A group is a set of individual 1:1 encrypted connections. A message is
encrypted and sent separately to each member with their own key, without a
shared group key.

6. Open source
Gerin Chat is open source under the MIT license. External services have their
own licenses and terms.

7. Security
The application uses X3DH, Double Ratchet, SQLCipher and Android Keystore, but
no software is absolutely unbreakable. The user is responsible for securing
the device, permissions and identity QR codes.

8. Changes to the terms
The current wording is in the project repository and may change in future
versions.