# Evidencia de arranque de 001

Fecha: 2026-12-12. Windows 11, Temurin 21.0.9, Node 24.14.0, npm 11.21.1.

| Comprobación | Resultado observado |
|---|---|
| Checklist de requisitos | 16/16 completo; sin modificar sus marcadores. |
| Git | Remoto público vacío; commit base f8fc3f7, ramas main/develop/feature/001-formulario-guiado y origin configurados. Sin push. |
| Maven Wrapper | 3.9.16 efectivo; wrapper 3.3.4 only-script. |
| Dependencias Java | Resolución y package del reactor common/api exitosos. Todavía no acredita arranque HTTP ni funcionalidad. |
| Frontend | Build Angular 21.2.27 con build/CLI 21.2.33 exitoso. Salida dist/pasoclaro/browser. |
| Herramientas de pruebas | Vitest actualizado a 4.1.12 por avisos críticos; tar 8.1.8 mediante override documentado. |
| npm audit | Cero avisos altos/críticos; 14 moderados en herramientas de desarrollo pendientes de correcciones compatibles del proveedor. |
| Docker | Motor 29.10.1 iniciado; imagen DynamoDB fijada por digest. |
| DynamoDB Local | Tabla PK/SK, TTL y control creados; inicializador ejecutado dos veces seguidas sin reemplazar el control existente. |

Los logs de herramientas y sus reportes quedan en .local, excluidos de Git.
Todavía no hay pruebas funcionales de formulario, PDF, accesibilidad o nube.
