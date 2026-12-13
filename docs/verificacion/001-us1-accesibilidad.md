# US1: accesibilidad — ejecución local

2026-12-12, Windows, rama feature/001-formulario-guiado, base 17ed0d0 más cambios.

| Comprobación | Resultado observado |
|---|---|
| Chromium y WebKit con Playwright 1.66.0 | Recorrido completo y descarga: PASÓ |
| Teclado | Salto al contenido, inicio, pregunta, pegado inválido y siguiente pregunta: PASÓ con Tab/Enter |
| Foco al editar desde revisión | Retorno al enlace Editar correspondiente: PASÓ |
| 320/390/768/1280 px, texto 20/22/24 px | Inicio y pregunta sin desbordamiento horizontal: PASÓ en ambos motores |
| Alto contraste | Cambio de paleta y captura observados en ambos motores |
| Zoom CSS 200% a 1280 px | Sin desbordamiento; no equivale a zoom nativo del navegador |
| NVDA | Usuario confirmó pregunta, error y siguiente pregunta/progreso; instalación 2026.3.2 comprobada |
| Recorrido manual completo | Usuario confirmó en Brave 159.1.101.63: seis campos, edición, descarga y recuperación con teclado |
| Zoom nativo 200% | Usuario confirmó ausencia de controles ocultos y orientación correcta |
| Chrome Android físico | NO EJECUTADO; la matriz automatizada no equivale a un teléfono real |

Se corrigió un foco diferido que podía devolver al campo después de tabular al
rechazar un pegado; ahora el mensaje se anuncia sin quitar el foco de otro control.
El salto al contenido tiene tabindex=0 explícito para WebKit.

Evidencia automatizada: frontend/e2e/accesibilidad.spec.ts y
.local/us1-accessibility.log; capturas/trazas privadas en frontend/test-results.
El PDF de máximos se renderizó y revisó visualmente: una página, valores íntegros,
tildes/diéresis legibles, etiquetas completas y omisión «No indicado».

Después de reiniciar, el usuario ejecutó la prueba y confirmó ambos grupos de
escenarios manuales en Brave. No hay grabación de audio: los dos controladores
nativos fallaron al iniciar por helper_unknown_error del sandbox. La fuente de
esta evidencia NVDA es la confirmación explícita del usuario, separada de Playwright.
