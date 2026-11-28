# Multicines: búsqueda federada e índices — 28-11-2026

## Cobertura real y solución implementada
Las 27 entradas del directorio tienen rutas desde Buscar obras. Cinco consultan datos de catálogo automáticamente y 22 ofrecen búsqueda externa explícita, conjunta o por proveedor. Los cuatro buscadores especializados están disponibles en la misma pantalla. No se cuenta una búsqueda web como confirmación de audiodescripción, acceso gratuito o reproducción. Los filtros de idioma y tipo limitan las fuentes pertinentes.

| Entrada | Método actual | Próximo paso para resultado nativo |
|---|---|---|
| Universo Audesc España | Índice local completo de árbol autorizado Drive | Confirmar permisos y formato de índice central; validar en dispositivo |
| Universo Audesc Latino | Mismo índice, raíz e idioma independientes | Igual |
| Audiocinemateca | Catálogo/versionado autenticado existente | Comprobar sesión y resultados; conservar caché de cuenta privada |
| Tape Territory | API autorizada existente | Verificar actualización y búsqueda real |
| Movies for the Blind | Catálogo público integrado existente | Verificar actualización y búsqueda real |
| Mercosur Audiovisual | Colección oficial AD y búsqueda web | Solicitar exportación/endpoint de metadatos AD |
| Cinema Accessibile | Sitio autorizado y búsqueda web | Acordar índice de cortos con responsable; permiso de enlace no implica permiso de republicación |
| RaiPlay Sound | Colecciones oficiales AD por categoría y búsqueda web | Buscar feed autorizado de títulos/episodios AD |
| Cineaudioteca Senza Barriere | Catálogo oficial y búsqueda web | Acordar exportación de títulos, respetar inscripción |
| Tela Brasil | Sitio oficial y búsqueda web | Confirmar AD por título y API pública |
| RTP Play | Colección oficial y búsqueda web | Solicitar filtro AD y catálogo autorizado |
| National Film Board of Canada | Colección oficial DV y búsqueda web | Explorar feed o API autorizada con filtro DV |
| PBS | Colección oficial y búsqueda web | Solicitar metadatos AD por programa/episodio |
| ABC iview | Colección oficial AD y búsqueda web | Solicitar catálogo oficial AD; acceso territorial |
| Norddeutsche Hörbücherei | Catálogo oficial y búsqueda web | Acordar consulta con inscripción y condiciones |
| Spcine Play | Sitio oficial y búsqueda web | Confirmar AD por título y feed autorizado |
| Tubi | Colección oficial, búsqueda web y ADP por proveedor | Acordar uso de datos ADP, comprobar región y gratuidad |
| BBC iPlayer | Colección oficial AD y búsqueda web | Solicitar acceso a metadatos de la colección, no usar API privada |
| RTVE Play: Campeones | Ficha editorial existente, buscador oficial y búsqueda web | Confirmar catálogo general AD por título; no inferir AD por coincidencia |
| Pluto TV | Colección oficial, búsqueda web y ADP por proveedor | Acordar uso de datos ADP, comprobar región |
| Plex | Colección oficial, búsqueda web y ADP por proveedor | Acordar uso de datos ADP, excluir alquiler/pago de resultados gratuitos |
| Play Suisse (DE) | Colección oficial AD y búsqueda web | Solicitar catálogo oficial de AD alemán y restricciones |
| AMI-tv y AMI+ | Sitio oficial y búsqueda web | Solicitar catálogo de programas con descripción integrada |
| AMI-télé | Sitio oficial y búsqueda web | Igual para francés |
| ARD Mediathek | Colección AD, buscador oficial con filtros y búsqueda web | Investigar acuerdo de metadatos; MediathekViewWeb como candidato, no confirmado |
| ARTE (francés) | Colección oficial AD y búsqueda web | Acordar catálogo francés AD |
| ARTE (alemán) | Colección oficial AD y búsqueda web | Acordar catálogo alemán AD |

## Índice Drive
Recorrido paginado sin límite global de 40 páginas, 20 segundos ni 100 coincidencias. Solicitudes de hasta 500 registros, reintentos transitorios, detección de ciclos/cursor repetido, progreso parcial y cancelación con checkpoint en memoria. Busca títulos de archivo y nombres de carpetas. Los accesos directos no resueltos se marcan incompletos para no atravesar raíces ajenas. Solo persiste metadatos de un recorrido completo en caché local protegida (sin resourceKey ni pageToken, ni archivos audiovisuales). Reutilización durante 15 min, copia anterior hasta 24 h etiquetada como desactualizada durante actualización. No sustituir copia completa por parcial. Si se deniega raíz, descartar copia. Al abrir resultado, comprobar árbol vivo desde raíz, obtener referencias actuales y verificar archivo; no se garantiza que una obra permanezca disponible. La primera construcción puede tardar; no afirmar cobertura completa si fallan páginas o carpetas.

## Índice central propuesto, todavía no activado
Solicitar confirmación de responsables de Audesc y demás fuentes para indexación central de metadatos; preferir exportación versionada del editor. La clave actual de Drive está restringida a iOS, no reutilizarla en servidor. Si se autoriza, servicio de indexación con credencial independiente y mínima, limitado a raíces aprobadas, paginación y reintentos; publicar únicamente metadatos permitidos, versión, fecha, idiomas, estado de cobertura, nunca claves ni audio. Guardar último índice íntegro, retirar títulos eliminados, validar autorización en reproducción. No subir catálogos autenticados de Audiocinemateca. No despliegue ni coste nuevo sin autorización. Búsqueda directa de los otros 22 requiere identificar API/feed autorizado o convenio; ruta externa es una alternativa funcional, no cumplimiento de búsqueda nativa total.

