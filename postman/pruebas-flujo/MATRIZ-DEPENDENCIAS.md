# Matriz breve de dependencias de variables

**Ámbito definitivo para datos compartidos:** `pm.environment`. Toda lectura es `pm.environment.get("nombre")`, toda escritura `pm.environment.set("nombre", valor)`, limpieza `pm.environment.unset("nombre")`. No hay sincronización `collection`/`global`, no hay variables globales, no hay `pm.variables.set/get/unset`, no hay valores `undefined`, `null`, `"undefined"`, `"null"`, `"NaN"`, NaN ni cadena vacía donde se exige un recurso. `pm.variables.replaceIn` se usa solo para sustituir `{{...}}`. `pm.execution.skipRequest()` no acredita nada; las dependencias inválidas fallan antes y quedan identificadas.

**Collection-only no interfiere:** la colección no define claves dinámicas repetidas en este paquete. `perfilEsperado` en la salida `PRISALY_QA...` es collection-only (`A/B`) y no se lee de ambiente. Los originales `postman/PRISALY-*`, `postman/collections`, `postman/build_*`, `bruno/exports`, `postman/pruebas-flujo/PRISALY-Postman-M5-M6.zip` no deben sombrear V2; `build_flujo_completo.mjs` normaliza lo clonado. No se usan secretos en collection/local storage. `Copy` debe eliminarse.

**Canonización:** `sesionId` canónica para M4/M5/M6; `idSesion` alias compatible; `idConvocatoria` canónica; `convocatoriaId` alias histórico; `idEstudiante` canónica; `idEstudianteCreado` alias + `estudianteId` histórico; `idOpcionSeleccionada` canónica; `idOpcion` alias real; `etag` lowercase; `idCalificacion`, `idRetroalimentacion` no se confunden. `idIntento` nunca se usa como `idParticipacion`. No hay `PARTICIPACION_HTTP`.

