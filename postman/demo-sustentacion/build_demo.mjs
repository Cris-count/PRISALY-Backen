// DC-CIERRE-VALIDACION-INTEGRAL-01 · Genera la colección de demostración integral a partir de la colección QA "A"
// (PRISALY_QA_POSTMAN_CIERRE_20261202/colecciones/A.postman_collection.json), sin modificar el original.
// Uso (desde PRISALY-Backen):  node postman/demo-sustentacion/build_demo.mjs
//
// Transformaciones (todas de la colección, ninguna del contrato HTTP ni de los resultados esperados):
//  T1  Guardia de ambiente: además del perfil A (18082/Mailpit 18182) admite DEMO (backend local 8080, correo real)
//      y CLON (18090/Mailpit 55825, ensayo sobre la copia de la base). Cualquier otra combinación se rechaza.
//  T2  Lectura automática del código: solo con un buzón Mailpit del mapa anterior. En DEMO el código se escribe a mano
//      en la variable `codigo` (llega al correo real del estudiante); si falta, el Runner se detiene con un aviso claro.
//  T3  "Comprobar entrega de convocatoria en Mailpit" se omite cuando el perfil no tiene buzón local (DEMO).
//  T4  "02 · Consultar la identidad del administrador" guarda idAdmin desde `userId` (contrato vigente de /me);
//      la aserción existente fallaba porque ningún script asignaba la variable.
//  T5  Segundo estudiante: en DEMO usa `correoAlternoDemo` (un buzón real). Si no se define, el bloque del segundo
//      estudiante se omite para no enviar correos reales a direcciones sintéticas.
//  T6  Puntos de pausa: en DEMO los pasos que necesitan un código manual quedan al inicio de una carpeta propia,
//      para reanudar el Runner desde ella.
import fs from 'node:fs';
import path from 'node:path';

const raiz = path.resolve(path.dirname(new URL(import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, '$1')), '../..');
const origen = path.join(raiz, 'PRISALY_QA_POSTMAN_CIERRE_20261202/colecciones/A.postman_collection.json');
const destino = path.join(raiz, 'postman/demo-sustentacion/PRISALY-Demo-Integral.postman_collection.json');
const c = JSON.parse(fs.readFileSync(origen, 'utf8'));

const PERFILES = `const PERFILES={A:{api:["http://127.0.0.1:18082/api"],buzon:"18182"},CLON:{api:["http://127.0.0.1:18090/api"],buzon:"55825"},DEMO:{api:["http://localhost:8080/api","http://127.0.0.1:8080/api"],buzon:""}};`;
const cambios = [];
const reemplazar = (scripts, de, a, etiqueta) => {
  let n = 0;
  for (const s of scripts) s.exec = s.exec.map(l => { if (l.includes(de)) { n++; return l.split(de).join(a); } return l; });
  if (!n) throw new Error('No se aplicó ' + etiqueta);
  cambios.push(etiqueta + ' ×' + n);
};
const todos = [];
(function recorrer(items) { for (const i of items) { if (i.item) recorrer(i.item); else todos.push(i); } })(c.item);
const scriptsDe = (i, tipo) => (i.event || []).filter(e => e.listen === tipo).map(e => e.script);
const buscar = nombre => { const i = todos.find(x => x.name === nombre); if (!i) throw new Error('Falta ' + nombre); return i; };

// T1
c.info.name = 'PRISALY · Demostración integral (DC-CIERRE-VALIDACION-INTEGRAL-01)';
c.info.description = 'Derivada de la colección QA "A" por postman/demo-sustentacion/build_demo.mjs. Ver GUIA-EJECUCION-POSTMAN.md.';
for (const e of c.event.filter(e => e.listen === 'prerequest')) {
  e.script.exec = [PERFILES + ' const perfil=pm.environment.get("perfilQA"); const p=PERFILES[perfil]; if(!p || !p.api.includes(pm.environment.get("baseUrl"))) { pm.execution.setNextRequest(null); throw Error("Perfil o baseUrl no admitidos: usa el ambiente PRISALY-Demo-8080 (perfilQA=DEMO)"); }'];
  cambios.push('T1 guardia de ambiente');
}
// T2
const mapaViejo = '({"http://127.0.0.1:18082/api":"18182","http://127.0.0.1:18083/api":"18183"}[api]===String(puerto))';
const mapaNuevo = '({"http://127.0.0.1:18082/api":"18182","http://127.0.0.1:18090/api":"55825"}[api]===String(puerto))';
for (const n of ['02 · M7 · Validar el código recibido por correo', 'Validar código del segundo estudiante']) {
  const pre = scriptsDe(buscar(n), 'prerequest');
  reemplazar(pre, mapaViejo, mapaNuevo, 'T2 mapa de buzones en ' + n);
  pre[0].exec.unshift('if(!pm.environment.get("puertoBuzon") && !String(pm.environment.get("codigo")??"").trim()){ pm.execution.setNextRequest(null); throw Error("Escribe en la variable codigo el código recibido por correo y reanuda el Runner desde esta carpeta"); }');
}
for (const n of ['01 · Solicitar código por correo', 'Solicitar código al segundo estudiante'])
  reemplazar(scriptsDe(buscar(n), 'prerequest'), '["18182","18183"].includes(p)', '["18182","55825"].includes(p)', 'T2 buzón previo en ' + n);
