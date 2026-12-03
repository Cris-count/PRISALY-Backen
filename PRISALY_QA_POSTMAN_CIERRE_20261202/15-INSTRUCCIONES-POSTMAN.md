# Importar y ejecutar en Postman Desktop

1. Para practicar el recorrido completo, importa **colecciones/A.postman_collection.json** y **ambientes/A.postman_environment.json**. Selecciona **PRISALY QA funcional habilitado**. Administrador, docente y estudiantes comparten ese entorno.
2. En los valores locales, completa `adminPassword` con la clave de la fixture desechable documentada como `PUBLIC_PASSWORD` en `qa/m1-postman/run.mjs`. El administrador del entorno A/B es `admin.qa@prisaly.invalid`. Elige una contraseña nueva de al menos 12 caracteres en `passwordDocenteNuevo`.
3. Escribe un correo sintético nuevo terminado en `@prisaly.test` en `correoAlta` y selecciona `docente` o `administrador` en `altaEstudiantePor`. El segundo alta usa otro correo. Mantén el gestor de cookies activado.
4. Desde **Run collection**, ejecuta A en orden, una iteración. Para practicar manualmente pulsa **Send** en el mismo orden. La petición de validación toma el código del buzón de prueba por destinatario. Para comprobarlo a mano abre Mailpit, copia los ocho dígitos y pega el valor en `codigo`; puedes desactivar la lectura automática quitando temporalmente `puertoBuzon` solo durante esa petición y restaurándolo para la comprobación de entrega.
5. Para pruebas de flags, importa **colecciones/B.postman_collection.json** y **ambientes/B.postman_environment.json**. Selecciona **PRISALY QA funcionalidades deshabilitadas**, configura su contraseña administrativa y usa otro correo de prueba nuevo. Ejecuta B completa.
6. Consulta **Test Results** en cada petición y el resumen del Runner. Una de las dos altas seleccionables de A se omite por diseño. Al repetir una corrida usa un correo principal nuevo.

Para reproducir los reportes desde la raíz del backend con los ambientes arrancados:

```powershell
python PRISALY_QA_POSTMAN_CIERRE_20261202/evidencias-tecnicas/ejecutar.py A administrador
python PRISALY_QA_POSTMAN_CIERRE_20261202/evidencias-tecnicas/ejecutar.py B
python PRISALY_QA_POSTMAN_CIERRE_20261202/evidencias-tecnicas/matrices.py
```

El ejecutor genera el correo y la credencial docente de cada corrida, devuelve el estado de Postman CLI y escribe un JSON sanitizado con un nombre nuevo.
