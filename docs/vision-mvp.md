# PasoClaro: visión y alcance del MVP

Actualizado: 2026-12-12.

PasoClaro ayuda a personas con poca experiencia digital a comprender y completar un
formulario mediante instrucciones claras, preguntas por pasos y respuestas escritas
o dictadas. El resultado es una revisión consultable y un PDF rellenado.

Este documento conserva la visión completa del producto. El desarrollo se organiza
en tres funcionalidades, cada una con su propia especificación y revisión documental.

## Alcance común

- Un formulario conocido y versionado de inscripción a un taller municipal de prueba.
- Una página y hasta ocho campos; el ejemplo inicial tiene seis.
- Entradas JPG, JPEG, PNG o PDF de una página, hasta 5 MB, en español y con texto impreso legible.
- Datos ficticios y documentos públicos en blanco o de prueba.
- Sesión anónima con recuperación desde el mismo navegador durante 24 horas desde su creación.
- Revisión de respuestas, corrección y descarga del PDF correspondiente a la revisión actual.
- Aplicación web pública en AWS, repositorio público con README y video de máximo cinco minutos.

El formulario inicial contiene nombre de prueba, domicilio ficticio, distrito de prueba,
taller, turno y apoyo preferido opcional. Los primeros cinco campos son obligatorios.
Su identificador es `taller-demo`, versión `v1`: inscripción de prueba a talleres
municipales de Villa Ejemplo. Los campos, opciones, validaciones e instrucciones de
origen se definen en la [spec 001](../specs/001-formulario-guiado/spec.md). Todos los
talleres admiten los mismos turnos de mañana y tarde.
Las prioridades ordenan la construcción; las tres funcionalidades forman parte del MVP final.

## Entregas funcionales

| ID | Funcionalidad | Resultado observable | Dependencias |
|---|---|---|---|
| 001 | [Formulario guiado](../specs/001-formulario-guiado/spec.md) | Completar el ejemplo por escrito, retomar el avance y descargar el PDF. | Ninguna funcionalidad previa. |
| 002 | [Captura y explicaciones](../specs/002-captura-explicaciones/spec.md) | Subir el formato admitido y recibir explicaciones con su texto de origen. | Base 001. |
| 003 | [Interacción por voz](../specs/003-interaccion-voz/spec.md) | Escuchar instrucciones y dictar, corregir y confirmar respuestas. | Base 001; se integra también con las guías de 002. |

```mermaid
flowchart LR
    A[001 Formulario guiado] --> B[002 Captura y explicaciones]
    A --> C[003 Interacción por voz]
    B --> D[MVP integrado]
    C --> D
```

La comprobación individual de 003 puede usar el ejemplo de 001. La demo final combina
las tres entregas: archivo recibido, guía, lectura y dictado, revisión y PDF.

## Condiciones transversales

- Accesibilidad del recorrido completo: teclado, foco, etiquetas, texto ampliable y anuncios.
- Voz opcional y alternativa escrita, con confirmación de las transcripciones.
- Acceso por sesión, vigencia y privacidad de archivos y registros.
- Reglas de una plantilla revisada y versionada, con referencias a las instrucciones originales.
- Conservación de respuestas confirmadas y recuperación de errores.
- Métricas y resultados de la demo procedentes de ejecuciones observadas.

La [constitución](../.specify/memory/constitution.md) conserva los principios comunes.
El [índice de decisiones](decisiones-mvp.md) reúne las definiciones cerradas y
comprobaciones pendientes de implementación y cuenta AWS.
El [diseño de pantallas](diseno-pantallas.md) concreta el recorrido y sus estados por entrega.
El [contrato OpenAPI](../contracts/openapi.yaml) y su [guía](contrato-api.md) definen
la comunicación entre Angular y Spring Boot.
La [arquitectura](../ARQUITECTURA.md) y el [catálogo de dependencias](../DEPENDENCIAS.md)
contienen las decisiones técnicas y sus versiones.

## Trazabilidad de los requisitos originales

La especificación completa anterior se conserva sin cambios en el
[histórico](historico/001-pasoclaro-mvp/spec.md). Los identificadores de esta tabla
corresponden a ese documento. Los de cada nueva spec son locales a su funcionalidad.

