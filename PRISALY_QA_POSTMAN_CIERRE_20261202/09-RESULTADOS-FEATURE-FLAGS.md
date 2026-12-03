# Validación de flags

El archivo B-02.json recoge las trece comprobaciones y su preparación. Se usó un bearer administrativo o la cookie estudiantil según la ruta. En DH-04, DH-05 y DH-06 se desactivó exclusivamente el envío de cookies del cliente para comprobar la barrera de autenticación.

| ID | Condición en B | HTTP en B | Contraste en A |
|---|---|---:|---|
| DH-01 | prisaly.m3.listado.enabled=false | 405 y Allow contiene POST | Listado docente 200 y caso propio presente |
| DH-02 | prisaly.m5.inicio-finalizacion.publicacion.enabled=false | 404 | Inicio 201 y reanudación 200 |
| DH-03 | Mismo controlador de inicio y fin | 404 | Finalización real 200 |
| DH-04 | Consulta de intento protegido sin cookie | 401 | Consulta propia 200 |
| DH-05 | PUT de respuesta sin cookie | 401 | Primera respuesta y actualización 200 |
| DH-06 | Contenido sin cookie | 401 | Contenido con sesión y fase correcta 200 |
| DH-07 | prisaly.m5.exploracion.fases.http.enabled=false | 404 | Consulta de fase 200 con exploración habilitada |
| DH-08 | prisaly.m6.evaluacion.enabled=false | 404 | Evaluación 201 |
| DH-09 | Mismo ensamblaje de evaluación | 404 | Consulta docente 200 |
| DH-10 | prisaly.m6.liberacion.enabled=false | 404 | Primera liberación 201 y segunda 200 |
| DH-11 | Mismo ensamblaje de liberación | 404 | Nota del titular visible 200 |
| DH-12 | prisaly.m6.retroalimentacion.enabled=false | 404 | Retroalimentación docente 201 |
| DH-13 | prisaly.m7.reportes.participacion.enabled=false | 404 | Reporte CSV 200 |

Las propiedades de publicación de esta tabla están apagadas por defecto en la línea base. La aplicación de QA establece su valor antes de arrancar Spring. En los 404 de B se comprobaron status, error, ruta exacta y ausencia de código de dominio. En A, buscar una nota propia aún privada también devuelve 404, con CALIFICACION_NO_DISPONIBLE. El contraste usa el mismo binario, migraciones equivalentes, identidades autenticadas y una respuesta positiva de la operación equivalente.
