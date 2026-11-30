"""DC-FA-01-02-R1 · Recorrido HTTP real de diálogos dinámicos (FA-03, FA-04, FA-05) contra una pila QA aislada.

Uso: python recorrido_narrativa.py <base-portal> <base-mailpit> <evidencia.json> [correo-estudiante]
  ej.: python recorrido_narrativa.py http://localhost:18375 http://localhost:18330 evidencia.json estudiante.dc106@prisaly.test

Requisitos de la pila: contrato bd0052-v013-integral-dc92-sim, prisaly.m3.narrativa.publicacion.enabled,
prisaly.m5.exploracion.fases[.http].enabled, M5 inicio/finalización publicados, M6 y acceso rápido QA activos.
Solo usa endpoints oficiales y datos sintéticos nuevos; no escribe por SQL. El Origin enviado es el del QA (18175).
"""
import datetime, http.cookiejar, json, re, sys, time, urllib.error, urllib.request, uuid

BASE = sys.argv[1].rstrip('/') + '/api'
MAIL = sys.argv[2].rstrip('/')
EVID = sys.argv[3]
CORREO_EST = sys.argv[4] if len(sys.argv) > 4 else 'estudiante.dc106@prisaly.test'
ORIGIN = 'http://localhost:18175'
pasos = []


def paso(nombre, metodo, ruta, esperado, data=None, token=None, opener=None, etag=None, crudo=None):
    h = {'Origin': ORIGIN}
    cuerpo = None
    if crudo is not None:
        h['Content-Type'] = 'application/json'; cuerpo = crudo.encode()
    elif data is not None:
        h['Content-Type'] = 'application/json'; cuerpo = json.dumps(data).encode()
    if token: h['Authorization'] = 'Bearer ' + token
    if etag: h['If-Match'] = etag
    req = urllib.request.Request(BASE + ruta, cuerpo, h, method=metodo)
    try:
        r = (opener.open if opener else urllib.request.urlopen)(req, timeout=30)
    except urllib.error.HTTPError as e:
        r = e
    raw = r.read()
    body = json.loads(raw) if raw and 'json' in (r.headers.get('Content-Type') or '') else None
    ok = r.code == esperado if isinstance(esperado, int) else r.code in esperado
    pasos.append({'paso': nombre, 'metodo': metodo, 'ruta': re.sub(r'[0-9a-f]{8}-[0-9a-f-]{27}', '{id}', ruta),
                  'esperado': esperado, 'estado': r.code, 'aprobada': ok,
                  'codigo': body.get('code') if isinstance(body, dict) else None})
    open(EVID, 'w', encoding='utf8').write(json.dumps(pasos, indent=1, ensure_ascii=False))
    assert ok, f'{nombre}: {metodo} {ruta} -> {r.code} (esperado {esperado}) {raw[:400]!r}'
    return body, r.headers.get('ETag')


def nota(nombre, aprobada, **extra):
    pasos.append({'paso': nombre, 'aprobada': aprobada, **extra})
    open(EVID, 'w', encoding='utf8').write(json.dumps(pasos, indent=1, ensure_ascii=False))
    assert aprobada, f'{nombre}: {extra}'


def guion(nombre_doctor):
    return {
        'formato': 'prisaly-guion-1', 'inicio': 'hospital',
        'espacios': [{'idEspacio': 'hospital', 'titulo': 'Hospital', 'recursoVisual': 'edificio:hospital'}],
        'personajes': [{'idPersonaje': 'doctor', 'nombre': nombre_doctor, 'rol': 'Médica de guardia',
                        'recursoVisual': 'npc:hosp-npc-doctor', 'expresionInicial': 'serena'}],
        'intervenciones': [{'idIntervencion': 'saludo', 'idEspacio': 'hospital', 'idPersonaje': 'doctor',
                            'dialogos': [{'idPersonaje': 'doctor', 'texto': 'Buenos días, cuénteme qué ocurrió.'}],
                            'consecuencias': [{'tipo': 'marca', 'marca': 'saludo-hecho', 'valor': True}]}]}


# --- Personal ------------------------------------------------------------------------------------------------
adm, _ = paso('admin acceso rápido QA', 'POST', '/v1/qa/acceso-rapido/personal/administrador', 200); at = adm['accessToken']
doc, _ = paso('docente acceso rápido QA', 'POST', '/v1/qa/acceso-rapido/personal/docente', 200); dt = doc['accessToken']
est, _ = paso('admin busca estudiante', 'GET', '/v1/admin/estudiantes?correo=' + CORREO_EST, 200, token=at)
estudiante = est['items'][0]


