# Tasks: Formulario guiado y exportación

**Input**: documentos de `specs/001-formulario-guiado/`.
**Prerequisites**: [plan](plan.md), [spec](spec.md), [research](research.md),
[data-model](data-model.md), [contratos](contracts/README.md) y [quickstart](quickstart.md).
**Gobernanza**: [constitución 1.2.0](../../.specify/memory/constitution.md), incluido Gitflow.
**Fecha**: 2026-12-12. Estado: tareas generadas; ninguna ejecutada.

**Tests**: se incluyen comprobaciones de los escenarios explícitos de la spec y
sus riesgos de validación, conservación, acceso, concurrencia y PDF. Se preparan
junto a cada historia y se ejecutan contra la implementación real; no se exige
un proceso TDD ni una suite que solo replique getters/configuración.

**Organization**: tareas agrupadas por historia. US1 = completar/revisar/descargar
(P1); US2 = interrumpir/recuperar (P2). Las fases comunes habilitan ambas.
El alcance es 001: no incorpora captura, IA ni voz de 002/003.

## Format: `[ID] [P?] [Story] Description`

- Todas las tareas comienzan con checkbox pendiente y un ID secuencial.
- `[P]` señala trabajo en archivos distintos que puede ejecutarse en paralelo
  una vez satisfechas sus dependencias; no autoriza saltarse los gates de fase.
- `[US1]`/`[US2]` solo aparecen en fases de historia.
- Cada tarea indica archivos exactos desde la raíz, dependencias y, cuando aplica,
  citas a `data-model.md` con `Entity.field`. Los archivos futuros se muestran
  como rutas de trabajo, no como enlaces a archivos ya existentes.
- Una tarea solo se marca completa con el cambio y la comprobación correspondientes.

## Path Conventions

Backend Maven: `backend/common` y `backend/api`, paquete `com.pasoclaro`.
SPA: `frontend`. Plantilla compartida: `templates/taller-demo/v1`.
Infraestructura: `infra` y `scripts`. Evidencia: `docs/verificacion`;
artefactos privados locales en `.local`, excluidos de Git.
Remoto: `https://github.com/gad-dev-java/aws-hackaton-codigofacilito.git`.
Rama de implementación prevista: `feature/001-formulario-guiado`; la selección
de Spec Kit permanece `specs/001-formulario-guiado`.

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Inicializar repositorio, herramientas y entorno local sin perder el trabajo existente.

- [X] T001 Preparar exclusiones de datos locales, secretos y salidas de build; documentar Gitflow, el remoto oficial y la selección explícita de spec para el arranque. Archivos: `.gitignore`, `.gitattributes`, `docs/gitflow.md`.

- [X] T002 Comprobar primero si el remoto tiene historial; inicializar o vincular Git local sin sobrescribir ese historial, configurar origin con `https://github.com/gad-dev-java/aws-hackaton-codigofacilito.git` y establecer main, develop y feature/001-formulario-guiado conforme a la excepción de arranque de la constitución; conservar el contexto lógico 001 y registrar el estado real. Archivos: `.git/config`, `docs/gitflow.md`. Depende de T001.

- [X] T003 [P] Crear parent y módulos common/api con las dependencias exactas del plan, BOM y excepciones Jackson, release 21, Lombok provided/processor y Maven Wrapper; no crear worker ni clientes de 002/003. Archivos: `backend/pom.xml`, `backend/common/pom.xml`, `backend/api/pom.xml`, `backend/mvnw`, `backend/mvnw.cmd`, `backend/.mvn/wrapper/maven-wrapper.properties`. Depende de T002.

- [X] T004 [P] Crear la SPA standalone zoneless pasoclaro con las versiones del plan, Reactive Forms, router, CDK y scripts start/test/build/e2e; fijar lockfile, Node/npm y herramientas Vitest/Playwright. Archivos: `frontend/package.json`, `frontend/package-lock.json`, `frontend/angular.json`, `frontend/.nvmrc`, `frontend/src/main.ts`, `frontend/playwright.config.ts`. Depende de T002.

