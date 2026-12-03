// DC-POSTMAN-CIERRE-01 · Genera PRISALY-PRUEBAS-FUNCIONALES-FINAL a partir de la colección de demostración validada
// (postman/demo-sustentacion/PRISALY-Demo-Integral.postman_collection.json, 252/252 en la copia de la BD).
// No cambia rutas, métodos ni resultados esperados de las solicitudes heredadas. Transformaciones:
//   F1 · Guardia de ambiente: solo el backend local de 8080 (perfilQA=LOCAL8080).
//   F2 · Alta de estudiante «registrar o identificar»: si el correo ya existe (409 DUPLICATE_EMAIL) lo localiza por búsqueda.
//   F3 · Paso 15 en dos tiempos: rechazo legítimo 409 INVALID_QUESTION con la pregunta auxiliar sin opciones, ACT-06 la
//        elimina y el caso completo se publica (200). Guardia: no se publica mientras la auxiliar del caso siga viva.
//   F4 · Solicitudes nuevas: contrato de error M6 (codigo/mensaje), retroalimentación vista por el docente y por el
//        estudiante, funcionalidades apagadas en 8080 (404 de ruta, distinto del 404 de negocio).
//   F5 · Carpetas 00–08 por módulo, nombres numerados y descripción por solicitud (objetivo, módulo, RF, precondiciones,
//        variables, HTTP esperado, aserciones y siguiente paso).
//   F6 · Carpeta 08: recorrido integrado de 27 pasos, autónomo (reautentica y crea sus propios datos).
// Uso (desde PRISALY-Backen):  node postman/pruebas-funcionales-final/build_final.mjs
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const dir = path.dirname(fileURLToPath(import.meta.url));
const fuente = JSON.parse(fs.readFileSync(path.join(dir, '../demo-sustentacion/PRISALY-Demo-Integral.postman_collection.json'), 'utf8'));
const clone = (o) => JSON.parse(JSON.stringify(o));

const porNombre = new Map();
// La autenticación heredada de la carpeta original (p. ej. «04 · Sesión y convocatoria»: bearer {{tokenDocente}}) se copia a
// cada solicitud, porque al reorganizar las carpetas esa herencia se perdería.
(function walk(items, auth) {
  for (const it of items) {
    if (it.item) { walk(it.item, it.auth || auth); continue; }
    const propia = it.request.auth || (it.request.header || []).some((h) => /^authorization$/i.test(h.key));
    if (auth && !propia) it.request.auth = clone(auth);
    porNombre.set(it.name, it);
  }
})(fuente.item, fuente.auth);
const usados = new Set();
function tomar(nombre) {
  const it = porNombre.get(nombre);
  if (!it) throw new Error('No existe en la colección fuente: ' + nombre);
  usados.add(nombre);
  return clone(it);
}
const urlDe = (it) => (typeof it.request.url === 'string' ? it.request.url : it.request.url.raw);
const exec = (it, listen) => (it.event || []).filter((e) => e.listen === listen).flatMap((e) => e.script.exec);
function setScript(it, listen, lineas) {
  it.event = (it.event || []).filter((e) => e.listen !== listen);
  if (lineas.length) it.event.push({ listen, script: { type: 'text/javascript', exec: lineas } });
}
// F1: los scripts heredados distinguen DEMO (sin buzón local); en esta colección ese perfil se llama LOCAL8080.
function adaptarPerfil(it) {
  for (const e of it.event || []) e.script.exec = e.script.exec.map((l) => l.replaceAll('perfilQA")==="DEMO"', 'perfilQA")==="LOCAL8080"'));
  if (/acceso-estudiante\/solicitar$/.test(urlDe(it))) esperarReenvio(it);
  return it;
}
// D-B2.1 (LimiteAccesoEstudianteEnMemoria): mínimo 60 s entre solicitudes de código del mismo correo y máximo 5 cada
// 15 min; si no, 429 AUTH_RATE_LIMITED con Retry-After. Es una regla legítima: la colección espera en lugar de fallar.
function esperarReenvio(it) {
  const pre = (it.event || []).filter((e) => e.listen === 'prerequest').flatMap((e) => e.script.exec);
  const tst = (it.event || []).filter((e) => e.listen === 'test').flatMap((e) => e.script.exec);
  it.event = [
    { listen: 'prerequest', script: { type: 'text/javascript', exec: [
      'const ultima = Number(pm.environment.get("ultimaSolicitudCodigo") || 0); const falta = 61000 - (Date.now() - ultima);',
      'if (ultima && falta > 0) { console.log("D-B2.1: esperando " + Math.ceil(falta / 1000) + " s (mínimo 60 s entre códigos del mismo correo)"); await new Promise((r) => setTimeout(r, falta)); }',
      ...pre] } },
    { listen: 'test', script: { type: 'text/javascript', exec: [
      'if (pm.response.code === 429) console.warn("429 AUTH_RATE_LIMITED: espera " + pm.response.headers.get("Retry-After") + " s y vuelve a enviar (máximo 5 códigos por correo cada 15 min).");',
      ...tst, 'if (pm.response.code === 202) pm.environment.set("ultimaSolicitudCodigo", String(Date.now()));'] } },
  ];
}

