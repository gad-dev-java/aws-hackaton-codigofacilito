# Investigación: 001 Formulario guiado

Fecha: 2026-12-12. Estado: decisiones de diseño resueltas. Fuentes y metadatos
publicados revisados; no se ha compilado ni desplegado la aplicación.
Se consolidó investigación independiente de backend/PDF y cliente/validaciones.

## 1. Stack y alineación de dependencias

**Decisión**: conservar Java 21, Boot 4.0.10, adaptador Lambda 3.0.4 y Function
5.0.6. Sobrescribir las propiedades de Boot jackson-bom.version=3.2.4 y
jackson-2-bom.version=2.22.4. AWS SDK usa BOM 2.60.4.

**Motivo**: Boot gestiona por defecto Jackson 3.1.8 y 2.21.8; el arquetipo 3.0.4
alinea ambas familias y Jackson 3.2 necesita las anotaciones 2.22. Alinear solo
Jackson 3 dejaría un árbol distinto al esperado. Lombok 1.18.48 permanece provided
y annotation processor, sin JAR de ejecución. Se prefieren records en DTO.

**Alternativas**: conservar las versiones Jackson originales de Boot puede rebajar
dependencias del adaptador; actualizar todo el stack excede el acuerdo. Se elige
la alineación explícita y una prueba inicial de arranque, JSON, errores y handler.

