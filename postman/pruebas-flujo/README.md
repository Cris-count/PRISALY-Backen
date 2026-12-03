# Un solo entorno para las pruebas manuales

Importa la carpeta [importar](importar). Si ya tienes el entorno configurado, actualiza únicamente la colección. Selecciona **PRISALY local** durante toda la práctica. Los tres roles y las carpetas de pruebas usan la misma API del puerto 8080.

1. **Administrador.** Usa las credenciales administrativas de 8080 en `adminEmail` y `adminPassword`. Define `passwordDocenteNuevo` (al menos 12 caracteres). El paso 05 crea el docente y guarda el correo devuelto y su contraseña en las variables locales del login docente. El paso 06 asigna los cinco permisos del recorrido. El paso 07 permite comprobarlos.
2. **Alta del estudiante.** Antes de empezar, rellena `nombreAlta` y `correoAlta` con el nombre y buzón real de prueba. Elige `docente` (predeterminado) o `administrador` en `altaEstudiantePor`. Ejecuta el alta en la carpeta elegida. La otra carpeta omite esa petición. Tras el 201, Postman guarda el UUID y el correo registrado en este mismo entorno.
3. **Docente.** Inicia sesión, crea y publica el caso, programa la sesión y convoca al estudiante. Al crear la convocatoria, el backend encola la notificación para el correo asociado al UUID guardado.
4. **Estudiante.** Envía las peticiones a mano. Solicita el código para el correo guardado, abre su buzón, copia los ocho dígitos a `codigo`, valida y consulta tus convocatorias. Conserva el gestor de cookies de Postman habilitado.

Puedes practicar el paso de alta administrativa o docente por separado. Si repites el alta de una persona existente, el backend responde 409. La cuenta temporal de 18081 y los datos creados allí pertenecen a otra base. Los recorridos integrados usan un único `baseUrl`.

Desde la raíz del backend, `node postman/pruebas-flujo/build_flujo_completo.mjs` regenera los dos archivos importables.

## Pruebas para ejecutar a mano

| Qué quieres comprobar | Cuándo ejecutarlo y qué observar |
|---|---|
| Autenticación negativa | Ejecuta la carpeta en cualquier momento. Tanto la petición sin token como la que lleva uno inválido deben devolver 401 y `UNAUTHENTICATED`. |
| Autorización y reglas de negocio | Pausa el recorrido docente después de crear la convocatoria y antes de iniciar la sesión académica. Ejecuta esta carpeta. El docente que consulta permisos administrativos recibe 403 con `ADMIN_REQUIRED`. Repetir la convocatoria devuelve 409 con `M4-CONVOCATORIA-DUPLICADA`. |
| M7 · Entrega de notificaciones | Al convocar, el 201 confirma el registro. Abre el buzón de `correoEstudiante` y verifica el destinatario y la convocatoria recibida. Guarda esa evidencia sin incluir el código de acceso. En el recorrido estudiantil, el 204 al validar el código recibido comprueba el segundo envío; luego la consulta comprueba que la convocatoria pertenece a la sesión creada. |
| Funcionalidades deshabilitadas | Ejecuta **Flags · Con sesión administrativa** como carpeta completa. Ejecuta **Flags · Con sesión estudiantil** después de validar el código y antes de cerrar la sesión estudiantil. Se esperan 404 para rutas ausentes y 405 para el listado de casos. Un 401 o 403 indica que debes revisar la sesión o el origen. |
| M5 · Participación e intentos | En una instancia con inicio y finalización publicados, pausa al docente justo después de iniciar la sesión académica. Valida el código del estudiante convocado. Con ambas sesiones abiertas, ejecuta M5 una vez para crear un intento, guardar la primera respuesta y finalizar. |
| M6 · Evaluación y calificaciones | Con evaluación y liberación publicadas, continúa después de M5. El docente evalúa con la rúbrica guardada, consulta la nota y la libera. El estudiante consulta la nota publicada con su cookie. Después puedes finalizar la sesión académica y cerrar ambas sesiones. |

### Resultados de las aserciones

En Postman, usa **Test Results** después de **Send** o **Run folder** para ver el resultado conjunto. Ejecuta las carpetas según las condiciones de la tabla. El código del estudiante requiere intervención manual.

El 2 de diciembre de 2026, Postman CLI ejecutó **Autenticación negativa** y **Flags · Con sesión administrativa** contra localhost:8080. Pasaron **21 de 21 aserciones en 10 peticiones**. El alcance de esa corrida fue el acceso administrativo, dos rechazos de autenticación, seis comprobaciones de rutas por flag y el cierre administrativo.

La campaña de cierre con inicio real de M5, evaluación M6 y prueba independiente de flags tiene dos configuraciones de backend. Consulta las [instrucciones de importación y ejecución](../../PRISALY_QA_POSTMAN_CIERRE_20261202/15-INSTRUCCIONES-POSTMAN.md).
