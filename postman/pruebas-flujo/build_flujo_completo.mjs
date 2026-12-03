import {incorporarFlujos} from "./flujos-diciembre.mjs";
// Regenera el recorrido académico y la colección independiente de flags desde sus fuentes.
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const HERE = dirname(fileURLToPath(import.meta.url));
const salida = join(HERE, "importar");
mkdirSync(salida, { recursive: true });
const OUT_DESHAB = join(HERE, "PRISALY-Deshabilitados-por-Flag.postman_collection.json");

const read = (f) => JSON.parse(readFileSync(join(HERE, "..", f), "utf8"));
const clone = (x) => structuredClone(x);

// Estrategia única para datos compartidos: ambiente. No se sincronizan collection/global/local.
function normalizarVariables(x) {
  if (typeof x === "string") {
    return x
      .replaceAll("pm.collectionVariables.", "pm.environment.")
      .replaceAll("pm.variables.set(", "pm.environment.set(")
      .replaceAll("pm.variables.unset(", "pm.environment.unset(")
      .replaceAll("pm.variables.get(", "pm.environment.get(");
  }
  if (Array.isArray(x)) return x.map(normalizarVariables);
  if (x && typeof x === "object") return Object.fromEntries(Object.entries(x).map(([k,v]) => [k, normalizarVariables(v)]));
  return x;
}

const integrante = read("PRISALY-Integrante-1.postman_collection.json");
const m3 = read("PRISALY-M3-Casos.postman_collection.json");
const m4 = read("PRISALY-M4-PT-DCP-01.postman_collection.json");

// ---------- pasos deshabilitados por flag (verificados en docs/mapa/MAPA-BACKEN.md) ----------
// IDs de funcionalidades deshabilitadas: se deben preparar recursos reales; no usar UUID ficticios.

function deshabilitado(id, nombre, method, path, status, detalle, body) {
  const request = { method, header: [], auth: { type: "noauth" }, url: `{{baseUrl}}${path}`, description: detalle };
  if (body != null) {
    request.body = { mode: "raw", raw: body, options: { raw: { language: "json" } } };
    request.header.push({ key: "Content-Type", value: "application/json", type: "text" });
  }
  return {
    name: `${id} | ${nombre}`,
    // Los DH que prueban flag no desactivan Cookie Jar; DH-04..DH-06 sí prueban falta de sesión.
    // 401 acredita autenticación; una 404 solo es concluyente con datos válidos y flag OFF.
    protocolProfileBehavior: { disableCookies: status === 401 && path.startsWith("/v1/estudiantes/") || !path.startsWith("/v1/estudiantes/") },
    request,
    event: [{
      listen: "test",
      script: { type: "text/javascript", exec: [
        `pm.test("HTTP ${status}", function () { pm.response.to.have.status(${status}); });`,
      ] },
    }],
  };
}

const deshabilitados = [
  {
    name: "01-m3-listado",
    item: [
      deshabilitado("DH-01", "Listado de casos deshabilitado (GET /v1/casos)", "GET", "/v1/casos", 405,
        "GET /v1/casos no se publica: CasoListadoController condicionado a prisaly.m3.listado.enabled=false; solo queda POST /v1/casos."),
    ],
  },
  {
    name: "02-m5-participacion",
    item: [
      deshabilitado("DH-02", "Inicio de intento deshabilitado", "POST", `/v1/estudiantes/sesiones/{{sesionId}}/intentos`, 404,
        "prisaly.m5.inicio-finalizacion.publicacion.enabled=false (IntentosM5Controlador condicionado)."),
      deshabilitado("DH-03", "Finalizar intento deshabilitado", "POST", `/v1/estudiantes/intentos/{{idIntento}}/finalizar`, 404,
        "Mismo flag de publicación de M5; sin publicar → 404."),
      deshabilitado("DH-04", "Consultar intento sin sesión de estudiante", "GET", `/v1/estudiantes/intentos/{{idIntento}}`, 401,
        "GET /v1/estudiantes/intentos/{id} está registrado (DC-DD02-01) pero exige sesión de estudiante; sin token → 401."),
      deshabilitado("DH-05", "Guardar respuesta sin sesión de estudiante", "PUT", `/v1/estudiantes/intentos/{{idIntento}}/respuestas/{{idPregunta}}`, 401,
        "PUT de respuesta registrado pero exige sesión de estudiante.", `{\n  "idOpcionSeleccionada": "{{idOpcionSeleccionada}}",\n  "revisionEsperada": 0\n}`),
      deshabilitado("DH-06", "Contenido del intento sin sesión de estudiante", "GET", `/v1/estudiantes/intentos/{{idIntento}}/contenido`, 401,
        "ContenidoIntentoEstudianteControlador registrado; exige sesión de estudiante."),
      deshabilitado("DH-07", "Fases del intento deshabilitadas (fases.http)", "GET", `/v1/estudiantes/intentos/{{idIntento}}/fase`, 404,
        "prisaly.m5.exploracion.fases.http.enabled=false → FasesIntentoEstudianteControlador no registrado."),
    ],
  },
  {
    name: "03-m6-evaluacion",
    item: [
      deshabilitado("DH-08", "Evaluar intento deshabilitado (evaluacion)", "POST", `/v1/evaluacion/intentos/{{idIntento}}`, 404,
        "prisaly.m6.evaluacion.enabled=false. Requiere docente Bearer, intento finalizado, idRubrica real y esquema.", `{\n  "idRubrica": "{{idRubrica}}"\n}`),
      deshabilitado("DH-09", "Consultar calificación docente deshabilitada", "GET", `/v1/evaluacion/intentos/{{idIntento}}`, 404,
        "prisaly.m6.evaluacion.enabled=false."),
      deshabilitado("DH-10", "Liberar calificación deshabilitada (liberacion)", "POST", `/v1/evaluacion/intentos/{{idIntento}}/liberacion`, 404,
        "M6LiberacionConfig (prisaly.m6.liberacion.enabled=false)."),
      deshabilitado("DH-11", "Calificación del estudiante deshabilitada", "GET", `/v1/estudiantes/intentos/{{idIntento}}/calificacion`, 404,
        "M6LiberacionConfig (prisaly.m6.liberacion.enabled=false)."),
      deshabilitado("DH-12", "Retroalimentación docente deshabilitada", "POST", `/v1/docente/participaciones/{{idParticipacion}}/retroalimentacion`, 404,
        "prisaly.m6.retroalimentacion.enabled=false (DD-12).", `{\n  "contenido": "Retroalimentación de prueba"\n}`),
    ],
  },
  {
    name: "04-m7-notificaciones",
    item: [
      deshabilitado("DH-13", "Reporte de participación deshabilitado (reportes)", "GET", `/v1/docente/sesiones/{{sesionId}}/reporte-participacion`, 404,
        "prisaly.m7.reportes.participacion.enabled=false (ReporteParticipacionController condicionado)."),
    ],
  },
];

