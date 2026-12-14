# Data model: Captura y explicaciones

Fecha: 2026-12-13. Amplía el [modelo001](../001-formulario-guiado/data-model.md)
y [modelo compartido](../../docs/modelo-datos-estados.md). Una tabla existente,
PK/SK string, sin GSI/Scan; consistent reads y transacciones condicionadas.
Diseño objetivo, no migración ejecutada.

## 1. Patrones de acceso e identidad

| PK | SK | Lectura/escritura |
|---|---|---|
| SESSION#<sessionId> | META | Snapshot atómico de acceso, respuestas, documento activo y referencia de guía |
| SESSION#<sessionId> | DOC#<documentId> | Original/versiones, estado histórico y lease de un intento |
| SESSION#<sessionId> | IDEMP#<key> | Intención, reserva y respuesta confirmada de upload/retry/example y001 |
| CACHE#GUIDE#taller-demo#v1#guia-formulario-v1#<contextHash>#es | META | Lease y referencia a guía genérica validada |
| CONTROL#DEMO | LIMITS | enabled y contadores acumulados existentes/nuevos |
| CONTROL#WORKER | SLOT#1 o SLOT#2 | Lease temporal de procesamiento activo |

META e idempotencia conservan límite64KiB; DOC≤16KiB; OCR extenso vive en S3.
Query por partición/prefijo solo para limpieza/historial interno. API no lista
sesiones/personas; no se expone un endpoint público para original, análisis o caché.
Identificadores se producen mediante puerto de IDs sustituible; Clock inyectado.

## 2. Session/META

Conservar todos los atributos001, especialmente tokenHash, expiresAt original,
revision, answers, export y sus condiciones de acceso. Cambios:

| Campo | Tipo/regla |
|---|---|
| stateVersion | Entero interno≥0; aumenta exactamente1 por cambio de META confirmado, incluso estado/lease/exportación. No sale en HTTP ni sustituye revision. |
| inputMode | EXAMPLE o UPLOAD. Creación UPLOAD sin documento empieza PREPARING. |
| activeDocument | null o DocumentSummary completo; reemplaza UUID reservado en001. El resumen se actualiza en la misma transacción que DOC. |
| guide | Reference con status WAITING/READY/FAILED, origin null/PREPARED/GENERATED, referencia privada inmutable cuando READY y documentId correspondiente. No guardar los seis textos aquí. |
| usage.documentAttempts | Entero0..3, reservado junto con DOC/IDEMP; cuenta autorización nueva o reanálisis, no replay/evento duplicado. |
| updatedAt | UTC, max(Clock.now, previo+1ms) para cada cambio confirmado. No altera createdAt/expiresAt. |
| currentStep/currentFieldId | PREPARATION/null si guía no lista; si READY, cálculo001 FORM/REVIEW/RESULT. |

**DocumentSummary** coincide con el esquema HTTP Document: documentId, status,
fileName base≤120, contentType, fileSizeBytes declarado, pageCount nullable,
createdAt, updatedAt, problem nullable. Sin key/VersionId/token/lease ni textoOCR.
Los seis confirmed slots permanecen idénticos al cambiar/reintentar documento.

**Guide.Reference** añade contextHash cuando GENERATED y conserva objectKey,
versionId/sha256 privados. WAITING/FAILED sin objetos/items/origen publicable.
PREPARED usa recurso revisado001; GENERATED apunta al objeto genérico inmutable y
al documentId activo para construir referencias de origen de la sesión.

## 3. InputDocument/DOC

| Campo | Regla |
|---|---|
| sessionId/documentId | UUID, coinciden con clave/partición |
| templateId/templateVersion | taller-demo/v1, inmutables |
| templateAssetHash/recognitionProfileHash | Bundle/perfil esperados al autorizar; un worker de otro contexto no publica silenciosamente |
| fileName/contentType/declaredSizeBytes | Metadatos declarados validados antes de reservar, nunca usados como keyS3 |
| uploadKey | uploads/<sessionId>/<documentId>/original.<extCanónica>, controlada por servidor |
| uploadExpiresAt | min(now+60s, sessionExpiry, credentialExpiry), solo inicial; replay no renueva |
| original | null hasta primer bind válido; ObjectReference con bucket lógico configurado, key, VersionId, tamaño observado y SHA256 calculado |
| retainedSource | Solo retry: referencia exacta del original previo copiable. Nunca apunta a latest ni a datos de otra sesión. Permite reconciliar copy. |
| dispatch | NONE/PENDING/CONFIRMED/FAILED interno; copyFingerprint y destino determinista para retry |
| status | AWAITING_UPLOAD, QUEUED, ANALYZING, PREPARING_GUIDE, READY, REJECTED o FAILED |
| problem | code/message/retryable/actions del contrato; null mientras no hay error |
| createdAt/updatedAt/deadlineAt | UTC; deadline autorización/retry+300s, limitado por expiresAt para publicar |
| leaseOwner/leaseUntil | ID sustituible y fecha absoluta; claim110s. Nunca prolonga sesión/deadline |
| analysis | Referencia de OCR/resultado privado cuando existe; no sale en snapshot |
| recognizedSources | Seis fragmentos verificados o referencia de análisis, instructionId/fieldId/page/geometry/confianza; sin valores escritos en zonas de respuesta |
| guideContextHash | Contexto exacto de generación/caché |
| expiresAt | TTL heredado de sesión, no del momento del retry |

