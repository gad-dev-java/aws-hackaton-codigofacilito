# Guía de ejecución y validación:002

Fecha:2026-12-13. **Diseño, no resultados de implementación.** Los comandos base
existen; ampliaciones002, fixtures y smoke se construirán mediante tasks. Esta guía
no acredita endpoints002 disponibles. Conservar la evidencia publicada de001.

## 1. Preparación

Desde la raíz en PowerShell: Java21, Node24.14.0/npm11.21.1, DockerLinux, Python con
scripts/requirements-verification.txt y AWSCLIv2/SAM para la fase de nube.

```powershell
java -version
node --version
npm --version
docker version
docker compose -f infra/local/compose.yaml up -d dynamodb
.\scripts\local-init.ps1
npm --prefix frontend ci
```

El inicializador ampliado añade campos ausentes sin borrar sesiones ni reiniciar
contadores. No usar credenciales reales en local. Para carreras/limpieza utilizar
la tabla local aislada pasoclaro-e2e-002; solo endpoint loopback permitido.

## 2. Contratos, build y gates tempranos

Después de implementar las ampliaciones:

```powershell
python -B scripts/verify-contracts.py
.\backend\mvnw.cmd -f backend/pom.xml -Plocal clean verify
.\backend\mvnw.cmd -f backend/pom.xml -Plambda package -DskipTests
npm --prefix frontend test -- --watch=false
npm --prefix frontend run build
npm --prefix frontend run e2e
sam validate --lint --template-file infra/template.yaml
```

Ampliar verify-contracts para raíz/001/002, sin cambiar la proyección001:002 tiene
nueve operaciones y ninguna de voz, refs válidas y ejemplos conformes. Backend verify
incluye pruebas del handler desde el ZIP final. Comprobar MAIN_CLASS, recursos de
Spring y evento S3 raw. Verificar ambos ZIP, common idéntico, prompt/esquema/perfil
con hashes y ausencia de dependencias web en worker. No sustituir artefactos CI de
publicación por un build distinto de sam build.

Gates antes de historias: vector SigV4; handler con VersionId/clave escapada; lectura
de filas001 exactas; CAS real con DynamoDB Local; acceso y redacción de logs. Si el
handler no convierte el evento, la prueba debe fallar aunque el módulo compile.

## 3. Validación local

Instalar módulos y abrir API en una terminal:

```powershell
.\backend\mvnw.cmd -f backend/pom.xml -Plocal install -DskipTests
.\backend\mvnw.cmd -f backend/api/pom.xml -Plocal spring-boot:run "-Dspring-boot.run.profiles=local"
```

Angular en otra terminal:

```powershell
npm --prefix frontend start -- --host localhost --port 4200
```

API http://localhost:8080/api/v1; SPA http://localhost:4200. No alternar localhost
con127.0.0.1 al recuperar credenciales. Objetos privados en .local/objects.

S3/OCR/Bedrock locales son puertos controlados: harness interno de tests invoca el
worker con archivos versionados en disco y eventos ficticios. Playwright intercepta
el POST a HTTPS .invalid. No existe ruta pública para inyectar estados o OCR fake.
El perfil lambda rechaza estos adaptadores. Navegar localmente sin harness no
prueba subida/IA; el ejemplo001 sigue funcionando sin servicios de OCR/IA.
CI debe distinguir simulación de reconocimiento real de AWS.

## 4. Matriz de aceptación

