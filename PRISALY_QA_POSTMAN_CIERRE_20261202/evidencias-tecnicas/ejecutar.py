"""Ejecuta Postman CLI en la fixture local y conserva únicamente evidencia sanitizada."""
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
r=Path(__file__).resolve().parents[1]
perfil=sys.argv[1]
assert perfil in ("A","B")
ent=json.loads((r/"ambientes"/(perfil+".postman_environment.json")).read_text(encoding="utf-8-sig"))
fixture=(r.parent/"qa/m1-postman/run.mjs").read_text(encoding="utf-8")
clave=re.search(r"const PUBLIC_PASSWORD = '([^']+)'",fixture)[1]
tag=secrets.token_hex(5)
valores={"adminPassword":clave,"passwordDocenteNuevo":secrets.token_urlsafe(24),"correoAlta":f"estudiante.{tag}@prisaly.test"}
if len(sys.argv)>2 and perfil=="A":
    assert sys.argv[2] in ("administrador","docente")
    valores["altaEstudiantePor"]=sys.argv[2]
for v in ent["values"]:
    if v["key"] in valores:v["value"]=valores[v["key"]]
with tempfile.TemporaryDirectory() as tmp:
    ambiente=Path(tmp)/"entorno.json"
    rep=Path(tmp)/"ejecucion.json"
    ambiente.write_text(json.dumps(ent),encoding="utf-8")
    cli=shutil.which("postman.cmd") or shutil.which("postman")
    salida=subprocess.run([cli,"collection","run",str(r/"colecciones"/(perfil+".postman_collection.json")),"-e",str(ambiente),"-r","json","--reporter-json-export",str(rep),"--timeout-script","25000"],stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    if not rep.exists(): raise SystemExit("Postman no generó reporte. Código "+str(salida.returncode))
    run=json.loads(rep.read_text(encoding="utf-8-sig"))["run"]
    pasos=[]
    errores=[]
    for x in run["executions"]:
        respuesta=x.get("response") or {}
        caso=(x.get("requestExecuted") or {}).get("name")
        pruebas=[{"nombre":a["name"],"estado":{"passed":"aprobada","failed":"fallida","skipped":"omitida"}.get(a.get("status"),"desconocida")} for a in x.get("tests",[])]
        pasos.append({"caso":caso,"http":respuesta.get("code"),"ms":respuesta.get("responseTime"),"aserciones":pruebas})
        for e in x.get("errors",[]):
            errores.append({"caso":caso,"tipo":e.get("name","error de ejecución") if isinstance(e,dict) else "error de ejecución"})
    informe={"perfil":perfil,"responsable":next(v["value"] for v in ent["values"] if v["key"]=="altaEstudiantePor"),"codigoSalida":salida.returncode,"pasos":pasos,"incidencias":errores}
    carpeta=r/"reportes-ejecucion"
    destino=carpeta/(perfil+"-"+str(1+len(list(carpeta.glob(perfil+"-*.json")))).zfill(2)+".json")
    destino.write_text(json.dumps(informe,ensure_ascii=False,indent=2),encoding="utf-8")
    print(destino.name,len(pasos),[(p["caso"],p["http"],[a["nombre"] for a in p["aserciones"] if a["estado"]=="fallida"]) for p in pasos if p["http"] is None or any(a["estado"]=="fallida" for a in p["aserciones"])],errores)

    raise SystemExit(salida.returncode)