**ObjectReference**: key, versionId, sha256 y sizeBytes. La versión original se
vincula una sola vez bajo condición attribute_not_exists(original.versionId) o
original aún null. Eventos de la misma key con otra versión no la sustituyen.
El tamaño/hash se completa tras lectura acotada; no se confía en ETag como SHA256.
`original` debe poder representar primero key/version/size y luego hash verificado,
sin cambiar la versión durante esa transición.

El historial DOC es técnico, no una API de documentos. La guía visible siempre
proviene de META y DOC **activo**, nunca del último evento recibido.

## 4. IdempotentIntent

Reutilizar001: fingerprint de método+ruta+JSON canónico, status IN_PROGRESS/COMPLETED,
dueño/lease35s, código/cuerpo recordado, expiresAt. Añadir payload interno mínimo
para documentId destino, reserva de intento y fingerprint de copy, sin textoOCR.

- Upload: construir documento/clave y política, confirmar reserva global/sesión,
  META+DOC+IDEMP en una transacción antes de responder201. Si falla, no entregar
  autorización utilizable. Mismo key/body reproduce exactamente política y expiración.
- Example: transición corta y respuesta confirmadas atómicamente.
- Retry: reservar destino/contadores e IN_PROGRESS antes de CopyObject. Recuperar
  resultado por DOC/HEAD metadata/copyFingerprint si hubo interrupción. Mismo intento
  no crea otro documentId ni otra reserva. Confirmar202 después de reconciliar dispatch.
- Antes de replay comprobar token/vigencia; luego replay antes de conflictos de
  documento/revisión. No mutar METADATA para devolver una respuesta ya confirmada.
- Firmas incluyen credenciales temporales, se guardan solo en respuesta privada
  recordada; nunca en logs/toString, GET de sesión ni navegador persistente.

## 5. GenericGuideCache

| Campo | Regla |
|---|---|
| contextHash | SHA256 de configuración canónica: schema/instrucciones, perfilOCR, promptVersion+bytes completos, esquemaSalida, modelo/región/idioma y parámetros |
| status | GENERATING o READY; fallo recuperable libera lease condicionalmente |
| leaseOwner/leaseUntil | Propietario y120s; otro worker espera≤10s cada2s |
| objectReference | guides/<contextHash>/<contentSha256>.json + VersionId/hash, soloREADY |
| sourceInstructionIds | Seis IDs canónicos; sin sessionId/documentId/VersionId de upload |
| modelId/promptVersion/modelUsage | Trazabilidad técnica/consumo, sin cuerpos ni respuestas |

Contenido genérico: seis fieldId/instructionId/explanation validados. No TTL diario.
La revisión manual para demo se registra con hashes en docs/verificacion; no añade
un estado de aprobación ni endpoint de moderación no previsto en spec.
La API al resolver guía comprueba versión/hash/contexto y añade source.text de la
instrucción realmente reconocida, página1 y documentId **actual**. En PREPARED, texto
canónico de plantilla y documentId null. Cachehit no omite OCR del archivo actual.

## 6. DemoControl y WorkerSlot

Control existente conserva enabled, sessionsCreated y contadores001. Nuevos campos:
analysisAttempts≤300 y bedrockInvocations≤20. Inicialización usa if_not_exists o
updates condicionados; jamás PutItem que reinicie datos. Cada autorización/retry
reserva globalAnalysis y usage.documentAttempts junto con cambios de sesión.
Cada invocación Bedrock reserva1 antes de llamar, incluidos red/corrección. No
reembolsar llamadas inciertas. Guía en caché/replay no incrementan Bedrock.

