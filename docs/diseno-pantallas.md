# PasoClaro: diseño de pantallas e interacción

Fecha: 2026-12-12. Estado: diseño de referencia para los planes técnicos.

Este documento define la presentación y las interacciones del MVP. La definición de
campos, opciones e instrucciones de `taller-demo / v1` permanece en la
[spec 001](../specs/001-formulario-guiado/spec.md). El diseño incluye las tres entregas;
cada plan incorporará únicamente las pantallas y controles de su funcionalidad.

El [contrato de API](contrato-api.md) concreta solicitudes, respuestas, errores y
descargas autorizadas de este recorrido.

## 1. Dirección del diseño

- Una tarea principal y una pregunta por pantalla, con lenguaje cotidiano.
- Interfaz en español, preparada primero para celular y adaptable a escritorio.
- Contenido central sin publicidad, paneles de métricas, chat lateral ni navegación
  que compita con el formulario.
- Nombre PasoClaro, identificación del formulario y aviso de datos ficticios visibles.
- Ayudas escritas disponibles durante todo el recorrido; la voz se incorpora en 003.
- Guardado, análisis y generación comunican estados reales. La aplicación solo anuncia
  un resultado después de recibir confirmación del servicio correspondiente.

## 2. Sistema visual

La apariencia inicial es clara, con fondos suaves, texto oscuro y verde como color de
acción. La vista previa adapta sus colores a la apariencia del entorno. La aplicación
ofrecerá además un control explícito de alto contraste.

| Elemento | Decisión inicial |
|---|---|
| Tipografía | Fuente sans serif del sistema, sin descargar fuentes externas. |
| Texto principal | 20 px, interlineado 1,5 y alineación a la izquierda. |
| Títulos | 28–32 px según el ancho; jerarquía mediante tamaño y espacio. |
| Tamaños de lectura | Estándar 20 px, Grande 22 px y Muy grande 24 px; se conserva el zoom del navegador. |
| Fondo | `#F5F8F7`; superficie de contenido `#FFFFFF`. |
| Texto | Principal `#132D2B`; secundario `#405D58`. |
| Acción principal | Fondo `#145F56` con texto `#FFFFFF`. |
| Límites de controles | `#6B817B` sobre blanco. |
| Error | Texto `#A22622`, mensaje escrito e icono o etiqueta; fondo suave `#FFF0EE`. |
| Confirmación | Texto `#235843` acompañado por «Guardado»; fondo suave `#E9F4EE`. |
| Foco | Contorno visible de 3 px, separado del control, en `#005FCC`. |
| Alto contraste | Fondo blanco, texto y límites negros, acción negra con texto blanco; foco azul. |
| Botones | Alto mínimo de 48 px, texto visible y separación mínima de 8 px. |
| Opciones | Radio buttons nativos con toda su etiqueta seleccionable y área mínima de 48 px. |
| Formas | Bordes redondeados moderados, sombra discreta y separación clara entre bloques. |

Objetivos de contraste del diseño: al menos 4,5:1 para texto y 3:1 para límites de
controles y foco frente al fondo adyacente. Cada estado y cada alternativa de apariencia
se comprobarán durante la implementación.

## 3. Estructura común y adaptación

Cabecera: marca PasoClaro, selector «Tamaño del texto» y botón «Alto contraste» con
estado anunciado. Las preferencias se conservan en el mismo navegador y no incluyen
respuestas del formulario.

En escritorio, un indicador lateral muestra las etapas Preparar, Responder, Revisar
y Descargar. Es informativo y no permite saltarse validaciones. El área principal
mantiene un ancho de lectura de hasta 720 px. En celular, las etapas se convierten en
un indicador textual compacto encima del contenido. Las acciones quedan al final del
contenido, sin barras fijas que oculten preguntas, errores o el teclado virtual.

El diseño debe funcionar desde 320 px de ancho, con texto ampliado y sin desplazamiento
horizontal. Cabecera, controles de ayuda y botones se apilan cuando falta espacio.
Las opciones largas se distribuyen en varias líneas y no usan puntos suspensivos.

## 4. Recorrido y pantallas por entrega

```mermaid
flowchart TD
    I[Inicio] --> P[Preparación: ejemplo]
    I --> C[Preparación: captura]
    I --> R[Retomar sesión vigente]
    P --> A[Asistente: seis preguntas]
    C --> X[Procesamiento]
    X --> A
    R --> A
    A --> V[Confirmación de dictado dentro del campo]
    V --> A
    A --> RE[Revisión]
    RE -->|Editar un campo| A
    RE --> F[Resultado y descarga]
```

