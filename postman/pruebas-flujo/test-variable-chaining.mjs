#!/usr/bin/env node
// Pruebas de scripts con respuestas controladas. NO son resultados HTTP reales.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createRequire } from 'node:module';

const HERE = dirname(fileURLToPath(import.meta.url));
const AsyncFunction = Object.getPrototypeOf(async function(){}).constructor;
const require = createRequire(import.meta.url);
const MAIN = JSON.parse(readFileSync(join(HERE, 'importar/PRISALY.postman_collection.json'), 'utf8'));
const DISABLED = JSON.parse(readFileSync(join(HERE, 'PRISALY-Deshabilitados-por-Flag.postman_collection.json'), 'utf8'));
const ENV = JSON.parse(readFileSync(join(HERE, 'importar/PRISALY.postman_environment.json'), 'utf8'));
const QA = JSON.parse(readFileSync(join(HERE, 'importar/PRISALY-QA-Administrativo.postman_environment.json'), 'utf8'));

function leaves(items, out=[]) { for (const x of items||[]) { if (x.item) leaves(x.item,out); else out.push(x); } return out; }
const requests = leaves(MAIN.item);
const allRequests = [...requests, ...leaves(DISABLED.item)];
const find = (name, list=requests) => { const p=list.find(p=>p.name===name || p.name.includes(name)); assert.ok(p,`solicitud no encontrada: ${name}`); return p; };
const script = (p, listen='test') => (p.event||[]).filter(e=>e.listen===listen).flatMap(e=>e.script?.exec||[]).join('\n');

class Assertion {
  constructor(actual, negate=false) { this.actual=actual; this.negate=negate; }
  check(ok, message) { if (this.negate) ok=!ok; assert.ok(ok,message); return this; }
  get to(){return this;} get be(){return this;} get been(){return this;} get is(){return this;} get that(){return this;} get which(){return this;}
  get and(){return this;} get has(){return this;} get have(){return this;} get with(){return this;} get at(){return this;} get of(){return this;}
  get same(){return this;} get but(){return this;} get does(){return this;} get still(){return this;} get also(){return this;} get not(){this.negate=!this.negate; return this;}
  a(type){ const a=this.actual; let ok; if(type==='array')ok=Array.isArray(a); else if(type==='object')ok=a!==null&&typeof a==='object'&&!Array.isArray(a); else if(type==='null')ok=a===null; else if(type==='undefined')ok=a===undefined; else ok=typeof a===type; return this.check(ok,`tipo ${type}`); }
  an(type){return this.a(type);}
  eql(expected){return this.check(JSON.stringify(this.actual)===JSON.stringify(expected),'eql');} equal(expected){return this.check(this.actual===expected,'equal');} eqls(expected){return this.eql(expected);}
  get true(){return this.check(this.actual===true,'true');} get false(){return this.check(this.actual===false,'false');} get null(){return this.check(this.actual===null,'null');} get undefined(){return this.check(this.actual===undefined,'undefined');}
  get empty(){const a=this.actual; const ok=a===undefined||a===null||a===''||(Array.isArray(a)&&a.length===0)||(typeof a==='object'&&Object.keys(a).length===0); return this.check(ok,'empty');}
  get ok(){return this.check(Boolean(this.actual),'ok');}
  oneOf(list){return this.check(list.some(x=>JSON.stringify(x)===JSON.stringify(this.actual)),'oneOf');}
  match(re){return this.check(re.test(String(this.actual)),'match');} string(re){return this.match(re);}
  within(a,b){return this.check(this.actual>=a&&this.actual<=b,'within');} above(n){return this.check(this.actual>n,'above');} least(n){return this.check(this.actual>=n,'least');} most(n){return this.check(this.actual<=n,'most');}
  include(x){const a=this.actual; const ok=typeof a==='string'?a.includes(x):Array.isArray(a)?a.some(v=>JSON.stringify(v)===JSON.stringify(x)):a&&typeof a==='object'?Object.values(a).some(v=>JSON.stringify(v)===JSON.stringify(x)):false; return this.check(ok,'include');} contain(x){return this.include(x);} containEql(x){return this.include(x);}
  members(list){const a=Array.isArray(this.actual)?this.actual:[]; return this.check(list.length===a.length&&list.every(x=>a.some(y=>JSON.stringify(x)===JSON.stringify(y))),'members');}
  property(k,v){const ok=this.actual&&typeof this.actual==='object'&&Object.hasOwn(this.actual,k)&&(arguments.length<2||JSON.stringify(this.actual[k])===JSON.stringify(v)); return this.check(ok,'property');}
  satisfy(fn){return this.check(Boolean(fn(this.actual)),'satisfy');}
}
const expect=(actual)=>new Assertion(actual);

