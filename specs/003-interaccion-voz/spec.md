# Feature Specification: Interacción por voz con confirmación

**Feature Branch**: Sin rama creada; directorio specs/003-interaccion-voz.

**Created**: 2026-12-12

**Status**: Ready for planning

**Input**: User description: "Escuchar las preguntas e instrucciones, dictar una respuesta por campo y corregir o confirmar lo reconocido antes de guardarlo, manteniendo la alternativa escrita."

**Definiciones compartidas**: [límites de operación](../../docs/operacion-demo.md),
[diseño de interacción](../../docs/diseno-pantallas.md) y
[verificación](../../docs/verificacion-entrega.md).

## User Scenarios & Testing *(mandatory)*

Esta entrega añade lectura y dictado al formulario guiado 001. Se puede comprobar con el
formulario de ejemplo, sin depender de la captura de archivos de 002. Cuando se integra
con 002, utiliza sus explicaciones manteniendo las mismas reglas de confirmación.

### User Story 1 - Escuchar instrucciones a mi ritmo (Priority: P1)

Como persona que prefiere escuchar, quiero activar la lectura de la pregunta y su explicación,
detenerla o repetirla y seguir viendo el mismo contenido escrito.

**Why this priority**: Facilita comprender el campo y ofrece control sobre la lectura.

**Independent Test**: Abrir un campo del ejemplo de 001, iniciar la lectura, detenerla y
repetirla, comprobando que el texto y los controles siguen disponibles.

**Acceptance Scenarios**:

1. **Given** una pregunta disponible, **When** la persona activa la lectura,
   **Then** escucha su instrucción, ve el texto y dispone de controles para detener y repetir.
2. **Given** una lectura en curso, **When** la detiene o cambia de campo,
   **Then** esa reproducción deja de sonar y no se superpone con la del nuevo campo.
3. **Given** una falla al obtener audio, **When** se informa de ella,
   **Then** la persona puede continuar mediante el texto conservando el avance.

---

### User Story 2 - Dictar y decidir qué respuesta se guarda (Priority: P1)

Como persona que tiene dificultad para escribir, quiero dictar un campo, revisar el texto
reconocido y decidir si lo confirmo, corrijo o vuelvo a grabar.

**Why this priority**: Reduce la entrada manual y conserva el control sobre los datos finales.

**Independent Test**: Dictar una dirección ficticia en un campo del ejemplo, corregir un
número reconocido y comprobar el valor confirmado en la revisión y el PDF.

**Acceptance Scenarios**:

1. **Given** una pregunta que admite texto, **When** la persona inicia el dictado,
   **Then** se solicita el permiso necesario y se muestra el estado de captura.
2. **Given** una transcripción disponible, **When** se presenta,
   **Then** permanece como borrador y se puede escuchar, corregir, repetir o confirmar.
3. **Given** una transcripción corregida, **When** se confirma y supera las reglas del
   campo, **Then** se guarda ese valor mediante el mismo recorrido de la base 001.
4. **Given** una instrucción reproduciéndose, **When** empieza el dictado,
   **Then** se detiene la lectura para evitar capturar la voz de la aplicación.
5. **Given** permiso denegado o una falla de dictado, **When** se comunica el problema,
   **Then** se puede continuar escribiendo sin perder respuestas confirmadas.
6. **Given** una transcripción que llega después de cambiar de campo, **When** se recibe,
   **Then** no se aplica automáticamente al nuevo campo ni se guarda sin confirmación.

### Edge Cases

- Micrófono no disponible, permiso denegado o captura vacía: se comunica y permite escribir.
- Ruido o números reconocidos incorrectamente: se pueden editar o volver a dictar.
- Lectura y micrófono activados: se detiene la lectura al comenzar a capturar.
- Cambio de campo o cancelación: no confirma ni asigna automáticamente el borrador a otro campo.
- Fallo de conexión al dictar o guardar: conserva la distinción entre borrador y valor confirmado.
- Intento de reemplazar un valor confirmado: conserva el anterior hasta que se confirme uno nuevo válido.
- Sesión vencida o ajena: aplica las restricciones de la base 001 también a la lectura y al dictado.

