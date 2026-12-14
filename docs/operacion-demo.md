# PasoClaro: límites de operación y presupuesto de la demo

Fecha: 2026-12-12. Fuente de valores: [demo-config.yaml](../infra/demo-config.yaml).
Son límites definidos, pendientes de implementar y medir; no son cuotas ya aplicadas.

## 1. Límites

| Ámbito | Valor |
|---|---|
| Sesión | 24 horas desde la creación; no se renueva por actividad. |
| Documento | Una página, hasta 5 MiB; tres autorizaciones/reanálisis por sesión. |
| Escrituras confirmadas | Hasta 50 por sesión. |
| Solicitudes de lectura | Hasta 30 por sesión; repetir un Blob vigente no requiere otra solicitud. |
| Texto a Polly | Hasta 2000 caracteres por solicitud. |
| Dictado | Un turno activo por cliente, hasta 60 s y seis autorizaciones por sesión. |
| PDF | Hasta diez generaciones por sesión; reutilizar un PDF de la misma revisión no genera otro. |
| Binarios API | Hasta 2 MiB por PDF o audio. |
| JSON de solicitud | Hasta 16 KiB, además de los límites de cada esquema. |
| API Gateway | Objetivo de throttling: 5 solicitudes/s y ráfaga 10. No es una cuota financiera exacta. |
| Lambda | API: cuota compartida y timeout25s. Worker: cuota compartida y timeout90s; dos slots lógicos. |
| Firmas | Subida y conexión Transcribe: hasta 60 s, limitadas por sesión/credenciales. |
| Acceso a audio | Hasta cinco minutos, limitado por el vencimiento de la sesión. |
| Polling | Cada 2 s, una consulta en vuelo; informar espera después de 120 s. |
| Trabajo de documento | Deadline absoluto 300 s; lease del worker 110 s. |

