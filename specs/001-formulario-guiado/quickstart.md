# Guía de ejecución y validación: 001

Fecha: 2026-12-12. **Implementación local ejecutada.** Backend, frontend, wrappers,
plantilla PDF y Compose disponibles. Build, contrato TCP, PDF, recuperación y dos
motores de navegador verificados; usuario confirmó NVDA/zoom nativo en Brave tras reiniciar.
Véase [resultados](../../docs/verificacion/resultados.md). La publicación AWS se registra
por separado y no se presume completada por aprobar las pruebas locales.

## 1. Preparación

Trabajar desde la raíz del proyecto en PowerShell. Herramientas: JDK 21, Node
24.14.0, npm 11.21.1, Docker con contenedores Linux, AWS CLI v2 y SAM CLI para la
comprobación AWS. El backend incluirá Maven Wrapper 3.9.16; no depender del Maven
global. Registrar versiones al ejecutar.

```powershell
java -version
node --version
npm --version
docker version
```

Los datos de todos los recorridos serán ficticios. Contratos:
[HTTP](contracts/openapi.yaml), [UI](contracts/ui-flow.md),
[texto](contracts/text-rules.json) y [casos](contracts/validation-cases.json).

## 2. Entorno local reproducible

Compose debe fijar el digest de DynamoDB Local de [research.md](research.md), publicar
solo 127.0.0.1:8000 y conservar un volumen. local-init debe crear idempotentemente
la tabla, el control de demo y los recursos de ejemplo bajo .local, sin borrar
sesiones existentes ni usar endpoints AWS. Verifica perfil/endpoint local y usa
credenciales ficticias limitadas a sus llamadas; no modifica perfiles globales.

```powershell
docker compose -f infra/local/compose.yaml up -d dynamodb
node scripts/finalize-template-manifest.mjs --check
.\scripts\local-init.ps1
.\backend\mvnw.cmd -f backend/pom.xml clean install
npm --prefix frontend ci
```

Iniciar API en una terminal:

```powershell
.\backend\mvnw.cmd -f backend/api/pom.xml -Plocal spring-boot:run "-Dspring-boot.run.profiles=local"
```

Iniciar Angular en otra:

```powershell
npm --prefix frontend start -- --host localhost --port 4200
```

API en http://localhost:8080/api/v1; interfaz en http://localhost:4200.
`-Plocal` selecciona el empaquetado Maven; `spring-boot.run.profiles=local` selecciona
adaptadores/configuración Spring. Ambos tienen propósitos distintos.
Los objetos quedan en .local/objects, fuera del servidor estático.
No alternar localhost con 127.0.0.1 en la SPA: cambia el origen del almacenamiento.

Resultado esperado: abrir el ejemplo muestra seis preguntas con guía preparada,
sin llamadas a Textract, Bedrock, Polly o Transcribe y sin credenciales AWS reales.

El manifiesto se genera una vez durante la preparación de recursos de T025,
después de T022 y T023. En los arranques y builds habituales solo se utiliza
`--check`: falla si hay archivos ausentes o hashes distintos y no modifica la
definición. Una discrepancia requiere revisar los recursos y su versión;
la aplicación no regenera hashes para aceptarla.

## 3. Comprobación inicial del stack

```powershell
.\backend\mvnw.cmd -f backend/pom.xml help:effective-pom "-Doutput=target/effective-pom.xml"
.\backend\mvnw.cmd -f backend/pom.xml dependency:tree
.\backend\mvnw.cmd -f backend/pom.xml -Plambda -pl api -am clean package
```

Comprobar en la salida/artefactos:

- Release 21 y Lombok processor 1.18.48; Lombok ausente de runtime.
- Boot 4.0.10, Function 5.0.6, SDK 2.60.4, Jackson 3.2.4 y anotaciones/BOM 2.22.4.
- ZIP de API con handler/clases y recursos en raíz, dependencias en lib, sin
  BOOT-INF ni Tomcat embebido; fuente/PDF sin filtrado y TTF con el hash acordado.
- Handler HTTP API v2: respuesta JSON, autorización/error y PDF binario.
  Para PDF: isBase64Encoded=true, Content-Type application/pdf,
  Content-Disposition correcto y SHA-256 de bytes decodificados igual al PDF original.

Si esta comprobación falla, corregir la integración antes de ampliar el recorrido;
actualizar el catálogo si una versión debe cambiar dentro del stack acordado.

