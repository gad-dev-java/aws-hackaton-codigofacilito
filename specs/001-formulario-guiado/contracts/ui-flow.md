# Contrato UI: recorrido escrito

Se aplica el [diseño de pantallas](../../../docs/diseno-pantallas.md).
No se muestran carga, lectura en voz o micrófono en 001. Seleccionar un apoyo para
el taller ficticio no cambia las capacidades disponibles de la aplicación.

## Rutas y condiciones

| Ruta Angular | Entrada / acciones | Salida y foco |
|---|---|---|
| / | Presentación, aviso de datos ficticios, comenzar ejemplo o retomar. | Preparación o recuperación. |
| /preparar | Muestra taller-demo/v1 y seis preguntas; POST /sessions al comenzar. No crear sesiones por solo abrir la ruta. | Guardar credencial antes de navegar al primer campo. |
| /retomar | GET con credencial del mismo navegador. No recrear sesión al fallar red. | Paso calculado por servidor, revisión/resultado o avance no disponible. |
| /responder/:fieldId | Una pregunta, etiqueta, ayuda, original desplegable, validación, guardar/omitir, volver. | Tras 200, siguiente paso; al editar desde revisión, volver a Editar del campo. |
| /revision | Seis etiquetas y valores confirmados; Editar; descartar/guardar pendientes antes de finalizar. | POST export con revisión actual y confirmación explícita → resultado. |
| /resultado | Resumen consultable y descarga Blob autenticada; editar o borrar progreso. | Editar invalida export anterior al confirmar; descarga sin abandonar la SPA. |
| /avance-no-disponible | Mensaje sin datos para acceso vencido/revocado/no recuperable. | Comenzar otro ejemplo con credencial nueva. |

fieldId debe pertenecer al catálogo; una ruta directa no salta validaciones.
Guards facilitan navegación, pero el backend autoriza cada petición.
Las URLs no incluyen token, respuestas ni valores del formulario.

## Estado del cliente

| Estado | Persistencia y significado |
|---|---|
| SessionAccess | localStorage: solo sessionId, token, expiresAt. Una sesión recuperable por origen/navegador. |
| ConfirmedSnapshot | Memoria; autoridad del último snapshot confirmado de API. |
| Drafts | Memoria por fieldId; texto/selección todavía sin confirmar. Nunca se anuncia como guardado. |
| PendingIntent | Memoria: UUID, método, ruta y JSON inmutables hasta resolver el resultado de una mutación. |
| CommandState | idle, saving, exporting, deleting, failed. Una sola mutación en vuelo. |
| ReturnTarget | Recorrido normal o revisión + campo que se estaba editando; no se persiste en backend. |

SessionFacade expone signals/computed de solo lectura. Reactive Forms tipados
validan de forma síncrona. Las respuestas HTTP, setErrors y cambios programáticos
deben notificar la UI zoneless. No se guarda desde validadores ni por cada tecla.

Al cerrar, solo se garantiza lo confirmado por el servidor. Si una respuesta HTTP
se perdió después de la escritura, GET al reabrir puede revelar ese valor ya
confirmado; no se reconstruye ni reenvía un borrador inventado.
Si falla localStorage, informar antes de depender de recuperación tras el cierre.
Usar siempre el mismo origen, incluido esquema/host/puerto.

Si ya hay credencial al comenzar otra inscripción, ofrecer continuar la existente
o borrar el progreso explícitamente. No sobrescribir el acceso anterior antes de
confirmar DELETE. Para un fallo de creación sin respuesta no hay retry automático:
la persona puede iniciar un nuevo intento avisado.

## Guardado y conflictos

1. Guardar valida la entrada cruda y normalizada; si falla, asocia y anuncia el error.
2. Congelar intención con expectedRevision vigente; bloquear doble clic.
3. Mostrar Guardando. El borrador permanece hasta recibir confirmación.
4. Tras 200, sustituir snapshot y limpiar solo el borrador de esa intención; anunciar
   Guardado y avanzar. Omitir apoyo envía null, no cadena vacía.
5. Si se pierde la respuesta, conservar exactamente clave/ruta/JSON para reintentar.
   No cancelar una escritura porque cambie una suscripción ni generar una nueva clave.
6. Idempotency-Replayed=true obliga a GET antes de seguir, conservando borradores
   ajenos a la intención. Ignorar lecturas antiguas iniciadas antes de una mutación.
7. REVISION_CONFLICT: GET reciente; conservar borrador y ofrecer usar valor guardado
   o confirmar el cambio sobre la nueva revisión con otra intención. Nunca sobreescribir
   automáticamente el cambio de otra pestaña.

Un error 422 mantiene el último valor confirmado y el borrador editable. 429 de
REQUEST_RATE o 503 retryable respeta Retry-After y requiere reintento visible;
cuota SESSION/DEMO agotada informa sin bucle de reintentos. REQUEST_IN_PROGRESS
mantiene la misma intención. 410 limpia acceso local y muestra nueva inscripción.
401/404 no revelan valores. Un error de red no borra una sesión válida.

Volver con cambios muestra decisión accesible dentro de la pantalla: seguir
editando, guardar o descartar y continuar. No se permite exportar mientras haya
borradores pendientes. El backend no puede conocer esa condición del navegador.

## Descarga y acceso HTTP

El interceptor interpreta URL y compara origen y segmentos de /api/v1 exactamente;
no basta startsWith textual. Solo añade Bearer a la API configurada y excluye crear
sesión. CORS permite origen exacto, Authorization, Content-Type e Idempotency-Key;
expone X-Request-Id, Idempotency-Replayed, Retry-After y Content-Disposition.

GET del downloadPath relativo usa HttpClient responseType blob y Authorization.
Comprobar application/pdf, tamaño ≤2 MiB y cuerpo no vacío; nombre de archivo fijo
seguro. Crear URL de objeto después del éxito, facilitar descarga y revocarla cuando
termine su uso. No hacer navegación anónima a la ruta ni guardar tokens en enlaces.
Si llega Problem JSON como Blob, leerlo e interpretarlo; si falla, usar mensaje
seguro de respaldo para gateway/red y conservar la revisión.

## Accesibilidad verificable

Controles nativos con label o fieldset/legend; sin opciones preseleccionadas.
Pregunta principal en h1 con tabindex=-1, foco tras renderizar el nuevo paso.
Errores vinculados con aria-describedby y aria-invalid; foco en el primer control
inválido al intentar continuar. Un solo anuncio por pregunta, guardado/error o
progreso; no duplicarlo simultáneamente con LiveAnnouncer y otra región live.

Editar desde revisión vuelve al botón Editar correspondiente al guardar o cancelar.
En confirmación de borrado, Cancelar conserva foco/avance y confirmar revoca antes
de limpiar la credencial. Botones grandes, foco visible, contraste y texto 20/22/24 px;
probar 320/390/768/1280 px y zoom 200%, sin depender del hover.

Inspeccionar paste/drop/beforeinput para rechazar controles de la entrada cruda:
input type=text puede quitar saltos de línea antes de que el validador vea el valor.
El backend siempre repite la validación; el navegador no constituye la barrera final.
