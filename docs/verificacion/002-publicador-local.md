# Publicador002: verificación local

Fecha: 2026-12-14. Alcance: T056, sin publicación AWS.

El artefactoCI se valida antes de extraer herramientas/runtime/web/assets. Se
rechazan revisión mezclada, inventario incompleto, candidato local, rutas inseguras
y staging ocupado por otro manifiesto. La extracción del mismo artefacto es repetible.

Prepare crea/audita el change set sin ejecutar. Apply requiere seis explicaciones
revisadas y revalida la caché real sin generar otra guía. Adquiere lock y pausa el
control, deshabilita eventos, espera225s y resuelve pendientes mediante updatesCAS.
Publica funciones pareadas con eventos apagados, assets inmutables y web aprobada.
Enable audita de nuevo antes de habilitar eventos y reanudar. Ante fallo conserva
pausa/lock; Recover recupera el mismo candidato compatible, sin API001 antigua.

La prueba DynamoDB Local ejecutó el drenaje real: conserva respuestas, revisión,
TTL, exportación y uso; la repetición no duplica invalidaciones. RequireExisting
preserva contadores7/1/2 y enabled=false; rechaza control ausente sin recrearlo.
Las pruebas del protocolo cubren orden, errores, revisión de guía, lock, recuperación
e idempotencia. No son evidencia de permisos o aceptación de CloudFormation real.

Herramientas: 23 pruebasNode y24 pruebasPython, todas aprobadas; además1 integración
real del operador contra DynamoDB Local. SAM lint y cfn-guard se vuelven a ejecutar
sobre el template con EnableDocumentEvents. Logs privados en .local/verification;
no se versionan credenciales, políticas firmadas, IDs de cuenta ni respuestasOCR.

T057–T065 siguen requiriendo servicios reales, CI/release, corpus, seguridad,
rendimiento y una nueva comprobación manualNVDA. El artefacto local solo puede
obtener CANDIDATE_PASS y no puede publicarse.

Reactor completo final: common13 + worker49 + API58 =120 pruebasJava, cero
fallos/errores/omitidas. ZIP API/worker, conversiónS3 real del adaptador y recursos
Java/Angular verificados. SAM lint/cfn-guard PASS. Artefacto local completo obtuvo
CANDIDATE_PASS; no es un artefactoCI ni se publicó.

CI funcional17335976084fa533002f44ff7b9a5d29fb1662a5: runs49308944346 y49308963845
PASS. La regresión adicional del presupuesto eleva las pruebasPython a25; el
preflight del CLI compilado se vuelve a ejecutar tras empaquetar. El frontend
extraído se probó en Chromium/WebKit, cuatro ejecuciones adicionalesPASS.
La pruebaAWS encontró un bloqueoSCP real enT057; véase002-aws-preflight.md.
