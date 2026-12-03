# Campaña técnica local · 2 de diciembre de 2026

## Base y conservación

Se recuperó el chat `6b10e4b2-3d9c-83e9-9f04-caab34a63790` y se consultó la auditoría existente en `C:\Users\Heiner\Desktop\PRISALY-AUDITORIA-BACKEND-20261202`, especialmente sus informes 02 y 12. No se repitió la auditoría general.

Los originales están en `C:\Users\Heiner\Desktop\PRISALY-REVISION-DEVELOP\PRISALY-Backen` y `PRISALY-Front`. No se encontraron AGENTS.md en esos repositorios ni en sus directorios ascendientes comprobados. Se leyó también CLAUDE.md para contrastar comandos y límites de capas.

Backend original: `feature/f2-docente-estudiantes`, HEAD `a73da1131fded9eb63a121c913df8cb30079df1b`; solo archivos sin seguimiento (logs comprimidos y recursos Postman). Frontend original: `feature/ux-living-experience`, HEAD `b7c3c5447701fa885a6520ede6b97cf83cf06311`, con cambios de rutas, acceso, dashboard y estilos, incluidos renombres y borrados preparados. No se copiaron secretos ni archivos sin seguimiento a los candidatos.

La primera consulta remota falló por conectividad restringida; la consulta posterior comprobó `develop=1bf9621970ff38b24dcd009200be6621362d50e1`. Se descargó esa referencia solo en la copia aislada. Contiene el HEAD original y los contratos C1/C2/C3 mediante PR #111, además de los cambios docentes de PR #112. No se hizo merge local.

La solicitud de worktree administrado no devolvió resultado; `git worktree list` no mostró uno nuevo. Se prepararon clones locales independientes en `PRISALY-ENTREGA/campana-cierre-backend` y `campana-cierre-frontend`. Rama Backend candidata: `cierre/base-remota-verificada`. Frontend de comprobación: `cierre/verificacion-local`, desde `b7c3c54`; no incluye ni certifica la renovación visual sin confirmar del original.

Un incremento local preliminar duplicaba contratos que aparecieron al consultar el remoto actualizado. Se conservó fuera del candidato en `cierre-incremento-precontraste`, sin mezclarlo con la implementación remota. Sus pruebas y fallos no certifican el candidato final.

## M2: contraste y propuesta concreta

El descriptor original disponible (`m2/src/main/java/com/prisaly/m2/package-info.java`) declara gestión académica provisional sin alcance ni lógica. La auditoría 02 acredita el mismo esqueleto; esto no prueba la responsabilidad académica original completa ni su aceptación docente.

El modelo actual guarda `Sesion.nombreEspacioAcademico` como texto obligatorio de hasta 150 caracteres. M4 ya valida y gestiona ese dato con la programación. No existe una entidad o catálogo de espacios que M2 pueda gestionar sin crear persistencia o inventar reglas. No se convierte un conjunto de textos históricos de sesiones en un catálogo oficial por inferencia.

Responsabilidades conservadas: M1 usuarios, identidad y permisos; M3 contenido; M4 programación, espacio textual y convocatorias; M5 intentos. No se traslada código para llenar M2 ni se consulta un repositorio interno ajeno.

Propuesta para decisión: catálogo `EspacioAcademico(id, nombre, estado)` gestionado por M2, con consulta pública modular para selección en M4 y operación de gestión restringida a un permiso por ratificar. Antes de implementarlo deben decidirse unicidad del nombre, alcance institucional, responsables autorizados, baja lógica y efecto sobre sesiones existentes. Debe aprobarse también cómo vincular la sesión al catálogo conservando su nombre histórico; esa vinculación requiere una migración nueva, que no se creó ni aplicó. El usuario acepta la propuesta de trabajo M2; la aceptación académica del cambio sigue pendiente y no se presenta M2 como terminado.

El contrato modular propuesto ofrecería listar espacios activos para selección en M4; las operaciones de alta, renombre e inactivación quedan sujetas a aprobación de responsables y permisos. Hoy solo está respaldada la gestión del texto de espacio mediante las operaciones de sesión de M4. Riesgos de la futura vinculación: duplicados de nombres históricos, cambio de significado de sesiones pasadas, pérdida de acceso tras inactivación y dependencia circular entre módulos. Deben resolverse antes de diseñar persistencia o publicar rutas M2.

## Contratos existentes reutilizados

| Contrato | Implementación disponible en la nueva base | Límites |
| --- | --- | --- |
| C3 | GET `/api/v1/estudiantes/me`, `PerfilEstudianteService`, controlador y DTO M1 | Solo nombre y correo de sesión DD-02; no se cambia autenticación, cookie ni TTL |
| C2a | GET `/api/v1/estudiantes/intentos`, proxy M5, consulta pública de convocatorias M4 y lectura JDBC de tablas M5 | Todos los intentos propios, número y tiempos persistidos; sin crear, consumir repetición, calcular elegibilidad ni revelar notas |
| C1 | GET `/api/v1/estudiantes/intentos/{id}/expediente`, proyección `TituloCasoEstudiantilPort` M3 | Solo título e idIntento; no se amplía la exposición a historia, instrucciones, preguntas, rúbricas ni descubrimientos |

