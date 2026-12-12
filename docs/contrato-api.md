# PasoClaro: contrato de la API

Fecha: 2026-12-12. Contrato 1.0.0, OpenAPI 3.1.1. Estado: definición validada,
pendiente de implementar y comprobar contra Spring Boot y Angular.

La fuente del contrato HTTP es [contracts/openapi.yaml](../contracts/openapi.yaml).
Los [ejemplos JSON](../contracts/README.md) usan datos ficticios, firmas simuladas y
dominios `.invalid`; no son credenciales ni autorizaciones utilizables.

## 1. Convenciones

- Base: `/api/v1`. Local: `http://localhost:8080/api/v1`.
- La URL de API Gateway se configurará al desplegar; no se presume una URL pública.
- JSON UTF-8, propiedades en camelCase y mensajes para la persona en español.
- Identificadores UUID, fechas UTC RFC 3339 y tamaños en bytes.
- Las solicitudes JSON aceptan solamente las propiedades definidas.
- `Cache-Control: no-store` en respuestas de aplicación, incluidos PDF, audio y errores.
- `X-Request-Id` identifica la solicitud sin incluir respuestas ni tokens.
- `revision` empieza en cero y aumenta una vez por guardado confirmado; no aumenta
  por consultar, leer, analizar o exportar.
- `x-feature` indica si una operación se incorpora en 001, 002 o 003.
- `Location` de creación incluye `/api/v1` y se resuelve desde el origen de la API.
  Las propiedades `downloadPath` y `audioPath` se concatenan con apiBaseUrl, que ya
  incluye esa base; no se resuelven desde el origen de la web de Amplify.
- `form` contiene campos, reglas, catálogos e instrucciones revisadas. `guide` contiene
  explicaciones con sus referencias. El cliente no inventa validaciones ni considera
  reconocido un documento por haber recibido autorización de subida.

## 2. Operaciones

Todas las rutas siguientes son relativas a `/api/v1`.

| Método y ruta | Resultado | Entrega |
|---|---|---|
| `POST /sessions` | `201`: sesión y token; guía preparada cuando corresponda. | 001 |
| `GET /sessions/{sessionId}` | `200`: formulario, guía, respuestas, progreso y exportación. | 001 |
| `PATCH /sessions/{sessionId}/answers/{fieldId}` | `200`: respuesta validada y snapshot confirmado. | 001 |
| `POST /sessions/{sessionId}/export` | `200`: PDF generado o reutilizado para la revisión solicitada. | 001 |
| `GET /sessions/{sessionId}/exports/{exportId}/content` | `200 application/pdf`: descarga autenticada. | 001 |
| `DELETE /sessions/{sessionId}` | `204`: acceso revocado y limpieza solicitada. | 001 |
| `POST /sessions/{sessionId}/upload` | `201`: POST firmado y nuevo documento activo. | 002 |
| `POST /sessions/{sessionId}/analysis/retry` | `202`: reanálisis aceptado de un original retenido. | 002 |
| `POST /sessions/{sessionId}/example` | `200`: guía de ejemplo conservando respuestas. | 002 |
| `POST /sessions/{sessionId}/speech` | `200`: metadatos y ruta de audio autorizado. | 003 |
| `GET /sessions/{sessionId}/speech/{audioId}/content` | `200 audio/mpeg`: audio privado. | 003 |
| `POST /sessions/{sessionId}/transcription` | `200`: WebSocket temporal y parámetros de audio. | 003 |

Las cuatro rutas añadidas a las ocho previstas permiten descargar con control de
sesión, reintentar el análisis y volver al ejemplo conservando el avance. No añaden
servicios AWS ni formularios al alcance.

## 3. Acceso anónimo por sesión

`POST /sessions` es público. El backend genera un token aleatorio de 32 bytes,
codificado base64url sin padding; lo entrega una sola vez y conserva su hash.
El navegador guarda identificador y token para retomar desde ese navegador.

Las otras once operaciones exigen:

```http
Authorization: Bearer <token-opaco>
```

