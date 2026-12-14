# PasoClaro: configuración objetivo de AWS

Fecha: 2026-12-12. Valores definidos en [demo-config.yaml](../infra/demo-config.yaml).
La base001 está desplegada y verificada. Se autenticó un perfil del proyecto y se
comprobaron Lambda, Amplify, Budgets y CloudFormation. La cuenta permite servicios
regionales únicamente en us-east-2 y tiene cuota Lambda compartida de 10.
El usuario aprobó publicar la demo sin reserva exclusiva de concurrencia.
Modelos y voz de 002/003 siguen sin verificarse.

## 1. Selección

| Elemento | Configuración |
|---|---|
| Región del backend | us-east-2, región permitida de la cuenta. Se configura solo el perfil nuevo del proyecto. |
| Entorno y stack | demo / pasoclaro-demo. |
| API | HTTP API, Lambda Java 21 x86_64, 1024 MiB, timeout 25 s; cuota compartida de cuenta 10, sin reserva exclusiva. API limitada a 5 solicitudes/s, ráfaga 10. |
| Worker | Lambda Java 21, x86_64, 1024 MiB, timeout 90 s, sin concurrencia reservada; dos slots lógicos en DynamoDB. |
| Inicio y capacidad | Sin provisioned concurrency, SnapStart desactivado y sin VPC para la demo. |
| Base de datos | DynamoDB pasoclaro-sessions, bajo demanda, PK/SK, TTL expiresAt y sin GSI. |
| Archivos | Un bucket privado generado por CloudFormation, SSE-S3, BucketOwnerEnforced y versionado. |
| OCR | Textract DetectDocumentText síncrono para una página. |
| IA | Bedrock Runtime, Converse, amazon.nova-lite-v1:0, on demand dentro de la región. |
| Lectura | Polly Lupe, neural, es-US, MP3 a 24 kHz. |
| Dictado | Transcribe Streaming, es-US, PCM mono de 16 kHz y signed 16-bit little-endian. |
| Web | Amplify Hosting para Angular estático y SPA; backend gestionado con SAM. |
| Observabilidad | CloudWatch, namespace PasoClaro/Demo, logs durante 7 días. |
| Presupuesto | Objetivo USD 10 sobre el coste total de esta cuenta; alertas a 50%, 80% y 100%. |

