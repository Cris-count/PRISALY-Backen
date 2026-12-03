// Pega como Pre-request de una solicitud no destructiva o úsalo manualmente en Postman.
// NO modifica backend/BD; conserva baseUrl, origen, adminEmail/adminPassword, correoNuevo,
// passwordDocenteNuevo, nombreAlta, correoAlta, altaEstudiantePor y mecanismos Cookie Jar/Gmail.
const DYNAMIC = [
  'tokenAdmin','tokenDocente','accessToken','idAdmin','idNuevo','idDocente',
  'idCrearCaso','idConsultarCaso','idModificarCaso','idPublicarCaso','idGestionarSesion','idsPermisosAsignados',
  'idCaso','idEscenario','idPregunta','idOpcion','idOpcionCorrecta','idOpcionIncorrecta','idOpcionSeleccionada','idRubrica','etag',
  'sesionId','idSesion','idConvocatoria','convocatoriaId','idEstudiante','idEstudianteCreado','estudianteId','correoEstudiante',
  'idEstudianteCreado','idIntento','idIntentoAnterior','idIntentoConsiderado','idParticipacion',
  'revisionEsperada','revisionAnterior','idCalificacion','idRetroalimentacion','challengeId','codigo',
  'idGuion','hashGuion','idAlterno','sesionSecundaria','correoPrincipal','mensajesPrevios'
];
for (const key of [...new Set(DYNAMIC)]) pm.environment.unset(key);
// Reanudación autorizada: no resetear cuando el usuario quiera conservar un idIntento validado; en campaña nueva, ejecutar este script.
