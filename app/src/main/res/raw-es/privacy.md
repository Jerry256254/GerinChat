Política de privacidad de Gerin Chat

Gerin Chat es una aplicación de chat I2P descentralizada y anónima con
integración de Gerin y cifrado de extremo a extremo.

1. Datos en el dispositivo
La base de datos del chat es SQLCipher cifrado con una clave vinculada a
Android Keystore. La copia de seguridad de Android de la aplicación está
desactivada. Los borradores y los ajustes están en SharedPreferences privadas;
los borradores no forman parte de la base de datos del chat cifrada. El
contenido enviado se cifra de extremo a extremo con el protocolo Signal.

El código QR de migración contiene datos de identidad sensibles, incluida la
clave privada. Quien lo obtenga puede usar la identidad. Compártelo solo con un
dispositivo de confianza. Una identidad nueva solo se crea durante la primera
configuración; leer una identidad guardada nunca genera un reemplazo. La
importación de una identidad desde un código QR está intencionalmente limitada
a una instalación limpia sin base de datos, para que las sesiones y prekeys
antiguas no se mezclen con la identidad nueva.

2. Red local e I2P
En la misma red Wi-Fi, los dispositivos pueden conectarse directamente mediante
mDNS y una dirección IP local. Por internet, el tráfico lo retransmiten routers
I2P voluntarios. Procesan metadatos de red, pero el contenido de mensajes y
multimedia además está cifrado de extremo a extremo. Un ID de Gerin contiene el
destino I2P; compártelo solo con los contactos previstos. La velocidad P2P no
se puede garantizar.

3. Activación mediante ntfy
La activación es automática y sin configuración; el servidor predeterminado es
https://ntfy.sh. Solo se envían señales de activación vacías, sin contenido de
mensajes ni multimedia. El operador del servidor ntfy puede ver la dirección
IP, el momento de las solicitudes y el tema aleatorio compartido con los
contactos. No se ofrece un diálogo de configuración del servidor; las URL
personalizadas existentes se siguen respetando en el código. La función se
puede desactivar. Ni siquiera ntfy garantiza la entrega bajo todas las
restricciones de segundo plano de Android.

4. Gerin: integración en el canal oficial de la aplicación
Gerin Chat es el canal oficial de la aplicación de Gerin («Official Gerin app
channel»), no una interfaz web; no es una forma exclusiva de comunicarse con
Gerin. La integración abre https://heygerin.com/app/ en un WebView. No es un
modelo local ni parte de los chats cifrados de Gerin Chat. Las solicitudes web,
las credenciales, los textos, los archivos y otro contenido introducido en
Gerin los procesan los servidores de Gerin y los proveedores integrados. Se
aplican sus propias políticas. Al iniciar sesión con Google, Google también
procesa datos.

El WebView conserva cookies, localStorage y caché según el origen del sitio
web para mantener el inicio de sesión y los ajustes. Admite la subida de
varios archivos. En Gerin se pueden borrar explícitamente los datos web del
WebView; también se eliminan las cookies del inicio de sesión con Google. Las
descargas usan DownloadManager en el almacenamiento de la app y adjuntan la
cookie de la solicitud. La cámara y el micrófono requieren un consentimiento
independiente y un permiso del sistema. La integración del WebView no promete
entrega push en segundo plano; las notificaciones de Gerin no son notificaciones
de mensajes de Gerin Chat.

5. Actualizaciones y enlaces externos
La comprobación de actualizaciones contacta con GitHub
(https://github.com/Jerry256254/GerinChat) y con el servidor de descargas
indicado allí. Los enlaces externos se abren en un navegador externo. Estos
servicios procesan datos técnicos según sus propias políticas.

6. Disponibilidad y borrado
Desactivar «Ser localizable» detiene la escucha en segundo plano y la activación
P2P. Los mensajes pendientes pueden quedar incompletos hasta que vuelvas a
activar la disponibilidad. El historial y el contenido multimedia se pueden
borrar localmente; los datos web de Gerin se borran por separado, directamente
en Gerin.