Politique de confidentialité de Gerin Chat

Gerin Chat est une application de chat I2P décentralisée et anonyme avec
intégration de Gerin et chiffrement de bout en bout.

1. Données sur l’appareil
La base de données du chat est chiffrée avec SQLCipher, avec une clé liée à
Android Keystore. La sauvegarde Android de l’application est désactivée. Les
brouillons et les paramètres sont dans des SharedPreferences privées ; les
brouillons ne font pas partie de la base de données du chat chiffrée. Le
contenu envoyé est chiffré de bout en bout avec le protocole Signal.

Le code QR de migration contient des données d’identité sensibles, dont la clé
privée. Quiconque l’obtient peut utiliser l’identité. Ne le partage donc
qu’avec un appareil de confiance. Une nouvelle identité n’est créée que lors de
la première configuration ; la lecture d’une identité enregistrée ne génère
jamais de remplacement. L’import d’une identité depuis un code QR est
délibérément limité à une installation propre sans base de données, afin que
les anciennes sessions et prékeys ne se mélangent pas avec la nouvelle
identité.

2. Réseau local et I2P
Sur le même Wi-Fi, les appareils peuvent se connecter directement via mDNS et
une adresse IP locale. Sur internet, le trafic est relayé par des routeurs I2P
bénévoles. Ils traitent les métadonnées réseau, mais le contenu des messages et
des médias est en plus chiffré de bout en bout. Un identifiant Gerin contient la
destination I2P ; ne le partage qu’avec les contacts prévus. La vitesse P2P ne
peut pas être garantie.

3. Réveil via ntfy
Le réveil est automatique et sans configuration ; le serveur par défaut est
https://ntfy.sh. Seuls des signaux de réveil vides sont envoyés, sans contenu de
messages ni de médias. L’exploitant du serveur ntfy peut voir l’adresse IP, le
moment des requêtes et le sujet aléatoire partagé avec les contacts. Aucune
boîte de dialogue de configuration du serveur n’est proposée ; les URL
personnalisées existantes restent respectées dans le code. La fonction peut
être désactivée. Même ntfy ne garantit pas la livraison sous toutes les
restrictions d’arrière-plan d’Android.

4. Gerin - intégration dans le canal officiel de l’application
Gerin Chat est le canal officiel de l’application Gerin (« Official Gerin app
channel »), et non une interface web ; ce n’est pas un moyen exclusif de
communiquer avec Gerin. L’intégration ouvre https://heygerin.com/app/ dans une
WebView. Il ne s’agit pas d’un modèle local ni d’une partie des chats chiffrés
de Gerin Chat. Les requêtes web, les identifiants, les textes, les fichiers et
autres contenus saisis dans Gerin sont traités par les serveurs de Gerin et les
fournisseurs intégrés. Leurs propres politiques s’appliquent. Lors d’une
connexion via Google, Google traite également des données.

La WebView conserve les cookies, le localStorage et le cache selon l’origine du
site web afin de garder la connexion et les paramètres. Elle prend en charge le
téléversement de plusieurs fichiers. Dans Gerin, les données web de la WebView
peuvent être effacées explicitement ; les cookies de connexion Google sont
aussi supprimés. Les téléchargements utilisent DownloadManager vers le stockage
de l’app et transmettent le cookie de la requête. La caméra et le microphone
nécessitent un consentement séparé et une autorisation système. L’intégration
de la WebView ne promet pas de livraison push en arrière-plan ; les
notifications Gerin ne sont pas des notifications de messages Gerin Chat.

5. Mises à jour et liens externes
La vérification des mises à jour contacte GitHub
(https://github.com/Jerry256254/GerinChat) et le serveur de téléchargement qui
y est indiqué. Les liens externes s’ouvrent dans un navigateur externe. Ces
services traitent des données techniques selon leurs propres politiques.

6. Accessibilité et suppression
Désactiver « Être joignable » arrête l’écoute en arrière-plan et le réveil P2P.
Les messages en attente peuvent rester incomplets jusqu’à ce que tu réactives
l’accessibilité. L’historique et les médias peuvent être supprimés
localement ; les données web de Gerin sont supprimées séparément, directement
dans Gerin.