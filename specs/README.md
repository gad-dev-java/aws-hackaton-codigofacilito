# Especificaciones de PasoClaro

La [visión del MVP](../docs/vision-mvp.md) conserva el alcance completo, los criterios
globales y la matriz de los requisitos originales. Cada carpeta define una entrega funcional.

| Funcionalidad | Estado | Revisión documental | Dependencias |
|---|---|---|---|
| [001 Formulario guiado](001-formulario-guiado/spec.md) | Recorrido escrito publicado en AWS. [Estado de tareas y pendientes](001-formulario-guiado/tasks.md); [evidencia por versión](../docs/verificacion/001-publicacion.md). | [Checklist](001-formulario-guiado/checklists/requirements.md) | Ninguna previa. |
| [002 Captura y explicaciones](002-captura-explicaciones/spec.md) | Lista para planificar | [Checklist](002-captura-explicaciones/checklists/requirements.md) | 001. |
| [003 Interacción por voz](003-interaccion-voz/spec.md) | Lista para planificar | [Checklist](003-interaccion-voz/checklists/requirements.md) | 001; integración con 002 en la demo final. |

La funcionalidad activa se registra en [feature.json](../.specify/feature.json) y queda
seleccionada como `specs/001-formulario-guiado`. Para trabajar otra funcionalidad,
Spec Kit debe utilizar el directorio correspondiente como contexto.

El flujo por funcionalidad es especificar, aclarar cuando corresponda, planificar,
generar tareas, analizar, implementar y comprobar convergencia. Los checklists actuales
evalúan los documentos; no representan pruebas ejecutadas de la aplicación.

001 dispone de un recorrido publicado. Las tareas indican el trabajo comprobado
y las correcciones pendientes; el registro de publicación conserva la evidencia
de cada versión. Se ejecuta implement para las tareas pendientes y converge para
reevaluar la cobertura del incremento.
Los planes de 002/003 y las tareas de cada entrega se generarán durante sus etapas.
Las decisiones comunes permanecen en la [constitución](../.specify/memory/constitution.md),
la [arquitectura](../ARQUITECTURA.md) y las [dependencias](../DEPENDENCIAS.md).
