# Feature Specification: PasoClaro — formulario guiado accesible

**Feature Branch**: Sin rama creada; funcionalidad registrada en specs/001-pasoclaro-mvp.

**Created**: 2026-12-11

**Status**: Draft

**Input**: User description: "Una guía accesible que recibe una fotografía o PDF de un formulario conocido, explica sus instrucciones, permite escuchar y responder por voz o texto, conserva el avance y entrega el PDF rellenado con datos ficticios."

## User Scenarios & Testing *(mandatory)*

El público principal son adultos mayores con poca experiencia digital. Todas las historias
forman parte del MVP; la prioridad indica el orden de construcción. Las pruebas utilizarán
un formulario y perfiles ficticios. Los objetivos medibles son metas de validación propuestas,
no resultados que ya se hayan obtenido.

### User Story 1 - Completar y descargar un formulario por escrito (Priority: P1)

Como persona que necesita ayuda con una inscripción, quiero responder preguntas claras,
revisar mis respuestas y descargar el formulario completado.

**Why this priority**: Entrega el resultado central y permite comprobar el recorrido completo.

**Independent Test**: Abrir el formulario de ejemplo, completar sus campos por escrito,
corregir una respuesta y descargar el documento. La prueba no depende de usar el micrófono.

**Acceptance Scenarios**:

1. **Given** el formulario de ejemplo abierto, **When** la persona completa los campos
   obligatorios y confirma la revisión, **Then** obtiene un PDF con esos valores en los
   campos correspondientes y un resumen consultable dentro de la web.
2. **Given** un campo obligatorio pendiente, **When** intenta avanzar o finalizar,
   **Then** recibe un mensaje asociado al campo con la acción necesaria para continuar.
3. **Given** respuestas ya completadas, **When** vuelve a un paso y corrige una,
   **Then** conserva las demás respuestas y la exportación posterior contiene la corrección.

---

### User Story 2 - Comprender un formulario recibido como archivo (Priority: P2)

Como persona que recibe un formulario difícil de leer, quiero subir una foto o PDF del
formato admitido y obtener preguntas y explicaciones vinculadas con sus instrucciones.

**Why this priority**: Conecta la experiencia guiada con el documento que la persona necesita.

**Independent Test**: Subir un archivo de prueba admitido, comprobar el reconocimiento de
sus campos y contrastar una explicación con la instrucción original.

**Acceptance Scenarios**:

1. **Given** una foto legible o PDF de una página del formato admitido, **When** se procesa,
   **Then** se informa del progreso y se prepara una guía con los campos de esa versión.
2. **Given** una explicación visible, **When** la persona consulta su origen,
   **Then** puede leer la instrucción original que la sustenta.
3. **Given** un documento distinto o insuficientemente legible, **When** se intenta procesar,
   **Then** se comunica la limitación y se ofrece cargar otro archivo o abrir el ejemplo.

---

### User Story 3 - Escuchar y dictar con confirmación (Priority: P2)

Como persona que prefiere escuchar o tiene dificultad para escribir, quiero oír las
instrucciones y dictar una respuesta, con posibilidad de revisarla antes de guardarla.

**Why this priority**: Reduce las barreras de lectura y entrada de texto previstas en el reto.

**Independent Test**: Abrir un campo del ejemplo, escuchar la instrucción, dictar una
respuesta de prueba, corregir el texto reconocido y confirmar el valor que se guarda.

**Acceptance Scenarios**:

1. **Given** una pregunta disponible, **When** la persona activa la lectura,
   **Then** escucha su instrucción y puede detenerla y repetirla, con el texto visible.
2. **Given** un dictado terminado, **When** se presenta la transcripción,
   **Then** puede escucharla, corregirla o repetirla; el sistema la guarda solo al confirmarla.
3. **Given** un micrófono sin permiso o una falla de voz, **When** intenta dictar,
   **Then** recibe una explicación y puede continuar escribiendo sin perder el avance confirmado.
4. **Given** una instrucción que se está reproduciendo, **When** comienza el dictado,
   **Then** se detiene esa reproducción para evitar capturar la voz de la propia aplicación.

---

### User Story 4 - Interrumpir y retomar con control del avance (Priority: P2)

Como persona que necesita hacer pausas, quiero volver desde el mismo navegador y continuar
con mis respuestas confirmadas mientras la sesión siga vigente.

**Why this priority**: Evita repetir el trabajo cuando la persona interrumpe el proceso.

**Independent Test**: Confirmar varios campos, cerrar la página y reabrirla en el mismo
navegador antes del vencimiento para comprobar el último paso guardado y sus valores.

**Acceptance Scenarios**:

1. **Given** una sesión vigente con respuestas confirmadas, **When** se retoma desde el
   mismo navegador, **Then** se recupera el avance y se puede continuar o corregir respuestas.
2. **Given** una interrupción al guardar, **When** no se confirma el guardado,
   **Then** el valor se identifica como pendiente y la persona puede reintentar.
3. **Given** una sesión vencida o revocada, **When** se intenta retomar,
   **Then** se informa de su estado y se permite comenzar una nueva inscripción de prueba.

### Edge Cases

- Archivo de más de 5 MB, con extensión o contenido no admitidos: rechazo explicado antes
  de preparar la guía y posibilidad de elegir otro archivo.
- PDF con contraseña o de varias páginas: explicación del formato admitido y nueva carga.
- Formulario distinto, campos ilegibles o instrucciones incompatibles: mensaje de revisión
  o captura nueva; no se presenta como un formato reconocido.
- Error al preparar explicaciones: se conserva la sesión y se ofrece reintentar con su estado visible.
- Transcripción con nombres o números incorrectos: permanece como borrador hasta la confirmación.
- Pérdida de conexión: se distingue el último avance confirmado de los cambios pendientes.
- Una persona intenta acceder a otra sesión o a un enlace vencido: no recibe sus respuestas
  ni documentos y se presenta una acción de recuperación apropiada.
