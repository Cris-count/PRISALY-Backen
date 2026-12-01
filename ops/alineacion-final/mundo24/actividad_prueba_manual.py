"""DC-DIA-CIERRE-06 · Actividad interactiva para la prueba manual con MUNDO-24 (solo QA aislado 18375).
Endpoints oficiales:
  - Administrador QA: alta de un estudiante sintético nuevo (sin convocatorias previas, así no hay repetición).
  - Docente QA: caso con contenido y rúbrica → publicar caso → guardar y publicar guion (Hospital + Comisaría,
    médico + oficial) → programar sesión con horario vigente → convocar → abrir la sesión (EnCurso).
  - Estudiante: acceso con código (Mailpit) → iniciar intento → fase EXPLORACION y guion fijado (P1).
No escribe en PostgreSQL ni cambia reglas. Uso: python actividad_prueba_manual.py <correo-estudiante> [horas]"""
import datetime, http.cookiejar, json, re, sys, time, urllib.error, urllib.request, uuid

B = 'http://localhost:18375/api'; O = 'http://localhost:18375'; MAIL = 'http://localhost:18330'
CORREO = sys.argv[1]; HORAS = float(sys.argv[2]) if len(sys.argv) > 2 else 8


def call(m, p, tok=None, d=None, etag=None, full=False, crudo=None, opener=None, ok=(200, 201, 202, 204)):
    h = {'Origin': O}
    if tok: h['Authorization'] = 'Bearer ' + tok
    if etag: h['If-Match'] = etag
    body = None
    if crudo is not None: h['Content-Type'] = 'application/json'; body = crudo.encode()
    elif d is not None: h['Content-Type'] = 'application/json'; body = json.dumps(d).encode()
    try: r = (opener.open if opener else urllib.request.urlopen)(urllib.request.Request(B + p, body, h, method=m))
    except urllib.error.HTTPError as e:
        if e.code in ok: r = e
        else: raise SystemExit(f'{m} {p} {e.code} {e.read()[:400]!r}')
    raw = r.read(); j = json.loads(raw) if raw else None
    return (j, r.headers.get('ETag')) if full else j


at = call('POST', '/v1/qa/acceso-rapido/personal/administrador')['accessToken']
dt = call('POST', '/v1/qa/acceso-rapido/personal/docente')['accessToken']
ex = call('GET', '/v1/admin/estudiantes?correo=' + CORREO, at)['items']
est = ex[0] if ex else call('POST', '/v1/admin/estudiantes', at, {'nombre': 'Estudiante prueba manual MUNDO-24', 'correo': CORREO})

caso, esc, preg, o1, o2 = (str(uuid.uuid4()) for _ in range(5))
titulo = 'Prueba manual MUNDO-24: herida en urgencias'
call('POST', '/v1/casos', dt, {'idCaso': caso, 'titulo': titulo, 'tiempoEstimadoSegundos': 1800})


def w(m, suf, d):
    _, tag = call('GET', '/v1/casos/' + caso, dt, full=True)
    return call(m, '/v1/casos/' + caso + suf, dt, d, etag=tag)


w('POST', '/escenarios', {'idEscenario': esc, 'orden': 1})
w('POST', f'/escenarios/{esc}/preguntas', {'idPregunta': preg, 'enunciado': 'Según la médica y el oficial, ¿qué evidencia se preservó?', 'orden': 1})
w('POST', f'/preguntas/{preg}/opciones', {'idOpcion': o1, 'texto': 'La ropa del paciente, en bolsa sellada', 'esCorrecta': True, 'explicacion': 'Cadena de custodia', 'orden': 1})
w('POST', f'/preguntas/{preg}/opciones', {'idOpcion': o2, 'texto': 'Ninguna', 'esCorrecta': False, 'explicacion': 'Incorrecto', 'orden': 2})
w('PUT', '/rubrica', {'nombre': 'Rúbrica prueba manual', 'criterios': [{'id': 'c', 'descripcion': 'Criterio', 'puntaje': 1}],
                      'preguntas': [{'idPregunta': preg, 'valorPregunta': 5.00, 'criterio': 'c'}]})