El token no es JWT, no identifica una cuenta y no se añade a rutas ni consultas.
GET nunca devuelve el token ni su hash. La vigencia es de 24 horas desde la creación,
sin renovación por actividad. El backend comprueba el vencimiento aunque DynamoDB
todavía no haya limpiado el registro por TTL.

- Falta de cabecera o formato incorrecto: `401 AUTHENTICATION_REQUIRED`.
- Token con formato válido pero ajeno, o sesión desconocida: `404 SESSION_NOT_FOUND`.
  La respuesta no permite distinguir ambas situaciones.
- Token correcto de una sesión vencida o revocada: `410 SESSION_UNAVAILABLE`.
- Un PDF o audio ajeno devuelve `404 RESOURCE_NOT_FOUND`.

Al borrar se confirma primero la revocación. Repetir DELETE con el token correcto y
el marcador de revocación vigente devuelve `204`. La limpieza física puede terminar
después; TTL y S3 Lifecycle no representan borrado instantáneo.

## 4. Crear y retomar

```http
POST /api/v1/sessions
Content-Type: application/json
```

```json
{
  "templateId": "taller-demo",
  "templateVersion": "v1",
  "inputMode": "EXAMPLE"
}
```

EXAMPLE devuelve una guía revisada lista para responder. UPLOAD crea una sesión en
preparación que espera el documento. La respuesta completa está en
[session-created.json](../contracts/examples/session-created.json).

La creación no usa idempotencia ni reintento automático. Si se pierde la respuesta
antes de conservar el token, otro intento crea una sesión diferente; la anterior
queda inaccesible y vence con su plazo original. Se mantiene así el token original
fuera de la persistencia, sin introducir recuperación de credenciales para la demo.

Al retomar se consulta GET. El cliente restaura respuestas confirmadas y el paso
persistido. Los borradores locales no tienen recuperación garantizada al cerrar.
Cambiar de pregunta sin guardar no actualiza el punto de recuperación del servidor.
La navegación entre preguntas se mantiene localmente en Angular.

El paso persistido es PREPARATION mientras la guía no está lista. Después, FORM
señala el primer campo sin confirmar; al confirmar los seis pasa a REVIEW y,
al generar el PDF vigente, a RESULT. Los pasos que no son FORM llevan
`currentFieldId: null`. El apoyo sin visitar no impide exportar si los cinco
obligatorios son válidos. Editar desde Revisión y regresar a ella es un estado local.

## 5. Guardar, omitir y resolver conflictos

```http
PATCH /api/v1/sessions/{sessionId}/answers/nombreCompleto
Authorization: Bearer <token-opaco>
Idempotency-Key: 88888888-8888-4888-8888-888888888888
Content-Type: application/json
```

```json
{
  "value": "Ana Pérez Demo",
  "confirmed": true,
  "expectedRevision": 0
}
```

El backend aplica las reglas de la [spec 001](../specs/001-formulario-guiado/spec.md),
guarda una respuesta y devuelve el snapshot con la revisión incrementada.
Angular anuncia Guardado y avanza después de ese `200`.

La omisión del apoyo usa el mismo PATCH:

```json
{
  "value": null,
  "confirmed": true,
  "expectedRevision": 5
}
```

| Representación | Significado |
|---|---|
| `answers.apoyoPreferido: null` | Campo todavía sin respuesta confirmada. |
| Objeto con `value: null` y `displayValue: "No indicado"` | Omisión confirmada. |
| Objeto con `value: "sin-apoyo"` | Selección explícita de «No solicito apoyo». |

Los cinco obligatorios no admiten null. Las opciones se envían mediante identificadores
como `centro`, `alfabetizacion-digital` y `manana`; la API devuelve además las etiquetas
para Revisión y PDF.

Se rechazan controles y saltos de línea antes de normalizar. Después se aplica NFC,
se recortan extremos y se reducen espacios consecutivos. Los límites de 2–80 y 5–140
se cuentan en grafemas. `maxLength: 1024` es un límite de transporte; no sustituye
la validación específica del campo después de normalizar.

