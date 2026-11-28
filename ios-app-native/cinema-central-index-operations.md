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

## Estado verificado 28-11-2026 y publicación inicial explícita

Generación real 46167554396: España 23.348 registros, 1.472.845 bytes gzip; Latino 21.409 registros, 1.266.698 bytes gzip; total 44.757 registros, 2.739.543 bytes gzip. 5.481 peticiones medidas por generación (43.848/día a ocho ciclos, sin reintentos). Los cuatro accesos excluidos y los nueve recuperados están verificados. Preflight 46170121193 SUCCESS, HTTP 200 al namespace dedicado; cuota KV gratuita comprobada administrativamente, uso inicial 0. Prueba real aislada 46172731814 SUCCESS: pareja sintética, fallo inducido, recuperación y limpieza; 27 lecturas de valores, 7 escrituras y 5 eliminaciones, sin puntero real ni publicación. Pruebas 46172731752: 13/13. Auditoría 46167554361: 7/7, seis idiomas.

La primera publicación requiere autorización expresa, variable TIFLO_CINEMA_INDEX_PUBLISH=enabled y una solicitud nueva en .github/cinema-index-publication-request.json (schema 1, action publish-approved-audesc-pair, nonce aleatorio de 32 caracteres hexadecimales, requestedAt ISO UTC, antigüedad máxima de una hora). El push exclusivo de esa ruta en la rama autorizada permite disparar el flujo sin depender del registro de workflow_dispatch en main. No se crea esa solicitud ni se habilita la variable durante la preparación. El publicador vuelve a comprobar identidad y título exacto del namespace antes de escribir, regenera los dos índices y comprueba su integridad y visibilidad. Tras la publicación inicial y verificación, deshabilitar la variable hasta decidir cómo activar el cron; no utilizar cambios de código ordinarios como disparador. El disparo por push no equivale a programación automática. Para el cron futuro, requiere un mecanismo autorizado sin cambios de main, o esperar la incorporación normal autorizada de la rama; no conceder permisos de escritura al repositorio para el cron sin revisar alcance. No desplegar Worker ni activar ruta o URL iOS hasta verificar la publicación inicial y contar con autorización.

## Publicación y acceso iOS — 28-11-2026

Publicación inicial 46173859331 SUCCESS, 23.345 registros España y 21.409 Latino (44.754); variable eliminada tras la publicación. Worker 784661e6 activo en el subdominio personalizado gratuito `multicines.tifloacosta.com`, HTTPS verificado por el operador en ambos índices (HTTP 200, misma versión 0431df3bea157793826d845c32693d92, 5 y 2 coincidencias Titanic; comentario 7244049605). No se cambió el DNS del dominio raíz. Se habilita la URL base en iOS, solo HTTPS, lista explícita de hosts y ruta exacta, manteniendo validación de raíz, esquema, antigüedad inferior a seis horas, caché y alternativa local/Drive. La actualización automática sigue desactivada: al superar la antigüedad máxima, el receptor rechazará el índice remoto y recurrirá a su mecanismo alternativo. La prueba pública de solo lectura comprueba formato, ruta, raíz, fechas, versión común y ausencia de claves, sin registrar metadatos de títulos o identificadores. No se publica app ni se activa cron.

## Prueba de disparo programable (sin activar horario)

El flujo de publicación está registrado por su ejecución inicial (workflow ID 433943308). La documentación REST actual admite indicar una referencia y exige permiso Actions:write; se comprueba la posibilidad de dispatch en la rama autorizada mediante GITHUB_TOKEN efímero, sin crear credencial permanente. El modo probe es predeterminado y no accede a Drive, KV ni secretos de publicación; el trabajo real conserva variable de autorización y solicitud fresca. El flujo auxiliar se ejecuta únicamente por cambio de su archivo y solicita mode=probe, sin activar horario. Si el dispatch se acepta y el trabajo hijo finaliza, evaluar un disparador externo exclusivo con token granular Actions:write del único repositorio, sin Contents:write, previa autorización administrativa; no se asume que el permiso se limite a un solo workflow. Cloudflare Free no puede ejecutar el generador actual completo en una sola invocación por sus límites de subpeticiones. Fuentes: https://docs.github.com/en/rest/actions/workflows#create-a-workflow-dispatch-event y https://developers.cloudflare.com/workers/platform/limits/.

## Periodicidad de seis horas: preparación

Preflight 46178805946 HTTP 200 y ejecución hija 46178811104 SUCCESS, trabajo de publicación omitido. Objetivo autorizado: cuatro actualizaciones diarias (00, 06, 12 y 18 UTC), 21.924 solicitudes Drive estimadas, 12 escrituras KV más limpieza, lecturas de comprobación y reintentos. Worker programador independiente sin rutas, sin Drive ni KV, una petición REST por intervalo. Su configuración queda inactiva y sin cron; requiere credencial GitHub granular Actions:write limitada al repositorio (no a un flujo individual), variable separada TIFLO_CINEMA_INDEX_SCHEDULE=enabled y activación administrativa. El modo programado comprueba ventana UTC, conserva exclusión de concurrencia y evita regenerar una pareja recientemente publicada. La app acepta hasta 12 horas de antigüedad y marca como anterior tras 7 horas (una hora de margen al ciclo de seis), conservando búsqueda alternativa. Probar costes y ciclos reales antes de cerrar. No se crea token ni se activa horario en este commit.
