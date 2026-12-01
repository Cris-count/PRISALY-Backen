"""DC-DIA-INTEGRACION-03 · Pruebas complementarias del Backend narrativo (cierre del Paso 1).

Uso: python recorrido_complementario.py <base-portal> <base-mailpit> <evidencia.json> <proyecto-compose>
  ej.: python recorrido_complementario.py http://localhost:18375 http://localhost:18330 evid.json prisaly-narrativa-qa

Cubre lo que el recorrido de 84 pasos (recorrido_narrativa.py) no cubría:
  1. Acceso HTTP de un estudiante al intento de otro (P1, P2, P3, contenido) -> 403.
  2. Recuperación del guion docente y del guion fijado al intento después de reiniciar el Backend.
  3. Persistencia después de reiniciar PostgreSQL.
  4. Protección de la narrativa después de programar el caso (guardar y publicar -> 409 CONTENIDO_BLOQUEADO).
Solo endpoints oficiales y datos sintéticos; los reinicios usan `docker restart` sobre los contenedores del proyecto
indicado (nunca dc105). No escribe por SQL ni elimina volúmenes.
"""
import datetime, http.cookiejar, json, re, subprocess, sys, time, urllib.error, urllib.request, uuid

BASE = sys.argv[1].rstrip('/') + '/api'
MAIL = sys.argv[2].rstrip('/')
EVID = sys.argv[3]
PROYECTO = sys.argv[4]
assert 'dc105' not in PROYECTO, 'Prohibido reiniciar dc105'
ORIGIN = 'http://localhost:18175'
CORREO_A = 'estudiante.dc106@prisaly.test'
CORREO_B = 'estudiante.fa06b@prisaly.test'
pasos = []


def guardar():
    open(EVID, 'w', encoding='utf8').write(json.dumps(pasos, indent=1, ensure_ascii=False))


def paso(nombre, metodo, ruta, esperado, data=None, token=None, opener=None, etag=None, crudo=None, codigo=None):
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
    cod = body.get('code') if isinstance(body, dict) else None
    ok = (r.code == esperado if isinstance(esperado, int) else r.code in esperado) and (codigo is None or cod == codigo)
    pasos.append({'paso': nombre, 'metodo': metodo, 'ruta': re.sub(r'[0-9a-f]{8}-[0-9a-f-]{27}', '{id}', ruta),
                  'esperado': esperado if codigo is None else f'{esperado} {codigo}', 'estado': r.code,
                  'aprobada': ok, 'codigo': cod})
    guardar()
    assert ok, f'{nombre}: {metodo} {ruta} -> {r.code} {cod} (esperado {esperado} {codigo or ""}) {raw[:400]!r}'
    return body, r.headers.get('ETag')


def nota(nombre, aprobada, **extra):
    pasos.append({'paso': nombre, 'aprobada': aprobada, **extra}); guardar()
    assert aprobada, f'{nombre}: {extra}'


def guion(nombre_doctor, texto):
    return {
        'formato': 'prisaly-guion-1', 'inicio': 'hospital',
        'espacios': [{'idEspacio': 'hospital', 'titulo': 'Hospital', 'recursoVisual': 'edificio:hospital'}],
        'personajes': [{'idPersonaje': 'doctor', 'nombre': nombre_doctor, 'rol': 'Médica de guardia',
                        'recursoVisual': 'npc:hosp-npc-doctor', 'expresionInicial': 'serena'}],
        'intervenciones': [{'idIntervencion': 'saludo', 'idEspacio': 'hospital', 'idPersonaje': 'doctor',
                            'dialogos': [{'idPersonaje': 'doctor', 'texto': texto}],
                            'consecuencias': [{'tipo': 'marca', 'marca': 'saludo-hecho', 'valor': True}]}]}


def reiniciar(servicio):
    nombre = f'{PROYECTO}-{servicio}-1'
    t0 = time.time()
    subprocess.run(['docker', 'restart', nombre], check=True, capture_output=True)
    for _ in range(120):
        estado = subprocess.run(['docker', 'inspect', '-f', '{{.State.Health.Status}}', nombre],
                                capture_output=True, text=True).stdout.strip()
        if estado == 'healthy':
            break
        time.sleep(1)
    # El Backend debe responder por el proxy (tras reiniciar PostgreSQL, Hikari tiene que reconectar).
    for _ in range(90):
        try:
            if urllib.request.urlopen(BASE + '/health', timeout=5).status == 200:
                break
        except Exception:
            pass
        time.sleep(1)
    nota(f'reinicio de {servicio}', estado == 'healthy', contenedor=nombre, segundos=round(time.time() - t0, 1))


