# Operación del índice central — preparación sin despliegue

## Diagnóstico privado de accesos directos

El generador de producción mantiene el rechazo del índice incompleto. La opción de diagnóstico local recoge exclusivamente el nombre y la ruta física del acceso directo en el árbol autorizado, el tipo de destino y el motivo de no resolución. No consulta los destinos externos ni registra identificadores, enlaces, claves o títulos en GitHub. No se debe ejecutar en CI. El informe local se crea fuera del repositorio con permisos 0600 y sin sobrescribir archivos.

En un equipo autorizado, con la credencial de servidor y la configuración de raíces aprobadas disponibles mediante variables de entorno privadas (`TIFLO_CINEMA_SERVER_DRIVE_KEY`, `TIFLO_CINEMA_INDEX_CONFIG`, `TIFLO_CINEMA_INDEX_AUTHORIZED=yes`), ejecutar:

```sh
node scripts/cinema-central-index-shortcut-diagnostic.mjs /ruta/privada/diagnostico-latino.json
```

Entregar al responsable únicamente las rutas necesarias por canal privado. No añadir el resultado al repositorio, artefactos de Actions ni incidencia pública. Para cada destino, confirmar si pertenece al catálogo autorizado; no ampliar automáticamente el alcance por el hecho de que sea accesible. Preferir que el responsable sitúe los destinos en el árbol autorizado o retire los accesos obsoletos. Repetir la generación completa antes de activar publicación.

## Cadencia de tres horas y restricciones

La tarea de publicación se conserva deshabilitada hasta validar ambos índices y la configuración dedicada. Según GitHub, tanto `schedule` como el registro inicial de `workflow_dispatch` dependen de la rama predeterminada. El workflow de publicación nuevo aún no existe en main; un cron externo que llame directamente a su API de dispatch no es una solución validada. No modificar main, cambiar la rama predeterminada ni reutilizar flujos de distribución. Estudiar un disparador dedicado tras una incorporación autorizada normal a main, o un mecanismo externo expresamente validado sin cambios en main. No activar un token de escritura ni un cron antes de demostrar un disparo de prueba aislado.

Ocho ejecuciones diarias; el recorrido medido hasta el bloqueo supone al menos 5.446 solicitudes por ejecución, unas 43.568 al día sin reintentos. España ocupa 1.472.845 bytes comprimidos. Falta tamaño definitivo Latino. La publicación normal requiere tres escrituras KV por pareja, 24 al día, más limpieza; las lecturas del Worker actual son al menos tres por petición satisfactoria, hasta cinco con recuperación. Los límites gratuitos documentados son 1.000 escrituras y 100.000 lecturas KV al día, 1 GB de almacenamiento y 25 MiB por valor. Son límites compartidos: comprobar consumo real de la cuenta, Drive y Worker; la estimación no es garantía de gratuidad ni rendimiento.

Fuentes: https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows y https://developers.cloudflare.com/kv/platform/limits/.

## Puertas de aceptación

Ambas variantes completas, verificación de raíces y coincidencias reales; prueba de publicación en entorno dedicado; lectura de ambas versiones y recuperación de última pareja válida ante fallos; prueba de disparo y ausencia de gasto; receptor iOS, caducidad, caché y revalidación; accesibilidad, traducciones y regresión. Ninguna clave de iOS, Worker de YouTube, distribución TestFlight o cambio de rama predeterminada.

## Comprobación antes de promover una pareja

El publicador exige que ambas raíces coincidan con la configuración aprobada, comprueba los datos comprimidos mediante una lectura de retorno de cada valor KV y únicamente entonces actualiza el puntero. Una escritura incompleta o una lectura que no coincida mantiene el puntero anterior. La comprobación añade dos lecturas KV por publicación, 16 al día si se ejecuta ocho veces, además de las lecturas del puntero. La lectura de retorno de la API no sustituye la verificación posterior de propagación del Worker en producción; KV es eventualmente consistente. No activar publicación ni cron hasta verificar ambos catálogos y las cuotas de la cuenta.
