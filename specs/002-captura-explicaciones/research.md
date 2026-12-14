# Research: Captura y explicaciones

Fecha de investigación: 2026-12-13. Fuente de intención: spec002 y sus documentos
compartidos; implementación001 y manifiestos son la base técnica. Investigación
documental y de código: no se invocaron servicios AWS ni se probó aún el worker.
No quedan NEEDS CLARIFICATION de diseño. Las verificaciones de cuenta y calidad
de OCR/IA se ejecutarán durante implementación y pueden impedir publicar.

## R01. Región, modelo y cuota

**Decision**: mantener us-east-2 y `amazon.nova-lite-v1:0` directo con Converse,
on demand regional. Sin inference profile multirregional. Catálogo actual indica
Nova Lite activo y disponible en Ohio. El permiso real exige invocación en preflight.
Temperatura0/maxTokens1500, sin imágenes, herramientas ni modo de razonamiento.
No depender de structured outputs nativos: JSON es una solicitud del prompt y la
aplicación valida el resultado.

**Rationale**: coincide con la región permitida de la cuenta y el alcance de seis
explicaciones. Catálogo publicado no demuestra acceso de esta cuenta.

**Alternatives considered**: us-east-1 o perfil `us.` incumplen la restricción
regional; Nova2 no es una actualización necesaria; un modelo distinto exige nueva
revisión de disponibilidad, costes, salida y contexto de caché.

