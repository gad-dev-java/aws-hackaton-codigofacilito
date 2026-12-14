# PasoClaro: arquitectura del MVP

Estado: definición técnica. Este documento no implica que la aplicación o los recursos AWS estén desplegados.

El [índice de decisiones](docs/decisiones-mvp.md) reúne las definiciones cerradas de
pantallas, contrato, datos, AWS, OCR/IA, límites y verificación. El perfil objetivo
es [infra/demo-config.yaml](infra/demo-config.yaml); se validará contra la cuenta
antes de generar y desplegar los recursos.

## 1. Resultado que construiremos

Una aplicación web pública que ayuda a completar un formulario de prueba de inscripción a un taller municipal. Recibe una fotografía o PDF del formato admitido, explica sus campos, permite respuestas por texto o voz, guarda el avance y genera un PDF rellenado.

Alcance acordado:

- Un formulario conocido y versionado, de una página y un máximo de ocho campos.
- Entradas JPG, JPEG, PNG y PDF de una página, hasta 5 MB como límite de la aplicación.
- Español; texto impreso legible y PDF sin contraseña.
- Datos ficticios y documentos públicos en blanco o de prueba.
- Sesión anónima recuperable desde el mismo navegador.
- Descarga de PDF y revisión de respuestas dentro de la web.

La plantilla define los campos, requisitos y posiciones del PDF. Admitir una extensión de archivo no significa admitir cualquier trámite.

El formulario de demostración se identifica como `taller-demo / v1`: inscripción de
prueba a talleres municipales de Villa Ejemplo. Su definición funcional de campos,
opciones, validaciones e instrucciones se conserva en la
[spec 001](specs/001-formulario-guiado/spec.md). Los archivos de plantilla deberán
representar esa definición.

La [visión del MVP](docs/vision-mvp.md) conserva el objetivo completo y la trazabilidad.
Los requisitos se desarrollan mediante las tres funcionalidades del [índice de specs](specs/README.md):
formulario guiado, captura y explicaciones, e interacción por voz.

## 2. Stack de desarrollo

| Capa | Decisión | Propósito |
|---|---|---|
| Frontend | Angular + TypeScript, con Angular CLI | Aplicación web responsive con componentes standalone, navegación por pasos y Reactive Forms. |
| Estilos | CSS responsive con controles HTML semánticos | Contraste, texto ampliable, foco visible y controles claros. |
| Backend | Java 21 + Spring Boot, construido con Maven | API REST organizada en controladores, servicios e integraciones; análisis de documentos separado. |
| Ejecución de la API | Lambda con AWS Serverless Java Container compatible con la versión elegida de Spring Boot | Mantener controladores REST convencionales detrás de API Gateway. |
| Ejecución del análisis | Lambda Java con Spring Cloud Function y su adaptador AWS | Procesar eventos de archivos de S3 en segundo plano. |
| Integración AWS | AWS SDK for Java 2.x | Invocar servicios desde el backend Java. |
| Validación | Angular Reactive Forms en la web; Jakarta Bean Validation y reglas de negocio en Spring Boot | Comprobar tipos, formatos, opciones y respuestas obligatorias. |
| PDF | Apache PDFBox en el backend Java | Rellenar una plantilla con campos conocidos. |
| Base de datos | DynamoDB en capacidad bajo demanda | Guardar sesiones y respuestas por identificador. |
| Archivos | S3 privado | Guardar documentos, plantillas, resultados y audios. |
| Infraestructura | AWS SAM | Definir de forma reproducible los recursos del backend. |
| Hosting | Amplify Hosting | Publicar el frontend desde GitHub. |

Angular utilizará TypeScript y el backend utilizará Java. Se documentará el contrato HTTP con OpenAPI y se mantendrán DTO Java y modelos TypeScript acordes a ese contrato. Ambas capas consumirán la misma definición JSON versionada del formulario; el backend será la autoridad para las validaciones.

La API se podrá ejecutar localmente como una aplicación Spring Boot convencional. Las versiones objetivo se definen en la siguiente matriz; la compatibilidad documental y la existencia de los paquetes se han revisado, y el empaquetado conjunto se comprobará al crear el primer proyecto ejecutable.

### 2.1. Versiones objetivo

Matriz revisada el 2026-12-11. Las versiones exactas de librerías se trasladarán al POM y al manifiesto y lockfile del frontend durante la implementación.

