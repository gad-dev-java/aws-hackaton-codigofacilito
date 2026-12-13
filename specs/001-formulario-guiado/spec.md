# Feature Specification: Formulario guiado y exportación

**Feature Branch**: `feature/001-formulario-guiado`; directorio `specs/001-formulario-guiado`.

**Created**: 2026-12-12

**Status**: Planned; tasks generated; analysis and implementation pending.

**Input**: User description: "Completar el formulario de ejemplo por escrito, revisar las respuestas, recuperar el avance y descargar el PDF rellenado."

**Plan técnico**: [plan.md](plan.md), con investigación, modelo de datos, contratos
y guía de validación. No representa una implementación ejecutada.

**Tareas**: [tasks.md](tasks.md), pendientes de análisis y ejecución.

**Diseño de interacción**: [Pantallas, acciones y estados](../../docs/diseno-pantallas.md).
La entrega 001 utiliza Inicio, Preparación del ejemplo, Asistente escrito, Revisión,
Resultado y los estados de recuperación. Captura y voz se incorporan en 002 y 003.

## Clarifications

### Session 2026-12-12

- Q: ¿Los tres talleres de demostración ofrecerán los mismos turnos o cada taller tendrá horarios propios? → A: Los tres talleres (Alfabetización digital, Lectura y escritura y Manualidades) ofrecen los mismos turnos: Mañana (09:00–11:00) y Tarde (15:00–17:00). Cambiar de taller conserva un turno válido ya confirmado.
- Q: Para los nombres y domicilios del formulario inicial en español, ¿qué escrituras debemos admitir? → A: Escritura latina y sus acentos para la versión inicial. Se conservan tildes, ñ, ü y nombres como María, François y O’Connor, con una fuente incluida en el proyecto.

## User Scenarios & Testing *(mandatory)*

Esta es la primera entrega funcional de PasoClaro. Su resultado se puede comprobar con
el ejemplo preparado, antes de incorporar carga de documentos y voz. Sus reglas de
sesión, validación, accesibilidad y exportación se reutilizan en las entregas siguientes.

### User Story 1 - Completar, revisar y descargar (Priority: P1)

Como persona con poca experiencia digital, quiero responder una pregunta por pantalla,
comprender los errores y descargar mi inscripción completada.

**Why this priority**: Produce el resultado principal de una inscripción guiada.

**Independent Test**: Abrir el ejemplo de seis campos, responder por escrito, corregir
un valor y comparar el resumen y el PDF con las respuestas confirmadas.

**Acceptance Scenarios**:

1. **Given** el ejemplo abierto, **When** la persona completa los campos obligatorios y
   confirma la revisión, **Then** recibe el PDF rellenado y un resumen dentro de la web.
2. **Given** un campo obligatorio pendiente o inválido, **When** intenta avanzar o
   finalizar, **Then** se identifica el campo y se explica cómo corregirlo.
3. **Given** respuestas ya guardadas, **When** modifica una desde la revisión,
   **Then** conserva las demás y el siguiente PDF refleja la revisión actual.
4. **Given** el recorrido abierto, **When** lo realiza con teclado y lector de pantalla,
   **Then** puede conocer preguntas, opciones, errores y progreso y llegar a la descarga.
5. **Given** los cinco campos obligatorios válidos, **When** omite el apoyo preferido y
   confirma la revisión, **Then** puede descargar el PDF y el apoyo aparece como «No indicado».
6. **Given** una entrada vacía, de longitud inválida o ajena al catálogo del campo,
   **When** intenta guardarla, **Then** se mantiene el último valor confirmado y se
   muestra el mensaje de corrección correspondiente.
7. **Given** un taller y turno confirmados, **When** cambia el taller por otro admitido,
   **Then** conserva el turno y las demás respuestas; el nuevo PDF refleja el cambio.
8. **Given** un apoyo previamente confirmado, **When** elige «Omitir y continuar»,
   **Then** la omisión reemplaza ese valor y revisión y PDF muestran «No indicado».
9. **Given** textos válidos en sus longitudes máximas, **When** descarga el PDF,
   **Then** todos los valores son legibles y completos en una página, sin recortes.

---

### User Story 2 - Interrumpir y recuperar el avance (Priority: P2)

