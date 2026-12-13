# Publicación de 001

Estado: publicación pendiente; el tag v0.1.0 no se desplegó porque su CI detectó
un fallo de edición en WebKit. Se prepara hotfix/0.1.1 antes de publicar.

- [PR funcional #1](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/pull/1):
  integrado a develop con commit de merge.
- [CI funcional aprobado](https://github.com/gad-dev-java/aws-hackaton-codigofacilito/actions/runs/49050097131).
- Pruebas locales y confirmación manual de Brave/NVDA registradas por separado.
- Se publicarán artefactos CI de la revisión etiquetada de main, con checksums.
- Región permitida us-east-2; cuota Lambda compartida 10 aprobada.

Los identificadores de release, Outputs y resultados públicos se incorporarán desde
feature/001-evidencia-publicacion después del despliegue real.

El foco diferido del título podía interrumpir la escritura iniciada antes del
siguiente frame. La corrección conserva el foco del control que la persona ya
está usando y descarta solicitudes de foco superadas por otra más reciente.
Una regresión con el frame controlado comprueba ese caso y la navegación normal.
