# Infraestructura de PasoClaro

[demo-config.yaml](demo-config.yaml) es el perfil objetivo de la demo.
[Configuración AWS](../docs/configuracion-aws.md) explica selección y preflight;
[operación](../docs/operacion-demo.md) define consumo y recuperación.

## Estado

template.yaml amplía001 con captura002; validación local SAM aprobada, pendiente de auditar change set y ejecutar en AWS. Amplify recibe un
artefacto estático de CI asociado a main/tag. amplify.yml permite preparar una futura
conexión del repositorio; esta entrega publica mediante create-deployment/start-deployment.
No se publican correos, identidad de cuenta, credenciales ni URLs inventadas.

La cuenta permite us-east-2 y tiene cuota Lambda compartida de 10. El usuario aprobó
UseReservedConcurrency=false; se omite esa propiedad, conservando HTTP API a
5 solicitudes/s, ráfaga 10, 100 sesiones y 10 generaciones PDF por sesión.

## Mapeo que deberá conservar la implementación

| Perfil | Destino |
|---|---|
| aws.region / stackName / stage | SAM CLI y parámetros del stack. |
| compute.api | Java 21 x86_64, 1024 MiB, 25 s y concurrencia según cuota aprobada. 001 no tiene worker;002 añade proceso de90s sin reserva. |
| http | Ruta base, throttling, CORS y límites del backend. |
| storage.dynamodb | Tabla, claves, BillingMode y TimeToLiveSpecification. |
| storage.s3 | Bloqueo público, ObjectOwnership, cifrado, VersioningConfiguration y LifecycleConfiguration. |
| documents / ai / voice | 002 añade worker, Textract y Bedrock regional. Voz003 sigue fuera de alcance. |
| limits | Contadores y parámetros de admisión de API/worker. |
| budget | Presupuesto y notificaciones del responsable, con datos privados suministrados al desplegar. |
| operations | Logs, métricas e interruptor de nuevas operaciones. |

El empaquetado debe producir artefactos Java y Angular con wrappers/lockfile del
proyecto. Amplify recibe API_BASE_URL y UPLOAD_URL regional exacta, sin credenciales. La tabla usa
una sola región; no incorpora índices, réplicas globales ni recursos de capacidad
provisionada para la demo.

## Publicación de una release

1. Cerrar PR feature → develop y release → main/develop con commits de merge.
2. Etiquetar main y esperar CI. Descargar el artefacto release-SHA de ese commit.
3. Preparar .local/deployment-inputs.json con AwsProfile, Region=us-east-2,
   UseReservedConcurrency=false, GitHubRepository y BudgetEmail. Archivo privado.
4. Ejecutar scripts/publish-release.ps1 -Tag vX.Y.Z -ArtifactDirectory RUTA -Phase Prepare.
   Extrae exclusivamente el artefacto002 CI completo, contrasta bucket y recursos,
   prepara y audita un change set con eventos deshabilitados; no lo ejecuta aún.
5. Preparar y revisar las seis explicaciones con PrepareDemoGuide del runtime
   verificado, guardando el informe privado y review.approved=true después de leerlas.
6. Ejecutar el publicador con los mismos argumentos y -Phase Apply, más
   -GuideReviewPath RUTA_PRIVADA. Pausa con lock, apaga eventos, espera225s,
   invalida trabajos pendientes por CAS y actualiza ambas funciones. Conserva
   respuestas, revisión de formulario, TTL, contadores y recursos001. Publica web
   y assets inmutables y audita el change set exclusivo de habilitación.
7. Ejecutar -Phase Enable: vuelve a comprobar caché/guía, funciones, eventos y web;
   solo entonces reanuda el control. Verificar el smoke público y registrar evidencia.

Estado y resultados operativos quedan dentro de .local. Si una dependencia falla,
se conserva la pausa y el lock: -Phase Recover recupera el mismo candidato002
aprobado; después se repite Enable. No activa una API001 antigua después de002.
La repetición de Prepare sobre una revisión ya publicada y auditada es de lectura.
No se promete rollback automático entre contextos de guía distintos. Cambiar código
requiere otra revisión CI/tag; nunca modificar un tag publicado.

El stack deriva el origen web de Amplify y lo comparte con CORS/Lambda.
La publicación necesita Python 3 con su biblioteca estándar para verificar el
artefacto y extraer sus recursos; no usa el contenido de templates del checkout.
Los conjuntos nuevos se publican por el hash de su manifiesto, conservando los
recursos existentes. Detalle: [convergencia 001](../docs/verificacion/001-convergencia.md).
El presupuesto cubre el coste total de la cuenta y configura avisos a 50/80/100%,
sin detener automáticamente el gasto. La cuenta vinculada no permite consultar
la activación de etiquetas de asignación de costes.
La tabla y el bucket tienen Retain; una eliminación del stack no promete borrar sus datos.

## Despliegue comprobado

v0.1.2, us-east-2: [PasoClaro](https://main.d2kvf14s4pkxpo.amplifyapp.com). Salud pública 200; presupuesto y avisos
configurados, origen CORS exacto y ZIP de Lambda idéntico al artefacto CI.
[Evidencia y comandos de verificación](../docs/verificacion/001-publicacion.md).

El perfil lambda comprueba el espacio de java.io.tmpdir, no el directorio de código
/var/task, que es de solo lectura en AWS Lambda.


## Ampliación002 preparada, sin despliegue

El recurso PrivateBucket conserva su ID lógico y no recibe BucketName. El parámetro
ExistingPrivateBucketName procede de la comparación del Output PrivateBucketName y
el PhysicalResourceId del recurso PrivateBucket del stack existente. El resolutor
rechaza discrepancias. Sus opciones StackDescriptionPath/BucketResourcePath permiten
pruebas offline; sin ellas consulta AWS durante la publicación autorizada.

Bucket → permiso → función → rol utiliza el parámetro independiente para el ARN
S3 y entorno del worker; evita un camino de vuelta desde rol/función al bucket.
No hay Events:S3 de SAM adicional ni custom-resource. La notificación cubre
ObjectCreated:* solo en uploads/, incluidos Post y Copy. Permiso restringido al
SourceArn exacto y SourceAccount del stack. Handler FunctionInvoker, MAIN_CLASS
explícita, Java21 no web,90s, edad120s y retry asíncrono0; sin reserva de concurrencia.

API puede autorizar/copiar/limpiar uploads, leer guías y borrar analyses/exports.
Worker puede leer versiones de uploads, guardar análisis/guías y eliminar sus
versiones para limpieza. Solo worker tiene DetectDocumentText (Resource:* requerido
por esa acción) e InvokeModel del ARN regional NovaLite. Ningún permiso de voz;
worker no accede a exports. Logs propios con retención7d y sin cuerpos.

CORS de S3 permite POST y Content-Type únicamente desde el origen Amplify del stack.
CSP conserva la API regional y añade el endpoint exacto del bucket; no autoriza
cualquier host S3. Versionado, AES256, bloqueo público y TLS permanecen. Lifecycle
de versiones/marcadores de1día se limita a uploads, analyses y exports; no elimina
templates ni guides. El presupuesto ACCOUNT/USD10 existente no se reemplaza.

La función asíncrona no añade DLQ: recuperación explícita mediante original
retenido/retry y proyección de deadline300s, según alcance aprobado. Esta decisión
no garantiza recepción única ni ausencia de eventos tardíos. El despliegue y la
validación de cuenta/change set siguen pendientes de las tareas de publicación.