| Variable | Ámbito | Solicitud productora | Campo real de respuesta | Consumidores | Actualización | Limpieza / error |
|---|---|---|---|---|---|---|
| `baseUrl` | env | — | `http://localhost:8080/api` o `http://localhost:18081/api` según instancia | todas | manual | obligatoria; no `/api` duplicado |
| `origen` | env | — | `http://localhost:4200` o frontend real | Origin en M1/M4/M5 | manual | obligatoria; `noauth` no elimina cookies |
| `adminEmail`,`adminPassword` | env secret local | — | — | admin login | manual local | obligatoria; no exportar |
| `tokenAdmin` | env secret local | admin `POST /v1/personal/autenticar` | `accessToken` | admin | respuesta válida; no confundir `tokenDocente` | unset en admin close; no invalidar sobre `tokenDocente` |
| `tokenDocente` | env secret local | docente `POST /v1/personal/autenticar` | `accessToken` | M3/M4/M6 retro; no estudiante | token docente; no usar admin como sustituto | unset en docente close; no invalidar sobre `tokenAdmin` |
| `accessToken` | env secret local | login personal | `accessToken` | crear estudiante según perfil / `tokenAdmin`,`tokenDocente` | respuesta | clear en close; no exportar |
| `idAdmin` | env | `GET /v1/personal/me` admin | `userId` | permisos admin | success; unset antes | no stale |
| `personnelEmail`,`personnelPassword` | env secret local | crear docente + `POST /v1/personal/autenticar` docente | `correo`; contraseña **enviada por servicio**, no devuelta | docente login | `personnelEmail` success; `personnelPassword` JSON.parse local body; no mostrar | unset antes; `passwordDocenteNuevo` no vacío; no exportar |
| `passwordDocenteNuevo` | env secret local | — | — | `POST /v1/admin/docentes` | manual | no vacío; no imprimir |
| `correoNuevo`,`nombreAlta`,`correoAlta`,`altaEstudiantePor` | env | — / crear estudiante | `correo`,`nombre`,`idEstudiante`,`estado` | altas; `administrador|docente` | success; no inventar | `correoNuevo` `@prisaly.invalid` solo sintético; no datos reales |
| `idNuevo`,`idDocente` | env | `POST /v1/admin/docentes` | `idUsuario` | permisos docente | success; unset antes | obligatorio para permisos; no ruta `/usuarios//permisos` |
| `idCrearCaso` | env | `GET /v1/admin/permisos` | `CREAR_CASO.idPermiso` | asignar permisos | success; no `1` hardcode | no `undefined`; no stale |
| `idConsultarCaso` | env | `GET /v1/admin/permisos` | `CONSULTAR_CASO.idPermiso` | asignar/consultar | success; no `4` hardcode | obligatorio; no stale |
| `idModificarCaso` | env | `GET /v1/admin/permisos` + `M1A-01-02` | `MODIFICAR_CASO.idPermiso` | `PUT/PATCH caso` permiso | success; no `5` hardcode | obligatorio; no stale |
| `idPublicarCaso` | env | `GET /v1/admin/permisos` | `PUBLICAR_CASO.idPermiso` | publicar permiso | success; no `6` hardcode | obligatorio; no stale |
| `idGestionarSesion` | env | `GET /v1/admin/permisos` | `GESTIONAR_SESION.idPermiso` | M4 permiso | success; no `3` hardcode | obligatorio; no stale |
| `idsPermisosAsignados` | env | `POST /v1/admin/usuarios/{idNuevo}/permisos` | `solicitados` / `idsPermisos`, `items` | consulta permisos | JSON string real; `[]` inicial | no token secreto; no duplicados |
| `idCaso` | env | `POST /v1/casos`, convocatoria/M5-03 | `idCaso`; `caso.idCaso` | M3/M4/M5/M6 rubrica | success; no reusar caso viejo | no stale; publicado/rúbrica requerida |
| `idEscenario` | env | `POST /v1/casos/{idCaso}/escenarios` | `idEscenario` | preguntas | success | no stale |
| `idPregunta` | env | `POST .../preguntas`, M5-03 | `idPregunta`; `preguntas[].idPregunta` | PUT respuesta; rúbrica | success; no `idIntento` | obligatoria; no stale |
| `idOpcionCorrecta`,`idOpcionIncorrecta` | env | `POST .../opciones`; M3 | `idOpcion`; request `idOpcion` | ejemplo M5; negativas | success | no ficticios; `idOpcionCorrecta` no se sobrescribe |
| `idOpcionSeleccionada`,`idOpcion` | env | M5-03, `PUT respuesta` | `opciones[].idOpcion`; `idOpcionSeleccionada` | PUT body; actualización | success; alias | obligatoria; sin Bearer personal; no inventar |
| `idRubrica` | env | `GET /v1/casos/{idCaso}/rubrica` M6-01 | `idRubrica` top-level; `datos.idRubrica` solo si adaptador Angular | `POST evaluacion` | success; no `idCaso`; no `idIntento`; `ETag` separado | obligatoria; `completa=true`; unset antes |
| `etag` | env | `GET rubrica`, operaciones M3 | `ETag` header | `If-Match`; no usar como revisión M5 | success | no confundir `revisionEsperada` |
| `sesionId`,`idSesion` | env | `POST /m4/sesiones`, M4/convocatoria, M5-03 | `id`,`idSesion` | convocatorias M4; `POST intentos`; `GET participaciones` | success; alias `idSesion`; canónica `sesionId` | obligatoria; sesión **EnCurso**; no finalizar antes M5/M6 |
| `idConvocatoria`,`convocatoriaId` | env | `POST /m4/sesiones/{sesionId}/convocatorias`, convocatorias/M6-04 | `idConvocatoria` | matching/filtros | success; alias histórico | no `idIntento`; no stale |
| `idEstudiante`,`idEstudianteCreado`,`estudianteId` | env | `POST /v1/personal/estudiantes`, convocatoria | `idEstudiante`; `idUsuario` no sustituye | `estudianteId`; correo para M7 | success; canónica `idEstudiante`; `estudianteId` histórico | no `idUsuario`; no `idNuevo`; no token estudiante |
| `correoEstudiante` | env | `POST /v1/personal/estudiantes`, convocatoria | `correo` | `POST /v1/acceso-estudiante/solicitar` | success; no exportar persona real | buzón autorizado; no `@prisaly.invalid` consumo |
| `challengeId` | env | `POST /v1/acceso-estudiante/solicitar` | `challengeId` | `POST validar` | success; no `code`; no imprimir | no stale; unset antes/tras validar; no fabricar |
| `codigo` | env secret local | correo autorizado humano | 8 dígitos recibidos | `POST validar` | manual; no exportar | no fabricar; no insertar BD; clear tras validar |
| `idIntento` | env | `POST /v1/estudiantes/sesiones/{sesionId}/intentos` | `intento.idIntento`; `idIntento` M6-04 | M5/M6 | success; `idIntentoAnterior` separado | no `idParticipacion`; no UUID inventado; no stale; bloquear siguiente |
| `idParticipacion` | env | `GET /v1/docente/sesiones/{sesionId}/participaciones` | `items[].idParticipacion` | retroalimentación docente | success; no `idIntento`; `idConvocatoria` separado | obligatoria; no `idIntentoConsiderado`; no stale |
| `idIntentoConsiderado` | env | participaciones | `idIntentoConsiderado` | matching intento | success | no inventar; no sustituir `idIntento` |
| `revisionEsperada` | env | `PUT respuesta` | `revision`; `revisionEsperada=0` **solo respuesta nueva** | siguiente `PUT`; M5-09 | success; no permanente `0`; `revisionAnterior` | obligatoria; `undefined/null/NaN` bloquean |
| `revisionAnterior` | env | pre M5-08/M5-09 | `revisionEsperada` | `M5-09`, restauración; `pm.expect.above` | set pre; restaurar `finally` | no `revisionEsperada` permanente incorrecta |
| `idCalificacion` | env | `POST evaluacion`, `POST liberacion`, M6-04 | `idCalificacion` | repetir liberación; verificación | success; no `idIntento` | obligatoria donde requerida; no stale |
| `idRetroalimentacion` | env | `GET/POST/PUT retroalimentacion` | `idRetroalimentacion` | tracking | success; no `idParticipacion`; `idDocente` separado | no inventar; no stale |
| `idIntentoAnterior`,`revisionAnterior`,`idRetroalimentacion`,`idCalificacion` temporales | env | — | — | reanudación/negativas | success | unset al nuevo intento; no reusar sesión revocada |