w('POST', '/publicar', None)
guion = {'formato': 'prisaly-guion-1', 'inicio': 'hospital',
         'espacios': [{'idEspacio': 'hospital', 'titulo': 'Hospital', 'recursoVisual': 'edificio:hospital'},
                      {'idEspacio': 'comisaria', 'titulo': 'Comisaría', 'recursoVisual': 'edificio:comisaria'}],
         'personajes': [{'idPersonaje': 'dra-lucia-campos', 'nombre': 'Dra. Lucía Campos', 'rol': 'Médica de urgencias', 'recursoVisual': 'npc:hosp-npc-doctor'},
                        {'idPersonaje': 'agente-marcos-gil', 'nombre': 'Agente Marcos Gil', 'rol': 'Oficial de guardia', 'recursoVisual': 'npc:pol-npc-oficial'}],
         'intervenciones': [
             {'idIntervencion': 'dra-lucia-campos-conversacion', 'idEspacio': 'hospital', 'idPersonaje': 'dra-lucia-campos',
              'dialogos': [{'idPersonaje': 'dra-lucia-campos', 'texto': 'Prueba manual · El paciente llegó con una herida en el antebrazo.'},
                           {'idPersonaje': 'dra-lucia-campos', 'texto': 'Prueba manual · Guardé su ropa en una bolsa sellada para la Policía.'}]},
             {'idIntervencion': 'agente-marcos-gil-conversacion', 'idEspacio': 'comisaria', 'idPersonaje': 'agente-marcos-gil',
              'dialogos': [{'idPersonaje': 'agente-marcos-gil', 'texto': 'Prueba manual · Recibimos la bolsa sellada a la 01:10.'},
                           {'idPersonaje': 'agente-marcos-gil', 'texto': 'Prueba manual · Quedó registrada en la cadena de custodia.'}]}]}
call('PUT', f'/v1/casos/{caso}/narrativa', dt, crudo=json.dumps(guion, ensure_ascii=False))
pub = call('POST', f'/v1/casos/{caso}/narrativa/publicar', dt)

ahora = datetime.datetime.now(datetime.timezone.utc)
ini, fin = ahora + datetime.timedelta(seconds=45), ahora + datetime.timedelta(hours=HORAS)
s = call('POST', '/m4/sesiones', dt, {'casoId': caso, 'titulo': 'Prueba manual MUNDO-24', 'mensajePersonalizado': 'Prueba física con teclado y ratón',
    'fechaInicio': ini.isoformat(), 'fechaFin': fin.isoformat(), 'tiempoMaximoParticipacionSegundos': int(HORAS * 3600) - 600,
    'lugarFisico': 'QA aislado'})
sid = s.get('idSesion', s.get('id'))
call('POST', f'/m4/sesiones/{sid}/convocatorias', dt, {'estudianteId': est['idEstudiante']})
time.sleep(50)
call('PATCH', f'/m4/sesiones/{sid}/estado', dt, {'nuevoEstado': 'EnCurso'})

# Verificación como estudiante: código por Mailpit (QA) → iniciar intento → fase y guion.
vistos = {m['ID'] for m in json.load(urllib.request.urlopen(MAIL + '/api/v1/messages?limit=200'))['messages']}
op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
ch = call('POST', '/v1/acceso-estudiante/solicitar', d={'correo': CORREO}, opener=op)
codigo = None
for _ in range(60):
    for m in json.load(urllib.request.urlopen(MAIL + '/api/v1/messages?limit=50'))['messages']:
        if m['ID'] not in vistos and any(t['Address'] == CORREO for t in m['To']) and 'digo' in m['Subject']:
            codigo = re.search(r'(?<!\d)(\d{8})(?!\d)', json.load(urllib.request.urlopen(MAIL + '/api/v1/message/' + m['ID']))['Text']).group(1)
    if codigo: break
    time.sleep(0.5)
call('POST', '/v1/acceso-estudiante/validar', d={'challengeId': ch['challengeId'], 'codigo': codigo}, opener=op)
conv = call('GET', '/v1/estudiantes/convocatorias', opener=op)
conv = conv if isinstance(conv, list) else conv['items']
it = call('POST', f'/v1/estudiantes/sesiones/{sid}/intentos', opener=op)['intento']
fase = call('GET', f"/v1/estudiantes/intentos/{it['idIntento']}/fase", opener=op)
p1 = call('GET', f"/v1/estudiantes/intentos/{it['idIntento']}/narrativa", opener=op)
print(json.dumps({'estudiante': CORREO, 'idEstudiante': est['idEstudiante'], 'convocatorias_del_estudiante': len(conv),
                  'caso': caso, 'titulo': titulo, 'sesion': sid, 'inicioPrevisto': ini.isoformat(), 'finPrevisto': fin.isoformat(),
                  'guion': {'idGuion': pub['idGuion'], 'version': pub['version'], 'hash': pub['hashDefinicion']},
                  'intento': it['idIntento'], 'estadoIntento': it['estado'], 'limiteTemporal': it['limiteTemporal'], 'fase': fase['fase'],
                  'P1_mismo_guion': p1['idGuion'] == pub['idGuion'] and p1['hashDefinicion'] == pub['hashDefinicion']}, ensure_ascii=False, indent=1))
