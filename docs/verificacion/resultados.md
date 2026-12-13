# PasoClaro: registro de resultados

Estado al 2026-12-13: **001 IMPLEMENTADA Y VERIFICADA EN AWS (v0.1.6), 71/71 tareas**.
La validación manual local de Brave/NVDA fue confirmada por el usuario.
OCR/IA, voz y la evaluación con voluntarios siguen pendientes para 002/003.
[Evidencia pública y métricas](001-publicacion.md).

## Evidencia documental disponible

- Formulario, pantallas y contrato definidos.
- Vista de diseño: 22 comprobaciones de interacción y disposición registradas.
- OpenAPI: estructura, doce archivos JSON de ejemplo y veintitrés casos inválidos
  revisados. No equivale a solicitudes reales al backend.
- AWS CLI y SAM disponibles; perfiles requieren renovar el inicio de sesión.
- Perfil de demo contrastado con OpenAPI y esquema de IA comprobado con un ejemplo
  válido y ocho salidas estructuralmente inválidas rechazadas. No comprueba semántica
  de modelos ni ejecución de los dieciséis documentos planificados.
- Plan 001: proyección de seis operaciones OpenAPI válida; cinco instancias de
  esquema aceptadas y cuatro negativas rechazadas; 38 fixtures de texto/catálogos
  coherentes con sus resultados esperados. Repertorio cotejado con el TTF fijado.
  Detalle en [quickstart de 001](../../specs/001-formulario-guiado/quickstart.md).
  Son comprobaciones del diseño, sin ejecución de la aplicación ni PDF generado.

## Estado actual de la aplicación

