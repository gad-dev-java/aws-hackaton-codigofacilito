# PasoClaro: verificación y entrega del hackathon

Fecha: 2026-12-12. Plan de comprobación, no resultados de la aplicación.
Se basa en las [specs](../specs/README.md), el [contrato](contrato-api.md) y el
reglamento proporcionado por el equipo.

## 1. Navegadores y accesibilidad

| Entorno | Recorrido |
|---|---|
| Windows, Chrome estable + NVDA estable | Recorrido completo con teclado y lector: preguntas, errores, progreso, edición, dictado y descarga. |
| Windows, Edge estable | Recorrido escrito, voz y descarga; prueba de teclado y contraste. |
| Android, Chrome estable | Captura y formulario en dispositivo real, micrófono, teclado virtual y descarga. |
| Playwright, motores Chromium y WebKit disponibles en CI | Regresión de flujo y disposición; la emulación no se presenta como prueba en un iPhone real. |

Se registra la versión exacta al ejecutar, sin congelar ahora una versión de navegador
que puede actualizarse. Si falta un dispositivo, navegador o lector, se informa como
no ejecutado. No se declara certificación ni cobertura universal.

Anchos: 320, 390, 768 y 1280 px; texto estándar y 24 px; zoom al 200%. Deben poder
operarse controles sin desbordamiento horizontal, ocultación del foco o acciones
esenciales que dependan del hover. Los colores y el alto contraste se comprueban
en sus estados normales, seleccionados, de foco y error.

## 2. Construcción y contratos

1. Compilar con Java 21, Maven Wrapper y las versiones acordadas.
2. Comprobar alineación Boot 4.0.10, adaptador 3.0.4, Function 5.0.6, Jackson 3.2.4
   y BOM/anotaciones Jackson 2.22.4
   antes de dar por validada la propuesta de dependencias.
3. Ejecutar una petición HTTP API v2 contra el adaptador, serialización JSON y entrega
   binaria real de PDF/audio; comprobar base64 y Content-Type en Lambda/API Gateway.
4. Compilar Angular mediante npm ci y verificar estados/foco en modo zoneless.
5. Validar OpenAPI y ejemplos, y contrastar las respuestas reales de Spring con el
   contrato compartido. Validar el JSON del modelo con su esquema específico.

Las pruebas de lógica usan el reloj controlado y clientes de servicio sustituibles.
La concurrencia de persistencia se prueba además contra DynamoDB Local o una tabla
de integración aislada; no se declara probada una transacción solamente por un mock.
S3 versionado, notificaciones, firmas y servicios IA/voz requieren un smoke test real.

## 3. Criterios de recorrido

| ID | Comprobación | Referencia |
|---|---|---|
| V01 | Completar seis campos, omitir apoyo y comparar revisión/PDF. | 001/SC-001, SC-005 |
| V02 | Corregir un campo y conservar los demás, incluidas tildes y longitudes máximas. | 001/SC-001 |
| V03 | Recuperar avance confirmado antes de 24 h y rechazar acceso vencido o revocado. | 001/SC-002, SC-004 |
| V04 | Dos cambios con la misma revisión: uno confirma y el otro devuelve conflicto sin sobrescribir. | 001/FR-004, FR-011 |
| V05 | Repetir una intención y perder una respuesta de red sin duplicar escritura o trabajo. | 001/FR-011; contrato |
| V06 | Usar token ajeno, identificador de PDF/audio ajeno y descarga de revisión anterior. | 001/SC-004 |
| V07 | Completar y corregir con teclado y lector de pantalla; comprobar foco de retorno. | 001/SC-003 |
| V08 | Ejecutar los dieciséis documentos del corpus y sus acciones de recuperación. | 002/SC-001, SC-003 |
| V09 | Revisar seis explicaciones reales contra sus instrucciones, conservando condiciones. | 002/SC-002 |
| V10 | Reintento, evento duplicado, análisis tardío, timeout y cambio a ejemplo sin perder respuestas. | 002/SC-004 |
| V11 | Lectura controlada, detener/repetir y detenerla al comenzar dictado. | 003/SC-003 |
| V12 | Dictar, corregir un número y confirmar; comparar revisión/PDF. | 003/SC-001, SC-002 |
| V13 | Micrófono denegado, silencio, desconexión y límite del turno: seguir por escrito. | 003/SC-004 |
| V14 | Cambio de campo o cancelación descarta resultados tardíos y no confirma borradores. | 003/SC-005 |
| V15 | Cuotas agotadas y pausa de demo no anuncian guardado; se conservan valores confirmados. | Manejo transversal de fallos |
| V16 | Navegar desde URL pública y otro navegador sin sesión de consola AWS. | SC-007 global |