def sesion_estudiante(correo):
    vistos = {m['ID'] for m in json.load(urllib.request.urlopen(MAIL + '/api/v1/messages?limit=500')).get('messages', [])}
    op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    ch, _ = paso(f'{correo}: solicita código', 'POST', '/v1/acceso-estudiante/solicitar', 202, {'correo': correo}, opener=op)
    codigo = None
    for _ in range(60):
        for m in json.load(urllib.request.urlopen(MAIL + '/api/v1/messages?limit=500')).get('messages', []):
            if m['ID'] not in vistos and any(t.get('Address') == correo for t in m.get('To', [])):
                txt = json.load(urllib.request.urlopen(MAIL + '/api/v1/message/' + m['ID'])).get('Text', '')
                mm = re.search(r'(?<!\d)(\d{8})(?!\d)', txt); codigo = mm.group(1) if mm else codigo
        if codigo: break
        time.sleep(0.5)
    nota(f'{correo}: código recibido en Mailpit', bool(codigo))
    paso(f'{correo}: valida código', 'POST', '/v1/acceso-estudiante/validar', 204, {'challengeId': ch['challengeId'], 'codigo': codigo}, opener=op)
    return op


# --- Personal y estudiantes ---------------------------------------------------------------------------------------
at = paso('admin acceso rápido QA', 'POST', '/v1/qa/acceso-rapido/personal/administrador', 200)[0]['accessToken']
dt = paso('docente acceso rápido QA', 'POST', '/v1/qa/acceso-rapido/personal/docente', 200)[0]['accessToken']
estA = paso('admin busca estudiante A', 'GET', '/v1/admin/estudiantes?correo=' + CORREO_A, 200, token=at)[0]['items'][0]
b = paso('admin busca estudiante B', 'GET', '/v1/admin/estudiantes?correo=' + CORREO_B, 200, token=at)[0]['items']
estB = b[0] if b else paso('admin da de alta estudiante B (sintético)', 'POST', '/v1/admin/estudiantes', 201,
                           {'nombre': 'Estudiante QA FA06 B', 'correo': CORREO_B}, at)[0]

# --- Caso interactivo con guion publicado -------------------------------------------------------------------------
caso, esc, preg, opc = (str(uuid.uuid4()) for _ in range(4))
paso('crear caso', 'POST', '/v1/casos', 201, {'idCaso': caso, 'titulo': 'Caso complementario FA-06', 'tiempoEstimadoSegundos': 600}, dt)


def escribir(nombre, metodo, sufijo, data, esperado):
    _, tag = paso('leer caso (ETag)', 'GET', '/v1/casos/' + caso, 200, token=dt)
    return paso(nombre, metodo, '/v1/casos/' + caso + sufijo, esperado, data, dt, etag=tag)[0]


escribir('escenario', 'POST', '/escenarios', {'idEscenario': esc, 'orden': 1}, 201)
escribir('pregunta', 'POST', f'/escenarios/{esc}/preguntas', {'idPregunta': preg, 'enunciado': 'Pregunta QA FA-06', 'orden': 1}, 201)
escribir('opción', 'POST', f'/preguntas/{preg}/opciones', {'idOpcion': opc, 'texto': 'Alternativa QA', 'esCorrecta': True,
                                                         'explicacion': 'Explicación QA', 'orden': 1}, 201)
escribir('rúbrica', 'PUT', '/rubrica', {'nombre': 'Rúbrica QA FA-06', 'criterios': [{'id': 'c', 'descripcion': 'Criterio', 'puntaje': 1}],
                                        'preguntas': [{'idPregunta': preg, 'valorPregunta': 5.00, 'criterio': 'c'}]}, 200)
escribir('publicar caso', 'POST', '/publicar', None, 200)
b1 = paso('guardar borrador', 'PUT', f'/v1/casos/{caso}/narrativa', 200, crudo=json.dumps(guion('Dra. Rivas', 'Texto FA-06 v1')), token=dt)[0]
pub = paso('publicar guion', 'POST', f'/v1/casos/{caso}/narrativa/publicar', 200, token=dt)[0]

ahora = datetime.datetime.now(datetime.timezone.utc)
s = paso('programar sesión', 'POST', '/m4/sesiones', 201, {
    'casoId': caso, 'titulo': 'Sesión complementaria FA-06', 'mensajePersonalizado': 'Convocatoria QA FA-06',
    'fechaInicio': (ahora + datetime.timedelta(seconds=75)).isoformat(),
    'fechaFin': (ahora + datetime.timedelta(hours=2)).isoformat(),
    'tiempoMaximoParticipacionSegundos': 1800, 'lugarFisico': 'Laboratorio QA aislado'}, dt)[0]
sid = s.get('idSesion', s.get('id'))
for e, n in ((estA, 'A'), (estB, 'B')):
    paso(f'convocar estudiante {n}', 'POST', f'/m4/sesiones/{sid}/convocatorias', 201, {'estudianteId': e['idEstudiante']}, dt)

# --- 4. Protección de la narrativa tras programar -------------------------------------------------------------------
paso('[4] guardar tras programar', 'PUT', f'/v1/casos/{caso}/narrativa', 409, crudo=json.dumps(guion('Otra', 'Cambio no autorizado')),
     token=dt, codigo='CONTENIDO_BLOQUEADO')