def crear_caso(titulo):
    caso, esc, preg, opc = (str(uuid.uuid4()) for _ in range(4))
    paso(f'[{titulo}] crear caso', 'POST', '/v1/casos', 201, {'idCaso': caso, 'titulo': titulo, 'tiempoEstimadoSegundos': 600}, dt)

    def escribir(nombre, metodo, sufijo, data, esperado):
        _, tag = paso(f'[{titulo}] leer caso (ETag)', 'GET', '/v1/casos/' + caso, 200, token=dt)
        return paso(f'[{titulo}] {nombre}', metodo, '/v1/casos/' + caso + sufijo, esperado, data, dt, etag=tag)[0]
    escribir('escenario', 'POST', '/escenarios', {'idEscenario': esc, 'orden': 1}, 201)
    escribir('pregunta', 'POST', f'/escenarios/{esc}/preguntas', {'idPregunta': preg, 'enunciado': 'Pregunta ficticia FA', 'orden': 1}, 201)
    escribir('opción', 'POST', f'/preguntas/{preg}/opciones', {'idOpcion': opc, 'texto': 'Alternativa ficticia', 'esCorrecta': True,
                                                              'explicacion': 'Explicación QA', 'orden': 1}, 201)
    rub = escribir('rúbrica', 'PUT', '/rubrica', {'nombre': 'Rúbrica QA FA', 'criterios': [{'id': 'c', 'descripcion': 'Criterio', 'puntaje': 1}],
                                                  'preguntas': [{'idPregunta': preg, 'valorPregunta': 5.00, 'criterio': 'c'}]}, 200)
    escribir('publicar caso', 'POST', '/publicar', None, 200)
    return caso, preg, opc, rub['idRubrica']


def programar(caso, titulo):
    ahora = datetime.datetime.now(datetime.timezone.utc)
    s, _ = paso(f'[{titulo}] programar sesión', 'POST', '/m4/sesiones', 201, {
        'casoId': caso, 'titulo': titulo, 'mensajePersonalizado': 'Convocatoria QA FA',
        'fechaInicio': (ahora + datetime.timedelta(seconds=75)).isoformat(),
        'fechaFin': (ahora + datetime.timedelta(hours=2)).isoformat(),
        'tiempoMaximoParticipacionSegundos': 1800, 'lugarFisico': 'Laboratorio QA aislado'}, dt)
    sid = s.get('idSesion', s.get('id'))
    paso(f'[{titulo}] convocar estudiante', 'POST', f'/m4/sesiones/{sid}/convocatorias', 201, {'estudianteId': estudiante['idEstudiante']}, dt)
    return sid, ahora


# --- FA-03 · Narrativa docente ----------------------------------------------------------------------------------
casoN, pregN, opcN, rubN = crear_caso('Caso interactivo FA')
paso('narrativa: consulta inicial vacía', 'GET', f'/v1/casos/{casoN}/narrativa', 200, token=dt)
paso('narrativa: sin borrador no se publica', 'POST', f'/v1/casos/{casoN}/narrativa/publicar', 409, token=dt)
malo = guion('Dra. Rivas'); malo['personajes'][0]['recursoVisual'] = 'npc:no-existe'
r, _ = paso('narrativa: recurso visual inexistente rechazado', 'PUT', f'/v1/casos/{casoN}/narrativa', 422, crudo=json.dumps(malo), token=dt)
nota('422 indica RECURSO_VISUAL_NO_CATALOGADO', 'RECURSO_VISUAL_NO_CATALOGADO' in json.dumps(r), errores=r.get('errores'))
paso('narrativa: estudiante sin Bearer no guarda', 'PUT', f'/v1/casos/{casoN}/narrativa', 401, crudo=json.dumps(guion('X')))
paso('narrativa: administrador no guarda caso ajeno', 'PUT', f'/v1/casos/{casoN}/narrativa', 403, crudo=json.dumps(guion('X')), token=at)
b1, _ = paso('narrativa: guardar borrador v1', 'PUT', f'/v1/casos/{casoN}/narrativa', 200, crudo=json.dumps(guion('Dra. Rivas')), token=dt)
v, _ = paso('narrativa: recuperar borrador', 'GET', f'/v1/casos/{casoN}/narrativa', 200, token=dt)
nota('borrador recuperado idéntico', v['borrador']['idGuion'] == b1['idGuion'] and v['borrador']['definicion']['personajes'][0]['nombre'] == 'Dra. Rivas'
     and v['publicado'] is None)