| Componente | Versión objetivo | Criterio |
|---|---|---|
| Java | 21 LTS | Compilación con release 21 y runtime Lambda `java21`; se permiten actualizaciones de parche del JDK 21. |
| Spring Boot | 4.0.10 | Rama 4.0.x para alinear la API con la familia utilizada por el adaptador de Lambda. |
| Angular | 21.2.27 | Paquetes de framework, incluido el compilador, alineados al mismo parche. |
| Angular CLI y herramientas de build | 21.2.33 | Misma rama 21.2 que el framework; los parches del CLI y del framework pueden diferir. |
| Node.js | 24.14.0, familia 24 LTS | Herramientas de construcción del frontend; versión local comprobada y admitida por Angular 21. |
| npm | 11.21.1 | Versión local comprobada; conservar `package-lock.json` y utilizar `npm ci` en las compilaciones reproducibles. |
| TypeScript | 5.9.3 | Dentro del rango >=5.9.0 y <6.0.0 exigido por Angular 21. |
| RxJS | 7.8.2 | Dentro del rango 7.x admitido por Angular 21. |
| Maven | 3.9.16 | Versión local comprobada; fijarla mediante Maven Wrapper al crear el backend. |
| AWS Serverless Java Container | 3.0.4, artefacto `aws-serverless-java-container-springboot4` | Adaptador específico para Spring Boot 4 y Spring Framework 7. |
| Spring Cloud Function | 5.0.6, incluido el adaptador AWS | Rama 5.0.x para el procesador de documentos; mantener sus módulos alineados. |
| AWS SDK for Java | BOM 2.60.4 | Alinear las versiones de clientes S3, DynamoDB, Textract, Bedrock, Polly y las integraciones necesarias. |
| Apache PDFBox | 3.0.8 | Versión publicada de la familia 3.0.x para generar y completar el PDF. |
| Lombok | 1.18.48, gestionada por Spring Boot | Procesador de anotaciones y dependencia de compilación con scope provided. |
| Springdoc OpenAPI | 3.0.3 | Documentación del contrato HTTP y Swagger UI, familia compatible con Boot 4.0.x. |
| Jackson 3 para el empaquetado Lambda | BOM 3.2.4 | Alinear la familia usada por el adaptador 3.0.4; comprobarla durante el primer build. |
| Jackson 2 y anotaciones | BOM 2.22.4 | Alineación complementaria requerida por Jackson 3.2, como en el arquetipo del adaptador; comprobar el árbol efectivo. |

Spring Boot gestionará las versiones de Spring Framework y Bean Validation mediante su BOM. Para Lambda se eligen las excepciones Jackson 3.2.4 y Jackson 2.22.4 del arquetipo oficial del adaptador 3.0.4; esta última alinea también jackson-annotations, requerida por Jackson 3.2. Ambas se fijan mediante propiedades del parent y se comprueban en el árbol efectivo. Los módulos de Spring Cloud Function se alinean con su BOM 5.0.6. Usar Boot 4.0.10 y los parches seleccionados requiere comprobar arranque, rutas HTTP y, al incorporar 002, eventos del procesador. No se afirma todavía una validación de ejecución de la aplicación.

Entorno local observado: Temurin 21.0.9, Node.js 24.14.0, npm 11.21.1 y Maven 3.9.16. Este inventario describe el equipo y no obliga a conservar un parche antiguo del JDK.

Las versiones son decisiones del diseño técnico. Las especificaciones funcionales conservarán comportamientos y criterios de aceptación; los planes técnicos referenciarán esta matriz. Un cambio de versión actualizará también los manifiestos y lockfiles afectados y se comprobará con la compilación y el recorrido correspondiente.

El catálogo de dependencias, su alcance por módulo y las convenciones de Lombok se detallan en [DEPENDENCIAS.md](DEPENDENCIAS.md). La constitución conserva las familias del stack y la política de gestión; las versiones de parche permanecen en la documentación técnica y en los manifiestos.

## 3. Recursos AWS y responsabilidades

| Recurso | Qué se creará | Qué resuelve |
|---|---|---|
| Amplify Hosting | Una aplicación y un entorno de demo | Publica la web mediante HTTPS y una URL pública. |
| API Gateway | Una HTTP API | Expone las rutas usadas por el frontend. |
| Lambda | Dos funciones con invocaciones por eventos, bajo demanda | Una API Spring Boot para sesiones, voz y PDF; un procesador Java para análisis de documentos. |
| S3 | Un bucket privado con prefijos separados | Almacena entradas, configuración, guías, audios y exportaciones. |
| DynamoDB | Una tabla `pasoclaro-sessions` | Guarda el avance y las respuestas confirmadas. |
| Textract | Invocaciones de análisis de documentos | Extrae texto y campos de la página recibida. |
| Bedrock | Converse con amazon.nova-lite-v1:0 en us-east-2 | Simplifica instrucciones con referencias y salida JSON validada. |
| Polly | Lupe, neural, es-US | Permite escuchar las instrucciones y revisar respuestas por audio. |
| Transcribe | Sesiones de transcripción de voz en español | Convierte el dictado de cada campo en texto. |
| IAM | Un rol de ejecución por función y permisos para eventos | Autoriza solamente las operaciones necesarias. |
| CloudWatch | Registros y métricas del backend | Permite observar errores, latencia y uso técnico sin registrar respuestas completas. |

