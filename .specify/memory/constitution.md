<!--
Sync Impact Report
Version: 1.1.0 -> 1.2.0 (nuevo acuerdo de Gitflow solicitado por el usuario).
Principios modificados: ninguno de los seis principios existentes.
Principio añadido: VII. Control de versiones mediante Gitflow.
Secciones actualizadas: Flujo de desarrollo, con ramas, integración y vínculo con Spec Kit.
Secciones eliminadas: ninguna.
Pendientes de la constitucion: ninguno.
Estado operativo: Git y las ramas todavía no están inicializados en este espacio.
Informe temporal para revisar antes de un eventual commit.
-->

# PasoClaro Constitution

## Core Principles

### I. Accesibilidad y control de la persona

Todo recorrido entregado DEBE permitir navegación por teclado, controles con etiquetas,
foco visible, texto ampliable y mensajes de error asociados al campo. La lectura y el
dictado DEBEN ser opcionales. La persona DEBE poder corregir una respuesta y confirmar
el texto reconocido antes de guardarlo. Estas condiciones se verifican durante el
recorrido completo y con un lector de pantalla.

### II. Requisitos y evidencia trazables

Cada funcionalidad DEBE tener una especificación de comportamiento y criterios de
aceptación. El plan explica su implementación y las tareas identifican la historia o
requisito que atienden. Los cambios de alcance DEBEN reflejarse en los artefactos
afectados. Las instrucciones del usuario prevalecen sobre las decisiones documentadas.

### III. Datos de prueba y acceso por sesión

El MVP DEBE trabajar con datos ficticios y documentos públicos en blanco o de prueba.
Los archivos DEBEN permanecer privados y el acceso a respuestas y descargas DEBE
comprobar la sesión y su vigencia. Las credenciales permanentes DEBEN permanecer fuera
del navegador y del repositorio. Los registros técnicos DEBEN evitar respuestas,
grabaciones y tokens completos.

### IV. Explicaciones con fuentes y reglas explícitas

Las explicaciones DEBEN conservar la referencia a la instrucción original. La
obligatoriedad, los tipos, las opciones permitidas y el mapa del PDF DEBEN proceder de
una plantilla revisada y versionada. El backend DEBE validar las respuestas. La IA
DEBE explicar las instrucciones dentro de ese alcance y sus resultados DEBEN
comprobarse antes de utilizarlos en el recorrido.

### V. Recorridos completos y comprobación proporcional

La implementación DEBE organizarse por historias que produzcan resultados observables.
La verificación DEBE cubrir los riesgos reales: conservación del avance, autorización
de sesión, corrección del dictado, validaciones y correspondencia de respuestas en el
PDF. Las modificaciones documentales se revisan por coherencia; las pruebas de código
se añaden cuando verifican comportamiento relevante. Las métricas y resultados de la
demo DEBEN proceder de ejecuciones observadas.

### VI. Stack acordado y dependencias gobernadas

El backend DEBE utilizar Java 21 y Spring Boot 4.0.x, y el frontend Angular 21 con
TypeScript compatible. Cada dependencia directa DEBE tener una función concreta y
declararse en el módulo que la utiliza. Las versiones exactas y sus motivos se
registran en la documentación técnica y en los manifiestos de construcción.

Las dependencias gestionadas por Spring Boot y por el SDK de AWS DEBEN mantenerse
alineadas mediante sus BOM. Una excepción de versión DEBE documentar el motivo y
comprobar su compatibilidad. Las construcciones DEBEN utilizar Maven Wrapper y el
lockfile del frontend. Las herramientas de generación, como Lombok, DEBEN configurarse
para compilación y separarse de las dependencias necesarias en ejecución.

Los cambios de parche dentro de las familias acordadas actualizan los manifiestos y
la documentación técnica; no requieren cambiar la constitución si respetan estos
principios. Los cambios del stack acordado se reflejan también en esta constitución.

### VII. Control de versiones mediante Gitflow

El proyecto DEBE utilizar Gitflow para organizar el desarrollo y las publicaciones.
`main` conserva las versiones publicables y `develop` integra el desarrollo de la
siguiente entrega. Las funcionalidades DEBEN desarrollarse en ramas `feature/*`
creadas desde `develop`. La preparación de una publicación utiliza `release/*`
desde `develop` y una corrección urgente de una versión publicada utiliza `hotfix/*`
desde `main`.

Las integraciones DEBEN conservar la trazabilidad entre rama, especificación,
cambios y comprobaciones aplicables. Los cambios de funcionalidad y las correcciones
DEBEN integrarse mediante pull requests; no se trabaja directamente en `main` ni
`develop`. La creación inicial de las ramas y su commit base es la excepción de
arranque. No se reescribe el historial compartido de `main` o `develop`.

Este flujo permite integrar entregas verificadas sin mezclar trabajo pendiente
con una versión preparada para publicar. Usar Gitflow no obliga a instalar una
extensión de Git; puede ejecutarse mediante comandos Git normales.

## Restricciones del MVP

- Aplicación web pública alojada en AWS y entregada con repositorio público, README
  y video de presentación de duración máxima de cinco minutos.
- Un formulario conocido de inscripción a un taller municipal de prueba, de una página
  y hasta ocho campos. Entradas JPG, JPEG, PNG y PDF de una página, hasta 5 MB.
