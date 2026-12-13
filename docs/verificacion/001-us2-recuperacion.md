# US2: recuperación y revocación

2026-12-12, Windows, DynamoDB Local persistente y objetos privados locales.

- Reinicio del proceso Java: tres respuestas recuperadas, revisión 3 y siguiente
  campo taller. scripts/restart-local-smoke.py prepare/verify: PASÓ.
- Repositorio nuevo sin caché de proceso: SessionRecoveryIT: PASÓ.
- Clock controlado: expiración lógica a las 24 h aunque META siga físicamente
  presente; token ajeno no revela expiración: PASÓ.
- DELETE revoca antes del 204, elimina respuestas de META, permite reintentar
  limpieza parcial y no restituye acceso: PASÓ.
- Dos versiones locales del mismo objeto eliminadas al reintentar la limpieza.
- Playwright Chromium/WebKit: reabrir el contexto, respuesta perdida tras commit,
  replay exacto, dos pestañas, borrado cancelado/confirmado, revocación, almacenamiento
  bloqueado y expiración simulada: PASÓ. El caso de expiración real usa Clock en Java.
- Dos pestañas que comienzan simultáneamente conservan una sola credencial: PASÓ.
- El usuario confirmó recuperación por teclado/NVDA en Brave; confirmación manual,
  no captura automatizada de audio. NVDA instalado 2026.3.2.

Logs privados en .local/verification; no se versionan tokens ni snapshots de prueba.
La verificación AWS se registrará separadamente; estas pruebas no acreditan IAM/S3 reales.