## 4. Smoke HTTP local

Ejemplo de validación con PowerShell; no imprimir ni registrar accessToken.
Convertir cuerpos a bytes UTF-8 para preservar acentos en PowerShell.

```powershell
$apiBase = 'http://localhost:8080/api/v1'
$createJson = @{templateId='taller-demo'; templateVersion='v1'; inputMode='EXAMPLE'} | ConvertTo-Json
$created = Invoke-RestMethod -Method Post -Uri "$apiBase/sessions" -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($createJson))
$sessionId = $created.session.sessionId
$sessionRevision = $created.session.revision
$sessionHeaders = @{Authorization="Bearer $($created.accessToken)"}
$demoAnswers = [ordered]@{
    nombreCompleto='María O’Connor Demo'
    domicilio='Camino Ejemplo s/n'
    distrito='centro'
    taller='manualidades'
    turno='manana'
    apoyoPreferido=$null
}
foreach ($fieldId in $demoAnswers.Keys) {
    $writeHeaders = $sessionHeaders.Clone()
    $writeHeaders['Idempotency-Key'] = [guid]::NewGuid().ToString()
    $answerJson = @{value=$demoAnswers[$fieldId]; confirmed=$true; expectedRevision=$sessionRevision} | ConvertTo-Json
    $snapshot = Invoke-RestMethod -Method Patch -Uri "$apiBase/sessions/$sessionId/answers/$fieldId" -Headers $writeHeaders -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($answerJson))
    $sessionRevision = $snapshot.revision
}
$exportHeaders = $sessionHeaders.Clone()
$exportHeaders['Idempotency-Key'] = [guid]::NewGuid().ToString()
$exportJson = @{expectedRevision=$sessionRevision; reviewConfirmed=$true} | ConvertTo-Json
$export = Invoke-RestMethod -Method Post -Uri "$apiBase/sessions/$sessionId/export" -Headers $exportHeaders -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($exportJson))
New-Item -ItemType Directory -Path '.local/verification' -Force | Out-Null
Invoke-WebRequest -Uri "$apiBase$($export.downloadPath)" -Headers $sessionHeaders -OutFile '.local/verification/inscripcion.pdf'
```

Resultado esperado: revision 6, seis respuestas confirmadas, apoyo No indicado,
PDF de una página con las etiquetas de Manualidades/Mañana y el mismo nombre/domicilio.
Abrir y revisar el archivo, además de comparar valores AcroForm mediante las pruebas.
No presentar solo un HTTP 200 como prueba de legibilidad.

## 5. Recorridos de aceptación

| Caso | Pasos / resultado esperado | Referencia |
|---|---|---|
| P1 completo | Inicio → ejemplo → seis preguntas → revisión → descargar. Revisar seis valores/etiquetas en web y PDF. | SC-001, SC-005 |
| Omisión | Omitir apoyo después de tener otro guardado; muestra No indicado. Exportar también con cinco obligatorios y apoyo no visitado. | FR-003, FR-008 |
| Edición | Desde revisión cambiar solo taller; conserva turno y las demás respuestas. Tras exportar, editar invalida PDF anterior; nueva exportación refleja la revisión nueva. | FR-004, FR-006, FR-007 |
| Texto | Ejecutar todos los fixtures, tildes NFC/combinadas, apóstrofos, guion y máximos 80/140; sin recortes ni caracteres sustituidos. | FR-004, FR-013, SC-005 |
| P2 recuperar | Guardar tres campos, cerrar/reabrir mismo navegador; repetir reiniciando API con volumen/archivos conservados. Recupera último avance confirmado. | FR-005, SC-002 |
| Guardado incierto | Interrumpir respuesta después del commit; reintentar misma intención. Una revisión, una escritura; después de replay hacer GET. | FR-011 |
| Carrera | Dos pestañas envían diferente cambio con la misma expectedRevision. Una confirma; la otra recibe 409 y conserva borrador. | FR-004, FR-011 |
| Exportación incierta | Interrumpir generación/publicación; reintentar con la misma clave. Reconciliar objeto, sin duplicar generación ni publicar revisión antigua. | FR-007, FR-011 |
| Autorización | Sin Bearer 401; token correcto de otra sesión/UUID desconocido 404; token propio vencido/revocado 410 sin contenido. PDF ajeno 404 y anterior 409. | FR-009, SC-004 |
| Borrado | Cancelar conserva avance/foco; confirmar devuelve 204 y bloquea nuevas lecturas/escrituras/descargas. Repetir DELETE propio hasta vencimiento devuelve 204. | FR-009 |
| Fallos | 422, 429 por frecuencia/cuota, 503 y errores básicos del gateway no se anuncian como guardado; no bucles de retry. | FR-011 |
| Privacidad | Revisar logs, almacenamiento y URLs: sin respuestas/tokens completos; objetos fuera de acceso público. | FR-012 |

