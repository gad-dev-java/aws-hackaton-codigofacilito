# Evidencia local US1: captura y explicaciones

Fecha: 2026-12-13. Implementación en curso, sin despliegue ni llamadas AWS.

## Autorización y estado inicial (T017/T018)

Comando: Maven local verify con AuthorizeUploadIT y UploadPreparationIT.
Resultado: cinco pruebas de integración aprobadas contra DynamoDB Local;
también pasaron las pruebas unitarias de los módulos del reactor.
Registro privado de ejecución: .local/verification/002-upload-integration.log.

Comprobaciones: reserva atómica de META/DOC/IDEMP/cupo global, firma idéntica
tras replay posterior a su vencimiento, tres autorizaciones por sesión,
competencia por el último cupo global con un solo ganador, conflicto de
documento sin consumo, autorización por propietario antes de replay y
vencimiento de sesión antes de devolver la firma recordada.

Se conservaron respuestas confirmadas, revisión, token y vencimiento original.
GET devuelve PREPARING/PREPARATION, guía vacía y resumen sin claves S3, hashes,
firma ni credenciales. No se permite guardar/exportar mientras espera.
La creación UPLOAD sin documento mantiene campos vacíos y polling de 2 s.

La autorización local usa credenciales ficticias y un dominio .invalid;
no acredita el transporte S3, OCR ni generación real. No hay aún recorrido
captura→guía→PDF, corpus, pruebas de interfaz ni evidencia de nube002.

## Claim, preflight, OCR y perfil (T019–T023)

El reactor completo -Plambda verify pasó, incluidas regresiones001 y
cuatro pruebas DocumentClaimIT con transacciones reales en DynamoDB Local.
Pruebas locales de cabeceras/estructura: PDF revisado, PNG/JPEG, protección,
XFA, multipágina, corrupción, dimensiones y desajuste de tamaño/MIME.
Cuatro pruebas del adaptador Textract con dobles verifican VersionId,
geometría/relaciones, reintentos transitorios acotados, denegación sin
reintento y ausencia de otra llamada OCR al fallar la escritura del análisis.
No se ha invocado Textract real.

El perfil se regeneró con idénticos bytes y se comprobó dentro de common.jar
de ambos ZIP y de los recursos generados Angular. Fuente PDF y cinco hashes
del bundle001 intactos. SHA256 del perfil:
42c18f7ea430ae8950adf79a650e7ae9d9d854f2d04e2c711f1ea827d2dc03e2.
El probe del ZIP real pasó Post/Copy/clave escapada/VersionId/TestEvent.

Cinco pruebas del reconocedor común pasaron con geometría controlada:
seis fuentes, aislamiento del texto de respuesta, baja confianza antes de
contradicción, recorte, ancla duplicada, rotaciones0/90/180/270 y normalización
que conserva negaciones/cifras/orden. Este conjunto no acredita fotografías
ni OCR real; el corpus documental y P05 siguen pendientes.

## Generación y publicación locales (T024–T030)

Validador puro y parser Jackson estricto: JSON completo, propiedades/IDs/orden,
seis referencias, límites de longitud/palabras, opcionalidad, horas y requisitos.
Casos adversarios AI01–AI07 compartidos con Draft2020-12: rechazados por la
aplicación. JSON Schema por sí solo no prueba semántica ni motivo de parada.
AI08 se comprobó con dependencia controlada indisponible.

Caché: leases/publicación por propietario comprobadas con DynamoDB Local.
ContadorBedrock19→20 concurrente admite una sola reserva y conserva contadores
existentes. Converse se probó con puerto controlado, no con AWS; cada llamada
reserva antes de salir, no hay retry interno del cliente. Red y corrección
comparten dos intentos. Espera de caché10s acotada, sin generación de contendiente.
Fallo de persistencia no repite OCR ni Bedrock.

Tres pruebas DocumentProcessorIT usan DynamoDB Local y preflight/reconocimiento
reales de código, con resultados OCR/IA controlados. Comprueban publicación
READY, seis fuentes, conservación de respuestas/revisión/token/expiry/PDF y
descarte de resultado posterior a nueva captura. No son evidencia de Textract real.

