# Correcciones implementadas

- Dos colecciones se generan a partir de las fuentes existentes mediante `node postman/pruebas-flujo/build_flujo_completo.mjs` y `node postman/pruebas-flujo/build_cierre.mjs`, desde el backend. A y B verifican perfil y puerto. Cada ambiente sirve a los tres roles.
- Las asignaciones usan los cinco identificadores obtenidos del catálogo; los permisos se consultan después del lote. La revocación y restitución utilizan el UUID del docente creado. Se incluyó la comprobación de acceso efectivo.
- Se mantienen en el entorno los datos de entrada y los datos del estudiante compartidos entre roles. La colección encadena tokens, ETags, UUID de entidades, hash narrativo, identificación de la participación y calificación. Los cierres invalidan las sesiones. El segundo estudiante usa un buzón independiente.
- La campaña prepara primero la sesión y su convocatoria y conserva abiertas las sesiones necesarias para M5 y M6. Antes de responder se cambia de exploración a cuestionario. La evaluación utiliza el intento finalizado y la rúbrica de ese caso.
- El acceso estudiantil utiliza la solicitud pública, el correo capturado para el alumno sintético, la validación y la cookie oficial. La lectura de Mailpit está restringida al QA local. Se ejecuta una petición separada para acreditar la entrega de convocatoria.
- B valida el estado, la estructura y la ruta del 404 de Spring, el método permitido en el 405 y el código de las negativas de seguridad. DH-04 a DH-06 ejercitan la protección sin cookie.
- Se añadió exportación sanitizada por solicitud y matrices CSV. Los reportes guardan estados, tiempos y nombres de aserción. Las credenciales y el export bruto se manejan en archivos temporales.
