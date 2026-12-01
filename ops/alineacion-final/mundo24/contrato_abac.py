"""DC-DIA-INTEGRACION-05 · Casos del contrato original de la regresión A → B → A → C con MUNDO-24.
  A: Hospital + Comisaría, médico + oficial, diálogo A.
  B: Hospital + Fiscalía, médico + fiscal, diálogo B.
  C: exactamente la misma configuración visual que A (mismos edificios y puestos), publicación y diálogo distintos.
Solo endpoints oficiales con el docente QA: crea el caso, lo publica, guarda y publica el guion, programa la sesión,
convoca al estudiante y la abre. No cambia reglas académicas (un estudiante no repite un caso: casos nuevos).
Uso: python contrato_abac.py <idEstudiante> <A|B|C> [<A|B|C> ...]   (imprime un JSON por caso)"""
import datetime, json, sys, time, urllib.error, urllib.request, uuid

B = 'http://localhost:18375/api'; O = 'http://localhost:18375'
ESP = {'hospital': ('Hospital', 'edificio:hospital'), 'comisaria': ('Comisaría', 'edificio:comisaria'),
       'fiscalia': ('Fiscalía', 'edificio:fiscalia')}
CASOS = {
    'A': {'titulo': 'Contrato A: lesión y denuncia', 'personajes': [
        ('hospital', 'npc:hosp-npc-doctor', 'dra-ana-mora', 'Dra. Ana Mora', 'Médica de urgencias',
         ['A · El paciente ingresó con un corte limpio en la mano izquierda.', 'A · Dijo que se lo hizo con un vidrio de la ventana.']),
        ('comisaria', 'npc:pol-npc-oficial', 'agente-ruiz', 'Agente Pablo Ruiz', 'Oficial de guardia',
         ['A · La vecina denunció gritos a las 22:15.', 'A · No encontramos vidrios rotos en la ventana.'])]},
    'B': {'titulo': 'Contrato B: informe y decisión', 'personajes': [
        ('hospital', 'npc:hosp-npc-doctor', 'dr-luis-vega', 'Dr. Luis Vega', 'Médico forense',
         ['B · Las lesiones son compatibles con una caída desde la escalera.', 'B · El informe pericial está firmado y fechado.']),
        ('fiscalia', 'npc:fis-npc-fiscal', 'fiscal-soto', 'Fiscal Marta Soto', 'Fiscal de turno',
         ['B · Con el informe forense archivaré la denuncia.', 'B · Antes quiero escuchar a la familia.'])]},
    'C': {'titulo': 'Contrato C: misma escena, otra historia', 'personajes': [
        ('hospital', 'npc:hosp-npc-doctor', 'dra-ines-paz', 'Dra. Inés Paz', 'Médica residente',
         ['C · La paciente llegó acompañada y con miedo de hablar.', 'C · Pidió que no avisáramos a su pareja.']),
        ('comisaria', 'npc:pol-npc-oficial', 'sargento-lara', 'Sargento Tomás Lara', 'Oficial de atención a víctimas',
         ['C · Activamos el protocolo de protección esta madrugada.', 'C · La denuncia la puso una amiga de la víctima.'])]},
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


def crear(k, est, dt):
    c = CASOS[k]
    caso, esc, preg, opc = (str(uuid.uuid4()) for _ in range(4))
    call('POST', '/v1/casos', dt, {'idCaso': caso, 'titulo': c['titulo'], 'tiempoEstimadoSegundos': 900})

    def w(m, suf, d):
        _, tag = call('GET', '/v1/casos/' + caso, dt, full=True)
        return call(m, '/v1/casos/' + caso + suf, dt, d, etag=tag)
    w('POST', '/escenarios', {'idEscenario': esc, 'orden': 1})
    w('POST', f'/escenarios/{esc}/preguntas', {'idPregunta': preg, 'enunciado': f'Pregunta del contrato {k}', 'orden': 1})
    w('POST', f'/preguntas/{preg}/opciones', {'idOpcion': opc, 'texto': 'Respuesta correcta', 'esCorrecta': True, 'explicacion': 'QA', 'orden': 1})
    w('PUT', '/rubrica', {'nombre': f'Rúbrica contrato {k}', 'criterios': [{'id': 'c', 'descripcion': 'Criterio', 'puntaje': 1}],
                          'preguntas': [{'idPregunta': preg, 'valorPregunta': 5.00, 'criterio': 'c'}]})
    w('POST', '/publicar', None)
    espacios = []
    for e, *_ in c['personajes']:
        if e not in [x['idEspacio'] for x in espacios]:
            espacios.append({'idEspacio': e, 'titulo': ESP[e][0], 'recursoVisual': ESP[e][1]})
    guion = {'formato': 'prisaly-guion-1', 'inicio': espacios[0]['idEspacio'], 'espacios': espacios,
             'personajes': [{'idPersonaje': i, 'nombre': n, 'rol': r, 'recursoVisual': rv} for _, rv, i, n, r, _ in c['personajes']],
             'intervenciones': [{'idIntervencion': i + '-conversacion', 'idEspacio': e, 'idPersonaje': i,
                                 'dialogos': [{'idPersonaje': i, 'texto': t} for t in ts]} for e, _, i, _, _, ts in c['personajes']]}
    call('PUT', f'/v1/casos/{caso}/narrativa', dt, crudo=json.dumps(guion, ensure_ascii=False))
    p = call('POST', f'/v1/casos/{caso}/narrativa/publicar', dt)
    now = datetime.datetime.now(datetime.timezone.utc)
    s = call('POST', '/m4/sesiones', dt, {'casoId': caso, 'titulo': f'Contrato {k}', 'mensajePersonalizado': 'Regresión A-B-A-C',
        'fechaInicio': (now + datetime.timedelta(seconds=40)).isoformat(), 'fechaFin': (now + datetime.timedelta(hours=4)).isoformat(),
        'tiempoMaximoParticipacionSegundos': 7200, 'lugarFisico': 'QA aislado'})
    sid = s.get('idSesion', s.get('id'))
    call('POST', f'/m4/sesiones/{sid}/convocatorias', dt, {'estudianteId': est})
    return {'contrato': k, 'caso': caso, 'sesion': sid, 'idGuion': p['idGuion'], 'version': p['version'], 'hashDefinicion': p['hashDefinicion'],
            'edificios': sorted(x['recursoVisual'] for x in espacios), 'npcs': sorted(x['recursoVisual'] for x in guion['personajes'])}


est = sys.argv[1]
dt = call('POST', '/v1/qa/acceso-rapido/personal/docente')['accessToken']
creados = [crear(k, est, dt) for k in sys.argv[2:]]
time.sleep(45)
for c in creados:
    call('PATCH', f"/m4/sesiones/{c['sesion']}/estado", dt, {'nuevoEstado': 'EnCurso'})
print(json.dumps(creados, ensure_ascii=False, indent=1))