p1, _ = paso('narrativa: publicar v1', 'POST', f'/v1/casos/{casoN}/narrativa/publicar', 200, token=dt)
nota('v1 publicada', p1['estado'] == 'Publicado' and p1['idGuion'] == b1['idGuion'], version=p1['version'], hash=p1['hashDefinicion'])

# Caso tradicional (sin guion)
casoT, pregT, opcT, rubT = crear_caso('Caso tradicional FA')

sidN, ahoraN = programar(casoN, 'Sesión interactiva FA')
paso('narrativa: caso programado bloquea nuevos borradores', 'PUT', f'/v1/casos/{casoN}/narrativa', 409, crudo=json.dumps(guion('Otra')), token=dt)
sidT, ahoraT = programar(casoT, 'Sesión tradicional FA')

# --- Estudiante: código DD-02 B por Mailpit -----------------------------------------------------------------------
vistos = {m['ID'] for m in json.load(urllib.request.urlopen(MAIL + '/api/v1/messages')).get('messages', [])}
op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
ch, _ = paso('estudiante solicita código', 'POST', '/v1/acceso-estudiante/solicitar', 202, {'correo': CORREO_EST}, opener=op)
codigo = None
for _ in range(60):
    for m in json.load(urllib.request.urlopen(MAIL + '/api/v1/messages')).get('messages', []):
        if m['ID'] not in vistos and any(t.get('Address') == CORREO_EST for t in m.get('To', [])):
            txt = json.load(urllib.request.urlopen(MAIL + '/api/v1/message/' + m['ID'])).get('Text', '')
            mm = re.search(r'(?<!\d)(\d{8})(?!\d)', txt); codigo = mm.group(1) if mm else codigo
    if codigo: break
    time.sleep(0.5)
nota('código recibido en Mailpit', bool(codigo))
paso('estudiante valida código', 'POST', '/v1/acceso-estudiante/validar', 204, {'challengeId': ch['challengeId'], 'codigo': codigo}, opener=op)

for sid, ahora in ((sidN, ahoraN), (sidT, ahoraT)):
    espera = (ahora + datetime.timedelta(seconds=80) - datetime.datetime.now(datetime.timezone.utc)).total_seconds()
    if espera > 0: time.sleep(espera)
    paso('docente abre la sesión', 'PATCH', f'/m4/sesiones/{sid}/estado', 200, {'nuevoEstado': 'EnCurso'}, dt)

# --- FA-04 · Intento interactivo -----------------------------------------------------------------------------------
ini, _ = paso('interactivo: iniciar intento', 'POST', f'/v1/estudiantes/sesiones/{sidN}/intentos', 201, opener=op)
iN = ini['intento']['idIntento']
f, _ = paso('interactivo: fase', 'GET', f'/v1/estudiantes/intentos/{iN}/fase', 200, opener=op)
nota('fase EXPLORACION', f['fase'] == 'EXPLORACION' and f['estadoIntento'] == 'EnCurso', fase=f['fase'])
n1, _ = paso('interactivo: guion autorizado (P1)', 'GET', f'/v1/estudiantes/intentos/{iN}/narrativa', 200, opener=op)
nota('P1 = publicación fijada v1', n1['idGuion'] == p1['idGuion'] and n1['version'] == p1['version'] and n1['hashDefinicion'] == p1['hashDefinicion'],
     respuesta_real={k: n1[k] for k in ('idGuion', 'version', 'hashDefinicion')})
nota('P1 sin datos académicos', not re.search(r'esCorrecta|explicacion|idPregunta|idOpcion', json.dumps(n1['definicion'])))
paso('interactivo: P1 sin cookie', 'GET', f'/v1/estudiantes/intentos/{iN}/narrativa', 401)
paso('interactivo: P1 con Bearer de personal', 'GET', f'/v1/estudiantes/intentos/{iN}/narrativa', 401, token=dt)
paso('interactivo: P1 de intento inexistente', 'GET', f'/v1/estudiantes/intentos/{uuid.uuid4()}/narrativa', (403, 404), opener=op)
paso('interactivo: reanudar conserva el intento', 'POST', f'/v1/estudiantes/sesiones/{sidN}/intentos', 200, opener=op)
n2, _ = paso('interactivo: P1 tras reanudar', 'GET', f'/v1/estudiantes/intentos/{iN}/narrativa', 200, opener=op)
nota('mismo guion tras reanudar', n2['idGuion'] == n1['idGuion'] and n2['hashDefinicion'] == n1['hashDefinicion'])
# R2: sin transición no hay preguntas ni respuestas
paso('R2: contenido bloqueado en EXPLORACION', 'GET', f'/v1/estudiantes/intentos/{iN}/contenido', 409, opener=op)
paso('R2: respuesta bloqueada en EXPLORACION', 'PUT', f'/v1/estudiantes/intentos/{iN}/respuestas/{pregN}', 409,
     {'idOpcionSeleccionada': opcN, 'revisionEsperada': 0}, opener=op)
