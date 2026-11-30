# Diálogos dinámicos — contrato Backend para Mariana y Nicolás (FA-01)

Incremento DC-MVP-09-DIA-INT-04-R1 (Plan Maestro 3.3, incremento 3.1). Orden DC-FA-01-02-R1. Referencia de código: `develop` `bb37ca8` (rama `feature/esquema-integral-m3-m5`).

## 0. Estado de disponibilidad (léelo primero)

| Pieza | En el código | dc105 / Staging | QA aislado con el contrato combinado (30-nov) |
|---|---|---|---|
| Autoría docente M3 (guardar, consultar, publicar) y catálogo `catalogo-visual-1` | Sí | **Apagada** | **Probada por HTTP** |
| Fases del intento y P1–P4 | Sí | **Apagadas** | **Probadas por HTTP** (R2 incluida) |
| Esquema V025/V026 y contrato `bd0052-v013-integral-dc92-sim` | Rama `feature/esquema-integral-m3-m5` | **No aplicado** (siguen en V023, contrato `integral-dc92`) | Aplicado desde V023 (copia física de dc105) y sobre una base nueva |

Hoy las rutas responden 404 en dc105 y en Staging. Para encenderlas hace falta fusionar la rama y que Dirección Central autorice aplicar V025/V026 en ese entorno (sección 3). Se puede programar contra este contrato; las respuestas del QA aislado son reales (sección 5). No uses datos ficticios en lugar del Backend.

Todas las rutas llevan el prefijo de contexto `/api` (por ejemplo, `http://localhost:18175/api/v1/...` detrás del nginx del QA). Errores en todas ellas: `{"code": "...", "message": "..."}`; los 422 de guion añaden `errores[]`. Respuestas 200 con `Cache-Control: no-store`.

## 1. Docente (M3) — Mariana

Contrato detallado, catálogo y reglas del constructor de casos: [`docs/case-builder/CONTRATO-NARRATIVA-CB02.md`](../../case-builder/CONTRATO-NARRATIVA-CB02.md). Aquí solo se resume.

| Operación | Ruta efectiva | Cuerpo | Respuesta |
|---|---|---|---|
| Consultar | `GET /api/v1/casos/{idCaso}/narrativa` | — | `NarrativaDocenteDto {idCaso, borrador: GuionDto\|null, publicado: GuionDto\|null}` |
| Guardar borrador | `PUT /api/v1/casos/{idCaso}/narrativa` | Documento `prisaly-guion-1` completo (reemplaza el borrador) | `GuionDto` |
| Publicar | `POST /api/v1/casos/{idCaso}/narrativa/publicar` | — | `GuionDto` (estado `Publicado`) |

- `GuionDto = {idGuion: uuid, version: int, estado: "Borrador"|"Publicado"|"Archivado", hashDefinicion: 64 hex, fechaActualizacion: instante, fechaPublicacion: instante|null, definicion: objeto JSON}`.
- **Autenticación:** Bearer de personal (M1). Guardar exige poder modificar el caso y publicar exige poder publicarlo (permisos `MODIFICAR_CASO` / `PUBLICAR_CASO` vía `CaseAuthorizationPort`). Además, **solo el docente propietario del caso**: si no, `403 FORBIDDEN`.
- **Orden obligatorio** (reglas ya implementadas en `GuionNarrativoService`):
  1. El caso debe existir y no estar programado. Si ya tiene una sesión, guardar o publicar responde `409 CONTENIDO_BLOQUEADO`. **Hay que escribir y publicar el guion antes de programar la sesión.**
  2. Publicar exige el caso en estado `PUBLICADO` y activo; si no, `409 CASO_NO_PUBLICABLE`. Sin borrador: `409 SIN_BORRADOR`. Caso archivado: `409 CASE_NOT_EDITABLE`.