## Flujo y negativas

- M1: login → `tokenAdmin`; `idAdmin`; permisos → `id*`; crear docente → `idNuevo`; permisos; docente → `tokenDocente`; estudiante → `idEstudiante`; no `Copy`; no token cruzado.
- M2: sin solicitudes/funciones nuevas.
- M3: `idCaso` → `idEscenario` → `idPregunta` → `idOpcion*` → `idRubrica`; `ETag` tras cada mutación; no reusar caso; no `idPregunta` como `idOpcion`.
- M4: `sesionId`/`idSesion`; estudiante/docente; `idConvocatoria`; **sesión EnCurso**; no cerrar antes M5/M6.
- M5: `sesionId` → `idIntento` → `idPregunta`+`idOpcionSeleccionada` → `revisionEsperada`; `M5-04/05/06` condicionadas; no `idIntento` como `idParticipacion`.
- M6: `idIntento` finalizado → `idRubrica` → evaluación `idCalificacion` → `idParticipacion` → retro; docente Bearer no cookie; estudiante cookie no Bearer; no inventar ponderación.
- M7: `correoEstudiante` → `challengeId` → `codigo` humano → cookie; no `challengeId` reusar; no Gmail/Mailpit/DC-115 cambios.
- Negativas aisladas: no `tokenAdmin`/`tokenDocente` invalid sobre `accessToken`; `token-invalido-no-emitido` no sobreescribe; `noauth` no `disableCookies` except DH-04..06; `revisionEsperada` obsoleta restaurada; `CALIFICACION_NO_DISPONIBLE` no ruta inexistente; 401 no flag; 404/405 no automáticamente aprobada; omitted no aprobada.
- **Reinicio sin destructividad:** `node postman/pruebas-flujo/build_flujo_completo.mjs`, luego importar V2 con ambiente V2; `reset-dynamic-variables.js` como Pre-request/copiar manual en Postman **no borra BD**. No usar `pm.collectionVariables`, `pm.globals`, secretos o IDs fijos. Reanudación autorizada conserva `idIntento` solo si Backend lo confirma.