| Pantalla o estado | Entrega | Objetivo |
|---|---|---|
| Inicio | 001; añade captura en 002 | Elegir el ejemplo o retomar; posteriormente subir el formato admitido. |
| Preparación | 001; añade selección de archivo en 002 | Confirmar qué se completará y cómo empezar. |
| Procesamiento | 002 | Comunicar carga, reconocimiento y preparación de la guía. |
| Asistente | 001; explicaciones de 002 y voz de 003 | Responder una pregunta, comprenderla y guardar. |
| Confirmación de dictado | 003, dentro del asistente | Revisar y confirmar el borrador reconocido. |
| Revisión | 001; escucha opcional en 003 | Comprobar las seis respuestas y corregirlas. |
| Resultado | 001 | Descargar el PDF de la revisión confirmada. |
| Recuperación, vencimiento y borrado | Transversales | Explicar qué se conserva y ofrecer una siguiente acción concreta. |

Los controles de captura y voz se muestran al incorporar sus entregas. Las pantallas
de 001 permiten completar todo el recorrido escrito sobre el ejemplo preparado.

## 5. Inicio

- Título: «Completa tu formulario, paso a paso».
- Explicación: «Te ayudamos a entender cada pregunta, revisar tus respuestas y preparar
  un PDF de prueba».
- Identificación: «Talleres municipales de Villa Ejemplo · Formulario de prueba».
- Acción principal: «Abrir ejemplo».
- Acción secundaria de 002: «Subir mi formulario», acompañada de «Solo el formato
  de talleres de Villa Ejemplo, versión v1».
- Si hay una sesión local vigente, se muestra «Tienes un avance guardado» y «Retomar
  mi avance». La vigencia se comprueba antes de recuperar respuestas.
- Aviso: utilizar nombre y domicilio inventados. La simulación no envía inscripciones.
- Si hay progreso previo, iniciar un ejemplo nuevo solicita decidir si se conserva
  o se borra; no reemplaza silenciosamente la sesión recuperable.

## 6. Preparación y captura

Modo ejemplo (001): presenta el título, seis preguntas, cinco obligatorias y una opcional;
explica que se podrá volver y corregir. Acción principal: «Empezar a responder».
Crear la sesión informa «Preparando el ejemplo…»; si falla, ofrece «Reintentar» y «Volver».

Modo archivo (002): muestra «Sube el formulario de prueba» y un selector nativo de
archivo. Arrastrar un archivo es una ayuda adicional, nunca el único mecanismo.

- Formatos visibles: JPG/JPEG, PNG y PDF de una página, hasta 5 MB.
- Indicar texto impreso en español, PDF sin contraseña y página completa y legible.
- Mostrar nombre y tamaño del archivo seleccionado y permitir «Cambiar archivo».
- La acción «Analizar formulario» comprueba las restricciones y comienza la carga.
- Ofrecer «Usar el ejemplo» si la persona no tiene el formato.
- Mostrar los mensajes junto al selector y conservar el archivo seleccionado cuando
  el error permita reintentar. Un archivo ajeno al formato requiere elegir otro.

## 7. Procesamiento

Tres estados ordenados: «Subiendo archivo», «Reconociendo el formulario» y «Preparando
las explicaciones». Cada estado muestra Pendiente, En curso o Completado de acuerdo con
el backend. No se presentan porcentajes calculados por tiempo ni una espera garantizada.

Cuando la guía está lista, se muestra «Tu formulario está listo» y el botón «Empezar
a responder». La persona decide cuándo avanzar. Un fallo informa la etapa afectada y
ofrece reintentar, cambiar el archivo o usar el ejemplo conservando respuestas confirmadas.

## 8. Asistente: una pregunta por pantalla

Orden visual y de lectura:

1. «Pregunta N de 6», etapa actual y progreso anunciado.
2. Etiqueta de la pregunta y texto «Obligatorio» u «Opcional».
3. Explicación sencilla y ejemplo ficticio.
4. Entrada de texto o grupo de opciones con etiqueta y descripción asociadas.
5. Error del campo, cuando exista, y estado del guardado.
6. Desplegable «Ver instrucción original», con su referencia de origen.
7. En 003, controles explícitos de lectura y dictado para campos de texto.
8. Acción «Guardar y continuar»; en apoyo, también «Omitir y continuar»; «Anterior»
   permite volver a la pregunta previa. La última pregunta lleva a Revisión.

Los textos, ejemplos y catálogos son los de la spec 001. Los radio buttons se presentan
en columna, sin preselección. El grupo tiene una leyenda; los campos de texto tienen una
etiqueta visible. Un placeholder no sustituye esa etiqueta ni el ejemplo.

