# Preflight002 — bloqueado por política organizacional

Fecha: 2026-12-14. T057 permanece pendiente; T058–T066 dependen de este gate.

## Herramientas y revisión

Revisión funcional17335976084fa533002f44ff7b9a5d29fb1662a5, PR23.
CI push49308944346 y PR49308963845 aprobados, incluidos120 testsJava,98Angular,
los recorridos de navegador y cuatro ejecuciones accesibles del frontend extraído
del artefacto. verification-tools.zip y ambosZIP se extrajeron tras comprobar
manifiesto, SHA256 e identidad de recursos. No se usó el candidato local en nube.

## Metadatos reales aprobados

Perfil acordado: hackaton-aws-codigo-facilito, región us-east-2. Identidad del bucket001
contrastada con el recurso físico; modelo amazon.nova-lite-v1:0 ACTIVE/ON_DEMAND.
Cuota Lambda compartida10; presupuestoACCOUNT mensualUSD10 con avisos50/80/100%.
Gasto comunicado por Budgets:USD0; puede tener desfase. Capacidad disponible al
comprobar:86 sesiones,300 análisis y20 invocacionesBedrock. Controlenabled=true.
No se reiniciaron contadores ni se modificó presupuesto, stack o publicación001.

La primera lectura del presupuesto produjo un falso bloqueo porque CostFilters
omitido se contó como propiedad nula en PowerShell. Se corrigió enT052, se añadió
una regresión y se repitió el preflight con herramienta del nuevo artefactoCI.
Todos los metadatos quedaronPASS; ese defecto ya no es el bloqueo actual.

## Bloqueo observado

PrepareDemoGuide --mode probe terminó con AccessDeniedException al invocarOCR.
La comprobación directa con el PNG de prueba confirmó el motivo:
textract:DetectDocumentText recibe un explicit deny en una service control policy.
El perfil también recibió AccessDenied al consultar organizations:DescribePolicy;
no permite determinar desde aquí las condiciones completas ni editar esaSCP.
No se invocó Bedrock ni se publicó una guía; su permiso real sigue sin comprobar.

El14 de diciembre el usuario decidió solicitar la habilitación de Textract en la
cuenta actual. Se necesita que el administrador/organizador permita esa acción en
us-east-2 para el operador y el futuro rol del worker. Conceder solo permisosIAM no
resuelve un explicit deny organizacional. No se cambian región/modelo/cuenta como
atajo; no se alteró ninguna política organizacional.

## Reanudación

Cuando el administrador confirme la habilitación, repetirT057 con la herramienta
verificada y -RunServiceProbe. Solo si OCR e IA reales pasan se preparan release,
change set, revisión de seis explicaciones y despliegueT058–T061. Después se prueban
corpusAWS, seguridad, accesibilidad y rendimiento. La nueva prueba manualNVDA se
solicita al usuario cuando el flujo publicado esté listo; la evidencia001 no se
reutiliza como evidencia002.

Informes privados: .local/verification/002-aws-metadata.json,
002-aws-services.json y002-textract-probe-private.json. No se versionanARNs de cuenta,
identidad, ID de política, credenciales ni contenidosOCR. Este informe no acredita
permisoTextract/Bedrock, reconocimiento deP05 o publicación002.
