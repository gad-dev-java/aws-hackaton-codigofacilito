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

## Incremento 001

- PR funcional [#1](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/1) a develop.
- Release 0.1.0: [#2](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/2) a main
  y [#3](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/3) a develop.
- v0.1.0 conserva su historia: no fue desplegada porque el CI del tag detectó una
  carrera de foco en WebKit al editar.
- Hotfix 0.1.1: [#4](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/4) a main
  y [#5](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/5) a develop,
  ambos con checks aprobados y commits de merge.
- Tag v0.1.1 en main: e82a5f56d7bfdb78bc73bfae2e7175f82ef6d30c.
- feature/001-evidencia-publicacion se creó desde develop tras la reintegración;
  registra el despliegue observado. No se ha forzado ni reemplazado ningún tag.

Hotfix de salud 0.1.2: PR #6 a main y #7 a develop, con checks aprobados.
Tag v0.1.2 en main: 866beea71fc18d233c3d878b84d029907d85e003.
La evidencia se integra por PR #8 a develop; su publicación documental en main
utiliza una release posterior y conserva el despliegue AWS en v0.1.2.

El PR #8 de evidencia quedó integrado a develop. release/0.1.3 parte de develop
para publicar el cierre documental en main y reintegrarlo, con tag v0.1.3.
La versión desplegada y comprobada de la aplicación sigue siendo v0.1.2.

## Convergencia de 001 — 2026-12-13

La corrección se integra en develop mediante [PR #11](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/11).
release/0.1.4 se integra en main mediante [PR #12](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/12)
y se reintegra en develop mediante [PR #13](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/13),
con commits de merge y checks aprobados. Tag **v0.1.4**, main **f8b34c64e883d5b4d8ad73e11363235470c51a46**.

El artefacto del tag se publicó en AWS y pasó la verificación pública, migración y
rendimiento. La evidencia posterior de feature/001-evidencia-convergencia quedó
integrada en develop mediante [PR #14](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/14),
con checks aprobados. La publicación documental se identifica como **v0.1.5** y
utiliza release/0.1.5 para integrar en main y reintegrar en develop. AWS conserva
la aplicación verificada **v0.1.4** y su SHA; no se despliega de nuevo por este cierre.
Las etiquetas previas no se han movido ni reemplazado.

## Correcciones T068–T071 — 2026-12-13

PR #17 integra la corrección en develop; release/0.1.6 se integra mediante PR #18
a main y PR #19 a develop, con checks aprobados y commits de merge. Tag v0.1.6:
`336bf06ea133f3cdd75f52db977a8b2cc38d1ef6`. Su artefacto CI se publicó y verificó en AWS.
La evidencia posterior se incorpora desde feature/001-evidencia-convergencia-final
siguiendo el mismo flujo documental de PR/release, sin mover etiquetas anteriores.

El PR #20 de evidencia quedó integrado en develop. La publicación documental
utiliza release/0.1.7 y la etiqueta v0.1.7; AWS conserva v0.1.6 y su SHA,
sin un nuevo despliegue por este cierre documental.

## Inicio de002 — 2026-12-13

Se verificó feature/002-captura-explicaciones creada desde develop y origin con el
remoto oficial. Spec Kit selecciona specs/002-captura-explicaciones. Se conserva la
base001 publicada, su historia, sesiones y contadores. La implementación002 comienza
con documentación revisada; no se ha integrado ni publicado esta funcionalidad.