| Grupo | Estado | Evidencia |
|---|---|---|
| Primer build y compatibilidad de dependencias | PASÓ LOCAL | Maven verify y perfil lambda; Angular build. Véase registro inferior. |
| Contrato contra backend real | PASÓ LOCAL | 14 solicitudes TCP y validación OpenAPI; prueba HTTP de la historia. |
| Concurrencia, idempotencia y expiración | PASÓ | CAS, replay, lease, cuota, recuperación, revocación y vencimiento con reloj controlado. |
| OCR, IA y dieciséis documentos | NO EJECUTADO | Fixtures definidos, archivos pendientes. |
| Polly/Transcribe reales | NO EJECUTADO | Pendiente de acceso e integración. |
| PDF y descarga por API | PASÓ LOCAL Y AWS | Seis campos y fuente embebida; descarga HTTP binaria, revisión, autorización y borrado verificados. |
| Navegadores, teclado y NVDA | PASÓ LOCAL en entornos registrados | Chromium/WebKit automatizados; usuario confirmó Brave/NVDA, teclado y zoom 200%. Teléfono físico no ejecutado. |
| Tres voluntarios | NO EJECUTADO | Pendiente; no hay cifras de impacto observadas. |
| URL, repositorio y video final | URL Y REPOSITORIO PUBLICADOS | [Demo](https://main.d2kvf14s4pkxpo.amplifyapp.com) y repositorio públicos; video final pendiente del MVP completo. |

Cada entrada de ejecución añadirá fecha, commit, entorno, pasos, esperado, observado,
estado PASÓ/FALLÓ/NO EJECUTADO y evidencia. Las cifras se obtendrán de esas ejecuciones.

## Base técnica 001 — 2026-12-12

Rama `feature/001-formulario-guiado`, base `f8fc3f7`, cambios de implementación
todavía sin commit. Windows, Java 21.0.9, Maven Wrapper 3.9.16, Node 24.14.0.

- `backend/mvnw.cmd -B -ntp -f backend/pom.xml verify`: PASÓ.
- Perfil `-Plambda clean verify`: PASÓ; dos pruebas JUnit, sin errores.
- Adaptador HTTP API v2 real: health JSON 200, autorización mal formada 401,
  sesión desconocida 404; PDF de una página con Base64 y bytes idénticos al original.
  La ruta binaria adicional existe únicamente en las clases de prueba importadas.
- Almacén privado local: dos versiones independientes, puntero a versión actual,
  rechazo de traversal y limpieza limitada al prefijo: PASÓ.
- ZIP Lambda: clases en raíz, dependencias en lib, 53.96 MiB sin comprimir;
  sin BOOT-INF, Tomcat embebido, Lombok ni transportes Apache/Netty del SDK.
- Effective POM/árbol: Lombok 1.18.48 procesó los builders; SDK 2.60.4,
  Jackson 3.2.4 y compatibilidad Jackson 2.22.4 resueltos según los BOM.
- DynamoDB Local persistente inicializado dos veces sin reiniciar el contador.
- Angular production build: PASÓ. Auditoría npm: cero altas/críticas,
  catorce moderadas en herramientas de desarrollo; detalle en 001-arranque.md.

Logs privados reproducibles en `.local/http-v2-gate.log`,
`.local/lambda-package.log` y `.local/dependency-evidence.log`, excluidos de Git.
Esto no acredita todavía el formulario, el PDF final ni el despliegue AWS.

## US1 — 2026-12-12

Maven verify pasó con pruebas de validador, arranque TCP/Lambda, contrato HTTP,
PDF, almacenamiento privado y tres pruebas de transacciones reales en DynamoDB Local.
Los 38 fixtures compartidos pasan tanto en Java como en TypeScript.
Vitest: 40 pruebas aprobadas. Angular production build aprobado.

Smoke TCP: 14 solicitudes, respuestas conformes a SessionCreated001,
SessionSnapshot001 y ExportResource; PDF autenticado de 300146 bytes.
Playwright: recorrido con validación, edición/retorno, omisión y descarga aprobado
en Chromium y WebKit. La matriz de teclado/disposición pasa en cuatro pruebas
adicionales. PDF de máximos renderizado y revisado visualmente.

La API local excluye ServerlessAutoConfiguration; una prueba TCP comprueba que
inicia Tomcat. El handler Lambda conserva su contenedor HTTP v2 separado.
La evidencia de accesibilidad parcial está en 001-us1-accesibilidad.md.
No hay aún evidencia NVDA ni publicación en AWS.

## Cierre local antes de CI — 2026-12-12

- Suite Playwright completa: 22/22 aprobados con los servidores activos. Incluye
  nueva exportación, recuperación, dos pestañas, creación simultánea, almacenamiento
  bloqueado, borrado y expiración simulada.
- Vitest: 46/46 aprobados, incluidos interceptor por origen y GET antiguo.
- Maven verify aprobado; ZIP de producción arrancado aisladamente con perfil lambda,
  sin Tomcat ni clases de prueba; health 200. Manifiesto LF verificado en Java/Angular.
- HTTP real: 14 solicitudes conformes a OpenAPI y descarga privada de 300146 bytes.
- Confirmación manual del usuario: Brave con NVDA, seis campos, corrección, descarga,
  recuperación y zoom nativo 200% sin controles ocultos ni anuncios repetidos.
- CloudFormation/SAM preparado para us-east-2; reserva exclusiva omitida por la
  cuota compartida de 10 aprobada. Publicación todavía pendiente en este registro.

## Publicación 001 — 2026-12-12

v0.1.2 publicada y verificada: 30 comprobaciones funcionales y 24 de recursos AWS.
CI: Maven verify, 49 Vitest y 22 Playwright aprobados. El PDF público se inspeccionó
y renderizó; salud 200, recuperación, edición y revocación aprobadas.
Detalles y latencias en [001-publicacion.md](001-publicacion.md).
Los apartados anteriores conservan el estado histórico de cada fase.

## Correcciones de convergencia — 2026-12-13

T061–T067 comprobadas e incorporadas a v0.1.4: validación accesible de 422,
dependencias de common, revalidación de exportaciones, PDF identificado y recursos
inmutables, recuperación de descargas terminales y medición completa.

Maven verify, 62 Vitest, 26 Playwright, seis pruebas del inspector de artefactos y
cuatro del medidor: PASÓ. Publicación desde el artefacto del tag, 30 comprobaciones
públicas, 25 controles AWS y migración de una sesión anterior: PASÓ. Tres objetos
legacy conservan su VersionId/hash y CONTROL#DEMO no se reinició.

20 muestras calientes por operación: p95 GET 141 ms, PATCH 194 ms, generación de
PDF 843 ms; las tres metas se cumplen. Reutilización/replay y arranque frío se
registran aparte. Sesiones de prueba revocadas. [Muestras](001-rendimiento.json) y
[evidencia completa](001-publicacion.md). Se conserva la prueba manual NVDA previa;
no se presenta como una nueva ejecución manual.

## T068–T071 — 2026-12-13

Las cuatro correcciones se verificaron en v0.1.6: 67 pruebas Angular, 28 recorridos,
30 comprobaciones públicas y 25 controles AWS aprobados. Máximos latinos de 80/140
grafemas descargados íntegros a ≥12 pt; sesión anterior migrada y nueve objetos
S3 conservados. Las tres metas de rendimiento se cumplen; muestras y evidencia en
[publicación](001-publicacion.md). No se afirma una nueva prueba manual NVDA.