Textract, Bedrock, Polly y Transcribe se consumirán mediante sus APIs; no requieren desplegar servidores propios.

La [configuración AWS](docs/configuracion-aws.md) fija región us-east-2 para 001, parámetros
Lambda y servicios. El acceso efectivo está pendiente de renovar la sesión de CLI.
Los [límites de demo](docs/operacion-demo.md) concretan tiempos, reintentos, consumo
y un presupuesto objetivo de USD 10; las alertas no constituyen un tope de facturación.

La HTTP API invocará la API Spring Boot mediante un adaptador compatible con eventos HTTP API. Su alcance de funciones y costo es menor que el de una REST API con administración avanzada. Validaremos los datos en Spring Boot.

## 4. Módulos del backend y dos funciones Lambda

La función `pasoclaro-api` agrupará los controladores de sesiones, voz y exportación. La función `pasoclaro-document-processor` atenderá los eventos de S3. Se conservará la separación del código por responsabilidades y un rol IAM para cada función desplegada.

### Módulo de sesiones: SessionController y SessionService

- Crear una sesión y emitir un token aleatorio de acceso.
- Verificar el token y la vigencia en cada operación de sesión.
- Emitir una autorización temporal de subida a S3 para una clave específica.
- Consultar estado, guía disponible y avance.
- Validar y guardar respuestas confirmadas.
- Permitir reanudar o borrar la sesión.
- Cambiar a la guía de ejemplo conservando respuestas y descartando resultados tardíos del documento anterior.
- Reintentar el análisis mediante una copia privada del original a una clave nueva de `uploads/`.

### Procesador de documentos: DocumentProcessor y servicios de análisis

- Se activa por `ObjectCreated:*` en el prefijo `uploads/` de S3, incluidas subidas y copias de reintento.
- Comprueba la sesión, clave esperada, contenido, tamaño y número de páginas.
- Ejecuta Textract y contrasta los campos detectados con el formato admitido.
- Marca detecciones insuficientes o inconsistentes para una nueva captura o revisión.
- Obtiene o genera con Bedrock las explicaciones de la versión de plantilla.
- Guarda los resultados extensos en S3 y actualiza el estado en DynamoDB.
- Evita duplicar el trabajo cuando se repite un evento para el mismo objeto y análisis.
- Solo actualiza una sesión vigente cuando su `documentId` sigue siendo el activo; un evento tardío no reemplaza una guía nueva.

El disparador solamente observa `uploads/`; escribir en `guides/`, `audio/` o `exports/` no vuelve a activar el análisis.

### Módulo de voz: VoiceController y VoiceService

- Verifica la sesión antes de autorizar el dictado.
- Genera una URL firmada de duración limitada para una conexión WebSocket con Transcribe.
- Recibe solicitudes de lectura acotadas a instrucciones o respuestas del formulario.
- Invoca Polly y reutiliza los audios de instrucciones genéricas cuando corresponda.
- Mantiene el audio de respuestas separado por sesión.
- Sirve el audio mediante una ruta GET autorizada por sesión, leyendo S3 en privado.

El navegador envía el audio a Transcribe mediante la conexión autorizada. Lambda no mantiene abierta ni retransmite toda la conversación. Se implementará captura y codificación de audio compatibles con el servicio, incluyendo una frecuencia de muestreo que corresponda al audio enviado.

### Módulo de exportación: ExportController y PdfService

- Comprueba la vigencia de la sesión y las respuestas obligatorias confirmadas.
- Carga la plantilla PDF y el mapa de campos de la versión utilizada.
- Rellena los campos con Apache PDFBox.
- Guarda la exportación asociada a la revisión de respuestas.
- Devuelve metadatos y una ruta de descarga que verifica la sesión y revisión antes de servir el PDF.

Si se modifica una respuesta, se incrementa la revisión y se genera una exportación correspondiente a los nuevos datos.

