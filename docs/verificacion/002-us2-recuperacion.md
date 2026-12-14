# Recuperación002: evidencia local

Se completó recuperación del worker interrumpido después de guardar OCR, sin repetir Textract.
La publicación incierta de caché conserva objetos referenciados y cerca por dueño antes de borrar huérfanos.
Pruebas DocumentProcessorIT4, DocumentClaimIT6 y GuideCacheIT3: 13 integraciones sin fallos.
SAM lint y cfn-guard3.4.0: PASS tras permitir lectura de analyses al worker.

Revocación: DocumentCleanupIT6 y SessionLifecycleIT3: 9 integraciones sin fallos.
Incluyen paginación DOC/IDEMP, versiones privadas, migración001, antes/en/después del límite,
fallos, inspección residual y CAS concurrente. Se conserva TTL, tokenHash y límite inicial.
Las leases001 numéricas se interpretan como epoch seconds; las documentales son Instant.
No se ejecutaron llamadas AWS, despliegue ni nueva prueba manual NVDA.
La fotografía P05 es real y permanece intacta; su reconocimiento AWS continúa pendiente.

## Cierre local de US2 — 2026-12-14

- Maven verify completo: common13, worker48, API58 =119 pruebas; cero fallos/errores.
- Angular:97 pruebas en16 archivos; compilación production aprobada.
- Playwright:44 recorridos aprobados, Chromium y WebKit, workers1.
- API001 real con DynamoDB Local y tabla aislada pasoclaro-e2e-00220261214.
- Captura002: HTTP local integrado en CaptureJourneyIT y browser con API/S3 controlados.
- RetryAnalysisIT7 + UseExampleIT3 verifican reserva/destino únicos, respuesta Copy perdida,
  interrupción antes/después de Copy, versiones tardías, origen cruzado y avance/PDF intactos.
- Recuperación worker cubierta en DocumentProcessorIT6, DocumentClaimIT6 y GuideCacheIT3.
  Incluye reanudación OCR, evento tras COMPLETE, eliminación exacta y referencia de análisis ajena.
  Se mantuvieron esos archivos de pruebas existentes en lugar de duplicar DocumentRecoveryIT.
- UI:6 escenarios nuevos por navegador (12 ejecuciones), además de captura y regresión001:
  inválido/ilegible, retry incierto, fallo503, firma vencida, conflicto y espera120s.
  Las fixtures se sirven como texto/archivos de prueba; no acreditan reconocimiento AWS.
- Regresión001 conservada: guardar, editar, omitir, recuperar, conflicto entre pestañas, borrar y PDF.

La prueba de espera instala el reloj antes de navegar y espera el primer polling antes de avanzarlo.
No se relajó el límite de120s para corregir una carrera de inicialización del test en WebKit.
Pendientes de fase5: artefactos/CI, permisos e invocacionesAWS reales, corpusAWS, revisión humana
de seis explicaciones, nueva pruebaNVDA y mediciones reales. No se declara publicada002.
