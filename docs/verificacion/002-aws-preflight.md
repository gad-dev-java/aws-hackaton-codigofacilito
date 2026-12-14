# Preflight002

2026-12-14: accesoAWS válido con el perfil acordado, us-east-2, bucket001
contrastado, NovaLite regionalACTIVE/ON_DEMAND y cuota Lambda compartida10.
Contadores observados:86 sesiones,300 análisis y20 invocaciones disponibles.
Presupuesto realACCOUNT mensualUSD10, avisos50/80/100%, gasto informadoUSD0.

La primera ejecución de metadatos quedó BLOCKED por un error del verificador:
CostFilters ausente se contó como una propiedad nula en PowerShell. El presupuesto
real sí cubre la cuenta. Se vuelve a T052 para corregir y probar la herramienta,
obtener un nuevo artefactoCI y repetirT057. No se cambió el presupuesto ni se
reiniciaron contadores. No se invocaron todavía Textract/Bedrock.
