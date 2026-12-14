# Implementation Plan: Captura y explicaciones del documento

**Feature**: `002-captura-explicaciones` | **Date**: 2026-12-13 | **Spec**: [spec.md](spec.md)

**Branch**: identificador lógico `002-captura-explicaciones`; rama Gitflow real
`feature/002-captura-explicaciones`, creada desde `develop` durante esta planificación.
Remoto: `https://github.com/gad-dev-java/aws-hackaton-codigofacilito.git`.

**Input**: `specs/002-captura-explicaciones/spec.md`.
**Estado**: fases 0 y 1 completas documentalmente. No acredita implementación,
invocaciones de OCR/IA, permisos de cuenta ni una publicación de 002. Se parte de
001 implementada/publicada y se conserva su evidencia por versión.

## Summary

Ampliar el recorrido escrito con JPG/JPEG, PNG o PDF de una página y hasta
5 242 880 bytes. La API autoriza un POST directo a S3; otra Lambda Java procesa su
versión exacta, reconoce `taller-demo / v1` con Textract y obtiene seis explicaciones
con Bedrock. Angular informa estados reales, muestra las fuentes y continúa con
las preguntas, revisión y PDF de 001.

La plantilla revisada decide campos, obligatoriedad, opciones y PDF. El modelo
solo explica instrucciones verificadas. Los valores escritos en el archivo no se
importan como respuestas ni entran al prompt. Rechazo, reintento y cambio al ejemplo
conservan respuestas, revisión y vencimiento. La voz corresponde a 003.

Fuentes/decisiones: [research.md](research.md). Entidades y CAS:
[data-model.md](data-model.md). Interfaces: [contracts/README.md](contracts/README.md).
Validación futura: [quickstart.md](quickstart.md).

## Technical Context

| Área | Decisión |
|---|---|
| Language/Version | Java21, Spring Boot4.0.10, Maven Wrapper3.9.16; Angular21.2.27, TypeScript5.9.3, Node24.14.0 y npm11.21.1. Mantener manifiestos y lockfile de 001. |
| Dependencias heredadas | API: starters webmvc/validation/security/actuator, springdoc3.0.3, PDFBox3.0.8, adaptador HTTP3.0.4. BOM AWS SDK2.60.4, Function5.0.6, Jackson3.2.4 y Jackson2.22.4 incluidas anotaciones. Lombok1.18.48 provided/processor. |
| Worker nuevo | Starter no web; spring-cloud-function-adapter-aws5.0.6, aws-lambda-java-events3.16.1, core1.4.0 y serialization1.4.1 explícitos (provided en adaptador); excluir starter-webflux transitivo; SDK s3/dynamodb/textract/bedrockruntime/url-connection-client; PDFBox3.0.8 para preflight. Jackson por BOM. Sin MVC, Tomcat, security HTTP ni springdoc. |
| Common | Records/documentos, referencias, normalización y validación de guía puros, sin Spring ni SDK AWS. Anotaciones Jackson solo donde son necesarias para compatibilidad física de atributos ausentes. |
| Frontend | Standalone zoneless, Reactive Forms, signals/computed, RxJS7.8.2 y CDK21.2.14. HttpClient para API y multipart; ningún SDK AWS, gestor de estado o paquete de subida nuevo. File solo en memoria. |
| Storage | Tabla existente PK/SK sin GSI; META, DOC, IDEMP, caché, contadores y dos slots lógicos del worker. S3 privado/versionado existente; originales/análisis por sesión y guías genéricas inmutables. |
| Testing | JUnit/Mockito/AssertJ, DynamoDB Local real; Vitest4.1.12, jsdom27.4.0, Playwright1.66.0. Corpus P01–P06/N01–N10, fallos AI01–AI08 y recorrido NVDA/teclado. |
| Target Platform | us-east-2 exclusivamente: HTTP API v2→API Lambda Java21; S3 ObjectCreated uploads/→worker Java21; Amplify SPA. Bedrock Converse regional on demand, ID directo amazon.nova-lite-v1:0. |
| Project Type | Tres módulos Maven common/api/worker. API y worker producen ZIP separados; worker nunca depende de api. |
| Performance Goals | Objetivo documento aceptado≤45s desde 204S3 hasta READY. Medir≥20 muestras, p95, fallos, frío/caliente y caché. Mantener metas calientes GET/PATCH≤2s y PDF≤10s. Son metas, no observaciones nuevas. |
| Constraints | API1024MiB/25s; worker1024MiB/90s. Cuenta10 compartidas: omitir ReservedConcurrentExecutions en ambas funciones. Dos leases lógicos limitan análisis activos; no reservan capacidad Lambda a la API. 5RPS/ráfaga10. |
| Scale/Scope | Seis campos, una plantilla/v1, impreso español, una página/5MiB. Tres intentos documentales/sesión, 300 acumulados y 20 invocaciones Bedrock acumuladas. Sesión24h y contadores001 intactos. |