La investigación inicial de 002 comprobó disponibilidad publicada en us-east-1 de
amazon.nova-lite-v1:0. No ofrece structured outputs nativos en la ficha consultada:
se solicita JSON y se valida en el backend. La selección se adecua a seis
explicaciones breves; no se necesita razonamiento complejo ni contexto amplio.
[Ficha oficial](https://docs.aws.amazon.com/bedrock/latest/userguide/model-card-amazon-nova-lite.html).

La investigación inicial de 003 comprobó Lupe es-US neural en us-east-1.
[Voces y regiones](https://docs.aws.amazon.com/polly/latest/dg/neural-voices.html).
La disponibilidad publicada no acredita los permisos de esta cuenta.
Antes de implementar 002/003 se comprobarán modelos y voz en us-east-2; estas
comprobaciones anteriores no acreditan acceso en la región permitida actual.

## 2. Infraestructura reproducible

En 001 SAM administra una función, HTTP API, tabla, bucket, permisos, logs,
presupuesto y hosting estático Amplify. No crea worker, eventos OCR ni servicios
de IA/voz. Las funciones de las siguientes entregas no se anticipan.

El perfil YAML es una definición de parámetros. SAM no lo carga automáticamente.
La implementación incluye template.yaml y el script de parámetros privados;
la comprobación de configuración debe detectar diferencias antes de desplegar.
El [README de infraestructura](../infra/README.md) identifica ese mapeo.

- Build Java: Maven Wrapper, Java release 21; solo common/api en 001.
- Build web: Node 24.14.0, npm 11.21.1 y npm ci con lockfile.
- Angular se llamará pasoclaro; salida prevista dist/pasoclaro/browser.
- La fuente de publicación es main/tag de [gad-dev-java/aws-hackaton-codigofacilito](https://github.com/gad-dev-java/aws-hackaton-codigofacilito).
  En 001 Amplify recibe el artefacto CI de esa revisión por despliegue manual;
  amplify.yml queda disponible para una futura conexión GitHub. URL Git:
  `https://github.com/gad-dev-java/aws-hackaton-codigofacilito.git`.
- La reescritura SPA devolverá index.html para rutas de la aplicación y conservará assets.
- Un archivo público de configuración contendrá solo API_BASE_URL, obtenido de Outputs
  del stack. El proceso de build lo generará; no presupone que Angular lea variables
  del servidor automáticamente.
- La API usa la URL HTTPS real de Outputs. Amplify aporta su URL pública HTTPS; no
  se compra dominio ni se inventan identificadores antes de desplegar.
- La integración con GitHub se configura con la cuenta del equipo. No se guarda un
  token personal ni una credencial AWS en el repositorio o en Angular.

## 3. Entradas y salidas del despliegue

| Parámetro | Cómo se obtiene |
|---|---|
| AwsProfile | Perfil local elegido y autenticado; no se publica su nombre ni credenciales. |
| FrontendOrigin | Origen HTTPS real de Amplify; se usa en CORS y se actualiza tras crear el sitio. |
| GitHubRepository | `https://github.com/gad-dev-java/aws-hackaton-codigofacilito.git`, proporcionado por el equipo; main es la rama de publicación. |
| BudgetEmail | Correo del responsable, suministrado al configurar alertas; no se versiona. |
| API_BASE_URL | Output del stack SAM, seguido por /api/v1. Es público y no es una credencial. |

SAM deriva FrontendOrigin del DefaultDomain real de Amplify y la rama main, y lo
comparte con HTTP API y Lambda sin dependencia circular. Tras crear el stack,
config.js recibe API_BASE_URL de Outputs antes de subir el artefacto web.

La reserva inicial de 5 no es compatible con la cuota actual: AWS exige mantener
100 unidades sin reservar. El parámetro UseReservedConcurrency=false omite la
propiedad, no establece una reserva de cero (que bloquearía la función).
[Regla oficial](https://docs.aws.amazon.com/lambda/latest/dg/configuration-concurrency.html).

La cuenta es vinculada y ListCostAllocationTags deniega consultar Project. Para que
el aviso no dependa de una activación administrada por la cuenta pagadora, el
presupuesto cubre el total de esta cuenta. Las etiquetas Project se conservan en
los recursos; los avisos no representan un desglose exclusivo del proyecto.

## 4. Permisos y servicios

La API accede solo a su tabla y a prefijos de plantillas, sesión, audio y exportación;
autoriza PUT mediante política POST y puede copiar originales para reintento.
El worker lee originales/versiones y escribe análisis/guías; no puede exportar
respuestas ni administrar la cuenta.

Converse se autoriza mediante bedrock:InvokeModel para el ARN regional del modelo.
Polly requiere SynthesizeSpeech. Transcribe requiere StartStreamTranscriptionWebSocket;
su autorización usa el recurso admitido por esa acción. Los roles de ejecución no
incluyen administración de IAM ni credenciales permanentes. Las APIs de catálogo
se usan en el preflight del operador, no se añaden por defecto al rol de runtime.

Las notificaciones S3 observan solo uploads/ y ObjectCreated:*. El reanálisis copia
la versión vinculada a una clave nueva, y las salidas en guides/, analyses/ o exports/
no vuelven a activar el worker.

## 5. Preflight antes de desplegar

1. Renovar el perfil mediante su mecanismo existente y comprobar STS, sin publicar
   los identificadores de cuenta. Esta definición no inicia un login automáticamente.
2. Listar el modelo en us-east-2 y comprobar su disponibilidad/autorización. El listado
   de catálogo por sí solo no prueba una invocación.
3. Confirmar Lupe con engine neural y los permisos de Polly y Transcribe.
4. Comprobar cuotas de concurrencia/OCR/Bedrock en us-east-2. La cuenta10 usa
   concurrencia compartida para API/worker, sin reservas5/2. Los dos slots de análisis
   son lógicos; Transcribe se verifica con003, no con esta entrega.
5. Ejecutar un primer build y la comprobación Boot/adaptador/Jackson ya documentada;
   después sam validate y sam build sobre la plantilla real.
6. Verificar bucket privado, versionado, TTL, CORS, rol de cada función, límites y logs.
7. Activar/confirmar la etiqueta de asignación de costos y configurar el presupuesto
   con el responsable. Registrar cualquier retraso de facturación.
8. Ejecutar el smoke test de nube con datos ficticios y comprobarlo desde una ventana
   sin sesión de consola AWS. Solo después registrar las URLs como entrega verificada.

Las verificaciones de identidad, acceso y cuotas están pendientes de sesión AWS
válida; no son decisiones de diseño abiertas. Las invocaciones reales del smoke test
se realizarán en la fase de implementación/despliegue y consumen servicios.

### Actualización de implementación002 — 2026-12-13

La base001 está publicada; el diseño002 se implementa en su rama feature. Prevalecen
us-east-2, cuota Lambda compartida de10 sin reserva en ambas funciones y presupuesto
existente ACCOUNT/USD10. Dos slots lógicos no reservan capacidad Lambda. No se han
comprobado todavía OCR/IA reales en la cuenta. Versiones/BOM son los de los manifiestos
vigentes, no una instalación nueva; el worker incorpora solo las dependencias del
plan002. Las observaciones históricas anteriores no acreditan ejecución de002.