function hojas(items) {
  return items.flatMap(i => i.item ? hojas(i.item) : [i]);
}

function paso(coleccion, id) {
  const original = hojas(coleccion.item).find(i => i.name.startsWith(id + " |"));
  if (!original) throw new Error("Falta el paso " + id);
  const copia = clone(original);
  copia.name = original.name.split(" | ").at(-1);
  return copia;
}

function numerar(pasos) {
  for (const [indice, peticion] of hojas(pasos).entries()) {
    peticion.name = String(indice + 1).padStart(2, "0") + " · " + peticion.name;
    const prueba = peticion.event.find(e => e.listen === "test").script.exec.join("\n");
    const estado = prueba.match(/to\.have\.status\((\d+)\)/)[1];
    peticion.request.description = "Respuesta esperada HTTP " + estado + ".";
  }
  return pasos;
}

function limpiarAlSalir(peticion, claves) {
  peticion.event.find(e => e.listen === "test").script.exec.push(
    "if (pm.response.code === 204) {",
    ...claves.map(clave => '  pm.collectionVariables.unset("' + clave + '");'),
    "}"
  );
}

const casos = ["05", "07", "13", "15", "17", "19", "21", "22", "25", "26", "27", "34"]
  .map(numero => paso(m3, "M3-B-" + numero));
casos[0].event.find(e => e.listen === "prerequest").script.exec.unshift(
  'pm.collectionVariables.set("idCaso", pm.variables.replaceIn("{{$guid}}"));'
);
const login = paso(integrante, "01-01");
login.event.find(e => e.listen === "prerequest").script.exec.unshift('pm.environment.unset("tokenDocente");');
login.event.find(e => e.listen === "test").script.exec.push(
  'if (pm.response.code === 200) pm.collectionVariables.set("tokenDocente", pm.collectionVariables.get("accessToken"));'
);
const sesiones = ["01", "02", "04", "05", "06", "07", "08"].map(n => paso(m4, "PM4-" + n));
sesiones[0].request.body.raw = sesiones[0].request.body.raw.replace("{{casoId}}", "{{idCaso}}");
sesiones[0].event.unshift({ listen: "prerequest", script: { type: "text/javascript", exec: [
  'const inicio = Date.now();',
  'pm.collectionVariables.set("fechaInicio", new Date(inicio).toISOString());',
  'pm.collectionVariables.set("fechaFin", new Date(inicio + 3600000).toISOString());',
  'pm.collectionVariables.set("fechaFinActualizada", new Date(inicio + 7200000).toISOString());',
  'pm.collectionVariables.set("estudianteId", pm.environment.get("idEstudianteCreado"));'
] } });
const salidaDocente = paso(integrante, "05-01");
limpiarAlSalir(salidaDocente, ["accessToken", "tokenDocente"]);
sesiones.at(-2).name = "Iniciar la sesión académica";
sesiones.at(-1).name = "Finalizar la sesión académica";
const item = [
  { name: "01 · Iniciar sesión como docente", item: [login, paso(integrante, "02-01")] },
  { name: "02 · Crear y publicar el caso", item: casos },
  { name: "03 · Programar la sesión y convocar al estudiante", auth: clone(m4.auth), item: sesiones },
  { name: "04 · Cerrar sesión del docente", item: [salidaDocente] },
];
const schema = integrante.info.schema;
const deshab = {
  info: {
    name: "PRISALY — Deshabilitados por Flag V2 Corregido (M3/M5/M6/M7)",
    description:
      "Pasos que hoy no tienen ruta activa porque su flag está en false (candidatos no aprobados). Asertan el código real del estado apagado " +
      "(404 sin bean, 401 en rutas registradas que exigen sesión de estudiante, 405 en GET /v1/casos porque solo existe POST). " +
      "Las rutas protegidas requieren sesión. Usa la colección integrada para preparar recursos reales. En QA-DESHABILITADO conserva el mismo ambiente y Cookie Jar, pero no cambies Flags desde Postman. " +
      "Personal Bearer docente va en tokenDocente; nunca se exportan tokens. 401 acredita autenticación; 404 genérico no acredita flag. DH-04..DH-06 sí prueban falta de sesión estudiantil.",
    schema,
  },
  variable: [
    variable("baseUrl", "http://localhost:8080/api"),
    variable("origen", "http://localhost:4200"),
    variable("tokenAdmin", "", "secret"),
    variable("tokenDocente", "", "secret"),
    variable("accessToken", "", "secret"),
    variable("idAdmin", ""), variable("idDocente", ""), variable("idNuevo", ""), variable("correoNuevo", ""),
    variable("idCaso", ""), variable("idEscenario", ""), variable("idPregunta", ""),
    variable("idOpcion", ""), variable("idOpcionSeleccionada", ""), variable("idOpcionCorrecta", ""), variable("idOpcionIncorrecta", ""),
    variable("sesionId", ""), variable("idSesion", ""), variable("idConvocatoria", ""), variable("convocatoriaId", ""),
    variable("idIntento", ""), variable("idParticipacion", ""), variable("idIntentoConsiderado", ""),
    variable("idRubrica", ""), variable("idCalificacion", ""), variable("idRetroalimentacion", ""),
    variable("revisionEsperada", ""), variable("revisionAnterior", ""),
    variable("idEstudiante", ""), variable("idEstudianteCreado", ""), variable("estudianteId", ""),
  ],
  item: deshabilitados,
};

for (const peticion of hojas(deshabilitados)) {
  if (peticion.request.url.includes("/v1/estudiantes/")) {
    peticion.request.header.push({key:"Origin", value:"{{origen}}"});
  } else {
    // Personal Bearer docente; no usar tokenAdmin como sustituto de autorización M6/M4.
    peticion.request.header.push({key:"Authorization", value:"Bearer {{tokenDocente}}"});
  }
  if (peticion.event[0].script.exec[0].includes("HTTP 404")) {
    peticion.event[0].script.exec.push('pm.test("Sin error de dominio de un controlador activo", () => { pm.expect(pm.response.text()).not.to.match(/"(?:code|codigo)"\\s*:/); });');
  }
}
writeFileSync(OUT_DESHAB, JSON.stringify(normalizarVariables(deshab), null, 2) + "\n", "utf8");
function variable(key, value, type = "default") {
  return { key, value, type, enabled: true };
}

