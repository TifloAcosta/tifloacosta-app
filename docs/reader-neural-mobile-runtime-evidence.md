# Bloque 5: evidencia móvil y condiciones de activación — 9 diciembre 2026

No habilitar voces en el manifiesto o registro de producción. Esta evaluación no autoriza distribución.

## Primeros candidatos: Kokoro 82M CPU y Phonon 31M inglés

Pruebas offline Linux ya verificadas: https://github.com/TifloAcosta/tifloacosta-app/actions/runs/48132715658 (jobs 147712899675 y 147712898929). No equivalen a ejecución en móvil.

- Kokoro: litert-community/Kokoro-82M, revisión bdb0c6b9f81ad6622711236de0d1f1188b296fca, kokoro_int8_fp16.litertlm, 294783298 bytes, SHA-256 e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1.
- Phonon inglés: litert-community/phonon-31m-en, revisión abreviada e01ceb6 (resolver a SHA completa antes de aprobación), phonon_int8.litertlm, 87205888 bytes, SHA-256 b33a9a0d65acec36762db38a2bff6d899f4aab34b196bb56d89fab5665eabebe.
- MediaPipe 1.3.0 oficial: tag v1.3.0, commit dd1d0716a979cc3c94803df6c65c0cde3c53726e, publicado 3 diciembre. Package.swift declara iOS 15, SDK Audio SHA-256 cd80ed33773236eb3ff54a26bb50d9342ce7a020971034a4a21cc6f43a9ff282; Common a60b7c89a32e8abfda9f0872dc9123c6f1553c9f2f428a7907783f046ffc563a. Declaración del paquete no certifica el mínimo de cada binario.
- La guía Android oficial declara mínimo API 28; la ficha Phonon del distribuidor dice 26. Inspeccionar AAR y dependencias; no usar tools:overrideLibrary, no elevar minSdk de TifloAcosta. Si resulta incompatible, ruta alternativa compilada compatible o no activar esa ruta en Android.
- Kokoro CPU y GPU son artefactos distintos: el GPU no está probado por los hashes anteriores, y la ficha advierte diferencias de calidad al caer a CPU. Mantener sin aprobación.
- Licencias declaradas Apache-2.0 para estos dos modelos, con componentes de Kokoro bajo Apache-2.0, BSD y MIT según ficha. Obtener textos exactos de las licencias y avisos para cada revisión, verificar frontend, voces, diccionarios, runtime y dependencias transitivas reales; no convertir una declaración general en autorización.
- La transferencia de producción no acepta redirecciones. Comprobar respuesta inicial del origen de los datos. No relajar controles de red ni contratar almacenamiento; elegir origen HTTPS directo aprobado o revisar separadamente la política de redirección restringida.

## Diagnóstico añadido
Workflow tiflolector-block5-native-speech-diagnostic.yml: inspección AAR/POM/API/segmentos ELF; proyecto iOS aislado sin firma para compilación arm64 con SDK fijado, y prueba de síntesis de dos textos originales en simulador arm64 si disponible. Descarga de datos exclusivamente en entorno de investigación, no en la aplicación. No se publica binario ni audio. No afirma aislamiento de red del simulador, calidad auditiva ni funcionamiento físico; no sustituye pruebas de teléfono. La app y los registros de producción permanecen sin la dependencia MediaPipe y sin voces nuevas.

## Fuentes
- https://developers.google.com/edge/mediapipe/solutions/audio/text_to_speech/index
- https://developers.google.com/edge/mediapipe/solutions/setup_android
- https://developers.google.com/edge/mediapipe/solutions/setup_ios
- https://github.com/google-ai-edge/mediapipe/blob/dd1d0716a979cc3c94803df6c65c0cde3c53726e/Package.swift
- https://github.com/google-ai-edge/mediapipe/releases/tag/v1.3.0
- https://huggingface.co/litert-community/Kokoro-82M
- https://huggingface.co/litert-community/phonon-31m-en

Supertonic permanece condicionado: licencia OpenRAIL-M exige condiciones de uso exigibles, copia y avisos para destinatarios; además de runtime nativo y fidelidad. Ver https://huggingface.co/supertone-oss-archive/supertonic-3/blob/main/LICENSE. Kitten, MOSS y Magpie mantienen pendientes del bloque 2 (#380), sin descartarlos por peso ni por idioma. PocketTTS permanece excluido por decisión previa del titular.

## Resultado del diagnóstico — comprobado 10 diciembre 2026

Ejecución https://github.com/TifloAcosta/tifloacosta-app/actions/runs/48425520329:

- Android, job 148737959407: inspección correcta, pero el manifiesto real de MediaPipe Tasks Audio 1.3.0 declara minSdk 28 (target 34). No es elegible para incorporación directa en la aplicación API 26; no se elevará el mínimo ni se forzará el manifiesto. Las cuatro bibliotecas JNI directas presentan segmentos LOAD de 16384 bytes; no certifica transitivas ni APK final. No hubo síntesis móvil en Android.
- iOS, job 148737958845: runner arm64, Xcode 26.3 (17C529). La compilación aislada para dispositivo termina con código 65 por errores de sintaxis al importar las interfaces Swift de MediaPipeTasksAudio y MediaPipeTasksCommon. La descarga de modelos y síntesis en simulador quedaron omitidas. No atribuir el fallo a los modelos ni declarar compatible el SDK; requiere alternativa compatible o diagnóstico de toolchain independiente, sin alterar la aplicación.
- Los dos orígenes fijados devuelven HTTP 302; actualmente no son elegibles bajo la política de transferencia sin redirecciones. No autorizar excepción sin revisión de seguridad independiente.
- Resultado: ambos modelos siguen sin aprobación para producción; las pruebas sintéticas de la infraestructura no equivalen a síntesis real. No modificar mínimos, registro de adaptadores ni manifiesto de voces. Licencias exactas y pruebas reales pendientes.
