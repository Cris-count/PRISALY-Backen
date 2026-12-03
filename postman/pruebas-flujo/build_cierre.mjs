import {incorporarFlujos} from "./flujos-diciembre.mjs";
import fs from "node:fs";
import path from "node:path";
import {fileURLToPath} from "node:url";

const raiz = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
const resultados = path.join(raiz, "PRISALY_QA_POSTMAN_CIERRE_20261202");
const leer = ruta => JSON.parse(fs.readFileSync(path.join(raiz, ruta)));
const guardar = (ruta, obj) => fs.writeFileSync(path.join(resultados, ruta), JSON.stringify(obj, null, 2)+"\n");
const origen = leer("postman/pruebas-flujo/importar/PRISALY.postman_collection.json");
function quitarPasosNuevos(items) {
  return items.filter(p => !p.name.startsWith("ACT-")).map(p => p.item ? {...p, item:quitarPasosNuevos(p.item)} : p);
}
origen.item = quitarPasosNuevos(origen.item);
const entorno = leer("postman/pruebas-flujo/importar/PRISALY.postman_environment.json");
const [admin, docente, alumno, negativos, reglas, flagsAdmin, flagsEst] = origen.item;
const m5 = origen.item.find(g => g.name.startsWith("M5 · Participación e intentos"));
const m6 = origen.item.find(g => g.name.startsWith("M6 · Evaluación y calificaciones"));
if (!m5 || !m6) throw new Error("Faltan carpetas M5/M6");
const [identidad, casos, agenda, cierreDocente] = docente.item;
const copiar = structuredClone;
function normalizarVariables(x) {
  if (typeof x === "string") return x.replaceAll("pm.collectionVariables.", "pm.environment.").replaceAll("pm.variables.set(", "pm.environment.set(").replaceAll("pm.variables.unset(", "pm.environment.unset(").replaceAll("pm.variables.get(", "pm.environment.get(");
  if (Array.isArray(x)) return x.map(normalizarVariables);
  if (x && typeof x === "object") return Object.fromEntries(Object.entries(x).map(([k,v]) => [k,normalizarVariables(v)]));
  return x;
}
const grupo = (name, item, auth) => ({name,item,...(auth ? {auth} : {})});
const script = (listen, exec) => ({listen,script:{type:"text/javascript",exec}});
function anexar(p, tipo, ...lineas) {
    let s = p.event.find(e=>e.listen===tipo);
    if (!s) {s=script(tipo,[]); p.event.push(s);}
    s.script.exec.push(...lineas);
}
function hoja(name, method, ruta, status, pruebas=[], body, token) {
    const header = [{key:"Origin",value:"{{origen}}"}];
    if (token) header.push({key:"Authorization",value:"Bearer {{"+token+"}}"});
    const request = {method,header,url:"{{baseUrl}}"+ruta};
    if (body) {
        header.push({key:"Content-Type",value:"application/json"});
        request.body={mode:"raw",raw:JSON.stringify(body,null,2),options:{raw:{language:"json"}}};
    }
    return {name,request,event:[script("test",['pm.test("HTTP '+status+'", () => pm.response.to.have.status('+status+'));',...pruebas])]};
}
const comprobar = (titulo,exp) => 'pm.test('+JSON.stringify(titulo)+', () => { '+exp+' });';
const codigo = c => comprobar("Código "+c,'pm.expect(pm.response.json().code).to.eql('+JSON.stringify(c)+');');
const obtener = n => 'pm.environment.get("'+n+'")';
const intento="/v1/estudiantes/intentos/{{idIntento}}";
const health=hoja("Verificar API y ambiente", "GET","/health",200,[comprobar("Servicio PRISALY",'pm.expect(pm.response.json().service).to.eql("prisaly-backend");')]);
const independiente=hoja("Alta independiente con el segundo perfil","POST","/v1/personal/estudiantes",201,[
    comprobar("Cuenta independiente activa",'const b=pm.response.json(); pm.expect(b.estado).to.eql("Activo"); pm.expect(b.correo).to.eql(pm.environment.get("correoAlterno")); pm.environment.set("idAlterno", b.idEstudiante);')
],{nombre:"Segundo estudiante QA",correo:"{{correoAlterno}}"});
anexar(independiente,"prerequest",'pm.environment.set("correoAlterno","qa."+pm.variables.replaceIn("{{$guid}}")+"@prisaly.test");',
    'const k=pm.environment.get("altaEstudiantePor")==="docente"?"tokenAdmin":"tokenDocente"; pm.request.headers.upsert({key:"Authorization",value:"Bearer "+pm.environment.get(k)});');
