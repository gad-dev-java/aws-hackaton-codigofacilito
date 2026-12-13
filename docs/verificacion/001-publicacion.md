# Publicación verificada de 001

Fecha local: 2026-12-12 (America/Lima). Smoke observado: 2026-12-13T02:17:36.997Z.

- [Aplicación pública](https://main.d2kvf14s4pkxpo.amplifyapp.com).
- [Salud de la API](https://sa5v9zijua.execute-api.us-east-2.amazonaws.com/actuator/health).
- Versión desplegada v0.1.2, commit 866beea71fc18d233c3d878b84d029907d85e003.
- [CI del tag aprobado](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/actions/runs/49054886616).
- Amplify main: job 2 terminado en SUCCEED.

## Resultado comprobado

| Grupo | Resultado |
|---|---|
| Recorrido público | 30 comprobaciones aprobadas con Chromium, sin consola AWS |
| Formulario | Obligatorio vacío, seis campos, omisión, revisión y corrección |
| Recuperación | Cierre/reapertura del mismo contexto; recupera tres respuestas confirmadas |
| PDF | HTTP binario autenticado, una página, seis valores completos, revisión 7; 300087 bytes |
| PDF anterior | Devuelve 409 después de editar; la nueva exportación muestra el nombre corregido |
| Autorización | Anónimo 401, token ajeno 404, revocado 410, DELETE repetido 204 |
| Privacidad | Solo credencial en localStorage; cache no-store; acceso eliminado al revocar |
| Configuración AWS | 24 comprobaciones aprobadas |
| Artefacto | CodeSha256 de Lambda coincide con el ZIP CI del tag; no se recompiló al publicar |
| S3 y DynamoDB | S3 privado/AES256/versionado, lifecycle exports 1 día, TTL enabled, tabla on-demand sin GSI |
| Borrado | Tombstone mínimo sin respuestas y sin versiones de los PDF de la sesión |
| IAM/CORS/logs | Recursos propios, sin acciones Allow comodín ni servicios 002/003; origen Amplify exacto; logs 7 días sin los datos/tokens de prueba |
| Operación | Java 21, 1024 MiB, 25 s; cuota compartida 10, sin reserva; API 5 solicitudes/s, ráfaga 10 |
| Presupuesto | USD 10/mes sobre la cuenta, avisos 50/80/100%; configuración observada, sin tope automático de facturación |

PDF descargado: SHA-256 `7716a19c390d8ee6a14a1b489584e1f040ecde762cf664b74675a7e5ba23ea66`. Se extrajeron y compararon sus seis
campos AcroForm y se revisó su render: texto legible, etiquetas completas y sin recortes.

## Latencias observadas

| Medición | Resultado |
|---|---|
| Primera salud HTTP después de actualizar Lambda | 7868 ms |
| Init Duration más reciente en CloudWatch | 6750.48 ms |
| GET caliente, 10 muestras | media 148 ms; p95 observado 160 ms; mínimo 138 ms; máximo 160 ms |

La primera medición incluye cliente/red y arranque; Init Duration mide solo la
inicialización de Lambda. Son muestras de esta ejecución, separadas de las pruebas locales.

## Gitflow y correcciones

1. [PR #1](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/1): funcionalidad a develop.
2. Release 0.1.0: [#2](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/2) a main y
   [#3](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/3) a develop.
   v0.1.0 no se desplegó: CI detectó foco diferido que interrumpía la edición en WebKit.
3. Hotfix 0.1.1: [#4](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/4) y
   [#5](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/5).
   Corrige foco y salto de teclado. 49 Vitest y 12 recorridos locales repetidos aprobados.
4. v0.1.1 se desplegó: diagnóstico funcional y auditoría pasaron, pero salud devolvió
   503 porque DiskSpaceHealthIndicator revisaba /var/task, de solo lectura en Lambda.
5. Hotfix 0.1.2: [#6](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/6) y
   [#7](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/7).
   El indicador revisa java.io.tmpdir; salud pública 200 y recorrido/auditoría aprobados.
6. [PR de evidencia #8](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/8)
   desde feature/001-evidencia-publicacion a develop; la actualización documental de
   main sigue una release. Se conservan commits de merge y tags sin reescribir historia.

## Accesibilidad y alcance

22 recorridos CI aprobados en Chromium/WebKit; 49 pruebas Vitest y Maven verify
aprobados. El usuario confirmó manualmente Brave con NVDA: preguntas, errores,
progreso, teclado, edición, descarga, recuperación y zoom nativo 200%.
La confirmación corresponde al recorrido local; no se presenta como audio capturado
ni como una prueba manual del origen AWS. Teléfono Android físico: NO EJECUTADO.

001 entrega formulario escrito, sesiones de 24 horas, revisión y PDF. OCR/Bedrock
pertenecen a 002; Polly/Transcribe a 003. No se activaron esos servicios.
Evaluación con tres voluntarios y video final: pendientes del MVP completo.

## Repetir las comprobaciones

Desde la raíz, con dependencias del frontend y Outputs/inputs privados disponibles:

~~~powershell
node scripts/smoke-public.cjs
pwsh -NoProfile -File scripts/verify-aws-deployment.ps1 -ArtifactDirectory .local/releases/v0.1.2
~~~

El smoke utiliza la URL pública; la auditoría de recursos sí requiere el perfil AWS.
scripts/InspectPublicPdf.java extrae campos y puede renderizar la descarga con el
classpath de las dependencias PDFBox/Jackson del ZIP. Resultados completos, PDF,
parámetros e identidad quedan en .local/verification, ignorados por Git.

## Cierre documental

release/0.1.3 publica los registros y scripts de verificación en main y los
reintegra en develop. El PR #8 de evidencia ya está integrado. La etiqueta v0.1.3
corresponde a ese cierre; AWS conserva la aplicación verificada v0.1.2 y su SHA
indicado al inicio. No se ejecuta un nuevo despliegue por este cambio documental.
