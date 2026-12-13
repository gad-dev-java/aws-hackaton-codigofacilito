# AWS 001: preflight

2026-12-12. Perfil nuevo del proyecto autenticado mediante aws login.
Identidad/correo quedan en .local, fuera del repositorio.

| Comprobación | Resultado |
|---|---|
| Región | La cuenta restringe servicios regionales a us-east-2 |
| Lambda | Cuota concurrente 10, sin reservas existentes |
| Decisión aprobada | Omitir reserva exclusiva; compartir 10 y conservar API 5 solicitudes/s, ráfaga 10 |
| Amplify | ListApps autorizado; ninguna aplicación previa |
| CloudFormation | DescribeStacks autorizado; pasoclaro-demo no existía |
| Budgets | DescribeBudgets autorizado; sin presupuestos previos |
| SAM | validate --lint aprobado |
| Parámetros | Correo privado, SHA de artefactos, región y modo de concurrencia resueltos |
| Presupuesto | Definido en SAM: USD 10 sobre la cuenta y avisos 50/80/100; creación efectiva se comprueba al desplegar |
| Servicios futuros | No se crean worker, Textract, Bedrock, Polly ni Transcribe |

La cuota no permite reservar las 5 previstas, porque AWS exige dejar 100 unidades
sin reservar. El usuario aprobó el cambio de operación de la demo.
[Regla de Lambda](https://docs.aws.amazon.com/lambda/latest/dg/configuration-concurrency.html).

Los permisos de creación y la configuración efectiva se verifican al desplegar;
las consultas anteriores no se presentan como prueba de creación exitosa.

ListCostAllocationTags devolvió AccessDeniedException por tratarse de una cuenta
vinculada. El presupuesto evita un filtro Project cuya activación no puede
comprobarse desde este perfil; los recursos mantienen su etiqueta de proyecto.
