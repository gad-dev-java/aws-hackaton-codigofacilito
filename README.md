# PasoClaro

Una aplicación web que explica un formulario en lenguaje sencillo, presenta una
pregunta por pantalla y permite revisar las respuestas antes de descargar un PDF.
Proyecto del reto de impacto social del Hackathon AWS desde Cero.

La entrega **001** incluye el recorrido escrito de inscripción simulada a talleres
municipales de Villa Ejemplo. Usa únicamente nombres y domicilios inventados.
OCR/IA corresponden a 002 y voz a 003; todavía no están implementados.

[Abrir PasoClaro](https://main.d2kvf14s4pkxpo.amplifyapp.com) · versión desplegada **v0.1.4**, región us-east-2.
El recorrido escrito de 001 está publicado. Consulta el [estado de tareas y pendientes](specs/001-formulario-guiado/tasks.md) y la [evidencia de publicación y rendimiento por versión](docs/verificacion/001-publicacion.md).

## Ejecutar localmente

Requisitos: Java 21, Node 24.14.0, npm 11.21.1, Docker Desktop con contenedores Linux
y AWS CLI v2. El entorno local usa credenciales ficticias; no necesita entrar a AWS.

Desde PowerShell en la raíz:

~~~powershell
docker compose -f infra/local/compose.yaml up -d
./scripts/local-init.ps1
./backend/mvnw.cmd -B -ntp -f backend/pom.xml verify
java -jar backend/api/target/pasoclaro-api-local.jar
~~~

En otra terminal:

~~~powershell
cd frontend
npm ci
npm start
~~~

Abre [PasoClaro local](http://localhost:4200). API:
[salud](http://localhost:8080/actuator/health) y
[Swagger local](http://localhost:8080/swagger-ui/index.html).
En Linux/macOS utiliza backend/mvnw en lugar de mvnw.cmd.

El volumen Docker conserva las sesiones; .local/objects conserva versiones privadas
de los PDF. La recuperación dura 24 horas desde crear la sesión, en el mismo origen
y navegador. Solo se persiste la credencial; los cambios sin confirmar no se recuperan.
El inicializador conserva el contador global de la demo.

## Stack y organización

Java 21, Spring Boot 4.0.10, Lombok, AWS SDK v2, PDFBox 3.0.8 y Maven Wrapper 3.9.16.
Angular 21.2.27, CDK, TypeScript 5.9.3, Vitest y Playwright.
Versiones y motivos: [DEPENDENCIAS.md](DEPENDENCIAS.md).

| Carpeta | Contenido |
|---|---|
| backend/common | Definición, repertorio y validación independientes de Spring/AWS |
| backend/api | HTTP, autorización, transacciones, PDF y almacenamiento |
| frontend | Pantallas Angular accesibles y estado en memoria |
| templates/taller-demo/v1 | PDF, seis campos, guía, repertorio y fuente/licencia |
| contracts | OpenAPI compartido y ejemplos |
| specs/001-formulario-guiado | Spec, plan, tareas y contratos de esta entrega |
| infra y scripts | DynamoDB Local, SAM, publicación y verificaciones |

## Verificar

~~~powershell
node scripts/finalize-template-manifest.mjs --check
./backend/mvnw.cmd -B -ntp -f backend/pom.xml verify
cd frontend
npm test -- --watch=false
npm run build
npx playwright install chromium webkit
npx playwright test --workers=1
~~~

Playwright necesita API y Angular locales activos. Para un recorrido automatizado
extenso se puede iniciar la API con --pasoclaro.enforce-rate-limit=false; la configuración
normal conserva el límite. Las pruebas Java usan tablas locales temporales y no
reinician el contador de la aplicación.

Para comprobar el contrato TCP, instala scripts/requirements-verification.txt en un
entorno Python y ejecuta scripts/smoke-local.py. Registros observados:
[resultados](docs/verificacion/resultados.md) y
[accesibilidad](docs/verificacion/001-us1-accesibilidad.md). El usuario confirmó
manualmente NVDA en Brave, teclado y zoom nativo al 200%; esa confirmación no se
presenta como una captura automática de audio.

## Publicar

[Repositorio oficial](https://github.com/gad-dev-java/aws-hackaton-codigofacilito).
Gitflow: feature → develop → release → main y etiqueta; sin forzar historia.
Detalle: [docs/gitflow.md](docs/gitflow.md).

infra/template.yaml define HTTP API v2, Lambda, DynamoDB, S3 privado/versionado,
Amplify Hosting, logs de siete días y presupuesto mensual de USD 10 sobre el coste
total de la cuenta, con alertas.
La región permitida es us-east-2. El usuario aprobó la cuota compartida Lambda de 10,
sin reserva exclusiva; HTTP API limita 5 solicitudes/s.

La publicación recibe artefactos CI de una revisión etiquetada de main. El ZIP web
recibe únicamente API_BASE_URL de Outputs antes de subirlo a Amplify. Los datos
operativos privados se guardan en .local/deployment-inputs.json; no se suben correos,
identidad de cuenta ni credenciales. El presupuesto avisa y no limita la facturación.

Procedimiento y estado real: [infra/README.md](infra/README.md).
La publicación real y sus comprobaciones están en [001-publicacion.md](docs/verificacion/001-publicacion.md).