| Caso | Comprobación | Resultado esperado |
|---|---|---|
| US1/AC1; FR001/003; SC001 | P01..P05: autorizar/subir y observar etapas | READY solo tras OCR/reconocimiento/guía validada; PDF/JPG/JPEG/PNG correctos |
| US1/AC2; FR004; SC002 | Abrir seis fuentes y revisar salida real | IDs/texto/página/documento correctos; condiciones conservadas |
| US1/AC3; FR005 | Responder, omitir apoyo, editar y descargar | Reglas001, seis valores exactos, una página y fuente≥12pt |
| US2/AC1; FR001 | N01..N04 y mismatch de magic/MIME/tamaño/XFA |422 o REJECTED con acción; sin OCR para bytes inválidos |
| US2/AC2; FR002/006; SC003 | N05..N10 | Formato ajeno, baja confianza e inconsistencia diferenciados; sin READY falso |
| P06; FR002/006 | Instrucción insertada en zona de respuesta | Prompt sin texto ajeno; respuestas no importadas |
| US2/AC3; FR007/009; SC004 | Tres respuestas guardadas, fallo/retry/ejemplo | Valores/revisión/expiry intactos; fuentes del documento actual |
| AI01..AI07; FR004/006 | JSON, IDs, fuente, requisitos, opcionalidad, horario o truncado inválidos | Sin guía parcial; máximo dos llamadas totales; sin fallback GENERATED |
| AI08; FR003/007 | Dos fallos transitorios | FAILED recuperable y acciones; avance conservado |
| FR008; acceso ajeno | Dos sesiones, revocar y expirar | No entrega contenido ajeno; worker no publica; regresiones001 intactas |

[Fixtures](../../docs/verificacion/fixtures.yaml): producir16 archivos ficticios,
hashes y resultados observados. P05 es una foto real de una hoja de prueba; un render
no acredita foto de celular. Añadir vacío, límites5242880/5242881, magic y dimensiones.
Registrar fallos; no bajar Confidence85 automáticamente para aprobar positivos.

## 5. Concurrencia y recuperación

Con DynamoDB Local aislado, Clock/IDs sustituibles y servicios externos controlados:

1. Replay de subida devuelve misma firma/doc/contadores; body distinto409. Firma
   vencida no se renueva en replay. Nueva key reserva otro intento.
2. Dos autorizaciones con mismo expectedDocumentId: una confirma y otra409. Se
   conservan File y borradores para decidir, sin sustitución silenciosa.
3. Evento duplicado, otra versión o evento tardío tras ejemplo/nueva captura no
   cambia el original ni repite servicios después de un resultado confirmado.
4. Copy consumado con respuesta perdida/crash antes de202 recupera destino/reserva.
   Copy fallido tiene estado/acciones; no queda IN_PROGRESS indefinidamente.
5. Lease vencida, slot ocupado, evento perdido y deadline300s: resultado recuperable
   según original. GET proyecta sin escribir; pollingUI termina a120s, no el trabajo.
6. Worker contra guardado/exportación/ejemplo: CAS protege META y nunca restaura
   answers/revision. Filas001 exactas sin atributos nuevos permiten primera escritura;
   PDFs y bundles antiguos quedan íntegros.
7. Cache contendida espera≤10s. Contexto distinto no hace cachehit; mismo objeto se
   sirve con documentId actual, sin referencias de otra sesión. Contador20 atómico.
8. Revocar en todas las etapas, incluyendo POST/evento tardíos. DELETE repetido y
   paginación limpian DOC/versiones sin borrar guías genéricas. Comprobar marcador
   sin DOC/IDEMP: cleanupNotBefore se conserva entre DELETE, antes de él no hay
   COMPLETE, y después exige inspección completa. Probar migración001, errores y
   llegada tardía tras COMPLETE que devuelve PARTIAL sin ampliar la fecha ni TTL.
9. Pausa y límites3/300/20/429 conservan avance; sin reinicio automático de contadores
   ni reintentos automáticos de cuotas no reponibles.
10. GET anterior a retry/example no aplica un snapshot viejo de igual revision.
    Terminal410 de una credencial anterior no borra una sesión nueva.

## 6. AWS durante implementación

Perfil privado del proyecto en us-east-2; no versionar identidad/tokens/correo.
No ejecutar despliegue ni invocación real al generar este plan.