const admin = read("PRISALY-M1-Administracion.postman_collection.json");
const pasosAdmin = ["00-02", "00-05", "01-01", "01-02", "02-01", "03-01", "03-03"]
  .map(id => paso(admin, "M1A-" + id));
const identidadAdmin = pasosAdmin[1];
identidadAdmin.event.find(e => e.listen === "prerequest").script.exec.unshift('pm.environment.unset("idAdmin");');
identidadAdmin.event.find(e => e.listen === "test").script.exec.push(
  'pm.test("idAdmin recuperado", () => pm.expect(pm.environment.get("idAdmin")).to.be.a("string").and.not.empty);'
);
const alta = pasosAdmin[4];
alta.name = "Crear docente con contraseña de prueba";
alta.request.body.raw = JSON.stringify({
  nombre: "Docente de práctica", correo: "{{correoNuevo}}", password: "{{passwordDocenteNuevo}}"
}, null, 2);
alta.event.find(e => e.listen === "prerequest").script.exec.push(
  'pm.environment.unset("idDocente");',
  'if (!String(pm.environment.get("passwordDocenteNuevo") ?? "").trim()) throw new Error("Falta passwordDocenteNuevo; no se crea docente con contraseña vacía");',
  'pm.request.body.update(pm.request.body.raw.replace(/"{{(\\w+)}}"/g, (_, k) => JSON.stringify(pm.variables.get(k) ?? "")));'
);
alta.event.find(e => e.listen === "test").script.exec.push(
  'if (pm.response.code === 201 && pm.response.json().idUsuario) pm.environment.set("idDocente", pm.response.json().idUsuario);',
  'if (pm.response.code === 201 && pm.response.json().idUsuario) pm.environment.set("idNuevo", pm.response.json().idUsuario);',
  'if (pm.response.code === 201) pm.test("idNuevo recuperado para asignación de permisos", () => pm.expect(pm.environment.get("idNuevo")).to.be.a("string").and.not.empty);',
  'if (pm.response.code === 201) {',
  '  pm.environment.set("personnelEmail", pm.response.json().correo);',
  '  pm.environment.set("personnelPassword", JSON.parse(pm.variables.replaceIn(pm.request.body.raw)).password);',
  '}'
);
pasosAdmin[3].event.find(e => e.listen === "test").script.exec.push(
  'const permisoModificar=pm.response.json().items.find(p=>p.codigo==="MODIFICAR_CASO");',
  'pm.test("MODIFICAR_CASO recuperado", () => pm.expect(permisoModificar).to.be.an("object"));',
  'if (!permisoModificar) throw new Error("Falta permiso MODIFICAR_CASO");',
  'pm.environment.set("idModificarCaso", permisoModificar.idPermiso);',
  'pm.test("Permisos dinámicos sin valores vacíos", () => {',
  '  for(const k of ["idCrearCaso","idConsultarCaso","idModificarCaso","idPublicarCaso","idGestionarSesion"]) {',
  '    const v=pm.environment.get(k); pm.expect(v===null||v===undefined||String(v).trim()==="").to.be.false;',
  '    pm.expect(typeof v==="number" && Number.isInteger(v)).to.be.true;',
  '  }',
  '});'
);
const lote = pasosAdmin[5];
lote.name = "Asignar varios permisos al docente";
lote.request.method = "POST";
lote.request.url = "{{baseUrl}}/v1/admin/usuarios/{{idNuevo}}/permisos";
lote.request.header.push({ key: "Content-Type", value: "application/json" });
lote.request.body = { mode: "raw", raw: '{\n  "idsPermisos": [{{idCrearCaso}}, {{idConsultarCaso}}, {{idModificarCaso}}, {{idPublicarCaso}}, {{idGestionarSesion}}]\n}',
  options: { raw: { language: "json" } } };
lote.event = [{ listen: "test", script: { type: "text/javascript", exec: [
  'pm.test("HTTP 200", () => pm.response.to.have.status(200));',
  'const solicitados = JSON.parse(pm.variables.replaceIn(pm.request.body.raw)).idsPermisos;',
  'pm.test("Todos los permisos asignados al docente", () => {',
  '  const items = pm.response.json().items;',
  '  pm.expect(items.map(a => a.idPermiso)).to.have.members(solicitados);',
  '  items.forEach(a => { pm.expect(a.idUsuario).to.eql(pm.variables.get("idNuevo")); pm.expect(a.habilitado).to.be.true; });',
  '  pm.collectionVariables.set("idsPermisosAsignados", JSON.stringify(solicitados));',
  '});'
] } }];
const consulta = pasosAdmin[6].event.find(e => e.listen === "test");
consulta.script.exec = [
  'pm.test("HTTP 200", () => pm.response.to.have.status(200));',
  'pm.test("Los permisos solicitados están habilitados", () => {',
  '  const ids = pm.response.json().items.map(p => p.idPermiso);',
  '  pm.expect(ids).to.include.members(JSON.parse(pm.collectionVariables.get("idsPermisosAsignados")));',
  '});'
];
const prepararAdmin = pasosAdmin[0].event.find(e => e.listen === "prerequest").script.exec;
prepararAdmin.unshift('pm.environment.unset("tokenAdmin");');
prepararAdmin.unshift('pm.environment.unset("accessToken");');
prepararAdmin.unshift('for(const k of ["idAdmin","idNuevo","idDocente","idCrearCaso","idConsultarCaso","idModificarCaso","idPublicarCaso","idGestionarSesion","idsPermisosAsignados"]) pm.environment.unset(k);');
prepararAdmin.push(
  'pm.request.body.update(JSON.stringify({ correo: pm.environment.get("adminEmail"), password: pm.environment.get("adminPassword") }));'
);
const cierreAdmin = paso(integrante, "05-01");
cierreAdmin.request.header.find(h => h.key === "Authorization").value = "Bearer {{tokenAdmin}}";
cierreAdmin.event = cierreAdmin.event.filter(e => e.listen === "test");
limpiarAlSalir(cierreAdmin, ["tokenAdmin", "accessToken", "idAdmin"]);
function pasoEstudiante(name, method, ruta, estado, pruebas, cuerpo) {
  const request = { method, url: "{{baseUrl}}" + ruta, header: [{ key: "Origin", value: "{{origen}}" }] };
  if (cuerpo) {
    request.header.push({ key: "Content-Type", value: "application/json" });
    request.body = { mode: "raw", raw: JSON.stringify(cuerpo, null, 2) };
  }
  return { name, request, event: [{ listen: "test", script: { type: "text/javascript", exec: [
    'pm.test("HTTP ' + estado + '", () => pm.response.to.have.status(' + estado + '));',
    ...pruebas,
  ] } }] };
}