Fuentes: [ficha Nova Lite](https://docs.aws.amazon.com/bedrock/latest/userguide/model-card-amazon-nova-lite.html),
[disponibilidad regional](https://docs.aws.amazon.com/bedrock/latest/userguide/models-region-compatibility.html).

## R02. Extracción síncrona y validación previa

**Decision**: Textract DetectDocumentText con S3Object Bucket/Name/**Version** del
original vinculado. Producto acepta 5MiB/1p y JPG/JPEG/PNG/PDF, aunque Textract admite
otros tipos/límites. Verificar magic bytes, MIME/extensión, tamaño real, decodificación,
PDF sin contraseña/XFA y una página antes de pagar OCR. No interpretar AcroForm como
respuestas ni confiar solo en extensión/metadata S3.

Imágenes: ImageIO inspecciona cabecera, formato y dimensiones sin materializar un
raster completo; lados≤10000px según límites del servicio. Dimensiones superiores
se clasifican UNREADABLE_DOCUMENT con acción reducir/resubir. No se añade otro
límite de píxeles ajeno al servicio. PDF: límites del servicio de dimensiones (40in/9000pt),
parseo acotado, una página; errores de estructura son entrada no admitida. Cargar
PDFBox desde archivo temporal acotado, sin ejecutar contenido activo ni abrir enlaces.
Borrar temporales en finally; nunca registrar el nombre original o texto extraído.

**Rationale**: el esquema ya es conocido; DetectDocumentText aporta palabras,
confianza y geometría sin pagar descubrimiento de Forms. La versión evita leer un
objeto sobrescrito. Evitar el raster completo limita uso de memoria en1GiB.

**Alternatives considered**: AnalyzeDocument/Forms añade capacidad innecesaria;
Textract asíncrono y notificaciones para varias páginas quedan fuera de alcance;
OCR de navegador no acredita el flujo AWS acordado.

Fuentes: [DetectDocumentText](https://docs.aws.amazon.com/textract/latest/APIReference/API_DetectDocumentText.html),
[S3Object y Version](https://docs.aws.amazon.com/textract/latest/APIReference/API_S3Object.html),
[límites](https://docs.aws.amazon.com/textract/latest/dg/limits-document.html).

## R03. POST firmado desde Java2

**Decision**: mantener FormData/POST del contrato existente. Implementar un firmante
pequeño JCA HmacSHA256 con credenciales temporales del proveedor SDK2; no existe
presignPost en S3Presigner Java2. Exactamente bucket/key/Content-Type/tamaño/204,
fecha, credential y token en policy, expiración mínima entre60s/sesión/credenciales.
Conservar la misma autorización en replay; nunca refrescar fecha bajo la misma clave.

**Rationale**: permite condiciones exactas de longitud y mantiene contrato/frontend.
El gate temprano compara el vector oficial y verifica POST real, error de firma,
tamaño incorrecto, expiración y CORS. No registrar fields/policy/URL.

**Alternatives considered**: presignPutObject no es POST; SDKJava1 o un servicio
auxiliar de firma añaden dependencias/runtime sin necesidad.

Fuentes: [S3Presigner](https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/services/s3/presigner/S3Presigner.html),
[petición AWS de presigned POST](https://github.com/aws/aws-sdk-java-v2/issues/6577),
[policy POST](https://docs.aws.amazon.com/AmazonS3/latest/userguide/sigv4-HTTPPOSTConstructPolicy.html),
[vector SigV4](https://docs.aws.amazon.com/AmazonS3/latest/userguide/sigv4-post-example.html).

## R04. Reconocimiento determinista con geometría

**Decision**: crear perfil de reconocimiento versionado desde los textos y geometría
**del PDF revisado**: título impreso, municipio, pie taller-demo/v1, seis etiquetas,
seis instrucciones y rectángulos de respuesta. No comparar el título de metadata
con un título visual diferente: el PDF001 imprime «PasoClaro · Inscripción de prueba»
y «Talleres municipales de Villa Ejemplo». Generación del perfil es tooling explícito,
no aprendizaje automático de reglas desde uploads.

Identificar anclas y etiquetas en orden; registrar el plano con geometría de palabras
/polígonos y separación local de cada etiqueta/instrucción/área de respuesta.
Orientación de90/180/270° se transforma si es inequívoca. Una sola correspondencia
coherente es condición de aceptación. No exigir coordenadas absolutas de una foto
ni aceptar candidatos ambiguos por simple presencia de palabras en cualquier lugar.
La tolerancia inicial de registro es una altura de línea canónica; si mezcla zonas
se pide otra captura. Perfil y corpus fijan su valor numérico al generar el recurso
según la altura medida del PDF, sin reducir confianza ni inventar texto.

Cada palabra usada debe tener confianza≥85. Comparar tokens normalizados exactos:
NFKD para comparación/tildes, minúsculas, espacios y puntuación; conservar secuencia
de palabras, negaciones y cifras (segmentar secuencias numéricas y quitar ceros
iniciales). Sin fuzzy match ni equivalencia semántica para reconocer instrucciones.
Conservar texto/IDs/bounding boxes originales aparte de los tokens normalizados.
La igualdad se exige por instrucción, no un conjunto desordenado de palabras.

**Rationale**: impide que un cambio de horario/obligatoriedad pase como v1 y que
texto en una respuesta complete una instrucción recortada. Confianza insuficiente
precede a declarar contradicción. Si no se distingue el origen, rechazar con acción
concreta. Que los umbrales sean conservadores no implica precisión ya demostrada.

**Alternatives considered**: pedir a Bedrock identificar/validar el formulario mezcla
contenido no confiable con reglas. Extraer todo el texto sin geometría podría enviar
respuestas ficticias o instrucciones insertadas al prompt. No se incorpora OpenCV
ni un rectificador de fotografías arbitrarias para esta demo.

Fuentes: reglas [OCR del proyecto](../../docs/ocr-ia.md),
[geometría Textract](https://docs.aws.amazon.com/textract/latest/dg/text-location.html),
[Block](https://docs.aws.amazon.com/textract/latest/APIReference/API_Block.html).

## R05. Guía con fuentes y validación de salida

**Decision**: prompt versionado recibe solo seis instrucciones verificadas y
configuración revisada; ninguna respuesta/archivo/token/sessionId. Parser JSON
estricto, un objeto completo, propiedades exactas, IDs y orden únicos, idioma/es,
seis referencias correctas, texto plano≤280 caracteres y≤50 palabras/campo.
Rechazar stopReason de truncado/filtro/tool_use y cualquier respuesta parcial.
Límite12000 caracteres comprende prompt de sistema y JSON de usuario serializados.

Opcionalidad debe ser explícita en apoyo; obligatorios no pueden presentarse como
omitibles. Validadores detectan requisitos externos (DNI/documento de identidad,
pago, certificado, firma, diagnóstico), cifras/horas no canónicas y opciones
inventadas; texto de reglas y opciones mostrado en UI proviene siempre del esquema.
Dos intentos totales comparten red/corrección, SDK automático1; cada invocación,
incluso fallida o incierta, reserva el contador global antes de salir.

**Rationale**: las comprobaciones específicas y la separación de reglas reducen
fallos verificables. No prueban equivalencia semántica de cualquier paráfrasis:
revisar manualmente las seis explicaciones **reales** del contexto de demo contra
sus fuentes, registrar huella/veredicto y precalentar esa caché antes de publicar.
Si cambia prompt/modelo/instrucciones se repite revisión. No se inventa una salida
PREPARED presentada como GENERATED ni se añade un panel de moderación al MVP.

**Alternatives considered**: ejecutar un segundo LLM como juez aumenta llamadas y
no prueba corrección; regex aisladas no son garantía semántica. Resultado inválido
no se publica; ejemplo es transición explícita y trazable a PREPARED.

Fuentes locales: [prompt](../../prompts/guia-formulario-v1.md),
[esquema](../../contracts/bedrock-guide.schema.json), [reglasOCR/IA](../../docs/ocr-ia.md).

## R06. Caché genérica y límites

**Decision**: contextHash SHA256 de schema/instrucciones/perfilOCR, prompt completo y
versión, esquema de salida, modelo, región, idioma y parámetros de generación.
Clave CACHE#GUIDE por ese contexto; objeto guides/<contextHash>/<sha256>.json.
Sin IDs/respuestas/OCR de sesión. Al servir, añadir fuentes verificadas del documento
actual, nunca las de otra sesión. Lease120s con propietario, espera de otro worker
máxima10s (cada2s); sin segunda generación si la lease aún está ocupada.

**Rationale**: reutilización barata de una guía revisada para el formato conocido;
modelo/prompt distintos no recuperan contenido incompatible. Publicación atómica
condicionada por dueño/contexto; objeto y referencia inmutables/hash verificado.
Un documento invalidado no publica en sesión, aunque su guía genérica válida puede
reutilizarse para otra captura reconocida. Revocar no borra esa caché compartida.

**Alternatives considered**: caché por sessionId duplica costes; caché que incluya
fuentes del documento puede filtrar referencias; no se añade ElastiCache.

## R07. Eventos, leases y deadlines

**Decision**: primer evento válido vincula versión S3 por CAS. Comprobar bucket,
clave decodificada una sola vez, IDs, formato y versión no nula. No ordenar documentos
por sequencer: solo es comparable dentro de una misma clave. Lease documento110s,
función90s, deadline300s. Dos slots Dynamo con lease110s y dueño limitan procesamiento
lógico simultáneo; no son una reserva Lambda. Falta de slot falla recuperablemente.
Asíncrono: MaximumRetryAttempts0, MaximumEventAge120s; aun así se aceptan duplicados.

GET proyecta FAILED tras deadline sin escribir al leer. Reanalizar solo con original
retenido y problema recuperable; ID/clave destino nuevos, CopyObject de versión exacta.
Una respuesta de copy incierta se reconcilia por DOC/metadata destino antes de repetir.
Publicar exige sesión activa, vencimiento/deadline futuros, documento activo y dueño.

**Rationale**: entrega al menos una vez y desorden no alteran la guía nueva ni borran
avance. Eventos repetidos no reconsumen OCR/IA tras resultado confirmado. Interrupción
antes de confirmar un resultado externo puede repetir trabajo; no se promete exactly-once.

**Alternatives considered**: reintentos automáticos ilimitados o resolver último S3
no protegen el documento. Cola/orquestador quedan fuera de este volumen/alcance.

Fuentes: [eventoS3](https://docs.aws.amazon.com/AmazonS3/latest/userguide/notification-content-structure.html),
[reintentos asíncronos](https://docs.aws.amazon.com/lambda/latest/dg/invocation-async-error-handling.html).

## R08. Concurrencia y compatibilidad física

**Decision**: META incorpora stateVersion interno monotónico. CAS de toda escritura
incluye versión esperada, acceso/fecha y sus condiciones específicas. Worker solo
actualiza partes documentales/progreso, nunca answers/revision. updatedAt estricto
mínimo+1ms; Angular además invalida solicitudes antiguas por generación de operación.
No ampliar el contrato HTTP con un contador técnico.

Filas001: stateVersion ausente se lee0 y usa attribute_not_exists; usage documental
faltante se lee0 sin igualar un mapa antiguo a uno enriquecido. Records compartidos
mantienen omisión de opcionales legacy. Pruebas contra DynamoDB Local cargan filas
001 exactas y compiten guardado/exportación con transiciones de documentos.

**Rationale**: hoy CAS no contempla guía/doc y snapshot siempre es EXAMPLE. Las
mutaciones documentales no incrementan revision; reutilizarla sola pierde cambios.
Despliegue con pausa/drenaje evita un escritor001 que no conozca stateVersion.

**Alternatives considered**: incrementar revision por polling/análisis rompe su
semántica pública; guardar el snapshot completo del worker restauraría respuestas viejas.

## R09. Módulo worker y entorno de desarrollo

**Decision**: tercer módulo común al reactor, Spring no web + FunctionInvoker con
Consumer<S3Event>. ZIP clases/recursos raíz y dependencias en lib, MAIN_CLASS explícita.
Gate de invocación raw desde ese ZIP y comprobación de recursos Spring/JSON. No
crear un BOOT-INF ejecutable que Lambda no pueda cargar.

Local no añade emuladorS3 ni credenciales reales: DynamoDB Local existente, objetos
versionados en disco y puertos OCR/IA controlados. Tests internos invocan procesador
con eventos ficticios. Playwright intercepta POST a un host HTTPS .invalid; firmas
locales son fixtures y nunca se presentan como subidas reales. Sin rutas públicas
para inyectar resultados ni modo fake habilitable desde una petición. El perfil
lambda rechaza adaptadores locales. Flujo S3/Textract/Bedrock real requiere nube.

**Rationale**: mantiene ejecución reproducible sin pagar AWS por cada test; diferencia
simulación/real y no añade infraestructura local innecesaria.

**Alternatives considered**: worker→api arrastra web/security/exportación; common
con Spring/AWS rompe su límite. No introducir LocalStack ni SDK duplicado.

Fuente: [adaptadorAWS y layout](https://docs.spring.io/spring-cloud-function/reference/adapters/aws-intro.html).
La página actual describe Function5.1; se usa para el patrón, no como evidencia de
compatibilidad de la versión5.0.6 fijada. La prueba ejecutable es obligatoria.

## R10. Revocación, archivos y recursos privados

**Decision**: extender DELETE de001 a DOC y todas las versiones/marcadores de
uploads/<sessionId>/ y analyses/<sessionId>/, además de exports. Revocar primero,
conservar RevocationMarker y permitir repetir DELETE. Persistir cleanupNotBefore
antes de eliminar dependientes, según la fórmula y CAS del data-model§9; conservarlo
sin prolongarlo en cada DELETE. COMPLETE requiere alcanzar ese instante y verificar
una pasada completa sin residuos; una llegada tardía lo devuelve a PARTIAL sin
reabrir acceso ni ampliar TTL. Worker elimina su versión/evento u objetos huérfanos
cuando es posible. TTL/Lifecycle1día respaldan limpieza parcial; COMPLETE describe
lo observado, no promete impedir que termine una subida ya iniciada.

**Rationale**: una firma POST ya entregada no puede retirarse y puede repetirse hasta
vencer. Revocar protege API inmediatamente, no garantiza borrado físico instantáneo.
Guías genéricas no contienen datos de sesión y se retienen por configuración.

**Alternatives considered**: solo borrar exports deja originales; esperar110s en
un DELETE Lambda25s no es viable. Sin otra tarea periódica: reintento explícito y
lifecycle completan residuos; reportar PARTIAL cuando corresponda.

## R11. SAM sin reemplazar el bucket y artefactos reproducibles

**Decision**: ampliar stack001 existente. Publicador resuelve/valida
ExistingPrivateBucketName desde Outputs/recurso físico, sin valor inventado. Rol,
entorno y permiso del worker construyen referencias desde ese parámetro, evitando
Ref al recurso bucket. NotificationConfiguration se configura en el bucket existente
con DependsOn a Lambda::Permission explícito acotado a SourceArn/SourceAccount.
No añadir Events:S3 duplicado ni custom-resourceLambda. Comprobar change set sin
reemplazo del bucket/tabla y repetir despliegue para probar idempotencia.

SAM y scripts actualizan restricciones de prefijos y CSP/CORS; worker no obtiene
permisos de exportación/voz ni administración. Textract DetectDocumentText requiere
Resource:* en esa acción específica; Bedrock InvokeModel solo ARN regional NovaLite.
API accede a guías y originales para head/copy/limpieza; nunca invoca el modelo.

Manifiesto002 identifica dos ZIP Lambda + web + SAM + verification-tools.zip,
revisión/hashes, prompt/esquema/perfil y common idénticos. CLI, scripts y tests de
validación se implementan/verifican antes del CI final/tag y se ejecutan desde esa
revisión; cambios posteriores de código requieren PR/CI/tag nuevo. Los informes de
resultados posteriores son documentación separada. Assets extraídos del artefacto
CI aprobado y claves inmutables; compatibilidad001 sigue verificable. Pausar/drenar
antes de migrar y habilitar eventos.
EnableDocumentEvents=false mantiene eventos apagados durante el cambio pareado.
El protocolo pausa con lock propio, deshabilita eventos y drena225s antes de CAS
sobre trabajos pendientes, sin modificar respuestas/revisión/TTL/counters. Audita
ambas funciones y publica web antes del change set exclusivo de habilitación.
Recover restaura el mismo candidato002 aprobado; no reactiva un escritor001 que
ignore stateVersion después de002. Una reversión a otro artefacto necesita su
propia comprobación de compatibilidad y no está automatizada por este publicador.

**Rationale**: extender recurso ya creado no permite asignarle nombre físico nuevo.
Las referencias independientes rompen el ciclo de despliegue; los gates verifican
el diseño contra SAM/CloudFormation reales. Presupuesto existente es ACCOUNT/USD10,
no se crea otro ni se reinician contadores.

**Alternatives considered**: bucket nuevo pierde continuidad; una función custom
solo para notificaciones añade operación; reserva2 es incompatible con cuota10 y
la regla de AWS que deja100 sin reservar. Se usa cuota compartida aprobada.

Fuentes: [SAM S3 event](https://docs.aws.amazon.com/serverless-application-model/latest/developerguide/sam-property-function-s3.html),
[configuración notificaciones CloudFormation](https://docs.aws.amazon.com/AWSCloudFormation/latest/TemplateReference/aws-properties-s3-bucket-notificationconfiguration.html),
[concurrencia Lambda](https://docs.aws.amazon.com/lambda/latest/dg/configuration-concurrency.html),
[CORS S3](https://docs.aws.amazon.com/AmazonS3/latest/userguide/ManageCorsUsing.html).

## R12. Evidencia y límites de conclusión

**Decision**: conservar regresión001 y registrar002 por fecha/revisión/entorno:
16 archivos reales, ocho fallos de IA controlados, eventos y transacciones adversas,
revisión de fuentes, smoke privado/público y≥20 muestras de captura con caché separada.
Fotografía P05 de documento de prueba, NVDA y dispositivo real se solicitan durante
implementación si no pueden obtenerse; no se sustituyen por una afirmación de éxito.
No publicar textos OCR de zonas de respuesta en evidencia. Sin métricas inventadas.

**Rationale**: tests de parser con doubles no demuestran OCR real ni permisoBedrock;
una salida guardada solo acredita caché si su generación/revisión real está registrada.

**Alternatives considered**: capturas UI o botones simulados no cierran FR/SC.

### Observación de implementación del gateR09

2026-12-13: package aprobó, pero javac sobre el ZIP no encontró interfacesLambda.
POM FunctionAdapter5.0.6 publica aws-lambda-java-core y serialization como provided;
worker los declara explícitamente (1.4.0/1.4.1) y excluye starter-webflux transitivo.
No cambia el stack; la prueba raw del ZIP verificará conversión S3/VersionId/fechas.