Como persona que necesita pausas, quiero volver desde el mismo navegador y recuperar las
respuestas cuyo guardado se confirmó mientras la sesión siga vigente.

**Why this priority**: Evita repetir la inscripción después de una interrupción.

**Independent Test**: Confirmar varios campos, cerrar la página y retomar desde el mismo
navegador antes de las 24 horas desde la creación de la sesión.

**Acceptance Scenarios**:

1. **Given** una sesión vigente con avance confirmado, **When** se retoma,
   **Then** se recuperan los valores y el último paso guardado.
2. **Given** una interrupción al guardar, **When** no se recibe confirmación de guardado,
   **Then** el valor se mantiene identificado como pendiente y se puede reintentar.
3. **Given** una sesión vencida o revocada, **When** se intenta abrir,
   **Then** se informa de su estado y se puede empezar una nueva inscripción de prueba.
4. **Given** el acceso a una sesión ajena, **When** se intenta consultar o descargar,
   **Then** no se entregan sus respuestas ni su documento.

### Edge Cases

- Campos opcionales vacíos: no impiden continuar si las reglas los permiten.
- Campos con formatos u opciones inválidas: requieren corrección antes de finalizar.
- Volver a un paso: conserva los demás valores confirmados.
- Cambiar una respuesta tras exportar: la exportación siguiente representa los nuevos datos.
- Error al guardar o generar el PDF: mantiene el avance confirmado y permite reintentar.
- Sesión vencida, revocada o sin derecho de acceso: no revela contenido de la inscripción.
- Una entrada formada solo por espacios equivale a una respuesta vacía.
- Un nombre de una sola palabra, con tildes, ñ, guion o apóstrofo es válido si cumple
  las reglas del campo; no se exige una cantidad de nombres o apellidos.
- Un domicilio sin número, por ejemplo «Camino Demo s/n», es válido.
- Las opciones de presentación «Elige una opción» no son respuestas válidas.
- Un apoyo omitido es distinto de seleccionar «No solicito apoyo».
- Los textos fuera del límite se rechazan con un mensaje; no se recortan silenciosamente.
- Los cambios sin guardar se confirman o descartan antes de exportar; un fallo de
  guardado no sustituye el último valor confirmado.

## Requirements *(mandatory)*

### Functional Requirements

Los identificadores son locales a esta funcionalidad; la matriz del MVP los referencia como 001/FR-NNN.

- **FR-001**: El sistema DEBE permitir abrir un formulario de ejemplo conocido de una
  página, identificado como `taller-demo`, versión `v1`, con los seis campos definidos
  a continuación y capacidad delimitada de hasta ocho en futuras versiones.
- **FR-002**: DEBE presentar un campo por paso con etiqueta, explicación preparada,
  ejemplo cuando corresponda, instrucción original disponible y progreso del recorrido.
- **FR-003**: DEBE permitir respuestas escritas y selecciones, distinguiendo campos
  obligatorios y opcionales. Nombre, domicilio, distrito, taller y turno son obligatorios;
  apoyo preferido es opcional. Las selecciones no tendrán una respuesta preseleccionada.
- **FR-004**: DEBE comprobar tipos, opciones, formatos y obligatoriedad según las reglas
  y mensajes definidos a continuación, tanto al guardar como antes de exportar.
  Los tres talleres admiten los mismos turnos; cambiar de taller conserva el turno
  válido y las demás respuestas confirmadas.
- **FR-005**: DEBE guardar respuestas confirmadas y permitir recuperar el último avance
  desde el mismo navegador durante las 24 horas siguientes a la creación de la sesión.
- **FR-006**: DEBE permitir revisar y editar respuestas sin perder las demás confirmadas.
- **FR-007**: DEBE generar un PDF con los valores confirmados en los campos correspondientes
  de la versión utilizada y mantener un resumen consultable dentro de la web. Revisión
  y PDF muestran las etiquetas de las opciones; el apoyo omitido aparece como «No indicado».
  Ningún valor válido se recorta ni se pierde al representarlo en el PDF de una página.
- **FR-008**: DEBE permitir finalizar solo con todos los campos requeridos válidos y
  confirmados y sin cambios pendientes de guardar o descartar; una exportación posterior
  debe representar la revisión actual. Omitir el apoyo preferido no impide finalizar.