const altaRuta="/v1/personal/estudiantes";
const rechazoAlta=[
    hoja("PN-16 · Correo estudiantil duplicado","POST",altaRuta,409,[codigo("DUPLICATE_EMAIL")],{nombre:"Repetido",correo:"{{correoEstudiante}}"},"tokenDocente"),
    hoja("Alta estudiantil con correo inválido","POST",altaRuta,400,[codigo("VALIDATION_ERROR")],{nombre:"Inválido",correo:"sin-arroba"},"tokenAdmin"),
    hoja("Alta estudiantil sin identidad de personal","POST",altaRuta,401,[codigo("UNAUTHENTICATED")],{nombre:"Sin identidad",correo:"sin.identidad@prisaly.test"})
];
// Mantiene la forma histórica rec[0], rec[1], rec[2] sin depender del resto de M5.
const rec = m5.item.filter(p => p.name.startsWith("M5-01 ·") || p.name.startsWith("M5-07 ·") || p.name.startsWith("M5-10 ·"));
const leerIntento=hoja("Consultar el intento propio","GET",intento,200,[comprobar("Identidad del intento",'pm.expect(pm.response.json().idIntento).to.eql('+obtener("idIntento")+');')]);
const contenido=hoja("Recuperar contenido autorizado","GET",intento+"/contenido",200,[comprobar("Contenido JSON","pm.response.to.be.json;")]);
const fase=hoja("Consultar fase del caso tradicional","GET",intento+"/fase",200,[comprobar("Caso sin fases",'pm.expect(pm.response.json().fase).to.eql("SIN_FASES");')]);
const putRespuesta=intento+"/respuestas/{{idPregunta}}";
const obsoleta=hoja("PN-12 · Revisión obsoleta","PUT",putRespuesta,409,[codigo("REVISION_OBSOLETA")],{idOpcionSeleccionada:"{{idOpcionCorrecta}}",revisionEsperada:0});
const actualizar=m5.item.find(p=>p.name.startsWith("M5-08 ·")); if(!actualizar) throw new Error("Falta M5-08");
const participaciones=hoja("Localizar participación del estudiante convocado","GET","/v1/docente/sesiones/{{sesionId}}/participaciones",200,[
    comprobar("Misma convocatoria",'const fila=pm.response.json().items.find(i=>i.idConvocatoria==='+obtener("convocatoriaId")+'); pm.expect(fila.idParticipacion).to.be.a("string"); pm.environment.set("idParticipacion",fila.idParticipacion);')
],null,"tokenDocente");
const retroRuta="/v1/docente/participaciones/{{idParticipacion}}/retroalimentacion";
const texto="Revisión de práctica QA";
const retro=hoja("Registrar retroalimentación docente","POST",retroRuta,201,[comprobar("Texto guardado",'pm.expect(pm.response.json().contenido).to.eql("'+texto+'");')],{contenido:texto},"tokenDocente");
const privada=hoja("PN-14 · Calificación todavía privada","GET",intento+"/calificacion",404,[codigo("CALIFICACION_NO_DISPONIBLE")]);
const evaluar=m6.item.find(p=>p.name.startsWith("M6-02 ·"));
const consultar=m6.item.find(p=>p.name.startsWith("M6-03 ·"));
const liberar=m6.item.find(p=>p.name.startsWith("M6-06 ·"));
const resultado=m6.item.find(p=>p.name.startsWith("M6-07 ·"));
if (!evaluar || !consultar || !liberar || !resultado) throw new Error("Faltan peticiones M6-02/03/06/07");
anexar(resultado,"test",comprobar("Retroalimentación del docente visible",'pm.expect(pm.response.json().retroalimentacionGeneral).to.eql("'+texto+'");'));
const programacion = agenda.item.slice(0,-2);
const abrir=agenda.item.at(-2), cerrar=agenda.item.at(-1);
const peticionIncompleta=hoja("PN-07 · Publicar borrador incompleto","POST","/v1/casos/{{idCaso}}/publicar",409,[codigo("CASE_INCOMPLETE")],null,"tokenDocente");
peticionIncompleta.request.header.push({key:"If-Match",value:"{{etag}}"});
const pruebaBorrador=hoja("PN-08 · Programar un borrador","POST","/m4/sesiones",409,[codigo("M4-CASO-NO-PUBLICADO")],null,"tokenDocente");
pruebaBorrador.request.body=copiar(programacion[0].request.body);
pruebaBorrador.request.header.push({key:"Content-Type",value:"application/json"});
pruebaBorrador.event.push(copiar(programacion[0].event.find(e=>e.listen==="prerequest")));
const [pedir,validar,convocatorias,salir]=alumno.item;
const leerCorreo = [
    'const puerto=pm.environment.get("puertoBuzon");',
    'if (puerto) {',
    '  const api=pm.environment.get("baseUrl");',
    '  if (!({"http://127.0.0.1:18082/api":"18182","http://127.0.0.1:18083/api":"18183"}[api]===String(puerto))) throw Error("Buzón reservado al QA local");',
    '  const correo=pm.environment.get("correoEstudiante");',
    '  if (!correo.endsWith("@prisaly.test")) throw Error("Se requiere destinatario sintético");',
    '  const buzon="http://127.0.0.1:"+puerto+"/api/v1/";',
    '  for(let n=0;n<30;n++){',
    '    const lista=(await pm.sendRequest(buzon+"messages")).json().messages;',
    '    const nuevo=lista.find(m=>m.To.some(t=>t.Address===correo) && !JSON.parse(pm.environment.get("mensajesPrevios")||"[]").includes(m.ID) && /c[oó]digo/i.test(m.Subject));',
    '    if(nuevo){const mensaje=(await pm.sendRequest(buzon+"message/"+nuevo.ID)).json(); const match=mensaje.Text.match(/\\b\\d{8}\\b/); if(match){pm.environment.set("codigo",match[0]);break;}}',
    '    await new Promise(resolve=>setTimeout(resolve,400));',
    '  }',
    '}'
];
anexar(pedir,"prerequest",'pm.environment.unset("codigo");',
    'const p=pm.environment.get("puertoBuzon"); if (["18182","18183"].includes(p)) { const lista=(await pm.sendRequest("http://127.0.0.1:"+p+"/api/v1/messages")).json().messages; pm.environment.set("mensajesPrevios",JSON.stringify(lista.map(m=>m.ID))); }');