- [X] T005 [P] Definir DynamoDB Local por el digest de research.md, loopback y volumen persistente; crear inicializador idempotente de tabla/control y directorios privados que rechace endpoints externos, preserve sesiones y no cambie credenciales globales. Archivos: `infra/local/compose.yaml`, `scripts/local-init.ps1`. Modelo canónico: [DemoControl.enabled](data-model.md#dm-control), [DemoControl.sessionsCreated](data-model.md#dm-control). Depende de T002.

**Checkpoint**: Estructura y arranque base preparados; todavía no se declara un formulario funcionando.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Completar tipos, adaptadores, protocolo, acceso y el gate real de compatibilidad antes de las historias.

**Gate**: las historias empiezan después de cerrar esta fase y el gate T017.

- [X] T006 Definir records/modelos y puertos compartidos de formulario, sesión, respuesta, exportación e intención, sin Spring/AWS en common; expresar tipos, opcionales e identidades conforme al modelo y habilitar Clock/IDs sustituibles en los servicios. Archivos: `backend/common/src/main/java/com/pasoclaro/common/form/FormTemplateVersion.java`, `backend/common/src/main/java/com/pasoclaro/common/form/FormField.java`, `backend/common/src/main/java/com/pasoclaro/common/form/FormValidator.java`, `backend/common/src/main/java/com/pasoclaro/common/form/PreparedGuide.java`, `backend/common/src/main/java/com/pasoclaro/common/session/Session.java`, `backend/common/src/main/java/com/pasoclaro/common/session/Answer.java`, `backend/common/src/main/java/com/pasoclaro/common/session/Export.java`, `backend/common/src/main/java/com/pasoclaro/common/session/IdempotentIntent.java`, `backend/common/src/main/java/com/pasoclaro/common/session/DemoControl.java`. Modelo canónico: [FormTemplateVersion.templateId](data-model.md#dm-template), [FormTemplateVersion.templateVersion](data-model.md#dm-template), [FormField.id](data-model.md#dm-field), [Answer.fieldId](data-model.md#dm-answer), [Session.sessionId](data-model.md#dm-session), [Session.answers](data-model.md#dm-session), [Session.export](data-model.md#dm-session). Depende de T003, T004, T005.

- [X] T007 [P] Configurar perfiles local/lambda y propiedades tipadas a partir de demo-config.yaml; seleccionar explícitamente clientes síncronos URLConnection, endpoint/credenciales ficticios solo en local y roles AWS en lambda; limitar deadlines y reintentos según el perfil. Archivos: `backend/api/src/main/java/com/pasoclaro/api/config/AwsClientConfiguration.java`, `backend/api/src/main/java/com/pasoclaro/api/config/DemoProperties.java`, `backend/api/src/main/resources/application-local.yml`, `backend/api/src/main/resources/application-lambda.yml`. Depende de T006.

- [X] T008 Definir el puerto de objetos privados y sus adaptadores S3/disco con referencias de versión, lectura, escritura y eliminación de versiones; verificar que las rutas locales resueltas permanezcan dentro de .local/objects y fallar si lambda intenta usar disco. Archivos: `backend/api/src/main/java/com/pasoclaro/api/storage/PrivateObjectStore.java`, `backend/api/src/main/java/com/pasoclaro/api/storage/S3PrivateObjectStore.java`, `backend/api/src/main/java/com/pasoclaro/api/storage/LocalPrivateObjectStore.java`. Modelo canónico: [Export.objectKey](data-model.md#dm-export), [Export.versionId](data-model.md#dm-export), [Export.sizeBytes](data-model.md#dm-export), [Export.sha256](data-model.md#dm-export). Depende de T007.

- [X] T009 [P] Crear records HTTP y el mapeo de snapshots/errores contra la proyección OpenAPI; configurar rechazo de JSON desconocido o mal formado, tipos y límites de transporte, y fechas UTC; mantener privados hashes, claves y versiones S3. Archivos: `backend/api/src/main/java/com/pasoclaro/api/web/dto/SessionSnapshotResponse.java`, `backend/api/src/main/java/com/pasoclaro/api/web/dto/SessionRequests.java`, `backend/api/src/main/java/com/pasoclaro/api/web/SessionResponseMapper.java`. Modelo canónico: [Answer.value](data-model.md#dm-answer), [Answer.displayValue](data-model.md#dm-answer), [Answer.confirmed](data-model.md#dm-answer), [Answer.revision](data-model.md#dm-answer), [Answer.updatedAt](data-model.md#dm-answer). Depende de T006.

- [X] T010 Implementar mapeo PK/SK y puertos de META/IDEMP/CONTROL, lecturas consistentes y primitivas transaccionales condicionadas; respetar límites de elementos y replay, sin Scan ni ConditionCheck duplicado sobre un META actualizado. Archivos: `backend/api/src/main/java/com/pasoclaro/api/persistence/DynamoSessionRepository.java`, `backend/api/src/main/java/com/pasoclaro/api/persistence/SessionItem.java`, `backend/api/src/main/java/com/pasoclaro/api/persistence/IdempotencyItem.java`, `backend/api/src/main/java/com/pasoclaro/api/persistence/DemoControlRepository.java`. Modelo canónico: [Session.createdAt](data-model.md#dm-session), [Session.updatedAt](data-model.md#dm-session), [Session.templateId](data-model.md#dm-session), [Session.templateVersion](data-model.md#dm-session), [Session.inputMode](data-model.md#dm-session), [Session.activeDocument](data-model.md#dm-session), [Session.guide](data-model.md#dm-session), [Session.currentStep](data-model.md#dm-session), [Session.currentFieldId](data-model.md#dm-session). Depende de T007, T009.

- [X] T011 Implementar emisión de token opaco, hash y comparación constante, y filtro stateless que autorice la sesión y su fecha antes de cualquier operación o replay; aplicar errores 401/404/410 del contrato sin distinguir sesión ajena de inexistente. Archivos: `backend/api/src/main/java/com/pasoclaro/api/security/SessionTokenService.java`, `backend/api/src/main/java/com/pasoclaro/api/security/SessionAccessFilter.java`, `backend/api/src/main/java/com/pasoclaro/api/security/SecurityConfiguration.java`. Modelo canónico: [Session.tokenHash](data-model.md#dm-session), [Session.accessState](data-model.md#dm-session), [Session.expiresAt](data-model.md#dm-session). Depende de T010.

- [X] T012 Unificar Problem RFC 9457, X-Request-Id/no-store, errores de validación y límites por frecuencia/sesión/demo; configurar CORS de origen exacto y cabeceras expuestas, salud sin detalles, Swagger solo local y logs sin cuerpos, tokens, respuestas ni IP. Archivos: `backend/api/src/main/java/com/pasoclaro/api/web/ApiExceptionHandler.java`, `backend/api/src/main/java/com/pasoclaro/api/web/RequestPolicyFilter.java`, `backend/api/src/main/java/com/pasoclaro/api/config/WebConfiguration.java`, `backend/api/src/main/resources/logback-spring.xml`. Depende de T009, T011.

- [X] T013 Crear arranque Spring y handler HTTP API payload 2.0 del adaptador elegido; registrar application/pdf como contenido binario sin configurar una REST API distinta. Archivos: `backend/api/src/main/java/com/pasoclaro/api/Application.java`, `backend/api/src/main/java/com/pasoclaro/api/config/StreamLambdaHandler.java`. Depende de T012.

- [X] T014 [P] Crear tipos HTTP, cliente de las seis operaciones, interceptor Bearer restringido a origen/segmento base exactos y almacenamiento de solo credencial SessionAccess; exponer fallos de almacenamiento para que la UI pueda informar y no reintentar automáticamente crear sesión. Archivos: `frontend/src/app/core/api/session-api.ts`, `frontend/src/app/core/api/api.models.ts`, `frontend/src/app/core/api/session-auth.interceptor.ts`, `frontend/src/app/core/session/credentials-store.ts`. Depende de T009, T004.

- [X] T015 [P] Preparar shell accesible, estilos de foco/contraste, ajuste de texto, controles nativos y utilidades de foco/anuncio único; aplicar el diseño compartido sin controles de carga o voz. Archivos: `frontend/src/app/app.ts`, `frontend/src/styles.css`, `frontend/src/app/core/accessibility/focus.service.ts`, `frontend/src/app/core/accessibility/announcement.service.ts`. Depende de T004.

- [X] T016 Crear perfiles Maven local/lambda: repackage local con classifier, ZIP Lambda con clases/recursos en raíz y dependencias lib, sin Tomcat embebido; copiar recursos PDF/TTF sin filtrado. Archivos: `backend/api/pom.xml`, `backend/api/src/assembly/bin.xml`. Depende de T013, T008.

- [X] T017 Ejecutar build inicial, árbol/effective POM y pruebas de humo del handler sobre JSON, acceso inválido y PDF mínimo de prueba; verificar BOM/Lombok, estructura ZIP y byte/hash exacto tras Base64; registrar lo observado y resolver incompatibilidades antes de avanzar. Archivos: `backend/api/src/test/java/com/pasoclaro/api/config/HttpApiV2SmokeTest.java`, `docs/verificacion/resultados.md`. Depende de T016, T014, T015.

**Checkpoint**: Fundación lista cuando el stack y el handler HTTP v2 pasan las comprobaciones iniciales registradas.

---

## Phase 3: User Story 1 - Completar, revisar y descargar (Priority: P1) — MVP

**Purpose**: Completar el formulario preparado por escrito y obtener un PDF correspondiente a lo confirmado.

**Independent Test**: abrir el ejemplo, confirmar seis campos, editar uno y comparar los seis valores/etiquetas de revisión y PDF. Repetir omitiendo apoyo y con los textos máximos; completar con teclado/NVDA. Cubre los nueve escenarios de US1, SC-001, SC-003 y SC-005.

### Comprobaciones de la historia

- [X] T018 [P] [US1] Preparar comprobaciones de normalización, catálogos, omisión y precedencia de errores con los fixtures compartidos y las fronteras de la spec; ejecutar contra el validador real al completar su implementación. Archivos: `backend/common/src/test/java/com/pasoclaro/common/form/FormValidatorTest.java`. Depende de T017.

- [X] T019 [P] [US1] Preparar pruebas HTTP de creación/consulta, guardado confirmado, exportación/descarga y errores de esquema/acceso contra los contratos 001; comprobar cabeceras y ausencia de datos internos. Archivos: `backend/api/src/test/java/com/pasoclaro/api/web/FormJourneyContractTest.java`. Depende de T017.

- [X] T020 [P] [US1] Preparar comparaciones de seis campos AcroForm, etiquetas, omisión y revisión, más casos de acentos y valores máximos; comprobar página única, fuente embebida y ausencia de sustituciones. Archivos: `backend/api/src/test/java/com/pasoclaro/api/pdf/PdfServiceTest.java`. Depende de T017.

- [X] T021 [P] [US1] Preparar pruebas Vitest del validador y de estados borrador/guardado, una intención en vuelo, edición/retorno y descarga/error Blob con HttpTestingController y estabilización zoneless. Archivos: `frontend/src/app/core/session/session-facade.spec.ts`, `frontend/src/app/shared/form/form-validator.spec.ts`, `frontend/src/app/core/api/pdf-download.spec.ts`. Depende de T017.

### Implementación e integración de la historia

- [X] T022 [P] [US1] Materializar schema.json, guía preparada y repertorio desde la spec/contratos, con instrucciones originales, catálogos y mapa PDF versionados; dejar el manifiesto pendiente del cierre de T025, sin calcular hashes de recursos todavía incompletos; hacer que Java y Angular consuman la misma definición, sin copias editadas independientemente. Archivos: `templates/taller-demo/v1/schema.json`, `templates/taller-demo/v1/guide.json`, `templates/taller-demo/v1/text-rules.json`, `backend/common/pom.xml`, `frontend/angular.json`. Modelo canónico: [FormTemplateVersion.templateId](data-model.md#dm-template), [FormTemplateVersion.templateVersion](data-model.md#dm-template), [FormTemplateVersion.title](data-model.md#dm-template), [FormTemplateVersion.demoNotice](data-model.md#dm-template), [FormTemplateVersion.language](data-model.md#dm-template), [FormTemplateVersion.pageCount](data-model.md#dm-template), [FormTemplateVersion.fields](data-model.md#dm-template), [FormTemplateVersion.pdfFieldMap](data-model.md#dm-template), [FormField.id](data-model.md#dm-field), [FormField.order](data-model.md#dm-field), [FormField.label](data-model.md#dm-field), [FormField.kind](data-model.md#dm-field), [FormField.required](data-model.md#dm-field), [FormField.example](data-model.md#dm-field), [FormField.instruction](data-model.md#dm-field), [FormField.options](data-model.md#dm-field), [FormField.textValidation](data-model.md#dm-field), [PreparedGuide.templateVersion](data-model.md#dm-guide), [PreparedGuide.status](data-model.md#dm-guide), [PreparedGuide.origin](data-model.md#dm-guide), [PreparedGuide.documentId](data-model.md#dm-guide), [PreparedGuide.items.fieldId](data-model.md#dm-guide), [PreparedGuide.items.explanation](data-model.md#dm-guide), [PreparedGuide.items.source.instructionId](data-model.md#dm-guide), [PreparedGuide.items.source.text](data-model.md#dm-guide), [PreparedGuide.items.source.pageNumber](data-model.md#dm-guide), [PreparedGuide.items.source.documentId](data-model.md#dm-guide). Depende de T017.

- [X] T023 [P] [US1] Incluir Noto Sans y licencia desde la revisión/hash fijados y crear el PDF ficticio en blanco con sus seis IDs e instrucciones; dimensionar las áreas multilinea para las longitudes máximas y fijar apariencias/fuente sin depender del visor. Archivos: `templates/taller-demo/v1/fonts/NotoSans-Regular.ttf`, `templates/taller-demo/v1/fonts/OFL.txt`, `templates/taller-demo/v1/form.pdf`. Depende de T017.

- [X] T024 [US1] Implementar FormValidator autoritativo con el repertorio y reglas canónicos, grafemas Java y mensajes de la spec; producir valores normalizados y rechazar sin truncar ni alterar otros campos. Archivos: `backend/common/src/main/java/com/pasoclaro/common/form/TemplateFormValidator.java`. Modelo canónico: [Session.answers.nombreCompleto](data-model.md#dm-session), [Session.answers.domicilio](data-model.md#dm-session), [Session.answers.distrito](data-model.md#dm-session), [Session.answers.taller](data-model.md#dm-session), [Session.answers.turno](data-model.md#dm-session), [Session.answers.apoyoPreferido](data-model.md#dm-session). Depende de T022, T018.

- [X] T025 [US1] Después de T022 y T023, crear el paso de preparación que calcula y fija assetHashes según el modelo, excluyendo schema.json de su propio mapa; integrar su modo --check antes de empaquetar Java/Angular. Implementar TemplateRepository para cargar y verificar la versión, los hashes fijados, los campos PDF y la guía, sin regenerar el manifiesto en ejecución ni aceptar discrepancias. Archivos: `scripts/finalize-template-manifest.mjs`, `templates/taller-demo/v1/schema.json`, `backend/common/pom.xml`, `frontend/package.json`, `backend/api/src/main/java/com/pasoclaro/api/application/TemplateRepository.java`. Modelo canónico: [FormTemplateVersion.assetHashes](data-model.md#dm-template). Depende de T022, T023, T008.

- [X] T026 [US1] Implementar creación EXAMPLE y consulta de snapshot, con admisión transaccional global, token emitido una vez y progreso calculado; exponer POST /sessions y GET /sessions/{sessionId} sin habilitar UPLOAD. Archivos: `backend/api/src/main/java/com/pasoclaro/api/application/SessionService.java`, `backend/api/src/main/java/com/pasoclaro/api/application/ProgressCalculator.java`, `backend/api/src/main/java/com/pasoclaro/api/web/SessionController.java`. Modelo canónico: [Session.sessionId](data-model.md#dm-session), [Session.createdAt](data-model.md#dm-session), [Session.updatedAt](data-model.md#dm-session), [Session.expiresAt](data-model.md#dm-session), [Session.revision](data-model.md#dm-session), [Session.inputMode](data-model.md#dm-session), [Session.activeDocument](data-model.md#dm-session), [Session.guide](data-model.md#dm-session), [Session.currentStep](data-model.md#dm-session), [Session.currentFieldId](data-model.md#dm-session), [DemoControl.enabled](data-model.md#dm-control), [DemoControl.sessionsCreated](data-model.md#dm-control). Depende de T025, T024, T010, T011.

- [X] T027 [US1] Implementar PATCH de respuesta, validación y transacción de dato/replay con expectedRevision, orden autorización→idempotencia→CAS y cuota; modificar solo el campo confirmado, recalcular progreso e invalidar el export anterior. Archivos: `backend/api/src/main/java/com/pasoclaro/api/application/AnswerService.java`, `backend/api/src/main/java/com/pasoclaro/api/web/AnswerController.java`. Modelo canónico: [Answer.fieldId](data-model.md#dm-answer), [Answer.value](data-model.md#dm-answer), [Answer.displayValue](data-model.md#dm-answer), [Answer.confirmed](data-model.md#dm-answer), [Answer.revision](data-model.md#dm-answer), [Answer.updatedAt](data-model.md#dm-answer), [Session.answers](data-model.md#dm-session), [Session.revision](data-model.md#dm-session), [Session.usage.confirmedWrites](data-model.md#dm-session), [Session.export](data-model.md#dm-session), [IdempotentIntent.idempotencyKey](data-model.md#dm-intent), [IdempotentIntent.requestHash](data-model.md#dm-intent), [IdempotentIntent.status](data-model.md#dm-intent), [IdempotentIntent.responseStatus](data-model.md#dm-intent), [IdempotentIntent.body](data-model.md#dm-intent), [IdempotentIntent.expiresAt](data-model.md#dm-intent). Depende de T026, T019.

- [X] T028 [P] [US1] Implementar rellenado PDFBox desde respuestas confirmadas, con etiquetas completas, apoyo No indicado, fuente embebida y apariencias; ajustar líneas conservando íntegros los valores sin reducirlos por debajo del mínimo del diseño. Archivos: `backend/api/src/main/java/com/pasoclaro/api/pdf/PdfService.java`. Depende de T023, T024, T020.

- [X] T029 [US1] Implementar POST export y GET content: revalidar revisión/revisión humana, reservar y reconciliar intención/lease, reutilizar PDF vigente, publicar con CAS y transmitir objeto privado versionado; manejar fallo, revisión antigua, acceso ajeno y generación interrumpida sin perder respuestas. Archivos: `backend/api/src/main/java/com/pasoclaro/api/application/ExportService.java`, `backend/api/src/main/java/com/pasoclaro/api/web/ExportController.java`. Modelo canónico: [Export.exportId](data-model.md#dm-export), [Export.revision](data-model.md#dm-export), [Export.objectKey](data-model.md#dm-export), [Export.versionId](data-model.md#dm-export), [Export.sizeBytes](data-model.md#dm-export), [Export.sha256](data-model.md#dm-export), [Export.createdAt](data-model.md#dm-export), [Export.expiresAt](data-model.md#dm-export), [Export.status](data-model.md#dm-export), [Export.downloadPath](data-model.md#dm-export), [Export.mediaType](data-model.md#dm-export), [Export.fileName](data-model.md#dm-export), [IdempotentIntent.idempotencyKey](data-model.md#dm-intent), [IdempotentIntent.requestHash](data-model.md#dm-intent), [IdempotentIntent.status](data-model.md#dm-intent), [IdempotentIntent.leaseOwner](data-model.md#dm-intent), [IdempotentIntent.leaseUntil](data-model.md#dm-intent), [IdempotentIntent.responseStatus](data-model.md#dm-intent), [IdempotentIntent.body](data-model.md#dm-intent), [IdempotentIntent.generationReserved](data-model.md#dm-intent), [IdempotentIntent.expiresAt](data-model.md#dm-intent), [Session.exportLease](data-model.md#dm-session), [Session.usage.exportGenerations](data-model.md#dm-session). Depende de T027, T028.

- [X] T030 [P] [US1] Implementar validación Angular desde el mismo repertorio/schema, con Intl.Segmenter y errores de la spec; inspeccionar entrada cruda antes del saneamiento del input, sin maxlength UTF-16 como regla de negocio. Archivos: `frontend/src/app/shared/form/form-validator.ts`, `frontend/src/app/shared/form/raw-text-input.directive.ts`. Modelo canónico: [Session.answers.nombreCompleto](data-model.md#dm-session), [Session.answers.domicilio](data-model.md#dm-session), [Session.answers.distrito](data-model.md#dm-session), [Session.answers.taller](data-model.md#dm-session), [Session.answers.turno](data-model.md#dm-session), [Session.answers.apoyoPreferido](data-model.md#dm-session). Depende de T022, T021.

- [X] T031 [US1] Implementar SessionFacade con signals/computed, snapshot confirmado separado de borradores, intención inmutable, serialización de mutaciones y confirmación explícita antes de avanzar; conservar el borrador al fallar y hacer GET tras replay. Archivos: `frontend/src/app/core/session/session-facade.ts`. Depende de T014, T030.

- [X] T032 [US1] Implementar inicio/preparación del ejemplo, aviso ficticio y creación solo por acción explícita; guardar la credencial antes de navegar y mostrar la imposibilidad de recuperación si el almacenamiento falla. Archivos: `frontend/src/app/features/home/home-page.ts`, `frontend/src/app/features/prepare/prepare-page.ts`. Depende de T031, T015.

- [X] T033 [US1] Implementar pregunta por paso con controles tipados y sin preselección, guía/original, progreso, volver, guardar y omisión explícita; manejar errores de campo sin sustituir respuestas confirmadas. Archivos: `frontend/src/app/features/form/question-page.ts`, `frontend/src/app/features/form/question-page.html`. Depende de T032.

- [X] T034 [US1] Implementar revisión de seis valores/etiquetas y edición con retorno al campo correspondiente; exigir resolver borradores antes de exportar y ofrecer guardar/descartar/seguir editando. Archivos: `frontend/src/app/features/review/review-page.ts`, `frontend/src/app/features/review/review-page.html`. Depende de T033.

- [X] T035 [US1] Implementar resultado con resumen y descarga Blob autenticada, MIME/tamaño y nombre seguros, tratamiento de Problem Blob/gateway y liberación de URL de objeto cuando termine su uso. Archivos: `frontend/src/app/core/api/pdf-download.ts`, `frontend/src/app/features/result/result-page.ts`, `frontend/src/app/features/result/result-page.html`. Depende de T034, T029.

- [X] T036 [US1] Conectar rutas de US1, guardas de navegación, foco h1/error/Editar y anuncios únicos; conservar teclado, contraste y texto ampliado en todos los estados, incluidas confirmaciones y errores. Archivos: `frontend/src/app/app.routes.ts`, `frontend/src/app/features/form/question-page.ts`, `frontend/src/app/features/review/review-page.ts`. Depende de T035, T015.

- [X] T037 [US1] Probar contra DynamoDB Local dos escrituras con la misma revisión, replay tras commit y colisión de claves/leases de exportación; verificar un solo efecto, cuota y ausencia de publicación de un PDF de revisión perdida. Archivos: `backend/api/src/test/java/com/pasoclaro/api/persistence/SessionTransactionsIT.java`. Depende de T029, T005.

- [X] T038 [US1] Ejecutar las pruebas Java/Vitest y el smoke HTTP del quickstart contra servicios reales locales; comparar los fixtures entre Java/Angular y revisar el PDF máximo visualmente y por sus campos, registrando resultados observados. Archivos: `docs/verificacion/resultados.md`, `specs/001-formulario-guiado/quickstart.md`. Depende de T024, T019, T020, T021, T036, T037.

- [X] T039 [US1] Implementar y ejecutar Playwright del recorrido escrito con corrección, omisión, validación, cambio de taller sin perder turno y nueva exportación; comprobar descarga y ausencia de peticiones a OCR/IA/voz. Archivos: `frontend/e2e/formulario-guiado.spec.ts`. Depende de T038.

- [X] T040 [US1] Ejecutar el recorrido US1 con teclado/NVDA y la matriz de anchos/texto/zoom, incluyendo foco de retorno y anuncios; registrar versiones, resultados y barreras reales, y corregir los incumplimientos encontrados. Archivos: `docs/verificacion/001-us1-accesibilidad.md`, `docs/verificacion/resultados.md`. Depende de T039.

**Checkpoint**: US1 es utilizable sin cargar archivo ni micrófono y cumple sus escenarios de aceptación.

---

## Phase 4: User Story 2 - Interrumpir y recuperar el avance (Priority: P2)

**Purpose**: Recuperar lo confirmado dentro de la vigencia y resolver interrupciones, caducidad y borrado sin fugas.

**Independent Test**: confirmar tres campos, cerrar y reabrir el mismo navegador antes del vencimiento y repetir reiniciando la API. Verificar pérdida de respuesta, token ajeno, vencimiento, revocación y PDF protegido. Cubre los cuatro escenarios de US2, SC-002 y SC-004.

### Comprobaciones de la historia

- [X] T041 [P] [US2] Preparar pruebas de expiración con Clock controlado, token ajeno, revocación, DELETE repetido y limpieza parcial; incluir acceso a PDF propio/ajeno y carreras con guardar/exportar. Archivos: `backend/api/src/test/java/com/pasoclaro/api/security/SessionLifecycleIT.java`. Depende de T040.

- [X] T042 [P] [US2] Preparar pruebas de arranque con credencial existente, GET como autoridad, almacenamiento no disponible, error de red y falta de confirmación, sin persistir respuestas/borradores ni recrear sesiones automáticamente. Archivos: `frontend/src/app/core/session/session-recovery.spec.ts`, `frontend/src/app/features/resume/resume-page.spec.ts`. Depende de T040.

### Implementación e integración de la historia

- [X] T043 [US2] Implementar revocación atómica y DELETE con marcador mínimo, eliminando respuestas antes de devolver 204 y bloqueando publicaciones tardías; conservar los datos mínimos para repetir la limpieza hasta el vencimiento. Archivos: `backend/api/src/main/java/com/pasoclaro/api/application/SessionLifecycleService.java`, `backend/api/src/main/java/com/pasoclaro/api/web/SessionController.java`. Modelo canónico: [Session.accessState](data-model.md#dm-session), [Session.tokenHash](data-model.md#dm-session), [Session.sessionId](data-model.md#dm-session), [Session.expiresAt](data-model.md#dm-session), [Session.revokedAt](data-model.md#dm-session), [Session.cleanupState](data-model.md#dm-session). Depende de T041.

- [X] T044 [US2] Implementar rehidratación de credencial y consulta de snapshot al iniciar/retomar, sin convertir borradores en respuestas; conservar acceso durante fallos recuperables y limpiar solo ante estado terminal confirmado. Archivos: `frontend/src/app/core/session/session-recovery.ts`. Depende de T042, T031.

- [X] T045 [US2] Implementar la pantalla Retomar y navegación al paso calculado por servidor, incluido REVIEW/RESULT; mostrar información de recuperación/almacenamiento sin prometer borradores ni renovación de vigencia. Archivos: `frontend/src/app/features/resume/resume-page.ts`, `frontend/src/app/features/resume/resume-page.html`. Depende de T044.

- [X] T046 [US2] Implementar avance no disponible y reemplazo explícito de sesión: continuar la existente o confirmar DELETE antes de sustituir su credencial; añadir confirmación/cancelación de borrado y foco accesible. Archivos: `frontend/src/app/features/unavailable/unavailable-page.ts`, `frontend/src/app/features/home/home-page.ts`, `frontend/src/app/app.routes.ts`. Depende de T045, T043.

- [X] T047 [US2] Completar recuperación de mutación incierta, conflicto entre pestañas y respuestas GET antiguas: reintentar exactamente la intención pendiente, respetar Retry-After, consultar estado reciente y pedir decisión antes de confirmar otra intención. Archivos: `frontend/src/app/core/session/session-facade.ts`, `frontend/src/app/core/session/session-recovery.ts`. Depende de T046, T027.

- [X] T048 [US2] Implementar limpieza acotada por plazo de filas IDEMP y de todas las versiones/marcadores del prefijo de sesión; marcar COMPLETE/PARTIAL y permitir reanudar sin restituir acceso; no prometer borrado físico por TTL. Archivos: `backend/api/src/main/java/com/pasoclaro/api/application/SessionCleanupService.java`. Modelo canónico: [Session.cleanupState](data-model.md#dm-session), [Session.revokedAt](data-model.md#dm-session), [Session.expiresAt](data-model.md#dm-session). Depende de T043, T008.

- [X] T049 [US2] Ejecutar pruebas de recuperación con DynamoDB/objetos persistentes tras reiniciar API y de expiración/revocación/acceso ajeno; comprobar que no se devuelve snapshot ni PDF protegido en errores y que borrar no deja respuestas accesibles. Archivos: `backend/api/src/test/java/com/pasoclaro/api/persistence/SessionRecoveryIT.java`, `docs/verificacion/resultados.md`. Depende de T048, T041.

- [X] T050 [US2] Implementar y ejecutar Playwright cerrando/reabriendo el mismo navegador con credencial conservada, guardado incierto, sesión vencida/revocada, dos pestañas y borrado cancelado/confirmado; verificar recuperación y ausencia de fuga en almacenamiento/URL. Archivos: `frontend/e2e/recuperar-avance.spec.ts`. Depende de T047, T049, T042.

- [X] T051 [US2] Ejecutar la prueba independiente US2 con tres campos confirmados, cierre/reapertura y reinicio backend; repetir con teclado y registrar acceso inválido, pérdida de respuesta y límites, conservando como no ejecutado cualquier entorno no probado. Archivos: `docs/verificacion/001-us2-recuperacion.md`, `docs/verificacion/resultados.md`. Depende de T050.

**Checkpoint**: US2 recupera el avance confirmado y los accesos ajenos/vencidos/revocados no entregan contenido.

---

## Phase 5: Polish & Cross-Cutting Concerns

**Purpose**: Publicar y verificar el incremento en AWS con build reproducible, Gitflow y evidencia.

Las tareas AWS requieren acceso e inputs reales. Un bloqueo de cuenta no se presenta como despliegue completado. Los cambios remotos, publicaciones y merges se ejecutan en su etapa; generar este documento no los ejecuta.

- [X] T052 [P] Crear recursos SAM solo de 001 y mapeo del perfil: API HTTP v2, Lambda, tabla, bucket privado/versionado, roles mínimos, CORS, TTL/Lifecycle, logs y límites; CodeUri al ZIP Maven y SkipBuild; no crear worker ni permisos/servicios de 002/003. Archivos: `infra/template.yaml`, `scripts/resolve-deployment-parameters.ps1`, `scripts/publish-demo-assets.ps1`. Depende de T051.

- [X] T053 [P] Crear build Amplify reproducible para la salida Angular acordada y generar configuración pública solo de API_BASE_URL; definir reescritura SPA que preserve assets y conexión prevista al remoto oficial/main. Archivos: `amplify.yml`, `scripts/write-frontend-config.ps1`, `frontend/src/app/core/api/runtime-config.ts`. Depende de T051.

- [X] T054 [P] Añadir comprobaciones de PR y tags para wrappers/lockfile, build/pruebas pertinentes, igualdad de recursos compartidos, contratos y ZIP; ejecutar --check del script de T025 antes del build; conservar artefactos/plantillas con el SHA/tag para publicar esa revisión, sin desplegar ni usar credenciales AWS en las pruebas locales. Archivos: `.github/workflows/verify.yml`, `scripts/verify-contracts.py`, `scripts/verify-template-resources.ps1`. Depende de T051.

- [X] T055 Preparar README con arranque local, stack, ejemplo ficticio, alcance 001, Gitflow y procedimiento de publicación/evidencia; actualizar quickstart según comandos realmente ejecutados y cerrar discrepancias de build/contrato. Archivos: `README.md`, `specs/001-formulario-guiado/quickstart.md`, `docs/gitflow.md`. Depende de T052, T053, T054.

- [X] T056 Comprobar acceso AWS del equipo, permisos/cuotas de 001 y parámetros reales; configurar presupuesto/avisos del perfil y validar SAM/build sin activar servicios futuros; registrar estado sin publicar cuentas, correo o credenciales. Archivos: `infra/demo-config.yaml`, `docs/verificacion/001-aws-preflight.md`. Depende de T055.

- [X] T057 Cerrar el incremento mediante PR de feature a develop, crear release desde develop, integrar en main/develop con commits de merge y etiquetar la versión publicable; comprobar CI y registrar PRs/tag reales sin forzar historia; tras reintegrar, abrir feature/001-evidencia-publicacion desde develop para los registros y el seguimiento posteriores. Archivos: `docs/gitflow.md`, `docs/verificacion/001-publicacion.md`. Depende de T056.

- [X] T058 Usando los artefactos/plantillas del commit etiquetado de main, desplegar SAM de 001, ejecutar publish-demo-assets y conectar/publicar Amplify con origen real de CORS; obtener las URLs de Outputs y registrar en la feature de evidencia, sin modificar directamente main. Archivos: `docs/verificacion/001-publicacion.md`, `.local/verification/deployment-outputs.json`. Depende de T057.

- [X] T059 Ejecutar smoke desde URL pública sin consola AWS: completar, recuperar, editar, descargar y revocar; comprobar bytes de PDF vía HTTP API, S3/versiones/IAM, CORS y logs, y medir latencias calientes/frías según quickstart; guardar evidencia real y corregir fallos por Gitflow. Archivos: `.local/verification/aws-001.json`, `docs/verificacion/001-publicacion.md`. Depende de T058.

- [X] T060 Incorporar URLs/resultados reales al README y registro de evidencia en feature/001-evidencia-publicacion y cerrar su PR a develop; publicar la actualización documental de main mediante la release correspondiente, actualizar el estado de 001 y dejar explícito el alcance pendiente de 002/003. Archivos: `README.md`, `docs/verificacion/resultados.md`, `specs/README.md`, `docs/decisiones-mvp.md`. Depende de T059.

**Checkpoint**: 001 queda publicado y verificado en sus entornos ejecutados; 002/003 continúan fuera del incremento.

---

## Dependencies & Execution Order

### Phase Dependencies

```mermaid
flowchart TD
    S["Fase 1: T001–T005 · Setup"] --> F["Fase 2: T006–T017 · Base y gate"]
    F --> U1["Fase 3: T018–T040 · US1"]
    U1 --> U2["Fase 4: T041–T051 · US2"]
    U2 --> P["Fase 5: T052–T060 · Publicación y evidencia"]
    U1 --> M["Primer incremento demostrable local"]
```

Las dependencias explícitas de cada tarea son necesarias, además del gate de fase.
Las tareas sin `[P]` se ejecutan en orden. Las preparaciones de pruebas no acreditan
su aprobación: deben ejecutarse contra el resultado real antes del checkpoint.

### User Story Dependencies

- US1 puede completarse sobre la base sin US2, sin captura y sin voz.
- US2 reutiliza el recorrido de US1: se planifica después de su checkpoint porque
  requiere crear y confirmar respuestas reales. Su prueba independiente verifica
  recuperación y aislamiento sin depender de una captura o servicio de voz.
- La publicación de 001 requiere las dos historias; no confundir el primer incremento
  de US1 con el cumplimiento completo de la spec.

### Within Each User Story

Preparar comprobaciones → modelos/reglas → servicios → endpoints → interfaz →
integración real y evidencia. Solo iniciar una tarea cuando estén disponibles sus
dependencias; los IDs mantienen el orden de ejecución propuesto.
No marcar comprobaciones como pasadas por usar mocks o por generar el archivo.

### Parallel Opportunities

| Momento | Tareas en archivos distintos | Condición |
|---|---|---|
| Setup | T003, T004 y T005 | T001–T002 completos. |
| Base | T007, T009 y T015 | T006 completo; configurar solo sus archivos. |
| Cliente/base | T014 y T015 | T009 y el scaffold Angular disponibles; no modificar el mismo shell desde dos tareas. |
| US1 | T018, T019, T020 y T021 | Gate T017 completo; son archivos de comprobación diferentes. |
| US1 | T022 y T023 | Gate T017 completo; producen archivos distintos. El manifiesto se cierra en T025 después de ambas. |
| US1 | T030 y T028 | Recursos, validadores y comprobaciones previos completos según dependencias; TS y PDF Java no comparten archivos. |
| US2 | T041 y T042 | Checkpoint US1 completo. |
| Publicación | T052, T053 y T054 | Checkpoint US2 completo; SAM, build Amplify y CI no comparten archivos. |

La tabla describe oportunidades para un equipo; no inicia agentes ni trabajo
paralelo automáticamente. Una modificación que comparta archivos debe serializarse.

## Parallel Example: User Story 1

Tras T017, preparar en paralelo las comprobaciones de validación (T018), contrato
HTTP (T019), PDF (T020) y cliente (T021). T022 y T023 pueden producir los recursos
en sus archivos respectivos sin cerrar el manifiesto. T025 espera ambas, calcula
y fija los hashes y configura su comprobación antes del empaquetado. La aplicación
solo verifica ese manifiesto cerrado. T024 espera T018/T022.
Una vez disponibles sus prerrequisitos, T028 y T030 permiten avanzar PDF y validación
Angular por separado antes de integrar la descarga.

## Parallel Example: User Story 2

Después de US1, T041 cubre ciclo de vida/acceso en backend y T042 recuperación en
cliente, en archivos distintos. Después pueden avanzar T043 y T044; la pantalla
de reemplazo/borrado T046 integra ambos caminos y espera sus dependencias.

## Implementation Strategy

### MVP First (User Story 1 Only)

Completar Setup y Foundational; cerrar el gate T017. Construir US1 y ejecutar su
prueba independiente hasta T040. Este es el primer resultado demostrable:
ejemplo preparado → respuestas → revisión/edición → PDF accesible y completo.
El checkpoint permite revisar evidencia y seguir con US2; no autoriza omitirla de 001.

### Incremental Delivery

1. Base comprobada: tipos, persistencia, acceso, empaquetado y HTTP v2.
2. US1: resultado escrito completo, reglas y PDF.
3. US2: recuperación, interrupciones, revocación y limpieza.
4. T052–T060: AWS público, CI, Gitflow, límites y evidencia.
5. Después de 001: planificar 002 y 003 usando sus propios artefactos.

### Gitflow y cierre

T002 establece el contexto de implementación. Las modificaciones de código se
realizan en feature/001-formulario-guiado; su PR integra en develop. La publicación
pasa por release, main etiquetado y reintegración a develop según la constitución.
La evidencia obtenida después del despliegue se incorpora por PR desde una nueva
feature de documentación; cualquier actualización de main sigue el flujo de release.
Una corrección urgente de una versión ya publicada sigue hotfix y sus reintegraciones.

El resultado de `speckit-analyze` debe revisarse antes de ejecutar estas tareas.
`speckit-converge` se utiliza después de implementar para añadir trabajo faltante,
conservando las tareas existentes y la trazabilidad.

## Trazabilidad de requisitos y criterios

| Alcance | Tareas de implementación / comprobación |
|---|---|
| FR-001, FR-002, FR-013 | T022–T026, T032–T033, T038–T040. |
| FR-003, FR-004 | T018, T022, T024, T027, T030, T033–T034, T038–T039. |
| FR-005 | T010–T011, T014, T026–T027, T041–T042, T044–T045, T049–T051. |
| FR-006, FR-007 | T020, T023, T027–T029, T034–T039. |
| FR-008 | T024, T029, T031, T034–T035, T038–T039. |
| FR-009 | T011, T029, T041, T043, T046, T048–T051, T059. |
| FR-010 | T015, T021, T033–T036, T039–T040, T045–T046, T051. |
| FR-011 | T010, T012, T019, T021, T027, T029, T031, T037–T039, T047, T049–T051. |
| FR-012 | T001, T011–T012, T032, T041, T048–T052, T059–T060. |
| SC-001 | T020, T028–T029, T034–T039. |
| SC-002 | T041–T042, T044–T045, T049–T051. |
| SC-003 | T015, T033–T036, T039–T040, T051. |
| SC-004 | T011, T019, T029, T041, T043, T048–T051, T059. |
| SC-005 | T018, T020–T024, T028–T030, T033–T039. |

## Notes

- Este documento no ejecuta tareas, no inicializa Git, no hace push ni despliega.
- Tareas de SDK, IAM, SAM y Amplify se limitan a los servicios de 001.
- Los valores y restricciones se consultan en los enlaces canónicos del modelo,
  contratos y perfil; no se mantienen otras reglas copiadas en las tareas.
- La conformidad de requisitos no equivale a resultados de pruebas; el registro
  de evidencia conserva lo observado y los bloqueos concretos.

## Resumen de generación

| Fase | Tareas |
|---|---:|
| 1. Setup (Shared Infrastructure) | 5 |
| 2. Foundational (Blocking Prerequisites) | 12 |
| 3. User Story 1 - Completar, revisar y descargar (Priority: P1) — MVP | 23 |
| 4. User Story 2 - Interrumpir y recuperar el avance (Priority: P2) | 11 |
| 5. Polish & Cross-Cutting Concerns | 9 |
| 6. Convergence | 7 |
| 7. Convergence | 4 |
| **Total** | **71** |

Formato revisado: checkbox pendiente, IDs secuenciales, etiquetas de historia solo donde corresponden, archivos exactos, dependencias y citas canónicas.

## Phase 6: Convergence

Evaluación de 001 frente a spec, plan, tareas y constitución. Resultado: tasks_appended. Se revisaron 31 requisitos/criterios/escenarios de aceptación (13 FR, 5 SC y 13 escenarios), 13 casos límite, las 60 tareas existentes, 16 decisiones técnicas agrupadas y los 7 principios constitucionales. Los hallazgos F1–F7 se basan en el código actual, el manifiesto verificado y la evidencia disponible; F1/F5 incluyen reproducciones en memoria. La severidad CRITICAL de F1/F2 responde a obligaciones MUST constitucionales. No se modifican las tareas anteriores ni se implementan correcciones en esta fase de evaluación.

- [X] T061 [F1] **CRITICAL** Aplicar los errores de campo 422 del backend a la pregunta correspondiente: mostrar errors[].message, asociarlo al control mediante aria-describedby/aria-invalid y anunciarlo una sola vez, conservando borrador y último snapshot confirmado. La rama de fallo actual solo enfoca #operation-error y no actualiza validationMessage. Añadir una regresión con entrada localmente válida y respuesta 422 con fieldId/message; comprobar mensaje, foco, asociación accesible y posibilidad de corregir/reintentar. Archivos: `frontend/src/app/features/form/question-page.ts`, `frontend/src/app/features/form/question-page.html`, `frontend/src/app/core/session/session-facade.ts` y pruebas pertinentes. per Constitución I; FR-004; FR-010; FR-011; T033; T036 (partial).

- [X] T062 [F2] **CRITICAL** Retirar de `backend/common/pom.xml` la dependencia directa `jakarta.validation:jakarta.validation-api`: el módulo no utiliza restricciones ni su API, y el catálogo la contempla solo si los DTO comunes incluyen restricciones. Conservar Bean Validation en `backend/api`, donde sí se usa, y comprobar compilación y alineación de dependencias sin añadir anotaciones o funcionalidad ajenas a 001 para justificar la dependencia. Evidencia: declaración en common/pom.xml y ausencia de referencias en common/src. per Constitución VI; plan: responsabilidades de common/api y dependencias gobernadas; T003; T006 (unrequested).

- [X] T063 [F3] **HIGH** Revalidar con el FormValidator canónico las respuestas confirmadas de una nueva intención de exportación, incluidos obligatoriedad, tipos, catálogo, repertorio y correspondencia del valor/etiqueta, antes de reservar generación, reutilizar un PDF o renderizar. Mantener el orden autorización → replay → validación de negocio/CAS; no cambiar silenciosamente respuestas confirmadas. La implementación actual decide canExport contando confirmaciones. Añadir pruebas que rechacen con 422 un snapshot persistido inválido o inconsistente sin publicar PDF ni consumir generación, y que conserven los casos válidos, apoyo omitido, replay y cuotas. Archivos: `backend/api/src/main/java/com/pasoclaro/api/application/ExportService.java`, `backend/api/src/main/java/com/pasoclaro/api/application/ProgressCalculator.java` y pruebas de exportación/contrato. per FR-004; FR-007; FR-008; plan: validación autoritativa al guardar y exportar; T024; T029 (partial).

- [X] T064 [F4] **HIGH** Incorporar la identificación legible `taller-demo / v1`, derivada de la definición del formulario, dentro del PDF en blanco y del rellenado; no confundir templateVersion con la revisión de respuestas ni depender solo del nombre de descarga. El generador actual escribe título/aviso y PdfService añade PasoClaroRevision, pero no identifica la versión del formulario dentro del documento. Resolver la actualización/publicación respetando los recursos inmutables ya publicados y la compatibilidad de sesiones; no sobrescribir silenciosamente v1 en S3. Cerrar el manifiesto y los recursos empaquetados afectados y añadir comprobaciones de identidad, seis campos, página única, valores máximos y legibilidad. Archivos: `scripts/GenerateDemoPdf.java`, `templates/taller-demo/v1/form.pdf`, manifiesto y recursos versionados pertinentes, `backend/api/src/main/java/com/pasoclaro/api/pdf/PdfService.java`, `backend/api/src/test/java/com/pasoclaro/api/pdf/PdfServiceTest.java`. per FR-013; FR-007; plan: identidad/versionado de plantilla y PDF; T023; T025; T028 (partial).

- [X] T065 [F5] **HIGH** Conectar los errores terminales confirmados de descarga con SessionRecovery: al recibir sesión vencida/revocada, autorización inválida o SESSION_NOT_FOUND, limpiar únicamente el acceso afectado y el snapshot, mostrar avance no disponible y permitir comenzar otro ejemplo por acción explícita. ResultPage.download actualmente solo muestra problem.detail; una reproducción con Problem Blob 410 conserva credencial y respuestas. No borrar una sesión vigente ante red/429/503, EXPORT_NOT_FOUND o EXPORT_OUTDATED. Añadir pruebas de descarga terminal y recuperable que verifiquen estado, navegación y ausencia de recreación automática. Archivos: `frontend/src/app/features/result/result-page.ts`, `frontend/src/app/core/session/session-recovery.ts`, `frontend/src/app/core/api/problem.ts` y pruebas pertinentes. per FR-009; FR-011; US2/AC3; SC-004; plan: estados terminales del cliente; T035; T044; T046 (partial).

- [X] T066 [F6] **MEDIUM** Incluir los recursos revisados de la plantilla y su manifiesto en el artefacto de release, o extraerlos del paquete CI verificado, y hacer que la publicación S3 use ese origen vinculado al tag/SHA. Actualmente publish-release recibe ZIP/plantilla SAM del artefacto, pero publish-demo-assets lee templates/taller-demo/v1 del árbol de trabajo actual. Verificar checksums y probar que desplegar un artefacto etiquetado desde un árbol con recursos distintos no mezcla versiones; conservar inmutabilidad, exclusión de secretos e inicialización sin resetear contadores. Archivos: `.github/workflows/verify.yml`, `scripts/publish-release.ps1`, `scripts/publish-demo-assets.ps1`, `scripts/verify-template-resources.ps1` y documentación de publicación. per plan: publicación reproducible de la revisión etiquetada; T025; T054; T058 (partial).

- [X] T067 [F7] **MEDIUM** Completar la comprobación de rendimiento prevista con al menos 20 muestras calientes por ruta GET de sesión, PATCH de respuesta y POST de exportación; distinguir generación de PDF de reutilización/replay y separar arranques fríos. El smoke actual registra solo 10 GET y el registro publicado carece de muestras PATCH/export. Calcular y contrastar los p95 con las metas GET/PATCH ≤2 s y exportación ≤10 s, registrar entorno/resultado observado y tratar cualquier incumplimiento con evidencia. Usar datos ficticios, repartir las generaciones entre sesiones según el límite de 10, respetar 5 RPS y las cuotas sin reiniciar CONTROL#DEMO. Archivos: `scripts/smoke-public.cjs` o comprobador de rendimiento equivalente, `docs/verificacion/001-publicacion.md`, `docs/verificacion/resultados.md`. per plan: Performance Goals; T059 (partial).

## Phase 7: Convergence

Resultado: tasks_appended. Evaluación del código actual frente a 31 requisitos/criterios/escenarios (13 FR, 5 SC y 13 escenarios), 13 casos límite, las 67 tareas existentes, 16 decisiones técnicas agrupadas y los 7 principios constitucionales. Cuatro hallazgos partial: CRITICAL 1, HIGH 1 y LOW 2. F8 se reprodujo en memoria con las clases Angular actuales y HTTP simulado, conservando clave/cuerpo del reintento; F9 se comprobó con el validador real y las métricas del TTF fijado frente a las áreas del PDF. Se verificaron sin extracción el artefacto publicado y las 20 muestras por operación; no se repitieron despliegues ni pruebas manuales. Se añaden únicamente estas tareas, sin reescribir las anteriores ni implementar correcciones.

- [X] T068 [F8] **CRITICAL** Aplicar el tratamiento accesible de errores también al resultado fallido de Reintentar confirmación. OperationStatus.retry solo emite confirmed en éxito; con un primer fallo de red y un reintento 422 del campo, QuestionPage conserva validationMessage vacío, control.errors null y no solicita foco, aunque el resumen contiene el error. Compartir o propagar el resultado para asociar errors[].message al control mediante aria-describedby/aria-invalid y anunciarlo una sola vez; enfocar el resumen si no hay campo correspondiente. Conservar borrador, snapshot y la misma clave/cuerpo mientras la intención sea incierta. Añadir regresiones de red/503 seguido de 422, corrección y nuevo guardado, para texto y selección; comprobar foco y ausencia de anuncios duplicados o navegación indebida. Archivos: `frontend/src/app/shared/operation-status.ts`, `frontend/src/app/features/form/question-page.ts`, `frontend/src/app/features/form/question-page.html`, `frontend/src/app/core/session/session-facade.ts` y pruebas pertinentes. per Constitución I; FR-004; FR-010; FR-011; US1/AC2; US2/AC2; T033; T036; T047; T061 (partial).

- [X] T069 [F9] **HIGH** Dimensionar las áreas y líneas del PDF para los valores máximos de todo el repertorio latino admitido, conservando una página, seis campos y tamaño mínimo 12 pt. El validador acepta U+01C4 o U+A74E repetidos 80 veces en nombre y 140 en domicilio; con la fuente fijada requieren 3/5 líneas (42/70 pt), pero las áreas actuales dejan 40/58 pt y PdfService rechaza la exportación como EXPORT_UNAVAILABLE. Las pruebas existentes con Á, Ü y W no cubren esos glifos más anchos. Ajustar generador/plantilla y añadir regresiones PDFBox con los caracteres admitidos de mayor anchura, comparación íntegra de valores y revisión visual de legibilidad. No reducir los límites del formulario, truncar valores ni estrechar el repertorio para ocultar el fallo. Cerrar el manifiesto y empaquetados y publicar un nuevo conjunto inmutable, conservando la identificación taller-demo / v1, los recursos ya publicados y la compatibilidad de respuestas/sesiones. Archivos: `scripts/GenerateDemoPdf.java`, `templates/taller-demo/v1/form.pdf`, `templates/taller-demo/v1/schema.json`, `backend/api/src/main/java/com/pasoclaro/api/pdf/PdfService.java`, `backend/api/src/test/java/com/pasoclaro/api/pdf/PdfServiceTest.java` y evidencia de publicación pertinente. per FR-007; FR-008; SC-001; SC-005; US1/AC9; plan: representación PDF; T020; T023; T028; T064 (partial).

- [X] T070 [F10] **LOW** Completar la sustitución de IDs prevista en T006 mediante un punto de generación configurable para los identificadores creados por los servicios, al menos sessionId y propietario de lease. Clock ya es inyectable, pero SessionService y ExportService llaman directamente a UUID.randomUUID y no permiten suministrar esos IDs a las pruebas. Mantener UUID aleatorios por defecto, no añadir dependencias y conservar la identidad determinista de exportación, los tokens de acceso y la semántica de reintentos. Comprobar creación y reserva/reanudación con un generador controlado, sin cambiar las reglas públicas del formulario. Archivos: `backend/api/src/main/java/com/pasoclaro/api/application/SessionService.java`, `backend/api/src/main/java/com/pasoclaro/api/application/ExportService.java`, configuración y pruebas pertinentes. per T006; plan: modelos/servicios sustituibles y pruebas de concurrencia (partial).

- [X] T071 [F11] **LOW** Actualizar el índice de especificaciones para que el estado de 001 remita al tasks.md y a la evidencia vigentes, evitando mantener el conteo fijo de 60 tareas que quedó desactualizado tras la convergencia. Distinguir trabajo comprobado de tareas correctivas pendientes y conservar los registros históricos como tales; no presentar como ejecutadas las verificaciones futuras. Archivos: `specs/README.md` y referencias documentales de cierre pertinentes. per T060; plan: trazabilidad y registro de evidencia (partial).