- **FR-009**: DEBE comprobar el acceso y vigencia de la sesión, y permitir revocar el
  progreso de prueba mediante una acción explícita de borrado.
- **FR-010**: DEBE permitir completar el recorrido con teclado, foco visible, etiquetas,
  texto ampliable y anuncios de preguntas, errores y progreso para lector de pantalla.
- **FR-011**: DEBE distinguir guardado confirmado, cambios pendientes y errores, y permitir
  reintentar conservando el último avance confirmado.
- **FR-012**: DEBE identificar el uso de datos ficticios y evitar respuestas completas,
  grabaciones y autorizaciones de acceso en los registros técnicos.
- **FR-013**: DEBE mantener identificados el formulario y su versión, sus instrucciones,
  reglas, campos y correspondencia con el documento de salida. El PDF en blanco y el
  rellenado identificarán `taller-demo / v1` y su carácter de documento de prueba.

**Identidad y presentación del formulario**

- Título: **Inscripción de prueba a talleres municipales de Villa Ejemplo**.
- Municipio ficticio: **Villa Ejemplo**. Identificador: `taller-demo`. Versión: `v1`.
- Aviso al inicio y en el PDF: «Demostración con datos ficticios. Utiliza un nombre y
  una dirección inventados. Este documento sirve para probar PasoClaro; la inscripción
  y los talleres son simulados».
- Una página de salida y seis preguntas en el orden de la tabla. No se solicitan
  documento de identidad, teléfono, correo, edad, diagnósticos, firma ni adjuntos.
- Los talleres y horarios son opciones de demostración, sin fechas, cupos, pagos ni
  requisitos de edad o residencia que deban verificarse.

**Campos y validaciones de `taller-demo / v1`**

Los identificadores se mantienen iguales en instrucciones, respuestas y campos del PDF.
Las reglas siguientes son la definición funcional de la versión; su representación
en los archivos de configuración se concretará en el plan.

| Orden / identificador | Etiqueta visible | Tipo de respuesta | Obligatorio | Reglas | Ejemplo ficticio |
|---|---|---|---|---|---|
| 1 / `nombreCompleto` | Nombre de prueba | Texto de una línea | Sí | Entre 2 y 80 caracteres. Letras latinas y sus marcas diacríticas, espacios, punto, guion y apóstrofo recto o curvo. Al menos una letra; sin números. No se exige más de una palabra. | Ana Pérez Demo |
| 2 / `domicilio` | Domicilio ficticio | Texto de una línea | Sí | Entre 5 y 140 caracteres. Admite escritura latina con acentos, números, espacios y puntuación del repertorio v1. No exige número de vivienda ni verifica una dirección real. | Calle Ejemplo 123 |
| 3 / `distrito` | Distrito de prueba | Selección única | Sí | Una opción del catálogo de distritos. | Centro |
| 4 / `taller` | Taller | Selección única | Sí | Una opción del catálogo de talleres. | Alfabetización digital |
| 5 / `turno` | Turno | Selección única | Sí | Una opción del catálogo de turnos, válida para cualquiera de los tres talleres. | Mañana (09:00–11:00) |
| 6 / `apoyoPreferido` | Apoyo preferido para el taller (opcional) | Selección única u omisión | No | Una opción del catálogo de apoyos o una omisión explícita. No solicita explicar una condición personal. | Material con texto ampliado |

Antes de medir longitudes se eliminan espacios exteriores y se reducen los espacios
consecutivos a uno. Se conservan tildes, ñ y mayúsculas/minúsculas escritas por la
persona. Los campos de texto rechazan saltos de línea, tabulaciones y caracteres de
control antes de normalizar espacios. No se truncan textos para hacerlos válidos.
Las restricciones de longitud cuentan caracteres Unicode, sin contar dos veces una
letra por estar representada mediante una marca diacrítica combinada.

El repertorio de escritura de v1 es latino y está versionado junto al formulario.
Las marcas diacríticas acompañan a una letra y se admiten hasta dos por grafema
al descomponerlo canónicamente, para asegurar una representación legible.
Los caracteres fuera de ese repertorio se rechazan al validar con un mensaje para
corregirlos; no se sustituyen ni se transliteran. Cada respuesta aceptada debe poder
mostrarse íntegra y legible en revisión y PDF.