No incorporar voz, chat libre, RAG, extracción manuscrita, enlaces arbitrarios,
formularios desconocidos, varias páginas, SQL, Cognito, SQS, SNS, Step Functions
ni una cámara personalizada. El selector nativo permite elegir fotos desde móvil.

### Dependencias y comprobaciones tempranas

1. Heredar los BOM y excepciones Jackson ya comprobados en 001. API declara `auth`
   de SDK2 para el proveedor de credenciales del firmante; JCA HmacSHA256 evita otro
   SDK. Transporte síncrono URLConnection explícito; Lombok no va al runtime.
2. Comprobar `Consumer<S3Event>` llamado `processDocument` desde el ZIP final con
   `FunctionInvoker::handleRequest`, MAIN_CLASS y spring_cloud_function_definition.
   Usar JSON raw con clave escapada/VersionId. Compilar no acredita conversión de
   eventos Boot4/Function/Jackson.
3. Probar S3PostPolicySigner con vector oficial y después POST real. S3Presigner
   Java2 no tiene presignPost; no sustituir el contrato por PUT silenciosamente.
4. Validación Bedrock específica mediante Jackson estricto y reglas puras; no se
   añade validador JSON Schema Java. Tests contrastan propiedades, cardinalidades,
   constantes, identificadores y longitudes con el esquema Draft2020-12 existente
   mediante el tooling Python de verificación. Rechazar claves duplicadas.

## Constitution Check

[Constitución1.2.0](../../.specify/memory/constitution.md). PASS acredita coherencia
del diseño antes/después de investigar, no pruebas de aplicación.

| Gate | Antes de fase0 | Después de fase1 |
|---|---|---|
| I. Accesibilidad/control | PASS | Selector nativo, etapas sin porcentaje inventado, errores asociados, foco único, fuentes desplegables, polling sin anuncios repetidos; NVDA/200%. |
| II. Trazabilidad | PASS | Matriz FR/SC/AC, contratos y escenarios; precedencia de decisiones de cuenta documentada. |
| III. Datos/acceso | PASS | Ficticios, token001/24h, objetos privados/versiones exactas; sin ruta pública de original/OCR; revocación y limpieza extendidas. |
| IV. Fuentes/reglas | PASS | Reconocimiento previo, plantilla canónica, prompt restringido, salida estricta y revisión de seis explicaciones reales antes de demo. |
| V. Recorridos/pruebas | PASS | Captura→guía→PDF y recuperación, CAS real, eventos adversos, corpus y mediciones observadas de nube. |
| VI. Stack/dependencias | PASS | Stack/BOM heredados, worker mínimo, gates de handler/firma, sin bibliotecas de voz. |
| VII. Gitflow | PASS | Feature desde develop, PR con spec/evidencia; release main/develop y tag; publicación desde artefactos CI de la revisión aprobada. |

Sin excepciones constitucionales ni decisiones de diseño pendientes. Permisos,
cuotas y resultados reales son gates de implementación/publicación.

## Phase 0: Research

[research.md](research.md) resuelve región/modelo, POST, eventos/versiones, handler,
reconocimiento, IA/caché, CAS/migración y despliegue sobre el bucket existente.

