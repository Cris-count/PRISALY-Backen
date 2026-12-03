"""Genera inventarios y métricas a partir de Java, las colecciones y la evidencia sanitizada."""
import csv
import json
import re
import statistics
from collections import Counter
from pathlib import Path
r=Path(__file__).resolve().parents[1]
repo=r.parent
def leer(p):return json.loads(p.read_text(encoding="utf-8-sig"))
def tabla(nombre,campos,filas):
    with (r/nombre).open("w",encoding="utf-8-sig",newline="") as f:
        out=csv.DictWriter(f,fieldnames=campos,extrasaction="ignore")
        out.writeheader()
        out.writerows(filas)
def hojas(items,grupo=""):
    for i in items:
        if "item" in i:yield from hojas(i["item"],(grupo+"/"+i["name"]).strip("/"))
        elif "request" in i:yield grupo,i
def normal(ruta):
    return re.sub(r"\{\{[^}]+\}\}|\{[^}]+\}|[0-9a-f]{8}-[0-9a-f-]{27}","{}",re.sub(r"(?<=/)(?:no-es-uuid|[0-9]+)(?=/|$)","{}",ruta.split("?")[0])).rstrip("/")
controladores={}
for p in repo.glob("*/src/main/java/**/*.java"):
    s=p.read_text(encoding="utf-8")
    if "@RestController" not in s:continue
    clase=re.search(r'\bclass\s+(\w+)',s)
    if not clase:continue
    def ruta(arg):
        return (re.search(r'"(/[^"]*)"',arg) or [None,""])[1]
    base=re.search(r'@RequestMapping\(([^)]*)\)',s[:clase.start()])
    for m in re.finditer(r'@(Get|Post|Put|Delete|Patch)Mapping(?:\s*\(([^)]*)\))?',s):
        url=ruta(base[1]) if base else ""
        url+=ruta(m[2] or "")
        controladores[(m[1].upper(),normal(url))]=(url,str(p.relative_to(repo)).replace("\\","/")+":"+str(s[:m.start()].count("\n")+1),p.parts[len(repo.parts)])
inventario=[];auditoria=[];final=[]
reps={}
for perfil in ("A","B"):
    archivos=sorted((r/"reportes-ejecucion").glob(perfil+"-*.json"))
    if archivos:reps[perfil]=leer(archivos[-1])
