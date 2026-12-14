# Protocolo de captura, análisis y guía

Diseño002, 2026-12-13. [HTTP](openapi.yaml) y [modelo](../data-model.md) definen formas
y persistencia. No añadir rutas públicas para worker, originales, fallos de prueba
ni invocación directa del modelo.

## 1. Autorización y POST

1. Validar sesión y DTO: basename1..120 sin separadores/control, extensión PDF/JPG/
   JPEG/PNG compatible con MIME y tamaño1..5242880. expectedDocumentId explícito y actual.
2. Acceso antes de replay; replay antes de conflictos/límites nuevos. Intención como001.
   DTO inválido422 sin reserva. Documento distinto409 DOCUMENT_CONFLICT, conservando
   archivo/borradores para decidir.
3. Crear documentId/key uploads/<session>/<document>/ controlados por servidor. Policy
   SigV4 exige bucket/key/MIME/tamaño exactos `[content-length-range,n,n]`, estado204,
   algoritmo/credential/date/token. Sin ACL/redirect. Expira como mínimo de ahora+60s,
   sesión y credenciales; si falta margen no emitir firma.
4. Confirmar META/DOC/IDEMP y reserva de análisis en transacción antes de201. Si pierde
   CAS, no entregar firma ni incrementar dos veces el consumo.
5. Angular copia fields a FormData y añade file al final, sin Bearer ni credentials:include
   o boundary manual. URL debe ser el endpoint HTTPS regional del bucket configurado.
6. S3 responde204: archivo recibido, reconocimiento pendiente. Error XML/CORS se traduce
   a mensaje local seguro; no mostrar respuestaAWS cruda.

Una firma no es de un solo uso y puede generar varias versiones durante su vigencia.
La primera que gana bind condicional queda vinculada; eventos posteriores no la cambian.
Otra captura requiere nueva intención/documento. POST incierto no se reenvía automáticamente:
consultar GET primero. Firma vencida requiere otra autorización y consume otro intento.
Replay mantiene la misma firma/fecha y no renueva credenciales. Bearer nunca va a S3.

## 2. Evento y reclamación

Evento ObjectCreated:* solo uploads/, incluyendo Copy. Procesar Records individualmente
y con tiempo restante acotado. Ignorar s3:TestEvent. Verificar eventSourceaws:s3, versión2.x,
región/bucket configurados; eventos inválidos se descartan sin registrar el payload.
Decodificar key URL una vez (+ significa espacio); validar IDs/ruta y VersionId no nulo.
No usar ETag como SHA256 ni sequencer para ordenar claves de documentos diferentes.

Comprobar sesión/vencimiento, documento activo, contexto y deadline antes de servicios.
Bind de original y claim condicionados; documento terminal o lease activa no inicia
trabajo duplicado. Claim DOC110s y uno de dos slots lógicos libres/vencidos, con dueño
sustituible. Actualizar estados DOC/META juntos: QUEUED→ANALYZING. Función90s y deadline300s.
Sin slot, fallo recuperable si retiene original, sin llamar OCR/modelo.

SDK1 intento; aplicación máximo2 por operación externa, backoff250..1500ms, intento10s
y plazo22s por servicio. OCR, caché, modelo y persistencia deben caber en90s. Bedrock
comparte sus dos intentos entre red/corrección. Async retry0/edad120s no eliminan duplicados
ni reintentos de plataforma por throttling. Crash entre llamada y confirmación puede
repetir trabajo; no prometer ejecución exactamente una vez.

## 3. Entrada y reconocimiento

HEAD y lectura de VersionId limitados a5MiB+1, hash calculado; contrastar tamaño real,
MIME/extensión/magic y decodificación. PDFBox: una página, sin contraseña/XFA y dimensiones
admitidas. ImageIO: formato/dimensiones sin materializar un raster completo. No ejecutar
JavaScript PDF, visitar enlaces ni renderizar contenido activo. Temporales acotados y
borrados en finally. Condición inválida no consume llamadaOCR.

