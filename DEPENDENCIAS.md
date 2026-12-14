# PasoClaro: catálogo de dependencias

Estado: manifiestos001 implementados y verificados; módulo worker002 incorporado
el2026-12-13. El primer package de tres módulos aprobó; el gate de runtime del worker
se comprueba por separado. Las versiones y los artefactos publicados se comprobaron
mediante documentación oficial, Maven Central y npm; la ejecución conjunta se
verificará con el primer build.

## 1. Dónde se define cada decisión

| Documento | Responsabilidad |
|---|---|
| `.specify/memory/constitution.md` | Stack acordado y reglas estables de mantenimiento, selección y actualización. |
| `ARQUITECTURA.md` | Topología, flujo de datos y matriz principal de versiones. |
| `DEPENDENCIAS.md` | Dependencias seleccionadas, versión o BOM, alcance y finalidad. |
| `contracts/openapi.yaml` | Contrato HTTP objetivo y esquemas compartidos por Angular y Spring Boot. |
| `specs/<funcionalidad>/spec.md` | Necesidades y criterios de aceptación de las personas. |
| `specs/<funcionalidad>/plan.md` | Subconjunto de dependencias y decisiones necesarias para esa funcionalidad. |
| POM, Maven Wrapper, `package.json` y `package-lock.json` | Configuración exacta consumida por las herramientas al construir la aplicación. |

Las decisiones técnicas y los manifiestos deberán mantenerse coherentes. Un parche
compatible se actualiza en ellos; la constitución cambia cuando cambia un acuerdo
estable o una regla de mantenimiento.

## 2. Gestión de versiones del backend

- Parent Maven: `org.springframework.boot:spring-boot-starter-parent:4.0.10`.
- AWS SDK: importar `software.amazon.awssdk:bom:2.60.4` para alinear sus módulos.
- Spring Cloud Function: importar
  `org.springframework.cloud:spring-cloud-function-dependencies:5.0.6` y mantener
  alineados sus módulos, incluido el que utiliza transitivamente el adaptador web.
- Los starters Spring Boot se declaran sin una versión individual; la controla el parent.
- Lombok, validación, Spring Security, logging y bibliotecas de prueba siguen las
  versiones gestionadas por Spring Boot, salvo una excepción justificada.
- Las dependencias ajenas a esos BOM se fijan mediante propiedades del POM padre.

### Alineación de Jackson para Lambda

El BOM de Spring Boot 4.0.10 gestiona Jackson 3.1.8. El parent publicado del adaptador
`aws-serverless-java-container:3.0.4` utiliza Jackson 3.2.4 y su módulo core depende
de componentes de esa familia. Debe evitarse que la gestión de dependencias del
proyecto rebaje inadvertidamente las versiones esperadas por el adaptador.

Decisión para el empaquetado: alinear Jackson 3 con el BOM 3.2.4 mediante
`jackson-bom.version`, y Jackson 2 con el BOM 2.22.4 mediante
`jackson-2-bom.version` del parent Spring Boot. Jackson 3.2 utiliza
`jackson-annotations` de la familia 2.22; conservar el valor 2.21.8 por defecto de
Boot dejaría incompleta la alineación. El arquetipo oficial del adaptador 3.0.4
declara ambas propiedades. Son excepciones documentadas a los valores de Boot.
Se comprobarán serialización, controladores, documentación OpenAPI y, al incorporar
002, eventos del worker antes de considerar validado el conjunto.

La existencia de esos artefactos está comprobada; su compatibilidad de ejecución
todavía requiere el primer build. El árbol efectivo debe confirmar ambas familias,
sin rebajar las anotaciones ni mezclar versiones dentro de cada BOM.

