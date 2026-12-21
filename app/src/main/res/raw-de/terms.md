Nutzungsbedingungen von Gerin Chat

1. Art der Anwendung
Gerin Chat ist eine dezentrale, anonyme I2P-Chat-Anwendung mit Gerin-Integration
und Ende-zu-Ende-Verschlüsselung. Sie ist der offizielle Gerin-App-Kanal
(„Official Gerin app channel“), keine Weboberfläche; sie ist weder der
exklusiven noch der einzige mögliche Weg, mit Gerin zu kommunizieren. Es gibt
keinen zentralen Firmenserver zum Speichern oder Lesen von Nachrichten. Die
Verbindung läuft direkt im lokalen Netz oder über das öffentliche I2P-Netz,
dessen freiwillige Router den verschlüsselten Verkehr weiterleiten.
Verfügbarkeit und Geschwindigkeit des Netzes sind nicht garantiert.

2. Identität und Konto
Gerin Chat benötigt keine Telefonnummer und keine E-Mail. Eine Identität ist
ein kryptografischer Schlüssel auf dem Gerät. Eine neue Identität wird nur bei
der Ersteinrichtung erstellt; das Lesen einer gespeicherten Identität erzeugt
niemals einen Ersatz. Der Import einer Identität per QR-Code ist absichtlich
auf eine saubere Installation ohne Datenbank beschränkt, damit alte Sitzungen
und Prekeys nicht mit der neuen Identität vermischt werden. Für Backup,
Migration und Schutz des QR-Codes ist der Nutzer verantwortlich.

3. Verantwortung für Inhalte
Der Nutzer ist verantwortlich für die gesendeten Inhalte und für das Recht,
Dateien und Medien zu teilen. Der Autor betreibt keine zentrale Moderation von
P2P-Unterhaltungen und hat keinen Zugriff auf deren Ende-zu-Ende-verschlüsselten
Inhalt.

4. Gerin und externe Dienste
Die Gerin-Integration im offiziellen Gerin-Chat-App-Kanal öffnet
https://heygerin.com/app/ in einer Android-WebView mit herkunftsbezogenem
localStorage/cookies, Datei-Uploads und expliziten Berechtigungen. Inhalte,
Anmeldung, Datenverarbeitung, hochgeladene Dateien und Benachrichtigungen
richten sich nach den Bedingungen der Betreiber dieser Dienste. Dasselbe gilt
für das automatische ntfy-Aufwecken ohne Konfiguration (Standard
https://ntfy.sh; vorhandene eigene URLs bleiben respektiert, ohne Dialog zur
Server-Einrichtung), GitHub-Updates, Google-Anmeldung und externe Links.

5. Gruppenchats
Eine Gruppe ist eine Menge einzelner 1:1-verschlüsselter Verbindungen. Eine
Nachricht wird separat für jedes Mitglied mit dessen eigenem Schlüssel
verschlüsselt und gesendet, ohne gemeinsamen Gruppenschlüssel.

6. Open Source
Gerin Chat ist Open Source unter der MIT-Lizenz. Externe Dienste haben eigene
Lizenzen und Bedingungen.

7. Sicherheit
Die Anwendung verwendet X3DH, Double Ratchet, SQLCipher und Android Keystore,
aber keine Software ist absolut unüberwindbar. Der Nutzer ist verantwortlich
für die Absicherung von Gerät, Berechtigungen und Identitäts-QR-Codes.

8. Änderungen der Bedingungen
Die aktuelle Fassung liegt im Projekt-Repository und kann sich in zukünftigen
Versionen ändern.