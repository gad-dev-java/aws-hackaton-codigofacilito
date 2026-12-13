# Implementation Plan: Formulario guiado y exportación

**Feature**: `001-formulario-guiado` | **Date**: 2026-12-12 | **Spec**: [spec.md](spec.md)

**Branch**: identificador lógico `001-formulario-guiado` devuelto por setup-plan.
Git inicializado durante T002. Rama Gitflow: `feature/001-formulario-guiado`,
creada desde `develop`. El remoto `origin` apunta a
`https://github.com/gad-dev-java/aws-hackaton-codigofacilito.git`.

**Input**: `specs/001-formulario-guiado/spec.md`.
**Estado**: fases 0 y 1 completadas documentalmente; implementación y pruebas de ejecución pendientes.

## Summary

Entregar el recorrido escrito de `taller-demo / v1`: seis preguntas, validación,
guardado confirmado, revisión, edición, recuperación durante 24 horas y PDF privado
de una página. Angular consume seis operaciones HTTP de Spring Boot. DynamoDB
conserva respuestas y revisiones; S3 conserva los recursos versionados y el PDF.
Las explicaciones son las preparadas en la spec. Captura, IA y voz pertenecen a 002
y 003 y no condicionan la entrega de esta historia.

La investigación está en [research.md](research.md); las entidades y transiciones,
en [data-model.md](data-model.md); los interfaces, en [contracts](contracts/README.md);
la ejecución futura y sus comprobaciones, en [quickstart.md](quickstart.md).

## Technical Context

| Área | Decisión |
|---|---|
| Language/Version | Java 21, Spring Boot 4.0.10, Maven Wrapper 3.9.16; Angular 21.2.27, TypeScript 5.9.3, Node 24.14.0, npm 11.21.1. |
| Primary Dependencies: API | Starters webmvc, validation, security y actuator; Lombok 1.18.48 provided + processor; springdoc 3.0.3; PDFBox 3.0.8; adaptador Spring Boot 4 para Lambda 3.0.4. |
| Alineación | BOM AWS SDK 2.60.4; Function 5.0.6 para el módulo transitivo del adaptador; Jackson 3.2.4 y Jackson 2.22.4, incluida su familia de anotaciones. |
| Clientes AWS de 001 | s3, dynamodb, dynamodb-enhanced y url-connection-client. Transporte síncrono explícito URLConnection; excluir apache5-client/netty-nio-client si llegan transitivamente. |
| Frontend | Standalone, zoneless, Reactive Forms tipados, signals/computed para estado y RxJS 7.8.2 para solicitudes; CDK 21.2.14 para foco/anuncios; tslib 2.9.1. Sin gestor adicional de estado. |
| Storage | Tabla DynamoDB bajo demanda PK/SK sin GSI; S3 privado con versionado. Desarrollo: DynamoDB Local persistente y adaptador de archivos privados en disco. |
| Testing | JUnit Jupiter, Mockito y AssertJ gestionados por Boot; starters test, webmvc-test y security-test; Vitest 4.1.12, jsdom 27.4.0, Playwright 1.66.0; NVDA manual. |
| Target Platform | API Gateway HTTP API payload 2.0 → Lambda java21 x86_64; Angular SPA en Amplify Hosting. Región us-east-2 por restricción de la cuenta comprobada al autenticar. Chrome/Edge Windows y Chrome Android según la matriz compartida. |
| Project Type | Aplicación web: dos módulos Maven (common y api) y una SPA. |
| Performance Goals | Metas de demo: GET/PATCH calientes p95 ≤2 s y exportación p95 ≤10 s. Medir ≥20 muestras por ruta; separar arranques fríos. No son resultados observados. |
| Constraints | 24 h fijas desde creación; JSON ≤16 KiB; PDF ≤2 MiB; API 1024 MiB/25 s/concurrencia reservada 5; 50 escrituras y 10 generaciones por sesión. Datos ficticios y recursos privados. |
| Scale/Scope | Seis campos, cinco obligatorios, una plantilla v1 y un PDF de una página; capacidad futura hasta ocho campos. Demo acumulada de hasta 100 sesiones, 5 RPS y ráfaga 10. |

El [catálogo](../../DEPENDENCIAS.md) controla los detalles de versiones. En 001 no
se declaran clientes Textract, Bedrock, Polly, firma Transcribe ni codec de voz.
El BOM Function no implica crear el worker o declarar su adaptador AWS.

## Constitution Check

Constitución vigente [1.2.0](../../.specify/memory/constitution.md).
La comprobación inicial y posterior al diseño se hicieron con 1.1.0; al generar
las tareas se incorporó el acuerdo Gitflow de 1.2.0 sin cambiar el alcance funcional.
«Pasa» acredita coherencia del diseño, no pruebas de la aplicación.