rfmap={
"01":["Validar el código recibido","Validar código del segundo"],"02":["consulta sin token","token inválido","Rechazar consulta de un docente","PN-06"],"03":["Crear docente","Asignar varios","Revocar CREAR","Restituir CREAR"],"04":["Crear estudiante y guardar","Alta independiente"],"05":["Crear caso en Borrador"],"06":["Agregar escenario","Agregar pregunta"],"07":["Agregar opción"],"08":["opción correcta con explicación","opción incorrecta con explicación"],"09":["PN-07","Publicar caso validado"],"10":["Guardar la primera respuesta","Actualizar respuesta"],"11":["Consultar el intento propio","Consultar completitud"],"12":["Iniciar un intento nuevo","Finalizar el intento"],"13":["Evaluar con la rúbrica"],"14":["Consultar mi calificación publicada","PN-14"],"15":["Localizar participación"],"16":["Descargar reporte de participación"],"23":["Iniciar un intento nuevo"],"25":["Repetición sin autorización"],"17":["Guardar rúbrica","Consultar rúbrica"],"18":["Crear sesión","Actualizar sesión"],"19":["Iniciar la sesión académica","Finalizar la sesión académica","PN-17"],"20":["Solicitar código","Validar el código"],"21":["Convocar al estudiante","Comprobar entrega de convocatoria"],"26":["Registrar retroalimentación docente"]}
def requisitos(n):return ",".join("RF-"+i for i,patrones in rfmap.items() if any(t.lower() in n.lower() for t in patrones))
archivos=list((repo/"postman").rglob("*.postman_collection.json"))+list((repo/"bruno/exports").glob("*Collection*.json"))+list((r/"colecciones").glob("*.json"))
for p in archivos:
    c=leer(p); nombre=c["info"]["name"]; perfil=p.name[0] if p.parent==r/"colecciones" else ""
    pasos=list(hojas(c["item"])); ejec=(reps.get(perfil) or {}).get("pasos",[])
    inventario.append(dict(archivo=p.relative_to(repo),coleccion=nombre,solicitudes=len(pasos),uso="campaña "+perfil if perfil else "origen de práctica" if "pruebas-flujo" in str(p) else "referencia especializada"))
    for n,(g,i) in enumerate(pasos,1):
        req=i["request"];met=req["method"];u=req["url"];u=u if isinstance(u,str) else u["raw"]
        ruta=u.replace("{{baseUrl}}","")
        real,ctrl,mod=controladores.get((met,normal(ruta)),("","",""))
        if "api/v1/messages" in u:real,ctrl,mod="/api/v1/messages","API local Mailpit","M7"
        nm=i["name"];key=(perfil+"-" if perfil else p.stem+"-")+str(n).zfill(3)
        pruebas="\n".join(line for e in i.get("event",[]) if e["listen"]=="test" for line in e["script"].get("exec",[]))
        status=" / ".join(dict.fromkeys(re.findall(r'to\.have\.status\((\d+)\)',pruebas)))
        x=next((x for x in ejec if x["caso"]==nm),{})
        est="pendiente de ejecución"
        if x:
            est=("omitida" if x["http"] is None else "aprobada" if x["aserciones"] and all(v["estado"]=="aprobada" for v in x["aserciones"]) else "fallida")
        entrada=json.dumps(req.get("body",{}),ensure_ascii=False)
        variables=", ".join(sorted(set(re.findall(r"{{(\w+)}}",json.dumps(req)))))
        regla=nm.split(" · ")[-1]
        flag=""
        for patron,k in [("/calificacion","m6.liberacion"),("/liberacion","m6.liberacion"),("/evaluacion/","m6.evaluacion"),("/retroalimentacion","m6.retroalimentacion"),("/reporte-participacion","m7.reportes.participacion"),("/personal/estudiantes","m1.alta-estudiantes"),("/fase","m5.exploracion.fases.http"),("/cuestionario","m5.exploracion.fases.http"),("/finalizar","m5.inicio-finalizacion.publicacion")]:
            if patron in ruta:flag="prisaly."+k+".enabled";break
        if met=="POST" and ruta.endswith("/intentos"):flag="prisaly.m5.inicio-finalizacion.publicacion.enabled"
        if met=="GET" and ruta=="/v1/casos":flag="prisaly.m3.listado.enabled"
        if "/acceso-estudiante/" in ruta:flag="prisaly.m1.student-access.enabled"
        if not mod:mod="pendiente"
        ident="administrador" if "/admin/" in ruta else "cookie estudiantil" if "/estudiantes/" in ruta else "credencial de personal" if "token" in variables.lower() or "/m4/" in ruta else "ver solicitud"
        if "/m4/sesiones" in ruta:ident="GESTIONAR_SESION y titularidad cuando aplica"
        if ruta=="/v1/casos" and met=="POST":ident="CREAR_CASO"
        if ruta.startswith("/v1/acceso-estudiante/"):ident="Origen de confianza y desafío/cookie según operación"
        if ruta=="/v1/personal/autenticar":ident="público; credencial de personal"
        if ruta=="/v1/personal/estudiantes":ident="DOCENTE o ADMINISTRADOR activo"
        if ruta.startswith("/v1/estudiantes/"):ident="cookie estudiantil y titularidad; Origin en escritura"
        if ruta.startswith("/v1/evaluacion/") or ruta.startswith("/v1/docente/"):ident="personal docente y titularidad según controlador"
        if ruta.startswith("/v1/casos") and met!="POST":ident="CONSULTAR_CASO" if met=="GET" else "MODIFICAR_CASO"
        if ruta.startswith("/v1/casos/") and met=="POST":ident="PUBLICAR_CASO" if ruta.endswith("/publicar") and "/narrativa/" not in ruta else "MODIFICAR_CASO"
        if "/narrativa" in ruta:flag="prisaly.m3.narrativa.publicacion.enabled" if ruta.startswith("/v1/casos/") else "consultar condicionamiento M5 y narrativa publicada"
        if ruta.endswith("/participaciones"):flag="prisaly.m4.consulta-participaciones.enabled"
        if ruta=="/health" or "api/v1/messages" in u:ident="público en QA local"
        fila=dict(id=key,coleccion=nombre,carpeta=g,caso=nm,modulo=mod,rf=requisitos(nm),regla=regla,metodo=met,ruta_postman=u,ruta_real=real,controlador=ctrl,permiso=ident,flag=flag,variables=variables,entrada="campos "+", ".join(re.findall(r'"(\w+)"\s*:',req.get("body",{}).get("raw",""))) if entrada!="{}" else "sin cuerpo",esperado=status,obtenido=x.get("http"),estado=est,alineacion="correspondencia de método y ruta" if ctrl else "sin controlador localizado; revisar histórico",aserciones_configuradas=pruebas.count("pm.test("),aserciones_ejecutadas=len(x.get("aserciones",[])))
        auditoria.append(fila)
        if perfil:final.append(fila)
