# Modelo de datos: formulario guiado

Fecha: 2026-12-12. Subconjunto 001 del [modelo compartido](../../docs/modelo-datos-estados.md)
y del [contrato HTTP](../../contracts/openapi.yaml). Diseño, sin recursos creados.

## 1. Entidades y relaciones

| Entidad | Identidad / atributos | Relación y reglas |
|---|---|---|
| FormTemplateVersion | taller-demo/v1; título, aviso, idioma es, página 1, seis campos ordenados, instrucciones, catálogos, reglas, mapa PDF y hashes de recursos. | Inmutable; una sesión conserva la versión con la que nació. Cambiar reglas exige otra versión. |
| FormField | id, orden, etiqueta, tipo, obligatorio, ejemplo, instrucción original y opciones o regla textual. | Cinco obligatorios y apoyoPreferido opcional. Un id corresponde al campo AcroForm del mismo nombre. |
| PreparedGuide | versión y seis elementos fieldId/explanation/source. | Cada explicación conserva instruccion-<fieldId>, página 1 y texto original; origin PREPARED y documentId null. |
| Session | UUID, tokenHash, fechas, acceso, versión, revisión, respuestas, guía, progreso, exportación y contadores. | Una inscripción de prueba, acceso por token y vigencia absoluta de 24 h. No representa una cuenta personal. |
| Answer | fieldId, valor canónico, etiqueta de presentación, confirmed=true, revisión y fecha. | Forma parte de la sesión. No hay una tabla de respuestas ni borradores de servidor. |
| Export | UUID, revisión, referencia privada del objeto/versionId, tamaño, huella y fechas. | Corresponde a una revisión concreta. Solo se descarga el export vigente. |
| IdempotentIntent | UUID, hash de método/ruta/JSON, estado, lease y respuesta recordada. | Pertenece a sesión; no puede recuperar datos sin autorizar su token primero. |
| DemoControl | enabled, contadores acumulados de sesiones. | Admisión global según perfil; no reiniciar contadores automáticamente. |

## 2. Definición y validación del formulario

| Campo | Tipo y regla después de normalizar | Representación en PDF |
|---|---|---|
| nombreCompleto | Texto latino, 2–80 grafemas; al menos una letra; espacio, punto, guion y apóstrofos admitidos. | Texto normalizado completo. |
| domicilio | Texto latino, 5–140 grafemas; dígitos/puntuación del repertorio v1. Se admite s/n. | Texto normalizado completo. |
| distrito | norte, centro, sur. | Norte, Centro, Sur. |
| taller | alfabetizacion-digital, lectura-escritura, manualidades. | Etiquetas completas de la spec. |
| turno | manana, tarde; ambos para todos los talleres. | Mañana (09:00–11:00), Tarde (15:00–17:00). |
| apoyoPreferido | texto-ampliado, lectura-en-voz-alta, guia-paso-a-paso, sin-apoyo, o null explícito. | Etiqueta de catálogo; null se muestra como No indicado. |

El repertorio, algoritmo y fuente fijados están en [text-rules.json](contracts/text-rules.json);
los casos de entrada, en [validation-cases.json](contracts/validation-cases.json).
Las marcas combinantes siguen una letra latina y se limitan a dos por grafema
en descomposición NFD; el límite forma parte del repertorio v1.
Son contratos compartidos para Java y TypeScript, no expresiones regulares distintas
inventadas en cada lado. El backend vuelve a validar al guardar y al exportar.
El cliente valida antes de enviar y aplica los errores 422 recibidos por campo.

Precedencia de mensaje: obligatorio vacío, caracteres no admitidos, longitud.
En selecciones: obligatorio vacío y después catálogo. Los controles se detectan
antes de normalizar, conservando esa causa aunque se calcule la precedencia.
No se usan unidades UTF-16, bytes ni JSON Schema maxLength como límite de negocio.
El máximo 1024 del request HTTP es una defensa de transporte previa.

Hay tres estados diferentes en answers:

- `"apoyoPreferido": null`: aún no se confirmó una respuesta.
- Objeto confirmado con `value: null`: omisión explícita; displayValue No indicado.
- Objeto confirmado con `value: "sin-apoyo"`: elección No solicito apoyo.