// ---------- Solicitudes nuevas (F4) ----------
const H = (token) => [
  { key: 'Origin', value: '{{origen}}' },
  { key: 'Authorization', value: `Bearer {{${token}}}` },
];
function nueva(nombre, metodo, url, headers, tests, pre = [], body) {
  const it = { name: nombre, request: { method: metodo, url, header: headers } };
  if (body !== undefined) {
    it.request.header = [...headers, { key: 'Content-Type', value: 'application/json' }];
    it.request.body = { mode: 'raw', raw: body };
  }
  it.event = [];
  if (pre.length) it.event.push({ listen: 'prerequest', script: { type: 'text/javascript', exec: pre } });
  it.event.push({ listen: 'test', script: { type: 'text/javascript', exec: tests } });
  return it;
}
const requiere = (...vars) =>
  `const faltan=${JSON.stringify(vars)}.filter(k=>!String(pm.environment.get(k)??"").trim()); if(faltan.length) throw Error("Faltan variables del paso previo: "+faltan.join(", "));`;
const RUTA_APAGADA = [
  'pm.test("HTTP 404 de ruta (funcionalidad apagada en 8080, no es defecto)", () => pm.response.to.have.status(404));',
  'pm.test("Cuerpo genérico de Spring sin código de negocio", () => { const b=pm.response.json(); pm.expect(b.code).to.be.undefined; pm.expect(b.codigo).to.be.undefined; pm.expect(b.error).to.eql("Not Found"); });',
];
// Mismo cuerpo válido que M6-02: con un cuerpo vacío el backend responde antes 400 SOLICITUD_INVALIDA.
const CUERPO_EVALUACION = '{\n  "idRubrica": "{{idRubrica}}"\n}';
const extra = {
  m6Existente: nueva('NEG · M6 · Evaluar de nuevo el mismo intento', 'POST', '{{baseUrl}}/v1/evaluacion/intentos/{{idIntento}}', H('tokenDocente'), [
    'pm.test("HTTP 409", () => pm.response.to.have.status(409));',
    'pm.test("Contrato M6-55: codigo EVALUACION_EXISTENTE y mensaje", () => { const b=pm.response.json(); pm.expect(b.codigo).to.eql("EVALUACION_EXISTENTE"); pm.expect(b.mensaje).to.be.a("string").and.not.empty; });',
    'pm.test("M6 no usa code/message (contrato aprobado, ver RESULTADOS)", () => { const b=pm.response.json(); pm.expect(b.code).to.be.undefined; pm.expect(b.message).to.be.undefined; });',
  ], [requiere('baseUrl', 'idIntento', 'idRubrica', 'tokenDocente')], CUERPO_EVALUACION),
  m6Inexistente: nueva('NEG · M6 · Evaluar un intento inexistente', 'POST', '{{baseUrl}}/v1/evaluacion/intentos/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa', H('tokenDocente'), [
    'pm.test("HTTP 403 (no revela si el intento existe)", () => pm.response.to.have.status(403));',
    'pm.test("Contrato M6-55: codigo ACCESO_DENEGADO y mensaje", () => { const b=pm.response.json(); pm.expect(b.codigo).to.eql("ACCESO_DENEGADO"); pm.expect(b.mensaje).to.be.a("string").and.not.empty; });',
  ], [requiere('baseUrl', 'idRubrica', 'tokenDocente')], CUERPO_EVALUACION),
  retroDocente: nueva('Consultar retroalimentación registrada (docente)', 'GET', '{{baseUrl}}/v1/docente/participaciones/{{idParticipacion}}/retroalimentacion', H('tokenDocente'), [
    'pm.test("HTTP 200", () => pm.response.to.have.status(200));',
    'pm.test("Retroalimentación de la participación", () => { const b=pm.response.json(); pm.expect(JSON.stringify(b)).to.include(pm.environment.get("idParticipacion")); pm.expect(JSON.stringify(b).length).to.be.above(20); });',
  ], [requiere('baseUrl', 'idParticipacion', 'tokenDocente')]),
  retroEstudiante: nueva('Consultar retroalimentación liberada (estudiante)', 'GET', '{{baseUrl}}/v1/estudiantes/intentos/{{idIntento}}/calificacion', [{ key: 'Origin', value: '{{origen}}' }], [
    'pm.test("HTTP 200", () => pm.response.to.have.status(200));',
    'pm.test("La calificación liberada incluye la retroalimentación general", () => { const b=pm.response.json(); pm.expect(b.idIntento).to.eql(pm.environment.get("idIntento")); pm.expect(b.retroalimentacionGeneral).to.be.a("string").and.not.empty; });',
  ], [requiere('baseUrl', 'idIntento')]),
  apagadaRepeticion: nueva('DESH · M5 · Repetición excepcional (DD-04) apagada en 8080', 'GET', '{{baseUrl}}/v1/docente/participaciones/{{idParticipacion}}/repeticion', H('tokenDocente'), RUTA_APAGADA, [requiere('baseUrl', 'idParticipacion', 'tokenDocente')]),
  apagadaRetiro: nueva('DESH · M4 · Retiro de convocatoria (RF-21) apagado en 8080', 'POST', '{{baseUrl}}/v1/docente/convocatorias/{{convocatoriaId}}/retiro', H('tokenDocente'), RUTA_APAGADA, [requiere('baseUrl', 'convocatoriaId', 'tokenDocente')], '{"motivo": "Prueba de funcionalidad apagada"}'),
  apagadaAusencia: nueva('DESH · M4 · Clasificación de ausencias (DD-13) apagada en 8080', 'POST', '{{baseUrl}}/v1/docente/convocatorias/{{convocatoriaId}}/ausencia', H('tokenDocente'), RUTA_APAGADA, [requiere('baseUrl', 'convocatoriaId', 'tokenDocente')], '{"tipo": "Justificada"}'),
};

