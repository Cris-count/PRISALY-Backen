# Recorridos por rol en Postman

Importa la colección y el entorno del rol desde esta carpeta. Cada par comparte el prefijo indicado. Selecciona su entorno antes de empezar.

| Rol | Prefijo de los dos archivos | Entorno | Recorrido |
| --- | --- | --- | --- |
| Docente | `PRISALY-Flujo-Funcional-Completo` | PRISALY Recorrido docente local | Iniciar sesión, crear y publicar un caso, programar una sesión, convocar al estudiante, iniciar y finalizar la sesión académica y salir. |
| Administrativo | `PRISALY-Recorrido-Administrativo` | PRISALY Recorrido administrativo local | Iniciar sesión como administrador, consultar identidad, roles y permisos, dar de alta un docente, asignarle CREAR_CASO, verificar la asignación y salir. |
| Estudiante | `PRISALY-Recorrido-Estudiante` | PRISALY Recorrido estudiante local | Solicitar y validar un código, consultar las convocatorias propias y cerrar sesión. |

## Docente y administrativo

Introduce la contraseña de la cuenta local en `personnelPassword` (docente) o `adminPassword` (administrativo). Comprueba el correo seleccionado y ejecuta **Run collection** con una iteración. Cada ejecución docente genera un caso publicado, una sesión finalizada y una convocatoria. Cada ejecución administrativa registra un docente nuevo con un correo de prueba único.

## Estudiante

1. Envía **Solicitar código por correo**. El entorno trae `estudiante.bruno@prisaly.local`, el mismo estudiante que convoca el recorrido docente.
2. Abre [Mailpit local](http://localhost:18025), busca el mensaje nuevo para ese correo y copia el código de ocho dígitos en la variable local `codigo`. Conserva los ceros iniciales. El código vence a los cinco minutos.
3. Envía **Validar el código recibido**. Postman conserva la cookie de sesión en su gestor de cookies. Usa la misma URL base durante todo el recorrido.
4. Envía **Consultar mis convocatorias** y después **Cerrar mi sesión**. Una lista vacía es válida cuando el estudiante aún no tiene convocatorias autorizadas.

## Regenerar

Desde la raíz del repositorio backend ejecuta `node postman/pruebas-flujo/build_flujo_completo.mjs`. El archivo de comprobaciones de flags es independiente de los tres recorridos.