- Español, respuestas escritas o dictadas, revisión y descarga de PDF rellenado.
- Frontend Angular 21 y TypeScript compatible. Backend Java 21 con Spring Boot 4.0.x
  y Maven. Parches y catálogo detallado en ARQUITECTURA.md y DEPENDENCIAS.md.
- Arquitectura detallada en ARQUITECTURA.md: API y procesador de documentos en Lambda,
  DynamoDB para sesiones, S3 para archivos y servicios AWS para documentos, IA y voz.
- El formato admitido y las reglas de llenado DEBEN identificarse al iniciar la sesión.
  Admitir una extensión de archivo no equivale a admitir cualquier trámite.

## Flujo de desarrollo

Spec Kit se inicializa una vez por repositorio. Se establece la constitución del
proyecto y se ejecuta specify -> plan -> tasks -> analyze -> implement -> converge
por funcionalidad. clarify se utiliza cuando existan ambigüedades relevantes y
checklist para revisar la calidad de los requisitos cuando sea útil.

analyze revisa la coherencia entre artefactos antes de implementar; converge
contrasta el resultado con lo acordado y registra trabajo pendiente. Si quedan tareas
necesarias, se repite la implementación y la comprobación. Las tareas solo se marcan
completas cuando existe evidencia correspondiente.

La especificación describe qué necesita la persona; el plan contiene decisiones
técnicas y las tareas indican el orden de ejecución. Se mantendrá el mismo alcance
entre los tres artefactos y la arquitectura.

La constitución conserva los acuerdos estables del stack y las reglas de mantenimiento.
ARQUITECTURA.md y DEPENDENCIAS.md detallan versiones, módulos y justificaciones. El
plan de cada funcionalidad selecciona las dependencias que necesita y los manifiestos
ejecutables fijan las versiones utilizadas. Las especificaciones funcionales conservan
las necesidades de la persona y los criterios de aceptación.

### Ramas e integración con Gitflow

| Rama | Origen | Finalidad y destino |
|---|---|---|
| `main` | Rama principal inicial | Historial publicable; recibe releases y hotfixes. Cada publicación lleva una etiqueta `vX.Y.Z`. |
| `develop` | `main` | Integración de funcionalidades para la siguiente entrega; recibe features y la reintegración de releases/hotfixes. |
| `feature/<numero>-<nombre>` | `develop` | Una funcionalidad Spec Kit, con su documentación y cambios necesarios; se integra en `develop`. |
| `release/<X.Y.Z>` | `develop` | Estabilización, documentación y ajustes de la versión; sin nuevas funcionalidades. Se integra en `main` y `develop`. |
| `hotfix/<X.Y.Z>` | `main` | Corrección urgente de la versión publicada. Se integra en `main` y `develop`; también en una release activa si la hay. |

Las ramas feature iniciales previstas son `feature/001-formulario-guiado`,
`feature/002-captura-explicaciones` y `feature/003-interaccion-voz`. Se crean al
comenzar el trabajo correspondiente, sin crear ramas vacías por anticipado.
Los directorios `specs/001-formulario-guiado`, `specs/002-captura-explicaciones`
y `specs/003-interaccion-voz` conservan sus nombres.

El ciclo specify -> clarify cuando corresponda -> plan -> tasks -> analyze ->
implement -> converge se realiza dentro de la feature. Antes de integrar, el PR
DEBE identificar la spec, resumir el comportamiento resultante y registrar las
comprobaciones realizadas y las limitaciones pendientes. Una funcionalidad no se
declara completa mientras falten criterios necesarios de su alcance.

Las integraciones entre ramas Gitflow DEBEN conservar un commit de merge,
equivalente a `--no-ff`, para identificar la entrega. Una release o hotfix no se
considera cerrada hasta completar los destinos correspondientes y etiquetar el
commit publicado de `main`. Las versiones de la aplicación son independientes
de la versión de esta constitución.

Spec Kit DEBE resolver la funcionalidad por `.specify/feature.json` o mediante
`SPECIFY_FEATURE_DIRECTORY`; no debe deducir el directorio de spec añadiendo el
prefijo Git `feature/`. El identificador lógico permanece `001-formulario-guiado`
para la primera entrega. Si se establece `SPECIFY_FEATURE`, utiliza ese identificador
sin prefijo. Al cambiar de funcionalidad se comprueba el contexto seleccionado
antes de generar o modificar artefactos. Las ramas Git reales se gestionan por
separado del nombre lógico que devuelve Spec Kit.

La inicialización Git y la creación efectiva de `main`/`develop` son trabajo
de arranque pendiente. Este acuerdo define el flujo y no declara esas operaciones
ejecutadas. El despliegue público de una versión corresponde a una release o
hotfix integrado y etiquetado en `main`; cualquier vista previa se identifica como tal.

## Governance

Esta constitución registra los principios acordados para PasoClaro. Una modificación
de un acuerdo central DEBE actualizar la constitución y los documentos afectados.
Las instrucciones posteriores del usuario se incorporan a esa revisión.

La versión sigue SemVer: MAJOR para cambios incompatibles de principios, MINOR para
nuevos principios o ampliaciones sustanciales y PATCH para aclaraciones. La revisión
de especificaciones y cambios DEBE comprobar los principios aplicables al trabajo.

**Version**: 1.2.0 | **Ratified**: 2026-12-11 | **Last Amended**: 2026-12-12