Un apoyo no visitado no impide exportar con cinco obligatorios válidos; el PDF
también muestra No indicado. Exportar no inventa una respuesta confirmada.
Cambiar taller no invalida turno ni otras respuestas.

## 3. Almacenamiento DynamoDB

Tabla `pasoclaro-sessions`, PAY_PER_REQUEST, claves string PK y SK; sin GSI.

| PK | SK | Atributos de 001 |
|---|---|---|
| SESSION#<uuid> | META | sessionId, tokenHash, createdAt, updatedAt, expiresAt, accessState, templateId/templateVersion, inputMode=EXAMPLE, activeDocument=null, guide, revision, answers, currentStep/currentFieldId, export, usage, exportLease opcional. |
| SESSION#<uuid> | IDEMP#<uuid> | requestHash, status IN_PROGRESS/COMPLETED, leaseOwner/leaseUntil, responseStatus/body, generación reservada si corresponde, expiresAt. |
| CONTROL#DEMO | LIMITS | enabled, sessionsCreated y los límites del perfil. Los contadores futuros se añaden con 002/003. |

META y cuerpos de replay tienen límite de aplicación 64 KiB; no se guardan PDF
ni TTF allí. Las referencias de plantilla/guía incluyen ubicación inmutable y hash.
GetItem META usa ConsistentRead=true. Query con PK exacta se reserva para limpieza;
no se necesita Scan. Los repositorios usan el cliente enhanced para mapeo y el
cliente DynamoDB para las transacciones con condiciones.

expiresAt es número de segundos Unix, creación +86400, usado también para TTL.
Las fechas expuestas por HTTP son UTC RFC 3339. En cada operación se verifica
`now < expiresAt` con Clock inyectable; TTL no autoriza acceso y no extiende la sesión.

El token son 32 bytes aleatorios seguros codificados base64url sin padding.
Solo POST /sessions lo devuelve; el servidor guarda SHA-256 de esos bytes y compara
en tiempo constante. El UUID de sesión no concede acceso.

## 4. Estados y progreso

```mermaid
stateDiagram-v2
    [*] --> ACTIVE: crear ejemplo y guía preparada
    ACTIVE --> ACTIVE: confirmar una respuesta
    ACTIVE --> COMPLETED: publicar PDF de revisión vigente
    COMPLETED --> ACTIVE: confirmar una modificación
    COMPLETED --> COMPLETED: reutilizar PDF vigente
```

Expiración y revocación restringen el acceso por encima de esos estados:
no entregan snapshot, ni respuestas, ni PDF. No se devuelve PREPARING en 001;
si no se puede cargar la plantilla revisada, crear sesión falla sin prometer un ejemplo listo.

Progreso calculado, sin persistir cada navegación de Angular:

1. PDF vigente: RESULT, currentFieldId null.
2. Sin PDF vigente y algún slot sin confirmar: FORM y primer campo pendiente,
   incluido apoyo opcional si todavía no se visitó.
3. Seis slots confirmados: REVIEW y currentFieldId null.

canExport significa guía lista y cinco obligatorios confirmados/válidos. El servidor
no conoce borradores locales. Angular añade la condición de no tener cambios pendientes
y reviewConfirmed=true antes de exportar. Cada PATCH aceptado aumenta revision una
vez, incluso si confirma el mismo valor o una omisión. GET/export no la aumentan.

## 5. Concurrencia e idempotencia

Orden obligatorio: validar Bearer/formato → autorizar sesión y fecha → consultar
intención recordada → validar negocio/revisión → ejecutar. Una intención COMPLETED
con el mismo hash devuelve su éxito sin repetir efectos, aunque expectedRevision
ya sea anterior. La API añade Idempotency-Replayed; Angular hace GET después.

