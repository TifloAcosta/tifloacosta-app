# Emisión de tokens para ShazamKit Android

El Worker está preparado en el repositorio y carece de ruta pública en su configuración.
El endpoint previsto es `POST /v1/shazam/token` en un subdominio HTTPS dedicado.
El cliente envía un nonce aleatorio y una prueba estándar de Play Integrity. El Worker
valida la aplicación reconocida, el paquete, el certificado de firma, la instalación
licenciada, la integridad del dispositivo, la antigüedad y el hash de esta solicitud.
Google gestiona la protección contra la repetición de pruebas estándar. El Worker
emite un JWT ES256 de cinco minutos tras una verificación satisfactoria.

El límite es de 6 solicitudes por minuto por IP y 30 por minuto para el servicio.
Los límites nativos de Cloudflare son aproximados y por ubicación. Antes de abrir la
ruta, confirmar la cuota diaria disponible en Cloudflare y Google Play Integrity y
verificar los límites de la cuenta. El endpoint rechaza solicitudes cuando faltan los
bindings de limitación. Sus respuestas prohíben el almacenamiento en caché.

Configuración que requiere autorización:

- En Apple Developer, usar un Media ID con ShazamKit activo. Para evitar emitir desde
  Android tokens de una clave compartida con MusicKit, usar un Media ID exclusivo de
  ShazamKit y una clave asociada a ese identificador, salvo que Apple confirme un
  método de limitar de forma efectiva los permisos de la clave existente al catálogo.
- En Google, comprobar el proyecto vinculado a la aplicación en Play Console y la
  disponibilidad de una cuenta de servicio autorizada para descodificar veredictos.
  Las compilaciones locales no obtendrán un veredicto apto para emitir tokens de producción.
- En Cloudflare, cargar las claves privadas exclusivamente como secretos del Worker
  (`APPLE_MEDIA_PRIVATE_KEY` y `GOOGLE_SERVICE_ACCOUNT_PRIVATE_KEY`). Configurar
  `APPLE_TEAM_ID`, `APPLE_KEY_ID`, `GOOGLE_SERVICE_ACCOUNT_EMAIL` y
  `ANDROID_SIGNING_CERT_SHA256` (huella SHA-256 del certificado de Play, en Base64 URL
  sin relleno). Asignar la ruta HTTPS dedicada una vez verificada la configuración.
  Mantener el Worker separado de los servicios de la web y de otros Workers.
- Verificar la aceptación del JWT por Shazam con el Media ID autorizado. El formato
  ES256 sigue la guía de tokens multimedia de Apple y las pruebas locales solo
  acreditan la firma y la caducidad.

Los tests locales se ejecutan con `node --test shazam-token-worker/worker.test.mjs`.
Usan claves efímeras y no llaman a Apple, Google ni Cloudflare.