Textract recibe S3Object.Version exacta. Análisis privado limitado conserva bloques,
confianza y geometría. Perfil revisado identifica anclas, seis etiquetas y seis instrucciones,
separadas de las zonas de respuesta. No completar una fuente con palabras de respuestas.
Cada palabra necesaria tiene Confidence≥85 y tokens ordenados exactos tras normalización
comparativa; sin fuzzy match ni interpretación semántica para admitir el formato.

Identidad ajena→UNRECOGNIZED_FORM. Baja confianza, recorte o regiones ambiguas→
UNREADABLE_DOCUMENT antes de afirmar contradicción. Instrucción legible diferente→
INCONSISTENT_FORM. Pedir captura mejor cuando no se separa o registra el plano.
No importar AcroForm/valores escritos como respuestas. P06 comprueba aislamiento del prompt.

Fuente: fieldId/instructionId/texto reconocido/página1/geometría/confianza. El texto normalizado
solo compara; UI muestra el fragmento reconocido, asociado al documento actual.

## 4. Generación y caché

Tras reconocimiento: PREPARING_GUIDE. Contexto completo de researchR06. CacheREADY válida
lee objeto/hash y usa sus seis explicaciones; un cachehit no evita reconocer el archivo.
Sin caché, lease120s con dueño. Contendiente espera≤10s, consultando cada2s; si continúa
ocupada falla de forma recuperable, sin otra generación. Lease vencida se reclama por CAS.

Prompt versionado y JSON de instrucciones verificadas/configuración, nunca texto libre de
respuesta ni credencial. Total12000 caracteres, maxTokens1500, temperatura0 y modelo regional.
Dos invocaciones totales sumando red/corrección; reservar contador antes de cada una, incluso
si el resultado es incierto. No multiplicar con retrySDK.

Aceptar solo mensaje final JSON completo con propiedades, constantes, orden, cardinalidad
y referencias exactas del esquema, texto plano≤280 caracteres/50 palabras por explicación.
Comprobar opcionalidad, requisitos externos, cifras/horas/opciones y ausencia de HTML/Markdown.
Truncado, filtro o tool_use no es una guía válida. Fallo no publica items parciales ni usa
PREPARED etiquetándolo como GENERATED.

Guardar objeto genérico inmutable y publicar referencia de caché con CAS dueño/contexto.
Nunca contiene IDs ni fuentes de una sesión. Revisión manual de seis explicaciones reales
para demo registra hashes y veredicto. Validadores automáticos no prueban equivalencia
semántica de cualquier paráfrasis; cambios de contexto exigen volver a revisar.

## 5. Publicación

Transacción DOC+META exige mismo documento activo, dueño/version/contexto, stateVersion,
acceso y fechas futuros. Worker usa updates parciales, nunca answers/revision/export/usage
de un snapshot viejo. Si META cambió por respuesta/PDF, releer y reconstruir solo las partes
documentales dentro del plazo. Si cambió documento/acceso, descartar; limpiar huérfanos.

GuideResolver verifica objeto/hash/contexto y añade las fuentes de la captura actual.
WAITING/FAILED no contiene items. Falta de objeto/permiso es fallo seguro, no guía inventada.
Guardar/exportar exige READY en solicitud y condición transaccional; PDF verifica vigencia,
revisión/bundle al publicar y descargar. UPLOAD pendiente no se anuncia COMPLETED por tener
un PDF anterior. Al quedar READY puede reutilizarse el PDF de la misma revisión/bundle.

## 6. Recuperación y plazos

Retry exige FAILED recuperable, referencia original retenida y lease de documento libre.
Reservar nuevo DOC/destino determinista e IDEMP IN_PROGRESS antes de CopyObject. Copiar
VersionId exacta y metadata fingerprint de operación/origen. Si se pierde respuesta, conciliar
DOC/HEAD/version/metadata antes de repetir. La repetición controlada puede crear otra versión,
pero primer bind/reserva permanecen. Confirmar202 tras dispatch conciliado, no tras guía lista.
Copy fallido se registra ANALYSIS_DISPATCH_FAILED; referencia retenida permite recuperación
cuando la causa sea recuperable. No dejar IN_PROGRESS indefinido tras lease/deadline.

