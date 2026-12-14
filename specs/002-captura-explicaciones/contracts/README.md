# Contratos de 002

Fecha: 2026-12-13. Diseño acumulado 001+002; implementación pendiente.

- [openapi.yaml](openapi.yaml): nueve operaciones HTTP (seis001 y tres002),
  proyectadas de [contrato objetivo](../../../contracts/openapi.yaml). Excluye voz 003.
- [processing.md](processing.md): semántica de subida, eventos, reconocimiento,
  generación, publicación y recuperación; no define endpoints públicos nuevos.
- [ui-flow.md](ui-flow.md): captura, estados, acciones/foco y consulta de origen.
- [s3-event.example.json](s3-event.example.json): evento interno ficticio de prueba;
  no autoriza acceso a recursos ni representa una cuenta real.
- [Esquema de salidaBedrock](../../../contracts/bedrock-guide.schema.json) y
  [prompt versionado](../../../prompts/guia-formulario-v1.md): se reutilizan, no se
  crean copias divergentes. Modelos/reglas de persistencia en [data-model](../data-model.md).

## Superficie HTTP

Rutas relativas a `/api/v1`. Únicamente crear sesión es público. Las demás exigen
Bearer de 001; mutaciones upload/retry/example también Idempotency-Key UUID.

| Operación | Entrada | Éxito |
|---|---|---|
| POST /sessions | templateId, templateVersion, inputMode EXAMPLE o UPLOAD |201 SessionCreated; UPLOAD empieza en PREPARING sin documento |
| GET /sessions/{id} | Bearer |200 snapshot001+002 |
| PATCH /sessions/{id}/answers/{fieldId} | Contrato001 |200; ahora exige guía READY correspondiente |
| POST /sessions/{id}/export | Contrato001 |200; ahora exige guía READY correspondiente |
| GET /sessions/{id}/exports/{exportId}/content | Contrato001 |200 application/pdf, sin enlace S3 |
| DELETE /sessions/{id} | Contrato001 |204, revocación y limpieza ampliada |
| POST /sessions/{id}/upload | fileName, contentType, fileSizeBytes, expectedDocumentId nullable explícito |201 {documentId,upload,session} |
| POST /sessions/{id}/analysis/retry | expectedDocumentId UUID |202 snapshot del nuevo intento; no significa guía lista |
| POST /sessions/{id}/example | expectedDocumentId nullable explícito |200 snapshot PREPARED; conserva respuestas |

Las tres últimas operaciones son la nueva superficie 002. POST directo a S3 es un
contrato AWS distinto: 204 o error XML/CORS, no ProblemDetails de PasoClaro.
Respuestas API no-store/X-Request-Id; replay agrega Idempotency-Replayed:true y
conserva código/cuerpo original. Front hace GET tras replay para estado vigente.
JSON ≤16KiB, snapshot/recordatorio≤64KiB; no entregar OCR completo en snapshot.

No cambiar los seis campos/valores de001, reglas de normalización, PDF/descarga,
token o plazos al proyectar002. Los errores específicos y semántica compartida
son los del contrato raíz; el campo code permite extensiones sin enumeración global.
El verificador de contratos se ampliará para comprobar esta proyección además de001.

## Datos que nunca salen en snapshot

Hashes de token, VersionId/keys S3 originales, lease/owner, contadores de control,
texto OCR no verificado, prompt/respuesta cruda del modelo. El upload autorizado
sí incluye sus campos temporales, exclusivamente en esa respuesta protegida.

Los externalValue de la proyección apuntan a ejemplos ficticios del contrato raíz;
los ejemplos de GENERATED/caché se añadirán con su evidencia durante implementación.
Una proyección válida no acredita que ya existan esos endpoints en Spring.