Fuentes: [BOM Boot 4.0.10](https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-dependencies/4.0.10/spring-boot-dependencies-4.0.10.pom),
[arquetipo del adaptador](https://github.com/aws/serverless-java-container/blob/aws-serverless-java-container-3.0.4/aws-serverless-springboot4-archetype/src/main/resources/archetype-resources/pom.xml),
[BOM Jackson 3.2.4](https://repo.maven.apache.org/maven2/tools/jackson/jackson-bom/3.2.4/jackson-bom-3.2.4.pom),
[Lombok/Maven](https://projectlombok.org/setup/maven),
[matriz springdoc](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot).

## 2. Paquete Lambda y respuesta binaria

**Decisión**: API Gateway HTTP API payload 2.0 con
SpringBootLambdaContainerHandler.getHttpApiV2ProxyHandler. Assembly 3.7.1 y
dependency-plugin 3.9.0 producen ZIP con clases/recursos en raíz y dependencias en
lib, sin Tomcat embebido. Repackage Boot solo en local, classifier local.
CodeUri SAM referencia el ZIP y Metadata SkipBuild evita otra compilación.

**Motivo**: el runtime debe localizar el handler y dependencias directamente;
un JAR Boot con BOOT-INF no es ese contrato. El adaptador no incluye
application/pdf en su lista binaria por defecto: hay que añadirlo expresamente
y comprobar isBase64Encoded y bytes decodificados.

**Alternativas**: shade requiere combinar recursos; el ZIP del arquetipo evita esa
complejidad. Una REST API con binaryMediaTypes sería una integración distinta de
la HTTP API elegida.

Fuentes: [assembly oficial](https://github.com/aws/serverless-java-container/blob/aws-serverless-java-container-3.0.4/aws-serverless-springboot4-archetype/src/main/resources/archetype-resources/src/assembly/bin.xml),
[paquetes Java Lambda](https://docs.aws.amazon.com/lambda/latest/dg/java-package.html),
[configuración binaria del adaptador](https://github.com/aws/serverless-java-container/blob/aws-serverless-java-container-3.0.4/aws-serverless-java-container-core/src/main/java/com/amazonaws/serverless/proxy/model/ContainerConfig.java),
[formato HTTP API](https://docs.aws.amazon.com/apigateway/latest/developerguide/http-api-develop-integrations-lambda.html),
[SkipBuild SAM](https://docs.aws.amazon.com/serverless-application-model/latest/developerguide/serverless-sam-cli-using-build.html).

## 3. Persistencia y desarrollo local

**Decisión**: tabla PK/SK sin índices; META con respuestas/revisión atómicas,
IDEMP para intenciones y CONTROL para límites. Lecturas fuertes y transacciones
con condiciones de acceso, fecha y revisión. Objetos privados fuera de DynamoDB.
URLConnection seleccionado explícitamente como transporte de SDK síncrono.

Desarrollo: DynamoDB Local con volumen persistente y archivos en .local/objects;
solo en perfil local. Fijar imagen
`amazon/dynamodb-local@sha256:6ada631ec7aa5fc83446855eb17233e3dad184fec47477e8140c6c569cfe0c86`
(índice publicado consultado el 2026-12-12; imagen Linux amd64
sha256:bc216b4351fab2299ed73511118405721ecc6e26d9a231344b08dc3e8bdddcaf).
Credenciales ficticias locales y endpoint loopback obligatorio; no modificar
credenciales globales del equipo.

**Motivo**: permite probar colisiones, reintentos y recuperación tras reiniciar
el servidor. El borrado TTL y Lifecycle es asíncrono; autorizar exige comprobar
expiresAt en cada operación.

**Alternativas**: memoria no prueba recuperación; mock de transacciones no prueba
su atomicidad; LocalStack agrega una dependencia innecesaria para 001. El adaptador
de archivos no acredita el comportamiento real de S3 versionado.

Fuentes: [DynamoDB Local](https://docs.aws.amazon.com/amazondynamodb/latest/developerguide/DynamoDBLocal.DownloadingAndRunning.html),
[metadatos de la imagen](https://hub.docker.com/v2/repositories/amazon/dynamodb-local/tags/latest),
[transacciones](https://docs.aws.amazon.com/amazondynamodb/latest/developerguide/transaction-apis.html),
[TTL](https://docs.aws.amazon.com/amazondynamodb/latest/developerguide/TTL.html),
[transporte URLConnection](https://docs.aws.amazon.com/sdk-for-java/latest/developer-guide/http-configuration-url.html).

## 4. Escritura latina, normalización y PDF

**Decisión funcional confirmada**: escritura latina y acentos para v1, según
respuesta del usuario registrada en [spec.md](spec.md).
El repertorio exacto queda congelado en [text-rules.json](contracts/text-rules.json).
Incluye letras latinas y marcas combinantes cubiertas por la fuente, puntuación
de nombre y, para domicilio, dígitos ASCII, puntuación ASCII y º/ª/°.
Marcas combinantes solo pueden seguir una letra latina dentro del grafema, hasta
dos marcas al descomponerlo en NFD; se rechaza acumulación excesiva de diacríticos.

**Normalización**: rechazar Cc/Cf/Zl/Zp antes de transformar; NFC; convertir los
separadores Zs enumerados en el contrato en espacio U+0020; recortar y colapsar
espacios. Validar repertorio y contar grafemas: Intl.Segmenter en Angular y
Pattern \X en Java 21. Backend autoritativo. Sin truncar, transliterar ni cambiar
mayúsculas. No usar longitud UTF-16 ni maxlength HTML como límite de negocio.

**Fuente**: Noto Sans Regular 2.008, commit
`c971829a87e7920f960e7277c3dafd9bedd3c601`; SHA-256 del TTF revisado:
`b85c38ecea8a7cfb39c24e395a4007474fa5a4fc864f6ee33309eb4948d232d5`.
Incluir TTF y licencia OFL 1.1 en la plantilla. No usar una fuente del sistema.

**PDF**: PDFBox 3.0.8, AcroForm con seis identificadores iguales a la spec,
fuente TrueType embebida completa, recursos/DA y apariencias generadas. Conservar
campos para comprobar sus valores; no depender de NeedAppearances del visor.
Nombre/domicilio pueden ocupar varias líneas en el PDF aunque la entrada sea de
una línea. Medir ancho y ajustar líneas a un área suficiente sin bajar de 12 pt;
probar 80/140 grafemas y etiquetas largas. Salida de una página y máximo 2 MiB.

**Motivo**: aceptar un carácter exige poder representarlo en el documento. El
repertorio se deriva de caracteres latinos/marcas presentes en el cmap del TTF y
se versiona como lista explícita compartida. Los fixtures comprueban acentos
precompuestos y combinados. La cobertura de glifos no sustituye la prueba visual
de apariencias y disposición, pendiente del build.

**Alternativas**: fuentes PDF estándar no cubren toda la escritura acordada.
Prometer cualquier escritura requeriría otras fuentes y composición bidireccional;
el usuario eligió limitar v1. Aceptar y reemplazar glifos en la exportación
incumpliría la igualdad entre revisión y PDF.

Fuentes: [TTF fijado](https://raw.githubusercontent.com/notofonts/noto-fonts/c971829a87e7920f960e7277c3dafd9bedd3c601/hinted/ttf/NotoSans/NotoSans-Regular.ttf),
[licencia](https://github.com/notofonts/noto-fonts/blob/c971829a87e7920f960e7277c3dafd9bedd3c601/LICENSE),
[PDFBox 3](https://pdfbox.apache.org/3.0/migration.html),
[AcroForm con fuente embebida](https://github.com/apache/pdfbox/blob/3.0.8/examples/src/main/java/org/apache/pdfbox/examples/interactive/form/CreateSimpleFormWithEmbeddedFont.java),
[Normalizer Java 21](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/text/Normalizer.html),
[Pattern Java 21](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/regex/Pattern.html),
[Intl.Segmenter](https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/Intl/Segmenter).

## 5. Estado Angular, guardado y recuperación

**Decisión**: SessionFacade con signals privados, computed públicos y Reactive
Forms tipados. HTTP con RxJS y una mutación en vuelo. Intención inmutable que
retiene clave UUID, método, ruta y JSON hasta resolver el resultado. Guardado
explícito; no escribir desde AsyncValidatorFn ni cancelar escrituras con switchMap.

Guardar localmente solo sessionId, token y expiresAt. Borradores y respuestas
confirmadas se mantienen separados en memoria; al reabrir, GET es la autoridad.
No persistir respuestas en localStorage ni prometer borradores después del cierre.
Si el almacenamiento no está disponible, informar que no podrá recuperarse tras
cerrar. Un conflicto conserva el borrador y exige decidir sobre el estado reciente.

**Motivo**: desuscribirse de HTTP no revierte una escritura del servidor.
Reactive Forms necesita notificar correctamente cambios de estado en zoneless.
La recuperación usa un origen estable localhost:4200 y la misma credencial.

**Alternativas**: NgRx añade estructura sin necesidad para seis campos. Autosave
confundiría borrador y confirmación; localStorage de respuestas agrega otra copia
sin resolver conflictos.

Fuentes: [signals](https://v21.angular.dev/guide/signals),
[HTTP](https://v21.angular.dev/guide/http/making-requests),
[zoneless](https://angular.dev/guide/zoneless),
[validación Forms](https://angular.dev/guide/forms/form-validation),
[almacenamiento](https://developer.mozilla.org/en-US/docs/Web/API/Window/localStorage),
[versiones Angular](https://angular.dev/reference/versions).

## 6. Descarga y accesibilidad

**Decisión**: interceptor Bearer limitado al origen exacto y segmento base de
la API, salvo POST /sessions; nada de credenciales en URL. PDF como Blob autenticado,
validación MIME/tamaño y nombre seguro, URL de objeto revocada cuando termina su uso.
Errores JSON recibidos como Blob se interpretan; fallos de gateway tienen mensaje
seguro de respaldo.

Controles HTML nativos; h1 enfocable tras cambio de pantalla; error en campo y
anuncio único; retorno a Editar del campo correspondiente en revisión. Texto y
contraste siguen el diseño compartido. Inspeccionar pegado/entrada cruda para
detectar saltos de línea antes de que input type=text los elimine.

**Motivo**: guards son UX, la autorización pertenece al servidor. Enlaces directos
al PDF no envían Authorization; los blobs permiten descarga sin filtrar el token.

**Alternativas**: URL pública/presignada para exportación no aplica la autorización
en cada descarga acordada. Un chat o controles personalizados no aportan valor a 001.

Fuentes: [interceptores](https://angular.dev/guide/http/interceptors),
[accesibilidad Angular](https://angular.dev/best-practices/a11y),
[input de texto](https://html.spec.whatwg.org/multipage/input.html#text-(type=text)-state-and-search-state-(type=search)),
[Blob.text](https://developer.mozilla.org/en-US/docs/Web/API/Blob/text).

## Cierre

Todas las preguntas de diseño están resueltas. La existencia de paquetes y las
decisiones documentales no demuestran compatibilidad de ejecución. El primer gate
de implementación debe verificar BOM efectivos, handler HTTP v2, PDF binario,
fuente/disposición y formularios zoneless antes de extender la base.