## Evidencias públicas consultadas
- Google Drive files.list: https://developers.google.com/workspace/drive/api/reference/rest/v3/files/list
- Consulta por padre y paginación: https://developers.google.com/workspace/drive/api/guides/search-files
- ADP: https://adp.acb.org/adp-search y https://adp.acb.org/ad-faqs (incluye Tubi, Pluto, Plex; la búsqueda utiliza filtros observados title y provider_filter; combinación con título no validada desde esta sesión).
- Portal francés: https://audiodescription.beta.gouv.fr/recherche?is_free=1 (parámetro search observado en páginas paginadas; no se ha verificado respuesta de Titanic desde esta sesión).
- ARD: https://hilfe.ard.de/mediathek/aufbau-und-navigation-mt/suchfunktion-in-der-ard-mediathek/ y https://www.ardmediathek.de/suche
- RTVE: https://www.rtve.es/play/buscador/ y https://www.rtve.es/rtve/20260209/preguntas-frecuentes-sobre-rtve-play/16930366.shtml
- Rai: https://www.raiplaysound.it/generi/audiodescrizioni-film-fiction-programmi-c31adf5d-25c7-459a-9081-66a669298a39.html
- NFB: https://help.nfb.ca/accessibility/
- Cinema Accessibile: https://www.cinemaaccessibile.it/it/
- MediathekViewWeb (candidato, no desplegado): https://github.com/mediathekview/mediathekviewweb

## Validación
Consultar contratos de búsqueda y nueva integración CI. Probar catálogo real en iPhone: primer recorrido, título tardío, repetir búsqueda, cancelar y continuar, filtros de acento, categorías, obra retirada, errores, ausencia de sesión, VoiceOver. Titanic es caso de prueba, no título confirmado. La consulta de Google Drive conectada no devolvió archivos con nombre Titanic dentro de las raíces; no equivale a recorrido íntegro mediante API pública de la app. Sin cambios en main, TestFlight, producción o permisos de terceros.
## Revisión de cobertura del 28-11-2026 (continuación)

- ARTE francés: feed oficial validado por CI, 36 programas y 35 registros compatibles en la última consulta. Se contabilizan seis catálogos con adaptador nativo condicionado a disponibilidad y 21 rutas externas; ARTE vuelve a aparecer en búsqueda externa si la consulta falla o resulta incompleta. No se ha acreditado un feed alemán utilizable.
- RaiPlay Sound: la colección oficial A-Z de audiodescripción incluye documentales, además de películas, series y animación. Se incorpora el proveedor al filtro Documentales; su pantalla conserva el enlace oficial Todos los contenidos, no se confunde con un resultado nativo. Fuente: https://www.raiplaysound.it/generi/Audiodescrizioni-Tutti-i-podcast-f93943af-3ab2-4bc8-b6bf-c288ccd4f755.html.
- NFB: su ayuda oficial denomina la versión con audiodescripción "described video" (DV). Se añade esa expresión a la búsqueda externa individual y conjunta. Su filtro oficial depende de la interfaz web; no se ha verificado API de catálogo ni se da por confirmada la reproducción o gratuidad de cada resultado. Fuente: https://help.nfb.ca/accessibility/.
- No se ha identificado una nueva API o feed autorizado para los 21 proveedores externos en esta revisión. No se añade extracción automatizada de HTML, copia de catálogos ni acceso a medios privados.

## Bloque 2, revisión de proveedores y calidad de consulta

Situación actual: 26 entradas (retirada de RTVE Campeones ya autorizada), seis catálogos con adaptador nativo condicionado y veinte rutas externas cuando ARTE francés se completa. No se incorpora un séptimo adaptador sin fuente de metadatos verificable y condiciones de uso claras. Portal francés: catálogo y enlaces de destino, incluye VOD/SVOD; la opción gratuita sigue separada. https://www.culture.gouv.fr/presse/communiques-de-presse/rachida-dati-ministre-de-la-culture-annonce-le-lancement-du-portail-de-l-audiodescription-developpe-par-le-ministere-de-la-culture-pour-un-a . ADP dispone de directorio de títulos, también con proveedores de pago, no se ha acreditado permiso/API de reutilización: https://adp.acb.org/adp-search . ARD permite filtro Hörfassung: https://hilfe.ard.de/mediathek/barrierefreiheit-mt/sendungen-mit-untertiteln-audiodeskription-oder-dgs/ . MediathekViewWeb no acredita por sí solo idioma, AD y disponibilidad de la obra; queda como candidato, no se consulta automáticamente. ARTE tiene portal API de socios, no se ha confirmado feed AD alemán autorizado: https://jolicode.com/nos-clients/arte . RTP: la página actual informa sobre AD y emisiones; para títulos bajo demanda dirigir búsqueda web a www.rtp.pt/play, conservando el enlace informativo, sin afirmar disponibilidad: https://acessibilidades.rtp.pt/audiodescricao/ y https://media.rtp.pt/ajuda/ . Se amplía terminología alemana (Hörfassung/Hörfilm), portuguesa (áudio descrição) y normalización de títulos (guiones, espacios repetidos, apóstrofos); se preserva el identificador de agrupación de versiones. La prueba web de parámetros combinados ADP y portal francés no fue accesible desde esta sesión; no se da por validada. Mantener el acceso a buscadores externos y condiciones territoriales. No se añade copia de datos ni extracción de medios. Pendientes validación CI y eventual colaboración con responsables.
