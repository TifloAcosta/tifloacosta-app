# ShazamKit en Mi música

La integración opcional usa el SDK oficial para Android 2.1.1. Descarga el paquete
desde [Apple Developer](https://developer.apple.com/download/all/?q=Android+ShazamKit),
revisa sus condiciones y extrae el AAR fuera del repositorio. Usa las propiedades de
Gradle `tifloShazamAar` (ruta absoluta al AAR), `tifloShazamEndpoint` (URL HTTPS
terminada en `/v1/shazam/token`) y `tifloShazamCloudProject` (número del proyecto
vinculado en Play Console). Son parámetros de compilación. Las claves de firma
permanecen en el Worker.

«Reconocer con Shazam» aparece en Mi música cuando están presentes el SDK y
los dos parámetros del servicio. Cada sesión comienza tras pulsar «Escuchar ahora»
y conceder el permiso del micrófono. La app recoge ocho segundos de audio en memoria,
genera la firma en el dispositivo y muestra un resultado temporal. Cerrar el diálogo
o poner la app en segundo plano cancela la tarea. AcoustID sigue gestionando los
archivos musicales y su renombrado como antes.

Antes de habilitar una compilación destinada a distribución, verifica el empaquetado
nativo del AAR y el reconocimiento real con una instalación que Play Integrity
reconozca. La prueba física de TalkBack forma parte de la validación general.