// ---------- F2 · registrar o identificar al estudiante ----------
function registrarOIdentificar(it, token) {
  const pruebas = exec(it, 'test').filter((l) => !/^if\(pm\.response\.code>=400/.test(l));
  setScript(it, 'test', [
    'if (pm.response.code === 409) {',
    '  pm.test("Correo ya registrado: 409 DUPLICATE_EMAIL (se identifica la cuenta existente)", () => pm.expect(pm.response.json().code).to.eql("DUPLICATE_EMAIL"));',
    '  const correo = String(pm.environment.get("correoAlta")).trim().toLowerCase();',
    `  const r = await pm.sendRequest({ url: pm.environment.get("baseUrl") + "/v1/personal/estudiantes?q=" + encodeURIComponent(correo), method: "GET", header: { Authorization: "Bearer " + pm.environment.get("${token}"), Origin: pm.environment.get("origen") } });`,
    '  const e = ((r.json() || {}).items || []).find((i) => String(i.correo).toLowerCase() === correo);',
    '  pm.test("Estudiante existente identificado por búsqueda", () => { pm.expect(r.code).to.eql(200); pm.expect(e, "no aparece en GET /v1/personal/estudiantes").to.be.an("object"); pm.expect(e.idEstudiante).to.be.a("string").and.not.empty; });',
    '  if (e) for (const k of ["idEstudianteCreado", "idEstudiante", "estudianteId"]) pm.environment.set(k, e.idEstudiante);',
    '  if (e) pm.environment.set("correoEstudiante", e.correo);',
    '  if (e) pm.environment.set("nombreAlta", e.nombre); // se conserva el nombre ya registrado',
    '  if (!e) pm.execution.setNextRequest(null);',
    '} else {',
    ...pruebas.map((l) => '  ' + l),
    '  if (pm.response.code >= 400) pm.execution.setNextRequest(null);',
    '}',
  ]);
  return it;
}

// ---------- F3 · paso 15 en dos tiempos ----------
function marcarAuxiliar(it) { // ACT-03: recuerda a qué caso pertenece la auxiliar
  setScript(it, 'test', [...exec(it, 'test'), 'if (pm.response.code === 201) pm.environment.set("preguntaAuxCaso", pm.environment.get("idCaso"));']);
  return it;
}
function liberarAuxiliar(it) { // ACT-06: la auxiliar ya no bloquea la publicación
  setScript(it, 'test', [...exec(it, 'test'), 'if (pm.response.code === 200) pm.environment.unset("preguntaAuxCaso");']);
  return it;
}
function guardiaPublicacion(it) {
  setScript(it, 'prerequest', [
    'if (pm.environment.get("preguntaAuxCaso") && pm.environment.get("preguntaAuxCaso") === pm.environment.get("idCaso")) throw Error("La pregunta auxiliar de ACT-03 sigue sin opciones: ejecuta antes ACT-06. Publicar así devuelve 409 INVALID_QUESTION, que es un rechazo legítimo.");',
    ...exec(it, 'prerequest'),
  ]);
  return it;
}
function publicacionInvalida() {
  const it = tomar('15 · Publicar caso validado');
  usados.delete('15 · Publicar caso validado');
  it.name = 'NEG · Publicar con la pregunta auxiliar sin opciones';
  setScript(it, 'test', [
    'pm.test("HTTP 409", () => pm.response.to.have.status(409));',
    'pm.test("Código INVALID_QUESTION (rechazo legítimo: la pregunta no tiene opciones)", () => pm.expect(pm.response.json().code).to.eql("INVALID_QUESTION"));',
    'pm.test("El caso sigue en Borrador", () => pm.expect(JSON.stringify(pm.response.json())).to.not.include("PUBLICADO"));',
  ]);
  setScript(it, 'prerequest', [requiere('baseUrl', 'idCaso', 'etag', 'tokenDocente', 'preguntaAux')]);
  return it;
}

// ---------- Metadatos para las descripciones ----------
const RF = [
  [/autenticar|cerrar-sesion|personal\/me|contraseña|sin token|token inválido/i, 'RF-02'],
  [/admin\/(docentes|usuarios|roles|permisos)|CREAR_CASO/i, 'RF-03'],
  [/personal\/estudiantes/i, 'RF-04'],
  [/acceso-estudiante|estudiantes\/me|estudiantes\/convocatorias/i, 'RF-01'],
  [/recuperacion-valores/i, 'RF-17'],
  [/rubrica/i, 'RF-08'],
  [/opciones/i, 'RF-07'],
  [/preguntas/i, 'RF-06'],
  [/publicar/i, 'RF-09'],
  [/\/v1\/casos/i, 'RF-05'],
  [/convocatorias/i, 'RF-04 / RF-21'],
  [/estado/i, 'RF-19'],
  [/m4\/sesiones/i, 'RF-18'],
  [/repeticion|Repetición/i, 'RF-25'],
  [/respuestas|completitud/i, 'RF-11'],
  [/fase|narrativa|cuestionario|contenido/i, 'RF-10'],
  [/intentos/i, 'RF-12'],
  [/retroalimentacion/i, 'RF-26'],
  [/liberacion|calificacion/i, 'RF-14'],
  [/evaluacion/i, 'RF-13'],
  [/reporte-participacion/i, 'RF-16'],
  [/participaciones/i, 'RF-15'],
  [/ausencia/i, 'RF-24'],
  [/retiro/i, 'RF-21'],
];
const rfDe = (it) => { const s = it.request.method + ' ' + urlDe(it) + ' ' + it.name; const m = RF.find(([r]) => r.test(s)); return m ? m[1] : '—'; };
const MODULO = [[/\/m4\/|convocatorias\/.*\/(retiro|ausencia)/, 'M4'], [/evaluacion|retroalimentacion|calificacion|participaciones\/.*\/(?!repeticion)/, 'M6'], [/reporte-participacion/, 'M7'], [/\/v1\/estudiantes\/(sesiones|intentos)|repeticion/, 'M5'], [/\/v1\/casos/, 'M3'], [/participaciones$/, 'M4/M6'], [/./, 'M1']];
const moduloDe = (it) => { if (/\/health/.test(urlDe(it))) return 'APP'; if (/reporte-participacion/.test(urlDe(it))) return 'M7'; return MODULO.find(([r]) => r.test(urlDe(it)))[1]; };
const tipoDe = (it) => (it.name.startsWith('DESH') ? 'Funcionalidad deshabilitada (resultado esperado)' : esperado(it).some((c) => Number(c) >= 400) ? 'Negativa (el rechazo es el resultado correcto)' : 'Positiva');
function esperado(it) {
  const t = exec(it, 'test').join('\n');
  const c = [...t.matchAll(/HTTP (\d{3})/g)].map((m) => m[1]);
  const uno = t.match(/oneOf\(\[([\d, ]+)\]\)/); if (uno) c.push(...uno[1].split(',').map((s) => s.trim()));
  if (/to\.eql\(b\.reanudado \? 200 : 201\)/.test(t)) c.push('201', '200');
  return [...new Set(c)];
}
const aserciones = (it) => [...exec(it, 'test').join('\n').matchAll(/pm\.test\(\s*"([^"]+)"/g)].map((m) => m[1]);
const leidas = (it) => {
  const txt = JSON.stringify(it.request) + exec(it, 'prerequest').join('\n');
  const v = new Set([...txt.matchAll(/\{\{(\w+)\}\}/g)].map((m) => m[1]));
  for (const m of exec(it, 'prerequest').join('\n').matchAll(/faltan\w*=\[([^\]]*)\]/g)) for (const k of m[1].matchAll(/"(\w+)"/g)) v.add(k[1]);
  for (const m of exec(it, 'prerequest').join('\n').matchAll(/required = \[([^\]]*)\]/g)) for (const k of m[1].matchAll(/"(\w+)"/g)) v.add(k[1]);
  return [...v].filter((k) => !k.startsWith('$'));
};
const guardadas = (it) => [...new Set([...(exec(it, 'test').join('\n') + exec(it, 'prerequest').join('\n')).matchAll(/(?:environment|variables|collectionVariables)\.set\(\s*"(\w+)"/g)].map((m) => m[1]))];

const OBJETIVO = {
  'Verificar API y ambiente': 'Comprobar que el backend de 8080 responde y que el ambiente activo es PRISALY-LOCAL-8080.',
  '01 · Autenticar administrador': 'Obtener el token del administrador (guarda tokenAdmin).',
  '02 · Consultar la identidad del administrador': 'Comprobar la identidad del token y guardar idAdmin.',
  '05 · Crear docente con contraseña de prueba': 'Crear un docente nuevo con correo sintético @prisaly.invalid y la contraseña de prueba de passwordDocenteNuevo (no envía correo).',
  '06 · Asignar varios permisos al docente': 'Asignar al docente los permisos individuales que el recorrido necesita (DM1-03).',
  '08 · Crear estudiante y guardar destinatario': 'Registrar al estudiante de prueba (correoAlta). Si ya existe, 409 DUPLICATE_EMAIL y se identifica por búsqueda.',
  '01 · Iniciar sesión correctamente': 'Autenticar al docente creado (guarda tokenDocente).',
  '04 · Crear caso en Borrador': 'Crear el caso académico de prueba en estado Borrador.',
  '05 · Consultar caso propio': 'Leer el caso para obtener el ETag que exigen las ediciones (If-Match).',
  '15 · Publicar caso validado': 'Publicar el caso completo. Requiere que ACT-06 haya eliminado la pregunta auxiliar.',
  'NEG · Publicar con la pregunta auxiliar sin opciones': 'Demostrar que M3 rechaza publicar un caso con una pregunta sin opciones (409 INVALID_QUESTION).',
  '19 · M7 · Convocar al estudiante y encolar su notificación': 'Convocar al estudiante; M7 encola el correo de convocatoria (Gmail real hacia correoAlta).',
  '21 · Iniciar la sesión académica': 'Pasar la sesión a EnCurso; sin este paso M5-01 responde 403 INICIO_NO_AUTORIZADO.',
  '01 · Solicitar código por correo': 'Pedir el código de acceso de 8 caracteres; llega por correo a correoAlta (vale 5 minutos, un solo uso).',
  '02 · M7 · Validar el código recibido por correo': 'PAUSA MANUAL: escribe en la variable codigo el código del correo y envía. Emite la cookie prisaly_estudiante.',
  'M5-01 · Iniciar o reanudar intento': 'Iniciar el intento en la sesión convocada (201) o reanudarlo (200). Guarda idIntento.',
  'M6-02 · Evaluar intento': 'Evaluar el intento finalizado con la rúbrica del caso; la nota queda privada.',
  'M6-06 · Liberar calificación': 'Liberar la calificación para que el estudiante la vea.',
  'Descargar reporte de participación': 'Descargar el reporte CSV de participación de la sesión (M7, RF-16).',
};
const PRECOND = {
  M1: 'Token de administrador vigente (carpeta 00).',
  M3: 'Docente autenticado (tokenDocente) con permisos de casos; ejecutar en orden: cada paso deja el ETag que usa el siguiente.',
  M4: 'Caso publicado (02) y estudiante identificado (01).',
  M5: 'Sesión EnCurso con el estudiante convocado y cookie prisaly_estudiante vigente.',
  M6: 'Intento finalizado (04) y docente autenticado.',
  M7: 'Sesión con participación evaluada.',
  'M4/M6': 'Intento finalizado y docente autenticado.',
  APP: 'Ambiente PRISALY-LOCAL-8080 seleccionado.',
};
function describir(it, carpeta, siguiente, original) {
  const esp = esperado(it);
  const lineas = [
    `**Objetivo:** ${OBJETIVO[original] || OBJETIVO[it.name] || original.replace(/^[\w-]+ · /, '')}.`.replace('..', '.'),
    `**Módulo:** ${moduloDe(it)} · **Requisito funcional:** ${rfDe(it)} · **Tipo:** ${tipoDe(it)}`,
    `**Precondiciones:** ${PRECOND[moduloDe(it)] || 'Ejecutar antes las solicitudes anteriores de la carpeta.'}`,
    `**Variables requeridas:** ${leidas(it).map((v) => '`' + v + '`').join(', ') || '—'}`,
    `**Variables que guarda:** ${guardadas(it).map((v) => '`' + v + '`').join(', ') || '—'}`,
    `**HTTP esperado:** ${esp.join(' / ') || 'ver aserciones'}`,
    `**Aserciones:** ${aserciones(it).map((a) => '«' + a + '»').join('; ') || '—'}`,
    `**Siguiente:** ${siguiente ? '«' + siguiente + '»' : 'fin de la carpeta ' + carpeta}`,
  ];
  if (original !== it.name.replace(/^\d\d\.\d\d[a-z]? · /, '')) lineas.push(`**Origen:** «${original}» (colección de demostración validada).`);
  it.request.description = lineas.join('\n\n');
}

// ---------- F5 · carpetas ----------
const T = (n) => adaptarPerfil(tomar(n));
const carpetas = [
  ['00 — Preparación y autenticación', 'Comprueba el ambiente y autentica al administrador.', [
    T('Verificar API y ambiente'), T('01 · Autenticar administrador'), T('02 · Consultar la identidad del administrador')]],
  ['01 — M1: Identidad y acceso', 'Docente de prueba, permisos individuales, estudiante de prueba y sesión del docente.', [
    T('03 · Consultar roles'), T('04 · Consultar permisos (catálogo DM1-03)'), T('05 · Crear docente con contraseña de prueba'),
    T('06 · Asignar varios permisos al docente'), T('07 · Consultar permisos del docente nuevo'),
    registrarOIdentificar(T('08 · Crear estudiante y guardar destinatario'), 'tokenAdmin'),
    T('01 · Iniciar sesión correctamente'), T('02 · Consultar mi identidad'),
    registrarOIdentificar(T('03 · Crear estudiante y guardar destinatario'), 'accessToken'),
    T('Alta independiente con el segundo perfil'), T('ACT-01 · Buscar al estudiante dado de alta'),
    T('PN-16 · Correo estudiantil duplicado'), T('Alta estudiantil con correo inválido'), T('Alta estudiantil sin identidad de personal')]],
  ['02 — M3: Gestión de casos académicos', 'Caso, escenario, preguntas, opciones con explicación, rúbrica, publicación y guion narrativo. ACT-03 a ACT-06 en el orden que evita dejar preguntas incompletas.', [
    T('04 · Crear caso en Borrador'), T('05 · Consultar caso propio'), T('PN-07 · Publicar borrador incompleto'), T('PN-08 · Programar un borrador'),
    T('06 · Editar título e historia'), T('M3-B-14 | Rechazar ETag obsoleto'), T('07 · Consultar caso editado'),
    T('08 · Agregar escenario'), T('09 · Agregar pregunta al escenario'),
    T('10 · Agregar opción correcta con explicación'), T('11 · Agregar opción incorrecta con explicación'),
    marcarAuxiliar(T('ACT-03 · Crear pregunta auxiliar')), T('ACT-04 · Editar pregunta'), T('ACT-05 · Reordenar preguntas'),
    T('ACT-07 · Crear opción auxiliar'), T('ACT-08 · Editar opción'), T('ACT-09 · Reordenar opciones'), T('ACT-10 · Eliminar opción auxiliar'),
    T('12 · Guardar rúbrica con criterio y pregunta asociada'), T('13 · Consultar rúbrica'),
    publicacionInvalida(), liberarAuxiliar(T('ACT-06 · Eliminar pregunta auxiliar')), T('14 · Consultar contenido completo'),
    guardiaPublicacion(T('15 · Publicar caso validado')),
    T('ACT-14 · Consultar si la rúbrica admite recuperación'), T('ACT-15 · Rechazar recuperación sobre rúbrica completa'),
    T('M3-B-36 | Rechazar edición de un caso publicado'), T('M3-B-10 | Caso inexistente'),
    T('Guardar narrativa del caso'), T('Recuperar borrador del Case Builder'), T('Publicar narrativa para el simulador'), T('Listar mis casos publicados')]],
  ['03 — M4: Programación y convocatorias', 'Sesión académica, convocatoria (envía un correo real a correoAlta) e inicio de la sesión.', [
    T('16 · Crear sesión'), T('PM4-11 | Rechazar fechas invertidas'), T('Rechazar duración negativa'), T('17 · Consultar sesión'), T('18 · Actualizar sesión'),
    T('19 · M7 · Convocar al estudiante y encolar su notificación'), T('20 · Listar convocatorias'), T('Convocatoria duplicada'), T('21 · Iniciar la sesión académica')]],
  ['04 — M5: Participación e intentos', 'Acceso del estudiante por código (pausa manual), intento, fases, contenido, respuestas y finalización.', [
    T('01 · Solicitar código por correo'), T('02 · M7 · Validar el código recibido por correo'), T('03 · Consultar mis convocatorias'),
    T('ACT-02 · Consultar mi perfil estudiantil'), T('Credencial estudiantil ante el alta de personal'),
    T('M5-01 · Iniciar o reanudar intento'), T('ACT-11 · Ver intento propio EnCurso'), T('ACT-12 · Consultar expediente del intento'),
    T('Reanudar conserva el intento'), T('Consultar el intento propio'), T('Recuperar fase de exploración'), T('Recuperar narrativa del intento'),
    T('Avanzar al cuestionario'), T('Recuperar contenido autorizado'), T('M5-07 · Registrar respuesta'), T('PN-12 · Revisión obsoleta'),
    T('M5-08 · Actualizar respuesta con revisión persistida'), T('Consultar completitud'), T('M5-10 · Finalizar intento'),
    T('ACT-13 · Ver intento propio Finalizado'), T('Repetición sin autorización')]],
  ['05 — M6: Evaluación y calificaciones', 'Evaluación con la rúbrica, nota privada, retroalimentación, liberación y consulta del estudiante. Errores de /v1/evaluacion con contrato M6-55 (codigo/mensaje).', [
    T('M6-02 · Evaluar intento'), T('M6-03 · Consultar evaluación directa'), extra.m6Existente, extra.m6Inexistente,
    T('PN-14 · Calificación todavía privada'), T('Localizar participación del estudiante convocado'), T('Registrar retroalimentación docente'),
    clone(extra.retroDocente), T('M6-06 · Liberar calificación'), T('Repetir liberación conserva la nota'),
    T('M6-07 · Consultar calificación estudiantil'), clone(extra.retroEstudiante)]],
  ['06 — M7: Notificaciones y reportes', 'Reporte CSV de participación. La entrega de correos de M7 se comprueba en el buzón de correoAlta (convocatoria y código); M7 no tiene API propia de consulta.', [
    T('Descargar reporte de participación')]],
  ['07 — Pruebas negativas', 'Rechazos esperados (400/401/403/404/409) y funcionalidades apagadas en 8080. Una respuesta de error aquí es un resultado satisfactorio cuando coincide con lo esperado.', [
    T('Rechazar consulta sin token'), T('Rechazar token inválido'), T('01-02 | M1-POST-02 | Rechazar contraseña incorrecta'), T('Rechazar consulta de un docente'),
    T('Revocar CREAR_CASO al docente creado'), T('PN-06 · Creación sin CREAR_CASO'), T('Restituir CREAR_CASO al mismo docente'),
    extra.apagadaRepeticion, extra.apagadaRetiro, extra.apagadaAusencia,
    T('04 · Cerrar mi sesión'), T('Solicitar código al segundo estudiante'), T('Validar código del segundo estudiante'),
    T('PN-09 · Estudiante sin convocatoria'), T('PN-11 · Intento ajeno'), T('Calificación ajena'),
    T('Programar sesión para probar el cierre'), T('Convocar segundo estudiante'), T('Iniciar sesión secundaria'), T('Cerrar sesión secundaria'),
    T('PN-10 · Primer intento tras cierre académico'),
    T('22 · Finalizar la sesión académica'), T('PN-17 · Reabrir una sesión finalizada'), T('Cerrar sesión del segundo estudiante'),
    T('PN-18 · Sesión estudiantil cerrada'), T('23 · Cerrar sesión'), T('09 · Cerrar sesión')]],
];

// ---------- F6 · recorrido integrado de 27 pasos ----------
const R = (paso, nombre, it) => { const x = adaptarPerfil(clone(it || porNombre.get(nombre))); if (!it && !porNombre.get(nombre)) throw new Error(nombre); x.__paso = paso; x.__original = nombre || x.name; return x; };
const pub15 = guardiaPublicacion(adaptarPerfil(clone(porNombre.get('15 · Publicar caso validado'))));
const recorrido = [
  R('01', '01 · Autenticar administrador'),
  R('02', '05 · Crear docente con contraseña de prueba'),
  R('03a', '04 · Consultar permisos (catálogo DM1-03)'),
  R('03b', '06 · Asignar varios permisos al docente'),
  R('03c', '07 · Consultar permisos del docente nuevo'),
  R('04', '08 · Crear estudiante y guardar destinatario', registrarOIdentificar(adaptarPerfil(clone(porNombre.get('08 · Crear estudiante y guardar destinatario'))), 'tokenAdmin')),
  R('05', '01 · Iniciar sesión correctamente'),
  R('06a', '04 · Crear caso en Borrador'),
  R('06b', '05 · Consultar caso propio'),
  R('07', '08 · Agregar escenario'),
  R('08', '09 · Agregar pregunta al escenario'),
  R('09', '10 · Agregar opción correcta con explicación'),
  R('10', '11 · Agregar opción incorrecta con explicación'),
  R('11a', '12 · Guardar rúbrica con criterio y pregunta asociada'),
  R('11b', '13 · Consultar rúbrica'),
  R('12a', '15 · Publicar caso validado', pub15),
  R('12b', 'Guardar narrativa del caso'),
  R('12c', 'Publicar narrativa para el simulador'),
  R('13', '16 · Crear sesión'),
  R('14', '19 · M7 · Convocar al estudiante y encolar su notificación'),
  R('15', '21 · Iniciar la sesión académica'),
  R('16', '01 · Solicitar código por correo'),
  R('17', '02 · M7 · Validar el código recibido por correo'),
  R('18', '03 · Consultar mis convocatorias'),
  R('19', 'M5-01 · Iniciar o reanudar intento'),
  R('20a', 'Recuperar narrativa del intento'),
  R('20b', 'Avanzar al cuestionario'),
  R('20c', 'Recuperar contenido autorizado'),
  R('21', 'M5-07 · Registrar respuesta'),
  R('22', 'M5-10 · Finalizar intento'),
  R('23a', 'M6-02 · Evaluar intento'),
  R('23b', 'M6-03 · Consultar evaluación directa'),
  R('23c', 'Localizar participación del estudiante convocado'),
  R('23d', 'Registrar retroalimentación docente'),
  R('24', 'M6-06 · Liberar calificación'),
  R('25', 'M6-07 · Consultar calificación estudiantil'),
  R('26a', null, clone(extra.retroEstudiante)),
  R('26b', null, clone(extra.retroDocente)),
  R('27', 'Descargar reporte de participación'),
];

// ---------- Ensamblado ----------
const salida = {
  info: {
    name: 'PRISALY · Pruebas funcionales finales (backend local 8080)',
    schema: 'https://schema.getpostman.com/json/collection/v2.1.0/collection.json',
    description: [
      'DC-POSTMAN-CIERRE-01. Pruebas funcionales de PRISALY contra http://localhost:8080/api, con el ambiente PRISALY-LOCAL-8080.',
      '',
      'Dos formas de uso (ver GUIA-PRUEBAS-MANUALES-POSTMAN.md):',
      '- Por módulos: carpetas 00 a 07, en orden.',
      '- Recorrido integrado: carpeta 08 sola (27 pasos; autentica y crea sus propios datos).',
      '',
      'Prefijos: «NEG ·» = prueba negativa (el rechazo es el resultado correcto); «DESH ·» = funcionalidad apagada en 8080 (404 de ruta, no es defecto).',
      'Generada por postman/pruebas-funcionales-final/build_final.mjs desde la colección de demostración validada. No contiene contraseñas ni tokens.',
    ].join('\n'),
  },
  event: [{ listen: 'prerequest', script: { type: 'text/javascript', exec: [
    'const permitidas=["http://localhost:8080/api","http://127.0.0.1:8080/api"];',
    'if (pm.environment.get("perfilQA")!=="LOCAL8080" || !permitidas.includes(pm.environment.get("baseUrl"))) { pm.execution.setNextRequest(null); throw Error("Selecciona el ambiente PRISALY-LOCAL-8080 (perfilQA=LOCAL8080 y baseUrl http://localhost:8080/api)"); }',
  ] } }],
  item: [],
};
carpetas.forEach(([nombre, desc, items], i) => {
  const pre = String(i).padStart(2, '0');
  items.forEach((it, j) => { it.__original = it.__original || it.name; it.name = `${pre}.${String(j + 1).padStart(2, '0')} · ${it.name}`; });
  items.forEach((it, j) => { describir(it, nombre, items[j + 1]?.name, it.__original); delete it.__original; });
  salida.item.push({ name: nombre, description: desc, item: items });
});
recorrido.forEach((it) => { it.name = `08.${it.__paso} · Paso ${it.__paso} · ${it.name}`; });
recorrido.forEach((it, j) => { describir(it, '08', recorrido[j + 1]?.name, it.__original); delete it.__paso; delete it.__original; });
salida.item.push({ name: '08 — Recorrido funcional integrado', description: 'Secuencia de 27 pasos de la sustentación (administrador → docente → estudiante → evaluación → reporte). Autónoma: empieza autenticando de nuevo. Pausa manual en el paso 17 (código del correo).', item: recorrido });

// ---------- Comprobaciones estáticas ----------
const excluidas = new Set(['Comprobar entrega de convocatoria en Mailpit']); // buzón local inexistente en 8080 (Gmail real)
const sinUsar = [...porNombre.keys()].filter((k) => !usados.has(k) && !excluidas.has(k));
if (sinUsar.length) throw new Error('Solicitudes de la fuente sin ubicar: ' + sinUsar.join(' | '));
const ENTRADA = ['baseUrl', 'origen', 'perfilQA', 'adminEmail', 'adminPassword', 'passwordDocenteNuevo', 'correoAlta', 'nombreAlta', 'altaEstudiantePor', 'codigo', 'correoAlternoDemo', 'puertoBuzon'];
function revisar(items, etiqueta, previas = new Set(ENTRADA)) {
  const avisos = [];
  for (const it of items) {
    for (const m of exec(it, 'prerequest').join('\n').matchAll(/(?:environment|variables|collectionVariables)\.set\(\s*"(\w+)"/g)) previas.add(m[1]);
    for (const v of leidas(it)) if (!previas.has(v)) avisos.push(`${it.name}: lee ${v} sin productor previo`);
    for (const v of guardadas(it)) previas.add(v);
  }
  return avisos.map((a) => `[${etiqueta}] ${a}`);
}
const todas = salida.item.slice(0, 8).flatMap((c) => c.item);
const avisos = [...revisar(todas, '00-07'), ...revisar(recorrido, '08')];
const total = salida.item.reduce((a, c) => a + c.item.length, 0);
fs.writeFileSync(path.join(dir, 'PRISALY-PRUEBAS-FUNCIONALES-FINAL.postman_collection.json'), JSON.stringify(salida, null, 2) + '\n');

// ---------- Ambiente ----------
const v = (key, value = '', type = 'default') => ({ key, value, type, enabled: true });
const generadas = [...new Set([...todas, ...recorrido].flatMap(guardadas))].filter((k) => !ENTRADA.includes(k)).sort();
const ambiente = {
  name: 'PRISALY-LOCAL-8080',
  values: [
    v('baseUrl', 'http://localhost:8080/api'), v('origen', 'http://localhost:4200'), v('perfilQA', 'LOCAL8080'),
    v('adminEmail', 'administrador.dc106@prisaly.test'), v('adminPassword', '', 'secret'),
    v('passwordDocenteNuevo', '', 'secret'), v('altaEstudiantePor', 'administrador'), v('nombreAlta', 'Estudiante de prueba PRISALY'),
    v('correoAlta', ''), v('correoAlternoDemo', ''), v('codigo', '', 'secret'), v('puertoBuzon', ''),
    ...generadas.map((k) => v(k, k === 'idsPermisosAsignados' ? '[]' : '', /token/i.test(k) || /password/i.test(k) ? 'secret' : 'default')),
  ],
  _postman_variable_scope: 'environment',
};
fs.writeFileSync(path.join(dir, 'PRISALY-LOCAL-8080.postman_environment.json'), JSON.stringify(ambiente, null, 2) + '\n');
console.log(`Colección: ${total} solicitudes en ${salida.item.length} carpetas (00-07: ${todas.length}; 08: ${recorrido.length}).`);
console.log(`Ambiente: ${ambiente.values.length} variables.`);
console.log(avisos.length ? 'Avisos de dependencias:\n' + avisos.join('\n') : 'Dependencias: sin avisos.');
