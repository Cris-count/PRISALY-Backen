# Línea base de la campaña

| Elemento | Identificación |
|---|---|
| Backend local | PRISALY-Backen, rama inicial pruebas/postman, SHA 80331abcf5d7d856c00026cbb91c92004aece2f4 |
| Frontend local | PRISALY-Front, integracion/alineacion-final, SHA cab109465d0565643a3cc6223c1b3762536dbf6e |
| Intervención | feature/qa-postman-cierre-integral creada sobre el backend inicial |
| Instancia habitual | Java 25.0.4.1, PID 39796 al levantar la línea base, perfil Spring default, puerto 8080 |
| Binario instalado | target/alta-gmail-build/app/target/app-0.0.1-SNAPSHOT.jar, SHA-256 32AAFCFC7EC87DFDD236EDC9FCE281734A1D9F8DB88F0759743AB6CAC133C413 |
| Fuentes de empaquetado | 584 archivos de producción idénticos byte a byte en los ocho módulos y el directorio de construcción. El SHA-256 identifica el ejecutable; el vínculo con Git se apoya en la comparación de fuentes. |
| Base habitual | PostgreSQL 16.15, contenedor prisaly-postgres, puerto 5433; Flyway 001–009, 013–016 aplicadas correctamente |
| Integración remota consultada | develop en 1bf9621970ff38b24dcd009200be6621362d50e1, quince commits posterior a la base local. Incluye la búsqueda de estudiantes del personal y campos aditivos en la convocatoria. Los resultados acreditan el binario local identificado. |

Al comenzar había cuatro archivos de práctica Postman modificados y un log comprimido sin seguimiento. Se conservaron las modificaciones del recorrido. Los registros locales de auditoría quedaron fuera del paquete. La rama del frontend y las configuraciones de producción quedaron intactas.