- Otros errores: `401 UNAUTHENTICATED`; `400 INVALID_CASE_REQUEST`; `404 CASE_NOT_FOUND`; `422 GUION_INVALIDO` con `errores[{ruta, motivo}]` (p. ej. `RECURSO_VISUAL_NO_CATALOGADO`, `PERSONAJE_INEXISTENTE`, `JSON_INVALIDO`, `DOCUMENTO_DEMASIADO_GRANDE` > 256 KiB); `409 CONTENT_CONFLICT`; `503 CASE_AUTHORIZATION_UNAVAILABLE`.
- **Catálogo:** `catalogo-visual-1`, SHA-256 `bfa39caac8aaf2afb9c1177ac8024de14cac6a47a320f49e8b4813579ec7ccfe` (`m3/src/main/resources/prisaly/catalogo-visual/catalogo-visual-1.json`). `espacios[].recursoVisual` usa `edificio:*` y `personajes[].recursoVisual` usa `npc:*`.

## 2. Estudiante (M5) — Nicolás y Mariana

Contrato detallado: [`m5/docs/FASES-INTENTO-ESTUDIANTE.md`](../../../m5/docs/FASES-INTENTO-ESTUDIANTE.md).

Autenticación por cookie de sesión estudiantil (DD-02 B, `credentials: "include"`). Un Bearer de personal no sirve. La titularidad la comprueba el Backend (`AccesoProtegidoParticipacion`): intento ajeno `403 FORBIDDEN`, inexistente `404 INTENTO_NO_ENCONTRADO`. El cliente nunca envía identificadores de estudiante.

| Operación | Ruta efectiva | Uso |
|---|---|---|
| P2 Fase | `GET /api/v1/estudiantes/intentos/{idIntento}/fase` | **Primera llamada tras iniciar o recargar.** `fase`: `SIN_FASES` \| `EXPLORACION` \| `CUESTIONARIO` |
| P1 Narrativa | `GET /api/v1/estudiantes/intentos/{idIntento}/narrativa` | Guion del intento, solo en `EXPLORACION` |
| P3 Finalizar investigación | `POST /api/v1/estudiantes/intentos/{idIntento}/cuestionario` (sin cuerpo; `Origin` autorizado) | Transición oficial R2 a `CUESTIONARIO`; idempotente |
| P4 Completitud | `GET /api/v1/estudiantes/intentos/{idIntento}/completitud` | Informativa, solo en `CUESTIONARIO` |

### Vinculación intento ↔ publicación (ya implementada)

Al iniciar el intento (`POST /api/v1/estudiantes/sesiones/{idSesion}/intentos`), si el caso tiene un guion publicado, M5 crea la fase `EXPLORACION` y **fija el `idGuion` publicado vigente en ese instante** (`FasesIntento` → `FaseIntento.idGuion`). P1 siempre devuelve esa versión (`guiones.version(idGuion)`), aunque después el docente publique otra o la archive. No es «el último publicado del caso». Si el caso no tiene guion publicado, el intento es `SIN_FASES` y se comporta como siempre.

### P1 — DTO

`{idIntento: uuid, idGuion: uuid, version: int, hashDefinicion: string(64 hex), definicion: objeto prisaly-guion-1}`. Ejemplo **conceptual** (no es una respuesta capturada; la real se publicará en FA-04):

```json
{
  "idIntento": "8c6f…", "idGuion": "1b2e…", "version": 1,
  "hashDefinicion": "e3b0c442…",
  "definicion": {
    "formato": "prisaly-guion-1",
    "inicio": "hospital",
    "espacios": [{ "idEspacio": "hospital", "titulo": "Hospital", "recursoVisual": "edificio:hospital",
                   "informaciones": [], "accesos": [] }],
    "personajes": [{ "idPersonaje": "doctor", "nombre": "Dra. Rivas", "rol": "Médica de guardia",
                     "recursoVisual": "npc:hosp-npc-doctor", "expresionInicial": "serena" }],
    "intervenciones": [{ "idIntervencion": "saludo", "idEspacio": "hospital", "idPersonaje": "doctor",
                         "dialogos": [{ "idPersonaje": "doctor", "texto": "Buenos días…" }],
                         "consecuencias": [{ "tipo": "marca", "marca": "saludo-hecho", "valor": true }] }]
  }
}
```

Errores de P1: `409 EXPLORACION_CERRADA` (en `CUESTIONARIO` o intento finalizado) y `409 NARRATIVA_NO_DISPONIBLE` (`SIN_FASES`).

### Regla R2 y botón «Finalizar investigación» (ratificada, DA-14)

