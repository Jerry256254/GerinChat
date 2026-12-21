Datenschutzerklärung von Gerin Chat

Gerin Chat ist eine dezentrale, anonyme I2P-Chat-Anwendung mit Gerin-Integration
und Ende-zu-Ende-Verschlüsselung.

1. Daten auf dem Gerät
Die Chat-Datenbank ist eine verschlüsselte SQLCipher-Datenbank mit einem an den
Android Keystore gebundenen Schlüssel. Das Android-App-Backup ist ausgeschaltet.
Entwürfe und Einstellungen liegen in privaten SharedPreferences; Entwürfe sind
kein Teil der verschlüsselten Chat-Datenbank. Gesendete Inhalte sind mit dem
Signal-Protokoll Ende-zu-Ende-verschlüsselt.

Der Migrations-QR-Code enthält sensible Identitätsdaten einschließlich des
privaten Schlüssels. Wer ihn erlangt, kann die Identität verwenden. Teile ihn
daher nur mit einem vertrauenswürdigen Gerät. Eine neue Identität wird nur bei
der Ersteinrichtung erstellt; das Lesen einer gespeicherten Identität erzeugt
niemals einen Ersatz. Der Import einer Identität per QR-Code ist absichtlich
auf eine saubere Installation ohne Datenbank beschränkt, damit alte Sitzungen
und Prekeys nicht mit der neuen Identität vermischt werden.

2. Lokales Netz und I2P
Im selben WLAN können sich Geräte direkt über mDNS und eine lokale IP-Adresse
verbinden. Über das Internet leiten freiwillige I2P-Router den Verkehr
weiter. Sie verarbeiten Netzwerk-Metadaten, der Inhalt von Nachrichten und
Medien ist zusätzlich Ende-zu-Ende-verschlüsselt. Eine Gerin-ID enthält die
I2P-Destination; teile sie nur mit geplanten Kontakten. Die P2P-Geschwindigkeit
ist nicht garantiert.

3. Aufwecken über ntfy
Das Aufwecken ist automatisch und ohne Konfiguration; der Standardserver ist
https://ntfy.sh. Es werden nur leere Aufweck-Signale ohne Nachrichten- oder
Medieninhalt gesendet. Der Betreiber des ntfy-Servers kann IP-Adresse,
Zeitpunkt der Anfragen und das zufällige, mit Kontakten geteilte Topic sehen.
Es wird kein Dialog zur Server-Einrichtung angeboten; vorhandene eigene URLs
bleiben im Code respektiert. Die Funktion kann ausgeschaltet werden. Auch ntfy
garantiert keine Zustellung unter allen Android-Hintergrundbeschränkungen.

4. Gerin - Integration im offiziellen App-Kanal
Gerin Chat ist der offizielle Gerin-App-Kanal („Official Gerin app channel“),
keine Weboberfläche; es ist kein exklusiver Weg, mit Gerin zu kommunizieren.
Die Integration öffnet https://heygerin.com/app/ in einer WebView. Es ist kein
lokales Modell und kein Teil der verschlüsselten Gerin-Chat-Chats.
Webanfragen, Anmeldedaten, Texte, Dateien und andere in Gerin eingegebene
Inhalte werden von den Gerin-Servern und eingebetteten Anbietern verarbeitet.
Es gelten deren eigene Richtlinien. Bei der Anmeldung über Google verarbeitet
auch Google Daten.

Die WebView behält Cookies, localStorage und Cache pro Website-Herkunft, damit
Anmeldung und Einstellungen erhalten bleiben. Sie unterstützt das Hochladen
mehrerer Dateien. In Gerin können die WebView-Webdaten explizit gelöscht
werden; dabei werden auch die Cookies der Google-Anmeldung entfernt. Downloads
verwenden den DownloadManager in den App-Speicher und reichen das Cookie der
Anfrage weiter. Kamera und Mikrofon erfordern eine separate Einwilligung und
eine Systemberechtigung. Die WebView-Integration verspricht keine
Push-Zustellung im Hintergrund; Gerin-Benachrichtigungen sind keine
Nachrichten-Benachrichtigungen von Gerin Chat.

5. Updates und externe Links
Die Update-Prüfung kontaktiert GitHub (https://github.com/Jerry256254/GerinChat)
und den dort genannten Download-Server. Externe Links öffnen sich im externen
Browser. Diese Dienste verarbeiten technische Daten nach eigenen Richtlinien.

6. Erreichbarkeit und Löschen
Das Ausschalten von „Erreichbar sein“ stoppt das
Hintergrund-Lauschen und das P2P-Aufwecken. Ausstehende Nachrichten können
unvollständig bleiben, bis du die Erreichbarkeit wieder einschaltest. Verlauf
und Medien können lokal gelöscht werden; Gerin-Webdaten werden separat direkt
in Gerin gelöscht.