const acceso = "/v1/acceso-estudiante/";
const estudiante = [
  pasoEstudiante("Solicitar código por correo", "POST", acceso + "solicitar", 202, [

    'pm.test("Solicitud identificada", () => {',
    '  const id = pm.response.json().challengeId;',
    '  pm.expect(id).to.be.a("string").and.not.empty;',
    '  pm.collectionVariables.set("challengeId", id);',
    '  pm.environment.set("codigo", "");',
    '});',
  ], { correo: "{{correoEstudiante}}" }),
  pasoEstudiante("Validar el código recibido", "POST", acceso + "validar", 204, [
    'pm.test("Sesión de estudiante emitida", () => pm.expect(pm.response.headers.get("Set-Cookie")).to.match(/prisaly_estudiante=[^;]+;/));',
    'if (pm.response.code === 204) { pm.environment.set("codigo", ""); pm.environment.unset("codigo"); pm.environment.unset("challengeId"); }',
  ], { challengeId: "{{challengeId}}", codigo: "{{codigo}}" }),
  pasoEstudiante("Consultar mis convocatorias", "GET", "/v1/estudiantes/convocatorias", 200, [
    'pm.test("Lista de convocatorias", () => { const b=pm.response.json(); const lista=Array.isArray(b)?b:(Array.isArray(b.items)?b.items:[]); pm.expect(lista).to.be.an("array"); });',
  ]),
  pasoEstudiante("Cerrar mi sesión", "POST", acceso + "cerrar-sesion", 204, [
    'pm.test("Cookie retirada", () => pm.expect(pm.response.headers.get("Set-Cookie")).to.include("Max-Age=0"));',
    'if (pm.response.code === 204) pm.collectionVariables.unset("challengeId");',
  ]),
];
estudiante[0].event.unshift({listen:"prerequest",script:{type:"text/javascript",exec:['pm.environment.unset("challengeId"); pm.environment.set("codigo","");']}});
const altaCompartida = {
  name: "Crear estudiante y guardar destinatario",
  request: {
    method: "POST", url: "{{baseUrl}}/v1/personal/estudiantes",
    header: [
      { key: "Authorization", value: "Bearer {{accessToken}}" },
      { key: "Content-Type", value: "application/json" }
    ],
    body: { mode: "raw", raw: JSON.stringify({nombre:"{{nombreAlta}}", correo:"{{correoAlta}}"}, null, 2),
      options: { raw: { language: "json" } } }
  },
  event: [
    { listen: "prerequest", script: { type: "text/javascript", exec: [
      'for(const k of ["idEstudiante","idEstudianteCreado","estudianteId","correoEstudiante"]) pm.environment.unset(k);',
      'pm.request.body.update(pm.request.body.raw.replace(/"{{(\\w+)}}"/g, (_, k) => JSON.stringify(pm.variables.get(k) ?? "")));'
    ] } },
    { listen: "test", script: { type: "text/javascript", exec: [
      'pm.test("HTTP 201", () => pm.response.to.have.status(201));',
      'if (pm.response.code === 201) {',
      '  const e = pm.response.json();',
      '  pm.test("Cuenta activa con correo e identificador de estudiante", () => {',
      '    pm.expect(e.estado).to.eql("Activo");',
      '    pm.expect(e.idEstudiante).to.be.a("string").and.not.empty;',
      '    pm.expect(e.correo).to.be.a("string").and.not.empty;',
      '    pm.environment.set("idEstudianteCreado", e.idEstudiante);',
      '    pm.collectionVariables.set("idEstudianteCreado", e.idEstudiante);',
      '    pm.collectionVariables.set("idEstudiante", e.idEstudiante); pm.environment.set("idEstudiante", e.idEstudiante);',
      '    pm.collectionVariables.set("estudianteId", e.idEstudiante); pm.environment.set("estudianteId", e.idEstudiante);',
      '    pm.environment.set("correoEstudiante", e.correo);',
      '  });',
      '}'
    ] } }
  ]
};
function altaConRol(rol, token) {
  const peticion = clone(altaCompartida);
  peticion.request.header[0].value = "Bearer {{" + token + "}}";
  peticion.event[0].script.exec.unshift(
    'const responsable = pm.environment.get("altaEstudiantePor");',
    'if (!["administrador", "docente"].includes(responsable)) throw new Error("altaEstudiantePor debe ser administrador o docente");',
    'if (responsable !== "' + rol + '") pm.execution.skipRequest();'
  );
  return peticion;
}

item[0].item.push(altaConRol("docente", "accessToken"));
const reglas = paso(m4, "PM4-15");
sesiones[3].name = "M7 · Convocar al estudiante y encolar su notificación";
estudiante[1].name = "M7 · Validar el código recibido por correo";
function pruebasDe(peticion) {
  return peticion.event.find(e => e.listen === "test").script.exec;
}
pruebasDe(casos.find(p => p.name === "Consultar rúbrica")).push(
  'if (pm.response.code === 200) { const b = pm.response.json(); pm.collectionVariables.set("idRubrica", b.idRubrica); if (b.idRubrica) pm.environment.set("idRubrica", b.idRubrica); pm.collectionVariables.set("etag", pm.response.headers.get("ETag") || ""); }'
);
pruebasDe(estudiante[2]).push(
  'pm.test("Convocatoria real y dependencias M5/M6 encadenadas", () => {',
  '  const b=pm.response.json(); const lista=Array.isArray(b)?b:(Array.isArray(b.items)?b.items:[]);',
  '  const sesionEsperada=pm.variables.get("sesionId");',
  '  const convocatoria=lista.find(c=>c.idConvocatoria===pm.variables.get("convocatoriaId")) || lista.find(c=>c.idSesion===sesionEsperada) || lista[0];',
  '  pm.expect(convocatoria).to.be.an("object"); pm.expect(convocatoria.idSesion).to.be.a("string").and.not.empty;',
  '  if (sesionEsperada) pm.expect(convocatoria.idSesion).to.eql(sesionEsperada);',
  '  pm.collectionVariables.set("sesionId",convocatoria.idSesion); pm.environment.set("sesionId",convocatoria.idSesion);',
  '  pm.collectionVariables.set("idSesion",convocatoria.idSesion); pm.environment.set("idSesion",convocatoria.idSesion);',
  '  pm.collectionVariables.set("idConvocatoria",convocatoria.idConvocatoria); pm.collectionVariables.set("convocatoriaId",convocatoria.idConvocatoria);',
  '  pm.environment.set("idConvocatoria",convocatoria.idConvocatoria); pm.environment.set("convocatoriaId",convocatoria.idConvocatoria);',
  '  if (convocatoria.idCaso) { pm.collectionVariables.set("idCaso",convocatoria.idCaso); pm.environment.set("idCaso",convocatoria.idCaso); }',
  '  if (convocatoria.idEstudiante) { pm.collectionVariables.set("idEstudiante",convocatoria.idEstudiante); pm.environment.set("idEstudiante",convocatoria.idEstudiante); }',
  '});'
);
const intento = "/v1/estudiantes/intentos/{{idIntento}}";
const evaluacion = "/v1/evaluacion/intentos/{{idIntento}}";