El contrato de API concreta las descargas de PDF y audio a través de la API, sin
redirecciones a enlaces S3 firmados. Angular solicita los binarios con Bearer y
crea objetos Blob locales. Se puede bloquear una nueva descarga al revocar o vencer
la sesión; no se pueden retirar bytes ya recibidos en el dispositivo.

## 5. Qué construiremos en el frontend

El [diseño de pantallas e interacción](docs/diseno-pantallas.md) concreta la estructura,
el sistema visual, las acciones, los estados de error y la accesibilidad de cada entrega.

La aplicación Angular utilizará componentes standalone, Router para las pantallas, Reactive Forms para los campos y HttpClient para comunicarse con la API. La captura de micrófono y la reproducción se encapsularán en servicios Angular, separados de los componentes del formulario.

| Pantalla | Funciones |
|---|---|
| Inicio | Explicar el objetivo, abrir un ejemplo, subir un archivo y retomar una sesión guardada. |
| Preparación | Informar sobre el formato admitido y las instrucciones necesarias. |
| Procesamiento | Mostrar estados reales de carga, análisis y preparación de la guía. |
| Asistente | Presentar un campo, explicación, instrucción original, ejemplo y opciones de respuesta. |
| Confirmación de dictado | Mostrar la transcripción y permitir escuchar, editar, repetir o confirmar. |
| Revisión | Listar respuestas y pendientes, y permitir volver a editar. |
| Resultado | Descargar el PDF y mantener un resumen consultable dentro de la web. |

Comportamientos transversales:

- Controles HTML con etiquetas, foco visible, navegación por teclado y errores asociados al campo.
- Progreso anunciado y tamaño de texto configurable.
- Lectura activada por el usuario, con controles de detener y repetir.
- Alternativa escrita en todos los pasos que admiten voz.
- Al empezar a dictar, detener la lectura para evitar capturar el audio de la propia aplicación.
- Guardar y anunciar qué respuestas quedaron confirmadas.
- Al fallar una solicitud, conservar el borrador local y permitir reintentar sin anunciarlo como guardado.

## 6. Flujo de datos

```mermaid
flowchart TD
    U[Persona en web de Amplify] --> A[API Gateway]
    A --> S[Lambda: API Spring Boot]
    S --> D[DynamoDB: sesiones y respuestas]
    S --> P[Autorizacion temporal de subida]
    P --> U
    U -->|Subida directa| B[S3: uploads]
    B -->|Evento de objeto creado| W[Lambda: procesador Java]
    W --> T[Textract]
    W --> M[Bedrock]
    W --> D
    W --> R[S3: OCR y guias]
    S --> O[Polly]
    S --> C[S3: audios]
    S -->|Autoriza conexion| U
    U <-->|Dictado por turnos| TR[Transcribe]
    S --> E[S3: plantilla y PDF final]
```

Secuencia completa:

1. El navegador solicita crear una sesión para la plantilla seleccionada.
2. La API crea el registro y devuelve el identificador y token de sesión.
3. La API emite una autorización temporal de subida para un archivo concreto.
4. El navegador sube el archivo directamente a S3.
5. S3 activa `pasoclaro-document-processor` en segundo plano; Angular consulta el estado de la sesión a la API Spring Boot.
6. Textract extrae contenido; el backend lo contrasta con la plantilla y reglas revisadas.
7. Bedrock prepara o se recupera una guía de explicaciones con referencias al texto fuente.
8. La web muestra la guía cuando la sesión está lista.
9. Para escuchar, la web solicita a `VoiceController` el audio correspondiente.
10. Para dictar, solicita autorización; Transcribe devuelve texto provisional y final al navegador.
11. El usuario confirma o corrige la respuesta. El backend valida y guarda únicamente la respuesta confirmada.
12. El usuario revisa el resumen y solicita la exportación.
13. `ExportController` solicita a `PdfService` completar la plantilla con PDFBox y guardar el PDF por revisión.
14. Angular descarga el PDF desde la ruta autorizada de la API; el backend comprueba sesión y revisión y lee S3 en privado.

## 7. Base de datos

La consulta principal será obtener o actualizar una sesión por su identificador. DynamoDB encaja con ese patrón de acceso por clave y con respuestas pequeñas de un formulario. En el MVP no se necesitan consultas relacionales entre entidades.

Tabla: `pasoclaro-sessions`.

El [modelo físico y estados](docs/modelo-datos-estados.md) define PK/SK, lecturas
consistentes y transacciones. META conserva juntas las seis respuestas y el estado
visible; DOC, IDEMP y AUDIO guardan datos dependientes. Caché genérica y contadores
comparten la misma tabla sin índices secundarios.

