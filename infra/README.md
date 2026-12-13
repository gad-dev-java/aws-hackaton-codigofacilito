# Infraestructura de PasoClaro

[demo-config.yaml](demo-config.yaml) es el perfil objetivo de la demo.
[Configuración AWS](../docs/configuracion-aws.md) explica selección y preflight;
[operación](../docs/operacion-demo.md) define consumo y recuperación.

## Estado

template.yaml define únicamente 001 y pasó sam validate --lint. Amplify recibe un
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
| compute.api | Java 21 x86_64, 1024 MiB, 25 s y concurrencia según cuota aprobada. No worker en 001. |
| http | Ruta base, throttling, CORS y límites del backend. |
| storage.dynamodb | Tabla, claves, BillingMode y TimeToLiveSpecification. |
| storage.s3 | Bloqueo público, ObjectOwnership, cifrado, VersioningConfiguration y LifecycleConfiguration. |
| documents / ai / voice | Reservados para 002/003; no hay recursos ni permisos correspondientes en 001. |
| limits | Contadores y parámetros de admisión de API/worker. |
| budget | Presupuesto y notificaciones del responsable, con datos privados suministrados al desplegar. |
| operations | Logs, métricas e interruptor de nuevas operaciones. |

El empaquetado debe producir artefactos Java y Angular con wrappers/lockfile del
proyecto. Amplify recibe solo la URL pública de API, no credenciales. La tabla usa
una sola región; no incorpora índices, réplicas globales ni recursos de capacidad
provisionada para la demo.

## Publicación de una release

1. Cerrar PR feature → develop y release → main/develop con commits de merge.
2. Etiquetar main y esperar CI. Descargar el artefacto release-SHA de ese commit.
3. Preparar .local/deployment-inputs.json con AwsProfile, Region=us-east-2,
   UseReservedConcurrency=false, GitHubRepository y BudgetEmail. Archivo privado.
4. Ejecutar scripts/publish-release.ps1 -Tag vX.Y.Z -ArtifactDirectory RUTA.
   Verifica SHA-256 y commit, despliega el ZIP Maven sin recompilar, publica recursos
   privados, conserva CONTROL#DEMO y sube Angular a Amplify con API_BASE_URL real.
5. Esperar a que el job Amplify termine y realizar el smoke público; registrar URLs
   y resultados en la feature de evidencia. Nunca modificar directamente main.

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
