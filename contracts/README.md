# Contratos de PasoClaro

[openapi.yaml](openapi.yaml) define la API objetivo 1.0.0 sobre `/api/v1`.
La [guía del contrato](../docs/contrato-api.md) explica acceso por sesión, reintentos,
estados, errores y descargas autorizadas.

## Ejemplos

| Archivo | Representa |
|---|---|
| [session-created.json](examples/session-created.json) | Sesión con token ilustrativo y guía preparada. |
| [session-initial.json](examples/session-initial.json) | Sesión sin respuestas confirmadas. |
| [session-after-name.json](examples/session-after-name.json) | Primer guardado y revisión 1. |
| [session-processing.json](examples/session-processing.json) | Análisis conservando una respuesta anterior. |
| [session-document-rejected.json](examples/session-document-rejected.json) | Captura borrosa y acciones para continuar. |
| [session-completed.json](examples/session-completed.json) | Seis respuestas, apoyo omitido y PDF de revisión 6. |
| [upload-authorized.json](examples/upload-authorized.json) | POST a S3 con política y firma simuladas. |
| [export-ready.json](examples/export-ready.json) | Descarga de PDF que requiere Bearer. |
| [speech-ready.json](examples/speech-ready.json) | Audio autorizado con la voz objetivo Lupe. |
| [transcription-authorized.json](examples/transcription-authorized.json) | Turno, parámetros de audio y URL simulada. |
| [problem-validation.json](examples/problem-validation.json) | Error de campo sin reflejar el valor enviado. |
| [problem-revision-conflict.json](examples/problem-revision-conflict.json) | Conflicto que exige consultar antes de escribir. |

Todos los nombres, direcciones, tokens, firmas y dominios son de prueba. Los dominios
`.invalid` y las firmas de ejemplo no permiten conectarse a AWS. Las fechas son
ilustrativas; no representan sesiones reales vigentes.

## Validación estructural

Se utilizó openapi-spec-validator 0.9.0 en una carpeta de herramientas aislada.
No se añadió Python como runtime ni dependencia de la aplicación.

Para repetir la validación desde la raíz, con Python disponible:

```powershell
python -m venv .venv-contract
.\.venv-contract\Scripts\python.exe -m pip install openapi-spec-validator==0.9.0
.\.venv-contract\Scripts\python.exe -m openapi_spec_validator contracts/openapi.yaml
```

Se comprobaron también los ejemplos, casos inválidos y correspondencia con la spec.
Los ejemplos no sustituyen pruebas de implementación de reglas dependientes de la
ruta, concurrencia, firmas AWS o permisos reales.

## IA y persistencia

- [bedrock-guide.schema.json](bedrock-guide.schema.json): salida JSON permitida al modelo.
- [bedrock-guide.example.json](bedrock-guide.example.json): ejemplo elaborado desde la spec, sin invocación AWS.
- [persistence-session.example.json](persistence-session.example.json): META ilustrativo de DynamoDB, no respuesta de API.
- [Reglas de OCR e IA](../docs/ocr-ia.md) y [modelo de datos](../docs/modelo-datos-estados.md).
