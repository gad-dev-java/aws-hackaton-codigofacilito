# PasoClaro: reconocimiento del formulario y explicaciones

Fecha: 2026-12-12. Reglas iniciales definidas para taller-demo/v1.
Complementa [spec 002](../specs/002-captura-explicaciones/spec.md),
[persistencia](modelo-datos-estados.md) y [perfil de demo](../infra/demo-config.yaml).
Los umbrales son decisiones de la aplicación que deberán calibrarse con el corpus;
no representan tasas de precisión ya observadas.

## 1. Entrada y límites

Solo PDF de una página sin contraseña ni XFA, JPG/JPEG o PNG, hasta 5 242 880 bytes.
El MIME, la extensión y el tamaño declarado se contrastan con los bytes reales.
El worker usa la versión S3 vinculada al documento activo.

Textract DetectDocumentText síncrono extrae texto impreso y geometría; los campos se
identifican mediante la plantilla conocida. No se paga AnalyzeDocument/Forms para
descubrir un esquema que ya está definido. El límite propio de 5 MiB y una página
es más acotado que los límites publicados del servicio.
[Límites AWS](https://docs.aws.amazon.com/textract/latest/dg/limits-document.html).

La plantilla debe imprimir título, municipio, identificador taller-demo, versión v1,
las seis etiquetas y las seis instrucciones de origen de la spec. El PDF descargado
mantendrá esos textos y su identidad; no se reconstruye el diseño desde la fotografía.

## 2. Reconocimiento determinista

1. Validar bytes, tipo, tamaño y páginas antes de llamar a OCR.
2. Extraer palabras y líneas con Confidence y geometría.
3. Buscar identificador taller-demo y versión v1, título y Villa Ejemplo.
4. Localizar las seis etiquetas en orden y asociar cada bloque de instrucción con
   su etiqueta, usando posición y el mapa de la plantilla. Separar las zonas de
   instrucción de las de respuesta: no comparar el texto libre de una respuesta como
   si fuera parte de la instrucción. Si no se pueden separar, solicitar otra captura.
5. Normalizar solo para comparar: Unicode, minúsculas, equivalencia de tildes,
   puntuación y espacios; separar tokens numéricos y normalizar ceros iniciales.
   Conservar horas, negaciones y palabras de obligatoriedad. No corregir por suposición.
6. Exigir correspondencia de tokens con cada instrucción revisada. La comparación
   tolera presentación, saltos de línea y puntuación; no sustituye palabras, cifras
   ni condiciones por similitud semántica.
7. Exigir Confidence >=85 en las palabras utilizadas como identificación, etiquetas
   e instrucciones. Si una parte necesaria no se identifica de forma suficiente,
   solicitar una captura más clara.

La regla inicial exige las seis instrucciones y seis etiquetas. El 85 es una
heurística conservadora; su revisión requiere repetir los positivos y negativos.
No se reduce automáticamente un umbral porque un archivo haya fallado.
Esta verificación reconoce el formato conocido; no prueba autenticidad oficial.

No se importan respuestas ya escritas en el archivo. La extracción que recibe el
modelo se restringe a instrucciones verificadas y configuración revisada. Los espacios
de respuesta, texto adicional, números escritos por una persona y documentos ajenos
no se incluyen en el prompt.

## 3. Clasificación de problemas

| Condición | Documento / código | Acción |
|---|---|---|
| Archivo vacío | REJECTED / EMPTY_FILE | Elegir otro archivo o el ejemplo. |
| Tamaño o tipo no coinciden | REJECTED / FILE_SIZE_MISMATCH, FILE_TOO_LARGE o UNSUPPORTED_FILE_TYPE | Elegir otra entrada. |
| PDF protegido | REJECTED / ENCRYPTED_PDF | Usar PDF de ejemplo o foto de la página. |
| Varias páginas | REJECTED / MULTIPLE_PAGES | Subir una sola página. |
| Identificador, formulario o versión distintos | REJECTED / UNRECOGNIZED_FORM | Elegir el formato v1 o usar ejemplo. |
| Etiquetas/instrucciones incompletas o baja confianza | REJECTED / UNREADABLE_DOCUMENT | Captura más clara de la página completa. |
| Instrucción legible con horarios o condiciones distintos | REJECTED / INCONSISTENT_FORM | Revisar formato y usar la versión admitida. |
| Textract/Bedrock no disponibles o plazo agotado | FAILED / ANALYSIS_FAILED | Reintentar si problem.retryable=true, o usar ejemplo. |
| Resultado de IA inválido tras dos intentos | FAILED / ANALYSIS_FAILED | Usar ejemplo; reintento solo si se identifica una causa recuperable. |

Una baja confianza tiene prioridad sobre afirmar una contradicción: si no se leyó
bien una instrucción, se pide mejorar la imagen. Nunca se interpreta el fallo como
formulario reconocido ni se borran las respuestas previamente confirmadas.

## 4. Entrada y salida de Bedrock

Se usa Converse con amazon.nova-lite-v1:0 en us-east-2, temperatura 0 y maxTokens=1500.
No se usa su capacidad de imagen: OCR y reconocimiento preceden al modelo.
La temperatura baja no garantiza resultados idénticos.

El [prompt versionado](../prompts/guia-formulario-v1.md) recibe un JSON preparado por
el backend con templateId, templateVersion, idioma y seis objetos con fieldId,
instructionId, instructionText, required y opciones. La solicitud completa tiene
un máximo de 12 000 caracteres y nunca incluye respuestas ni credenciales.

El resultado debe cumplir [bedrock-guide.schema.json](../contracts/bedrock-guide.schema.json):
un objeto JSON, seis fieldId diferentes, referencias correctas y explicación breve
por campo. Cada explicación tiene hasta 280 caracteres y 50 palabras. No se admiten
Markdown, HTML, pasos nuevos, campos nuevos ni acciones externas.

La ficha del modelo no anuncia structured outputs nativos; el prompt solicita JSON
y el backend lo analiza y valida. No se confía en un formato garantizado por el modelo.
[Ficha Nova Lite](https://docs.aws.amazon.com/bedrock/latest/userguide/model-card-amazon-nova-lite.html).

## 5. Validación y publicación

- JSON completo, sin texto alrededor, con las propiedades y cardinalidades exactas.
- templateId, versión, idioma e identificadores coinciden con la configuración.
- Cada referencia pertenece a la instrucción del mismo campo.
- Texto plano y límites de longitud/palabras; no se aceptan salidas truncadas
  ni stopReason=max_tokens, tool_use o filtros que impidan una respuesta completa.
- Las opciones, obligatoriedad, validaciones y horarios mostrados proceden del esquema.
  La IA solo produce explicación; no tiene campos para modificarlos.
- Rechazar requisitos externos como documento de identidad, pago, certificado,
  firma o diagnóstico cuando no existen en la fuente.
- El apoyo debe conservar explícitamente que puede omitirse. Los obligatorios no
  pueden presentarse como campos que se pueden dejar sin responder.
- Si se mencionan horarios u opciones, deben corresponder a los valores canónicos.
  Un cambio numérico o una opción inventada invalida la guía.

Estas comprobaciones automáticas detectan fallos concretos, pero no demuestran por
sí solas equivalencia semántica de cualquier paráfrasis. Antes de la demo se revisarán
las seis explicaciones reales contra sus fuentes y se registrará el resultado.
La caché reutiliza esa salida para el mismo formulario/configuración.

Hay como máximo dos invocaciones por generación, compartiendo el mismo contador de
intentos de red y corrección de salida. No se combinan dos reintentos de SDK con otros
dos de aplicación. Tras agotar intentos se informa FAILED; no se devuelve una guía
preparada etiquetada como GENERATED.

«Usar el ejemplo» es una transición explícita de la API: conserva las respuestas,
cambia inputMode a EXAMPLE y devuelve guide.origin=PREPARED.

## 6. Caché y trazabilidad

Clave lógica: templateId + versión + huella de instrucciones/esquema + promptVersion
y su huella + modelId + idioma. La caché genérica no contiene sessionId, documentId
ni respuestas. Al servirla se incorporan las referencias al documento reconocido actual.

Un lease DynamoDB de 120 segundos evita generar simultáneamente la misma guía.
Otro worker espera hasta 10 segundos, consultando cada dos; si no está lista, falla
de forma recuperable sin iniciar una segunda generación. Una lease vencida se puede
reclamar condicionalmente. La publicación verifica dueño y huellas vigentes.

Las claves de guía publicada son inmutables. Modificar instrucciones, versión, prompt
o modelo crea otra clave; no reutiliza silenciosamente una guía anterior.
Durante el smoke test se preparará y revisará la guía del ejemplo para evitar que
la primera demostración dependa de una generación sin comprobar.

Los registros incluyen requestId, estado, duración, modelo, promptVersion,
cacheHit y tokens informados por el servicio. No incluyen texto OCR, instrucciones
recibidas de usuarios, respuestas, audio, firmas ni el cuerpo completo del modelo.

### Actualización de implementación002 — 2026-12-13

La base001 está publicada; el diseño002 se implementa en su rama feature. Prevalecen
us-east-2, cuota Lambda compartida de10 sin reserva en ambas funciones y presupuesto
existente ACCOUNT/USD10. Dos slots lógicos no reservan capacidad Lambda. No se han
comprobado todavía OCR/IA reales en la cuenta. Versiones/BOM son los de los manifiestos
vigentes, no una instalación nueva; el worker incorpora solo las dependencias del
plan002. Las observaciones históricas anteriores no acreditan ejecución de002.