Escribir o seleccionar crea un borrador. «Guardar y continuar» valida, muestra
«Guardando…», evita envíos duplicados y avanza tras la confirmación. Si falla, conserva
el borrador y permite «Reintentar guardado». No se anuncia «Guardado» antes de confirmar.

Volver a otra pregunta conserva borradores en la página y las respuestas confirmadas
en la sesión. Al reabrir se recupera el avance confirmado. Una modificación pendiente
ofrece «Descartar cambios» para volver al valor confirmado; para un campo aún sin
respuesta confirmada, descartar deja el campo vacío. La exportación exige guardar o
descartar cualquier modificación pendiente.

## 9. Lectura y confirmación de dictado (003)

«Escuchar pregunta» inicia la lectura. Se muestran «Detener lectura» y, una vez detenida
o terminada, «Repetir lectura». Cambiar de campo detiene el audio. No hay reproducción
automática al abrir una pantalla.

«Dictar respuesta» aparece en nombre y domicilio, que admiten texto libre. Las selecciones
permanecen como grupos de opciones accesibles con ratón, tacto y teclado.

El dictado sigue esta secuencia:

1. Solicitar permiso de micrófono después de la acción de la persona.
2. Detener una lectura activa y anunciar «Escuchando…» junto a «Detener dictado».
3. Al detener, mostrar «Revisa lo que entendimos» dentro del campo, conservando la
   etiqueta de la pregunta y el contexto.
4. Mostrar el borrador en una entrada editable. Acciones: «Guardar esta respuesta»,
   «Volver a dictar», «Escribir en su lugar» y «Cancelar dictado».
5. Guardar únicamente después de confirmar y validar. Cancelar conserva el valor
   confirmado anterior. Un resultado tardío no se aplica a otro campo.

El panel de confirmación ocupa el área del campo y no crea una ventana emergente.
La revisión incluye «Escuchar lo reconocido». Una falla de voz conserva la alternativa
escrita y un mensaje con la acción para continuar.

## 10. Revisión

- Título: «Revisa tus respuestas».
- Seis filas con etiqueta, valor y botón «Editar» cuyo nombre accesible incluye el campo.
- El apoyo omitido aparece como «No indicado». Las selecciones muestran sus etiquetas,
  nunca sus identificadores internos.
- Editar abre esa pregunta en modo edición y conserva las demás respuestas.
  «Guardar cambios» vuelve a Revisión tras confirmar; «Cancelar edición» descarta el
  borrador de esa edición. El foco vuelve al botón Editar del campo correspondiente.
- Un valor requerido ausente o inválido se identifica en la fila y en un resumen de
  errores con enlaces a las preguntas afectadas.
- Acción principal: «Generar PDF de prueba». La acción valida el conjunto y genera el
  documento; los fallos dejan la revisión visible y permiten reintentar.
- Durante la generación se muestra «Preparando tu PDF…», sin permitir duplicar la solicitud.
- Acciones secundarias: volver al formulario y «Borrar mi avance».

## 11. Resultado

- Título: «Tu documento de prueba está listo».
- Acción principal: «Descargar PDF» mediante una solicitud a la API autorizada por la sesión.
- Mantener el resumen accesible dentro de la web como alternativa al documento.
- «Revisar o corregir respuestas» vuelve a Revisión. Una modificación confirmada
  requiere una nueva exportación para mostrar el documento actualizado.
- Si falla la descarga con sesión vigente, «Reintentar descarga» solicita otra vez
  la ruta autorizada. Si cambió la revisión, vuelve a Revisión para generar el PDF
  actualizado sin exigir responder todo de nuevo.
- «Borrar mi avance» revoca la sesión. El documento descargado en el dispositivo queda
  bajo control de la persona; el mensaje no promete borrarlo del dispositivo.
- Se recuerda que el resultado es una inscripción simulada, sin envío externo.

## 12. Recuperación y acciones sensibles