La auditoría 12 contiene una propuesta de ratificación de estos contratos. Su incorporación remota acredita implementación, no aceptación académica. Se preservó C1 tal como llegó; no se amplió su política. `/contenido` conserva D-SIM-2 y `/narrativa` conserva sus guardas.

## Incremento de pruebas local

| Cambio | Requisito o contrato | Evidencia esperada |
| --- | --- | --- |
| `AccesoEstudianteBHttpIT.perfilEIntentoSeRecuperanEnUnaSesionNuevaYLaSesionVencidaNoLosExpone` | C3, C2a, DD-02, titularidad, lectura sin efectos | Dos accesos reales separados por logout recuperan el mismo intento; consultas repetidas no crean filas; sesión sintética vencida recibe 401 sin perfil ni intento |
| `AltaEstudiantesHttpIT.altaPersonalExigeCuentaActivaYValidaEntradaSinExigirPermisoDeBusqueda` | Alta compartida M1, separación entre registro y búsqueda | Anónimo denegado, administrador y docente activo aceptados, validación 400 e inactivo denegado sin escritura |

Las pruebas existentes cubren duplicados, permisos y alta docente, intentos ajenos, SIN_FASES, exploración vencida, finalización y guardas del contenido. Su resultado debe tomarse exclusivamente de la ejecución del candidato, nunca de CI histórica.

## Frontend

`portal-estudiante.api.ts`, `portal-estudiante.ts` y `portal-cierre-f1.spec.ts` ya consumen C1/C2a/C3 en `b7c3c54`: perfil propio, recuperación desde servidor y expediente mínimo. No se sobrescribieron los cambios visuales del compañero. La comprobación aislada valida estos contratos; no equivale a una aceptación visual ni a una sesión real con Unreal.

## Recorrido y pendientes

Con configuración autorizada y esquema existente compatible puede probarse: alta de estudiante por personal activo → acceso DD-02 → perfil propio → convocatorias → recuperación de intento → fase y expediente mínimo → continuación por las operaciones existentes. Las consultas no autorizan iniciar, repetir, evaluar o liberar. El simulador real y la combinación visual sin confirmar no se acreditan con pruebas unitarias.

El recorrido de selección desde catálogo se detiene en M2 por ausencia de catálogo y reglas aprobadas. La ampliación de textos iniciales se detiene en la decisión académica de C1. Consentimiento, A1, nuevas migraciones y QA protegido quedan fuera del incremento. No se hicieron commits, push, PR, merge ni despliegue.

Los resultados, comandos y hashes finales se entregan en el directorio de evidencias de la campaña; este documento no anticipa un resultado de pruebas.

## Reanudación · 3 de diciembre de 2026

El identificador `94b9e12468df779303c191649b7a3bba515dbc95` se comprobó con `git cat-file -t`: es un objeto **tree Git**, creado mediante un índice temporal; no es un commit. Contiene las dos pruebas añadidas y este documento antes de la reanudación. El índice normal sigue intacto. El árbol final corregido se registra separadamente en el manifiesto de evidencias.

La regresión oficial recuperada tiene 2.063 pruebas, 2 fallos, 0 errores, 0 omisiones y ninguna suite obligatoria ausente. Los dos fallos pertenecen al incremento de pruebas local: el token del personal inactivo recibe 401 del filtro antes del controlador, y D-B2.1 impide solicitar otro código del mismo correo antes de 60 segundos. Se corrigieron esos supuestos en las pruebas; no se modificaron filtros, aserciones de negocio existentes, TTL, cookies ni reglas. La nueva prueba de recuperación espera el intervalo real de D-B2.1. El wrapper registró timeout 124; el proceso hijo continuó hasta escribir BUILD FAILURE tras 53:26 minutos. Se conservan tanto ese dato como los reportes completos; no se convierte ese resultado en éxito.

La nueva ejecución focalizada M1 y C1/C2/C3 terminó con BUILD SUCCESS y las seis pruebas HTTP de alta estudiantil correctas, usando únicamente el esquema canónico en un PostgreSQL desechable. La repetición de la suite HTTP DD-02 requiere cargar esquemas candidatos existentes incluso en una base nueva: se pidió una autorización limitada ante la prohibición expresa de la reanudación. Hasta resolverlo, la nueva prueba de recuperación corregida permanece pendiente de ejecución, aunque compila; las demás pruebas previas de C2 mantienen su evidencia diferenciada.

Frontend `b7c3c54`: las 15 pruebas focalizadas están incluidas en las 55 estudiantiles; no se suman. La comprobación de URLs y el build terminaron con código 0; el build tiene advertencias de tamaño CSS y dependencias CommonJS de Pixel Streaming. Durante la pausa el original avanzó a `add7a30185cacdffe07e660a7808f6cc0e593e5b` y presenta cambios adicionales sin confirmar en temporizador y simulador. No se mezclan esos cambios en el candidato evaluado ni se les atribuyen sus resultados. La integración real Angular–Backend–Unreal de esa renovación sigue sin acreditarse.