El [registro de fixtures](verificacion/fixtures.yaml) define seis entradas aceptables,
diez negativas y ocho fallos de modelo. Los archivos todavía deben producirse.
Los fallos simulados se inyectan desde pruebas internas, nunca mediante parámetros
públicos que cambien el comportamiento de los servicios.

## 4. Metas, medición e impacto

Las metas de latencia están en [operación](operacion-demo.md). Se toman al menos
veinte muestras por ruta evaluada y se informa tamaño de muestra, p95, fallos y
condición fría/caliente. No se extrapola esa muestra a una garantía de producción.

La evaluación exploratoria usa tres voluntarios y respuestas ficticias. Objetivo:
al menos dos completan los seis campos en hasta diez minutos sin que otra persona
introduzca respuestas por ellos. Se registran inicio/fin, resultado, ayudas solicitadas
y barreras encontradas, incluidos abandonos. Se usan códigos U01–U03; no se registran
nombres, diagnósticos ni características personales en el repositorio público.
Si la prueba no se realiza, se presenta como pendiente y no como impacto demostrado.

## 5. Evidencia

El [registro de resultados](verificacion/resultados.md) comenzará como NO EJECUTADO.
Cada resultado futuro tendrá fecha, versión/commit, entorno, pasos, resultado esperado
y observado, estado y referencia a evidencia.

- Capturas: solo formulario y datos de prueba; ocultar cuenta AWS, tokens y correos.
- Logs/metricas: estados, tiempos y conteos reales; sin cuerpos ni grabaciones.
- Generación: registrar modelo y promptVersion, revisión de las seis explicaciones,
  cache hits y tokens informados por AWS. No confundir la caché con una invocación nueva.
- Voz: comprobar Transcribe y Polly reales; una interfaz con botones simulados no
  acredita integración ni tiempos del servicio.
- PDF: comparar cada campo con la revisión confirmada y abrir el archivo descargado.

La vista de diseño existente y los contratos ya validados son evidencia documental.
No acreditan la aplicación terminada. Los perfiles de demo pública usarán servicios
reales; mocks y fallos inducidos permanecen en entornos de prueba.

## 6. Entregables y cierre

Según el reglamento aportado:

- Repositorio público GitHub con código y README.
- URL pública de la aplicación funcional en AWS.
- Un video por equipo, de máximo cinco minutos, mostrando objetivo, componentes,
  demo funcional y uso de AWS.
- Integrantes registrados que contribuyeron al proyecto.

El cierre oficial es el 14 de diciembre de 2026 a las 23:59 en UTC-6:
**15 de diciembre de 2026 a las 00:59 en Lima (UTC-5)**.
El anuncio está previsto para el 17 de diciembre. Se conservará la URL durante
la revisión; estas fechas proceden del reglamento proporcionado, no de una consulta
de cambios posteriores del organizador.

El README final incluirá problema y alcance, URL, video, arquitectura, servicios AWS
y su función, versiones, comandos de ejecución local comprobados, variables sin
secretos, despliegue, datos ficticios, limitaciones y evidencia.
Los comandos solo se presentarán como funcionales después de ejecutarlos.

## 7. Guion de video objetivo: 4 minutos 30 segundos

| Segmento | Segundos | Mostrar |
|---|---|---|
| Problema | 20 | Barrera digital y persona que necesita completar una tarea. |
| Alcance | 25 | Formulario conocido, datos ficticios y URL pública. |
| Captura | 35 | Subir el formato y mostrar estados reales y referencia de origen. |
| Formulario y voz | 60 | Responder, dictar dirección ficticia, corregir y confirmar. |
| Revisión y PDF | 40 | Editar una respuesta y abrir el PDF correcto. |
| Recuperación | 30 | Retomar avance y mostrar una alternativa escrita ante fallo de voz. |
| AWS | 35 | Arquitectura y evidencia de servicios reales, sin secretos. |
| Resultado | 25 | Evidencia obtenida, limitaciones honestas y ubicación de entregables. |

El objetivo suma 270 segundos y deja margen frente al máximo de 300. Si se acelera
una espera o hay cortes, no se presenta ese montaje como una medición de latencia.
