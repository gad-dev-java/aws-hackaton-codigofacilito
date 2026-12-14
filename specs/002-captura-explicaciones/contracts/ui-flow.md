# Interfaz accesible: Captura y explicaciones

Diseño002, 2026-12-13. Complementa el [diseño del MVP](../../../docs/diseno-pantallas.md)
y conserva el recorrido001. No añade una interfaz de administración de IA.

## Rutas y selección

Reutilizar `/preparar` para el selector y añadir `/procesando` para carga/seguimiento.
Las rutas de preguntas, revisión, resultado, recuperación y avance no disponible
son las de001. Ninguna ruta o consulta contiene token o URL firmada.

Inicio agrega «Subir el formulario» junto a ejemplo/retomar. Explicar que solo se
admite el formulario ficticio de taller/v1 y ofrecer la plantilla pública en blanco.
Si hay una sesión activa, conservarla. Antes de sustituir documento, resolver
borradores/intenciones con las opciones de001; no descartar texto por una carga fallida.

Selector nativo con label y accept=.jpg,.jpeg,.png,.pdf. Mostrar nombre/tamaño como
texto escapado y acciones «Cambiar archivo», «Analizar formulario» y «Usar el ejemplo».
Indicar 5MiB (5 242 880bytes), PDF de una página sin contraseña, impreso en español,
página completa y datos ficticios. El navegador orienta; el backend decide aceptación.
Error asociado por aria-describedby/aria-invalid, con foco al control una sola vez.
File y borradores permanecen en memoria; no guardar binario/respuestas en localStorage.
Crear UPLOAD solo por acción explícita si falta sesión; guardar credencial antes de
continuar. No crear ni reenviar automáticamente ante una respuesta perdida.

## Carga y procesamiento

Una intención congelada por autorización y bloqueo de doble clic mientras está en
vuelo. Tras201, enviar FormData sin Bearer. Usar progreso de bytes únicamente si
HttpClient informa UploadProgress; si no, indicador indeterminado. No simular un
porcentaje calculándolo con tiempo transcurrido.

| Estado real | Presentación |
|---|---|
| Autorización/POST pendiente | «Subiendo archivo» |
| S3 aceptó; DOC AWAITING_UPLOAD/QUEUED | Archivo recibido; reconocimiento pendiente |
| ANALYZING | «Reconociendo el formulario» |
| PREPARING_GUIDE | «Preparando las explicaciones» |
| READY | «Tu formulario está listo» y «Empezar a responder» |
| REJECTED o FAILED | Mensaje y acciones de document.problem |

La persona decide cuándo pasar a preguntas. No avanzar automáticamente al recibir
READY ni mover foco por cada consulta de estado.

GET cada2s desde el fin de la solicitud anterior, solo uno en vuelo. Respetar
pollAfterSeconds/Retry-After. Cancelar al salir, cambiar credencial/documento o iniciar
una mutación. Volver consulta GET; no reenvía el archivo. Tras120s, detener polling
automático y mostrar «Aún no hemos confirmado el resultado», «Consultar de nuevo» y
«Usar el ejemplo». El deadline del servidor es300s; la UI no declara fallo antes.
Errores de red/429/503 mantienen avance y una acción explícita.

La fachada invalida lecturas anteriores por generación de operación: PREPARING puede
cambiar sin aumentar revision. Guards/SessionRecovery llevan PREPARATION a /preparar
si necesita archivo y /procesando si hay documento. Nunca navegar a /responder/null.
Un GET tardío no reactiva una captura invalidada por ejemplo u otra captura.

## Recuperación

REJECTED ofrece cambiar archivo o usar ejemplo. FAILED añade reintentar solo cuando
problem.retryable=true. Firma vencida requiere nueva autorización y explica el
límite de tres intentos. POST incierto consulta GET antes de volver a enviar.
DOCUMENT_CONFLICT conserva File/borradores, consulta el snapshot y pide elección;
no sustituye silenciosamente lo que hizo otra pestaña.

Replay conserva firma y expiración originales, seguido de GET para estado actual.
Reintento de una intención usa misma key/body; intención nueva usa key nueva.
Mantener los errores accesibles y el tratamiento de reintentos de001. No habilitar
guardado/exportación antes de una guía READY correspondiente al documento actual.

## Preguntas y fuentes

Usar guide.items[fieldId] para la explicación; «Ver instrucción original» conserva
un details/summary nativo, texto seguro, página1 y referencia de documento actual.
Nunca innerHTML del modelo. Opciones, obligatoriedad y ejemplos siguen form.fields.
PREPARED identifica el ejemplo; GENERATED la explicación de la captura reconocida.
WAITING/FAILED no muestra fragmentos parciales ni la guía del documento anterior.
Al quedar READY, reutilizar las preguntas, edición, revisión y PDF de001.

## Accesibilidad y privacidad

Reutilizar estilos, tamaño, FocusService y AnnouncementService de001. Verificar teclado,
contraste, zoom200%, texto24px y anchos320/390/768/1280 sin acciones ocultas.
Anunciar cambio de etapa, fallo o READY una vez; no cada poll. Foco al título al
navegar y al control/resumen ante error, sin duplicar anuncio live. Después de usar
el ejemplo o recuperar guía, la persona confirma antes de entrar a preguntas.

No mostrar OCR crudo, policy, URLs firmadas ni errores técnicos de AWS. El recorrido
nuevo requiere prueba manual NVDA durante002: la prueba001 no acredita selector,
procesamiento, recuperación de captura y lectura de sus fuentes.