| Situación | Mensaje o estado | Siguiente acción |
|---|---|---|
| Error de validación | Mensaje concreto de la spec 001, asociado al campo. | Corregir y volver a guardar. |
| Fallo al guardar | «No pudimos guardar esta respuesta. Sigue aquí para reintentar». | Reintentar o volver al valor confirmado; conservar el borrador. |
| Sin conexión | «Necesitas conexión para guardar. Tu respuesta sigue en esta pantalla». | Recuperar conexión y reintentar. |
| Archivo borroso o cortado | «Necesitamos una imagen más clara de la página completa». | Elegir otro archivo o usar el ejemplo. |
| Documento no reconocido | «Este documento no coincide con el formulario de talleres de Villa Ejemplo, versión v1». | Elegir el formato admitido o usar el ejemplo. |
| Falla de procesamiento | Explicar qué etapa no terminó. | Reintentar sin borrar respuestas confirmadas. |
| Micrófono sin permiso | «Puedes escribir tu respuesta o permitir el micrófono desde tu navegador». | Escribir; la app no abre ajustes del dispositivo. |
| Audio o dictado no disponible | Explicar que la voz no está disponible en ese momento. | Reintentar o continuar por escrito. |
| Sesión vencida o revocada | «Este avance ya no está disponible». | Empezar un nuevo ejemplo; no mostrar respuestas ni enlaces del anterior. |
| Sesión sin derecho de acceso | «No se puede abrir este avance». | Volver al inicio; no revelar si existe una sesión ajena. |
| Error al generar o descargar | Conservar el resumen y explicar la acción que falló. | Reintentar sin volver a completar el formulario. |

«Borrar mi avance» abre una confirmación en la propia pantalla con «Conservar mi avance»
y «Sí, borrar mi avance». Solo tras confirmar se solicita la revocación. Durante la
solicitud se evita enviarla de nuevo. Un fallo no anuncia un borrado completado.
Al terminar se informa que la sesión quedó revocada y la limpieza de archivos se realiza
según la política del backend; no se promete eliminación física instantánea.

## 13. Foco, anuncios y teclado

- El documento usa `lang="es"`, regiones semánticas, un título principal y jerarquía
  de encabezados. Incluye «Saltar al contenido» como primer enlace de la aplicación.
- Al cambiar de pantalla o pregunta, el foco se dirige al encabezado del contenido y
  se anuncia el progreso. En Angular se usará un destino programático sin añadirlo al
  orden normal de tabulación. No se mueve el foco por cada carácter ni por resultados parciales.
- Al fallar una validación, el foco vuelve al primer campo inválido. El mensaje se
  relaciona mediante descripción accesible y el control indica su estado inválido.
- Los estados de guardado y procesamiento usan anuncios cortos y moderados; los
  errores que requieren actuar se anuncian una vez. No se anuncia cada segundo.
- Los radio buttons mantienen el comportamiento nativo de tabulación y flechas.
- Todos los controles incluyen texto visible; los iconos son complementarios.
- Las animaciones son prescindibles y respetan la preferencia de movimiento reducido.
- El teclado virtual y los controles del navegador no deben quedar cubiertos por capas fijas.

## 14. Comprobación del diseño durante la implementación

1. Completar seis preguntas y descargar con ratón o tacto, con apoyo elegido y omitido.
2. Completar el mismo recorrido solo con teclado y comprobarlo con lector de pantalla.
3. Revisar anchos de 320, 390, 768 y 1280 px, texto a 24 px y zoom del navegador al 200%.
4. Introducir errores de longitud, catálogo y caracteres y corregirlos sin perder otras respuestas.
5. Editar desde Revisión, guardar y cancelar; verificar regreso y foco al campo correcto.
6. Simular fallo al guardar y reabrir una sesión vigente: distinguir borrador local de avance confirmado.
7. Comprobar captura incorrecta, voz no disponible, sesión vencida, borrado, fallo de descarga y PDF de una revisión anterior.
8. Comprobar contraste de texto, controles y foco en cada estado y apariencia implementada.

Esta es una definición de diseño. La vista previa de conversación simula navegación,
guardado, análisis, voz y descarga; no captura audio, no llama a AWS y no genera el PDF.
Las pruebas de integración y accesibilidad de la aplicación se ejecutarán al implementarla.

## 15. Revisión de la vista previa

El 2026-12-12 se comprobaron las interacciones de la vista previa en un navegador:
22 comprobaciones satisfactorias, incluidas completar las seis preguntas, omitir el
apoyo, editar conservando el turno, regresar al botón Editar correspondiente, corregir
y cancelar un dictado simulado y recuperar errores de guardado y de sesión.

Se revisaron doce vistas en anchos de 320, 390, 768 y 1100 px con texto de 24 px,
sin desbordamiento horizontal. Los catorce pares de colores revisados de la paleta
clara y oscura superan los objetivos de contraste definidos. Se inspeccionó además
la disposición de escritorio y celular. Esta revisión corresponde a la vista de
diseño; la prueba con lector de pantalla, la generación del PDF y las integraciones
AWS de la aplicación permanecen para la implementación.
