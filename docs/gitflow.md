# Gitflow de PasoClaro

Remoto oficial: [gad-dev-java/aws-hackaton-codigofacilito](https://github.com/gad-dev-java/aws-hackaton-codigofacilito).
URL Git: `https://github.com/gad-dev-java/aws-hackaton-codigofacilito.git`.
Nombre local: `origin`.

| Rama | Origen | Destino |
|---|---|---|
| main | Arranque del repositorio | Versiones publicables con etiqueta vX.Y.Z. |
| develop | main | Integración de funcionalidades. |
| feature/001-formulario-guiado | develop | PR hacia develop. |
| release/X.Y.Z | develop | PR hacia main y reintegración a develop. |
| hotfix/X.Y.Z | main | PR hacia main/develop y release activa. |

Los PR conservan commits de merge, identifican la spec y adjuntan resultados reales.
No se reescribe historia compartida. El commit inicial de documentación es la
excepción de arranque admitida por la constitución.

Antes de vincular una carpeta existente se inspecciona HEAD remoto. Si tiene
historial, se integra sin sobrescribirlo; no se usa push forzado. Una URL definida
no acredita por sí sola que se hayan creado ramas ni publicado cambios.

Spec Kit mantiene su contexto en [.specify/feature.json](../.specify/feature.json).
Para 001, el directorio es `specs/001-formulario-guiado` y el identificador lógico
`001-formulario-guiado`. El prefijo Git `feature/` no forma parte del directorio.

Los datos locales, perfiles, respuestas de prueba, tokens, salidas de build y
credenciales se excluyen mediante .gitignore. Las plantillas públicas en blanco
y los ejemplos ficticios del contrato sí forman parte del código versionado.

## Estado de arranque

El 2026-12-12 se verificó que el remoto es público y está vacío. Se creó el commit
base documental en main, develop a partir de main y feature/001-formulario-guiado
a partir de develop. origin apunta a la URL oficial y la autoría Git ya estaba
configurada en el equipo. No se hizo push en esta etapa.
La publicación remota y las releases se registrarán con sus identificadores reales.