Slots1/2: owner, documentId, leaseUntil. Claim junto con leaseDOC y condicionesMETA
cuando sea posible; update solo si libre/vencido, release solo por mismo dueño.
No usar Scan ni contador global que pueda quedarse inflado tras crash. Sin slot:
FAILED/ANALYSIS_FAILED recuperable si original retenido, sin invocar OCR/modelo.
Una lease lógica no evita que Lambda reciba otras invocaciones ni reserva capacidad.

## 7. Transiciones y condiciones

```text
Crear EXAMPLE → ACTIVE, guía PREPARED/READY
Crear UPLOAD → PREPARING, guía WAITING, document=null
Autorizar upload → AWAITING_UPLOAD / guía WAITING / PREPARING
Evento válido → QUEUED → ANALYZING → PREPARING_GUIDE → READY
Validación de contenido → REJECTED / guía FAILED
Fallo de servicio/ejecución → FAILED / guía FAILED
Reintentar recuperable → nuevo documento y nueva clave; conserva respuestas
Usar ejemplo → document=null / EXAMPLE / PREPARED/READY; conserva respuestas
```

Estado público de sesión: guía noREADY→PREPARING; guíaREADY+PDFvigente→COMPLETED;
restoACTIVE. Documento REJECTED/FAILED no significa sesiónrevocada. Después300s GET
proyecta FAILED/ANALYSIS_FAILED sin write; retryable solo con original retenido y
causa recuperable. A los120s UI deja polling automático, sin declarar deadline300s.

| Escritura | Condiciones adicionales al acceso/vigencia/CAS |
|---|---|
| Guardar respuesta | expectedRevision y guíaREADY/contexto/documento coincidentes |
| Autorizar captura | expectedDocumentId igual al activo o null; límites; sin export lease activa que esté publicando |
| Reanalizar | documentoFAILED recuperable, original vigente, sin leaseDOC aún activa, intento disponible |
| Usar ejemplo | expectedDocumentId, invalida doc activo y conserva revisión/respuestas |
| Claim worker | activo igualDOC, sin resultado/lease vigente, versión esperada, plazo futuro, slot disponible |
| Publicar worker | mismoDOC/dueño/version/contexto, sesión/plazo vigentes; update parcial a guía/doc/progreso/stateVersion |
| Exportar/descargar | guíaREADY/correspondencia; revisión/bundle actuales, revalidar al publicar/servir |
| Revocar | token correcto; tombstone primero, luego limpieza acotada/repetible |

No hacer ConditionCheck y Update del mismo META en una TransactWriteItems; incorporar
las condiciones a su Update. Si worker pierde CAS por un guardado/PDF, releer y
reintentar publicación parcial sin restaurar respuestas y dentro de deadline; si
cambió documento/guía/acceso, descartar resultado. Backoff acotado, no bucle infinito.

## 8. Compatibilidad001 y despliegue

- stateVersion ausente=0, pero condición física es attribute_not_exists. Primera
  escritura agrega1. Todas las posteriores comparan igualdad y agregan1.
- usage sin documentAttempts=0; conservar confirmedWrites/exportGenerations.
  No comparar usage legacy con mapa enriquecido; usar valores raw o condiciones
  de atributos ausentes. Prueba carga la fila exacta, no un record reserealizado.
- activeDocument001 es null. Migración soporta esa representación; UUID no nulo
  reservado sin DOC no se inventa como reconocido: falla cerrada y permite ejemplo.
- Guide/export001 y bundles conservan representación y hashes. Campos opcionales
  nuevos omitidos cuando faltan, como templateAssetHash legacy ya resuelto en001.
- Desplegar con mutationsEnabled=false y drenaje de escritores anteriores antes
  de habilitar002. Nunca activar worker002 contra API001 en ejecución.
- Reversión a001 no debe deserializar sesionesUPLOAD de002 como EXAMPLE. Preferir
  rollforward; una reversión requiere deshabilitar captura/worker, drenar y usar
  artefacto compatible o rechazar esas sesiones explícitamente. No borrar datos
  para forzar compatibilidad ni sobrescribir bundles publicados.

## 9. Objetos, retención y revocación

| Prefijo | Tipo/retención |
|---|---|
| templates/taller-demo/v1/bundles/<hash>/ | Assets001 existentes inmutables; nuevos contextos no sobrescriben |
| templates/taller-demo/v1/recognition/<profileHash>/ | PerfilOCR revisado inmutable, empacado/hash en manifiesto002 |
| uploads/<sessionId>/<documentId>/ | Original/copia, versiones actuales/noactuales1día |
| analyses/<sessionId>/<documentId>/ | OCR privado acotado y fuentes verificadas,1día |
| guides/<contextHash>/<sha256>.json | Guía genérica sin datos de sesión, sin caducidad diaria |
| exports/<sessionId>/ | PDF001, reglas existentes y lifecycle1día |