| Acción | Transacción / condición | Resultado |
|---|---|---|
| Crear | Put META si no existe + actualización condicionada de CONTROL bajo límite y habilitado. | revision 0; seis slots null. No hay reintento automático de POST; token perdido implica sesión inaccesible hasta caducar. |
| Guardar | Update META exige acceso activo, fecha futura, guía READY, expectedRevision vigente y cuota; Put IDEMP COMPLETED exige clave ausente. | Sustituye solo un campo, revision+1, progreso recalculado, export previo OUTDATED. Dato y replay se confirman juntos. |
| Exportar | Reserva de intención IN_PROGRESS y lease de exportación en META condicionadas a revisión/acceso/cuota. | Congela snapshot de esa revisión para generar el PDF fuera de la transacción. |
| Publicar exportación | Update META + completar IDEMP exige revisión todavía vigente, sesión activa/futura y misma leaseOwner. | Publica objeto exacto y estado COMPLETED; si perdió la condición, no publica y devuelve conflicto/acceso vencido. |
| Revocar | Sustituir META por marcador mínimo condicionado al token correcto; impedir cualquier escritura posterior. | 204 antes de limpieza física; DELETE repetido puede completar la limpieza y vuelve a 204 hasta el vencimiento. |

No combinar ConditionCheck y Update sobre el mismo META dentro de una transacción.
Las condiciones van en Update. Ante revisión antigua: 409 REVISION_CONFLICT,
currentRevision y sin sobrescribir respuestas.

La huella usa método, ruta y JSON canónico (orden de propiedades irrelevante).
Otra carga con la misma clave: 409 IDEMPOTENCY_KEY_REUSED. Para PATCH, dato y replay
son una escritura corta atómica; para exportación, lease de 35 s y reconciliación
tras interrupción. Una lease activa devuelve 409 REQUEST_IN_PROGRESS + Retry-After.
ExportLease también serializa claves distintas sobre una misma revisión.

El exportId y su clave de objeto se fijan al reservar la intención, de modo que
reintentar pueda reconciliar el mismo resultado sin contar una nueva generación.
Si ya existe un PDF READY de esa revisión, devolverlo sin consumir generación.
Una reserva cuenta una generación; una reanudación de esa intención no vuelve a
reservarla. Un fallo no publica un PDF parcial ni borra respuestas.
Los objetos de una publicación perdida se limpian o quedan privados para Lifecycle.

## 6. Objetos privados y representación PDF

| Recurso | Ubicación lógica |
|---|---|
| PDF, reglas, fuente/licencia | templates/taller-demo/v1/...; claves inmutables y hashes verificados. |
| Guía preparada | guides/taller-demo/v1/prepared.json; texto genérico sin respuestas. |
| PDF generado | exports/<sessionId>/<exportId>.pdf; versión S3 vinculada al export. |

El cierre de `FormTemplateVersion.assetHashes` ocurre durante la preparación de
recursos de T025, después de que T022 y T023 terminen. Se calculan y fijan en
`schema.json` los SHA-256 hexadecimales en minúsculas de `form.pdf`, `guide.json`,
`text-rules.json`, `fonts/NotoSans-Regular.ttf` y `fonts/OFL.txt`. Las claves del
mapa son esas rutas relativas a `templates/taller-demo/v1/`. `schema.json` no se
incluye en su propio mapa de hashes.

T022 prepara la definición y T023 produce el PDF/fuente en paralelo; ninguno da
por cerrado el manifiesto. El script de preparación genera el mapa después de
ambas tareas; su modo `--check` solo compara y falla si hay diferencias o archivos
ausentes. El build comprueba el manifiesto cerrado antes de empaquetar recursos.
En ejecución, TemplateRepository verifica los valores ya fijados, sin regenerarlos
para aceptar una discrepancia. La versión se considera lista tras ese cierre.

S3: Block Public Access, BucketOwnerEnforced, SSE-S3, versionado habilitado.
No se devuelve una URL S3 pública ni firmada para descargar. La API verifica sesión,
exportId y revisión, lee el VersionId guardado y transmite bytes con no-store.

El AcroForm tiene exactamente los seis IDs. Selecciones se rellenan con etiquetas,
no códigos; apoyo vacío con No indicado. Fuente embebida, apariencias generadas,
sin recortes ni sustituciones, tamaño mínimo 12 pt en los valores y una sola página.
Se mantiene la revisión en metadatos internos del export; el PDF identifica v1 y
la simulación y no necesita mostrar el UUID de sesión.

