-- DC-CIERRE-EVALUACION-FINAL-02 · Excepción controlada y auditada a F303 (V007) para recuperar la evaluación de casos
-- publicados antes de que M3 exigiera el valor de cada pregunta (M6 rechaza con PESOS_INCOMPLETOS).
--
-- Alcance estricto:
--  * No modifica V007 ni elimina/desactiva tr_rubricapregunta_bloqueo_f303: se reemplaza el cuerpo de la función
--    prisaly_proteger_contenido_f303 con la lógica original íntegra más UNA rama acotada.
--  * La rama solo admite INSERT en "RubricaPregunta" (nunca UPDATE/DELETE, nunca Escenario/Pregunta/Opción/Rubrica/Caso)
--    y solo dentro de la MISMA transacción que registró la recuperación auditada del caso, para una pregunta incluida
--    en esa recuperación y con el valor exacto auditado, sin calificaciones del caso.
--  * La recuperación es única por caso, de solo inserción, del docente propietario, con motivo, y al confirmar la
--    transacción deben existir exactamente los valores auditados (restricción diferida).
BEGIN;

CREATE TABLE public."RecuperacionValoresRubrica" (
  "idRecuperacion"     uuid        NOT NULL,
  "idCaso"             uuid        NOT NULL,
  "idRubrica"          uuid        NOT NULL,
  "idDocente"          uuid        NOT NULL,
  "motivo"             text        NOT NULL,
  "valores"            jsonb       NOT NULL,
  "fechaRecuperacion"  timestamptz NOT NULL DEFAULT now(),
  "idTransaccion"      xid8        NOT NULL DEFAULT pg_current_xact_id(),
  CONSTRAINT "pk_recuperacionvaloresrubrica" PRIMARY KEY ("idRecuperacion"),
  CONSTRAINT "uq_recuperacionvaloresrubrica_idcaso" UNIQUE ("idCaso"),
  CONSTRAINT "fk_recuperacionvaloresrubrica_idcaso" FOREIGN KEY ("idCaso") REFERENCES public."Caso" ("idCaso") ON DELETE RESTRICT,
  CONSTRAINT "fk_recuperacionvaloresrubrica_idrubrica" FOREIGN KEY ("idRubrica") REFERENCES public."Rubrica" ("idRubrica") ON DELETE RESTRICT,
  CONSTRAINT "fk_recuperacionvaloresrubrica_iddocente" FOREIGN KEY ("idDocente") REFERENCES public."Usuario" ("idUsuario") ON DELETE RESTRICT,
  CONSTRAINT "ck_recuperacionvaloresrubrica_motivo" CHECK (char_length(btrim("motivo")) BETWEEN 10 AND 2000),
  CONSTRAINT "ck_recuperacionvaloresrubrica_valores" CHECK (jsonb_typeof("valores") = 'object' AND "valores" <> '{}'::jsonb)
);

-- Preguntas del caso todavía sin valor en su rúbrica.
CREATE OR REPLACE FUNCTION public.prisaly_preguntas_sin_valor_f303r(p_caso uuid, p_rubrica uuid)
RETURNS SETOF uuid LANGUAGE sql STABLE SET search_path=pg_catalog,public AS $fn$
  SELECT q."idPregunta" FROM public."Pregunta" q JOIN public."Escenario" e ON e."idEscenario"=q."idEscenario"
  WHERE e."idCaso"=p_caso
    AND NOT EXISTS (SELECT 1 FROM public."RubricaPregunta" rp WHERE rp."idRubrica"=p_rubrica AND rp."idPregunta"=q."idPregunta")
$fn$;

-- Calificaciones que la recuperación podría alterar: de la rúbrica o de cualquier intento de las sesiones del caso.
CREATE OR REPLACE FUNCTION public.prisaly_calificaciones_caso_f303r(p_caso uuid, p_rubrica uuid)
RETURNS bigint LANGUAGE sql STABLE SET search_path=pg_catalog,public AS $fn$
  SELECT count(*) FROM public."Calificacion" ca
  WHERE ca."idRubrica"=p_rubrica
     OR ca."idIntento" IN (SELECT i."idIntento" FROM public."Intento" i
         JOIN public."Participacion" pa ON pa."idParticipacion"=i."idParticipacion"
         JOIN public."Convocatoria" co ON co."idConvocatoria"=pa."idConvocatoria"
         JOIN public."Sesion" se ON se."idSesion"=co."idSesion" WHERE se."idCaso"=p_caso)
$fn$;

