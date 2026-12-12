# Contratos de la entrega 001

Fecha: 2026-12-12. Son contratos objetivo; no acreditan una API funcionando.

| Artefacto | Finalidad |
|---|---|
| [openapi.yaml](openapi.yaml) | Proyección de las seis operaciones 001 del contrato compartido; restringe la entrada a EXAMPLE y snapshots a guía PREPARED. |
| [ui-flow.md](ui-flow.md) | Navegación, borradores/confirmación, credencial, errores, foco y descarga. |
| [text-rules.json](text-rules.json) | Repertorio latino v1, normalización, fuente y límites usados por Java y Angular. |
| [validation-cases.json](validation-cases.json) | Entradas de prueba y resultados esperados, incluidas fronteras y omisión. |

El [OpenAPI del MVP](../../../contracts/openapi.yaml) sigue siendo canónico para
nombres, rutas, parámetros y esquemas compartidos. Esta proyección usa referencias
relativas a sus componentes y conserva sus condiciones/errores. No define una
segunda API. Al modificar una operación compartida, regenerar y validar la
proyección y revisar sus restricciones específicas de 001.

Operaciones expuestas:

| Método | Ruta relativa a /api/v1 |
|---|---|
| POST | /sessions |
| GET | /sessions/{sessionId} |
| DELETE | /sessions/{sessionId} |
| PATCH | /sessions/{sessionId}/answers/{fieldId} |
| POST | /sessions/{sessionId}/export |
| GET | /sessions/{sessionId}/exports/{exportId}/content |

inputMode=UPLOAD y las rutas de 002/003 no se habilitan en esta entrega.
POST /sessions es público; las otras cinco operaciones requieren Bearer opaco.
Las reglas por campo no pueden expresarse solo con maxLength de JSON Schema:
se comprueban con la plantilla versionada y los fixtures de este directorio.

El archivo text-rules.json es el contrato de diseño que se copiará como recurso
versionado de taller-demo/v1 durante la implementación. Java y Angular consumirán
la misma fuente, con una comprobación de igualdad en build; no se mantendrán
dos repertorios editados por separado. Los code points/rangos son inclusivos.