// T3
{
  const pre = scriptsDe(buscar('Comprobar entrega de convocatoria en Mailpit'), 'prerequest')[0];
  pre.exec.unshift('if(!pm.environment.get("puertoBuzon")){ console.log("Perfil sin buzón local: compruebe la convocatoria en el correo del estudiante"); pm.execution.skipRequest(); }');
  cambios.push('T3 omitir Mailpit sin buzón');
}
// T4
reemplazar(scriptsDe(buscar('02 · Consultar la identidad del administrador'), 'test'),
  'pm.test("idAdmin recuperado"', 'if (pm.response.code === 200 && pm.response.json().userId) pm.environment.set("idAdmin", pm.response.json().userId);\npm.test("idAdmin recuperado"', 'T4 idAdmin desde userId');
// T5
const SEGUNDO = ['Alta independiente con el segundo perfil', 'Solicitar código al segundo estudiante', 'Validar código del segundo estudiante',
  'PN-09 · Estudiante sin convocatoria', 'PN-11 · Intento ajeno', 'Calificación ajena', 'Convocar segundo estudiante',
  'Iniciar sesión secundaria', 'Cerrar sesión secundaria', 'PN-10 · Primer intento tras cierre académico', 'Cerrar sesión del segundo estudiante',
  'Programar sesión para probar el cierre'];
const sinSegundo = 'if(pm.environment.get("perfilQA")==="DEMO" && !String(pm.environment.get("correoAlternoDemo")??"").trim()){ console.log("DEMO sin correoAlternoDemo: bloque del segundo estudiante omitido"); pm.execution.skipRequest(); }';
for (const n of SEGUNDO) { const pre = scriptsDe(buscar(n), 'prerequest'); if (!pre.length) { buscar(n).event.push({listen: 'prerequest', script: {type: 'text/javascript', exec: []}}); pre.push(scriptsDe(buscar(n), 'prerequest')[0]); } pre[0].exec.unshift(sinSegundo); }
cambios.push('T5 guardia del segundo estudiante ×' + SEGUNDO.length);
reemplazar(scriptsDe(buscar('Alta independiente con el segundo perfil'), 'prerequest'),
  'pm.environment.set("correoAlterno","qa."+pm.variables.replaceIn("{{$guid}}")+"@prisaly.test");',
  'pm.environment.set("correoAlterno", pm.environment.get("perfilQA")==="DEMO" ? pm.environment.get("correoAlternoDemo") : "qa."+pm.variables.replaceIn("{{$guid}}")+"@prisaly.test");', 'T5 correo alterno');
// T6: dividir carpetas en los puntos de pausa
const dividir = (carpeta, primeraDeB, nombreA, nombreB) => {
  const idx = c.item.findIndex(f => f.name === carpeta); const f = c.item[idx];
  const k = f.item.findIndex(i => i.name === primeraDeB); if (k < 1) throw new Error('No se pudo dividir ' + carpeta);
  c.item.splice(idx, 1, {...f, name: nombreA, item: f.item.slice(0, k)}, {...f, name: nombreB, item: f.item.slice(k)});
  cambios.push('T6 ' + carpeta + ' → ' + nombreA + ' | ' + nombreB);
};
dividir('05 · Estudiante y entrega de correos', '02 · M7 · Validar el código recibido por correo', '05a · Estudiante · Solicitar código', '05b · Estudiante · Validar código (pausa DEMO) y consultar');
dividir('08 · Autenticación y autorización', 'Validar código del segundo estudiante', '08a · Autenticación y autorización', '08b · Segundo estudiante · Validar código (pausa DEMO) y negativas');

fs.writeFileSync(destino, JSON.stringify(c, null, 2) + '\n');
console.log('Colección escrita en', path.relative(raiz, destino));
for (const x of cambios) console.log(' -', x);