Cinco pruebas GuideResolverTest y tres GuideReadinessIT verifican objeto/version/
SHA256/contexto, fuentes de documento actual, fallo cerrado y ninguna guía
preparada presentada como generada. Captura pendiente bloquea guardar/exportar/
descargar. Al recuperar READY se reutiliza el PDF de igual revisión/bundle.
Cambio de guía durante la lectura del PDF se detecta antes de servirlo.

## Corpus disponible y bloqueo de T035

P01/P02/P03/P04/P06: checksum y preflight aprobados. P01/P06 además reconocidos con
geometría controlada obtenida del PDF. P06 contiene texto adversario visible en
la página; no entra a ninguna de las seis fuentes. Su hash está en el manifiesto.
No se ejecutó OCR real de imágenes ni se ha aprobado el corpus AWS.

P05 sigue pendiente: debe ser fotografía real de una hoja ficticia completa.
Se solicitó al usuario imprimir P01 y adjuntar esa fotografía; un render no
sustituye el caso acordado. T035 no se marca. T036/T037 y faseUS2 conservan sus
dependencias pendientes, aunque existen pruebas parciales de componentes.

Verificación de cinco archivos: scripts/VerifyDocumentFixtures.java, con helper
de geometría controlada de tests; no está empaquetada como funcionalidad pública.

## Comprobación de la revisión local actual

Reactor -Plambda verify: 82 pruebas Java, cero fallos/errores/omitidas.
Distribución: {"common-surefire": 13, "api-surefire": 17, "api-failsafe": 22, "worker-surefire": 20, "worker-failsafe": 10}.
Probe del worker ejecutado desde ZIP: PASS.
common.jar, prompt, esquema Bedrock y perfil idénticos entre ambos ZIP: PASS.
Contrato acumulado y recursos Java/Angular del bundle001: PASS.
Pruebas Python específicas002:7 aprobadas; Angular85 y build aprobados.
SAM y cfn-guard: evidencia separada en 002-infraestructura.md.

Avance de tasks.md: 35/66 tareas marcadas tras verificación.
T035/P05 permanece pendiente; no se han ejecutado despliegue ni corpusAWS002.
No hay .specify/extensions.yml: sin hooks after_implement registrados.

## P05 recibido y T035 cerrado

El usuario proporcionó una fotografía real de la hoja ficticia en blanco.
Se conserva byte a byte en tests/fixtures/documents/P05-foto-celular.jpg:
230308bytes, JPEG válido, menor que5MiB y sin bloqueEXIF.
Inspección visual: página completa, seis campos y pie de versión visibles;
sin respuestas ni datos personales. Hash y procedencia en el manifiesto.

Los seis positivos pasan checksum/preflight local. P05 no se ha presentado
como una salida OCR aceptada ni como reconocimientoAWS exitoso.
Se retira el bloqueo por falta de fotografía; T036/T037 pueden continuar.

## T036: recorrido HTTP integrado y corpus controlado

CaptureJourneyIT: servidor real en puerto local aleatorio y java.net.http.HttpClient.
CrearUPLOAD→autorizar→evento→fuentesGENERATED→confirmar seis respuestas→editar→PDF:
PASS. La tabla DynamoDB Local es compartida por API y worker; los repositorios,
preflight, mapeoOCR, reconocimiento, caché, contadorBedrock, validador, publicación
y resolver son reales. AlmacenamientoS3 y clientesTextract/Bedrock controlados.

P06 tiene texto adversario visible. El prompt capturado no contiene ese texto,
respuestas, tokens ni identificadores de sesión/documento. La guía conserva seis
fuentes del documento actual. Los camposAcroForm del PDF tienen nombre corregido
y domicilio; token ajeno no descarga. Expiry original y reserva única conservados;
evento repetido no vuelve a llamar OCR/IA.

PositiveCorpusTest:6 positivos aprobados en preflight y contrato de OCR controlado.
En imágenes la geometría OCR procede de la plantilla revisada: esto NO prueba
reconocimiento visual real de P05/PNG/JPEG. P01/P06 usan geometría del propio PDF.
La aceptación del corpus por serviciosAWS sigue pendiente en las tareas de nube.

Reactor -Plambda verify completo: PASS, incluidas regresiones001.
API solo consume worker/test-jar/SDK adicionales con scope test y exclusiones.
ZIP API sin worker, adaptadorFunctionAWS, Textract ni Bedrock; se conserva el
serverless-web exigido por su adaptadorHTTP001 existente.
Registro: .local/verification/002-full-capture-verify.log.