La validación comprueba estructura y reglas del formulario. El aviso de datos ficticios
es visible durante la entrada y la revisión; la aplicación no verifica identidades ni
afirma poder detectar si un nombre o domicilio pertenece a una persona real.

**Catálogos cerrados**

| Campo | Identificador de opción | Etiqueta en pantalla, revisión y PDF |
|---|---|---|
| `distrito` | `norte` | Norte |
| `distrito` | `centro` | Centro |
| `distrito` | `sur` | Sur |
| `taller` | `alfabetizacion-digital` | Alfabetización digital |
| `taller` | `lectura-escritura` | Lectura y escritura |
| `taller` | `manualidades` | Manualidades |
| `turno` | `manana` | Mañana (09:00–11:00) |
| `turno` | `tarde` | Tarde (15:00–17:00) |
| `apoyoPreferido` | `texto-ampliado` | Material con texto ampliado |
| `apoyoPreferido` | `lectura-en-voz-alta` | Instrucciones leídas en voz alta |
| `apoyoPreferido` | `guia-paso-a-paso` | Acompañamiento paso a paso |
| `apoyoPreferido` | `sin-apoyo` | No solicito apoyo |

Todos los distritos admiten todos los talleres y todos los talleres admiten ambos
turnos. No hay campos condicionales ni solicitudes de documentación adicional.
El apoyo representa una preferencia para el taller simulado. Elegirlo u omitirlo no
activa ni desactiva las ayudas de accesibilidad de PasoClaro.

**Instrucciones de origen y explicaciones preparadas**

Estos textos pertenecen al formulario ficticio elaborado por el proyecto. Las
instrucciones de origen figurarán junto a sus campos en la plantilla; los identificadores
permiten consultar su correspondencia. Las explicaciones escritas están disponibles
en 001. La generación desde documentos y la lectura por voz pertenecen a 002 y 003.

| Referencia de origen / campo | Instrucción original del formulario | Explicación preparada |
|---|---|---|
| `instruccion-nombreCompleto` / `nombreCompleto` | Consigne el nombre ficticio de la persona participante. | Escribe un nombre inventado. Puedes añadir apellidos inventados. |
| `instruccion-domicilio` / `domicilio` | Indique un domicilio ficticio de referencia; se admite una dirección sin numeración. | Escribe una dirección inventada. Puedes usar «s/n» si no tiene número. |
| `instruccion-distrito` / `distrito` | Seleccione un único distrito del catálogo de prueba: Norte, Centro o Sur. | Elige Norte, Centro o Sur para este ejemplo. |
| `instruccion-taller` / `taller` | Seleccione un único taller: Alfabetización digital, Lectura y escritura o Manualidades. | Elige el taller al que quieres inscribirte en esta prueba. |
| `instruccion-turno` / `turno` | Seleccione un único turno: Mañana (09:00–11:00) o Tarde (15:00–17:00). Ambos están disponibles para todos los talleres. | Elige mañana, de 9 a 11, o tarde, de 15 a 17. Ambos turnos sirven para cualquier taller. |
| `instruccion-apoyoPreferido` / `apoyoPreferido` | Indique, de manera opcional, un único apoyo preferido: Material con texto ampliado, Instrucciones leídas en voz alta, Acompañamiento paso a paso o No solicito apoyo. Puede dejar este campo sin responder. | Si quieres, elige un apoyo para el taller. También puedes dejar esta pregunta sin responder. |

**Mensajes de validación**

Los errores se asocian al campo y se anuncian de manera accesible. Si coinciden varias
causas, se muestra primero vacío obligatorio, después caracteres no admitidos y después
longitud. Las selecciones comprueban primero si faltan y después si pertenecen al catálogo.