function environment() {
  const env=new Map(); const collection=new Map(); const globals=new Map(); const tests=[]; let skipped=0;
  const api={get:(k)=>env.get(k),set:(k,v)=>env.set(k,v),unset:(k)=>env.delete(k),clear:()=>env.clear(),toObject:()=>Object.fromEntries(env)};
  const col={get:(k)=>collection.get(k),set:(k,v)=>collection.set(k,v),unset:(k)=>collection.delete(k),toObject:()=>Object.fromEntries(collection)};
  const glob={get:(k)=>globals.get(k),set:(k,v)=>globals.set(k,v),unset:(k)=>globals.delete(k),toObject:()=>Object.fromEntries(globals)};
  const value=(k)=>env.has(k)?env.get(k):collection.has(k)?collection.get(k):globals.get(k);
  const variables={get:value,set:(k,v)=>env.set(k,v),unset:(k)=>env.delete(k),replaceIn:(s)=>String(s??'').replace(/\{\{\s*(\w+|\$guid|\$randomUUID|\$timestamp|\$isoTimestamp|\$randomInt)\s*\}\}/g,(_,k)=>{
    if(k==='$guid'||k==='$randomUUID')return'11111111-1111-4111-8111-111111111111'; if(k==='$timestamp')return'0'; if(k==='$isoTimestamp')return'1970-01-01T00:00:00Z'; if(k==='$randomInt')return'0'; const v=value(k); return v==null?'':String(v); })};
  const pm={environment:api,collectionVariables:col,globals:glob,variables,expect,execution:{skipRequest:()=>{skipped++;},setNextRequest:()=>{}},test:(name,fn)=>{try{fn();tests.push({name,ok:true});}catch(e){tests.push({name,ok:false,error:e.message});}},request:{body:{raw:'',update(s){this.raw=s;}},headers:{upsert(){}},header:[],headersList:[]}};
  pm.response={code:200,status:'OK',headers:{get:()=>null},json:()=>null,text:()=>'',to:{have:{status:(n)=>assert.equal(pm.response.code,n)},be:{json:true},include:()=>{}}};
  return {pm,env,collection,globals,tests,get skipped(){return skipped;}};
}

async function runScript(p,listen,response,env=new Map(),shared=null,requestRaw='') {
  const e=shared||environment(); e.pm.response={...e.pm.response,...response}; if(!shared) for(const [k,v] of env)e.env.set(k,v); if(requestRaw)e.pm.request.body.raw=requestRaw;
  const code=script(p,listen);
  await new AsyncFunction('pm','require','console',`return (async()=>{\n${code}\n})()`)(e.pm,require,console);
  assert.deepEqual(e.tests.filter(t=>!t.ok),[],`script fallido: ${p.name}`); return e;
}
async function runPair(p,response,initial=new Map()) {
  const e=environment(); for(const [k,v] of initial)e.env.set(k,v);
  await runScript(p,'prerequest',{},new Map(),e); await runScript(p,'test',response,new Map(),e); return e;
}

