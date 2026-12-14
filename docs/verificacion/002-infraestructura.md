# Preparación local de infraestructura002

Fecha: 2026-12-13. Sin llamadas de servicios AWS, change set ni despliegue002.

## Validación local

SAM validate --lint, plantilla infra/template.yaml, región us-east-2:
PASS. Tres pruebas offline de infraestructura/CLI de parámetros: PASS.
La plantilla mide18 371bytes, por debajo del límite inline51 200bytes;
antes de ampliarla medía el tamaño de la plantilla001 conservada en Git.

cfn-guard3.4.0: PASS, cero incumplimientos en tres reglas explícitas del
proyecto (bucket privado/versionado, continuidad de tabla, worker acotado).
Se comprobaron cuatro mutaciones negativas: acceso público, versionado suspendido,
reserva de concurrencia y presupuesto alterado. Las cuatro fueron rechazadas.

La descarga local fue autorizada por el usuario; solo vive en
.local/tools/cfn-guard-3.4.0, sin cambiar PATH. Binario oficial x86_64 Windows
del release3.4.0; SHA256 del archivo descargado contrastado con el digest publicado:
e57fdf88bf6c3b151c35a5b3e2463bc8660dbf1011d0e639c1096f920f87fdd0.
Reglas aplicadas: infra/document-security.guard; no se presenta como evaluación
universal de cumplimiento ni como auditoría de permisos desplegados.

## Continuidad y permisos preparados

PrivateBucket y SessionTable conservan IDs lógicos, Retain y parámetros originales.
El bucket no recibe un nombre nuevo. El resolutor exige coincidencia entre
PrivateBucketName del Output y PhysicalResourceId antes de emitir parámetros.
Las pruebas suministraron documentos ficticios offline; no se consultó la cuenta.

Permiso de S3 con SourceArn/SourceAccount, prefijo uploads y ObjectCreated:*.
Referencias independientes en rol/entorno/permiso del worker evitan el ciclo
bucket→permiso→función→bucket. No se añade evento S3 SAM duplicado.
API y worker tienen roles separados; solo worker dispone de Textract/Bedrock,
solo modelo regional NovaLite; worker no accede a exports ni voz003.
Concurrencia compartida, dos slots lógicos en aplicación, sin reserva en worker.
CORS/CSP permiten origen web y endpointS3 configurados; lifecycle solo afecta
uploads/analyses/exports y conserva recursos genéricos.

## Pendiente de nube

T059 sigue pendiente: verificar change set real sin reemplazos, bucket exacto,
roles/async/cifrado/versionado/lifecycle/CORS/CSP desplegados e idempotencia.
Las pruebas locales no acreditan permisos de cuenta, cuotas ni aceptación real de
notificaciones. El publicador de dos ZIP/configuración web está preparado; su prueba local no sustituye el despliegue real.