La concurrencia reservada se verificará contra la cuota de la cuenta antes de aplicar
los valores. AWS impone condiciones sobre la capacidad no reservada restante.
[Referencia](https://docs.aws.amazon.com/lambda/latest/dg/configuration-concurrency.html).

## 2. Contadores acumulados

Los siguientes límites son para toda la ejecución de la demo, sin reinicio automático:

| Contador | Máximo |
|---|---|
| Sesiones creadas | 100 |
| Intentos de análisis reservados | 300 |
| Invocaciones Bedrock, incluidos intentos repetidos | 20 |
| Caracteres reservados antes de síntesis Polly | 100 000 |
| Autorizaciones de Transcribe | 120 |

Se reservan permisos de consumo atómicamente antes de llamar a un servicio. No se
devuelve un permiso de una llamada cuyo resultado quedó incierto. Idempotencia y
cache hits no incrementan contadores de una generación nueva.

Estos controles protegen la aplicación; no constituyen un límite absoluto de factura.
Una firma Transcribe puede iniciar un socket cuyo tiempo real no queda limitado por
su fecha de conexión, y otros consumos de cuenta no pasan por estos contadores.
La interfaz cierra el turno a los 60 segundos, pero esa regla no es un corte de AWS.

## 3. Reintentos y tiempos

SDK: un intento automático. Aplicación: máximo dos intentos por operación externa,
incluido el primero, con espera exponencial aleatoria entre 250 y 1500 ms.
Solo se repiten fallos transitorios, no validaciones ni permisos denegados.
Cada intento utiliza además el plazo restante de su solicitud/trabajo; no inicia
otra llamada si ya no queda tiempo suficiente para completarla.

En la API, cada intento externo tiene hasta 6 s y el conjunto un plazo de 18 s,
dejando margen dentro del timeout de 25 s. En el worker, cada intento tiene hasta
10 s y el conjunto por servicio hasta 22 s. OCR y generación, caché y persistencia
deben caber en los 90 s de función.

Bedrock comparte los dos intentos entre red y corrección de JSON: no hay bucles anidados
que multipliquen llamadas. Se configura MaximumRetryAttempts=0 para errores de función
y MaximumEventAgeInSeconds=120. El handler registra FAILED al agotar su recuperación;
una interrupción no capturada se recupera mediante deadline y reintento explícito.
Los reintentos de plataforma por throttling/errores de sistema siguen sus reglas y
se mantienen acotados por la edad del evento y las condiciones del documento activo.
[Configuración asíncrona AWS](https://docs.aws.amazon.com/lambda/latest/dg/invocation-async-configuring.html).

## 4. Respuesta al alcanzar límites

- Throttling temporal: 429 RATE_LIMITED, retryable=true y Retry-After.
- Cuota de sesión agotada: 429 RATE_LIMITED, retryable=false y limitScope=SESSION.
- Cuota acumulada agotada: 429 RATE_LIMITED, retryable=false y limitScope=DEMO.
- El cliente no reintenta automáticamente una cuota que no se repone.
- El límite de voz mantiene la alternativa escrita. Un límite de generación no elimina
  guías, respuestas ni PDFs ya confirmados.
- Los contadores solo se reinician mediante una acción explícita del operador; no
  se ofrece una ruta pública para hacerlo.
- El interruptor mutationsEnabled=false devuelve 503 DEMO_PAUSED para nuevas intenciones
  de escritura o generación. Permite GET, DELETE y recuperar intenciones ya confirmadas.
  El frontend explica la pausa y no anuncia un guardado.

## 5. Presupuesto y observabilidad

Objetivo mensual del proyecto: USD 10. Alertas reales al 50%, 80% y 100%, equivalentes
a USD 5, 8 y 10. No se crea una suscripción ni se envían correos en esta fase.
BudgetEmail se suministrará por el responsable al configurar las alertas.

El presupuesto existente cubre ACCOUNT; las etiquetas Project=PasoClaro se conservan. La asignación de costos debe
estar activa; el desfase de etiquetas/facturación debe registrarse. El presupuesto es
de seguimiento, no un cierre exacto de gasto. AWS documenta actualizaciones diferidas.
[AWS Budgets](https://docs.aws.amazon.com/cost-management/latest/userguide/budgets-managing-costs.html).

Métricas: solicitudes, latencias, 4xx/5xx, errores de OCR/IA/voz, reintentos,
cache hits, páginas procesadas, caracteres sintetizados y tokens informados por
Bedrock. Las cifras de costo se calculan con datos reales y precios vigentes cuando
se midan; no se deduce una factura a partir del contador de autorizaciones.

Logs de siete días, sin cuerpos, tokens, URLs firmadas, audio, respuestas ni IP de
origen. Las dimensiones de métricas no contienen sessionId para evitar cardinalidad
innecesaria. Las alarmas y logs no reemplazan la comprobación de permisos y cuotas.

## 6. Metas y mantenimiento

Metas iniciales para medir por separado: lecturas/guardados calientes p95 <=2 s,
PDF p95 <=10 s, primera lectura <=10 s y documento aceptado <=45 s. Se reportan
también arranques fríos y fallos; no se presentan las metas como resultados.

La URL se conserva accesible durante la revisión del hackathon. Después del anuncio
se revisa el consumo y se decide el retiro; no se programa una eliminación que pueda
dejar al jurado sin demo. Retirar el stack requiere identificar datos que se retienen,
incluidas versiones S3, y comprobar que la factura no sigue creciendo.

### Actualización de implementación002 — 2026-12-13

La base001 está publicada; el diseño002 se implementa en su rama feature. Prevalecen
us-east-2, cuota Lambda compartida de10 sin reserva en ambas funciones y presupuesto
existente ACCOUNT/USD10. Dos slots lógicos no reservan capacidad Lambda. No se han
comprobado todavía OCR/IA reales en la cuenta. Versiones/BOM son los de los manifiestos
vigentes, no una instalación nueva; el worker incorpora solo las dependencias del
plan002. Las observaciones históricas anteriores no acreditan ejecución de002.
