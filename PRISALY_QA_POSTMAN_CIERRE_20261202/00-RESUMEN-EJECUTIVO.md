# 00 — Resumen ejecutivo

Orden DC-QA-POSTMAN-CIERRE-01. Repo real: `PRISALY-Backen`, rama `feature/qa-postman-cierre-integral`, HEAD `97e62c5b36fea420c776a05039f2fcd21496f040`. **No** es `PRISALY-Backend`.

Estado real (sin inventar): ya existe infraestructura completa. `postman/pruebas-flujo/build_cierre.mjs` regenera este entregable (`PRISALY_QA_POSTMAN_CIERRE_20261202/`). Colecciones: `PRISALY.postman_collection.json` + `PRISALY-Deshabilitados-por-Flag.postman_collection.json` (`postman/pruebas-flujo/`), `PRISALY-Flujo-Funcional-Completo`, `PRISALY-Deshabilitados-por-Flag`, y las 5 originales (Integrante-1, M1-Administracion, M3-Casos, M3-M4-QA-F4, M4-PT-DCP-01). 

Causa raíz M5-404 (verificada en código, no solo síntoma): `IntentosM5Controlador` está `@ConditionalOnProperty(name="prisaly.m5.inicio-finalizacion.publicacion.enabled", havingValue="true")`, `application.yml` lo fija `false`; sin flag la ruta `POST /v1/estudiantes/sesiones/{idSesion}/intentos` **no se registra → 404**. Además requiere sesión de estudiante (DD-02 off) + convocatoria válida + sesión académica en curso. No es defecto del JAR contra `32922bb`. No se activa el flag.

Lo verificado aquí: estructura Git, código, flags, contratos, colecciones. **No ejecutado**: campaña Postman Desktop/Newman contra backend + BD sembrada aislada, ni regresión Maven, en este entorno. Ver `13-REGRESION-BACKEND.md`, `14-HALLAZGOS-Y-BLOQUEOS.md`. No se inventan resultados.

Archivos modificados en esta sesión: solo este entregable regenerado + `00/13/16`. Sin commits/push/merge. Sin exponer secretos.
