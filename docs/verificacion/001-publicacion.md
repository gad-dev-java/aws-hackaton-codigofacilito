# Publicación verificada de 001 — v0.1.6

Fecha local: 2026-12-13 (America/Lima). Commit `336bf06ea133f3cdd75f52db977a8b2cc38d1ef6`, región us-east-2.

- [Aplicación pública](https://main.d2kvf14s4pkxpo.amplifyapp.com). Amplify main, job 4: SUCCEED.
- [CI del tag aprobado](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/actions/runs/49132696309).
- 71/71 tareas comprobadas; [correcciones T068–T071](001-convergencia-final.md).

## Resultado observado

| Verificación | Resultado |
|---|---|
| CI | Maven verify, 67 pruebas Angular y 28 recorridos Chromium/WebKit aprobados |
| Recorrido público | 30 comprobaciones aprobadas: formulario, recuperación, edición, PDF, autorización y revocación |
| Infraestructura | 25 controles AWS aprobados; ZIP Lambda exacto de CI y seis recursos Java/Angular coincidentes |
| Textos máximos | API pública guarda 80/140 grafemas, PDF de una página, seis campos íntegros, fuente mínima 12 pt; render legible |
| Migración | Sesión v0.1.4 conserva respuestas y revisión 5; PDF viejo 409, nuevo READY |
| Inmutabilidad | Nueve objetos anteriores conservan VersionId y SHA; conjunto nuevo publicado desde el artefacto |
| Contador acumulado | Conservado: 8 antes, 11 en la comprobación posterior |

El PDF de máximos tiene 301031 bytes y SHA-256 `9f7eedc27c976677397bf0a613fe38e5c80562be8c1832def124935e923344b4`.
Sus seis valores se cotejaron con los confirmados. [Resumen sanitizado](001-maximos-v0.1.6.json).
El PDF normal tiene 300146 bytes y el migrado 300203 bytes.
Las sesiones de migración, máximos, smoke y medición se revocaron.

## Rendimiento observado

Inicio de medición: `2026-12-13T19:17:22.959Z`. Cliente Windows, HTTPS público, Lambda
Java 21/1024 MiB. [Muestras completas](001-rendimiento.json), p95 de rango próximo.

| Operación caliente | Muestras | Media | p95 | Meta |
|---|---:|---:|---:|---|
| GET sesión | 20 | 144 ms | 151 ms | ≤2000 ms |
| PATCH respuesta | 20 | 180 ms | 198 ms | ≤2000 ms |
| POST generación nueva | 20 | 557 ms | 698 ms | ≤10000 ms |
| POST reutilización | 2 | 181 ms | 196 ms | Diagnóstico separado |
| POST replay | 2 | 147 ms | 148 ms | Diagnóstico separado |

Las tres metas se cumplen. Preparación y calentamiento quedan fuera de las veinte
muestras; se usan tres sesiones y 1/10/10 generaciones. Reutilización y replay se
miden aparte. Intervalo mínimo entre inicios de solicitudes: 350 ms, sin reintentar
automáticamente mutaciones ni reiniciar CONTROL#DEMO. La primera salud observada
por el medidor (382 ms) también queda fuera del p95.

## Repetir las comprobaciones

~~~powershell
node scripts/smoke-public.cjs
node scripts/smoke-wide-pdf.mjs
node scripts/performance-public.mjs
pwsh -NoProfile -File scripts/verify-aws-deployment.ps1 -ArtifactDirectory .local/releases/v0.1.6
~~~

La migración se prepara antes de actualizar con smoke-legacy-export.mjs prepare y
se verifica después con verify, siempre sobre una sesión propia con datos ficticios.
PDF, renders, credenciales de prueba y logs completos permanecen en .local.

Se conserva la confirmación manual previa de Brave/NVDA, teclado y zoom 200%.
Esta ejecución no se presenta como una nueva prueba manual NVDA. Android físico,
voluntarios, OCR/IA (002), voz (003) y video final siguen pendientes del MVP completo.

## Historial

[Publicación de v0.1.4 y antecedentes](001-publicacion-v0.1.4.md),
[muestras de v0.1.4](001-rendimiento-v0.1.4.json).