-- Elegibilidad y forma de la recuperación, validadas en la base (no solo en el Backend).
CREATE OR REPLACE FUNCTION public.prisaly_validar_recuperacion_f303r()
RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog,public AS $fn$
DECLARE v_caso record; v_faltan uuid[]; v_claves text[]; v_clave text; v_valor numeric;
BEGIN
 IF TG_OP<>'INSERT' THEN
   RAISE EXCEPTION 'La recuperación de valores es inmutable' USING ERRCODE='23514',CONSTRAINT='tr_recuperacion_inmutable_f303r';
 END IF;
 SELECT c."estado", c."idDocente" INTO v_caso FROM public."Caso" c WHERE c."idCaso"=NEW."idCaso" FOR UPDATE;
 IF NOT FOUND OR v_caso."estado"<>'Publicado' THEN
   RAISE EXCEPTION 'Solo un caso publicado admite la recuperación' USING ERRCODE='23514',CONSTRAINT='tr_recuperacion_valida_f303r';
 END IF;
 IF v_caso."idDocente" IS DISTINCT FROM NEW."idDocente" THEN
   RAISE EXCEPTION 'Solo el docente propietario recupera los valores' USING ERRCODE='23514',CONSTRAINT='tr_recuperacion_valida_f303r';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM public."Rubrica" r WHERE r."idRubrica"=NEW."idRubrica" AND r."idCaso"=NEW."idCaso") THEN
   RAISE EXCEPTION 'La rúbrica no pertenece al caso' USING ERRCODE='23514',CONSTRAINT='tr_recuperacion_valida_f303r';
 END IF;
 IF public.prisaly_calificaciones_caso_f303r(NEW."idCaso", NEW."idRubrica") > 0 THEN
   RAISE EXCEPTION 'El caso tiene calificaciones: la recuperación las alteraría' USING ERRCODE='23514',CONSTRAINT='tr_recuperacion_valida_f303r';
 END IF;
 SELECT coalesce(array_agg(f ORDER BY f), '{}') INTO v_faltan FROM public.prisaly_preguntas_sin_valor_f303r(NEW."idCaso", NEW."idRubrica") f;
 SELECT coalesce(array_agg(k ORDER BY k), '{}') INTO v_claves FROM jsonb_object_keys(NEW."valores") k;
 IF cardinality(v_faltan)=0 OR v_claves IS DISTINCT FROM (SELECT array_agg(f::text ORDER BY f::text) FROM unnest(v_faltan) f) THEN
   RAISE EXCEPTION 'Los valores deben cubrir exactamente las preguntas sin valor' USING ERRCODE='23514',CONSTRAINT='tr_recuperacion_valida_f303r';
 END IF;
 FOREACH v_clave IN ARRAY v_claves LOOP
   IF jsonb_typeof(NEW."valores"->v_clave)<>'number' THEN
     RAISE EXCEPTION 'Valor no numérico' USING ERRCODE='23514',CONSTRAINT='tr_recuperacion_valida_f303r';
   END IF;
   v_valor := (NEW."valores"->>v_clave)::numeric;
   IF v_valor<=0 OR v_valor>999999.99 OR v_valor<>round(v_valor,2) THEN
     RAISE EXCEPTION 'Valor fuera de NUMERIC(8,2) positivo' USING ERRCODE='23514',CONSTRAINT='tr_recuperacion_valida_f303r';
   END IF;
 END LOOP;
 NEW."fechaRecuperacion" := now();
 NEW."idTransaccion" := pg_current_xact_id();
 RETURN NEW;
END $fn$;
CREATE TRIGGER tr_recuperacion_valida_f303r BEFORE INSERT OR UPDATE OR DELETE ON public."RecuperacionValoresRubrica"
  FOR EACH ROW EXECUTE FUNCTION public.prisaly_validar_recuperacion_f303r();

-- Al confirmar: deben existir exactamente los valores auditados (ni parciales ni distintos).
CREATE OR REPLACE FUNCTION public.prisaly_completar_recuperacion_f303r()
RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog,public AS $fn$
DECLARE v_clave text;
BEGIN
 FOR v_clave IN SELECT jsonb_object_keys(NEW."valores") LOOP
   IF NOT EXISTS (SELECT 1 FROM public."RubricaPregunta" rp WHERE rp."idRubrica"=NEW."idRubrica"
                    AND rp."idPregunta"=v_clave::uuid AND rp."valorPregunta"=(NEW."valores"->>v_clave)::numeric) THEN
     RAISE EXCEPTION 'La recuperación no incorporó exactamente los valores auditados'
       USING ERRCODE='23514',CONSTRAINT='tr_recuperacion_completa_f303r';
   END IF;
 END LOOP;
 RETURN NULL;