| Gate | Antes de fase 0 | Después de fase 1: evidencia de diseño |
|---|---|---|
| I. Accesibilidad y control | Pasa | Contrato UI: teclado, foco, errores asociados, texto ampliable y retorno desde edición; prueba NVDA en quickstart. |
| II. Trazabilidad | Pasa | Matriz FR/SC al final del plan y contratos vinculados a la spec. |
| III. Datos y acceso | Pasa | Datos ficticios, token opaco por sesión, hash en servidor, 24 h, autorización de descarga y revocación. |
| IV. Fuentes y reglas | Pasa | Plantilla inmutable v1, instrucciones preparadas con referencia original, validación backend y correspondencia exacta con PDF. IA fuera de 001. |
| V. Recorridos verificables | Pasa | P1 completa hasta PDF; P2 recuperación; concurrencia real con DynamoDB Local y validación visual/estructural de PDF. |
| VI. Stack y dependencias | Pasa | Stack acordado, BOM, wrappers/lockfile previstos y excepción Jackson documentada con una comprobación inicial obligatoria. |
| VII. Gitflow | Añadido después del plan inicial | Pasa en la revisión de tareas: arranque main/develop/feature, PR, releases y etiquetas; contexto Spec Kit separado del nombre de rama. |
| Entrega AWS | Pasa | URL Angular pública y API Lambda con DynamoDB/S3. Recursos de OCR/IA/voz se incorporan con sus funcionalidades. |

No quedan decisiones abiertas ni excepciones a los principios. Falta ejecutar el
build y las pruebas de compatibilidad; sus resultados no se presuponen.

## Project Structure

### Documentation (this feature)

```text
specs/001-formulario-guiado/
├── spec.md
├── checklists/requirements.md
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── tasks.md                         tareas generadas; ejecución pendiente
└── contracts/
    ├── README.md
    ├── openapi.yaml
    ├── ui-flow.md
    ├── text-rules.json
    └── validation-cases.json
```

`tasks.md` fue generado después de las fases 0/1 mediante `speckit-tasks`.
No se han ejecutado sus tareas.

### Source Code (repository root)

Estructura objetivo; las carpetas de aplicación siguientes todavía deben crearse:

```text
backend/
├── pom.xml                          parent com.pasoclaro:pasoclaro-backend
├── mvnw / mvnw.cmd / .mvn/          Maven 3.9.16
├── common/
│   └── src/{main,test}/java/com/pasoclaro/common/
│       ├── form/                    definición y validaciones puras
│       └── session/                 respuestas, revisión, progreso
└── api/
    ├── pom.xml
    ├── src/main/java/com/pasoclaro/api/
    │   ├── web/                     controladores, records HTTP, Problem
    │   ├── application/             sesiones, respuestas, exportación
    │   ├── security/                autorización opaca y vigencia
    │   ├── persistence/             adaptador DynamoDB y transacciones
    │   ├── storage/                 S3 y archivos locales privados
    │   ├── pdf/                     plantilla, fuentes y apariencias
    │   └── config/                  perfiles local/lambda y handler
    ├── src/main/resources/          configuración, sin secretos
    ├── src/test/                    comportamiento y adaptador HTTP v2
    └── src/assembly/bin.xml         ZIP Lambda
frontend/
├── package.json / package-lock.json
├── src/app/
│   ├── core/{api,session,accessibility}/
│   ├── shared/                      controles y mensajes reutilizados
│   └── features/{home,prepare,resume,form,review,result,unavailable}/
└── e2e/                             recorridos escritos y descarga
templates/taller-demo/v1/
├── form.pdf                         AcroForm de una página y seis campos
├── schema.json                      reglas, catálogos, mapa PDF e instrucciones
├── guide.json                       explicaciones preparadas
├── text-rules.json                  repertorio acordado en contracts/
└── fonts/{NotoSans-Regular.ttf,OFL.txt}
infra/
├── demo-config.yaml                 perfil compartido existente
├── template.yaml                    recursos SAM de 001
└── local/compose.yaml               DynamoDB Local con volumen persistente
scripts/local-init.ps1               inicialización exclusivamente local
scripts/finalize-template-manifest.mjs cierre de hashes; --check valida sin escribir
amplify.yml                          npm ci/build y salida SPA
.local/                              datos locales privados, ignorados por Git
```

**Structure Decision**: common contiene reglas sin dependencia de Spring o AWS;
api implementa transporte, persistencia y PDF. No se crea un módulo worker vacío
en 001. Los archivos versionados de la plantilla son la fuente común para Java y
los validadores Angular; el build los copia sin filtrar PDF/TTF. Las respuestas del
API no exponen claves S3, hashes de acceso ni detalles internos del PDF.

