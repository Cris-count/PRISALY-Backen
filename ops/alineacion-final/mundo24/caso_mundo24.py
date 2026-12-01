"""DC-DIA-INTEGRACION-04 · Caso interactivo nuevo para la regresión A → B → A → C con MUNDO-24.
Usa solo endpoints oficiales con el docente QA: crea el caso (escenario, pregunta, opción, rúbrica), lo publica, guarda y
publica el guion prisaly-guion-1, programa una sesión, convoca al estudiante y la abre.
Uso: python caso_mundo24.py <B|C> <idEstudiante>"""
import datetime, json, sys, time, urllib.error, urllib.request, uuid

B = 'http://localhost:18375/api'; O = 'http://localhost:18375'
CASOS = {
    'B': {'titulo': 'Caso MUNDO-24 B: denuncia en la comisaría', 'edificio': 'comisaria', 'titulo_esp': 'Comisaría',
          'npc': 'npc:pol-npc-oficial', 'id': 'subcomisario-torres', 'nombre': 'Subcomisario Héctor Torres', 'rol': 'Oficial de guardia',
          'textos': ['Recibimos la denuncia a medianoche; el denunciante tenía el antebrazo vendado.',
                     'La bolsa con la ropa llegó sellada desde el hospital y la registramos en custodia.']},
    'C': {'titulo': 'Caso MUNDO-24 C: decisión en la fiscalía', 'edificio': 'fiscalia', 'titulo_esp': 'Fiscalía',
          'npc': 'npc:fis-npc-fiscal', 'id': 'fiscal-mendez', 'nombre': 'Fiscal Laura Méndez', 'rol': 'Fiscal de turno',
          'textos': ['Revisé el informe médico y la cadena de custodia de la ropa.',
                     'Antes de imputar a alguien necesito el testimonio de la médica y del oficial.']},
}


def call(m, p, tok=None, d=None, etag=None, full=False, crudo=None):
    h = {'Origin': O}
    if tok: h['Authorization'] = 'Bearer ' + tok
    if etag: h['If-Match'] = etag
    body = None
    if crudo is not None: h['Content-Type'] = 'application/json'; body = crudo.encode()
    elif d is not None: h['Content-Type'] = 'application/json'; body = json.dumps(d).encode()
    try: r = urllib.request.urlopen(urllib.request.Request(B + p, body, h, method=m))
    except urllib.error.HTTPError as e: raise SystemExit(f'{m} {p} {e.code} {e.read()[:400]!r}')
    raw = r.read(); j = json.loads(raw) if raw else None
    return (j, r.headers.get('ETag')) if full else j


k, est = sys.argv[1], sys.argv[2]
c = CASOS[k]
dt = call('POST', '/v1/qa/acceso-rapido/personal/docente')['accessToken']
caso, esc, preg, opc = (str(uuid.uuid4()) for _ in range(4))
call('POST', '/v1/casos', dt, {'idCaso': caso, 'titulo': c['titulo'], 'tiempoEstimadoSegundos': 900})


def w(m, suf, d):
    _, tag = call('GET', '/v1/casos/' + caso, dt, full=True)
    return call(m, '/v1/casos/' + caso + suf, dt, d, etag=tag)


w('POST', '/escenarios', {'idEscenario': esc, 'orden': 1})
w('POST', f'/escenarios/{esc}/preguntas', {'idPregunta': preg, 'enunciado': f'Pregunta del caso {k}', 'orden': 1})
w('POST', f'/preguntas/{preg}/opciones', {'idOpcion': opc, 'texto': 'Respuesta correcta', 'esCorrecta': True, 'explicacion': 'QA', 'orden': 1})
w('PUT', '/rubrica', {'nombre': f'Rúbrica {k}', 'criterios': [{'id': 'c', 'descripcion': 'Criterio', 'puntaje': 1}],
                      'preguntas': [{'idPregunta': preg, 'valorPregunta': 5.00, 'criterio': 'c'}]})
w('POST', '/publicar', None)
guion = {'formato': 'prisaly-guion-1', 'inicio': c['edificio'],
         'espacios': [{'idEspacio': c['edificio'], 'titulo': c['titulo_esp'], 'recursoVisual': 'edificio:' + c['edificio']}],
         'personajes': [{'idPersonaje': c['id'], 'nombre': c['nombre'], 'rol': c['rol'], 'recursoVisual': c['npc']}],
         'intervenciones': [{'idIntervencion': c['id'] + '-conversacion', 'idEspacio': c['edificio'], 'idPersonaje': c['id'],
                             'dialogos': [{'idPersonaje': c['id'], 'texto': t} for t in c['textos']]}]}
call('PUT', f'/v1/casos/{caso}/narrativa', dt, crudo=json.dumps(guion, ensure_ascii=False))
p = call('POST', f'/v1/casos/{caso}/narrativa/publicar', dt)
now = datetime.datetime.now(datetime.timezone.utc)
s = call('POST', '/m4/sesiones', dt, {'casoId': caso, 'titulo': f'MUNDO-24 · sesión {k}', 'mensajePersonalizado': 'MUNDO-24 QA',
    'fechaInicio': (now + datetime.timedelta(seconds=40)).isoformat(), 'fechaFin': (now + datetime.timedelta(hours=3)).isoformat(),
    'tiempoMaximoParticipacionSegundos': 3600, 'lugarFisico': 'QA aislado'})
sid = s.get('idSesion', s.get('id'))
call('POST', f'/m4/sesiones/{sid}/convocatorias', dt, {'estudianteId': est})
time.sleep(45)
call('PATCH', f'/m4/sesiones/{sid}/estado', dt, {'nuevoEstado': 'EnCurso'})
print(json.dumps({'caso': caso, 'sesion': sid, 'guion': p['version'], 'hash': p['hashDefinicion'][:12]}))