END $fn$;
CREATE CONSTRAINT TRIGGER tr_recuperacion_completa_f303r AFTER INSERT ON public."RecuperacionValoresRubrica"
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.prisaly_completar_recuperacion_f303r();

-- ¿Este INSERT de RubricaPregunta pertenece a la recuperación auditada de ESTA transacción?
CREATE OR REPLACE FUNCTION public.prisaly_recuperacion_vigente_f303r(p_caso uuid, p_rubrica uuid, p_pregunta uuid, p_valor numeric)
RETURNS boolean LANGUAGE sql STABLE SET search_path=pg_catalog,public AS $fn$
  SELECT EXISTS (SELECT 1 FROM public."RecuperacionValoresRubrica" r
      WHERE r."idCaso"=p_caso AND r."idRubrica"=p_rubrica AND r."idTransaccion"=pg_current_xact_id()
        AND r."valores" ? p_pregunta::text AND (r."valores"->>p_pregunta::text)::numeric=p_valor)
     AND public.prisaly_calificaciones_caso_f303r(p_caso, p_rubrica)=0
$fn$;

-- F303 (V007) íntegro, más la única excepción anterior.
CREATE OR REPLACE FUNCTION public.prisaly_proteger_contenido_f303()
RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog,public AS $fn$
DECLARE v_old uuid; v_new uuid; v_caso uuid; v_bloqueo timestamptz;
BEGIN
 IF TG_TABLE_NAME='Escenario' THEN
  IF TG_OP<>'INSERT' THEN v_old=OLD."idCaso"; END IF;
  IF TG_OP<>'DELETE' THEN v_new=NEW."idCaso"; END IF;
 ELSIF TG_TABLE_NAME='Pregunta' THEN
  IF TG_OP<>'INSERT' THEN v_old=public.prisaly_caso_contenido_f303('Pregunta',OLD."idPregunta"); END IF;
  IF TG_OP<>'DELETE' THEN SELECT "idCaso" INTO v_new FROM public."Escenario" WHERE "idEscenario"=NEW."idEscenario"; END IF;
 ELSIF TG_TABLE_NAME='OpcionRespuesta' THEN
  IF TG_OP<>'INSERT' THEN v_old=public.prisaly_caso_contenido_f303('OpcionRespuesta',OLD."idOpcion"); END IF;
  IF TG_OP<>'DELETE' THEN SELECT e."idCaso" INTO v_new FROM public."Pregunta" q JOIN public."Escenario" e ON e."idEscenario"=q."idEscenario" WHERE q."idPregunta"=NEW."idPregunta"; END IF;
 ELSIF TG_TABLE_NAME='Rubrica' THEN
  IF TG_OP<>'INSERT' THEN v_old=OLD."idCaso"; END IF;
  IF TG_OP<>'DELETE' THEN v_new=NEW."idCaso"; END IF;
 ELSIF TG_TABLE_NAME='RubricaPregunta' THEN
  IF TG_OP<>'INSERT' THEN v_old=public.prisaly_caso_contenido_f303('RubricaPregunta',OLD."idRubricaPregunta"); END IF;
  IF TG_OP<>'DELETE' THEN SELECT "idCaso" INTO v_new FROM public."Rubrica" WHERE "idRubrica"=NEW."idRubrica"; END IF;
  -- DC-CIERRE-EVALUACION-FINAL-02: única excepción, solo INSERT de la recuperación auditada en curso.
  IF TG_OP='INSERT' AND v_new IS NOT NULL THEN
   PERFORM 1 FROM public."Caso" WHERE "idCaso"=v_new FOR UPDATE;
   IF public.prisaly_recuperacion_vigente_f303r(v_new, NEW."idRubrica", NEW."idPregunta", NEW."valorPregunta") THEN
    RETURN NEW;
   END IF;
  END IF;
 END IF;
 FOR v_caso IN SELECT DISTINCT u.id FROM unnest(ARRAY[v_old,v_new]) AS u(id) WHERE u.id IS NOT NULL ORDER BY u.id LOOP
  SELECT "fechaBloqueoAcademico" INTO v_bloqueo FROM public."Caso" WHERE "idCaso"=v_caso FOR UPDATE;
  IF v_bloqueo IS NOT NULL THEN
   RAISE EXCEPTION 'Contenido evaluable de caso programado es inmutable'
     USING ERRCODE='23514',CONSTRAINT='tr_contenido_bloqueo_f303';
  END IF;
 END LOOP;
 IF TG_OP='DELETE' THEN RETURN OLD; END IF;
 RETURN NEW;
END $fn$;

COMMIT;