| Atributo conceptual | Propósito |
|---|---|
| `sessionId` | Identificador de la sesión y clave de acceso al registro. |
| `tokenHash` | Huella del token que autoriza el acceso; no se guarda el token original. |
| `templateId`, `templateVersion` | Formulario y reglas utilizados. |
| `status` | Estado de creación, procesamiento, avance, finalización o error. |
| `documentKey` | Referencia al archivo de entrada en S3. |
| `documentId` | Identificador del documento activo; protege contra análisis y reintentos tardíos. |
| `analysisKey`, `guideKey` | Referencias a resultados y explicaciones en S3. |
| `currentStep` | Paso que se puede retomar. |
| `answers` | Valores por identificador de campo y marca de confirmación. |
| `revision` | Versión del conjunto de respuestas guardadas. |
| `exportKey`, `exportRevision` | PDF generado y revisión que contiene. |
| `createdAt`, `updatedAt` | Fechas de control. |
| `expiresAt` | Vencimiento lógico de la sesión y atributo de TTL. |

La sesión estará vigente por 24 horas desde su creación, sin renovación por actividad. El backend rechazará las sesiones vencidas aunque el registro siga físicamente presente. TTL elimina registros de forma asíncrona; no representa un borrado inmediato al cumplirse la hora.

El navegador conserva el identificador y token para retomar desde el mismo dispositivo. El token no se incluirá en URLs públicas ni en registros de diagnóstico.

Los metadatos de audio, idempotencia y revocación siguen el modelo definido. El
atributo DynamoDB expiresAt contiene segundos Unix y es el TTL; la API lo transforma
a fecha UTC. Los borradores permanecen en el navegador.

Si más adelante se necesitan relaciones y consultas administrativas complejas entre personas, trámites e instituciones, se reevaluará una base SQL. El MVP mantiene una sola base de datos.

## 8. Archivos en S3

Un bucket privado, con separación lógica:

```text
templates/{templateId}/{version}/bundles/{schemaHash}/form.pdf
templates/{templateId}/{version}/bundles/{schemaHash}/schema.json
templates/{templateId}/{version}/bundles/{schemaHash}/guide.json
uploads/{sessionId}/{documentId}.{extension}
analyses/{sessionId}/{documentId}.json
guides/{templateId}/{version}/{promptVersion}/{contextHash}/es.json
audio/templates/{templateId}/{version}/{voiceId}/{audioHash}.mp3
audio/sessions/{sessionId}/{audioId}.mp3
exports/{sessionId}/{exportId}.pdf
```

- La plantilla y las instrucciones son datos de prueba revisados por el equipo.
- En 001, el conjunto incluye PDF, esquema, guía preparada, reglas de texto, fuente y licencia. Se extrae del artefacto CI verificado; schemaHash es el SHA-256 del esquema. Los objetos anteriores conservan su ubicación y versión. Las nuevas exportaciones registran internamente la huella del PDF; un PDF anterior requiere regeneración sin perder respuestas.
- `schema.json` define etiquetas, tipos, obligatoriedad, opciones, límites y nombres de campos PDF.
- La plantilla PDF tendrá campos conocidos para evitar reconstruir el diseño de una fotografía.
- Los resultados grandes de OCR se almacenan como archivos; DynamoDB conserva sus referencias.
- Las guías se reutilizan solamente cuando coinciden plantilla, versión, modelo, idioma y configuración relevante.
- Los audios genéricos se comparten por contenido y voz; los audios con respuestas quedan separados por sesión.
- La subida utiliza POST con política temporal para un objeto, MIME y tamaño concretos.
- El PDF y el audio se descargan desde rutas de API que comprueban la sesión y leen S3 en privado.
- Se configurará limpieza posterior de los archivos de sesión mediante reglas de ciclo de vida y una operación explícita de borrado.

El bucket tendrá versionado; el worker y los reintentos leen la versión vinculada.
Los prefijos de sesión expiran versiones actuales y no actuales a un día, de forma
asíncrona. contextHash incluye modelo, fuente, esquema, prompt e idioma; audioHash
incluye texto y configuración completa de voz. Las cachés genéricas no contienen
respuestas ni identificadores de sesión.

## 9. Contrato de API

El contrato 1.0.0 está definido en [contracts/openapi.yaml](contracts/openapi.yaml),
con base `/api/v1`. La [guía del contrato](docs/contrato-api.md) detalla esquemas,
ejemplos, control de revisión, reintentos y errores.

