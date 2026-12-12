# PasoClaro: configuración objetivo de AWS

Fecha: 2026-12-12. Valores definidos en [demo-config.yaml](../infra/demo-config.yaml).
No se han desplegado recursos. Las comprobaciones locales encontraron AWS CLI y SAM
instalados; los dos perfiles necesitan renovar su inicio de sesión. No se pudo
verificar acceso efectivo a modelos, voces ni cuotas.

## 1. Selección

| Elemento | Configuración |
|---|---|
| Región del backend | us-east-1, explícita por proyecto; no cambia la configuración global de la CLI. |
| Entorno y stack | demo / pasoclaro-demo. |
| API | API Gateway HTTP API y Lambda Java 21, x86_64, 1024 MiB, timeout 25 s, concurrencia reservada 5. |
| Worker | Lambda Java 21, x86_64, 1024 MiB, timeout 90 s, concurrencia reservada 2. |
| Inicio y capacidad | Sin provisioned concurrency, SnapStart desactivado y sin VPC para la demo. |
| Base de datos | DynamoDB pasoclaro-sessions, bajo demanda, PK/SK, TTL expiresAt y sin GSI. |
| Archivos | Un bucket privado generado por CloudFormation, SSE-S3, BucketOwnerEnforced y versionado. |
| OCR | Textract DetectDocumentText síncrono para una página. |
| IA | Bedrock Runtime, Converse, amazon.nova-lite-v1:0, on demand dentro de la región. |
| Lectura | Polly Lupe, neural, es-US, MP3 a 24 kHz. |
| Dictado | Transcribe Streaming, es-US, PCM mono de 16 kHz y signed 16-bit little-endian. |
| Web | Amplify Hosting para Angular estático y SPA; backend gestionado con SAM. |
| Observabilidad | CloudWatch, namespace PasoClaro/Demo, logs durante 7 días. |
| Presupuesto | Objetivo USD 10, alertas reales a 50%, 80% y 100%. |

Nova Lite figura con Converse, disponibilidad en us-east-1 y modelo
amazon.nova-lite-v1:0. No ofrece structured outputs nativos en la ficha consultada:
se solicita JSON y se valida en el backend. La selección se adecua a seis
explicaciones breves; no se necesita razonamiento complejo ni contexto amplio.
[Ficha oficial](https://docs.aws.amazon.com/bedrock/latest/userguide/model-card-amazon-nova-lite.html).

Lupe está publicada para es-US en el motor neural, disponible en us-east-1.
[Voces y regiones](https://docs.aws.amazon.com/polly/latest/dg/neural-voices.html).
La disponibilidad publicada no acredita los permisos de esta cuenta.
No se cambia automáticamente a otro modelo, región o motor al fallar el acceso.

## 2. Infraestructura reproducible

SAM será dueño de las dos funciones, HTTP API, tabla, bucket, permisos, eventos S3,
logs y alarmas. Amplify publicará solamente el frontend; no crea otra base de datos,
autenticación ni backend que duplique los recursos acordados.

El perfil YAML es una definición de parámetros. SAM no lo carga automáticamente.
La implementación añadirá el mapeo hacia template.yaml y parámetros de despliegue;
la comprobación de configuración debe detectar diferencias antes de desplegar.
El [README de infraestructura](../infra/README.md) identifica ese mapeo.

- Build Java: Maven Wrapper, Java release 21 y artefactos separados api/worker.
- Build web: Node 24.14.0, npm 11.21.1 y npm ci con lockfile.
- Angular se llamará pasoclaro; salida prevista dist/pasoclaro/browser.
- Amplify conectará la rama main de [gad-dev-java/aws-hackaton-codigofacilito](https://github.com/gad-dev-java/aws-hackaton-codigofacilito)
  y usará un buildspec versionado. URL Git:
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

El build puede preparar artefactos antes de conocer FrontendOrigin. Para publicar
se crea primero el sitio Amplify sin suponer una URL y se pasa su origen real al
stack, o se actualiza CORS antes de habilitar la demo. CORS no utiliza un comodín
para simular que el sitio quedó correctamente autorizado.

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
2. Listar el modelo en us-east-1 y comprobar su disponibilidad/autorización. El listado
   de catálogo por sí solo no prueba una invocación.
3. Confirmar Lupe con engine neural y los permisos de Polly y Transcribe.
4. Comprobar cuotas de concurrencia, OCR, Bedrock y Transcribe. La reserva conjunta
   de 7 requiere que la cuenta pueda mantener además la capacidad no reservada exigida
   por AWS. Si no alcanza, se ajusta expresamente la reserva o cuota antes de desplegar.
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
