Privacy Policy of Gerin Chat

Gerin Chat is a decentralized anonymous I2P chat application with Gerin
integration and end-to-end encryption.

1. Data on the device
The chat database is encrypted SQLCipher with a key bound to Android Keystore.
Android app backup is turned off. Drafts and settings are stored in private
SharedPreferences; drafts are not part of the encrypted chat database. Sent
content is end-to-end encrypted with the Signal Protocol.

The migration QR code contains sensitive identity data including the private
key. Anyone who obtains it can use the identity. Only share it with a trusted
device. A new identity is created only during the first setup; reading a stored
identity never generates a replacement. Importing an identity from a QR code is
intentionally limited to a clean install without a database, so that old
sessions and prekeys are not mixed with the new identity.

2. Local network and I2P
On the same Wi-Fi, devices can connect directly via mDNS and a local IP
address. Over the internet, traffic is relayed by volunteer I2P routers. They
process network metadata, but message and media content is additionally
end-to-end encrypted. A Gerin ID contains the I2P destination; share it only
with intended contacts. P2P speed cannot be guaranteed.

3. Wake-up via ntfy
Wake-up is automatic and zero-config; the default server is https://ntfy.sh.
Only empty wake-up signals are sent, without message or media content. The
ntfy server operator may see the IP address, request timing and the random
topic shared with contacts. No server setup dialog is offered; existing custom
URLs remain honored in code. The feature can be turned off. Not even ntfy
guarantees delivery under all Android background restrictions.

4. Gerin - integration in the official app channel
Gerin Chat is the official Gerin app channel (“Official Gerin app channel”),
not a web interface; it is not an exclusive way to communicate with Gerin. The
integration opens https://heygerin.com/app/ in a WebView. It is not a local
model or part of the encrypted Gerin Chat chats. Web requests, credentials,
texts, files and other content entered into Gerin are processed by Gerin’s
servers and embedded providers. Their own policies apply. When signing in with
Google, Google also processes data.

The WebView keeps cookies, localStorage and cache per website origin so that
sign-in and settings persist. It supports uploading multiple files. In Gerin,
the WebView web data can be explicitly cleared; Google sign-in cookies are
deleted as well. Downloads use DownloadManager into app storage and pass the
request cookie. Camera and microphone require separate consent and a system
permission. The WebView integration does not promise background push delivery;
Gerin notifications are not Gerin Chat message notifications.

5. Updates and external links
Update checks contact GitHub (https://github.com/Jerry256254/GerinChat) and the
download server listed there. External links open in an external browser.
These services process technical data according to their own policies.

6. Reachability and deletion
Turning off “Be reachable” stops background listening and P2P wake-up. Pending
messages may remain incomplete until you turn reachability back on. History and
media can be deleted locally; Gerin web data is deleted separately, directly in
Gerin.