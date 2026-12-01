"""DC-DIA-INTEGRACION-04: nueva sesión del caso DIA-03 (guion v1 publicado por el docente) para el estudiante QA demo.
Uso: python sesion_mundo24.py <idCaso> <titulo> [segundos_hasta_inicio]"""
import json, sys, time, datetime, urllib.request, urllib.error
B = 'http://localhost:18375/api'; O = 'http://localhost:18375'
EST = sys.argv[4] if len(sys.argv) > 4 else 'c29b20ef-49f8-4777-b499-6f6fa30f156a'  # por defecto estudiante.demo (acceso rápido QA)
def call(m, p, tok=None, d=None):
    h = {'Origin': O}
    if tok: h['Authorization'] = 'Bearer ' + tok
    body = None
    if d is not None: h['Content-Type'] = 'application/json'; body = json.dumps(d).encode()
    try: r = urllib.request.urlopen(urllib.request.Request(B + p, body, h, method=m))
    except urllib.error.HTTPError as e: raise SystemExit(f'{m} {p} {e.code} {e.read()[:300]!r}')
    raw = r.read(); return json.loads(raw) if raw else None
caso, titulo = sys.argv[1], sys.argv[2]; espera = int(sys.argv[3]) if len(sys.argv) > 3 else 40
dt = call('POST', '/v1/qa/acceso-rapido/personal/docente')['accessToken']
n = call('GET', f'/v1/casos/{caso}/narrativa', dt)
print('guion publicado:', n['publicado']['version'], n['publicado']['hashDefinicion'][:12])
now = datetime.datetime.now(datetime.timezone.utc)
s = call('POST', '/m4/sesiones', dt, {'casoId': caso, 'titulo': titulo, 'mensajePersonalizado': 'MUNDO-24 QA',
    'fechaInicio': (now + datetime.timedelta(seconds=espera)).isoformat(), 'fechaFin': (now + datetime.timedelta(hours=3)).isoformat(),
    'tiempoMaximoParticipacionSegundos': 3600, 'lugarFisico': 'QA aislado'})
sid = s.get('idSesion', s.get('id'))
call('POST', f'/m4/sesiones/{sid}/convocatorias', dt, {'estudianteId': EST})
time.sleep(espera + 5)
call('PATCH', f'/m4/sesiones/{sid}/estado', dt, {'nuevoEstado': 'EnCurso'})
print('sesion', sid, 'EnCurso')