paso('R2: P3 sin Origin autorizado', 'POST', f'/v1/estudiantes/intentos/{iN}/cuestionario', (401, 403), opener=None)
c1, _ = paso('R2: Finalizar investigación (P3)', 'POST', f'/v1/estudiantes/intentos/{iN}/cuestionario', 200, opener=op)
c2, _ = paso('R2: P3 idempotente', 'POST', f'/v1/estudiantes/intentos/{iN}/cuestionario', 200, opener=op)
nota('P3 idempotente', c1['yaIniciado'] is False and c2['yaIniciado'] is True and c1['fechaInicioCuestionario'] == c2['fechaInicioCuestionario'])
paso('R2: P1 cerrada en CUESTIONARIO', 'GET', f'/v1/estudiantes/intentos/{iN}/narrativa', 409, opener=op)
paso('interactivo: contenido tras transición', 'GET', f'/v1/estudiantes/intentos/{iN}/contenido', 200, opener=op)
paso('interactivo: responder', 'PUT', f'/v1/estudiantes/intentos/{iN}/respuestas/{pregN}', 200, {'idOpcionSeleccionada': opcN, 'revisionEsperada': 0}, opener=op)
paso('interactivo: completitud', 'GET', f'/v1/estudiantes/intentos/{iN}/completitud', 200, opener=op)
paso('interactivo: finalizar', 'POST', f'/v1/estudiantes/intentos/{iN}/finalizar', 200, opener=op)
paso('interactivo: evaluar', 'POST', f'/v1/evaluacion/intentos/{iN}', 201, {'idRubrica': rubN}, dt)
paso('interactivo: liberar', 'POST', f'/v1/evaluacion/intentos/{iN}/liberacion', 201, token=dt)
paso('interactivo: resultado del estudiante', 'GET', f'/v1/estudiantes/intentos/{iN}/calificacion', 200, opener=op)

# --- FA-05 · Regresión tradicional ----------------------------------------------------------------------------------
it, _ = paso('tradicional: iniciar intento', 'POST', f'/v1/estudiantes/sesiones/{sidT}/intentos', 201, opener=op)
iT = it['intento']['idIntento']
ft, _ = paso('tradicional: fase', 'GET', f'/v1/estudiantes/intentos/{iT}/fase', 200, opener=op)
nota('fase SIN_FASES', ft['fase'] == 'SIN_FASES')
paso('tradicional: sin narrativa', 'GET', f'/v1/estudiantes/intentos/{iT}/narrativa', 409, opener=op)
paso('tradicional: contenido directo', 'GET', f'/v1/estudiantes/intentos/{iT}/contenido', 200, opener=op)
paso('tradicional: responder sin transición', 'PUT', f'/v1/estudiantes/intentos/{iT}/respuestas/{pregT}', 200,
     {'idOpcionSeleccionada': opcT, 'revisionEsperada': 0}, opener=op)
paso('tradicional: P3 no aplica', 'POST', f'/v1/estudiantes/intentos/{iT}/cuestionario', 409, opener=op)
paso('tradicional: finalizar', 'POST', f'/v1/estudiantes/intentos/{iT}/finalizar', 200, opener=op)
paso('tradicional: evaluar', 'POST', f'/v1/evaluacion/intentos/{iT}', 201, {'idRubrica': rubT}, dt)
paso('tradicional: liberar', 'POST', f'/v1/evaluacion/intentos/{iT}/liberacion', 201, token=dt)
paso('tradicional: resultado del estudiante', 'GET', f'/v1/estudiantes/intentos/{iT}/calificacion', 200, opener=op)
time.sleep(8)
avisos = [m['Subject'] for m in json.load(urllib.request.urlopen(MAIL + '/api/v1/messages')).get('messages', [])
          if any(t.get('Address') == CORREO_EST for t in m.get('To', [])) and m['ID'] not in vistos]
nota('notificaciones de calificación (RF-27)', sum('Calificación disponible' in s for s in avisos) >= 2, asuntos=avisos)
print(json.dumps({'pasos': len(pasos), 'aprobados': sum(1 for p in pasos if p.get('aprobada')),
                  'idGuion': p1['idGuion'], 'intentoInteractivo': iN, 'intentoTradicional': iT}, ensure_ascii=False))
