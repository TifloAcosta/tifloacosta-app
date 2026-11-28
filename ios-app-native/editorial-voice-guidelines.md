# Criterio editorial de la interfaz de TifloAcosta

La aplicación no se presenta como un equipo. La información sobre decisiones, organización, funciones, novedades y agradecimientos debe redactarse en estilo impersonal preferentemente, o en primera persona singular cuando proceda atribuirla al autor.

Ejemplos: «Está previsto incorporar…», «Se ha añadido…», «La aplicación permite…», «Gracias a…». No usar «hemos añadido», «estamos trabajando», «nuestro equipo» ni equivalentes en los otros idiomas.

Se conservan las citas de terceros, el contenido de artículos, obras, canciones y títulos de catálogo, y las expresiones colectivas que describan una experiencia común de los lectores en lugar de la gestión de la aplicación. El detector genera candidatos para revisión contextual, no hace reemplazos automáticos.

Ejecutar `node scripts/audit-app-editorial-voice.mjs` para revisar los textos estáticos Swift y catálogos de localización de la aplicación nativa y su extensión de compartir. La salida no incluye datos de usuarios ni contenidos remotos. Revisar también el comportamiento real, VoiceOver y textos dinámicos que no se puedan detectar estáticamente.