anexar(validar,"prerequest",...leerCorreo);
const mail= {name:"Comprobar entrega de convocatoria en Mailpit",request:{method:"GET",url:"http://127.0.0.1:{{puertoBuzon}}/api/v1/messages"},event:[script("test",[
    comprobar("Buzón responde",'pm.response.to.have.status(200);'),
    comprobar("Una convocatoria para el estudiante creado",'const recibidos=pm.response.json().messages.filter(m=>m.To.some(t=>t.Address===pm.environment.get("correoEstudiante")) && /convocatoria/i.test(m.Subject)); pm.expect(recibidos).to.have.length(1);')
])]};
const getOrigen = (f, inicio) => {
    function hojas(o){return o.flatMap(x=>x.item?hojas(x.item):[x]);}
    return normalizarVariables(hojas(leer("postman/PRISALY-"+f+".postman_collection.json").item).find(p=>p.name.startsWith(inicio+" |")));
};
const credMal=getOrigen("Integrante-1","01-02");
const invalido=hoja("PN-18 · Sesión estudiantil cerrada","GET","/v1/estudiantes/convocatorias",401,[codigo("UNAUTHENTICATED")]);
const transicion=hoja("PN-17 · Reabrir una sesión finalizada","PATCH","/m4/sesiones/{{sesionId}}/estado",409,[codigo("M4-OPERACION-NO-PERMITIDA")],{nuevoEstado:"EnCurso"},"tokenDocente");