| Metodo y ruta | Controlador en pasoclaro-api | Uso |
|---|---|---|
| `POST /sessions` | `SessionController` | Crear una sesión para una plantilla. |
| `POST /sessions/{sessionId}/upload` | `SessionController` | Emitir el POST temporal de subida a S3. |
| `GET /sessions/{sessionId}` | `SessionController` | Consultar análisis, guía, progreso y respuestas. |
| `PATCH /sessions/{sessionId}/answers/{fieldId}` | `SessionController` | Validar y guardar una respuesta confirmada. |
| `POST /sessions/{sessionId}/example` | `SessionController` | Usar el ejemplo conservando las respuestas. |
| `POST /sessions/{sessionId}/analysis/retry` | `SessionController` | Solicitar otro análisis del original retenido. |
| `POST /sessions/{sessionId}/speech` | `VoiceController` | Preparar lectura acotada y emitir acceso al audio. |
| `GET /sessions/{sessionId}/speech/{audioId}/content` | `VoiceController` | Descargar audio autorizado por sesión. |
| `POST /sessions/{sessionId}/transcription` | `VoiceController` | Autorizar un turno de dictado directo. |
| `POST /sessions/{sessionId}/export` | `ExportController` | Validar el conjunto y generar o reutilizar el PDF. |
| `GET /sessions/{sessionId}/exports/{exportId}/content` | `ExportController` | Descargar el PDF vigente tras comprobar acceso y revisión. |
| `DELETE /sessions/{sessionId}` | `SessionController` | Revocar la sesión y solicitar borrar sus datos. |

Crear una sesión será una operación pública de demo. Las demás rutas comprobarán su token y vigencia. Se limitará la frecuencia de creación y de operaciones de generación. Las llamadas desde el frontend se restringirán mediante la configuración CORS correspondiente; CORS no sustituye la autorización de sesión.

Las escrituras confirmadas usan `expectedRevision` y las mutaciones de documento,
`expectedDocumentId`. Cinco operaciones admiten reintento con `Idempotency-Key`.
Los errores del backend usan Problem Details; el cliente también contempla errores
básicos de API Gateway. Dictado objetivo: `es-US`, PCM mono de 16 kHz y AWS EventStream.
Las firmas S3 y Transcribe vencen como máximo en 60 segundos o antes por la sesión
y credenciales. La firma de conexión no limita un WebSocket ya abierto.

## 10. Explicaciones y reglas

El backend comprobará obligatoriedad, tipos, formatos, opciones y confirmación. Bedrock explicará instrucciones y ejemplos; no modificará el esquema aprobado.

Cada explicación conservará el campo y el fragmento de instrucción que la sustenta. Se validará que los identificadores y referencias pertenezcan al contenido admitido. La simplificación se revisará con ejemplos antes de la demo.

Bedrock recibirá instrucciones y metadatos del formulario. Los valores personales ficticios de las respuestas se mantendrán fuera de esa tarea de simplificación.

Se tratará el texto extraído como contenido del documento y se limitará el tamaño de las solicitudes y salidas. No se interpretarán instrucciones del documento como permisos para ejecutar acciones.

Las [reglas OCR/IA](docs/ocr-ia.md) fijan reconocimiento exacto normalizado de la
versión, seis etiquetas e instrucciones y confianza mínima inicial 85. Bedrock
recibe solo configuración y fuentes verificadas, con salida limitada por
[su esquema](contracts/bedrock-guide.schema.json) y [prompt versionado](prompts/guia-formulario-v1.md).
Un fallo no publica una guía incompleta ni modifica respuestas.

## 11. Estructura prevista del repositorio