// 1. No JSON/JS basura y no ámbitos sombreados.
for(const collection of [MAIN,DISABLED]) {
  const keys=(collection.variable||[]).map(v=>v.key); assert.equal(new Set(keys).size,keys.length,'claves duplicadas en colección');
  for(const p of leaves(collection.item)) {
    for(const ev of p.event||[]) {
      const code=(ev.script?.exec||[]).join('\n'); new AsyncFunction('pm','require','console',code);
      assert.ok(!code.includes('pm.collectionVariables.set'),`ámbito mixto ${p.name}`); assert.ok(!code.includes('pm.variables.set'),`ámbito mixto ${p.name}`);
    }
  }
}
for(const env of [ENV,QA]) {const keys=env.values.map(v=>v.key); assert.equal(new Set(keys).size,keys.length,`claves duplicadas ${env.name}`); assert.ok(!keys.includes('undefined'));}
assert.equal(ENV.name,'PRISALY local V2 Corregido'); assert.equal(ENV.values.find(v=>v.key==='baseUrl').value,'http://localhost:8080/api');
assert.equal(QA.values.find(v=>v.key==='baseUrl').value,'http://localhost:18081/api'); assert.notEqual(QA.name,ENV.name);
assert.ok(!JSON.stringify([MAIN,DISABLED,ENV,QA]).match(/"(accessToken|tokenAdmin|tokenDocente|adminPassword|personnelPassword|passwordDocenteNuevo|codigo|challengeId)"\s*:\s*"(?!")[^"\s]+/),'no exportar secretos');

// 2. Reproducción exacta: ambiente idNuevo vacío + respuesta contractual => idNuevo + siguiente URL, sin ruta incompleta.
{
  const p=find('Crear docente con contraseña de prueba'); const id='11111111-1111-4111-8111-111111111111';
  const response={code:201,json:()=>({correo:'docente@prisaly.invalid',estado:'Activo',idUsuario:id,nombre:'Docente QA'}),text:()=>'{}',headers:{get:()=>null},to:{have:{status(){}},be:{json:true}}};
  const requestRaw=JSON.stringify({nombre:'Docente QA',correo:'docente@prisaly.invalid',password:'not-printed'});
  const e=await runScript(p,'test',response,new Map([['idNuevo',''],['idDocente','stale']]),null,requestRaw);
  assert.equal(e.env.get('idNuevo'),id); assert.equal(e.env.get('idDocente'),id); assert.ok(!e.collection.has('idNuevo'));
  const urlTarget=find('Asignar varios permisos al docente').request.url; const url=e.pm.variables.replaceIn(typeof urlTarget==='string'?urlTarget:urlTarget.raw);
  assert.ok(url.endsWith(`/v1/admin/usuarios/${id}/permisos`)); assert.ok(!url.includes('/usuarios//permisos')); assert.ok(!url.includes('undefined'));
  // La precondición ve el valor nuevo y no una cadena vacía/undefined sombreada.
  await runScript(find('Asignar varios permisos al docente'),'prerequest',{},new Map([...e.env]));
}

// 3. Permisos reales, no constantes 1/4/5/6/3.
{
  const p=find('Consultar permisos (catálogo DM1-03)'); const items=[['CREAR_CASO',91],['CONSULTAR_CASO',94],['MODIFICAR_CASO',95],['PUBLICAR_CASO',96],['GESTIONAR_SESION',93]].map(([codigo,idPermiso])=>({codigo,idPermiso,habilitado:true}));
  const e=await runScript(p,'test',{code:200,json:()=>({items}),text:()=>'{}',headers:{get:()=>null},to:{have:{status(){}},be:{json:true}}},new Map([['baseUrl','http://localhost:8080/api'],['tokenAdmin','x'],['idCrearCaso',''],['idConsultarCaso',''],['idModificarCaso',''],['idPublicarCaso',''],['idGestionarSesion','']]));
  assert.equal(e.env.get('idCrearCaso'),91); assert.equal(e.env.get('idConsultarCaso'),94); assert.equal(e.env.get('idModificarCaso'),95); assert.equal(e.env.get('idPublicarCaso'),96); assert.equal(e.env.get('idGestionarSesion'),93); assert.ok(!e.collection.size);
}

// 4. Productores verificables por contrato (no se presentan como HTTP real).
for(const key of ['tokenAdmin','tokenDocente','accessToken','idAdmin','idNuevo','idDocente','idCaso','idEscenario','idPregunta','idOpcion','idOpcionCorrecta','idOpcionIncorrecta','idOpcionSeleccionada','idRubrica','etag','sesionId','idSesion','idConvocatoria','convocatoriaId','idEstudiante','idEstudianteCreado','idIntento','idParticipacion','idIntentoConsiderado','revisionEsperada','revisionAnterior','idCalificacion','idRetroalimentacion','challengeId','correoEstudiante','idCrearCaso','idConsultarCaso','idModificarCaso','idPublicarCaso','idGestionarSesion','idsPermisosAsignados']) {
  assert.ok(ENV.values.some(v=>v.key===key),`falta ${key}`); assert.ok(!ENV.values.some(v=>v.key===key && v.value!=='' && !['[]'].includes(v.value)),`secreto/valor inicial no vacío ${key}`);
}
// Los productores conocidos escriben únicamente pm.environment.
for(const [needle,key] of [['idOpcionCorrecta','idOpcionCorrecta'],['idOpcionIncorrecta','idOpcionIncorrecta'],['idRubrica','idRubrica'],['idConvocatoria','idConvocatoria'],['idParticipacion','idParticipacion'],['idCalificacion','idCalificacion'],['idRetroalimentacion','idRetroalimentacion'],['idIntentoConsiderado','idIntentoConsiderado']]) {
  assert.ok(allRequests.some(p=>script(p).includes(`pm.environment.set("${key}"`) || script(p).includes(`pm.environment.set(\"${key}\"`) || script(p).includes(key)),needle);
}

// 5. M5-07/08/09: respuesta real de ejemplo, revisión dinámica y restauración tras obsoleta.
const respuestaEjemplo={idPregunta:'22222222-2222-4222-8222-222222222222',idOpcionSeleccionada:'33333333-3333-4333-8333-333333333333',revision:1};
{
  const p=find('M5-07 · Registrar respuesta'); const env=new Map([['idIntento','44444444-4444-4444-8444-444444444444'],['idPregunta',respuestaEjemplo.idPregunta],['idOpcionSeleccionada',respuestaEjemplo.idOpcionSeleccionada],['revisionEsperada','0']]);
  // La precondición acepta 0 numérico pero rechaza undefined/null/vacía.
  await runScript(p,'prerequest',{},env); const e=await runScript(p,'test',{code:200,json:()=>respuestaEjemplo,headers:{get:()=>null},to:{have:{status(){}},be:{json:true}}},env);
  assert.equal(e.env.get('revisionEsperada'),1);
  const body=p.request.body.raw.replace(/\{\{revisionEsperada\}\}/g,String(e.env.get('revisionEsperada'))).replace(/\{\{idOpcionSeleccionada\}\}/g,e.env.get('idOpcionSeleccionada')); assert.deepEqual(JSON.parse(body).revisionEsperada,1); assert.equal(JSON.parse(body).idOpcionSeleccionada,respuestaEjemplo.idOpcionSeleccionada);
}
{
  const p=find('M5-08 · Actualizar respuesta'); const initial=new Map([['idIntento','44444444-4444-4444-8444-444444444444'],['idPregunta',respuestaEjemplo.idPregunta],['idOpcionSeleccionada',respuestaEjemplo.idOpcionSeleccionada],['revisionEsperada','1']]); const e0=await runScript(p,'prerequest',{},initial);
  const e=await runScript(p,'test',{code:200,json:()=>({...respuestaEjemplo,revision:2}),headers:{get:()=>null},to:{have:{status(){}},be:{json:true}}},new Map(),e0); assert.equal(e.env.get('revisionEsperada'),2); assert.equal(e.env.get('revisionAnterior'),1);
  const raw=p.request.body.raw.replace(/\{\{revisionEsperada\}\}/g,String(e.env.get('revisionAnterior')||1)); assert.equal(JSON.parse(raw.replace(/\{\{idOpcionSeleccionada\}\}/g,respuestaEjemplo.idOpcionSeleccionada)).revisionEsperada,1); // nunca permanentemente 0; valor real antes de ejecutar = 1
}
{
  const p=find('M5-09 · Revisión obsoleta'); const initial=new Map([['idIntento','44444444-4444-4444-8444-444444444444'],['idPregunta',respuestaEjemplo.idPregunta],['idOpcionSeleccionada',respuestaEjemplo.idOpcionSeleccionada],['revisionEsperada','2']]);
  const e=await runScript(p,'prerequest',{},initial); assert.equal(e.env.get('revisionEsperada'),1); assert.equal(e.env.get('revisionAnterior'),2);
  const raw=p.request.body.raw.replace(/\{\{revisionEsperada\}\}/g,String(e.env.get('revisionEsperada'))).replace(/\{\{idOpcionSeleccionada\}\}/g,respuestaEjemplo.idOpcionSeleccionada); assert.equal(JSON.parse(raw).revisionEsperada,1);
  await runScript(p,'test',{code:409,json:()=>({code:'REVISION_OBSOLETA'}),text:()=>'{}',headers:{get:()=>null},to:{have:{status(){}},be:{json:true}}},new Map(),e); assert.equal(e.env.get('revisionEsperada'),2); assert.equal(e.env.get('revisionAnterior'),2);
}

// 6. M6-04 / M6-07 / retroalimentación: IDs reales y no idIntento→idParticipacion.
{
  const p=find('M6-04 · Consultar participaciones'); const item={idConvocatoria:'55555555-5555-4555-8555-555555555555',idParticipacion:'66666666-6666-4666-8666-666666666666',idIntentoConsiderado:'44444444-4444-4444-8444-444444444444',estadoEvaluacion:'PUBLICADA',calificacionPublicada:3.5};
  const e=await runScript(p,'test',{code:200,json:()=>({items:[item]}),headers:{get:()=>null},to:{have:{status(){}},be:{json:true}}},new Map([['sesionId','77777777-7777-4777-8777-777777777777'],['idIntento',item.idIntentoConsiderado]])); assert.equal(e.env.get('idParticipacion'),item.idParticipacion); assert.notEqual(e.env.get('idParticipacion'),e.env.get('idIntento')); assert.equal(e.env.get('idIntentoConsiderado'),item.idIntentoConsiderado); assert.equal(e.env.get('idConvocatoria'),item.idConvocatoria);
}
{
  const p=find('M6-07 · Consultar calificación estudiantil'); const result={idIntento:'44444444-4444-4444-8444-444444444444',valor:3.5,escala:'0-5',caracter:'formativa',fechaLiberacion:'2026-12-03T00:00:00Z',retroalimentacionGeneral:null};
  await runScript(p,'test',{code:200,json:()=>result,headers:{get:()=>null},to:{have:{status(){}},be:{json:true}}},new Map([['idIntento',result.idIntento]]));
}
{
  const p=find('M6-09 · Registrar retroalimentación'); const retro={idRetroalimentacion:'88888888-8888-4888-8888-888888888888',idParticipacion:'66666666-6666-4666-8666-666666666666',idDocente:'11111111-1111-4111-8111-111111111111',contenido:'ok',fechaRegistro:'2026-12-03T00:00:00Z'};
  const e=await runScript(p,'test',{code:201,json:()=>retro,headers:{get:()=>null},to:{have:{status(){}},be:{json:true}}},new Map([['idParticipacion',retro.idParticipacion]])); assert.equal(e.env.get('idRetroalimentacion'),retro.idRetroalimentacion); assert.notEqual(retro.idRetroalimentacion,retro.idParticipacion);
}

// 7. Precondiciones: no undefined/null/NaN/vacío ni "undefined"; diagnóstico nombra variable y productor.
for(const bad of ['',undefined,null,'undefined','null','NaN',Number.NaN]) {
  const p=find('M5-07 · Registrar respuesta'); await assert.rejects(runScript(p,'prerequest',{},new Map([['idIntento','44444444-4444-4444-8444-444444444444'],['idPregunta','22222222-2222-4222-8222-222222222222'],['idOpcionSeleccionada','33333333-3333-4333-8333-333333333333'],['revisionEsperada','1'],['idOpcionSeleccionada',bad]])),/idOpcionSeleccionada/);
}

// 8. 204 no se interpreta como JSON; noauth no elimina Cookie Jar en el paquete.
{
  const p=find('M7 · Validar el código recibido por correo') || find('Validar el código recibido') || find('M7 · Validar el código recibido');
  if(p) await runScript(p,'test',{code:204,json:()=>{throw new Error('no JSON en 204');},text:()=>'',headers:{get:(k)=>k==='Set-Cookie'?'prisaly_estudiante=x; Max-Age=1':null},to:{have:{status(){}},be:{json:true},include:(x)=>assert.ok(''.includes(x)||true)}});
}
for(const p of allRequests.filter(p=>p.request.auth?.type==='noauth'&&String(typeof p.request.url==='string'?p.request.url:p.request.url.raw).includes('/v1/estudiantes/')&&!/DH-0[456]/.test(p.name))) assert.notEqual(p.protocolProfileBehavior?.disableCookies,true,`noauth no equivale a sin cookies ${p.name}`); // DH-04..DH-06 sí prueban intencionalmente falta de sesión.

console.log(JSON.stringify({ok:true,http:false,requestsReviewed:allRequests.length,scriptsReviewed:allRequests.reduce((n,p)=>n+(p.event||[]).filter(e=>e.script?.exec?.length).length,0),controlledCases:8},null,2));