function anteponer(peticion, ...lineas) {
  peticion.event.unshift({listen:"prerequest",script:{type:"text/javascript",exec:lineas}});
  return peticion;
}
function exigirVariables(nombres) {
  return "const faltantes=" + JSON.stringify(nombres) + ".filter(k=>{const v=pm.environment.get(k); return v===undefined||v===null||v!==v||String(v).trim()===\"\"||String(v).toLowerCase()===\"undefined\"||String(v).toLowerCase()===\"null\"||String(v).toLowerCase()===\"nan\";}); if(faltantes.length) throw new Error(\"Faltan variables (undefined/null/vacía/NaN): \"+faltantes.join(\", \")+\"; generador requerido: ejecuta la solicitud productora previa\");";
}
function marcarDocente(peticion) {
  peticion.request.header.push({key:"Authorization", value:"Bearer {{tokenDocente}}"});
  peticion.protocolProfileBehavior = {disableCookies:true};
  return peticion;
}
function cuerpoRespuesta(peticion) {
  peticion.request.body.raw = "{\n  \"idOpcionSeleccionada\": \"{{idOpcionSeleccionada}}\",\n  \"revisionEsperada\": {{revisionEsperada}}\n}";
  return peticion;
}

// M5 básico: no se omite ninguna dependencia y no se inserta nada directamente en PostgreSQL.
const m5Inicio = pasoEstudiante("M5-01 · Iniciar o reanudar intento", "POST", "/v1/estudiantes/sesiones/{{sesionId}}/intentos", 201, [
  'pm.test("Inicio nuevo o reanudación según contrato", () => {',
  '  const b=pm.response.json(); pm.expect(b).to.be.an("object"); pm.expect(b.intento).to.be.an("object");',
  '  pm.expect(b.reanudado).to.be.a("boolean"); pm.expect(b.intento.idIntento).to.be.a("string").and.not.empty;',
  '  pm.expect(pm.response.code).to.eql(b.reanudado ? 200 : 201);',
  '  if (b.reanudado && pm.variables.get("idIntentoAnterior")) pm.expect(b.intento.idIntento).to.eql(pm.variables.get("idIntentoAnterior"));',
  '  pm.collectionVariables.set("idIntento",b.intento.idIntento); pm.environment.set("idIntento",b.intento.idIntento);',
  '  pm.collectionVariables.unset("revisionEsperada"); pm.environment.unset("revisionEsperada");',
  '});'
]);
m5Inicio.event[0].script.exec[0] = 'pm.test("HTTP 201 inicio nuevo o HTTP 200 reanudación", () => { pm.expect(pm.response.code).to.be.oneOf([200,201]); });';
anteponer(m5Inicio,
  'const idIntentoAnterior=pm.variables.get("idIntento")||""; pm.collectionVariables.set("idIntentoAnterior",idIntentoAnterior);',
  'if (!pm.variables.get("sesionId") && pm.variables.get("idSesion")) pm.collectionVariables.set("sesionId",pm.variables.get("idSesion"));',
  exigirVariables(["sesionId"]),
  'pm.collectionVariables.unset("idIntento"); pm.environment.unset("idIntento"); pm.collectionVariables.unset("revisionEsperada"); pm.environment.unset("revisionEsperada");',
  'for(const k of ["idParticipacion","idCalificacion","idIntentoConsiderado","revisionAnterior"]) { pm.collectionVariables.unset(k); pm.environment.unset(k); }');

const m5Consultar = anteponer(pasoEstudiante("M5-02 · Consultar intento", "GET", intento, 200, [
  'pm.test("Intento propio", () => { const b=pm.response.json(); pm.expect(b.idIntento).to.eql(pm.variables.get("idIntento")); pm.expect(b.estado).to.be.a("string"); pm.expect(b.respuestas).to.be.an("array"); });'
]), exigirVariables(["idIntento"]));

const m5Contenido = anteponer(pasoEstudiante("M5-03 · Consultar contenido autorizado", "GET", intento + "/contenido", 200, [
  'pm.test("Identificadores reales de contenido", () => {',
  '  const b=pm.response.json(); pm.expect(b.idIntento).to.eql(pm.variables.get("idIntento")); pm.expect(b.idSesion).to.be.a("string").and.not.empty; pm.expect(b.caso).to.be.an("object");',
  '  const preguntas=b.caso.escenarios.flatMap(e=>e.preguntas); pm.expect(preguntas).to.be.an("array").and.not.empty;',
  '  const primera=preguntas[0]; const opciones=primera.opciones||[]; pm.expect(opciones).to.be.an("array").and.not.empty;',
  '  const todasOpciones=preguntas.flatMap(p=>p.opciones.map(o=>o.idOpcion));',
  '  pm.collectionVariables.set("idPregunta",primera.idPregunta); pm.environment.set("idPregunta",primera.idPregunta);',
  '  pm.collectionVariables.unset("idOpcionSeleccionada"); pm.environment.unset("idOpcionSeleccionada"); pm.collectionVariables.set("revisionAnterior",0);',
  '  pm.collectionVariables.set("idCaso",b.caso.idCaso); pm.environment.set("idCaso",b.caso.idCaso);',
  '  pm.collectionVariables.set("idSesion",b.idSesion); pm.environment.set("idSesion",b.idSesion); pm.collectionVariables.set("sesionId",b.idSesion); pm.environment.set("sesionId",b.idSesion);',
  '  const correcta=pm.variables.get("idOpcionCorrecta"); const incorrecta=pm.variables.get("idOpcionIncorrecta");',
  '  if (correcta) pm.expect(todasOpciones).to.include(correcta); if (incorrecta) pm.expect(todasOpciones).to.include(incorrecta);',
  '  const seleccion=correcta && todasOpciones.includes(correcta) ? correcta : (opciones[0].idOpcion || opciones[0].idOpcionSeleccionada);',
  '  pm.expect(seleccion).to.be.a("string").and.not.empty; pm.expect(todasOpciones).to.include(seleccion);',
  '  pm.collectionVariables.set("idOpcionSeleccionada",seleccion); pm.environment.set("idOpcionSeleccionada",seleccion);',
  '  pm.collectionVariables.set("idOpcion",seleccion); pm.environment.set("idOpcion",seleccion);',
  '  pm.collectionVariables.set("revisionEsperada",0);',
  '});'
]), exigirVariables(["idIntento"]));

