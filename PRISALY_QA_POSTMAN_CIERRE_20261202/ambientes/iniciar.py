"""Arranque local aislado. Uso: python iniciar.py A (o B), desde la raíz del backend."""
import base64
import json
import os
import secrets
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

entorno = sys.argv[1].upper()
if entorno not in ("A", "B"):
    raise SystemExit("Indica A o B")
activo = entorno == "A"
puerto = 18082 if activo else 18083
nombre = "prisaly-cierre-" + entorno.lower()
raiz = Path.cwd()
jar = raiz / (sys.argv[2] if len(sys.argv) > 2 else "app/target/app-0.0.1-SNAPSHOT.jar")
assert jar.is_file(), "Empaqueta primero el backend"
env = {k:v for k,v in os.environ.items() if not k.startswith(("SPRING_", "PRISALY_", "DATABASE_", "MAIL_"))}
env["POSTGRES_PASSWORD"] = secrets.token_urlsafe(32)
def docker(*args, datos=None):
    return subprocess.run(["docker", *args], input=datos, capture_output=True, text=True, encoding="utf-8", check=True, env=env).stdout.strip()
mail = 18182 if activo else 18183
if "--retomar-arranque" in sys.argv:
    env["POSTGRES_PASSWORD"] = docker("exec",nombre+"-pg","printenv","POSTGRES_PASSWORD")
else:
    docker("run","-d","--name",nombre+"-pg","-e","POSTGRES_PASSWORD","-e","POSTGRES_USER=qa","-e","POSTGRES_DB=qa","-p","127.0.0.1::5432","postgres:16.15")
    docker("run","-d","--name",nombre+"-mail","-p",f"127.0.0.1:{mail}:8025","-p","127.0.0.1::1025","axllent/mailpit:v1.31.2")
def port(servicio, interno):
    return docker("port",nombre+"-"+servicio,interno).split(":")[-1]
def clave():
    return "qa:"+base64.b64encode(secrets.token_bytes(32)).decode()
cfg = {
    "server.address":"127.0.0.1", "server.port":puerto,
    "spring.profiles.active":"qa-cierre-"+entorno.lower(),
    "spring.flyway.locations":",".join("classpath:db/"+s for s in ("migration","dd02b-propuesta","m6-propuesta","d05-propuesta","dc92-propuesta","sim-integral-propuesta")),
    "prisaly.m4.schema-contract":"bd0052-v013-integral-dc92-sim",
    "prisaly.m1.student-access.enabled":True, "prisaly.m1.student-access.cookie-segura":False,
    "prisaly.m1.student-access.claves.codigo":clave(), "prisaly.m1.student-access.claves.sesion":clave(),
    "prisaly.m7.codigo-acceso.clave-cifrado":clave(), "prisaly.m1.alta-estudiantes.enabled":True,
    "prisaly.qa.alta-docente-con-password":True,
    "spring.mail.host":"127.0.0.1","spring.mail.port":port("mail","1025/tcp"),
    "prisaly.m7.correo.remitente":"qa@prisaly.test",
    "prisaly.m7.worker.enabled":True,"prisaly.m7.worker.intervalo-ms":1000,
    "prisaly.m7.worker.lease-segundos":60,"prisaly.m7.worker.lote":10,"prisaly.m7.codigo-acceso.worker.lote":10,
    "prisaly.m7.codigo-acceso.worker.enabled":True,"prisaly.m7.codigo-acceso.worker.intervalo-ms":1000
}
if activo:
    cfg["spring.flyway.locations"] += ",classpath:db/f303r-propuesta"
    cfg["prisaly.m4.schema-contract"] = "bd0052-v013-integral-dc92-sim-f303r"
    cfg["prisaly.m3.recuperacion-valores.enabled"] = True
for flag in ("m3.listado","m3.narrativa.publicacion","m5.exploracion.fases","m5.exploracion.fases.http","m5.inicio-finalizacion.publicacion","m4.consulta-participaciones","m6.evaluacion","m6.liberacion","m6.retroalimentacion","m7.reportes.participacion"):
    cfg["prisaly."+flag+".enabled"] = activo
env.update(SPRING_APPLICATION_JSON=json.dumps(cfg),DATABASE_PASSWORD=env.pop("POSTGRES_PASSWORD"),DATABASE_USER="qa",DATABASE_URL="jdbc:postgresql://127.0.0.1:"+port("pg","5432/tcp")+"/qa?sslmode=disable")
log=Path(tempfile.gettempdir())/(nombre+".log")
with log.open("wb") as f:
    proceso=subprocess.Popen(["java","-jar",str(jar)],env=env,stdout=f,stderr=f,stdin=subprocess.DEVNULL,creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0))
for _ in range(100):
    if proceso.poll() is not None:
        raise SystemExit("Fallo de arranque. Consulta "+str(log))
    try:
        with urllib.request.urlopen(f"http://127.0.0.1:{puerto}/api/health",timeout=2) as respuesta:
            if respuesta.status==200: break
    except OSError: time.sleep(1)
else: raise SystemExit("Sin salud en el puerto QA")
preparado=docker("exec",nombre+"-pg","psql","-At","-U","qa","-d","qa","-c", """SELECT count(*) FROM "Usuario" WHERE correo='admin.qa@prisaly.invalid'""")=="1"
for fichero in (() if preparado else ("bruno/scripts/m1-bruno-seed-local.sql","docs/provision/pd01-inicializacion.sql","docs/provision/pd01-p78-rol-estudiante.sql","qa/m1-postman/fixture-administrador.sql")):
    docker("exec","-i",nombre+"-pg","psql","-Xq","-v","ON_ERROR_STOP=1","-U","qa","-d","qa",datos=Path(fichero).read_text(encoding="utf-8"))
print(f"Ambiente {entorno} en {puerto}, buzón local en {mail}, PID {proceso.pid}.")