```
Caso tradicional (sin guion): iniciar → SIN_FASES → contenido/respuestas → finalizar → evaluación (sin cambios)
Caso interactivo (con guion): iniciar → EXPLORACION → [Finalizar investigación = POST /cuestionario] → CUESTIONARIO → contenido/respuestas → finalizar
```

- En `EXPLORACION`, `GET /contenido` y `PUT /respuestas/{idPregunta}` responden `409 CUESTIONARIO_NO_INICIADO`: **el portal debe llamar a P3 antes de mostrar preguntas**.
- P3 responde 200 (`yaIniciado=true` en reintentos). Si el límite ya venció: `409 LIMITE_TEMPORAL_VENCIDO`, sin reintentar. Si el intento está finalizado: `409 INTENTO_FINALIZADO`. Si es `SIN_FASES`: `409 INTENTO_SIN_FASES`.
- Antes de llamar a P3, el Frontend debe pedir confirmación: la vuelta a `EXPLORACION` no existe.
- `POST /finalizar` se admite desde cualquier fase. La evaluación y la liberación (M6) no cambian.

## 3. Activación (FA-02)

Override `ops/alineacion-final/compose.narrativa.yaml`, encima de `compose.yaml`:

- `SPRING_FLYWAY_LOCATIONS`: las cinco ubicaciones del contrato integral DC-92 más `classpath:db/sim-integral-propuesta` (V025 = V017 y V026 = V018, mismo DDL).
- `prisaly.m4.schema-contract=bd0052-v013-integral-dc92-sim`.
- `PRISALY_M3_NARRATIVA_PUBLICACION_ENABLED=true`, `PRISALY_M5_EXPLORACION_FASES_ENABLED=true`, `PRISALY_M5_EXPLORACION_FASES_HTTP_ENABLED=true`.

Sobre una base en V023, Flyway aplica 025 y 026 en orden, sin `outOfOrder`. Después, el guard M4 exige el contrato nuevo, y el contrato anterior ya no la acepta. **Paso irreversible para esa base**: solo con autorización y con copia física previa (`pg_basebackup`).

## 4. Fuera de este incremento

- Persistencia de investigación A1 (V024 DC-116, notas/pistas/edificios/zonas): separada (DA-11/DA-16). La libreta sigue en memoria en el Frontend.
- No existe persistencia de decisiones ni marcas narrativas por estudiante: las consecuencias `marca`/`personaje` se aplican en el cliente.

## 5. Respuestas reales (QA aislado `prisaly-narrativa-qa`, 30-nov, rama `feature/esquema-integral-m3-m5`)

- `GET /api/v1/casos/{idCaso}/narrativa` (docente) y los campos de P1 verificados (`idGuion`, `version`, `hashDefinicion` idénticos a la publicación fijada): [`ops/alineacion-final/evidencias/fa-json-real.json`](../../../ops/alineacion-final/evidencias/fa-json-real.json).
- Recorrido completo, 84/84 pasos: [`ops/alineacion-final/evidencias/fa-recorrido-narrativa.json`](../../../ops/alineacion-final/evidencias/fa-recorrido-narrativa.json). Se reproduce con `ops/alineacion-final/pruebas/recorrido_narrativa.py`.
- Pruebas complementarias (DC-DIA-INTEGRACION-03), 58/58: [`ops/alineacion-final/evidencias/fa-complementario.json`](../../../ops/alineacion-final/evidencias/fa-complementario.json), reproducibles con `ops/alineacion-final/pruebas/recorrido_complementario.py`.
  - Intento de otro estudiante: P1, P2, P3 y `/contenido` responden `403 FORBIDDEN` y la fase del titular no cambia.
  - Reinicio del Backend: el guion docente y el P1 fijado al intento se recuperan idénticos (`idGuion`, `hashDefinicion`); la cookie estudiantil sigue siendo válida. Los Bearer de personal se pierden (deuda conocida `TD-M1-AUTH-PROVISIONAL`, tokens en memoria): el docente debe volver a autenticarse.
  - Reinicio de PostgreSQL: mismos datos, sin pérdida; el Backend reconecta sin reiniciarse.
  - Caso programado: guardar y publicar la narrativa responden `409 CONTENIDO_BLOQUEADO` y la publicación vigente queda intacta.