Una `expectedRevision` desactualizada produce `409 REVISION_CONFLICT` sin escribir.
Angular conserva el borrador, consulta GET y permite revisar qué valor confirmar.
No sobrescribe silenciosamente el avance de otra pestaña.

## 6. Reintentos e idempotencia

Exigen `Idempotency-Key`: guardar respuesta, autorizar subida, reanalizar, usar el
ejemplo y exportar. DELETE ya tiene comportamiento idempotente. Los POST de voz
emiten autorizaciones nuevas; no se abren conexiones ni reproducciones adicionales
automáticamente.

1. Angular crea un UUID por intención y lo conserva hasta recibir confirmación.
2. Reintentar la misma intención usa la misma clave, ruta, método y JSON.
3. El backend comprueba acceso antes de buscar la intención previa.
4. Un resultado `2xx` ya confirmado se reproduce sin repetir efectos y lleva
   `Idempotency-Replayed: true`. Angular consulta GET para recuperar el avance actual.
5. Cambiar ruta o JSON con la misma clave produce `409 IDEMPOTENCY_KEY_REUSED`.
6. Una ejecución pendiente produce `409 REQUEST_IN_PROGRESS` con `Retry-After`.

La intención se recuerda hasta el vencimiento. La idempotencia se comprueba antes
que la revisión: repetir una escritura confirmada no falla solamente por haber
aumentado revision. Un error de validación no es una escritura confirmada; corregir
el valor representa una nueva intención.

Reproducir una autorización no prolonga su vencimiento. Para obtener otra autorización
S3 se usa una intención nueva y el identificador del documento actualmente activo.
Los GET de PDF y audio comprueban pertenencia y vigencia en cada solicitud.

## 7. Documento, captura y procesamiento

La subida declara nombre base, MIME, tamaño y `expectedDocumentId`. Este último vale
null si no existe documento activo. Un identificador diferente produce
`409 DOCUMENT_CONFLICT`, evitando sustituciones concurrentes sin aviso.

Límite técnico: **5 242 880 bytes (5 MiB)**. Tipos: `application/pdf`, `image/jpeg`
e `image/png`. La extensión debe corresponder al MIME. El worker comprueba contenido
real, una página, ausencia de contraseña y correspondencia con `taller-demo / v1`.

La API devuelve `upload.url`, `upload.fields` y `expiresAt`. Angular copia los campos
en FormData sin modificarlos y añade el archivo al final. No envía el Bearer a S3
ni fija manualmente el boundary multipart.