### Marcador de revocación persistido

La primera revocación sustituye META por **RevocationMarker** mediante CAS sobre
stateVersion/acceso/vigencia. Se calcula y persiste el límite antes de eliminar DOC
e IDEMP; un cambio concurrente obliga a releer antes de confirmar. Los DOC históricos
se consultan por la partición de sesión, sin Scan. El marcador no conserva respuestas,
texto OCR, guía, firmas ni credenciales temporales.

| Campo | Tipo/regla |
|---|---|
| sessionId | UUID de la sesión; conserva las claves SESSION#<id>/META. |
| tokenHash | Hash de token original, para autorizar DELETE repetido; nunca el token. |
| accessState | Constante REVOKED; no puede volver a ACTIVE. |
| revokedAt | Instant UTC de la primera revocación, inmutable. |
| expiresAt | TTL original de sesión, sin ampliación al revocar o limpiar. |
| cleanupState | REQUESTED, PARTIAL o COMPLETE. REQUESTED al confirmar revocación; PARTIAL si queda trabajo/espera/error; COMPLETE solo bajo la condición inferior. |
| cleanupNotBefore | Instant UTC obligatorio, calculado una sola vez al revocar según la fórmula inferior. DELETE repetido no lo recalcula ni prolonga. |
| stateVersion | Versión interna previa+1 al revocar; aumenta en cada cambio confirmado del marcador para proteger actualizaciones concurrentes. |

Fórmula: cleanupNotBefore = max(revokedAt + 110s, máximo uploadExpiresAt de los DOC
reservados, máximo leaseUntil de los DOC, leaseUntil de exportLease e intenciones
pendientes que existan). Valores ausentes no participan. El margen110s corresponde
a la lease del worker y cubre los plazos API/firmas más cortos; se conserva aunque
no se observen trabajos activos. La lectura de límites y el CAS garantizan que no
se pierda una autorización/lease que se confirmó antes de revocar.

POST firmado puede haberse iniciado antes de revocar o caducar y terminar tarde.
Worker comprueba revocación antes de consumir/publicar y elimina esa versión cuando
sea posible. COMPLETE significa **limpieza observada**, no una garantía de ausencia
de escrituras futuras: requiere Clock.now >= cleanupNotBefore y una pasada paginada
completa sin filas dependientes ni versiones/marcadores de sesión residuales, dentro
del presupuesto de la solicitud. Un límite de tiempo o error conserva PARTIAL.
Si aparece un objeto/evento tardío, el worker cambia COMPLETE a PARTIAL mediante CAS
sobre marcador REVOKED, sin modificar revokedAt/cleanupNotBefore/TTL, y elimina sus
objetos cuando sea posible. Otra pasada puede volver a COMPLETE. Si el marcador ya
fue retirado por TTL, el acceso sigue bloqueado y Lifecycle respalda residuos.

DELETE responde204 después de revocar e intentar limpieza acotada; no espera110s.
DELETE repetido conserva el marcador y reanuda el trabajo con la misma fecha límite.
No se añade un planificador. Para marcadores001 sin cleanupNotBefore, inicializarlo
condicionalmente a revokedAt+110s; si falta revokedAt, fijar ambos a partir del Clock
una sola vez. Aceptar PENDING legacy como REQUESTED al migrar. No reabrir sesión,
no ampliar TTL ni marcar COMPLETE sin nueva inspección por confiar en el valor viejo.
TTL/Lifecycle son asíncronos. Ningún objeto privado se entrega por URL pública.

## 10. Índice de campos para trazabilidad

Este índice nombra los campos de las secciones anteriores sin añadir restricciones.
Los enlaces desde tasks apuntan a cada entidad; su definición canónica sigue siendo
la sección indicada. Los campos heredados de001 conservan su contrato original.

<a id="dm-session"></a>
### Session

Secciones2,7 y8: `Session.stateVersion`, `Session.inputMode`, `Session.activeDocument`,
`Session.guide`, `Session.usage.documentAttempts`, `Session.updatedAt`,
`Session.currentStep`, `Session.currentFieldId`. Se conservan `Session.tokenHash`,
`Session.expiresAt`, `Session.revision`, `Session.answers` y `Session.export` de001.

<a id="dm-document-summary"></a>
### DocumentSummary

