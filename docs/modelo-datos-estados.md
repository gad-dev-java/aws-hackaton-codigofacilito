# PasoClaro: modelo de datos, estados y persistencia

Fecha: 2026-12-12. Diseño definido para el [contrato de API](contrato-api.md).
Los valores operativos están en [demo-config.yaml](../infra/demo-config.yaml).
Este documento no representa recursos ni datos creados en AWS.

## 1. Tabla y patrones de acceso

Una tabla DynamoDB `pasoclaro-sessions`, capacidad bajo demanda, claves de texto
`PK` y `SK`, sin índices secundarios. La sesión se consulta por UUID y se lee con
`ConsistentRead=true`. Las seis respuestas y el estado visible se mantienen juntos
en META, evitando combinar lecturas de revisiones diferentes.

| PK | SK | Contenido |
|---|---|---|
| `SESSION#<sessionId>` | `META` | Acceso, vencimiento, respuestas, revisión, documento activo, guía y exportación. |
| `SESSION#<sessionId>` | `DOC#<documentId>` | Referencias privadas del original, versión S3, análisis, intentos y estado histórico. |
| `SESSION#<sessionId>` | `IDEMP#<idempotencyKey>` | Huella de método/ruta/JSON, estado, lease y respuesta confirmada. |
| `SESSION#<sessionId>` | `AUDIO#<audioId>` | Acceso al audio, referencia S3 y vencimiento corto. |
| `CACHE#GUIDE#<template>#<version>#<promptVersion>#<contextHash>#es` | `META` | Guía genérica, huellas, estado y lease de generación. |
| `CONTROL#DEMO` | `LIMITS` | Interruptor de nuevas operaciones y contadores acumulados de la demo. |

GET usa GetItem sobre META; Query por PK y prefijo SK se reserva para historial o
limpieza. No se usan Scan, una base SQL ni consultas entre personas. META y cuerpos
recordados de idempotencia se limitan a 64 KiB cada uno. OCR, PDF y audio viven en S3.
La guía y el formulario se cargan mediante referencias inmutables y sus huellas.