// Capacidades condicionadas: carpeta separada; no bloquean M5-01→M5-10 básico.
const m5Narrativa = anteponer(pasoEstudiante("M5-04 · Consultar narrativa", "GET", intento + "/narrativa", 200, [
  'pm.test("Narrativa publicada fijada al intento", () => { const b=pm.response.json(); pm.expect(b.idIntento).to.eql(pm.variables.get("idIntento")); pm.expect(b.idGuion).to.be.a("string"); pm.expect(b.version).to.be.a("number"); pm.expect(b.hashDefinicion).to.be.a("string"); pm.expect(b.definicion).to.be.an("object"); });'
]), exigirVariables(["idIntento"]));
const m5Fase = anteponer(pasoEstudiante("M5-05 · Consultar fase", "GET", intento + "/fase", 200, [
  'pm.test("Fase persistida", () => { const b=pm.response.json(); pm.expect(b.idIntento).to.eql(pm.variables.get("idIntento")); pm.expect(b.estadoIntento).to.be.oneOf(["EnCurso","Finalizado"]); pm.expect(b.fase).to.be.oneOf(["SIN_FASES","EXPLORACION","CUESTIONARIO"]); });'
]), exigirVariables(["idIntento"]));
const m5Cuestionario = anteponer(pasoEstudiante("M5-06 · Entrar al cuestionario", "POST", intento + "/cuestionario", 200, [
  'pm.test("Entrada idempotente a CUESTIONARIO", () => { const b=pm.response.json(); pm.expect(b.idIntento).to.eql(pm.variables.get("idIntento")); pm.expect(b.fase).to.eql("CUESTIONARIO"); pm.expect(b.yaIniciado).to.be.a("boolean"); pm.expect(b.fechaInicioCuestionario).to.be.a("string").and.not.empty; });'
]), exigirVariables(["idIntento"]));

const m5Respuesta = cuerpoRespuesta(pasoEstudiante("M5-07 · Registrar respuesta", "PUT", intento + "/respuestas/{{idPregunta}}", 200, [
  'pm.test("Opción, pregunta y revisión guardadas", () => {',
  '  const b=pm.response.json(); const anterior=Number(pm.collectionVariables.get("revisionEsperada")||0);',
  '  pm.expect(b.idPregunta).to.eql(pm.variables.get("idPregunta")); pm.expect(b.idOpcionSeleccionada).to.eql(pm.variables.get("idOpcionSeleccionada"));',
  '  pm.expect(Number.isInteger(b.revision)).to.be.true; pm.expect(b.revision).to.be.above(anterior);',
  '  pm.collectionVariables.set("idPregunta",b.idPregunta); pm.collectionVariables.set("idOpcionSeleccionada",b.idOpcionSeleccionada);',
  '  pm.collectionVariables.set("idOpcion",b.idOpcionSeleccionada); pm.environment.set("idOpcionSeleccionada",b.idOpcionSeleccionada);',
  '  pm.collectionVariables.set("revisionEsperada",b.revision); pm.environment.set("revisionEsperada",b.revision);',
  '});'
], {idOpcionSeleccionada:"{{idOpcionSeleccionada}}",revisionEsperada:0}));
anteponer(m5Respuesta,
  'if (!pm.variables.get("idOpcionSeleccionada") && pm.variables.get("idOpcionCorrecta")) pm.collectionVariables.set("idOpcionSeleccionada",pm.variables.get("idOpcionCorrecta"));',
  exigirVariables(["idIntento","idPregunta","idOpcionSeleccionada"]),
  'pm.collectionVariables.set("revisionEsperada",0);');

const m5Actualizar = cuerpoRespuesta(pasoEstudiante("M5-08 · Actualizar respuesta con revisión persistida", "PUT", intento + "/respuestas/{{idPregunta}}", 200, [
  'pm.test("Revisión incrementada y guardada", () => {',
  '  const b=pm.response.json(); const anterior=Number(pm.variables.get("revisionAnterior"));',
  '  pm.expect(Number.isInteger(b.revision)).to.be.true; pm.expect(b.revision).to.be.above(anterior);',
  '  pm.collectionVariables.set("revisionEsperada",b.revision); pm.environment.set("revisionEsperada",b.revision);',
  '  pm.collectionVariables.set("idOpcionSeleccionada",b.idOpcionSeleccionada); pm.environment.set("idOpcionSeleccionada",b.idOpcionSeleccionada);',
  '});'
], {idOpcionSeleccionada:"{{idOpcionSeleccionada}}",revisionEsperada:0}));
anteponer(m5Actualizar,
  exigirVariables(["idIntento","idPregunta","idOpcionSeleccionada","revisionEsperada"]),
  'pm.collectionVariables.set("revisionAnterior",Number(pm.variables.get("revisionEsperada")));');

// Negativa independiente: revisión anterior, sin modificar la respuesta persistida ni la revisión real guardada.
const m5Obsoleta = cuerpoRespuesta(pasoEstudiante("M5-09 · Revisión obsoleta (independiente)", "PUT", intento + "/respuestas/{{idPregunta}}", 409, [
  'pm.test("Código de dominio REVISION_OBSOLETA", () => {',
  '  try { const b=pm.response.json(); pm.expect(b.code||b.codigo).to.eql("REVISION_OBSOLETA"); }',
  '  finally { const real=Number(pm.collectionVariables.get("revisionAnterior")); pm.collectionVariables.set("revisionEsperada",real); pm.environment.set("revisionEsperada",real); }',
  '});'
], {idOpcionSeleccionada:"{{idOpcionSeleccionada}}",revisionEsperada:0}));
anteponer(m5Obsoleta,
  exigirVariables(["idIntento","idPregunta","idOpcionSeleccionada","revisionEsperada"]),
  'const real=Number(pm.variables.get("revisionEsperada")); pm.expect(real).to.be.at.least(1);',
  'pm.collectionVariables.set("revisionAnterior",real);',
  'pm.collectionVariables.set("revisionEsperada",Math.max(0,real-1));');