paso('[4] publicar tras programar', 'POST', f'/v1/casos/{caso}/narrativa/publicar', 409, token=dt, codigo='CONTENIDO_BLOQUEADO')
v = paso('[4] narrativa intacta tras los intentos', 'GET', f'/v1/casos/{caso}/narrativa', 200, token=dt)[0]
nota('[4] publicado sin cambios', v['publicado']['idGuion'] == pub['idGuion'] and v['publicado']['hashDefinicion'] == pub['hashDefinicion'])

# --- Estudiantes ----------------------------------------------------------------------------------------------------
opA = sesion_estudiante(CORREO_A)
opB = sesion_estudiante(CORREO_B)
espera = (ahora + datetime.timedelta(seconds=80) - datetime.datetime.now(datetime.timezone.utc)).total_seconds()
if espera > 0: time.sleep(espera)
paso('docente abre la sesión', 'PATCH', f'/m4/sesiones/{sid}/estado', 200, {'nuevoEstado': 'EnCurso'}, dt)
iA = paso('A inicia intento', 'POST', f'/v1/estudiantes/sesiones/{sid}/intentos', 201, opener=opA)[0]['intento']['idIntento']
n0 = paso('A obtiene P1', 'GET', f'/v1/estudiantes/intentos/{iA}/narrativa', 200, opener=opA)[0]

# --- 1. Intento de otro estudiante ----------------------------------------------------------------------------------
paso('[1] B lee la fase del intento de A', 'GET', f'/v1/estudiantes/intentos/{iA}/fase', 403, opener=opB, codigo='FORBIDDEN')
paso('[1] B lee el guion del intento de A', 'GET', f'/v1/estudiantes/intentos/{iA}/narrativa', 403, opener=opB, codigo='FORBIDDEN')
paso('[1] B intenta Finalizar investigación de A', 'POST', f'/v1/estudiantes/intentos/{iA}/cuestionario', 403, opener=opB, codigo='FORBIDDEN')
paso('[1] B lee el contenido del intento de A', 'GET', f'/v1/estudiantes/intentos/{iA}/contenido', 403, opener=opB)
fA = paso('[1] la fase de A no cambió', 'GET', f'/v1/estudiantes/intentos/{iA}/fase', 200, opener=opA)[0]
nota('[1] A sigue en EXPLORACION', fA['fase'] == 'EXPLORACION')


def comprobar(etiqueta, token_perdido):
    global dt
    if token_perdido:
        # TD-M1-AUTH-PROVISIONAL: los Bearer de personal viven en memoria y se pierden al reiniciar la JVM (documentado).
        paso(f'[{etiqueta}] Bearer anterior invalidado (TD-M1-AUTH-PROVISIONAL)', 'GET', f'/v1/casos/{caso}/narrativa', 401, token=dt)
        dt = paso(f'[{etiqueta}] docente vuelve a autenticarse', 'POST', '/v1/qa/acceso-rapido/personal/docente', 200)[0]['accessToken']
    d = paso(f'[{etiqueta}] docente recupera la narrativa', 'GET', f'/v1/casos/{caso}/narrativa', 200, token=dt)[0]
    nota(f'[{etiqueta}] guion docente idéntico', d['publicado']['idGuion'] == pub['idGuion']
         and d['publicado']['hashDefinicion'] == pub['hashDefinicion']
         and d['publicado']['definicion']['intervenciones'][0]['dialogos'][0]['texto'] == 'Texto FA-06 v1')
    f = paso(f'[{etiqueta}] A consulta la fase', 'GET', f'/v1/estudiantes/intentos/{iA}/fase', 200, opener=opA)[0]
    n = paso(f'[{etiqueta}] A recupera el guion autorizado', 'GET', f'/v1/estudiantes/intentos/{iA}/narrativa', 200, opener=opA)[0]
    nota(f'[{etiqueta}] P1 idéntico y fase EXPLORACION', f['fase'] == 'EXPLORACION' and n['idGuion'] == n0['idGuion']
         and n['hashDefinicion'] == n0['hashDefinicion'], hash=n['hashDefinicion'])
    paso(f'[{etiqueta}] B sigue sin acceso', 'GET', f'/v1/estudiantes/intentos/{iA}/narrativa', 403, opener=opB)


# --- 2. Reinicio del Backend ----------------------------------------------------------------------------------------
reiniciar('backend')
comprobar('2', True)
# --- 3. Reinicio de PostgreSQL --------------------------------------------------------------------------------------
reiniciar('postgres')
comprobar('3', False)

# Cierre del intento para no dejarlo abierto
paso('A Finaliza investigación', 'POST', f'/v1/estudiantes/intentos/{iA}/cuestionario', 200, opener=opA)
paso('A responde', 'PUT', f'/v1/estudiantes/intentos/{iA}/respuestas/{preg}', 200, {'idOpcionSeleccionada': opc, 'revisionEsperada': 0}, opener=opA)
paso('A finaliza', 'POST', f'/v1/estudiantes/intentos/{iA}/finalizar', 200, opener=opA)
print(json.dumps({'pasos': len(pasos), 'aprobados': sum(1 for p in pasos if p.get('aprobada')), 'caso': caso,
                  'idGuion': pub['idGuion'], 'intentoA': iA}, ensure_ascii=False))
