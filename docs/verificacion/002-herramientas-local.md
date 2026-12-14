# Herramientas002 antes de CI/tag

2026-12-14. Sin llamadasAWS ni publicación.

PrepareDemoGuide compila y se ejecuta contra el ZIP real del worker.
Self-test usa servicio/caché/validador compartidos con puertos controlados: una invocación,
segunda lectura desde caché, seis campos y JSON inválido rechazado. No acredita permisosAWS.

Preflight/seguridad:5 tests Python aprobados con observaciones controladas.
Herramientas Node:13 pruebas aprobadas de corpus, medición≥20, acceso cruzado, política multipart,
referencias/región, redacción, correlación REPORT/cachehit, propiedad y CAS de fallo inducido,
auditor desplegado y change set sin reemplazos. Sintaxis PowerShell documental válida.
Cambiar fechas a DateTimeOffset cubre strings ISO y conversión automática ConvertFrom-Json.

La prueba de retry de nube inducirá un fallo únicamente en una sesión ficticia propia,
verificando hash del token, estado READY y CAS de META/DOC. Conserva respuestas/TTL/usage.
Se identifica como fallo controlado en datos de prueba; la copia y el procesamiento posteriores serán reales.
No se ejecutó aquí. No hay endpoint público para crear fallos o preparar guías.

Capture-accessibility:4 E2E aprobados, Chromium/WebKit. Selector nativo, error/foco,
teclado, fuentes actuales, contraste, anchos320/390/768/1280, textos20/22/24px y zoomCSS200%.
No sustituye el recorrido manualNVDA pendiente002.

Los scripts de nube quedan sujetos a verificación del artefacto, CI final y tag.
Cualquier modificación tras aprobación requiere nueva revisión/CI/tag.
