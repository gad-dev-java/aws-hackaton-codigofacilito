# Convergencia de 001

Las correcciones de T061–T067 mantienen el formulario lógico `taller-demo / v1`,
sus seis campos y el contrato público de seis operaciones. Captura/IA y voz siguen
fuera del incremento.

| Tarea | Cambio y comprobación local |
|---|---|
| T061 | 422 por campo: mensaje asociado al control, aria-invalid, foco y corrección sin perder borrador. Regresión de pregunta y recorrido Chromium/WebKit. |
| T062 | Jakarta Validation retirado de common; Bean Validation permanece en los requests de api. Compilación y fixtures de common aprobados. |
| T063 | Validación canónica antes de reservar, generar o reutilizar PDF; rechaza valores/etiquetas inconsistentes sin consumir cuota. Pruebas con DynamoDB Local y replay/CAS. |
| T064 | PDF en blanco/rellenado con identificación visible y metadatos de plantilla separados de la revisión. Una página, fuente embebida y valores máximos revisados. Sesión antigua regenerada en prueba de integración sin perder respuestas ni revisión. Migración AWS v0.1.2 → v0.1.4 aprobada sin pérdida de respuestas/revisión; tres recursos legacy sin cambios. |
| T065 | Descarga terminal: limpia solo el acceso afectado y lleva a avance no disponible. Mantiene estado ante red, 429/503, PDF inexistente/antiguo y respuestas tardías de otra sesión. |
| T066 | Verificación de SHA, una sola versión de common, igualdad de recursos Java/Angular y extracción desde el artefacto. Seis pruebas incluyen checkout ajeno, adulteración y formato histórico. |
| T067 | Medidor preparado con 20 GET/PATCH/generaciones, reutilización/replay separados, tres sesiones y revocación. Cuatro pruebas del medidor aprobadas; ejecución AWS aprobada con 20 muestras por operación. |

Verificación local del 2026-12-13 (America/Lima): Maven verify, compilación Lambda,
62 pruebas Angular y build de producción aprobados; 26 recorridos Chromium/WebKit
aprobados. Los seis recursos Java/Angular y el ZIP Lambda superan sus verificadores.
Las seis pruebas del inspector de artefactos y las cuatro del medidor también pasan.
Un artefacto local con revisión centinela se verificó y extrajo sin leer la plantilla
del checkout; no se utiliza para desplegar. La publicación usará exclusivamente el
artefacto CI del commit etiquetado. Los resultados AWS y sus muestras están registrados en [001-publicacion.md](001-publicacion-v0.1.4.md) y [001-rendimiento.json](001-rendimiento-v0.1.4.json).

## Recursos inmutables y sesiones anteriores

Las reglas y los campos siguen siendo v1. La corrección de su representación PDF
produce un nuevo conjunto inmutable de recursos: `templates/taller-demo/v1/bundles/`
seguido del SHA-256 de schema.json. El manifiesto incluye el hash del PDF y se
verifica antes de empaquetar y publicar. No se sobrescriben los objetos legacy ni
otros conjuntos existentes. La guía conserva su contenido y sus referencias versionadas.

Cada nueva exportación guarda internamente templateAssetHash. Una exportación
anterior sin esa huella o con otra plantilla se presenta como OUTDATED; las respuestas
y su revisión permanecen intactas y la persona confirma la regeneración. JsonInclude
omite la propiedad cuando está ausente para que el CAS sobre registros antiguos
compare la misma representación física. Las versiones anteriores a este cambio no
deben utilizarse para leer exportaciones nuevas sin revisar la compatibilidad del modelo.

El identificador determinista de una generación pendiente incluye la huella de la
plantilla. Un reintento interrumpido en la versión anterior conserva su reserva de
cuota y genera un PDF identificado, sin reutilizar ni reemplazar el objeto antiguo.
La regresión se reprodujo antes del cambio y se comprueba con DynamoDB Local.

El ZIP de API declara su formato de recursos. El verificador extrae la plantilla de
common y compara sus seis archivos con los del ZIP Angular. El publicador usa esos
bytes, incluidos al publicar desde otro checkout. Para un stack existente sube primero
el conjunto nuevo y después actualiza Lambda; las sesiones anteriores siguen usando
los objetos que ya estaban publicados. Los artefactos históricos conservan su formato
original y sus verificaciones, sin tomar plantillas del árbol de trabajo actual.

## Comprobaciones posteriores al despliegue

~~~powershell
node scripts/smoke-public.cjs
node scripts/smoke-legacy-export.mjs verify
node scripts/performance-public.mjs
pwsh -NoProfile -File scripts/verify-aws-deployment.ps1 -ArtifactDirectory RUTA_ARTEFACTO
~~~

Antes de actualizar se prepara una sesión propia con `smoke-legacy-export.mjs prepare`.
El medidor utiliza datos ficticios, limita el inicio de solicitudes a intervalos de
350 ms, reparte 20 generaciones entre dos sesiones de diez y usa una tercera para
calentar. Las reutilizaciones y replays no cuentan como generación. Revoca las
sesiones al terminar y no reinicia CONTROL#DEMO. Los tokens y resultados detallados
se conservan solo en .local, excluido de Git.

## Cierre observado — 2026-12-13

Las tareas T001–T067 están comprobadas. v0.1.4 está desplegada desde el artefacto CI
del tag: 30 comprobaciones públicas y 25 controles AWS aprobados. La migración de
una sesión creada en v0.1.2 conserva sus cinco respuestas y revisión 5; el PDF viejo
devuelve 409 y el nuevo presenta seis campos y la identificación visible.

Se revisaron los renders del PDF migrado y del recorrido público, además del PDF
de máximos local. No se repitió la prueba manual NVDA: se conserva la confirmación
previa del usuario en Brave; las regresiones nuevas se cubren con pruebas de
componentes y recorridos Chromium/WebKit.

El medidor obtuvo p95 GET 141 ms, PATCH 194 ms y generación 843 ms, con 20 muestras
calientes por operación y cumplimiento de las tres metas. Reutilización y replay
se registran aparte; las tres sesiones se revocaron. Este cierre de implementación
no sustituye una nueva evaluación con `speckit-converge`.
