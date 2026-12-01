# Práctica manual en Postman

Importa la colección y el entorno del rol elegido. Si ya importaste una versión anterior, reemplaza ambos archivos cuando Postman lo ofrezca. Selecciona el entorno del mismo rol en la esquina superior derecha, abre la primera petición y pulsa **Send**. Avanza en orden y compara el estado HTTP y la pestaña **Test Results** después de cada envío. La descripción de cada petición indica el HTTP esperado.

| Rol | Archivos que debes importar (colección y entorno) | Cuenta de práctica | Acceso |
| --- | --- | --- | --- |
| Docente | `PRISALY-Flujo-Funcional-Completo.postman_*.json` | `docente.bruno@prisaly.local` | Escribe `LocalBruno!234` en el valor local de `personnelPassword`. |
| Administrativo QA | `PRISALY-Recorrido-Administrativo.postman_*.json` | `admin.qa@prisaly.invalid` | Escribe `LocalBruno!234` en el valor local de `adminPassword`. |
| Estudiante | `PRISALY-Recorrido-Estudiante.postman_*.json` | `estudiante.bruno@prisaly.local` | Código de ocho dígitos enviado al buzón de prueba. |

## Docente y estudiante juntos · puerto 8080

1. En **PRISALY Recorrido docente local**, envía los pasos **01–14**. Inicias sesión, creas el borrador, agregas escenario, pregunta, opciones y rúbrica, y publicas el caso. En la última respuesta comprueba `estado = PUBLICADO`. Postman conserva el identificador del caso y el ETag utilizado para editarlo.
2. Envía los pasos **15–20**. Al crear la sesión académica (**15**) anota el campo `id`. Al convocar al estudiante (**18**) espera **201**. Al iniciar la actividad (**20**) espera **200** y `estado = EnCurso`.
3. Cambia a **PRISALY Recorrido estudiante local** y envía **01 · Solicitar código por correo**. Espera **202**. Abre [Mailpit](http://localhost:18025), copia el código del mensaje más reciente para ese correo y guárdalo en el valor local de `codigo`. Conserva los ceros iniciales. El código dura cinco minutos y el intervalo mínimo para pedir otro es de un minuto.
4. Envía **02 · Validar el código recibido**. Un **204** con el cuerpo vacío indica éxito. Postman guarda la cookie `prisaly_estudiante`. Usa el mismo host y mantén habilitado el gestor de cookies.
5. Envía **03 · Consultar mis convocatorias**. Espera **200** y localiza la fila cuyo `idSesion` coincide con el `id` del paso docente 15. Envía **04 · Cerrar mi sesión** y espera **204**.
6. Vuelve al entorno docente y envía los pasos **21–22**. La sesión académica pasa a `Finalizado` y la sesión de acceso del docente se cierra con **204**.

Cada vuelta crea un caso publicado, una sesión y una convocatoria. La lista del estudiante puede contener actividades de vueltas anteriores. El acceso estudiantil y la entrega por Mailpit requieren la configuración local de práctica de esta instancia.

## Administrativo · puerto 18081

Selecciona **PRISALY Recorrido administrativo local**. Esta colección usa el mismo JAR del backend y una base temporal de QA que contiene la cuenta de la tabla. El docente que crees aquí pertenece a esa base.

1. Envía **01–04**. Verifica el rol `ADMINISTRADOR` en la identidad y busca `CREAR_CASO` en el catálogo.
2. En el entorno, introduce la clave inicial del nuevo docente en `passwordDocenteNuevo` (mínimo 12 caracteres, máximo 72 bytes UTF-8). Envía **05 · Crear docente con contraseña de prueba**. Espera **201** y guarda el `correo` de la respuesta para iniciar sesión con esa clave en esta misma instancia. Puedes usar el correo generado o editar el cuerpo para practicar con uno propio.
3. En el **06**, envía un POST con `idsPermisos`, una lista de identificadores del catálogo del paso 04. El ejemplo asigna `CREAR_CASO` y `GESTIONAR_SESION`. Espera **200**. Si un identificador falla, se revierte toda la solicitud. Envía el **07** para verificar los permisos del docente.
4. Envía **08** para cerrar sesión. Espera **204**.

Si necesitas iniciar de nuevo la instancia administrativa, arranca Docker Desktop y ejecuta desde la raíz del backend, con Java 21 o superior y el JAR compilado desde las fuentes actuales:

```powershell
.\postman\pruebas-flujo\iniciar-admin-qa.ps1
```

Para reutilizar la compilación local aislada de esta práctica, añade `-ArchivoJar target/practica-build/app/target/app-0.0.1-SNAPSHOT.jar`. El parámetro `-Java` acepta la ruta de un ejecutable Java. El script muestra el PID de esta instancia. Para finalizar la práctica administrativa, detén ese proceso Java y después el contenedor `prisaly-postman-admin-qa`. Detener ese contenedor descarta los datos de la práctica administrativa.

## Si una petición se queda sin respuesta

Comprueba la salud del rol en [8080](http://localhost:8080/api/health) o [18081](http://127.0.0.1:18081/api/health). Si responde y Postman deja **Response** vacío, abre **Console** y busca el nombre de la variable faltante. Revisa el entorno elegido y el paso que debía producirla. Los tokens y los identificadores generados se guardan en la colección.

Para regenerar los archivos desde la raíz del backend ejecuta `node postman/pruebas-flujo/build_flujo_completo.mjs`. Para esta práctica importa únicamente los tres pares de la tabla.