| Campo | Condición | Mensaje |
|---|---|---|
| `nombreCompleto` | Vacío obligatorio | Escribe un nombre inventado. |
| `nombreCompleto` | Caracteres no admitidos o ausencia de letras | Usa letras latinas con sus acentos, espacios, puntos, guiones o apóstrofos; incluye al menos una letra. |
| `nombreCompleto` | Menos de 2 o más de 80 caracteres | Usa entre 2 y 80 caracteres para el nombre. |
| `domicilio` | Vacío obligatorio | Escribe una dirección inventada. |
| `domicilio` | Caracteres no admitidos | Escribe la dirección en una sola línea con letras latinas y sus acentos, números, espacios y signos de puntuación. |
| `domicilio` | Menos de 5 o más de 140 caracteres | Usa entre 5 y 140 caracteres para la dirección. |
| `distrito` | Vacío obligatorio | Elige un distrito de prueba. |
| `distrito` | Opción ajena al catálogo | Elige Norte, Centro o Sur. |
| `taller` | Vacío obligatorio o valor ajeno al catálogo | Elige uno de los tres talleres de la lista. |
| `turno` | Vacío obligatorio o valor ajeno al catálogo | Elige Mañana o Tarde. |
| `apoyoPreferido` | Valor ajeno al catálogo | Elige un apoyo de la lista o usa «Omitir y continuar». |

**Confirmación, omisión y salida**

- «Guardar y continuar» valida la respuesta y la confirma únicamente tras recibir la
  confirmación de guardado. Si falla, el borrador permanece identificado como pendiente.
- El campo opcional ofrece «Omitir y continuar». La acción confirma la ausencia de
  preferencia; si existía un apoyo guardado, lo reemplaza. No equivale a «No solicito apoyo».
- El recorrido permite volver a preguntas anteriores y editar. Las modificaciones no
  sustituyen valores confirmados hasta que se guardan; se pueden descartar para recuperar
  el valor confirmado. La recuperación al reabrir cubre el avance confirmado.
- Revisión y PDF incluyen las seis etiquetas y sus valores normalizados. Para selecciones
  muestran etiquetas completas; para apoyo omitido muestran «No indicado».
- Cada campo del PDF tiene la misma identificación que el campo del formulario. Los
  valores máximos admitidos deben caber completos y legibles en una página; una nueva
  exportación utiliza la revisión vigente de las respuestas.
- La descarga es un documento de prueba preparado para revisión. La acción de finalizar
  concluye el recorrido de PasoClaro y no envía una inscripción a una entidad externa.

### Key Entities *(include if feature involves data)*

- **Formulario y versión**: `taller-demo / v1`, título, seis campos ordenados,
  instrucciones identificadas, catálogos, reglas y documento de salida.
- **Sesión**: inscripción de prueba, vigencia, derecho de acceso y avance.
- **Respuesta**: valor por campo y estado pendiente o confirmado.
- **Documento generado**: resultado correspondiente a una revisión de respuestas.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: En el recorrido de seis campos con una corrección, el 100% de los valores
  confirmados coincide entre revisión y PDF, sin modificar campos ajenos a la corrección.
- **SC-002**: Ninguna respuesta con guardado confirmado se pierde al cerrar y retomar
  una sesión vigente en los escenarios de aceptación.
- **SC-003**: El recorrido escrito, revisión y descarga se completan usando solo teclado;
  las preguntas, errores y progreso se anuncian en la prueba con lector de pantalla.
- **SC-004**: Los intentos de acceso ajeno, vencido y revocado no devuelven respuestas ni
  documentos en los escenarios de aceptación.
- **SC-005**: Se puede obtener el formulario final desde el ejemplo sin cargar un archivo
  ni utilizar el micrófono. Los casos inválidos de la tabla de validación impiden guardar
  el valor y finalizar hasta corregirlos o descartarlos. Los cinco campos obligatorios
  válidos permiten finalizar con el apoyo omitido. Los textos en sus longitudes máximas,
  tildes y nombres con guion o apóstrofo se conservan íntegros en revisión y PDF.

## Assumptions

- No depende de otra funcionalidad; prepara la base de las entregas 002 y 003.
- La definición de `taller-demo / v1`, sus catálogos e instrucciones se conserva en esta
  spec como referencia funcional para las entregas 002 y 003. Cambiar sus campos o reglas
  exige una nueva versión y revisar los escenarios afectados.
- Las explicaciones del ejemplo están preparadas y revisadas. La generación a partir de
  archivos pertenece a la funcionalidad 002 y la interacción por voz a la 003.
- La sesión requiere conexión para guardar; no se ofrece sincronización entre dispositivos.
- El resultado se prepara para revisión y descarga, sin envío automático a entidades externas.
- Las reglas transversales y resultados globales se mantienen en docs/vision-mvp.md y la
  constitución. Esta spec cubre el recorrido escrito y sus estados de recuperación.
