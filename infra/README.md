# Infraestructura de PasoClaro

[demo-config.yaml](demo-config.yaml) es el perfil objetivo de la demo.
[Configuración AWS](../docs/configuracion-aws.md) explica selección y preflight;
[operación](../docs/operacion-demo.md) define consumo y recuperación.

## Estado

El perfil define valores, pero no crea recursos ni es por sí mismo una plantilla SAM.
template.yaml, samconfig.toml, buildspec de Amplify y scripts de parámetros se crearán
durante las tareas de infraestructura. No se publican cuenta, correo, secretos ni URLs
de despliegue ficticias.

## Mapeo que deberá conservar la implementación

| Perfil | Destino |
|---|---|
| aws.region / stackName / stage | SAM CLI y parámetros del stack. |
| compute.api / documentProcessor | MemorySize, Timeout, ReservedConcurrentExecutions y EventInvokeConfig. |
| http | Ruta base, throttling, CORS y límites del backend. |
| storage.dynamodb | Tabla, claves, BillingMode y TimeToLiveSpecification. |
| storage.s3 | Bloqueo público, ObjectOwnership, cifrado, VersioningConfiguration y LifecycleConfiguration. |
| documents / ai / voice | Configuración interna de servicios; nunca se controla mediante el JSON enviado por un usuario. |
| limits | Contadores y parámetros de admisión de API/worker. |
| budget | Presupuesto y notificaciones del responsable, con datos privados suministrados al desplegar. |
| operations | Logs, métricas e interruptor de nuevas operaciones. |

El empaquetado debe producir artefactos Java y Angular con wrappers/lockfile del
proyecto. Amplify recibe solo la URL pública de API, no credenciales. La tabla usa
una sola región; no incorpora índices, réplicas globales ni recursos de capacidad
provisionada para la demo.
