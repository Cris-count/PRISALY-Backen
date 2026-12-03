/** Flujos incorporados al backend en la integración de diciembre. */
export function incorporarFlujos(coleccion, qa = false) {
  function ubicar(items, patron) {
    for (const [i, item] of items.entries()) {
      if (item.request && patron.test(item.name)) return {items, i, item};
      if (item.item) {
        const hallado = ubicar(item.item, patron);
        if (hallado) return hallado;
      }
    }
  }
  function insertar(patron, pasos, antes = false) {
    const referencia = ubicar(coleccion.item, patron);
    if (!referencia) throw Error("No se encontró el paso " + patron);
    referencia.items.splice(referencia.i + (antes ? 0 : 1), 0, ...pasos);
  }
  function paso(id, nombre, method, ruta, http, pruebas, {cuerpo, docente = false, etag = false, crear} = {}) {
    const header = [{key:"Origin", value:"{{origen}}"}];
    if (docente) header.push({key:"Authorization", value:"Bearer {{tokenDocente}}"});
    if (etag) header.push({key:"If-Match", value:"{{etag}}"});
    const request = {method, url:"{{baseUrl}}" + ruta, header, auth:{type:"noauth"}};
    if (cuerpo) {
      header.push({key:"Content-Type", value:"application/json"});
      request.body = {mode:"raw", raw:JSON.stringify(cuerpo,null,2),options:{raw:{language:"json"}}};
    }
    const pre = crear ? ['pm.environment.set("'+crear+'",pm.variables.replaceIn("{{$guid}}"));'] : [];
    const claves = [...new Set([...JSON.stringify(request).matchAll(/{{(\w+)}}/g)].map(m=>m[1]))];
    pre.push('const faltan='+JSON.stringify(claves)+'.filter(k=>!String(pm.environment.get(k)??"").trim()); if(faltan.length) throw Error("Faltan variables del paso previo: "+faltan.join(", "));');
    const test = ['pm.test("HTTP '+http+'",()=>pm.response.to.have.status('+http+'));',
      'pm.test('+JSON.stringify(nombre)+',()=>{ const b=pm.response.json();', ...pruebas];
    if (etag && http < 300) test.push('const tag=pm.response.headers.get("ETag"); pm.expect(tag).to.be.a("string").and.not.empty; pm.environment.set("etag",tag);');
    test.push('});');
    return {name:"ACT-"+id+" · "+nombre,request,event:[
      {listen:"prerequest",script:{type:"text/javascript",exec:pre}},
      {listen:"test",script:{type:"text/javascript",exec:test}}]};
  }
  const caso="/v1/casos/{{idCaso}}";
  const preguntas=caso+"/escenarios/{{idEscenario}}/preguntas";
  const opciones=caso+"/preguntas/{{idPregunta}}/opciones";
  const igual = k => ['pm.expect(b.id).to.eql(pm.environment.get("'+k+'"));'];
  const cambio = (id,nombre,method,ruta,clave,cuerpo,crear) => paso(id,nombre,method,ruta,
    method==="POST"?201:200,igual(clave),{docente:true,etag:true,cuerpo,crear});
  const editar=[
    cambio("03","Crear pregunta auxiliar","POST",preguntas,"preguntaAux",
      {idPregunta:"{{preguntaAux}}",enunciado:"Pregunta auxiliar QA",orden:2},"preguntaAux"),
    cambio("04","Editar pregunta","PATCH",caso+"/preguntas/{{preguntaAux}}","preguntaAux",{enunciado:"Pregunta auxiliar revisada"}),
    cambio("05","Reordenar preguntas","PUT",preguntas+"/orden","idEscenario",{orden:["{{preguntaAux}}","{{idPregunta}}"]}),
    cambio("06","Eliminar pregunta auxiliar","DELETE",caso+"/preguntas/{{preguntaAux}}","preguntaAux"),
    cambio("07","Crear opción auxiliar","POST",opciones,"opcionAux",{idOpcion:"{{opcionAux}}",texto:"Alternativa auxiliar",esCorrecta:false,explicacion:"Explicación de práctica",orden:3},"opcionAux"),
    cambio("08","Editar opción","PATCH",caso+"/opciones/{{opcionAux}}","opcionAux",{texto:"Alternativa revisada",explicacion:"Explicación revisada"}),
    cambio("09","Reordenar opciones","PUT",opciones+"/orden","idPregunta",{orden:["{{idOpcionCorrecta}}","{{opcionAux}}","{{idOpcionIncorrecta}}"]}),
    cambio("10","Eliminar opción auxiliar","DELETE",caso+"/opciones/{{opcionAux}}","opcionAux")
  ];
  insertar(/Guardar rúbrica con criterio/,editar,true);
  insertar(qa?/Alta independiente con el segundo perfil/:/Crear caso en Borrador/,[paso("01","Buscar al estudiante dado de alta","GET","/v1/personal/estudiantes?q={{idBusquedaCorreo}}",200,[
    'const e=b.items.find(e=>e.idEstudiante===pm.environment.get("idEstudianteCreado")); pm.expect(e.correo).to.eql(pm.environment.get("correoEstudiante")); pm.expect(e.nombre).to.eql(pm.environment.get("nombreAlta"));'
  ],{docente:true})],!qa);
  const busqueda=ubicar(coleccion.item,/ACT-01/).item;
  busqueda.event[0].script.exec.unshift('pm.environment.set("idBusquedaCorreo",encodeURIComponent(pm.environment.get("correoEstudiante")||""));');
  const convocados=ubicar(coleccion.item,/Listar convocatorias/).item;
  convocados.event.find(e=>e.listen==="test").script.exec.push('pm.test("Datos del estudiante convocado",()=>{const e=pm.response.json().find(x=>x.estudianteId===pm.environment.get("idEstudianteCreado")); pm.expect(e.estudianteCorreo).to.eql(pm.environment.get("correoEstudiante")); pm.expect(e.estudianteNombre).to.eql(pm.environment.get("nombreAlta"));});');
  insertar(/Consultar mis convocatorias/,[paso("02","Consultar mi perfil estudiantil","GET","/v1/estudiantes/me",200,[
    'pm.expect(b).to.have.all.keys("nombre","correo"); pm.expect(b.correo).to.eql(pm.environment.get("correoEstudiante")); pm.expect(b.nombre).to.eql(pm.environment.get("nombreAlta"));'
  ])]);
  const historial = (id,estado)=>paso(id,"Ver intento propio "+estado,"GET","/v1/estudiantes/intentos",200,[
    'const i=b.intentos.find(x=>x.idIntento===pm.environment.get("idIntento")); pm.expect(i.idSesion).to.eql(pm.environment.get("sesionId")); pm.expect(i.estado).to.eql("'+estado+'"); pm.expect(i.numeroIntento).to.be.above(0);'
  ]);
  insertar(/M5-01 ·/, [historial("11","EnCurso"),paso("12","Consultar expediente del intento","GET","/v1/estudiantes/intentos/{{idIntento}}/expediente",200,[
    'pm.expect(b).to.have.all.keys("idIntento","titulo"); pm.expect(b.idIntento).to.eql(pm.environment.get("idIntento")); pm.expect(b.titulo).to.be.a("string").and.not.empty;'
  ])]);
  insertar(/M5-10 ·/,[historial("13","Finalizado")]);
  const recuperar=caso+"/recuperacion-valores";
  insertar(/Publicar caso validado/,[paso("14","Consultar si la rúbrica admite recuperación","GET",recuperar,200,[
    'pm.expect(b.idCaso).to.eql(pm.environment.get("idCaso")); pm.expect(b.elegible).to.be.false; pm.expect(b.motivoNoElegible).to.eql("RECOVERY_NO_MISSING_VALUES");'
  ],{docente:true}),paso("15","Rechazar recuperación sobre rúbrica completa","POST",recuperar,409,[
    'pm.expect(b.code).to.eql("RECOVERY_NO_MISSING_VALUES");'
  ],{docente:true,cuerpo:{motivo:"Comprobación de integridad de la rúbrica de práctica",confirmacion:true,valores:[{idPregunta:"{{idPregunta}}",valorPregunta:5}]}})]);
}