const m5Finalizar = anteponer(pasoEstudiante("M5-10 · Finalizar intento", "POST", intento + "/finalizar", 200, [
  'pm.test("Intento finalizado", () => { const b=pm.response.json(); pm.expect(b.idIntento).to.eql(pm.variables.get("idIntento")); pm.expect(b.estado).to.eql("Finalizado"); });'
]), exigirVariables(["idIntento"]));

const participacion = [m5Inicio,m5Consultar,m5Contenido,m5Respuesta,m5Actualizar,m5Finalizar];
const participacionCondicionada = [m5Narrativa,m5Fase,m5Cuestionario];
const negativasM5 = [m5Obsoleta];

// M6: docente Bearer (nunca cookie estudiantil) vs calificación estudiantil por cookie sin Bearer.
const comprobarNota = 'pm.test("Calificación real escala 0-5", () => { const b=pm.response.json(); pm.expect(b.idIntento).to.eql(pm.variables.get("idIntento")); pm.expect(b.valor).to.be.a("number").within(0,5); pm.expect(b.escala).to.eql("0-5"); if(b.idCalificacion) pm.collectionVariables.set("idCalificacion",b.idCalificacion); });';
const m6Rubrica = marcarDocente(anteponer(pasoEstudiante("M6-01 · Recuperar rúbrica", "GET", "/v1/casos/{{idCaso}}/rubrica", 200, [
  'pm.test("idRubrica real y rúbrica completa", () => {',
  '  const b=pm.response.json(); pm.expect(b.idRubrica).to.be.a("string").and.not.empty; pm.expect(b.completa).to.be.true;',
  '  pm.collectionVariables.set("idRubrica",b.idRubrica); pm.environment.set("idRubrica",b.idRubrica);',
  '  pm.collectionVariables.set("etag",pm.response.headers.get("ETag")||"");',
  '});'
]), 'pm.collectionVariables.unset("idRubrica"); pm.environment.unset("idRubrica");', exigirVariables(["idCaso"])));
const m6Evaluar = marcarDocente(anteponer(pasoEstudiante("M6-02 · Evaluar intento", "POST", evaluacion, 201, [comprobarNota], {idRubrica:"{{idRubrica}}"}), 'pm.collectionVariables.unset("idCalificacion"); pm.environment.unset("idCalificacion");', exigirVariables(["idIntento","idRubrica"])));
const m6Consultar = marcarDocente(anteponer(pasoEstudiante("M6-03 · Consultar evaluación directa", "GET", evaluacion, 200, [comprobarNota]), exigirVariables(["idIntento"])));
const m6Participaciones = marcarDocente(anteponer(pasoEstudiante("M6-04 · Consultar participaciones de la sesión", "GET", "/v1/docente/sesiones/{{sesionId}}/participaciones", 200, [
  'pm.test("idParticipacion, idIntentoConsiderado, estadoEvaluacion y nota pública", () => {',
  '  const b=pm.response.json(); pm.expect(b.items).to.be.an("array");',
  '  const fila=b.items.find(i=>i.idIntentoConsiderado===pm.variables.get("idIntento")) || b.items.find(i=>i.idParticipacion); pm.expect(fila).to.be.an("object");',
  '  pm.expect(fila.idParticipacion).to.be.a("string").and.not.empty; pm.expect(fila.idConvocatoria).to.be.a("string").and.not.empty;',
  '  pm.expect(fila.estadoEvaluacion).to.be.a("string").and.not.empty;',
  '  if (fila.idIntentoConsiderado) pm.expect(fila.idIntentoConsiderado).to.be.a("string");',
  '  if (fila.estadoEvaluacion==="PUBLICADA") pm.expect(fila.calificacionPublicada).to.be.a("number"); else pm.expect(fila.calificacionPublicada).to.eql(null);',
  '  pm.collectionVariables.set("idParticipacion",fila.idParticipacion); pm.environment.set("idParticipacion",fila.idParticipacion);',
  '  pm.collectionVariables.set("idConvocatoria",fila.idConvocatoria); pm.environment.set("idConvocatoria",fila.idConvocatoria);',
  '  if (fila.idIntentoConsiderado) { pm.collectionVariables.set("idIntentoConsiderado",fila.idIntentoConsiderado); pm.environment.set("idIntentoConsiderado",fila.idIntentoConsiderado); }',
  '});'
]), 'if (!pm.variables.get("sesionId") && pm.variables.get("idSesion")) pm.collectionVariables.set("sesionId",pm.variables.get("idSesion"));', 'pm.collectionVariables.unset("idParticipacion"); pm.environment.unset("idParticipacion");', exigirVariables(["sesionId"])));
const m6Privada = anteponer(pasoEstudiante("M6-05 · Calificación no disponible antes de liberar", "GET", intento + "/calificacion", 404, [
  'pm.test("No liberada no se confunde con ruta inexistente", () => pm.expect(pm.response.json().code).to.eql("CALIFICACION_NO_DISPONIBLE"));'
]), exigirVariables(["idIntento"]));
const m6Liberar = marcarDocente(anteponer(pasoEstudiante("M6-06 · Liberar calificación", "POST", evaluacion + "/liberacion", 201, [
  comprobarNota,
  'pm.test("Liberación registrada por Backend (200 repetición / 201 primera)", () => { const b=pm.response.json(); pm.expect(b.idCalificacion).to.be.a("string").and.not.empty; pm.expect(b.escala).to.eql("0-5"); pm.collectionVariables.set("idCalificacion",b.idCalificacion); });'
]), exigirVariables(["idIntento"])));
m6Liberar.event.find(e=>e.listen==="test").script.exec[0] = 'pm.test("HTTP 201 primera liberación / HTTP 200 repetición", () => pm.expect(pm.response.code).to.be.oneOf([200,201]));';
// El comentario de Angular menciona liberada, pero el contrato efectivo LiberacionHttp no incluye ese campo.
const m6Resultado = anteponer(pasoEstudiante("M6-07 · Consultar calificación estudiantil", "GET", intento + "/calificacion", 200, [
  'pm.test("Resultado liberado y retroalimentación real", () => {',
  '  const b=pm.response.json(); pm.expect(b.idIntento).to.eql(pm.variables.get("idIntento")); pm.expect(b.valor).to.be.a("number").within(0,5); pm.expect(b.escala).to.eql("0-5");',
  '  pm.expect(b).to.have.property("caracter"); pm.expect(b).to.have.property("fechaLiberacion");',
  '  pm.expect(b.fechaLiberacion).to.be.a("string").and.not.empty; pm.expect(b.retroalimentacionGeneral==null || typeof b.retroalimentacionGeneral==="string").to.be.true;',
  '});'
]), exigirVariables(["idIntento"]));