Fuente: [POM del arquetipo Spring Boot 4 del adaptador 3.0.4](https://github.com/aws/serverless-java-container/blob/aws-serverless-java-container-3.0.4/aws-serverless-springboot4-archetype/src/main/resources/archetype-resources/pom.xml).

## 3. Dependencias de aplicación Java

Grupo `org.springframework.boot`, salvo indicación contraria:

| Artefacto | Versión o gestión | Módulo | Finalidad |
|---|---|---|---|
| `spring-boot-starter-webmvc` | Parent 4.0.10 | API | Controladores REST, solicitudes y respuestas JSON. |
| `spring-boot-starter-validation` | Parent 4.0.10 | API y worker cuando valide entradas | Implementación de Bean Validation y restricciones de entrada. |
| `spring-boot-starter-security` | Parent 4.0.10 | API | Autorización por sesión y cadena de filtros stateless. |
| `spring-boot-starter-actuator` | Parent 4.0.10 | API | Estado de salud operativo, limitado al endpoint necesario. |
| `spring-boot-starter` | Parent 4.0.10 | Worker | Arranque no web y logging del procesador. |
| `jakarta.validation:jakarta.validation-api` | BOM Spring Boot | Common, si sus DTO incluyen restricciones | Contrato de anotaciones compartido por los módulos Java. |
| `com.fasterxml.jackson.core:jackson-annotations` | BOM Jackson 2 alineado con Boot | Common | JsonInclude en Export omite el hash de plantilla cuando falta en registros antiguos, conservando su representación física y las condiciones CAS durante la migración. |
| `org.projectlombok:lombok` | 1.18.48, gestionada por Boot | Módulos que usen sus anotaciones | Generación de constructores, accesores y logger en compilación. |
| `org.springdoc:springdoc-openapi-starter-webmvc-ui` | 3.0.3 | API | OpenAPI generado y Swagger UI para explorar y comprobar la API. |
| `org.apache.pdfbox:pdfbox` | 3.0.8 | API, servicio de exportación | Leer la plantilla y rellenar sus campos PDF. |

Los DTO de entrada y salida se modelarán preferentemente con records de Java. Los
errores HTTP utilizarán las capacidades de Spring y un manejador común de excepciones.
Los modelos de persistencia se adaptarán al mapeo elegido para DynamoDB.

001 no declara Jakarta Validation directamente en common: sus reglas son puras y
las restricciones Bean Validation se utilizan en los requests de api mediante su starter.

### Convenciones de Lombok

- `@RequiredArgsConstructor`: inyección por constructor de dependencias finales en servicios.
- `@Slf4j`: logger de la clase; registrar identificadores técnicos y estados.
- `@Getter`, `@Setter` y `@NoArgsConstructor`: cuando un modelo de persistencia mutable los necesite.
- `@Builder`: cuando facilite la construcción de objetos internos.
- Utilizar anotaciones específicas en lugar de generar automáticamente todos los métodos
  de un modelo que contiene respuestas. Los DTO record conservan su forma concisa sin ello.
- Configurar Lombok con scope `provided`, opcional para consumidores, y como annotation
  processor. El código generado permanece en las clases compiladas y Lombok no se
  incorpora como dependencia de ejecución.

La configuración usará la propiedad de versión heredada de Spring Boot:

```xml
<dependency>
    <groupId>org.projectlombok</groupId>
    <artifactId>lombok</artifactId>
    <scope>provided</scope>
    <optional>true</optional>
</dependency>
```

En `maven-compiler-plugin`, declarar también la ruta del procesador
`org.projectlombok:lombok:${lombok.version}` y compilar con `release` 21.

## 4. Integración de Lambda

| Dependencia | Versión | Módulo | Finalidad |
|---|---|---|---|
| `com.amazonaws.serverless:aws-serverless-java-container-springboot4` | 3.0.4 | API | Adaptar eventos HTTP API a la aplicación Spring MVC. |
| `org.springframework.cloud:spring-cloud-function-adapter-aws` | 5.0.6, BOM Function | Worker | Ejecutar el procesamiento de archivos mediante el handler de Lambda. |
| `com.amazonaws:aws-lambda-java-events` | 3.16.1 | Worker | Representar los eventos de objetos creados en S3. |

El adaptador trae sus bibliotecas de soporte, incluidas las interfaces de ejecución
de Lambda. El análisis de dependencias comprobará también las versiones transitivas.

La API y el worker son dos artefactos ejecutables separados. El perfil local de la API
permite el servidor embebido; el empaquetado Lambda utilizará el formato admitido por
el adaptador, con sus dependencias organizadas correctamente.

## 5. Clientes AWS SDK for Java

Grupo `software.amazon.awssdk`; todos gestionados por el BOM **2.60.4**.

| Artefacto | Módulo | Finalidad en el flujo |
|---|---|---|
| `s3` | API y worker | Objetos privados, copias para reanálisis, subida temporal y lectura de PDF/audio desde la API. |
| `dynamodb` | API y worker | Cliente base para leer y actualizar sesiones. |
| `dynamodb-enhanced` | API y worker | Mapear modelos de sesión a elementos de DynamoDB. |
| `textract` | Worker | Extraer contenido del formulario recibido. |
| `bedrockruntime` | Worker | Invocar el modelo para generar explicaciones. |
| `polly` | API | Sintetizar la lectura de instrucciones y respuestas. |
| `auth` | API | Resolver las credenciales temporales del rol de ejecución para las firmas. |
| `http-auth-aws` | API | Firmar la autorización temporal del WebSocket de Transcribe. |
| `url-connection-client` | API y worker | Transporte HTTP de los clientes síncronos seleccionados. |

Las credenciales se obtienen del entorno y rol de ejecución. El navegador recibe una
autorización temporal de dictado; la transmisión de audio va directamente a Transcribe.
El SDK completo y sus clientes de administración no se necesitan para este recorrido.

## 6. Dependencias Angular

### Aplicación

| Paquete | Versión | Finalidad |
|---|---|---|
| `@angular/core`, `@angular/common`, `@angular/compiler` | 21.2.27 | Componentes, plantillas y capacidades base. |
| `@angular/platform-browser` | 21.2.27 | Arranque y ejecución de la aplicación en el navegador. |
| `@angular/forms` | 21.2.27 | Reactive Forms, estado y validación de campos. |
| `@angular/router` | 21.2.27 | Navegación entre inicio, pasos, revisión y resultado. |
| `rxjs` | 7.8.2 | Flujos de solicitudes, progreso y eventos de voz. |
| `tslib` | 2.9.1 | Helpers utilizados por el código compilado TypeScript. |
| `@angular/cdk` | 21.2.14 | Utilidades de foco y anuncios accesibles. |
| `@smithy/eventstream-codec` | 4.5.2 | Codificar y decodificar mensajes del dictado por WebSocket. |

`HttpClient` procede de `@angular/common/http`. Los componentes serán standalone y
se utilizará la configuración zoneless por defecto de Angular 21. La captura de
micrófono, codificación PCM y reproducción se realizarán con APIs del navegador,
encapsuladas en servicios Angular. Las actualizaciones de estado deberán notificar
correctamente los cambios en ese modo.

### Herramientas de desarrollo y pruebas

| Paquete | Versión | Finalidad |
|---|---|---|
| `@angular/cli`, `@angular/build` | 21.2.33 | Generación, servidor local y build. |
| `@angular/compiler-cli` | 21.2.27 | Compilación Angular alineada con el framework. |
| `typescript` | 5.9.3 | Compilador compatible con Angular 21. |
| `vitest` | 4.1.12 | Pruebas de lógica e interacción; actualización compatible de 4.0.18 por avisos críticos observados en npm audit. |
| `jsdom` | 27.4.0 | Entorno DOM de las pruebas de componentes. |
| `@playwright/test` | 1.66.0 | Pruebas de recorridos completos, teclado y descarga. |
| `prettier` | 3.8.1 | Formato del código, generado por Angular CLI y fijado como herramienta de desarrollo. |

Excepción transitiva del frontend: override de `tar` a 8.1.8. La versión 7.5.24
resuelta por Angular CLI/pacote/node-gyp presentó avisos altos de extracción de
archivos; el CLI 21.2.33 es el último parche publicado de su rama y conserva el
rango transitivo anterior. El override se valida mediante instalación reproducible,
build, pruebas y auditoría, sin cambiar Angular 21.2.27 ni el CLI.

Las dependencias de pruebas se configuran como devDependencies. Se conservará el
lockfile y se utilizará `npm ci` en los entornos reproducibles. La base de herramientas
permanece en Node.js 24.14.0 y npm 11.21.1, según ARQUITECTURA.md.

## 7. Pruebas Java y plugins de construcción

| Dependencia | Gestión | Finalidad |
|---|---|---|
| `spring-boot-starter-test` | Boot 4.0.10, scope test | Base de pruebas con JUnit Jupiter, Mockito y AssertJ. |
| `spring-boot-starter-webmvc-test` | Boot 4.0.10, scope test, API | Comprobar controladores y contratos HTTP. |
| `spring-boot-starter-security-test` | Boot 4.0.10, scope test, API | Comprobar acceso, vigencia y aislamiento de sesiones. |

Versiones observadas en el BOM: JUnit Jupiter 6.0.3, Mockito 5.20.0 y AssertJ 3.27.7.
Se utilizarán las versiones gestionadas, sin sobrescribirlas individualmente.

Plugins previstos:

- `maven-compiler-plugin`: release 21 y annotation processing de Lombok.
- `spring-boot-maven-plugin`: ejecución local; repackage con classifier `local` en la API.
- `maven-assembly-plugin` 3.7.1, gestionado por Boot: ZIP Lambda de 001, con clases y
  recursos en la raíz y dependencias en `lib/`, siguiendo el arquetipo del adaptador.
- `maven-dependency-plugin` 3.9.0, gestionado por Boot: reunir las dependencias de
  ejecución para ese ZIP; excluir los Tomcat embebidos en el perfil Lambda.
- `maven-surefire-plugin`: pruebas de módulos.
- `maven-failsafe-plugin`: escenarios de integración cuando se incorporen.
- `maven-enforcer-plugin`: comprobar requisitos de construcción y convergencia de los
  módulos SDK, Function y Jackson utilizados en el artefacto.

Se utilizará la gestión del parent para los plugins incluidos en ella. Las versiones
de plugins adicionales se fijarán en el POM padre durante la creación del build.

Las pruebas se seleccionan por comportamiento y riesgo. La presencia de un framework
de pruebas no obliga a escribir pruebas que solo repitan la implementación.

## 8. Orden de incorporación

1. Base escrita: Angular, formularios, clientes HTTP, Spring MVC, validación, seguridad,
   Lombok, sesiones, persistencia, plantilla y PDFBox.
2. Documentos: clientes Textract y Bedrock, worker y explicaciones con fuentes.
3. Voz: Polly, firma de Transcribe, codec de mensajes y captura de audio.
4. Verificación: contratos HTTP, autorización, recuperación, datos del PDF y recorrido
   accesible mediante las dependencias de prueba correspondientes.

Cada plan seleccionará los módulos de esta lista necesarios para su funcionalidad.
Los BOM comunes mantendrán la alineación entre el código compartido y los artefactos.

La división vigente corresponde a [001 Formulario guiado](specs/001-formulario-guiado/spec.md),
[002 Captura y explicaciones](specs/002-captura-explicaciones/spec.md) y
[003 Interacción por voz](specs/003-interaccion-voz/spec.md). La
[visión del MVP](docs/vision-mvp.md) conserva los criterios compartidos y su trazabilidad.

## 9. Comprobación pendiente del primer build

- Resolver el árbol Maven y comprobar la alineación efectiva de Boot, Function y Jackson.
- Verificar Lombok con Java 21 y el procesador explícito en Maven.
- Ejecutar una ruta HTTP y una serialización de respuesta con el adaptador Lambda.
- Ejecutar un evento de archivo de prueba en el worker.
- Comprobar el contrato OpenAPI generado frente al definido en el plan.
- Compilar Angular con las versiones fijadas y probar los controles y anuncios en modo zoneless.
- Verificar el formato de audio y el intercambio de mensajes antes de cerrar la integración de voz.

## 10. Fuentes

- Spring Boot y BOM: https://docs.spring.io/spring-boot/4.0/reference/using/build-systems.html
- Versiones gestionadas: https://docs.spring.io/spring-boot/4.0/appendix/dependency-versions/coordinates.html
- Lombok con Maven: https://projectlombok.org/setup/maven
- Springdoc y matriz de compatibilidad: https://springdoc.org/
- AWS SDK con Maven: https://docs.aws.amazon.com/sdk-for-java/latest/developer-guide/setup-project-maven.html
- DynamoDB Enhanced Client: https://docs.aws.amazon.com/sdk-for-java/latest/developer-guide/ddb-en-client-getting-started.html
- Adaptador de Lambda: https://github.com/aws/serverless-java-container/releases/tag/aws-serverless-java-container-3.0.4
- POM del adaptador: https://repo.maven.apache.org/maven2/com/amazonaws/serverless/aws-serverless-java-container/3.0.4/aws-serverless-java-container-3.0.4.pom
- Angular y versiones: https://angular.dev/reference/versions
- Angular 21: https://blog.angular.dev/announcing-angular-v21-57946c34f14b
- Compatibilidad de build: https://registry.npmjs.org/@angular%2fbuild/21.2.33

### Actualización de implementación002 — 2026-12-13

La base001 está publicada; el diseño002 se implementa en su rama feature. Prevalecen
us-east-2, cuota Lambda compartida de10 sin reserva en ambas funciones y presupuesto
existente ACCOUNT/USD10. Dos slots lógicos no reservan capacidad Lambda. No se han
comprobado todavía OCR/IA reales en la cuenta. Versiones/BOM son los de los manifiestos
vigentes, no una instalación nueva; el worker incorpora solo las dependencias del
plan002. Las observaciones históricas anteriores no acreditan ejecución de002.

### Dependencias explícitas del runtime worker002

El gate del ZIP detectó ausencia de Context/RequestStreamHandler. El POM publicado
FunctionAdapter5.0.6 marca core/serialization como provided: no llegan transitivamente.
Se declaran worker aws-lambda-java-core1.4.0 (la misma versión resuelta en API001)
y aws-lambda-java-serialization1.4.1 (la esperada por el adaptador) para el handler
raw y la conversión S3/fechas. No son el SDK administrativoJava1. Se excluye el
starter-webflux transitivo: el worker es no web y no necesita servidor ReactorNetty.
La compatibilidad se acredita con el probe desde ZIP, no solo con package.

### Pruebas integradas002 entre ejecutables

API depende de worker y su test-jar solo con scope test y exclusión de todas sus
dependencias transitivas. Los SDK Textract/Bedrock y eventosLambda que necesita
CaptureJourneyIT se declaran también solo para test. Esto permite HTTP real con
DynamoDB Local y pipeline real de código, sustituyendo únicamente servicios externos.
El ZIP del API no incorpora worker, el adaptador Function AWS del worker, Textract ni Bedrock por estas pruebas. Conserva spring-cloud-function-serverless-web requerido por su adaptador HTTP existente.
El reactor ordena common→worker→api; worker nunca depende de api.
El test-jar se adjunta en process-test-classes y no se publica como Lambda.


La CLI operativa002 resuelve credenciales temporales del perfil acordado mediante
AWS CLI export-credentials y ProcessCredentialsProvider del SDK ya incluido.
No crea claves ni modifica perfiles; la funciónLambda mantiene su rol de ejecución.
El proceso de credenciales solo se registra en el bootstrap de la CLI, fuera del ZIP desplegado.
Referencias: [AWS SDK Java](https://docs.aws.amazon.com/sdk-for-java/latest/developer-guide/credentials-process.html)
y [AWS CLI export-credentials](https://docs.aws.amazon.com/cli/latest/reference/configure/export-credentials.html).