| Requisito original | Contenido conservado | Ubicación actual |
|---|---|---|
| FR-001 | Ejemplo y entrada JPG/JPEG/PNG/PDF de una página y hasta 5 MB. | `001/FR-001`; `002/FR-001` |
| FR-002 | Reconocer solo el formato admitido y detectar contenido insuficiente. | `001/FR-013`; `002/FR-002`; `002/FR-006` |
| FR-003 | Un campo por paso, explicación, ejemplo y progreso. | `001/FR-002`; `002/FR-005` |
| FR-004 | Explicaciones con origen y condiciones de la versión utilizada. | `001/FR-002`; `002/FR-004`; `002/FR-006` |
| FR-005 | Respuestas escritas o seleccionadas y distinción de obligatoriedad. | `001/FR-003` |
| FR-006 | Lectura opcional, detener, repetir y texto disponible. | `003/FR-001`; `003/FR-006` |
| FR-007 | Dictar, revisar, escuchar, corregir, repetir y confirmar. | `003/FR-002`; `003/FR-003`; `003/FR-004`; `003/FR-007` |
| FR-008 | Tipos, opciones, formatos, obligatoriedad y mensajes de corrección. | `001/FR-004` |
| FR-009 | Guardado confirmado y recuperación dentro de las 24 horas. | `001/FR-005` |
| FR-010 | Revisión y edición antes de exportar. | `001/FR-006` |
| FR-011 | PDF de la revisión actual y resumen consultable. | `001/FR-007` |
| FR-012 | Finalizar con requisitos válidos y respuestas confirmadas. | `001/FR-008` |
| FR-013 | Acceso, vigencia y revocación de sesión. | `001/FR-009`; `002/FR-008`; `003/FR-009` |
| FR-014 | Teclado, foco, etiquetas, ampliación y anuncios accesibles. | `001/FR-010`; `002/FR-008`; `003/FR-008` |
| FR-015 | Estados reales y recuperación de carga, voz y guardado. | `001/FR-011`; `002/FR-003`; `002/FR-007`; `002/FR-009`; `003/FR-005`; `003/FR-007` |
| FR-016 | Datos ficticios y registros sin contenido ni autorizaciones completos. | `001/FR-012`; `002/FR-008`; `003/FR-009` |

## Criterios globales de éxito conservados

Estas son metas de comprobación; no son resultados de pruebas ya realizadas.

| Criterio original | Resultado que se verificará | Cobertura |
|---|---|---|
| SC-001 | Desde los formatos admitidos hasta PDF, con el 100% de los valores confirmados en su campo correcto. | `001/SC-001`; `002/SC-001`; recorrido integrado. |
| SC-002 | Recorrido escrito y descarga mediante teclado, con preguntas, errores y progreso anunciados. | `001/SC-003`; accesibilidad transversal en 002 y 003. |
| SC-003 | Ninguna transcripción guardada como confirmada sin acción explícita. | `003/SC-001` |
| SC-004 | Ninguna respuesta confirmada perdida al retomar una sesión vigente. | `001/SC-002`; `002/SC-004`; `003/SC-004` |
| SC-005 | Todas las explicaciones del ejemplo muestran su origen y conservan las condiciones obligatorias. | `002/SC-002` |
| SC-006 | Prueba exploratoria con tres personas: objetivo de al menos dos completando seis campos en hasta diez minutos sin que otra persona introduzca sus respuestas; registrar también fallos. | Evaluación global del MVP. |
| SC-007 | URL pública, repositorio con instrucciones y video funcional de máximo cinco minutos. | Entrega global del MVP. |

## Estado del proceso SDD

- Spec Kit inicializado y constitución vigente.
- Las tres specs están listas para planificar, con sus checklists documentales.
- Funcionalidad activa para continuar: `001-formulario-guiado`.
- El formulario de 001 y los comportamientos de captura y voz están definidos.
  Datos, región/servicios objetivo, OCR/IA, límites y verificación se concretan en
  los documentos compartidos del índice de decisiones.
- Los planes y tareas de cada entrega se generarán en sus etapas `plan` y `tasks`.
- La implementación y su comprobación todavía están pendientes.

Las entregas globales y pruebas integradas se comprobarán después de incorporar las
funcionalidades. Se mantendrán sus criterios en esta visión para evitar repetirlos
con variantes contradictorias en cada spec.
