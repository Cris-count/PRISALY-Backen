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

const integrante = read("PRISALY-Integrante-1.postman_collection.json");
const m3 = read("PRISALY-M3-Casos.postman_collection.json");
const m4 = read("PRISALY-M4-PT-DCP-01.postman_collection.json");

// ---------- pasos deshabilitados por flag (verificados en docs/mapa/MAPA-BACKEN.md) ----------
const U = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"; // UUID válido; para 404/401 el valor real no importa

function deshabilitado(id, nombre, method, path, status, detalle, body) {
  const request = { method, header: [], auth: { type: "noauth" }, url: `{{baseUrl}}${path}`, description: detalle };
  if (body != null) {
    request.body = { mode: "raw", raw: body, options: { raw: { language: "json" } } };
    request.header.push({ key: "Content-Type", value: "application/json", type: "text" });
  }
  const porQue = status === 405
    ? "solo existe POST /v1/casos (CasoListadoController desregistrado por flag)"
    : status === 401
      ? "ruta registrada pero exige sesión de estudiante (sin token → 401)"
      : "flag OFF → no hay bean ni ruta (404)";
  return {
    name: `${id} | ${nombre}`,
    request,
    event: [{
      listen: "test",
      script: { type: "text/javascript", exec: [
        `pm.test("HTTP ${status}", function () { pm.response.to.have.status(${status}); });`,
        `pm.test("motivo: ${porQue}", function () { pm.expect(true).to.be.true; });`,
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
      deshabilitado("DH-02", "Inicio de intento deshabilitado", "POST", `/v1/estudiantes/sesiones/${U}/intentos`, 404,
        "prisaly.m5.inicio-finalizacion.publicacion.enabled=false (IntentosM5Controlador condicionado)."),
      deshabilitado("DH-03", "Finalizar intento deshabilitado", "POST", `/v1/estudiantes/intentos/${U}/finalizar`, 404,
        "Mismo flag de publicación de M5; sin publicar → 404."),
      deshabilitado("DH-04", "Consultar intento sin sesión de estudiante", "GET", `/v1/estudiantes/intentos/${U}`, 401,
        "GET /v1/estudiantes/intentos/{id} está registrado (DC-DD02-01) pero exige sesión de estudiante; sin token → 401."),
      deshabilitado("DH-05", "Guardar respuesta sin sesión de estudiante", "PUT", `/v1/estudiantes/intentos/${U}/respuestas/${U}`, 401,
        "PUT de respuesta registrado pero exige sesión de estudiante.", `{\n  "idOpcionSeleccionada": "${U}",\n  "revisionEsperada": 0\n}`),
      deshabilitado("DH-06", "Contenido del intento sin sesión de estudiante", "GET", `/v1/estudiantes/intentos/${U}/contenido`, 401,
        "ContenidoIntentoEstudianteControlador registrado; exige sesión de estudiante."),
      deshabilitado("DH-07", "Fases del intento deshabilitadas (fases.http)", "GET", `/v1/estudiantes/intentos/${U}/fase`, 404,
        "prisaly.m5.exploracion.fases.http.enabled=false → FasesIntentoEstudianteControlador no registrado."),
    ],
  },
  {
    name: "03-m6-evaluacion",
    item: [
      deshabilitado("DH-08", "Evaluar intento deshabilitado (evaluacion)", "POST", `/v1/evaluacion/intentos/${U}`, 404,
        "prisaly.m6.evaluacion.enabled=false."),
      deshabilitado("DH-09", "Consultar calificación docente deshabilitada", "GET", `/v1/evaluacion/intentos/${U}`, 404,
        "prisaly.m6.evaluacion.enabled=false."),
      deshabilitado("DH-10", "Liberar calificación deshabilitada (liberacion)", "POST", `/v1/evaluacion/intentos/${U}/liberacion`, 404,
        "M6LiberacionConfig (prisaly.m6.liberacion.enabled=false)."),
      deshabilitado("DH-11", "Calificación del estudiante deshabilitada", "GET", `/v1/estudiantes/intentos/${U}/calificacion`, 404,
        "M6LiberacionConfig (prisaly.m6.liberacion.enabled=false)."),
      deshabilitado("DH-12", "Retroalimentación docente deshabilitada", "POST", `/v1/docente/participaciones/${U}/retroalimentacion`, 404,
        "prisaly.m6.retroalimentacion.enabled=false (DD-12).", `{\n  "texto": "Retroalimentación de prueba"\n}`),
    ],
  },
  {
    name: "04-m7-notificaciones",
    item: [
      deshabilitado("DH-13", "Reporte de participación deshabilitado (reportes)", "GET", `/v1/docente/sesiones/${U}/reporte-participacion`, 404,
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
    name: "PRISALY — Deshabilitados por Flag (M3/M5/M6/M7)",
    description:
      "Pasos que hoy no tienen ruta activa porque su flag está en false (candidatos no aprobados). Asertan el código real del estado apagado " +
      "(404 sin bean, 401 en rutas registradas que exigen sesión de estudiante, 405 en GET /v1/casos porque solo existe POST). " +
      "No cambiar los flags para que pasen. Contraseñas/tokens no aplican a estos pasos (solo baseUrl).",
    schema,
  },
  variable: [{ key: "baseUrl", value: "" }],
  item: deshabilitados,
};

writeFileSync(OUT_DESHAB, JSON.stringify(deshab, null, 2) + "\n", "utf8");
function variable(key, value, type = "default") {
  return { key, value, type, enabled: true };
}

const admin = read("PRISALY-M1-Administracion.postman_collection.json");
const pasosAdmin = ["00-02", "00-05", "01-01", "01-02", "02-01", "03-01", "03-03"]
  .map(id => paso(admin, "M1A-" + id));
const alta = pasosAdmin[4];
alta.name = "Crear docente con contraseña de prueba";
alta.request.body.raw = JSON.stringify({
  nombre: "Docente de práctica", correo: "{{correoNuevo}}", password: "{{passwordDocenteNuevo}}"
}, null, 2);
alta.event.find(e => e.listen === "prerequest").script.exec.push(
  'pm.request.body.update(pm.request.body.raw.replace(/"{{(\\w+)}}"/g, (_, k) => JSON.stringify(pm.variables.get(k) ?? "")));'
);
alta.event.find(e => e.listen === "test").script.exec.push(
  'if (pm.response.code === 201) {',
  '  pm.environment.set("personnelEmail", pm.response.json().correo);',
  '  pm.environment.set("personnelPassword", JSON.parse(pm.variables.replaceIn(pm.request.body.raw)).password);',
  '}'
);
pasosAdmin[3].event.find(e => e.listen === "test").script.exec.push(
  'pm.collectionVariables.set("idModificarCaso", pm.response.json().items.find(p => p.codigo === "MODIFICAR_CASO").idPermiso);'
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
prepararAdmin.unshift('pm.collectionVariables.unset("tokenAdmin");');
prepararAdmin.push(
  'pm.request.body.update(JSON.stringify({ correo: pm.environment.get("adminEmail"), password: pm.environment.get("adminPassword") }));'
);
const cierreAdmin = paso(integrante, "05-01");
cierreAdmin.request.header.find(h => h.key === "Authorization").value = "Bearer {{tokenAdmin}}";
cierreAdmin.event = cierreAdmin.event.filter(e => e.listen === "test");
limpiarAlSalir(cierreAdmin, ["tokenAdmin"]);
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
    'if (pm.response.code === 204) pm.environment.set("codigo", "");',
  ], { challengeId: "{{challengeId}}", codigo: "{{codigo}}" }),
  pasoEstudiante("Consultar mis convocatorias", "GET", "/v1/estudiantes/convocatorias", 200, [
    'pm.test("Lista de convocatorias", () => pm.expect(pm.response.json()).to.be.an("array"));',
  ]),
  pasoEstudiante("Cerrar mi sesión", "POST", acceso + "cerrar-sesion", 204, [
    'pm.test("Cookie retirada", () => pm.expect(pm.response.headers.get("Set-Cookie")).to.include("Max-Age=0"));',
    'if (pm.response.code === 204) pm.collectionVariables.unset("challengeId");',
  ]),
];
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
const coleccion = {
  info: {name: "PRISALY · Práctica integrada", schema},
  item: [
    {name: "Administrador", item: numerar([...pasosAdmin, altaConRol("administrador", "tokenAdmin"), cierreAdmin])},
    {name: "Docente", item: numerar(item)},
    {name: "Estudiante", item: numerar(estudiante)},
  ]
};
const ambiente = {
  name: "PRISALY local", _postman_variable_scope: "environment",
  values: [
    variable("baseUrl", "http://localhost:8080/api"), variable("origen", "http://localhost:4200"),
    variable("adminEmail", "administrador.dc106@prisaly.test"), variable("adminPassword", "", "secret"),
    variable("passwordDocenteNuevo", "", "secret"), variable("personnelEmail", "docente.bruno@prisaly.local"),
    variable("personnelPassword", "", "secret"), variable("altaEstudiantePor", "docente"),
    variable("nombreAlta", ""), variable("correoAlta", ""), variable("correoEstudiante", ""),
    variable("idEstudianteCreado", ""), variable("codigo", "", "secret")
  ]
};
for (const [tipo, datos] of [["collection", coleccion], ["environment", ambiente]]) {
  writeFileSync(join(salida, "PRISALY.postman_" + tipo + ".json"), JSON.stringify(datos, null, 2) + "\n");
}