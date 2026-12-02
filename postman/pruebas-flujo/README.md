# Un solo entorno para las pruebas manuales

Importa la carpeta [importar](importar). Contiene una colección con tres carpetas y un entorno. Selecciona **PRISALY local** durante toda la práctica. Los tres roles usan la API y la base de datos del puerto 8080.

1. **Administrador.** Usa las credenciales administrativas de 8080 en `adminEmail` y `adminPassword`. Define `passwordDocenteNuevo` (al menos 12 caracteres). El paso 05 crea el docente y guarda el correo devuelto y su contraseña en las variables locales del login docente. El paso 06 asigna los cinco permisos del recorrido. El paso 07 permite comprobarlos.
2. **Alta del estudiante.** Antes de empezar, rellena `nombreAlta` y `correoAlta` con el nombre y buzón real de prueba. Elige `docente` (predeterminado) o `administrador` en `altaEstudiantePor`. Ejecuta el alta en la carpeta elegida. La otra carpeta omite esa petición. Tras el 201, Postman guarda el UUID y el correo registrado en este mismo entorno.
3. **Docente.** Inicia sesión, crea y publica el caso, programa la sesión y convoca al estudiante. Al crear la convocatoria, el backend encola la notificación para el correo asociado al UUID guardado.
4. **Estudiante.** Envía las peticiones a mano. Solicita el código para el correo guardado, abre su buzón, copia los ocho dígitos a `codigo`, valida y consulta tus convocatorias. Conserva el gestor de cookies de Postman habilitado.

Puedes practicar el paso de alta administrativa o docente por separado. Si repites el alta de una persona existente, el backend responde 409. La cuenta temporal de 18081 y los datos creados allí pertenecen a otra base. Los recorridos integrados usan un único `baseUrl`.

Desde la raíz del backend, `node postman/pruebas-flujo/build_flujo_completo.mjs` regenera los dos archivos importables.