- Una respuesta cambia después de descargar: la siguiente exportación refleja la revisión actual.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: El sistema DEBE permitir abrir un ejemplo o subir JPG, JPEG, PNG o PDF de
  una página, con un tamaño máximo de 5 MB.
- **FR-002**: El sistema DEBE reconocer únicamente el formulario admitido y señalar los
  archivos insuficientes, ilegibles o ajenos a esa plantilla.
- **FR-003**: El sistema DEBE presentar un campo por paso, con etiqueta, explicación,
  ejemplo cuando corresponda y progreso del recorrido.
- **FR-004**: Las explicaciones DEBEN conservar el vínculo con la instrucción original y
  respetar los requisitos de la versión del formulario utilizada.
- **FR-005**: La persona DEBE poder responder mediante texto o controles de selección y
  consultar qué campos son obligatorios y cuáles opcionales.
- **FR-006**: La persona DEBE poder activar, detener y repetir la lectura de instrucciones,
  manteniendo una alternativa de texto durante todo el recorrido.
- **FR-007**: La persona DEBE poder dictar un campo por turno y revisar, escuchar, corregir
  o repetir la transcripción antes de confirmar su guardado.
- **FR-008**: El sistema DEBE comprobar obligatoriedad, tipos, opciones y formatos definidos
  en el formulario, con mensajes que indiquen cómo corregir cada error.
- **FR-009**: El sistema DEBE guardar las respuestas confirmadas y permitir retomar el
  último avance desde el mismo navegador durante las 24 horas siguientes a la creación.
- **FR-010**: La persona DEBE poder revisar y editar sus respuestas antes de exportar.
- **FR-011**: El sistema DEBE generar un PDF rellenado con la revisión actual de las
  respuestas y mantener un resumen consultable dentro de la web.
- **FR-012**: El sistema DEBE permitir finalizar solo cuando los campos requeridos sean
  válidos y sus respuestas estén confirmadas según las reglas del formulario.
- **FR-013**: El sistema DEBE comprobar el acceso y vigencia de cada sesión y permitir
  revocarla mediante una acción de borrado del progreso de prueba.
- **FR-014**: El recorrido DEBE poder completarse con teclado, foco visible, controles
  etiquetados, texto ampliable y anuncios de errores y progreso para lector de pantalla.
- **FR-015**: El sistema DEBE mostrar estados reales del procesamiento y permitir recuperar
  errores de carga, voz y guardado conservando el avance confirmado.
- **FR-016**: La demostración DEBE identificar el uso de datos ficticios, y sus registros
  técnicos DEBEN evitar respuestas completas, grabaciones y autorizaciones de acceso.

### Key Entities *(include if feature involves data)*

- **Formulario y versión**: formato admitido, instrucciones originales, campos, reglas y
  correspondencia con los campos del documento que se entregará.
- **Sesión**: inscripción de prueba en curso, vigencia, avance y derecho de acceso.
- **Respuesta**: valor asociado a un campo, con estado de borrador o confirmación.
- **Guía**: explicaciones relacionadas con las instrucciones originales de una versión.
- **Documento generado**: formulario rellenado vinculado con la revisión de respuestas.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Se completa el recorrido de prueba desde JPG, PNG y PDF admitidos, con
  correspondencia del 100% de los valores confirmados en los campos del PDF entregado.
- **SC-002**: Se puede completar el recorrido escrito y descargar el resultado usando
  solamente teclado; las preguntas, errores y progreso se anuncian en la prueba con lector de pantalla.
- **SC-003**: Ninguna respuesta dictada se guarda como confirmada antes de la acción
  explícita de la persona en los escenarios de aceptación de voz.
- **SC-004**: En las pruebas de interrupción no se pierde ninguna respuesta cuyo guardado
  se haya confirmado antes de cerrar la página y retomar una sesión vigente.
- **SC-005**: Todas las explicaciones del formulario de prueba muestran su instrucción
  de origen y conservan sus condiciones obligatorias en la revisión de contenido.
- **SC-006**: Como objetivo de una prueba exploratoria con tres personas del público
  elegido, al menos dos completan el formulario de seis campos en hasta diez minutos
  sin que otra persona introduzca sus respuestas. Se registran también los casos fallidos.
- **SC-007**: La entrega dispone de una web accesible mediante URL pública, un repositorio
  público con instrucciones y un video funcional de duración máxima de cinco minutos.

## Assumptions

- El ejemplo inicial será una inscripción ficticia a un taller municipal, con seis campos:
  nombre de prueba, domicilio ficticio, distrito de prueba, taller, turno y apoyo preferido
  opcional. Los primeros cinco son obligatorios; la definición admite hasta ocho campos.
- El documento de prueba estará en español, con texto impreso y una versión conocida.
- Se utilizarán perfiles ficticios y un formulario creado para la demo o un formato público
  en blanco cuya reutilización sea apropiada.
- Se requiere conexión para procesar, dictar y guardar. La recuperación corresponde al
  mismo navegador; no se ofrece sincronización entre dispositivos en este MVP.
- La vigencia de 24 horas es un límite de la sesión de prueba, sin temporizadores por pregunta.
- Los objetivos de validación no representan certificación de accesibilidad ni resultados
  obtenidos; deberán contrastarse con ejecuciones y pruebas exploratorias.
- El resultado es un formulario de prueba preparado para revisión y descarga. La conexión
  con entidades externas y el envío automático de trámites quedan fuera del MVP.
- Admitir otros formularios, varias páginas, idiomas adicionales y adjuntos de requisitos
  requerirá ampliar el alcance y configurar nuevos formatos.
