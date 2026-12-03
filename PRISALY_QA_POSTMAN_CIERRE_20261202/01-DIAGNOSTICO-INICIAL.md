# Diagnóstico inicial

Las 36 respuestas positivas y cuatro negativas observadas el 2 de diciembre en Desktop constituyen antecedentes manuales. La última corrida de esta campaña tiene datos, entorno, identificadores y resultados propios.

| Hallazgo | Causa y comprobación |
|---|---|
| 404 al iniciar M5 | El controlador de inicio y fin se registra con `prisaly.m5.inicio-finalizacion.publicacion.enabled=true`. El JAR de 8080 contiene el controlador y su configuración de referencia lo deja apagado. En B, una cookie válida y un origen permitido conducen a un 404 de enrutamiento. El mismo binario en A inicia un intento nuevo con 201. Una sesión cerrada en A produce un rechazo de dominio diferente. |
| 403 de creación de caso | El backend exige CREAR_CASO. La campaña revoca ese permiso a un docente recién creado, obtiene 403 FORBIDDEN, restituye el permiso y crea el caso. La causa de la sesión histórica concreta no se puede reconstruir a partir de un 403 aislado. |
| 400 frente a 409 en convocatoria duplicada | Los identificadores deben proceder de la sesión, el estudiante y la primera convocatoria persistidos. El segundo POST con esos mismos datos devuelve 409 y M4-CONVOCATORIA-DUPLICADA. |
| Nota privada frente a nota ajena | La consulta del titular antes de liberar recibe 404 CALIFICACION_NO_DISPONIBLE. La titularidad de un intento ajeno se comprueba primero y devuelve 403 FORBIDDEN. |
| Identidad estudiantil | El alta crea una cuenta activa sin credencial de personal. El estudiante obtiene un desafío y valida un código de correo para recibir una cookie. El contrato de alta de esta versión no contiene aceptación, versión ni fecha de consentimiento informado. Ese requisito queda sin acreditar. |
| Desfase en el orden | El cierre docente y la finalización académica estaban antes de participación y evaluación al ejecutar la colección entera. El recorrido A los mueve al final. |
