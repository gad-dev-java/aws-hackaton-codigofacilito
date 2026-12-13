# PasoClaro: decisiones del MVP

Actualizado: 2026-12-12. Las definiciones están cerradas como diseño objetivo; la
aplicación, infraestructura y pruebas de integración todavía deben implementarse.

| Tema | Decisión y referencia |
|---|---|
| Producto y alcance | Un formulario de talleres de Villa Ejemplo, seis campos y datos ficticios: [spec 001](../specs/001-formulario-guiado/spec.md). |
| Repositorio remoto | [gad-dev-java/aws-hackaton-codigofacilito](https://github.com/gad-dev-java/aws-hackaton-codigofacilito); URL Git `https://github.com/gad-dev-java/aws-hackaton-codigofacilito.git`, remoto local previsto `origin`. |
| Control de versiones | Gitflow: `main`, `develop`, `feature/*`, `release/*` y `hotfix/*` según la [constitución](../.specify/memory/constitution.md). |
| Plan de 001 | [Plan técnico](../specs/001-formulario-guiado/plan.md), modelo, contratos, guía y [tareas](../specs/001-formulario-guiado/tasks.md) definidos; análisis y ejecución pendientes. |
| Escritura y PDF | Latino con acentos, fuente Noto Sans fijada y repertorio compartido v1: [reglas](../specs/001-formulario-guiado/contracts/text-rules.json). |
| Pantallas | Flujo por preguntas, accesibilidad, revisión y recuperación: [diseño](diseno-pantallas.md). |
| Contrato | Doce operaciones, token opaco, revisión e idempotencia: [OpenAPI](../contracts/openapi.yaml) y [guía](contrato-api.md). |
| Estados y persistencia | Tabla única PK/SK, META con seis respuestas, versiones S3, leases y caducidad lógica: [modelo](modelo-datos-estados.md). |
| AWS | 001 en us-east-2, cuota Lambda compartida de 10 aprobada; servicios de 002/003 pendientes de comprobar en esa región: [configuración](configuracion-aws.md). |
| OCR e IA | Reconocimiento de versión e instrucciones, confianza inicial 85 y salida JSON validada: [reglas](ocr-ia.md). |
| Operación | USD 10 como objetivo, límites por sesión y acumulados, tiempos y recuperación: [operación](operacion-demo.md). |
| Verificación y entrega | Matriz de pruebas, corpus, evidencia, evaluación con tres voluntarios y guion: [plan](verificacion-entrega.md). |
| Configuración legible por herramientas | Valores objetivo, sin secretos: [demo-config.yaml](../infra/demo-config.yaml). |

## Comprobaciones pendientes, sin decisiones de producto abiertas

1. Renovar acceso AWS y verificar permisos, modelos, voz y cuotas reales.
2. Construir y ejecutar el stack elegido; comprobar especialmente el empaquetado
   Lambda y la alineación de Jackson.
3. Crear la plantilla PDF y sus archivos de configuración según la spec.
4. Implementar los recursos SAM y el build/publicación Amplify con los parámetros reales.
5. Ejecutar la matriz de verificación y registrar resultados antes de afirmar cumplimiento.

El repositorio remoto ya está definido; su visibilidad y acceso se verificarán antes
de conectar Amplify. Git local y origin todavía deben configurarse.
Cuenta, perfil, correo del responsable y URLs de la aplicación se suministran al desplegar.
No se inventan ni se publican como si ya existieran. El plan de 001 está definido.
El siguiente paso SDD es analizar los artefactos de 001 y después comenzar la implementación.