Repositorio remoto oficial: [gad-dev-java/aws-hackaton-codigofacilito](https://github.com/gad-dev-java/aws-hackaton-codigofacilito).

- URL Git: `https://github.com/gad-dev-java/aws-hackaton-codigofacilito.git`.
- Nombre previsto del remoto local: `origin`.
- Flujo: Gitflow; `develop` para integración y `main` para publicación.
- La carpeta local conserva el nombre `hackaton-cf-aws`; no necesita coincidir
  con el nombre del repositorio remoto.

La URL fue proporcionada por el responsable del proyecto. Git local, el remoto
`origin` y Gitflow están configurados; las publicaciones001 se registran en docs/gitflow.md.002 se implementa en su feature, todavía sin publicar.

```text
hackaton-cf-aws/
├── .agents/                         Habilidades de Spec Kit para Codex
├── .specify/                        Configuración, scripts y plantillas documentales
│   ├── memory/constitution.md       Principios y restricciones comunes
│   └── feature.json                 Funcionalidad activa
├── specs/
│   ├── README.md                    Índice y estado de las funcionalidades
│   ├── 001-formulario-guiado/
│   ├── 002-captura-explicaciones/
│   └── 003-interaccion-voz/
├── docs/
│   ├── vision-mvp.md                Objetivo, alcance y trazabilidad global
│   ├── diseno-pantallas.md          Pantallas, estados y accesibilidad
│   ├── contrato-api.md              Decisiones y uso del contrato HTTP
│   ├── decisiones-mvp.md            Índice de definiciones cerradas
│   ├── modelo-datos-estados.md       Tabla, estados y concurrencia
│   ├── configuracion-aws.md          Región, servicios y despliegue
│   ├── ocr-ia.md                     Admisión y explicaciones verificables
│   ├── operacion-demo.md             Límites y objetivo presupuestario
│   ├── verificacion-entrega.md       Plan de pruebas y entregables
│   ├── verificacion/                Corpus y registro de resultados
│   └── historico/                   Especificación y checklist originales
├── frontend/                        Aplicación Angular
├── backend/                         Proyecto Java con módulos Maven
│   ├── pom.xml                      Versiones, BOM, plugins y módulos
│   ├── common/                      Modelos, DTO, reglas y utilidades compartidas
│   ├── api/                         Spring Boot REST: sesiones, voz y exportación
│   └── document-processor/          Spring Cloud Function: OCR y explicaciones
├── contracts/
│   ├── openapi.yaml                 Contrato HTTP compartido por backend y frontend
│   ├── README.md                    Índice de ejemplos y validación
│   └── examples/                    Doce respuestas y estados JSON ficticios
├── templates/
│   └── taller-demo/v1/
│       ├── form.pdf                 Plantilla del formulario de prueba
│       ├── schema.json              Campos, tipos, obligatoriedad y mapa del PDF
│       └── instructions.json        Instrucciones originales revisadas
├── infra/
│   ├── demo-config.yaml             Parámetros objetivo ya definidos
│   ├── README.md                    Mapeo hacia los recursos
│   └── template.yaml                Futuro SAM: recursos, permisos y eventos
├── prompts/
│   └── guia-formulario-v1.md         Prompt revisable de explicaciones
├── ARQUITECTURA.md                  Diseño técnico y matriz principal de versiones
└── DEPENDENCIAS.md                  Catálogo y finalidad de las dependencias
```

Estado actual: ya existen `.agents/`, `.specify/`, `specs/`, `docs/`, `contracts/`,
`infra/` con el perfil de parámetros, `prompts/`, `ARQUITECTURA.md` y
`DEPENDENCIAS.md`. Las carpetas `frontend/`, `backend/`, `templates/` y los
manifiestos ejecutables SAM/Amplify están por crear.

Cada funcionalidad de `specs/` tiene su `spec.md` y `checklists/requirements.md`.
Sus futuros `plan.md` y `tasks.md` se generarán durante las etapas correspondientes
de Spec Kit. Una funcionalidad puede requerir cambios en frontend, backend e
infraestructura para completar su recorrido.

`backend/common/` será una biblioteca Java utilizada por la API y el procesador.
Los dos artefactos ejecutables serán `backend/api/` y `backend/document-processor/`,
desplegados como las dos funciones Lambda definidas en esta arquitectura. Angular
se publicará mediante Amplify Hosting.

`contracts/openapi.yaml` define rutas, datos de entrada, respuestas y errores
del contrato compartido entre Angular y Spring Boot. Los planes por funcionalidad
deberán mantener coherencia con ese contrato.

Las plantillas documentales de `.specify/` sirven para generar documentos de SDD.
Los archivos de `templates/` corresponden a los formularios de la aplicación y
se publicarán como datos revisados en S3. Los documentos subidos y resultados de
sesiones estarán en S3, mientras que DynamoDB guardará las respuestas y el avance.

## 12. Criterios de aceptación

El [plan de verificación y entrega](docs/verificacion-entrega.md) define navegadores,
lector de pantalla, corpus y evidencia. Sus pruebas de aplicación todavía no se han
ejecutado; los resultados se registran separadamente de las revisiones documentales.

- Completar el flujo desde un JPG, PNG o PDF admitido hasta un PDF rellenado.
- Mostrar un mensaje claro cuando el archivo no corresponde a la plantilla o no se puede leer.
- Confirmar o corregir una transcripción antes de guardar.
- Recuperar el último avance confirmado desde el mismo navegador.
- Utilizar el recorrido con teclado y revisar foco, etiquetas y anuncios con un lector de pantalla.
- Comprobar que cada valor confirmado aparece en el campo correcto del PDF.
- Recuperar errores de voz con la alternativa de texto, conservando el avance.
- Mostrar progreso real del análisis y errores recuperables.
- Medir tiempos de análisis, llamadas al modelo y reutilización de audios sin inventar resultados.

## 13. Orden de implementación

1. Verificar acceso y compatibilidad de servicios en una misma región, incluido modelo de Bedrock, voz de Polly y Transcribe Streaming en es-US.
2. Preparar plantilla y reglas; publicar la web y un recorrido escrito completo con exportación.
3. Integrar sesiones, DynamoDB y S3 con autorización temporal.
4. Integrar el análisis por eventos de S3 con Textract y Bedrock, incluyendo estados y reintentos seguros.
5. Integrar lectura con Polly y dictado por turnos con Transcribe; comprobar la captura de audio temprano.
6. Verificar accesibilidad, recuperación, PDF, métricas y limpieza de sesiones; preparar README y video.

Antes de desplegar se fijarán la región, el identificador de modelo y la voz a partir de las pruebas de acceso de la cuenta. Esta definición no crea recursos facturables.

## 14. Referencias

- Amplify Hosting: https://docs.aws.amazon.com/amplify/hosting/userguide/welcome.html
- API Gateway HTTP y REST: https://docs.aws.amazon.com/apigateway/latest/developerguide/http-api-vs-rest.html
- Eventos S3 con Lambda: https://docs.aws.amazon.com/lambda/latest/dg/with-s3.html
- Autorizaciones temporales S3: https://docs.aws.amazon.com/AmazonS3/latest/userguide/using-presigned-url.html
- Textract en una página: https://docs.aws.amazon.com/textract/latest/dg/sync.html
- Idiomas de Textract: https://docs.aws.amazon.com/textract/latest/dg/supported-languages.html
- Transcribe con WebSockets: https://docs.aws.amazon.com/transcribe/latest/dg/streaming-setting-up.html
- Polly: https://docs.aws.amazon.com/polly/latest/dg/what-is.html
- DynamoDB TTL: https://docs.aws.amazon.com/amazondynamodb/latest/developerguide/TTL.html
- Angular Reactive Forms: https://angular.dev/guide/forms/reactive-forms
- Compatibilidad de Angular: https://angular.dev/reference/versions
- Soporte de Angular: https://angular.dev/reference/releases
- Spring Boot 4.0: https://docs.spring.io/spring-boot/4.0/system-requirements.html
- Adaptador Lambda 3.0.4: https://github.com/aws/serverless-java-container/releases/tag/aws-serverless-java-container-3.0.4
- Angular 21 LTS en npm: https://registry.npmjs.org/-/package/@angular%2fcore/dist-tags
- Angular CLI 21 LTS en npm: https://registry.npmjs.org/-/package/@angular%2fcli/dist-tags
- Metadatos Spring Boot: https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-starter-parent/maven-metadata.xml
- Metadatos Spring Cloud Function: https://repo.maven.apache.org/maven2/org/springframework/cloud/spring-cloud-function-context/maven-metadata.xml
- Metadatos SDK Java: https://repo.maven.apache.org/maven2/software/amazon/awssdk/bom/maven-metadata.xml
- Versiones PDFBox: https://pdfbox.apache.org/download.html
- Spring Boot Validation: https://docs.spring.io/spring-boot/reference/io/validation.html
- Spring en Lambda: https://docs.spring.io/spring-cloud-function/reference/adapters/aws-intro.html
- AWS SDK for Java 2.x: https://docs.aws.amazon.com/sdk-for-java/latest/developer-guide/home.html
- Apache PDFBox: https://pdfbox.apache.org/
- Formularios accesibles W3C: https://www.w3.org/WAI/tutorials/forms/

### Actualización de implementación002 — 2026-12-13

La base001 está publicada; el diseño002 se implementa en su rama feature. Prevalecen
us-east-2, cuota Lambda compartida de10 sin reserva en ambas funciones y presupuesto
existente ACCOUNT/USD10. Dos slots lógicos no reservan capacidad Lambda. No se han
comprobado todavía OCR/IA reales en la cuenta. Versiones/BOM son los de los manifiestos
vigentes, no una instalación nueva; el worker incorpora solo las dependencias del
plan002. Las observaciones históricas anteriores no acreditan ejecución de002.
