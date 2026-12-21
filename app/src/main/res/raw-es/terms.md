Términos de uso de Gerin Chat

1. Naturaleza de la aplicación
Gerin Chat es una aplicación de chat I2P descentralizada y anónima con
integración de Gerin y cifrado de extremo a extremo. Es el canal oficial de la
aplicación de Gerin («Official Gerin app channel»), no una interfaz web; no es
una forma exclusiva ni la única posible de comunicarse con Gerin. No tiene un
servidor central de la empresa para almacenar ni leer mensajes. La conexión se
realiza directamente en la red local o a través de la red pública I2P, cuyos
routers voluntarios retransmiten el tráfico cifrado. La disponibilidad y la
velocidad de la red no están garantizadas.

2. Identidad y cuenta
Gerin Chat no requiere número de teléfono ni correo electrónico. Una identidad
es una clave criptográfica en el dispositivo. Una identidad nueva solo se crea
durante la primera configuración; leer una identidad guardada nunca genera un
reemplazo. La importación de una identidad desde un código QR está
intencionalmente limitada a una instalación limpia sin base de datos, para que
las sesiones y prekeys antiguas no se mezclen con la identidad nueva. El
usuario es responsable de la copia de seguridad, la migración y la protección
del código QR.

3. Responsabilidad sobre el contenido
El usuario es responsable del contenido que envía y del derecho a compartir
archivos y contenido multimedia. El autor no modera centralmente las
conversaciones P2P ni tiene acceso a su contenido cifrado de extremo a extremo.

4. Gerin y servicios externos
La integración de Gerin en el canal oficial de la aplicación Gerin Chat abre
https://heygerin.com/app/ en un WebView de Android con localStorage/cookies
según el origen del sitio web, subida de archivos y permisos explícitos. El
contenido, el inicio de sesión, el procesamiento de datos, los archivos subidos
y las notificaciones se rigen por los términos de los operadores de estos
servicios. Lo mismo se aplica al activado automático de ntfy sin configuración
(predeterminado https://ntfy.sh; las URL personalizadas existentes se siguen
respetando, sin diálogo de configuración del servidor), las actualizaciones de
GitHub, el inicio de sesión con Google y los enlaces externos.

5. Chats de grupo
Un grupo es un conjunto de conexiones cifradas 1:1 individuales. Un mensaje se
cifra y se envía por separado a cada miembro con su propia clave, sin una clave
de grupo compartida.

6. Código abierto
Gerin Chat es de código abierto bajo la licencia MIT. Los servicios externos
tienen sus propias licencias y términos.

7. Seguridad
La aplicación utiliza X3DH, Double Ratchet, SQLCipher y Android Keystore, pero
ningún software es absolutamente irrompible. El usuario es responsable de la
seguridad del dispositivo, de los permisos y de los códigos QR de identidad.

8. Cambios en los términos
La redacción actual está en el repositorio del proyecto y puede cambiar en
versiones futuras.