Pruebas de fecha usan Clock controlado y fixtures internos; no esperar 24 h ni
exponer parámetros públicos para alterar reloj/autorización.
La carrera se prueba con DynamoDB Local, además de pruebas unitarias.

## 6. Accesibilidad y comprobaciones automatizadas

```powershell
.\backend\mvnw.cmd -f backend/pom.xml verify
npm --prefix frontend test -- --watch=false
npm --prefix frontend run build
npm --prefix frontend run e2e
```

El proyecto definirá test/build/e2e con las versiones del plan. Playwright usa
Chromium y WebKit; instalar sus navegadores desde la dependencia local fijada si
el entorno no los tiene. Verificar en Windows con Chrome + NVDA, Edge y Android
Chrome según disponibilidad; registrar versiones y cualquier entorno no ejecutado.

Completar con teclado y NVDA sin usar ratón: pregunta/ayuda/opciones, error,
guardado, progreso, editar/volver, omitir y descargar. Comprobar un anuncio por
evento, foco visible y retorno al botón Editar correspondiente. Probar los anchos
320/390/768/1280 px, texto 24 px y zoom 200%. Esta revisión manual no se sustituye
con un conteo de atributos ARIA ni con una descarga automatizada.

## 7. Comprobación AWS de 001

Después del build Lambda y de crear la plantilla SAM:

```powershell
sam validate --template-file infra/template.yaml --lint
sam build --template-file infra/template.yaml
```

Metadata SkipBuild conserva el ZIP Maven preconstruido. CodeUri es relativo a
infra/template.yaml y apunta al artefacto ZIP de backend/api/target.
Desplegar con el perfil del equipo e inputs privados del
[perfil de demo](../../infra/demo-config.yaml); publicar Angular mediante Amplify,
con API_BASE_URL como única configuración pública de acceso. No se crea una cuenta
ni se configura AWS desde este documento.

Verificar desde URL pública en navegador sin consola AWS: ejemplo, guardado,
recuperación, edición y descarga. Revisar CORS exacto, IAM, S3 privado/versionado,
TTL lógico, límites de admisión, no-store y contenido binario real de HTTP API.
La ruta profunda de la SPA debe volver a index.html sin interceptar archivos
estáticos. No presentar la prueba local como verificación del despliegue.

Registrar tiempos calientes y fríos por separado y resultados reales en
[resultados.md](../../docs/verificacion/resultados.md), con fecha, versión,
entorno, esperado/observado y evidencia sin datos sensibles. Dejar como no ejecutado
todo lo que no se haya probado. El video y la URL final integrarán también 002/003
cuando esas entregas estén implementadas.

## 8. Comprobación documental realizada

El 2026-12-12 se validaron los artefactos de diseño con openapi-spec-validator
0.9.0 y JSON Schema Draft 2020-12, y los fixtures con Intl.Segmenter de Node:

| Revisión | Resultado observado |
|---|---|
| OpenAPI compartido y proyección 001 | Estructura y referencias válidas; seis operaciones canónicas y mismos códigos de respuesta. |
| Instancias de esquema de 001 | Cinco válidas aceptadas y cuatro negativas rechazadas, incluidos UPLOAD y guía GENERATED. |
| Contrato de texto | 38 casos con resultados esperados coherentes en normalización, catálogo, error y longitud por grafemas. |
| Cobertura de caracteres del TTF | Repertorio congelado desde cmap: 1168 letras latinas y 111 marcas, más los caracteres adicionales cubiertos por la fuente. |
| Documentos | Enlaces locales resueltos; plan con los 13 FR y cinco SC, sin marcadores de plantilla. |

Estas comprobaciones no ejecutan validadores de la futura aplicación ni prueban
la composición visual del PDF. La equivalencia Java/Angular, el guardado,
la accesibilidad y AWS continúan como NO EJECUTADO.