const retro = "/v1/docente/participaciones/{{idParticipacion}}/retroalimentacion";
const m6RetroConsultar = marcarDocente(anteponer(pasoEstudiante("M6-08 · Consultar retroalimentación docente", "GET", retro, 200, [
  'pm.test("Retroalimentación propia", () => { const b=pm.response.json(); pm.expect(b.idParticipacion).to.eql(pm.variables.get("idParticipacion")); pm.expect(b.contenido).to.be.a("string"); if(b.idRetroalimentacion) pm.environment.set("idRetroalimentacion",b.idRetroalimentacion); });'
]), exigirVariables(["idParticipacion"])));
const m6RetroRegistrar = marcarDocente(anteponer(pasoEstudiante("M6-09 · Registrar retroalimentación", "POST", retro, 201, [
  'pm.test("Retroalimentación registrada", () => { const b=pm.response.json(); pm.expect(b.idParticipacion).to.eql(pm.variables.get("idParticipacion")); pm.expect(b.contenido).to.be.a("string"); pm.expect(b.idRetroalimentacion).to.be.a("string").and.not.empty; pm.environment.set("idRetroalimentacion",b.idRetroalimentacion); });'
], {contenido:"Retroalimentación de práctica QA"}), exigirVariables(["idParticipacion"])));
const m6RetroActualizar = marcarDocente(anteponer(pasoEstudiante("M6-10 · Actualizar retroalimentación", "PUT", retro, 200, [
  'pm.test("Retroalimentación actualizada", () => { const b=pm.response.json(); pm.expect(b.idParticipacion).to.eql(pm.variables.get("idParticipacion")); pm.expect(b.contenido).to.be.a("string"); pm.expect(b.idRetroalimentacion).to.be.a("string").and.not.empty; pm.environment.set("idRetroalimentacion",b.idRetroalimentacion); });'
], {contenido:"Retroalimentación actualizada QA"}), exigirVariables(["idParticipacion"])));

const notas = [m6Rubrica,m6Evaluar,m6Consultar,m6Participaciones,m6Privada,m6Liberar,m6Resultado,m6RetroConsultar,m6RetroRegistrar,m6RetroActualizar];
const negativos = [paso(integrante, "02-02"), paso(integrante, "02-05")];
const apagadas = hojas(deshabilitados).filter(p => !pruebasDe(p)[0].includes("HTTP 401"));
const esEstudiantil = p => p.request.url.includes("/v1/estudiantes/");
const coleccion = {
  info: {name: "PRISALY · Práctica integrada V2 Corregido", schema},
  item: [
    {name: "Administrador", item: numerar([...pasosAdmin, altaConRol("administrador", "tokenAdmin"), cierreAdmin])},
    {name: "Docente", item: numerar(item)},
    {name: "Estudiante", item: numerar(estudiante)},
    {name: "Autenticación negativa", item: negativos},
    {name: "Autorización y reglas de negocio", item: [paso(admin, "M1A-01-04"), reglas], auth:clone(m4.auth)},
    {name: "Flags · Con sesión administrativa", item: [clone(pasosAdmin[0]), ...apagadas.filter(p => !esEstudiantil(p)), clone(cierreAdmin)]},
    {name: "Flags · Con sesión estudiantil", item: apagadas.filter(esEstudiantil)},
    {name: "M5 · Participación e intentos (publicación habilitada)", item: participacion},
    {name: "M5 · Capacidades condicionadas (no bloquean flujo básico)", item: participacionCondicionada},
    {name: "M5 · Negativas", item: negativasM5},
    {name: "M6 · Evaluación y calificaciones (publicación habilitada)", item: notas},
  ]
};
incorporarFlujos(coleccion);
const ambiente = {
  name: "PRISALY local V2 Corregido", _postman_variable_scope: "environment",
  values: [
    variable("baseUrl", "http://localhost:8080/api"), variable("origen", "http://localhost:4200"),
    variable("tokenAdmin", "", "secret"), variable("tokenDocente", "", "secret"), variable("accessToken", "", "secret"),
    variable("adminEmail", "administrador.dc106@prisaly.test"),
    variable("adminPassword", "", "secret"), variable("passwordDocenteNuevo", "", "secret"),
    variable("personnelEmail", "docente.bruno@prisaly.local"), variable("personnelPassword", "", "secret"),
    variable("correoNuevo", ""), variable("altaEstudiantePor", "docente"), variable("nombreAlta", ""), variable("correoAlta", ""),
    variable("correoEstudiante", ""), variable("challengeId", ""), variable("codigo", "", "secret"),
    variable("idNuevo", ""), variable("idAdmin", ""), variable("idDocente", ""), variable("idCaso", ""), variable("idEscenario", ""), variable("idPregunta", ""),
    variable("idOpcionSeleccionada", ""), variable("idOpcion", ""), variable("idOpcionCorrecta", ""), variable("idOpcionIncorrecta", ""),
    variable("sesionId", ""), variable("idSesion", ""), variable("idConvocatoria", ""), variable("convocatoriaId", ""),
    variable("idEstudiante", ""), variable("idEstudianteCreado", ""), variable("estudianteId", ""),
    variable("idIntento", ""), variable("idIntentoConsiderado", ""), variable("idParticipacion", ""), variable("idRubrica", ""),
    variable("idCalificacion", ""), variable("idRetroalimentacion", ""), variable("revisionEsperada", ""), variable("revisionAnterior", ""), variable("etag", ""),
    variable("idCrearCaso", ""), variable("idConsultarCaso", ""), variable("idModificarCaso", ""),
    variable("idPublicarCaso", ""), variable("idGestionarSesion", ""), variable("idsPermisosAsignados", "[]")
  ]
};
for (const [tipo, datos] of [["collection", coleccion], ["environment", ambiente]]) {
  writeFileSync(join(salida, "PRISALY.postman_" + tipo + ".json"), JSON.stringify(normalizarVariables(datos), null, 2) + "\n");
}
// QA administrativo NO es QA integral: otra base, datos aislados y sin funciones M5/M6 garantizadas.
const ambienteQaAdmin = clone(ambiente);
ambienteQaAdmin.name = "PRISALY QA administrativo V2 Corregido";
ambienteQaAdmin.values.find(v => v.key === "baseUrl").value = "http://localhost:18081/api";
writeFileSync(join(salida, "PRISALY-QA-Administrativo.postman_environment.json"), JSON.stringify(ambienteQaAdmin, null, 2) + "\n", "utf8");