La representación corregida del PDF identifica `taller-demo / v1`. Sus recursos se
publican en un conjunto inmutable `templates/taller-demo/v1/bundles/<sha256-schema>/`;
la versión lógica de campos/reglas permanece v1 y los objetos publicados anteriormente
se conservan. Export.templateAssetHash identifica el PDF base utilizado. Si la huella
falta en una exportación antigua o difiere de la plantilla actual, el snapshot la
muestra OUTDATED y exige regenerar, conservando respuestas y revisión. La propiedad
ausente no se serializa para mantener compatible el CAS de registros previos.

DELETE conserva solo lo necesario para autorizar el reintento y limpiar el prefijo:
sessionId, tokenHash, accessState REVOKED, revokedAt, expiresAt y cleanupState.
Elimina respuestas y referencias de contenido del META. Borra filas IDEMP y todas
las versiones/marcadores del prefijo de exportación. Si el plazo de API no alcanza,
deja PARTIAL para reintentar; el acceso sigue cerrado. Lifecycle de un día para
versiones actuales/no actuales y TTL sirven de respaldo asíncrono, sin promesa de
hora exacta de borrado físico.

Local conserva objetos privados en .local/objects, fuera del static root; las claves
son generadas por servidor y su ruta resuelta debe quedar dentro de esa raíz.
El adaptador no acepta rutas de usuario. Cambiar a perfil lambda exige S3 real.

## 7. Interfaces internas previstos

| Interfaz | Responsabilidad |
|---|---|
| TemplateRepository | Cargar versión revisada y comprobar identidad, seis IDs y hashes; producir definición/guía de API. |
| FormValidator | Normalizar y validar; devolver valor/etiqueta canónicos o errores de campo. |
| SessionRepository | Lecturas fuertes, CAS, límites e idempotencia transaccional. |
| PrivateObjectStore | Leer/crear/eliminar objeto y sus versiones; S3 en AWS, disco en local. |
| PdfService | Rellenar snapshot válido y generar bytes/huella sin conocer tokens ni HTTP. |
| SessionService / ExportService | Orquestar acceso, reglas, persistencia y errores de negocio. |

Estas son responsabilidades de diseño, no clases implementadas. Clock,
generación de IDs y clientes de servicio serán sustituibles para probar fronteras
de vigencia, pérdida de respuesta y carreras sin esperar 24 horas.

## 8. Índice de campos para trazabilidad