const borrar=script("prerequest",['const perfil=pm.collectionVariables.get("perfilEsperado"); const base=perfil==="A"?"http://127.0.0.1:18082/api":"http://127.0.0.1:18083/api"; if(pm.environment.get("perfilQA")!==perfil || pm.environment.get("baseUrl")!==base) { pm.execution.setNextRequest(null); throw Error("La colección exige el ambiente y el puerto QA correspondientes"); }']);
function preparar(nombre,perfil,item){
    const c={info:{name:nombre,schema:origen.info.schema},variable:[{key:"perfilEsperado",value:perfil}],event:[borrar],item:copiar(item)};
    function visitar(lista){for(const p of lista){if(p.item){visitar(p.item);continue;}
        const refs=[...new Set([...JSON.stringify(p.request).matchAll(/{{(\w+)}}/g)].map(m=>m[1]))];
        if(refs.length) anexar(p,"prerequest",'const faltantesQA='+JSON.stringify(refs)+'.filter(k=>!String(pm.environment.get(k)??"").trim()); if(faltantesQA.length) throw Error("Faltan variables: "+faltantesQA.join(", "));');
        if(perfil==="A") anexar(p,"test",'if(pm.response.code>=400 && '+JSON.stringify(!/status\([45]/.test(p.event.find(e=>e.listen==="test").script.exec.join(" ")))+') pm.execution.setNextRequest(null);');
    }}
    visitar(c.item);return c;
}
const adm=admin.item.slice(0,-1);
const a=[
    grupo("00 · Verificar ambiente",[health]),
    grupo("01 · Administrador",adm),
    grupo("02 · Docente y altas", [...identidad.item,independiente,...rechazoAlta]),
    grupo("03 · Caso, rúbrica y publicación",[...casos.item.slice(0,2),peticionIncompleta,pruebaBorrador,...casos.item.slice(2),getOrigen("M3-Casos","M3-B-36"),getOrigen("M3-Casos","M3-B-10")]),
    grupo("04 · Sesión y convocatoria",[...programacion,reglas.item[1],abrir],agenda.auth),
    grupo("05 · Estudiante y entrega de correos",[pedir,validar,convocatorias,mail]),
    grupo("06 · Participación y respuestas",[rec[0],leerIntento,contenido,fase,rec[1],obsoleta,actualizar,rec[2]]),
    grupo("07 · Evaluación y calificaciones",[evaluar,consultar,privada,participaciones,retro,liberar,resultado]),
    grupo("08 · Autenticación y autorización",[...negativos.item,credMal,reglas.item[0]]),
    grupo("09 · Cierre académico y sesiones",[cerrar,transicion,salir,invalido,cierreDocente.item[0],admin.item.at(-1)],agenda.auth)
];
const dh=leer("postman/pruebas-flujo/PRISALY-Deshabilitados-por-Flag.postman_collection.json").item.flatMap(g=>g.item);
const permiso="/v1/admin/usuarios/{{idNuevo}}/permisos/{{idCrearCaso}}";
const revocar=hoja("Revocar CREAR_CASO al docente creado","DELETE",permiso,204,[],null,"tokenAdmin");
const denegado=hoja("PN-06 · Creación sin CREAR_CASO","POST","/v1/casos",403,[codigo("FORBIDDEN")],{idCaso:"{{$guid}}",titulo:"Caso denegado",tiempoEstimadoSegundos:600},"tokenDocente");
const reponer=getOrigen("M1-Administracion","M1A-03-01");
reponer.name="Restituir CREAR_CASO al mismo docente";
a[2].item.push(revocar,denegado,reponer);
const guion={formato:"prisaly-guion-1",inicio:"hospital",espacios:[{idEspacio:"hospital",titulo:"Hospital",recursoVisual:"edificio:hospital"}],personajes:[{idPersonaje:"doctor",nombre:"Médica QA",rol:"Médica",recursoVisual:"npc:hosp-npc-doctor",expresionInicial:"serena"}],intervenciones:[{idIntervencion:"saludo",idEspacio:"hospital",idPersonaje:"doctor",dialogos:[{idPersonaje:"doctor",texto:"¿Qué ocurrió?"}],consecuencias:[{tipo:"marca",marca:"saludo-hecho",valor:true}]}]};
const narrativa="/v1/casos/{{idCaso}}/narrativa";
a[3].item.push(hoja("Guardar narrativa del caso","PUT",narrativa,200,[],guion,"tokenDocente"),
    hoja("Recuperar borrador del Case Builder","GET",narrativa,200,[comprobar("Guion conservado",'pm.expect(pm.response.json().borrador.definicion.inicio).to.eql("hospital");')],null,"tokenDocente"),
    hoja("Publicar narrativa para el simulador","POST",narrativa+"/publicar",200,[comprobar("Hash de la publicación",'const b=pm.response.json(); pm.expect(b.estado).to.eql("Publicado"); pm.environment.set("hashGuion",b.hashDefinicion);')],null,"tokenDocente"));
const faseInteractiva=hoja("Recuperar fase de exploración","GET",intento+"/fase",200,[comprobar("Exploración activa",'pm.expect(pm.response.json().fase).to.eql("EXPLORACION");')]);
const guionIntento=hoja("Recuperar narrativa del intento","GET",intento+"/narrativa",200,[comprobar("Mismo guion publicado",'pm.expect(pm.response.json().hashDefinicion).to.eql(pm.environment.get("hashGuion"));')]);
const cambiar=hoja("Avanzar al cuestionario","POST",intento+"/cuestionario",200,[comprobar("Primera transición",'pm.expect(pm.response.json().yaIniciado).to.be.false;')]);
a[6].item.splice(2,2,faseInteractiva,guionIntento,cambiar,contenido);
const segundo=copiar(pedir);
segundo.name="Solicitar código al segundo estudiante";
segundo.event.unshift(script("prerequest",['pm.environment.set("correoPrincipal",pm.environment.get("correoEstudiante")); pm.environment.set("correoEstudiante",pm.environment.get("correoAlterno"));']));
const validarOtro=copiar(validar); validarOtro.name="Validar código del segundo estudiante";
const sinConvocar=hoja("PN-09 · Estudiante sin convocatoria","POST","/v1/estudiantes/sesiones/{{sesionId}}/intentos",404,[codigo("CONVOCATORIA_NO_ENCONTRADA")]);
const ajeno=hoja("PN-11 · Intento ajeno","GET",intento,403,[codigo("FORBIDDEN")]);
const notaAjena=hoja("Calificación ajena","GET",intento+"/calificacion",403,[codigo("FORBIDDEN")]);
const rutaSec="/m4/sesiones/{{sesionSecundaria}}";
const crearSec=hoja("Programar sesión para probar el cierre","POST","/m4/sesiones",201,[comprobar("Sesión distinta",'const id=pm.response.json().id; pm.expect(id).not.to.eql(pm.environment.get("sesionId")); pm.environment.set("sesionSecundaria",id);')],null,"tokenDocente");
crearSec.request.body=copiar(programacion[0].request.body);
crearSec.request.body.raw=crearSec.request.body.raw.replace(/"titulo":\s*"[^"]+"/,'"titulo":"Segunda sesión QA"');
crearSec.request.header.push({key:"Content-Type",value:"application/json"});
crearSec.event.push(copiar(programacion[0].event.find(e=>e.listen==="prerequest")));
const segundaSesion=[crearSec,hoja("Convocar segundo estudiante","POST",rutaSec+"/convocatorias",201,[],{estudianteId:"{{idAlterno}}"},"tokenDocente"),
    hoja("Iniciar sesión secundaria","PATCH",rutaSec+"/estado",200,[],{nuevoEstado:"EnCurso"},"tokenDocente"),
    hoja("Cerrar sesión secundaria","PATCH",rutaSec+"/estado",200,[],{nuevoEstado:"Finalizado"},"tokenDocente"),
    hoja("PN-10 · Primer intento tras cierre académico","POST","/v1/estudiantes/sesiones/{{sesionSecundaria}}/intentos",403,[codigo("INICIO_NO_AUTORIZADO")])];
a[8].item.push(salir,segundo,validarOtro,sinConvocar,ajeno,notaAjena,...segundaSesion);
const salirSegundo=copiar(salir);salirSegundo.name="Cerrar sesión del segundo estudiante";
anexar(salirSegundo,"test",'pm.environment.set("correoEstudiante",pm.environment.get("correoPrincipal"));');
a[9].item[2]=salirSegundo;anexar(rec[0],"test",comprobar("Límite temporal vigente",'const i=pm.response.json().intento; pm.expect(Date.parse(i.limiteTemporal)).to.be.above(Date.parse(i.inicio));'));
const reanudar=hoja("Reanudar conserva el intento","POST","/v1/estudiantes/sesiones/{{sesionId}}/intentos",200,[comprobar("Reanudación del mismo intento",'const b=pm.response.json(); pm.expect(b.reanudado).to.be.true; pm.expect(b.intento.idIntento).to.eql(pm.environment.get("idIntento"));')]);
a[6].item.splice(1,0,reanudar);
a[6].item.splice(-1,0,hoja("Consultar completitud","GET",intento+"/completitud",200,[comprobar("Respuesta de progreso","pm.response.to.be.json;")]));
const liberarDos=hoja("Repetir liberación conserva la nota","POST","/v1/evaluacion/intentos/{{idIntento}}/liberacion",200,[comprobar("Misma calificación liberada",'pm.expect(pm.response.json().idCalificacion).to.eql(pm.environment.get("idCalificacion"));')],null,"tokenDocente");
anexar(liberar,"test",comprobar("Identificador de calificación",'const id=pm.response.json().idCalificacion; pm.expect(id).to.be.a("string"); pm.environment.set("idCalificacion",id);'));
a[7].item.splice(-1,0,liberarDos);
const antigua=getOrigen("M3-Casos","M3-B-14");

a[3].item.splice(a[3].item.indexOf(casos.item[2])+1,0,antigua);
cerrar.request.auth=copiar(agenda.auth);
delete a[9].auth;a[5].item.push(hoja("Credencial estudiantil ante el alta de personal","POST",altaRuta,401,[codigo("UNAUTHENTICATED")],{nombre:"Prueba de autorización",correo:"invalido@prisaly.test"}));
for(const p of dh){
    const exp=p.event.find(e=>e.listen==="test").script.exec.join(" ");
    if(exp.includes("status(404)")) anexar(p,"test",comprobar("404 de enrutamiento sobre la ruta solicitada",'const b=pm.response.json(); pm.expect(b.status).to.eql(404); pm.expect(b.error).to.eql("Not Found"); pm.expect(b.path).to.eql(pm.variables.replaceIn(pm.request.url.toString()).replace(/^https?:\\/\\/[^/]+/,""));'));
    if(exp.includes("status(401)")) anexar(p,"test",codigo("UNAUTHENTICATED"));
    if(exp.includes("status(405)")) anexar(p,"test",comprobar("El recurso admite POST",'pm.expect(pm.response.headers.get("Allow")).to.include("POST");'));
}a[3].item.push(hoja("Listar mis casos publicados","GET","/v1/casos",200,[comprobar("Caso de la campaña presente",'pm.expect(pm.response.json().items.map(x=>x.idCaso)).to.include(pm.environment.get("idCaso"));')],null,"tokenDocente"));
const fechasInvalidas=getOrigen("M4-PT-DCP-01","PM4-11");
fechasInvalidas.request.body.raw=fechasInvalidas.request.body.raw.replace("{{casoId}}","{{idCaso}}");
const duracion=hoja("Rechazar duración negativa","POST","/m4/sesiones",400,[codigo("M4-VALIDACION")],null,"tokenDocente");
duracion.request.body=copiar(programacion[0].request.body);
const cuerpoDuracion=JSON.parse(duracion.request.body.raw);
cuerpoDuracion.tiempoMaximoParticipacionSegundos=-1;
duracion.request.body.raw=JSON.stringify(cuerpoDuracion,null,2);
duracion.request.header.push({key:"Content-Type",value:"application/json"});
a[4].item.splice(1,0,fechasInvalidas,duracion);
a[6].item.push(hoja("Repetición sin autorización","POST","/v1/estudiantes/sesiones/{{sesionId}}/intentos",409,[codigo("REPETICION_NO_HABILITADA")]));
a[7].item.push(hoja("Descargar reporte de participación","GET","/v1/docente/sesiones/{{sesionId}}/reporte-participacion",200,[comprobar("CSV de la sesión","pm.expect(pm.response.headers.get('Content-Type')).to.include('text/csv'); pm.expect(pm.response.text().trim().split(/\\r?\\n/)).to.have.length.above(1);")],null,"tokenDocente"));const b=[grupo("00 · Verificar ambiente",[health]),grupo("01 · Preparar identidades",[adm[0],adm.at(-1),pedir,validar]),grupo("02 · DH-01 a DH-13",dh),grupo("03 · Cerrar sesiones",[salir,admin.item.at(-1)])];
for(const [perfil,grupos,nombre] of [["A",a,"PRISALY · Práctica integrada"],["B",b,"PRISALY · QA funcionalidades deshabilitadas"]]){
    const coleccion = preparar(nombre,perfil,grupos);
    if (perfil==="A") incorporarFlujos(coleccion,true);
    guardar("colecciones/"+perfil+".postman_collection.json",coleccion);
    const e=copiar(entorno);e.name="PRISALY QA "+(perfil==="A"?"funcional habilitado":"funcionalidades deshabilitadas");
    const valores={baseUrl:"http://127.0.0.1:"+(perfil==="A"?18082:18083)+"/api",adminEmail:"admin.qa@prisaly.invalid",altaEstudiantePor:perfil==="B"?"administrador":"docente",nombreAlta:"Estudiante QA",personnelEmail:""};
    for(const v of e.values)if(v.key in valores)v.value=valores[v.key];
    for(const [key,value] of Object.entries({perfilQA:perfil,puertoBuzon:perfil==="A"?"18182":"18183"}))e.values.push({key,value,enabled:true});
    guardar("ambientes/"+perfil+".postman_environment.json",e);
}