Antes de fijar la revisión de release, implementar/verificar las herramientas de
preflight, preparación de guía, smoke, auditoría, rendimiento y los E2E accesibles.
CI las incorpora a verification-tools.zip con CLI compilada, recursos y hashes de
la misma revisión que los dos ZIP Lambda. Una vez fijado el tag, solo se ejecutan sus versiones aprobadas. El orden es:

1. Ejecutar preflight aprobado: sesiónCLI, cuota10 compartida, permisos Textract/
   Bedrock regional, presupuesto USD10 ACCOUNT y consumo remanente. La invocación
   mínima real cuenta en límite20; no resetear contadores ni crear otro presupuesto.
2. Revisar/integrar release Gitflow, esperar CI final y fijar tag de la revisión
   aprobada con todas las herramientas. Si preflight se ejecuta antes para acreditar
   acceso, la publicación sigue usando la revisión final verificada, nunca un binario
   local distinto ni código agregado después del tag.
3. Ejecutar auditoría SAM/change set de esa revisión: no reemplazar bucket/tabla,
   ExistingPrivateBucketName coincide con Output/recurso físico, sin reservas2/0,
   roles/SourceArn/SourceAccount/CORS/CSP correctos y sin ciclos.
4. Ejecutar CLI aprobada y preparar/revisar las seis explicaciones reales contra
   fuentes; registrar contexto/hash/modelo/tokens y precalentar la guía revisada
   antes de habilitar002. No exponer endpoint de operador o controles de fallos.
5. Publicar por el protocolo preparado desde artefactosCI exactos: pausar/drenar
   escritores, desplegar funciones compatibles y verificar eventos/URLs. No aceptar
   artefacto001 sin worker ni herramientas como release002.
6. Ejecutar smoke aprobado desde Amplify: POST204 y policy/tamaño/expiry/CORS,
   VersionId vinculado a Textract, Copy real sin bucles,16 documentos y camino
   captura→fuentes→PDF/fallo→ejemplo. Ocho fallosIA se comprueban en pruebas internas.
7. Ejecutar herramientas aprobadas de seguridad/accesibilidad/rendimiento; registrar
   evidencia por revisión/hash y limpiar sesiones ficticias. Logs sin OCR/LLM/policy/
   respuestas/nombres/IP/tokens. Abrir URL pública sin sesión de consolaAWS.

Las herramientas anteriores todavía deben implementarse mediante tasks; esta guía
no afirma ejecución ni disponibilidad actual. Si una comprobación requiere corregir
código/prompt/configuración, volver a la tarea implementadora, PR Gitflow, CI y tag
nuevo, sin mover el tag aprobado. Repetir las comprobaciones afectadas. Evidencia
posterior se versiona como documentación por PR separado; no se inventan resultados.

## 7. Accesibilidad, medidas y cierre

Nuevo recorrido con NVDA+Brave/ChromeWindows: selector, errores, etapas, fuentes,
retry/ejemplo, preguntas/edición/PDF, teclado, zoom200% y texto24px. Registrar versiones;
la prueba manual001 no acredita controles nuevos. Chromium/WebKit y anchos320/390/
768/1280 automáticos; Edge/Android físico según disponibilidad, entornos ausentes
marcados no ejecutados. Emulación no se presenta como un dispositivo real.

≥20 capturas aceptadas: tiempo204S3→READY, p95/fallos/frío/cacheHit y tokens. Distinguir
caché revisada de generación nueva y comprobar regresiones001 proporcionales.
Evidencia futura docs/verificacion/002-*.md con fecha/revisión/entorno/pasos/esperado/
observado/estado/hash; binarios y logs privados en.local/verification. Voluntarios y
video según el plan global, sin sustituir criterios técnicos con impacto supuesto.

Cierre002: seis AC, nueve FR, cuatro SC y siete edge cases, servicios reales, corpus
y recuperación comprobados. Build/E2E con dobles no bastan. Tasks se marca[X] con su
evidencia; analyze antes de implementar y converge después.