Prevalecen **us-east-2**, concurrencia compartida y presupuesto de cuenta aprobados
durante001. Referencias históricas a us-east-1, reservas5/2 y presupuesto por etiqueta
no se trasladan al worker. Al implementar se armonizan docs/ocr-ia.md,
docs/configuracion-aws.md, docs/operacion-demo.md, infra/demo-config.yaml,
ARQUITECTURA.md y DEPENDENCIAS.md. Este plan no declara que ya se hayan actualizado.

## Phase 1: Design & Contracts

### Flujo

```mermaid
sequenceDiagram
    actor P as Persona
    participant W as Angular
    participant A as API Lambda
    participant D as DynamoDB
    participant S as S3 privado
    participant J as Worker Lambda
    participant T as Textract
    participant B as Bedrock
    P->>W: Elegir archivo de prueba
    W->>A: Autorizar subida (intención y documento esperado)
    A->>D: Reservar intento y guardar DOC/META/IDEMP
    A-->>W: POST firmado y snapshot
    W->>S: FormData sin Bearer
    S-->>W: 204, archivo recibido
    S->>J: ObjectCreated con VersionId
    J->>D: Vincular versión y reclamar lease/slot
    J->>S: Leer versión y validar bytes
    J->>T: DetectDocumentText de esa versión
    J->>J: Reconocer identidad y seis instrucciones
    J->>D: Caché o lease de guía
    opt Caché ausente
        J->>B: Converse con configuración verificada
        J->>J: Validar seis explicaciones
        J->>S: Guía genérica inmutable
    end
    J->>D: Publicar si sigue activo y vigente
    W->>A: GET con polling acotado
    A-->>W: READY, fuentes y avance conservado
    P->>W: Responder, revisar y descargar como001
```

Interrupciones y transiciones: [processing.md](contracts/processing.md).

### Protección de001

- Aceptar UPLOAD al crear. Resolver guía/documento referenciados; el mapper ya no
  fuerza EXAMPLE ni devuelve siempre templates.guide(). WAITING/FAILED sin items.
- Guía no lista tiene precedencia PREPARING/PREPARATION. Guardado, exportación y
  descarga actual comprueban READY/correspondencia también en backend.
- `stateVersion` interno protege CAS de toda mutación, incluidas leases de PDF.
  `revision` sigue contando solo respuestas. Worker hace updates parciales que
  nunca escriben answers ni revision. Compatibilidad de atributos ausentes en001
  se especifica en el modelo, sin comparar mapas legacy con defaults serializados.
- `updatedAt` avanza al menos1ms por mutación. Angular invalida lecturas en vuelo al
  iniciar/cambiar intenciones, cancela polling al salir y no ordena solo por revision.
- Captura/ejemplo conservan exportación privada y respuestas. Mientras guía no lista,
  no se anuncia COMPLETED ni se habilita el PDF actual; al quedar READY, PDF de misma
  revisión/bundle vuelve a ser vigente sin otra generación. Edición conserva reglas001.
- Limpieza añade DOC/uploads/analyses. Revocación persiste RevocationMarker y
  cleanupNotBefore antes de borrar dependientes (data-model§9). DELETE repetido
  conserva ese límite; COMPLETE solo tras fecha alcanzada e inspección completa,
  y una llegada tardía puede devolverlo a PARTIAL. No se amplía TTL ni se reabre
  acceso. Las guías genéricas no se eliminan como si pertenecieran a una sesión.

### Infraestructura y publicación

SAM añade worker/rol/log7d, notificación uploads/ y AsyncEventInvokeConfig retry0,
edad120s. Lifecycle actual/noactual1día para uploads/analyses además de exports;
no caducar templates/guides. CORS S3 POST restringido al origen real de Amplify.
CSP connect-src incorpora el endpoint regional **exacto** del bucket, derivado de
su nombre; no se expone una credencial ni se habilita cualquier host de AWS.