Example: expectedDocumentId + transacción corta a EXAMPLE/docnull/PREPAREDREADY, conservando
respuestas/revisión/expiración. Worker previo pierde derecho de publicar. No cambiar al ejemplo
automáticamente después de un rechazo.

Deadline300s desde autorización/retry. GET proyecta FAILED/ANALYSIS_FAILED sin escribir al leer;
retry solo con referencia retenida y causa recuperable. Sin subida vinculada ofrecer otra
captura/ejemplo. Tras120s UI detiene polling automático con consulta explícita, sin fingir
que terminó el análisis. Nuevo intento tiene deadline nuevo sin ampliar la sesión24h.

## 7. Errores y acciones

| Condición | Estado/código | Acción |
|---|---|---|
| Declaración inválida |422 VALIDATION_FAILED antes de DOC |Elegir otro archivo; sin consumo |
| Bytes vacíos |REJECTED/EMPTY_FILE |CHOOSE_FILE, USE_EXAMPLE |
| Tamaño distinto/exceso |REJECTED/FILE_SIZE_MISMATCH o FILE_TOO_LARGE |CHOOSE_FILE, USE_EXAMPLE |
| Magic/MIME/estructura o XFA no admitidos |REJECTED/UNSUPPORTED_FILE_TYPE |CHOOSE_FILE, USE_EXAMPLE |
| PDF protegido |REJECTED/ENCRYPTED_PDF |CHOOSE_FILE, USE_EXAMPLE |
| Varias páginas |REJECTED/MULTIPLE_PAGES |CHOOSE_FILE, USE_EXAMPLE |
| Identidad ajena |REJECTED/UNRECOGNIZED_FORM |CHOOSE_FILE, USE_EXAMPLE |
| Recorte/confianza/geometría/dimensiones insuficientes |REJECTED/UNREADABLE_DOCUMENT |CHOOSE_FILE, USE_EXAMPLE |
| Condiciones legibles diferentes |REJECTED/INCONSISTENT_FORM |CHOOSE_FILE, USE_EXAMPLE |
| OCR/IA transitorio, timeout o slot ocupado |FAILED/ANALYSIS_FAILED |RETRY_ANALYSIS si original retenido; otra captura/ejemplo |
| IAM/modelo denegado o salida inválida tras dos intentos |FAILED/ANALYSIS_FAILED, retryablefalse salvo causa corregible acreditada |Otra captura/ejemplo |
| Copy fallido |FAILED/ANALYSIS_DISPATCH_FAILED |Retry solo con referencia y causa recuperable |

Cuotas3/300/20, pausa y throttling siguen Problem001/429/503, limitScope y Retry-After solo
si se repone temporalmente. No borrar avance ni reintentar automáticamente cuotas definitivas.

## 8. Seguridad y limpieza

S3 privado/versionado/TLS/SSE, IAM por rol/prefijo. API sin InvokeModel; worker sin exportación,
voz ni administración. DELETE revoca primero y limpia DOC/versiones uploads/analyses/exports.
Antes de borrar DOC/IDEMP, revocar mediante CAS y persistir RevocationMarker con el
cleanupNotBefore definido en data-model§9. DELETE repetido conserva ese límite y los
instantes originales; no inicia otro plazo. COMPLETE exige alcanzar el límite y una
pasada paginada completa sin dependientes/versiones residuales; error o presupuesto
agotado mantiene PARTIAL. Subida iniciada antes de expirar puede terminar tarde:
worker elimina su versión y cambia el marcador de COMPLETE a PARTIAL por CAS cuando
corresponda, sin reabrir acceso ni ampliar TTL. COMPLETE describe limpieza observada.
No esperar110s dentro de un DELETEHTTP25s; lifecycle respalda residuos y no se añade
un planificador. Marcador001 sin límite se migra condicionalmente según data-model§9.
Guía genérica no contiene sesión; no se elimina al borrar una captura.

Logs: requestId/documentId técnico, estado, duración, modelo, promptVersion, cacheHit y tokens.
Sin texto OCR/LLM, respuestas, filename, policy/fields/URLs firmadas, Bearer o IP. Métricas sin
sessionId como dimensión. Conservar presupuestoUSD10 de cuenta y contadores acumulados.