La política fija clave, MIME, tamaño declarado y vencimiento. S3 permite condiciones
de tamaño y caducidad en esa política.
[Referencia AWS](https://docs.aws.amazon.com/AmazonS3/latest/developerguide/sigv4-HTTPPOSTConstructPolicy.html).

Después del `204` de S3 se consulta GET con una sola solicitud de polling en vuelo,
inicialmente cada dos segundos y respetando `pollAfterSeconds` o `Retry-After`.
Tras dos minutos sin confirmación, la pantalla informa que sigue esperando y ofrece
consultar de nuevo o usar el ejemplo; no afirma que el trabajo terminó.

```text
AWAITING_UPLOAD → QUEUED → ANALYZING → PREPARING_GUIDE → READY
                              └───────────────→ REJECTED o FAILED
```

REJECTED requiere corregir o sustituir el archivo. FAILED puede permitir reanálisis
si `problem.retryable` es verdadero. Solo READY permite presentarlo como reconocido.
Antes no se guardan nuevas respuestas ni se genera otro PDF desde esa captura;
las respuestas previamente confirmadas se conservan.

El reanálisis crea otro identificador y una copia privada en `uploads/`. El evento
`ObjectCreated:Copy` activa el mismo worker. Sus escrituras comprueban sesión vigente
y coincidencia con el documento activo. Eventos repetidos o tardíos no reemplazan
una guía nueva ni respuestas. No requiere otra Lambda ni una cola en el MVP.

`POST /example` cambia a la guía revisada sin modificar plantilla, respuestas,
revisión o vencimiento, e invalida resultados pendientes del documento anterior.

## 8. Exportación y descargas autorizadas

```json
{
  "expectedRevision": 6,
  "reviewConfirmed": true
}
```

El backend comprueba revisión y cinco obligatorios, genera o reutiliza el PDF y
responde cuando está disponible. El apoyo omitido aparece como «No indicado».
El servidor conoce valores confirmados; Angular bloquea exportar mientras tenga
borradores pendientes de guardar o descartar.

`downloadPath` se concatena con `apiBaseUrl`. Angular solicita esos bytes con Bearer,
recibe un Blob y ofrece la descarga. No abre una ruta anónima ni añade tokens a URLs.
Un PDF ajeno devuelve `404` y una revisión anterior, `409 EXPORT_OUTDATED`.

**Los PDF y audios se sirven por la API, sin redirección a enlaces S3 firmados.**
Esto permite bloquear nuevas descargas al revocar la sesión. S3 continúa privado y
la subida sigue siendo directa mediante POST temporal. Los binarios servidos por la
API se limitan a 2 MiB. Un resultado inesperadamente mayor produce un error,
conservando el avance, y requiere corregir la generación.

Un archivo descargado, un Blob recibido o una transferencia ya autorizada no pueden
retirarse del dispositivo. La UI detiene y libera reproducciones y objetos temporales
al abandonar la sesión.

## 9. Voz

`POST /speech` admite QUESTION, ORIGINAL_INSTRUCTION, CONFIRMED_ANSWER, DRAFT_ANSWER
y SUMMARY. Instrucciones, valores confirmados y resumen proceden del servidor.
Solo nombre y domicilio admiten lectura de un borrador enviado por el cliente,
acotado al campo y sin SSML. Leerlo no confirma ni guarda respuestas.

La voz objetivo de Polly es Lupe, motor neural y es-US. La API devuelve voiceId y
languageCode efectivos según la [configuración AWS](configuracion-aws.md); el acceso
efectivo aún debe comprobarse. Cada acceso de audio vence a los cinco minutos o al
vencer la sesión, lo que ocurra primero.

El dictado usará español `es-US`, admitido por Transcribe Streaming.
[Idiomas AWS](https://docs.aws.amazon.com/transcribe/latest/dg/supported-languages.html).
Se solicita con fieldId y un clientTurnId nuevo. La respuesta fija PCM mono de 16 kHz,
signed 16-bit little-endian, sin cabecera WAV y con tramas AWS EventStream.
Angular prepara ese audio y detiene la lectura antes de capturar.

La URL permite iniciar el WebSocket durante un máximo de 60 segundos, limitado por
credenciales y vigencia de sesión. AWS documenta un máximo de 300 segundos para
`X-Amz-Expires`; el contrato elige un plazo menor.
[Firma y protocolo](https://docs.aws.amazon.com/transcribe/latest/dg/streaming-setting-up.html).

La URL no impone el cierre de un socket ya abierto. Los 60 segundos de dictado son
un límite de interfaz: el cliente cierra captura y socket al cumplirlo, cancelar o
cambiar de campo. No se presenta como garantía de corte o gasto impuesta por AWS.
Los límites de operación de la demo se revisarán al desplegar.

Las transcripciones parciales nunca se guardan. El resultado final se muestra como
borrador editable y solo se guarda por PATCH confirmado. Los resultados de otro
campo o de un turno cancelado se descartan.

## 10. Errores

El backend usa `application/problem+json`, basado en
[Problem Details RFC 9457](https://www.rfc-editor.org/rfc/rfc9457.html), con code,
requestId, retryable y, cuando corresponde, errors o currentRevision.

| HTTP / código | Acción del frontend |
|---|---|
| `400 INVALID_REQUEST` | Corregir la construcción de la solicitud. |
| `401 AUTHENTICATION_REQUIRED` | Comprobar acceso local, sin introducir una cuenta o login. |
| `404 SESSION_NOT_FOUND` / `RESOURCE_NOT_FOUND` | Mostrar acceso no disponible sin revelar datos ajenos. |
| `409 REVISION_CONFLICT` / `DOCUMENT_CONFLICT` | Consultar estado conservando borradores. |
| `409 GUIDE_NOT_READY` | Esperar, cambiar archivo o usar el ejemplo. |
| `409 REQUEST_IN_PROGRESS` | Respetar Retry-After y no duplicar trabajo. |
| `409 DOCUMENT_RETRY_NOT_ALLOWED` | Elegir otra captura o el ejemplo. |
| `409 IDEMPOTENCY_KEY_REUSED` | Corregir el manejo de intenciones. |
| `409 EXPORT_OUTDATED` | Volver a Revisión y generar el documento actualizado. |
| `410 SESSION_UNAVAILABLE` | Retirar el acceso local y ofrecer un ejemplo nuevo. |
| `410 RESOURCE_EXPIRED` | Con sesión vigente, solicitar de nuevo el audio. |
| `413 PAYLOAD_TOO_LARGE` / `415 UNSUPPORTED_MEDIA_TYPE` | Corregir tamaño o Content-Type. |
| `422 VALIDATION_FAILED` / `UNSUPPORTED_TEMPLATE` | Asociar mensajes al campo o miembro indicado. |
| `429 RATE_LIMITED` | Esperar antes de reintentar. |
| `503 UPLOAD_AUTHORIZATION_FAILED` / `ANALYSIS_UNAVAILABLE` | Conservar avance y reintentar la intención. |
| `503 SPEECH_UNAVAILABLE` / `TRANSCRIPTION_UNAVAILABLE` | Mantener alternativa escrita. |
| `503 EXPORT_UNAVAILABLE` | Conservar Revisión y ofrecer reintento. |
| Otros `5xx INTERNAL_ERROR` | Mensaje general y referencia técnica, sin traza interna. |

API Gateway puede responder antes del backend con `{ "message": "..." }` en
application/json. Angular reconoce ese caso o respuestas sin JSON y usa el status HTTP
con un mensaje local en español. No supone que todo error contiene code ni muestra
literalmente mensajes técnicos. S3 y Transcribe conservan sus protocolos AWS.

Si la descarga se pidió como Blob, Angular detecta y decodifica un posible Problem
JSON de error; no descarga ese error como si fuera un PDF.

## 11. CORS, versiones y comprobación

La API permite orígenes explícitos de Amplify y desarrollo local. Admite GET, POST,
PATCH, DELETE y OPTIONS; las cabeceras de solicitud son Authorization, Content-Type
e Idempotency-Key. Expone X-Request-Id, Idempotency-Replayed, Retry-After y
Content-Disposition. No requiere cookies ni CORS con credenciales. S3 tiene su propio
CORS para el POST directo. CORS no autoriza sesiones.

El [modelo de persistencia](modelo-datos-estados.md) define la tabla única PK/SK,
META con las seis respuestas, audio, idempotencia y condiciones de escritura.
El [perfil de demo](../infra/demo-config.yaml) y las [reglas operativas](operacion-demo.md)
concretan límites, vencimientos y reintentos. RATE_LIMITED usa limitScope para
distinguir throttling temporal de cuotas de sesión o demo; estas últimas no se
reintentan automáticamente. DEMO_PAUSED identifica la pausa manual de nuevas
operaciones sin bloquear consultas y revocación.

Springdoc documentará la aplicación y su resultado se comparará con este contrato.
Los cambios incompatibles de rutas, tipos o significados requieren revisar la versión
de API. La configuración de servicios no cambia los campos del formulario.

Revisión documental del 2026-12-12:

- OpenAPI validado con openapi-spec-validator 0.9.0.
- Doce operaciones: once protegidas y cinco mutaciones con idempotencia.
- Doce archivos de ejemplo validados; diecinueve ejemplos embebidos y diez referencias
  externas también comprobados.
- Veintitrés solicitudes de esquema inválidas rechazadas.
- Seis campos, doce opciones e instrucciones contrastados con la spec 001.
- Seis snapshots comprobados por revisión, progreso y vigencia de 24 horas.

Estas comprobaciones validan documentos y ejemplos. La autorización real, concurrencia,
reglas dependientes del fieldId, firmas AWS, límites binarios y servicios se comprobarán
durante la implementación.
