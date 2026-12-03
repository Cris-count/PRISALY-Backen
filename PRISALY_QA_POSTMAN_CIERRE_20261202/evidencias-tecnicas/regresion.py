import json
import sys
from pathlib import Path
import xml.etree.ElementTree as E
r=Path(__file__).resolve().parents[1]
suites=[]
for p in sorted(r.parent.glob("*/target/*-reports/TEST-*.xml")):
    if p.parent.name not in ("surefire-reports","failsafe-reports"):continue
    x=E.parse(p).getroot()
    if sys.argv[1]=="reintento" and not x.get("name","").endswith("CasoContenidoConsultaHttpIT"):continue
    suites.append(dict(modulo=p.parents[2].name,fase=p.parent.name,suite=x.get("name"),**{k:int(x.get(k,0)) for k in ["tests","failures","errors","skipped"]}))
(r/"reportes-ejecucion"/("maven-"+sys.argv[1]+".json")).write_text(json.dumps(suites,indent=2),encoding="utf-8")
print({k:sum(s[k] for s in suites) for k in ["tests","failures","errors","skipped"]})
