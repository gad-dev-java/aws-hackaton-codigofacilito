# Corpus002: resultados locales

Fecha:2026-12-14. Origen y SHA256 de cada archivo en tests/fixtures/documents/manifest.json.
P01–P06 y N01–N10 existen. P05 procede de la foto real suministrada por el usuario y no fue editada.

Preflight verificó los seis positivos. P01/P06 se reconocieron con bloques controlados construidos
a partir de sus PDF; P06 conserva texto adversarial en zona de respuesta y no lo incorpora a las fuentes.
NegativeCorpusTest verifica límites, archivo vacío, magic bytes, XFA, cifrado y varias páginas.
PDF con otra identidad, v2, apoyo obligatorio y horario distinto se rechazan por la regla determinista.
Guías AI01–AI08 se verifican con parser/validador Java y esquema JSON Python compartidos.

Los tests de imágenes controlados no equivalen a OCR de sus píxeles. P05, desenfoqueN07 y recorteN08
requieren ejecución real Textract antes de asignarles resultado observado en nube.
Los estados esperados del manifiesto son criterios; no se sustituyeron por resultados ficticios.
Regresión de119 pruebas Java completa y44 recorridos browser PASS. No hubo llamadasAWS.
