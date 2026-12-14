# Preparación y gates de002

Fecha:2026-12-13 (America/Lima). Implementación en feature/002-captura-explicaciones.

## T001–T005

Contexto/remoto/rama comprobados; exclusiones verificadas. Reactor common/api/worker
con dependencias fijadas, sin módulos de voz. Configuración documental armonizada;
corpus registrado PENDING y sin hashes inventados. No se ha producido todavía P05.

PASS: verify-contracts.py valida OpenAPI raíz/001/002,6/9 operaciones y hashes001.
PASS:3 tests de proyección: válida, operación ausente y límite de guía relajado.
PASS: Maven -Plambda -DskipTests package, tres módulos. Este package no acredita
handler ni servicios OCR/IA; el gateT016 sigue pendiente. Log privado:
.local/verification/002-setup-build.log. No se ejecutaron llamadasAWS en preparación.

## GateT016 — completado

T006–T015: modelos documentales/marker, intenciones, estado CAS monotónico, configuración
por perfil, almacén privado HEAD/copia/lectura acotada, cuotas acumuladas/slots, handler,
POST firmado y DTOs/tipos001+002 implementados. La proyección inicial UPLOAD queda en
WAITING/PREPARING y no permite guardar/exportar hasta guía válida; procesamiento aún
pertenece a US1. Legacy ausente preservado y escritores obsoletos rechazados en DynamoDB
Local. Fixtures de tests existentes adaptados al contrato interno nuevo sin relajar CAS.

PASS: Maven -Plambda verify, tres módulos y sus ZIP. PASS: invocación desde ZIP extraído
con FunctionInvoker, puerto solo de test externo al ZIP y Java21 explícito: POST/Copy,
key escapada, VersionId y TestEvent ignorado. Se excluye WebFlux; core/serialization
se declaran explícitos porque el adaptador los marca provided. JsonMapper propio usa
nombre distinto al mapper del catálogo; no se habilita sobrescritura de beans.
PASS: vector públicoSigV4, policy exacta/expiry y copia de versión inmutable/conciliación.
PASS: Angular67 tests y build con tipos ampliados. Inicializador local repetido conserva
control/slots. No se ejecutaron serviciosAWS; firmas/pruebas de transporte no acreditan
POST real ni Textract/Bedrock. Logs privados002-foundation-verify.log y002-worker-runtime.log.

Resumen JUnit observado:
- common/surefire-reports: {'tests': 4, 'failures': 0, 'errors': 0, 'skipped': 0}
- api/surefire-reports: {'tests': 11, 'failures': 0, 'errors': 0, 'skipped': 0}
- api/failsafe-reports: {'tests': 16, 'failures': 0, 'errors': 0, 'skipped': 0}
- worker/surefire-reports: {'tests': 1, 'failures': 0, 'errors': 0, 'skipped': 0}
