# PasoClaro: decisiones del MVP

Actualizado: 2026-12-12. La entrega 001 está implementada y verificada en AWS.
[Publicación y resultados](verificacion/001-publicacion.md). 002/003 conservan su diseño pendiente de implementación.

| Tema | Decisión y referencia |
|---|---|
| Producto y alcance | Un formulario de talleres de Villa Ejemplo, seis campos y datos ficticios: [spec 001](../specs/001-formulario-guiado/spec.md). |
| Repositorio remoto | [gad-dev-java/aws-hackaton-codigofacilito](https://github.com/gad-dev-java/aws-hackaton-codigofacilito); URL Git `https://github.com/gad-dev-java/aws-hackaton-codigofacilito.git`, remoto local `origin`. |
| Control de versiones | Gitflow: `main`, `develop`, `feature/*`, `release/*` y `hotfix/*` según la [constitución](../.specify/memory/constitution.md). |
| Plan de 001 | [Plan técnico](../specs/001-formulario-guiado/plan.md), modelo, contratos, guía y [tareas](../specs/001-formulario-guiado/tasks.md) ejecutados, con análisis corregido e implementación verificada. |
| Escritura y PDF | Latino con acentos, fuente Noto Sans fijada y repertorio compartido v1: [reglas](../specs/001-formulario-guiado/contracts/text-rules.json). |
| Pantallas | Flujo por preguntas, accesibilidad, revisión y recuperación: [diseño](diseno-pantallas.md). |
| Contrato | Doce operaciones, token opaco, revisión e idempotencia: [OpenAPI](../contracts/openapi.yaml) y [guía](contrato-api.md). |
| Estados y persistencia | Tabla única PK/SK, META con seis respuestas, versiones S3, leases y caducidad lógica: [modelo](modelo-datos-estados.md). |
| AWS | 001 en us-east-2, cuota Lambda compartida de 10 aprobada; servicios de 002/003 pendientes de comprobar en esa región: [configuración](configuracion-aws.md). |
| OCR e IA | Reconocimiento de versión e instrucciones, confianza inicial 85 y salida JSON validada: [reglas](ocr-ia.md). |
| Operación | USD 10 como objetivo, límites por sesión y acumulados, tiempos y recuperación: [operación](operacion-demo.md). |
| Verificación y entrega | Matriz de pruebas, corpus, evidencia, evaluación con tres voluntarios y guion: [plan](verificacion-entrega.md). |
| Configuración legible por herramientas | Valores objetivo, sin secretos: [demo-config.yaml](../infra/demo-config.yaml). |

## Trabajo pendiente del MVP completo

1. Ejecutar converge para revisar la cobertura final de 001.
2. Planificar 002 y comprobar disponibilidad/permisos de Textract/Bedrock en us-east-2.
3. Planificar 003 y comprobar Polly/Transcribe en la cuenta y región.
4. Ejecutar el corpus OCR/IA, la interacción por voz y la evaluación con voluntarios.
5. Grabar el video final del MVP completo. Android físico sigue sin ejecutarse.

Git y origin están configurados; PRs y tags reales constan en el registro de
publicación. Cuenta, perfil y correo permanecen en configuración local privada.