Las lecturas consistentes y las transacciones están documentadas por AWS:
[lecturas](https://docs.aws.amazon.com/amazondynamodb/latest/developerguide/HowItWorks.ReadConsistency.html),
[transacciones](https://docs.aws.amazon.com/amazondynamodb/latest/developerguide/transaction-apis.html).

## 2. Registro META

| Atributo | Regla |
|---|---|
| sessionId | UUID emitido por la API. |
| tokenHash | SHA-256 de los 32 bytes aleatorios del token; comparación en tiempo constante. No se persiste el token original. |
| templateId / templateVersion | taller-demo / v1; no se cambian dentro de una sesión. |
| accessState | ACTIVE o REVOKED. El vencimiento se comprueba por fecha; no depende de un trabajo de limpieza. |
| createdAt / updatedAt | Instantes UTC. |
| expiresAt | Número de segundos Unix: creación + 86 400. Es también el atributo TTL. La API lo transforma a fecha RFC 3339. |
| revision | Entero desde cero; sube una vez por escritura confirmada, incluidas omisiones. |
| answers | Las seis claves de la spec; cada slot es null o una respuesta confirmada con su propia revisión. |
| inputMode | EXAMPLE o UPLOAD. |
| activeDocument | Resumen completo del documento activo para producir un snapshot atómico; null en EXAMPLE. |
| guide | Estado, origen, referencia S3 inmutable, huella y correspondencia con el documento activo. |
| export | Identificador, revisión, clave S3 y versión; null si todavía no existe. |
| currentStep / currentFieldId | Punto de recuperación calculado al guardar; no registra cada navegación local. |
| usage | Contadores de escrituras, documentos, lecturas de voz y generaciones. |
| revokedAt / cleanupState | Revocación y limpieza REQUESTED, PARTIAL o COMPLETE. |

Un slot null significa sin confirmar. Un objeto de apoyo con value=null representa
omisión confirmada y se presenta como «No indicado». No se guardan borradores ni
transcripciones parciales. La API devuelve etiquetas y valores canónicos coherentes.

## 3. Estados visibles

```mermaid
stateDiagram-v2
    [*] --> PREPARING: crear con UPLOAD
    [*] --> ACTIVE: crear con EXAMPLE
    PREPARING --> ACTIVE: guía READY o usar ejemplo
    ACTIVE --> PREPARING: sustituir captura
    ACTIVE --> COMPLETED: PDF de la revisión actual
    COMPLETED --> ACTIVE: confirmar una modificación
    COMPLETED --> PREPARING: sustituir captura
    PREPARING --> PREPARING: rechazo o fallo recuperable
```

REVOKED y EXPIRED son restricciones internas de acceso: GET devuelve 410 para un
token correcto, sin snapshot ni respuestas. La precedencia del estado visible es:
guía no lista → PREPARING; guía lista y PDF vigente → COMPLETED; resto → ACTIVE.

PREPARATION corresponde a guía pendiente. FORM indica el primer campo sin confirmar;
con seis confirmados se recupera REVIEW y, con PDF vigente, RESULT. El apoyo sin
visitar no impide exportar si los cinco obligatorios son válidos. El retorno desde
una edición a Revisión se mantiene en Angular.

## 4. Estado del documento y trabajo

```text
AWAITING_UPLOAD → QUEUED → ANALYZING → PREPARING_GUIDE → READY
                       ↘ REJECTED / FAILED
```

REJECTED identifica contenido no admisible; FAILED identifica un fallo de ejecución
o generación. Solo problem.retryable=true permite reanalizar el original retenido.
Cada autorización o reanálisis consume un intento de los tres admitidos por sesión.

El registro DOC conserva documentId, originalKey, originalVersionId, contentType,
tamaño declarado/observado, fechas, status, error, leaseOwner, leaseUntil y deadlineAt.
El primer evento aceptado vincula la versión exacta de S3; posteriores eventos de
la misma clave no cambian silenciosamente el original vinculado.

- El worker reclama el trabajo mediante condición sobre sesión vigente, documento
  activo y ausencia de un resultado o lease vigente.
- La lease dura 110 segundos; la función tiene un timeout de 90.
- El plazo absoluto del documento es de 300 segundos desde la autorización o reintento.
  Se comprueba antes de empezar y antes de publicar.
- Si no llega el evento o la función se interrumpe, después del plazo GET proyecta
  FAILED/ANALYSIS_FAILED. Es recuperable mediante reanálisis solo si hay una versión
  original vinculada y retenida; si no se confirmó la subida, ofrece otra captura o
  el ejemplo. No escribe al leer ni espera una tarea programada. El reintento aplica
  la misma condición de plazo a su transición.
- Un evento tardío no publica fuera de plazo. Reintentar crea otro documentId y
  CopyObject de la versión vinculada; el evento de la copia activa el mismo worker.
- Una actualización final exige que el documento siga activo y la sesión siga vigente.
  No se restauran answers desde un snapshot viejo del worker.

Esto evita estados indefinidos sin incorporar otra Lambda ni una cola al MVP.

## 5. Escrituras y concurrencia

Guardar una respuesta usa TransactWriteItems para actualizar META y recordar la
intención confirmada, incorporando las condiciones en la propia actualización:
sesión activa, expiresAt futuro, revisión esperada y guía lista. Si interviene un
contador global, su reserva forma parte de la misma transacción.

No se agrega ConditionCheck sobre el mismo META que se actualiza dentro de esa
transacción: AWS no permite dos acciones sobre un mismo ítem en ella.

| Operación | Condición | Efecto |
|---|---|---|
| Guardar respuesta | expectedRevision actual | Actualiza un campo, suma revisión e invalida la exportación anterior. |
| Nueva captura | expectedDocumentId actual | Sustituye documento/guía; conserva respuestas y revisión. |
| Usar ejemplo | expectedDocumentId actual | Desvincula el documento y recupera la guía PREPARED; conserva respuestas. |
| Publicar análisis | Documento activo, lease propia, plazo y sesión vigentes | Publica referencias y guía; nunca sobrescribe respuestas. |
| Generar PDF | Revisión esperada, guía lista y acceso vigentes al finalizar | Vincula el PDF a esa revisión; un cambio concurrente devuelve 409. |
| Autorizar audio | Acceso vigente al confirmar | Crea un grant corto asociado a la sesión; no confirma respuestas. |
| Revocar | Token correcto | Bloquea nuevas operaciones antes de iniciar la limpieza física. |

Un conflicto no borra el borrador del navegador. Angular consulta el estado y ofrece
confirmar o descartar su cambio. Las lecturas de polling no pisan mutaciones posteriores.

## 6. Idempotencia y operaciones interrumpidas

IDEMP guarda requestHash de método, ruta y JSON canónico, status IN_PROGRESS o
COMPLETED, leaseUntil, código HTTP, cuerpo de respuesta y expiresAt de la sesión.
El orden de propiedades JSON no cambia la huella; cambiar un valor sí.

Las escrituras cortas confirman dato y respuesta en una transacción. Operaciones
largas reservan primero IN_PROGRESS por 35 segundos; una lease vigente devuelve 409
y Retry-After. Tras una interrupción puede reclamarse la misma intención, reconciliando
claves y resultados deterministas antes de repetir efectos. No se da por terminada
una operación solamente porque haya vencido su lease.

Se comprueba el acceso antes de reproducir cualquier respuesta. Una intención ya
confirmada se recupera antes de comprobar expectedRevision; no se ejecuta otra vez.
Los resultados recordados se mantienen hasta el vencimiento, con la misma protección
que META. Una respuesta recordada no prolonga la vigencia de una firma o audio.

## 7. Objetos y limpieza

S3 tiene acceso público bloqueado, cifrado SSE-S3 y versionado habilitado. El
procesador lee el VersionId vinculado; la API de reintento copia esa versión exacta.

| Prefijo | Contenido | Retención |
|---|---|---|
| templates/ | PDF, reglas e instrucciones revisadas | Hasta retirar la versión o desmontar la demo. |
| guides/ y audio/templates/ | Guías y lecturas genéricas sin respuestas ni sessionId | Hasta retirar versión/configuración; sin caducidad diaria. |
| uploads/, analyses/, audio/sessions/ y exports/ | Originales y resultados de sesión | Lifecycle de versiones actuales y no actuales a un día. |

La caché genérica no guarda documentId ni referencias de una sesión: el backend
añade la referencia del documento activo al construir la respuesta de API.
contextHash incluye modelo, instrucciones, esquema, prompt completo e idioma.
La lectura genérica de Polly usa una huella de texto, voz, motor, idioma, formato
y frecuencia de salida; cambiar la configuración no reutiliza un audio incompatible.

DELETE revoca, sustituye META por un marcador mínimo y solicita borrar filas
dependientes y todas las versiones/marcadores S3 de esa sesión. Si la limpieza queda
parcial, el acceso continúa bloqueado y TTL/Lifecycle son respaldo. Los workers vuelven
a comprobar revocación antes de publicar; limpian sus objetos huérfanos cuando es posible.

El vencimiento lógico se aplica exactamente por fecha. TTL y Lifecycle son procesos
asíncronos; no se promete una hora de borrado físico. Un archivo subido tarde puede
permanecer físicamente más tiempo que la sesión, siempre sin acceso por la API.
[TTL](https://docs.aws.amazon.com/amazondynamodb/latest/developerguide/TTL.html),
[Lifecycle](https://docs.aws.amazon.com/AmazonS3/latest/userguide/lifecycle-expire-general-considerations.html).