## Requirements *(mandatory)*

### Functional Requirements

Los identificadores son locales a esta funcionalidad; la matriz del MVP los referencia como 003/FR-NNN.

- **FR-001**: DEBE permitir activar, detener y repetir la lectura de preguntas e instrucciones
  por decisión de la persona, manteniendo el contenido escrito disponible.
- **FR-002**: DEBE permitir iniciar y detener el dictado de un campo por turno, informar
  del estado y solicitar la autorización de micrófono correspondiente.
  Nombre y domicilio admiten dictado; cada turno dura hasta 60 segundos y se detiene
  al cancelar o cambiar de campo. Las selecciones mantienen controles accesibles.
- **FR-003**: DEBE mostrar la transcripción como borrador y permitir escucharla, editarla,
  repetirla o confirmarla antes de guardarla como respuesta.
- **FR-004**: DEBE guardar únicamente el valor confirmado y válido mediante las reglas de
  la base 001; una corrección posterior debe reflejarse en la revisión y la exportación.
- **FR-005**: DEBE ofrecer una alternativa escrita ante falta de permiso o fallas de voz,
  conservando las respuestas cuyo guardado se haya confirmado.
  Alcanzar el límite de turno o uso de voz también permite continuar por escrito.
- **FR-006**: DEBE detener la lectura al comenzar el dictado y evitar reproducciones superpuestas.
- **FR-007**: DEBE mantener el borrador asociado a su campo y evitar aplicar respuestas
  tardías, canceladas o no confirmadas a otros campos.
- **FR-008**: Los controles de voz DEBEN tener etiquetas, foco visible y operación por teclado,
  con estados y errores anunciados y una alternativa visual de la información sonora.
- **FR-009**: DEBE respetar acceso y vigencia de sesión, datos ficticios y privacidad de
  registros de la base 001; los registros técnicos no deben contener grabaciones ni respuestas completas.

### Key Entities *(include if feature involves data)*

- **Solicitud de lectura**: contenido y campo que la persona decide escuchar.
- **Turno de dictado**: campo, estado de captura y texto reconocido.
- **Borrador**: valor pendiente de revisión y confirmación explícita.
- **Respuesta y sesión**: entidades de la base 001 que conservan sus reglas y vigencia.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Ninguna transcripción de los escenarios de aceptación se guarda como respuesta
  confirmada antes de una acción explícita de la persona.
- **SC-002**: En el caso con un número corregido, el valor confirmado coincide al 100% con
  el mostrado en revisión y en el campo correspondiente del PDF.
- **SC-003**: Iniciar, detener y repetir lectura funciona en los casos previstos; al comenzar
  a dictar no se mantiene la reproducción de la instrucción.
- **SC-004**: Los casos de permiso denegado, audio vacío y fallo de conexión permiten
  continuar por escrito conservando todas las respuestas previamente confirmadas.
- **SC-005**: Los controles y mensajes de voz se operan y comprenden con teclado y lector
  de pantalla; al cambiar de campo no se confirma ni se asigna automáticamente el borrador anterior.

## Assumptions

- Depende de la funcionalidad 001 y se puede comprobar con sus instrucciones preparadas.
- Se integra con las explicaciones de 002 cuando están disponibles; 002 no es un requisito
  para probar esta entrega por separado sobre la base 001.
- El idioma inicial es español y la interacción se realiza por turnos, un campo a la vez.
- La persona inicia la lectura y la captura; la alternativa escrita se mantiene siempre disponible.
- Se requiere conexión para obtener lectura, transcribir y confirmar el guardado.
- Las pruebas utilizan respuestas ficticias y no implican certificación de accesibilidad.
- La visión global y los criterios compartidos se mantienen en docs/vision-mvp.md.