for nom in ["PRISALY — Recorrido administrativo","PRISALY — Recorrido del docente","PRISALY — Recorrido estudiante","PRISALY-Flujo-Funcional-Completo"]:
    inventario.append(dict(coleccion=nom,uso="referencia histórica citada; sin archivo independiente en el árbol auditado"))
tabla("05-INVENTARIO-COLECCIONES.csv",list(inventario[0]),inventario)
tabla("03-AUDITORIA-CONTRATOS-API.csv",list(auditoria[0]),auditoria)
tabla("07-MATRIZ-CASOS-DE-PRUEBA.csv",list(final[0]),final)
traza=[]
for rf in leer(repo/"docs/integration/v27-trazabilidad.json")["requisitos"]:
    casos=[f for f in final if rf["rf"] in f["rf"].split(",")]
    def unir(k):return " | ".join(dict.fromkeys(str(f[k]) for f in casos if f.get(k) is not None))
    traza.append(dict(rf=rf["rf"],nombre=rf["nombre"],requisito=rf["texto_v27"],modulo=rf["modulo"],casos=unir("id"),regla=unir("regla"),endpoint=unir("ruta_real"),entrada=unir("entrada"),esperado=unir("esperado"),obtenido=unir("obtenido"),aserciones=sum(f["aserciones_ejecutadas"] for f in casos),resultado="evidencia parcial de API" if any(f["estado"]=="aprobada" for f in casos) else "sin evidencia directa en esta campaña",observacion="El alcance funcional literal requiere contrastar cada cláusula con la evidencia."))
tabla("11-MATRIZ-TRAZABILIDAD-RF.csv",list(traza[0]),traza)
metricas=[]
for perfil,j in reps.items():
    pasos=j["pasos"];http=[p for p in pasos if p["http"] is not None];ef=[f for f in final if f["id"].startswith(perfil+"-")]
    estados=Counter(a["estado"] for p in http for a in p["aserciones"])
    aprobados=[p for p in http if p["aserciones"] and all(a["estado"]=="aprobada" for a in p["aserciones"])]
    metricas.append(dict(perfil=perfil,definidas=len(ef),ejecutadas=len(http),omitidas=sum(p["http"] is None for p in pasos),sin_ejecutar=len(ef)-len(pasos),aserciones_configuradas=sum(f["aserciones_configuradas"] for f in ef),aserciones_ejecutadas=estados["aprobada"]+estados["fallida"],aprobadas=estados["aprobada"],fallidas=estados["fallida"],positivas_aprobadas=sum(p["http"]<400 for p in aprobados),negativas_aprobadas=sum(p["http"]>=400 for p in aprobados),incidencias_script=len(j["incidencias"]),media_ms=round(statistics.mean(p["ms"] for p in http),1) if http else None))
tabla("12-METRICAS-CONSOLIDADAS.csv",list(metricas[0]),metricas)
print(metricas)


