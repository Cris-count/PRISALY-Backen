# Hallazgos e incidencias

| Evidencia | Hallazgo o límite |
|---|---|
| Arranque inicial A/B | El trabajador de códigos exigía lote y el de convocatoria exigía lote, lease e intervalo. La configuración local se completó a partir de los ensamblajes M7 y se repitió el arranque. |
| Primera extracción del reporte | Postman CLI 1.86 exporta requestExecuted y tests. El primer conversor esperaba item/assertions y no produjo evidencia exportable. Esas ejecuciones quedan fuera de los totales. |
| A-01 | Reabrir una sesión ya finalizada produjo 409. La aserción usaba M4-ESTADO-INVALIDO; M4ExceptionHandler traduce la excepción de la máquina de estados a M4-OPERACION-NO-PERMITIDA. |
| A-02 | La API respondió a salud, pero falló el login con 500 después de detenerse Docker. Al volver, Docker reasignó los puertos internos y los procesos Java seguían apuntando a la base anterior. Se reiniciaron únicamente los procesos QA con los puertos publicados actuales. |
| A-03 | El intento de leer una calificación ajena devolvió 403. LiberacionCalificacionM6 comprueba titularidad antes de buscar la liberación. El traductor de M5 devuelve FORBIDDEN. |
| A-04 y A-05 | Corridas intermedias aprobadas. Se amplió posteriormente el inventario de solicitudes. |
| A-06 | Una duración negativa se rechaza mediante @Positive en CrearSesionRequest. La traducción de validación del DTO devuelve M4-VALIDACION; M4-DURACION-INVALIDA corresponde a otra capa. |
| A-07 y B-02 | Corridas funcional y de flags de referencia. Las solicitudes omitidas por selección de rol aparecen separadas de las aprobadas. |
| Consentimiento e interfaces | El alta no prueba consentimiento informado. La identidad creada se utiliza para el código y la convocatoria. La campaña ejercita el contrato narrativo de Angular y del simulador mediante HTTP. No se ejecutó una sesión gráfica de Angular o Unreal. |
| Alcance de investigación | Se ejercitaron el guion publicado, la fase y la transición de cuestionario. La migración candidata DC-116/V024 para persistencia adicional de investigación queda fuera del contrato de esquema elegido para estos perfiles. |
| Línea de integración | El develop remoto ya contiene cambios aditivos posteriores en M1 y M4. El PR debe verificarse en CI sobre su base de integración. La revisión local corresponde al SHA y al ejecutable de 02-LINEA-BASE-GIT.md. |