T022 y T023 producen la definición y los recursos en paralelo. T025 cierra después
el manifiesto de hashes conforme al modelo, antes de empaquetar o publicar la
plantilla. Los builds comprueban el manifiesto; la aplicación verifica los hashes
fijados sin regenerarlos durante la ejecución.

## Diseño técnico y secuencia de entrega

1. **Comprobar la integración mínima**: parent y BOM efectivos, Java 21, Lombok,
   Spring MVC local y evento HTTP API v2 en el handler. Paquete Lambda con clases
   en raíz y dependencias en lib; perfil local con JAR ejecutable separado.
   Configurar application/pdf como binario en el adaptador y comparar sus bytes
   tras decodificar la respuesta Base64.
2. **Historia P1**: crear ejemplo, guía preparada, autorización, guardar una respuesta
   con revisión/idempotencia, seis preguntas, revisión/edición y PDF legible.
   Una mutación en vuelo; avanzar solo tras confirmación HTTP.
3. **Historia P2**: recuperar desde credencial del mismo navegador, reiniciar el
   backend local sin pérdida, tratar expiración, revocación, fallos y conflictos.
4. **Publicación y evidencia**: SAM de 001, SPA en Amplify, CORS de origen exacto,
   descarga privada real, recorrido de teclado/NVDA y medición de metas.

El perfil local usa la misma API y las mismas transacciones DynamoDB. Solo cambia
el almacén de objetos. Docker fija la imagen por digest; la API local escucha en
localhost:8080 y la SPA en localhost:4200. No se presentan los adaptadores locales
como evidencia de IAM, S3 versionado, API Gateway o Amplify.

La API Lambda usa el handler HTTP v2 del adaptador 3.0.4. El Maven profile `local`
repackagea con classifier `local`; `lambda` genera ZIP mediante assembly/dependency.
SAM referencia ese ZIP preconstruido en CodeUri y usa Metadata SkipBuild para
evitar reconstruirlo como un JAR Boot anidado. El build Maven precede a SAM.

La convergencia T064/T066 fija la publicación de plantillas desde ese mismo artefacto:
los seis recursos Java/Angular deben coincidir y se extraen del ZIP verificado.
S3 usa `templates/taller-demo/v1/bundles/<sha256-schema>/`, sin reemplazar los objetos
anteriores. La huella interna de PDF identifica exportaciones vigentes; las anteriores
se regeneran conservando respuestas y revisión. Los reintentos pendientes incluyen
esa huella en el identificador determinista y mantienen la reserva de cuota original.

En AWS solo se habilitan las seis operaciones 001; se rechaza inputMode=UPLOAD.
Actuator expone únicamente salud sin detalles y Swagger se habilita en local.
El rol de Lambda recibe permisos mínimos de tabla y prefijos S3; no usa VPC,
SnapStart ni concurrencia provisionada. Los logs duran siete días sin cuerpos,
tokens, respuestas ni IP de origen. El presupuesto USD 10 y sus avisos son alertas,
no un corte automático del gasto.

## Trazabilidad y verificación prevista

| Requisitos | Decisión / comprobación |
|---|---|
| FR-001, FR-002, FR-013 | Identidad v1, seis campos, instrucciones y guía preparada; comparar plantilla/API/PDF. |
| FR-003, FR-004 | Catálogos y repertorio latino compartidos; fixtures válidos/inválidos y límites por grafemas. |
| FR-005 | META persistente y credencial local; reabrir/reiniciar antes de 24 h (P2). |
| FR-006, FR-007, FR-008 | Revisión, edición, CAS al publicar exportación y comparación de seis valores/etiquetas del PDF (P1). |
| FR-009, FR-012 | Aislamiento de sesiones, expiración, revocación y revisión de logs/almacenamiento. |
| FR-010 | Contrato UI y recorrido teclado/NVDA, zoom y anchos acordados. |
| FR-011 | Intención inmutable, replay, fallo de red y conflicto sin sobrescribir borradores. |
| SC-001, SC-005 | Flujo escrito sin cargas/micrófono, omisión, corrección y longitudes máximas, revisión = PDF. |
| SC-002, SC-004 | Recuperación y rechazo de accesos ajenos/vencidos/revocados, incluida descarga. |
| SC-003 | Recorrido completo accesible y registro de resultado observado. |

El [quickstart](quickstart.md) define comandos y resultados esperados.
El [registro compartido](../../docs/verificacion/resultados.md) conservará la evidencia
de ejecución; no se marcan pruebas de aplicación como aprobadas en esta planificación.

## Complexity Tracking

Sin violaciones constitucionales que justificar. No se incorpora SQL, caché de
sesiones en memoria, otra librería de estado ni infraestructura de IA/voz a 001.
