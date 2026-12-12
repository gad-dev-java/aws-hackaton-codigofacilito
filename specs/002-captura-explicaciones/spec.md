# Feature Specification: Captura y explicaciones del documento

**Feature Branch**: Sin rama creada; directorio specs/002-captura-explicaciones.

**Created**: 2026-12-12

**Status**: Ready for planning

**Input**: User description: "Subir una fotografía o PDF del formulario admitido y obtener una guía con explicaciones vinculadas a sus instrucciones originales."

**Definiciones compartidas**: [OCR e IA](../../docs/ocr-ia.md),
[estados y persistencia](../../docs/modelo-datos-estados.md) y
[verificación](../../docs/verificacion-entrega.md).

## User Scenarios & Testing *(mandatory)*

Esta entrega amplía el formulario guiado de la funcionalidad 001 mediante documentos de
entrada. Mantiene sus reglas de llenado, sesión y exportación. Su resultado propio es una
guía que corresponde al documento admitido y permite consultar el origen de las explicaciones.

### User Story 1 - Subir y comprender un formulario (Priority: P1)

Como persona que recibe un formulario difícil de leer, quiero subir una foto o PDF del
formato admitido y entender qué solicita cada campo antes de responder.

**Why this priority**: Lleva las instrucciones del documento a una experiencia comprensible.

**Independent Test**: Sobre la base 001, cargar una versión legible del formato admitido,
verificar sus campos y contrastar cada explicación con el texto de origen.

**Acceptance Scenarios**:

1. **Given** una sesión vigente y una foto o PDF de una página del formato admitido,
   **When** se carga y procesa, **Then** se informa del progreso y se prepara la guía
   correspondiente a esa versión del formulario.
2. **Given** una explicación disponible, **When** la persona consulta su origen,
   **Then** puede leer la instrucción original que la sustenta.
3. **Given** la guía preparada, **When** comienza a responder,
   **Then** utiliza el mismo recorrido de validación, revisión y descarga de la base 001.

---

### User Story 2 - Recuperarse de una captura insuficiente (Priority: P2)

Como persona que necesita ayuda para cargar el documento, quiero entender por qué un
archivo no sirve y disponer de una forma concreta de continuar.

**Why this priority**: Una captura fallida no debe dejar a la persona sin una siguiente acción.

**Independent Test**: Cargar un archivo ilegible o no admitido y comprobar que se puede
reintentar o abrir el ejemplo sin perder las respuestas previamente confirmadas.

**Acceptance Scenarios**:

1. **Given** un archivo demasiado grande, de varias páginas, protegido o no admitido,
   **When** se intenta procesar, **Then** se explica la condición y se permite elegir otro.
2. **Given** un documento ajeno al formato admitido o con campos insuficientemente legibles,
   **When** se analiza, **Then** se comunica la limitación y se permite repetir la captura
   o continuar mediante el ejemplo.
3. **Given** una falla de procesamiento con respuestas confirmadas,
   **When** se reintenta el mismo formato, **Then** el avance confirmado se conserva y se
   distingue qué procesamiento sigue pendiente.

### Edge Cases

- JPG, JPEG, PNG o PDF que no contienen el formulario esperado: se informa de formato no admitido.
- Archivos superiores a 5 MB, PDF con contraseña o varias páginas: se solicita otra entrada.
- Foto cortada, borrosa o con campos ilegibles: se solicita una captura mejor.
- Instrucciones que no coinciden con la versión admitida: se señala la inconsistencia para revisión.
- Error al preparar las explicaciones: conserva la sesión y permite reintentar.
- Reintento del mismo archivo o respuesta de procesamiento tardía: mantiene una guía
  asociada a la sesión y versión correctas, sin borrar respuestas confirmadas.
- Intento de acceso a un documento de otra sesión: no entrega su contenido ni su guía.

## Requirements *(mandatory)*

### Functional Requirements

Los identificadores son locales a esta funcionalidad; la matriz del MVP los referencia como 002/FR-NNN.

- **FR-001**: DEBE permitir subir JPG, JPEG, PNG y PDF de una página de hasta 5 MB.
- **FR-002**: DEBE reconocer únicamente el formulario y versión admitidos, y señalar
  documentos ajenos, insuficientes o ilegibles antes de presentarlos como reconocidos.
  Debe identificar las seis etiquetas e instrucciones de la versión revisada, sin
  importar como respuestas los valores que ya estén escritos en el archivo.
- **FR-003**: DEBE presentar estados reales de carga y preparación de la guía, con un
  resultado o una explicación recuperable del error.
- **FR-004**: DEBE generar explicaciones que conserven la referencia a la instrucción
  original y respeten las condiciones obligatorias de la versión del formulario.
- **FR-005**: DEBE asociar los campos y explicaciones con la sesión y versión correctas,
  permitiendo continuar en el recorrido definido por la funcionalidad 001.
- **FR-006**: DEBE señalar las detecciones insuficientes y las inconsistencias del contenido,
  evitando presentar instrucciones inventadas como requisitos del formulario.
  Una explicación inválida o incompleta no se publica como guía lista.
- **FR-007**: DEBE ofrecer elegir otro archivo, repetir el procesamiento cuando corresponda
  o abrir el ejemplo, conservando el avance confirmado.
- **FR-008**: DEBE conservar las condiciones transversales de acceso por sesión, datos
  ficticios, privacidad de registros y navegación accesible definidas en la base 001.
- **FR-009**: DEBE mantener la correspondencia del documento, la guía y la versión al
  reintentar, sin reemplazar silenciosamente respuestas confirmadas.

### Key Entities *(include if feature involves data)*

- **Documento de entrada**: archivo de prueba, formato, versión reconocida y estado de procesamiento.
- **Guía**: campos y explicaciones relacionados con el contenido de origen.
- **Referencia de origen**: fragmento e identificación de la instrucción que sustenta una explicación.
- **Sesión y formulario**: entidades de la base 001, reutilizadas sin redefinir sus reglas.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Se prepara la guía del formato admitido desde los casos de prueba JPG/JPEG,
  PNG y PDF; en cada caso los campos pertenecen a la versión reconocida.
- **SC-002**: El 100% de las explicaciones del ejemplo muestra su instrucción de origen
  y conserva sus condiciones obligatorias en la revisión de contenido.
- **SC-003**: Cada caso límite de entrada tiene un mensaje identificable y una acción
  para continuar; ningún documento rechazado se presenta como un formulario reconocido.
- **SC-004**: Los reintentos y fallas previstos no eliminan respuestas confirmadas y
  permiten continuar el recorrido de revisión y exportación de la base 001.

## Assumptions

- Depende de la funcionalidad 001 para sesión, campos, respuestas, revisión y PDF.
- El formato inicial es el mismo formulario ficticio de taller municipal, de una página,
  seis campos iniciales y un máximo definido de ocho.
- Se admite texto impreso en español y documentos de prueba legibles; el PDF carece de contraseña.
- Incorporar otros formularios y varias páginas requiere ampliar el alcance y revisar sus reglas.
- La voz pertenece a la funcionalidad 003. Esta entrega se puede comprobar con entrada escrita.
- La visión global, los criterios compartidos y la trazabilidad se mantienen en docs/vision-mvp.md.