Para evitar el ciclo bucket→worker→rol→bucket sin reemplazar recursos001, añadir
parámetro `ExistingPrivateBucketName`, que el publicador obtiene del Output actual
y verifica contra el recurso físico del stack. Worker/rol/permiso construyen ARN y
entorno usando ese parámetro; no Ref al recurso PrivateBucket. El bucket mantiene
su identidad y NotificationConfiguration referencia worker con DependsOn al permiso
explícito AWS::Lambda::Permission, SourceArn/SourceAccount acotados. SAM no genera
además un Events:S3 duplicado. Rechazar un parámetro que no corresponda al bucket
existente. Esta entrega amplía un stack001 existente; el bootstrap limpio conserva
el procedimiento001 y luego aplica002. Ver R11 en research.

CI entrega API ZIP, worker ZIP, frontend, SAM y verification-tools.zip con un
manifiesto único de revisión y hashes. El paquete de herramientas contiene CLI
compilada y scripts/configuración/recursos de validación de la misma revisión. El manifiesto002 declara featureSet=[001,002] y documentPipelineFormat=v1;
exige el worker ZIP y el perfil/prompt/esquema de esa revisión. Conserva el formato
content-addressed-v1 de assets001 como parte compatible, no como prueba de pipeline002. Publicador verifica common y prompt/esquema/perfil OCR en ambos ejecutables;
no toma recursos de otro checkout. Mantiene verificación de artefactos001, que no
califican como release002. Despliegue pausa mutaciones, drena API/trabajos y publica
funciones compatibles antes de habilitar002. No mezclar API antigua que ignora
stateVersion con worker nuevo activo. EnableDocumentEvents inicia en false.
Prepare audita el change set sin ejecutarlo; Apply pausa el control mediante un
lock propio, deshabilita eventos, espera225s (edad120 + ejecución90 + margen15),
invalida trabajos pendientes mediante CAS y publica ambas funciones con eventos
apagados. Después publica assets/web y prepara el change set exclusivo de eventos.
Enable revalida la guía revisada, funciones y web antes de reanudar el control.
Recover restaura el mismo candidato002 aprobado; no activa una API001 antigua
después de usar002 ni promete rollback automático a otra revisión incompatible.

Crear e incluir todas las herramientas y tests de preflight, preparación de guía,
smoke, auditoría, accesibilidad y rendimiento **antes** del CI final y tag. Después
solo ejecutar sus versiones aprobadas y registrar evidencia. Un fallo que requiera
código/prompt/configuración diferente vuelve a PR Gitflow, CI y tag nuevo; no mover
ni completar silenciosamente el tag publicado. Documentación de resultados posterior
se registra por un PR propio sin atribuir su contenido al tag de código anterior.

## Project Structure

### Documentation (this feature)

```text
specs/002-captura-explicaciones/
├── spec.md
├── checklists/requirements.md
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
└── contracts/
    ├── README.md
    ├── openapi.yaml             proyección acumulada de nueve operaciones
    ├── processing.md            POST, eventos, IA, leases y recuperación
    ├── ui-flow.md               selector, etapas y fuentes accesibles
    └── s3-event.example.json    datos ficticios, no recursos existentes
```

tasks.md se genera con speckit-tasks, no en esta fase.

### Source Code (repository root)

Puntos de implementación previstos; no son archivos creados por plan:

```text
backend/
├── pom.xml                       incorporar worker
├── common/src/{main,test}/java/com/pasoclaro/common/
│   ├── document/                 estados, OCR normalizado y referencias puras
│   ├── form/                     reconocimiento y validación de guía
│   └── session/                  META/usage/stateVersion compatibles
├── api/src/{main,test}/java/com/pasoclaro/api/
│   ├── application/              DocumentService, GuideResolver, ampliar001
│   ├── web/                      DocumentController/DTO/mapper
│   ├── persistence/              DOC, CAS e idempotencia
│   ├── storage/                  POST policy signer, head/copy/lectura acotada
│   └── config/                   parámetros documentales y región
└── worker/
    ├── pom.xml
    ├── src/main/java/com/pasoclaro/worker/
    │   ├── WorkerApplication.java    no web; processDocument
    │   ├── application/              DocumentProcessor/generación/caché
    │   ├── persistence/              updates parciales, DOC, slots y caché
    │   ├── storage/                  S3 VersionId/objetos inmutables
    │   ├── analysis/                 preflight, Textract y Bedrock
    │   └── config/                   clientes, Clock/IDs, intentos
    ├── src/main/resources/           perfiles lambda/local-test
    ├── src/assembly/                 ZIP raíz + lib
    └── src/test/                     handler, corpus, carreras y fallos
frontend/src/app/
├── core/api/                     tipos001+002 y tres operaciones nuevas
├── core/session/                 intenciones, recuperación y orden de snapshots
├── features/prepare/             selector y validación de archivo
├── features/processing/          carga/polling/recuperación
├── features/form/                guía activa e instrucción original
└── shared/                       estados/errores/foco
frontend/e2e/                     regresión001 y recorridos002
prompts/guia-formulario-v1.md      recurso exacto y huella
contracts/bedrock-guide.schema.json
templates/taller-demo/v1/        añadir perfil OCR; conservar bundles001
tests/fixtures/documents/        corpus ficticio/manifest de hashes
infra/template.yaml              worker, permisos, CORS y lifecycle
scripts/                         verificar/publicar dos ZIP y smoke002
.github/workflows/verify.yml      regresión001 y verificación002
docs/verificacion/               evidencia futura por revisión/entorno
```

**Structure Decision**: common puro; adaptadores mínimos por ejecutable y contrato
físico compartido. Worker no importa api y no se crea un cuarto módulo para la demo.

## Traceability and sequencing

| Requisito | Diseño | Evidencia futura |
|---|---|---|
| FR-001; US1/AC1; US2/AC1; SC-001 | Autorización/POST y preflight | P01–P05, N01–N04, límites exactos, POST real |
| FR-002/FR-006; US2/AC2; SC-003 | Reconocedor determinista | P06, N05–N10; no invocar IA con instrucciones no verificadas |
| FR-003; US1/AC1 | Estados/poll/deadline | Evento perdido; esperaUI120s distinta del deadline300s |
| FR-004; US1/AC2; SC-002 | Guía, caché y fuentes | AI01–AI08, revisión de seis explicaciones reales |
| FR-005; US1/AC3 | Resolver, guardas y PDF001 | Captura→preguntas→editar→PDF; fuente/bundle íntegros |
| FR-007; US2/AC3; SC-004 | Retry/example y replay | Copy incierto, firma vencida, avance conservado |
| FR-008 | Token001, roles y accesibilidad | Acceso ajeno/expirado, revocar, NVDA/teclado/200% |
| FR-009; SC-004 | stateVersion, leases y documento activo | Duplicado/tardío, dos pestañas, guardado/exportación concurrentes |
| Siete edge cases | processing/UI y corpus | Matriz quickstart; jamás presentar FAILED/REJECTED como READY |

Secuencia para tasks: gates de handler/firma/migración → estados/autorización →
reconocimiento/guía y P1 completo → recuperaciónP2 → nube/accesibilidad/medidas y
revisión. Cada historia integra backend/frontend/verificación. No se declara
terminada una historia que solo funciona con simulaciones de los servicios.

## Complexity Tracking

Sin violaciones constitucionales. El worker es el segundo ejecutable previsto por
la arquitectura y separa análisis lento del timeout HTTP25s. La complejidad de CAS,
versiones y leases protege el avance; no se añade orquestador ni cola para una página.

## Design validation observed

2026-12-13: OpenAPI3.1 validado con el tooling Python ya instalado en el proyecto;
nueve operaciones, tres nuevas y ninguna de003. Cuatro ejemplos raíz validados
contra los esquemas acumulados. Enlaces locales y bloques Markdown comprobados.
Solo se generaron artefactos de diseño y se seleccionó el contexto/rama de002.
No se ejecutaron build, tests de aplicación, invocaciones ni cambios AWS en esta fase.
