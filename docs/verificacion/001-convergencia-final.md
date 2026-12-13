# Correcciones T068–T071 de 001

Fecha local: 2026-12-13 (America/Lima). Se mantienen `taller-demo / v1`, sus seis
campos, los límites de 80/140 grafemas y el contrato público. La aplicación v0.1.6 se publicó desde el artefacto CI del tag aprobado.

| Tarea | Cambio | Evidencia local |
|---|---|---|
| T068 | Los reintentos comunican también el fallo a la pantalla. Pregunta reutiliza el tratamiento de campo del primer intento; revisión/preparación enfocan su resumen. | Cinco regresiones nuevas: red/503 → 422 para texto/selección, mismo cuerpo/clave, foco único, asociación accesible, borrador y valor confirmado conservados; error global sin campo. Antes fallaban las cinco; después pasan. |
| T069 | Áreas PDF de 62/82 pt para nombre/domicilio, sin reducir fuente ni repertorio. | PDFBox reproducía EXPORT_UNAVAILABLE con letras admitidas. Ahora 80/140 repeticiones de U+01C4 y U+A74E caben en una página, seis valores completos y apoyo No indicado. Se inspeccionan los operadores de fuente de las apariencias: todos ≥12 pt. Ambos renders se revisaron sin recortes ni superposición. AWS: máximos y migración aprobados; nueve objetos anteriores conservados. |
| T070 | ServiceIds sustituible por inyección; UUID aleatorio por defecto. | La prueba fallaba al ignorar el ID suministrado. Después comprueba sessionId, token válido, dos propietarios controlados tras interrupción/lease vencida, mismo exportId, respuestas/revisión y una sola reserva de generación; replay/reutilización no solicitan otros IDs. |
| T071 | Índice y README enlazan el estado de tareas y la evidencia por versión. | Se retira el conteo fijo de 60/67 y se distinguen pendientes, entregas publicadas y registros históricos. |

Maven verify y los 67 tests Angular aprobaron; el build Angular y el ZIP Lambda
aprobaron. Los recursos Java/Angular coinciden con el manifiesto. El test de tamaño
mínimo real del PDF también pasó después de la verificación completa de backend.
La comprobación HTTP de máximos también pasó: guarda 80/140 grafemas, genera y
descarga el PDF de seis campos y revoca su sesión. Se incorpora al workflow CI.
Los 28 recorridos Chromium/WebKit aprobaron, incluido 503 → reintento 422 →
corrección sin perder el borrador ni cambiar la intención pendiente. Las comprobaciones AWS también aprobaron; véase [publicación](001-publicacion.md).

Los logs, los PDF y sus renders permanecen en .local/verification. No se presenta
esta ejecución como una nueva prueba manual de NVDA; se conserva el registro previo
del usuario y se comprueba automáticamente la regresión de foco/asociación.

La corrección de presentación produce un nuevo conjunto inmutable de recursos,
extraído del ZIP CI. Los conjuntos anteriores y sus referencias se conservan.
Las exportaciones anteriores requieren regeneración, sin perder respuestas ni revisión.

## Cierre observado

T068–T071 comprobadas; 71/71 tareas cerradas. Migración desde v0.1.4, PDF público
de máximos con seis valores íntegros y ≥12 pt, 30 comprobaciones públicas y 25
controles AWS aprobados. Nueve objetos anteriores y el contador se conservaron.
Las tres metas de rendimiento se cumplen con 20 muestras por operación.