Sección2 y esquema HTTP Document: `DocumentSummary.documentId`, `DocumentSummary.status`,
`DocumentSummary.fileName`, `DocumentSummary.contentType`, `DocumentSummary.fileSizeBytes`,
`DocumentSummary.pageCount`, `DocumentSummary.createdAt`, `DocumentSummary.updatedAt`,
`DocumentSummary.problem`. El problema incluye `DocumentSummary.problem.code`,
`DocumentSummary.problem.message`, `DocumentSummary.problem.retryable` y
`DocumentSummary.problem.actions`, definidos por DocumentProblem del contrato HTTP.

<a id="dm-guide-reference"></a>
### Guide.Reference

Sección2: `Guide.Reference.status`, `Guide.Reference.origin`, `Guide.Reference.objectKey`,
`Guide.Reference.versionId`, `Guide.Reference.sha256`, `Guide.Reference.documentId`,
`Guide.Reference.contextHash`. Los items y sus fuentes se resuelven según sección5;
la referencia no almacena las explicaciones en META.

<a id="dm-input-document"></a>
### InputDocument

Sección3: `InputDocument.sessionId`, `InputDocument.documentId`, `InputDocument.templateId`,
`InputDocument.templateVersion`, `InputDocument.templateAssetHash`,
`InputDocument.recognitionProfileHash`, `InputDocument.fileName`, `InputDocument.contentType`,
`InputDocument.declaredSizeBytes`, `InputDocument.uploadKey`, `InputDocument.uploadExpiresAt`,
`InputDocument.original`, `InputDocument.retainedSource`, `InputDocument.dispatch`,
`InputDocument.copyFingerprint`, `InputDocument.status`, `InputDocument.problem`,
`InputDocument.createdAt`, `InputDocument.updatedAt`, `InputDocument.deadlineAt`,
`InputDocument.leaseOwner`, `InputDocument.leaseUntil`, `InputDocument.analysis`,
`InputDocument.recognizedSources`, `InputDocument.guideContextHash`, `InputDocument.expiresAt`.
copyFingerprint es el dato de conciliación descrito en la fila dispatch; no se impone
una disposición física adicional. recognizedSources conserva los campos de fuente,
texto, página, geometría y confianza de la sección3.

<a id="dm-object-reference"></a>
### ObjectReference

Sección3: `ObjectReference.key`, `ObjectReference.versionId`, `ObjectReference.sha256`,
`ObjectReference.sizeBytes`. El hash puede estar pendiente entre bind y validación,
sin cambiar la versión que ya quedó vinculada.

<a id="dm-intent"></a>
### IdempotentIntent

Sección4 y [índice canónico001](../001-formulario-guiado/data-model.md#dm-intent):
`IdempotentIntent.idempotencyKey`, `IdempotentIntent.requestHash`, `IdempotentIntent.status`,
`IdempotentIntent.leaseOwner`, `IdempotentIntent.leaseUntil`, `IdempotentIntent.responseStatus`,
`IdempotentIntent.body`, `IdempotentIntent.generationReserved`, `IdempotentIntent.expiresAt`.
El payload documental mínimo se corresponde con InputDocument.documentId, dispatch y
copyFingerprint; no incluye texto OCR. No cambia el significado de generationReserved
para exportaciones001.

<a id="dm-guide-cache"></a>
### GenericGuideCache

Sección5: `GenericGuideCache.contextHash`, `GenericGuideCache.status`,
`GenericGuideCache.leaseOwner`, `GenericGuideCache.leaseUntil`,
`GenericGuideCache.objectReference`, `GenericGuideCache.sourceInstructionIds`,
`GenericGuideCache.modelId`, `GenericGuideCache.promptVersion`, `GenericGuideCache.modelUsage`.

<a id="dm-control"></a>
### DemoControl

Sección6: `DemoControl.enabled`, `DemoControl.sessionsCreated`,
`DemoControl.analysisAttempts`, `DemoControl.bedrockInvocations`. Contadores001 se conservan.

<a id="dm-worker-slot"></a>
### WorkerSlot

Sección6: `WorkerSlot.owner`, `WorkerSlot.documentId`, `WorkerSlot.leaseUntil`.
Las dos claves SLOT#1/SLOT#2 y su partición son las de la sección1.

<a id="dm-revocation-marker"></a>
### RevocationMarker

Sección9, tabla y fórmula del marcador: `RevocationMarker.sessionId`,
`RevocationMarker.tokenHash`, `RevocationMarker.accessState`, `RevocationMarker.revokedAt`,
`RevocationMarker.expiresAt`, `RevocationMarker.cleanupState`,
`RevocationMarker.cleanupNotBefore`, `RevocationMarker.stateVersion`.
El marcador reemplaza META, no crea otra fila ni una API nueva.