Este índice asigna nombres técnicos Entity.field a los atributos definidos desde
[Entidades y relaciones](#1-entidades-y-relaciones) hasta
[Objetos privados y representación PDF](#6-objetos-privados-y-representación-pdf),
y a sus proyecciones del [contrato compartido](../../contracts/openapi.yaml).
Permite citas exactas desde tasks.md; no cambia sus reglas ni añade entradas HTTP.
Los campos calculados de API se distinguen de los atributos privados persistidos.
Las restricciones de nulabilidad, enumeración, formato, longitud y transición
siguen siendo las de las secciones anteriores y sus contratos referenciados.

<a id="dm-template"></a>

### FormTemplateVersion

`FormTemplateVersion.templateId`, `FormTemplateVersion.templateVersion`, `FormTemplateVersion.title`, `FormTemplateVersion.demoNotice`, `FormTemplateVersion.language`, `FormTemplateVersion.pageCount`, `FormTemplateVersion.fields`, `FormTemplateVersion.pdfFieldMap`, `FormTemplateVersion.assetHashes`.

Identidad y contenido inmutables de la versión según
[Entidades y relaciones](#1-entidades-y-relaciones) y
[Objetos privados y representación PDF](#6-objetos-privados-y-representación-pdf).

<a id="dm-field"></a>

### FormField

`FormField.id`, `FormField.order`, `FormField.label`, `FormField.kind`, `FormField.required`, `FormField.example`, `FormField.instruction`, `FormField.options`, `FormField.textValidation`.

Correspondencia de [FormField](#1-entidades-y-relaciones) con las
[definiciones, catálogos y reglas](#2-definición-y-validación-del-formulario);
nombres HTTP según FormField del contrato.

<a id="dm-guide"></a>

### PreparedGuide

`PreparedGuide.templateVersion`, `PreparedGuide.status`, `PreparedGuide.origin`, `PreparedGuide.documentId`, `PreparedGuide.items.fieldId`, `PreparedGuide.items.explanation`, `PreparedGuide.items.source.instructionId`, `PreparedGuide.items.source.text`, `PreparedGuide.items.source.pageNumber`, `PreparedGuide.items.source.documentId`.

Guía preparada y referencias de origen de
[Entidades y relaciones](#1-entidades-y-relaciones); representación Guide/GuideItem
del contrato compartido.

<a id="dm-session"></a>

### Session

`Session.sessionId`, `Session.tokenHash`, `Session.createdAt`, `Session.updatedAt`, `Session.expiresAt`, `Session.accessState`, `Session.templateId`, `Session.templateVersion`, `Session.inputMode`, `Session.activeDocument`, `Session.guide`, `Session.revision`, `Session.answers`, `Session.answers.nombreCompleto`, `Session.answers.domicilio`, `Session.answers.distrito`, `Session.answers.taller`, `Session.answers.turno`, `Session.answers.apoyoPreferido`, `Session.currentStep`, `Session.currentFieldId`, `Session.export`, `Session.usage.confirmedWrites`, `Session.usage.exportGenerations`, `Session.exportLease`, `Session.revokedAt`, `Session.cleanupState`.

META de [Almacenamiento DynamoDB](#3-almacenamiento-dynamodb);
[respuestas](#2-definición-y-validación-del-formulario),
[progreso](#4-estados-y-progreso),
[condiciones transaccionales](#5-concurrencia-e-idempotencia) y
[marcador de revocación](#6-objetos-privados-y-representación-pdf).
Los nombres de usage identifican los contadores internos, sin exponerlos por HTTP.

<a id="dm-answer"></a>

### Answer

`Answer.fieldId`, `Answer.value`, `Answer.displayValue`, `Answer.confirmed`, `Answer.revision`, `Answer.updatedAt`.

Respuesta confirmada según [Entidades y relaciones](#1-entidades-y-relaciones) y
[reglas del formulario](#2-definición-y-validación-del-formulario), con estructura
Answer del contrato y [actualización atómica](#5-concurrencia-e-idempotencia).

<a id="dm-export"></a>

### Export

`Export.exportId`, `Export.revision`, `Export.objectKey`, `Export.versionId`, `Export.sizeBytes`, `Export.sha256`, `Export.templateAssetHash`, `Export.createdAt`, `Export.expiresAt`, `Export.status`, `Export.downloadPath`, `Export.mediaType`, `Export.fileName`.

Resultado vinculado a revisión según
[Entidades y relaciones](#1-entidades-y-relaciones),
[Concurrencia e idempotencia](#5-concurrencia-e-idempotencia) y
[Objetos privados y representación PDF](#6-objetos-privados-y-representación-pdf).
objectKey/versionId/sizeBytes/sha256/templateAssetHash son privados;
downloadPath/mediaType/fileName son su proyección ExportResource.

<a id="dm-intent"></a>

### IdempotentIntent

`IdempotentIntent.idempotencyKey`, `IdempotentIntent.requestHash`, `IdempotentIntent.status`, `IdempotentIntent.leaseOwner`, `IdempotentIntent.leaseUntil`, `IdempotentIntent.responseStatus`, `IdempotentIntent.body`, `IdempotentIntent.generationReserved`, `IdempotentIntent.expiresAt`.

Registro IDEMP de [Almacenamiento DynamoDB](#3-almacenamiento-dynamodb) y protocolo
de [Concurrencia e idempotencia](#5-concurrencia-e-idempotencia).
generationReserved identifica la reserva ya contabilizada de una intención de exportación.

<a id="dm-control"></a>

### DemoControl

`DemoControl.enabled`, `DemoControl.sessionsCreated`.

Registro CONTROL de [Almacenamiento DynamoDB](#3-almacenamiento-dynamodb) y
[admisión condicionada](#5-concurrencia-e-idempotencia), con valores del perfil de demo.
