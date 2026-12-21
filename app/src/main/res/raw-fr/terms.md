Conditions d’utilisation de Gerin Chat

1. Nature de l’application
Gerin Chat est une application de chat I2P décentralisée et anonyme avec
intégration de Gerin et chiffrement de bout en bout. Elle constitue le canal
officiel de l’application Gerin (« Official Gerin app channel »), et non une
interface web ; elle n’est ni exclusive ni l’unique moyen possible de
communiquer avec Gerin. Elle ne possède aucun serveur central d’entreprise pour
stocker ou lire les messages. Les connexions s’effectuent directement sur le
réseau local ou via le réseau public I2P, dont les routeurs bénévoles relais le
trafic chiffré. La disponibilité et la vitesse du réseau ne sont pas garanties.

2. Identité et compte
Gerin Chat ne demande ni numéro de téléphone ni e-mail. Une identité est une
clé cryptographique sur l’appareil. Une nouvelle identité n’est créée que lors
de la première configuration ; la lecture d’une identité enregistrée ne génère
jamais de remplacement. L’import d’une identité depuis un code QR est
délibérément limité à une installation propre sans base de données, afin que
les anciennes sessions et prékeys ne se mélangent pas avec la nouvelle
identité. L’utilisateur est responsable de la sauvegarde, de la migration et de
la protection du code QR.

3. Responsabilité du contenu
L’utilisateur est responsable du contenu qu’il envoie et du droit de partager
des fichiers et des médias. L’auteur ne modère pas centralement les
conversations P2P et n’a pas accès à leur contenu chiffré de bout en bout.

4. Gerin et services externes
L’intégration de Gerin dans le canal officiel de l’application Gerin Chat ouvre
https://heygerin.com/app/ dans une WebView Android avec localStorage/cookies
selon l’origine du site, le téléversement de fichiers et des autorisations
explicites. Le contenu, la connexion, le traitement des données, les fichiers
téléversés et les notifications sont régis par les conditions des exploitants
de ces services. Il en va de même pour le réveil automatique ntfy sans
configuration (par défaut https://ntfy.sh ; les URL personnalisées existantes
restent respectées, sans boîte de dialogue de configuration du serveur), les
mises à jour GitHub, la connexion Google et les liens externes.

5. Chats de groupe
Un groupe est un ensemble de connexions chiffrées 1:1 individuelles. Un message
est chiffré et envoyé séparément à chaque membre avec sa propre clé, sans clé
de groupe partagée.

6. Open source
Gerin Chat est open source sous licence MIT. Les services externes ont leurs
propres licences et conditions.

7. Sécurité
L’application utilise X3DH, Double Ratchet, SQLCipher et Android Keystore, mais
aucun logiciel n’est absolument inviolable. L’utilisateur est responsable de la
sécurisation de l’appareil, des autorisations et des codes QR d’identité.

8. Modification des conditions
La version actuelle figure dans le dépôt du projet et peut changer dans les
versions futures.