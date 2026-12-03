package com.prisaly.m4.infrastructure.config;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.jdbc.core.JdbcTemplate;

/** Read-only, versioned schema contracts. Selecting DD02 is NOT ratification or student enablement. */
public final class M4SchemaContract {
    private M4SchemaContract() { }
    public static final String HISTORICO = "bd0052-v009";
    public static final String DD02 = "bd0052-dd02-v012";
    /** P5 (DC-P5-FASE-B-01): V001-V009 plus V013, the first-administrator marker. */
    public static final String V013 = "bd0052-v013";
    /** P5: V013 combined with the opt-in DD-02 proposals (still NOT ratification or student enablement). */
    public static final String V013_DD02 = "bd0052-v013-dd02";
    /**
     * DD-02 alternative B (DC-DD02-B4-B5-01): V001-V009 + V013 plus the optional candidates V014-V016
     * ({@code db/dd02b-propuesta}). Selecting it is NOT ratification nor activation of student access.
     */
    public static final String V013_DD02B = "bd0052-v013-dd02b";
    private static final Set<String> TABLAS_DD02B = Set.of(
            "CredencialAccesoEstudiante", "SesionEstudiante", "IntentoAccesoEstudiante", "EntregaCodigoAcceso");
    /**
     * DC-BE-SIM-INCREMENTO-A-15: QA-only candidate narrative script table V017 ({@code db/sim-propuesta}), alone or with
     * DD-02 B. Selecting these contracts is NOT an approved academic extension nor a production schema.
     */
    public static final String V013_SIM_A = "bd0052-v013-sim-a";
    public static final String V013_DD02B_SIM_A = "bd0052-v013-dd02b-sim-a";
    private static final Set<String> TABLAS_SIM_A = Set.of("GuionNarrativoCaso");
    /**
     * DC-BE-SIM-B1-B2A-24: QA-only candidate attempt phase table V018 ({@code db/sim-propuesta-b}) on top of V017, alone
     * or with DD-02 B. Selecting these contracts is NOT an approved academic extension nor a production schema.
     */
    public static final String V013_SIM_AB = "bd0052-v013-sim-ab";
    public static final String V013_DD02B_SIM_AB = "bd0052-v013-dd02b-sim-ab";
    private static final Set<String> TABLAS_SIM_B = Set.of("FaseIntento");
    /**
     * D-05 (DC-BE-D05-AUTORIZACION-QA-77): QA-only candidate teacher activation table V020 ({@code db/d05-propuesta})
     * on top of V013. Selecting it is NOT acceptance of the schema nor publication in develop.
     */
    public static final String V013_D05 = "bd0052-v013-d05";
    private static final Set<String> TABLAS_D05 = Set.of("ActivacionDocente");
    /**
     * DC-BE-CIERRE-DEFINITIVO-87 (technical D-ESQ-1 candidate): the integral backend candidate, V001-V009 + V013 plus
     * DD-02 B (V014-V016, {@code db/dd02b-propuesta}), N2 (V019, {@code db/m6-propuesta}) and D-05 (V020,
     * {@code db/d05-propuesta}), in that version order; the simulator candidates V017/V018 are excluded. Selecting it
     * is NOT acceptance of any of those schemas nor a decision on D-ESQ-1.
     */
    public static final String V013_INTEGRAL = "bd0052-v013-integral";
    private static final Set<String> TABLAS_N2 = Set.of("LiberacionCalificacion");
    /**
     * DC-92 (DD-04, DD-13, RF-21 ratificadas): the integral candidate plus V021-V023 ({@code db/dc92-propuesta}).
     * Selecting it is NOT acceptance of those schemas nor a D-ESQ-1 decision.
     */
    public static final String V013_INTEGRAL_DC92 = "bd0052-v013-integral-dc92";
    private static final Set<String> TABLAS_DC92 = Set.of("SeleccionIntento", "ClasificacionAusencia", "RetiroConvocatoria");
    /**
     * DC-FA-01-02-R1 (DA-12, DA-13): the DC-92 integral candidate plus the narrative script (V025, equivalent to V017)
     * and the attempt phase (V026, equivalent to V018) from {@code db/sim-integral-propuesta}, applied after V023 without
     * out-of-order. DC-116 (V024) is NOT part of it (DA-11). Selecting it is NOT acceptance of those schemas.
     */
    public static final String V013_INTEGRAL_DC92_SIM = "bd0052-v013-integral-dc92-sim";
    /**
     * DC-CIERRE-EVALUACION-FINAL-02: the DC-92 + simulator integral candidate plus V027 ({@code db/f303r-propuesta}),
     * the audited and single-use F303 exception that only inserts missing rubric values of an affected case.
     */
    public static final String V013_INTEGRAL_DC92_SIM_F303R = "bd0052-v013-integral-dc92-sim-f303r";
    private static final Set<String> TABLAS_F303R = Set.of("RecuperacionValoresRubrica");
    /** Contract of the canonical migration set shipped with the application. */
    public static final String VIGENTE = V013;
    public static final String TABLA_INICIALIZACION = "InicializacionAdministrador";
    private static final Set<String> TABLAS_DD02 = Set.of("ActivacionCuentaEstudiante", "SesionEstudiante");
    private static final Set<String> CONOCIDOS = Set.of(HISTORICO, DD02, V013, V013_DD02, V013_DD02B,
            V013_SIM_A, V013_DD02B_SIM_A, V013_SIM_AB, V013_DD02B_SIM_AB, V013_D05, V013_INTEGRAL, V013_INTEGRAL_DC92,
            V013_INTEGRAL_DC92_SIM, V013_INTEGRAL_DC92_SIM_F303R);
    public static final Set<String> TABLAS_HISTORICAS = Set.of(
            "Rol", "Permiso", "Usuario", "UsuarioPermiso", "Estudiante", "Caso", "Escenario",
            "Pregunta", "OpcionRespuesta", "Sesion", "Convocatoria", "Participacion", "Intento",
            "Respuesta", "AutorizacionRepeticion", "Rubrica", "RubricaPregunta", "Calificacion",
            "RetroalimentacionGeneral", "Aviso", "EnvioCorreo");

    public static void verificar(JdbcTemplate jdbc, String contrato) {
        if (!CONOCIDOS.contains(contrato)) throw pendiente("contrato desconocido");
        Set<String> esperadas = new TreeSet<>(TABLAS_HISTORICAS);
        if (DD02.equals(contrato) || V013_DD02.equals(contrato)) esperadas.addAll(TABLAS_DD02);
        if (V013.equals(contrato) || V013_DD02.equals(contrato) || V013_DD02B.equals(contrato)
                || V013_SIM_A.equals(contrato) || V013_DD02B_SIM_A.equals(contrato)
                || V013_SIM_AB.equals(contrato) || V013_DD02B_SIM_AB.equals(contrato) || V013_D05.equals(contrato)
                || V013_INTEGRAL.equals(contrato) || V013_INTEGRAL_DC92.equals(contrato)
                || V013_INTEGRAL_DC92_SIM.equals(contrato) || V013_INTEGRAL_DC92_SIM_F303R.equals(contrato)) {
            esperadas.add(TABLA_INICIALIZACION);
        }
        if (V013_D05.equals(contrato)) esperadas.addAll(TABLAS_D05);
        if (V013_INTEGRAL.equals(contrato) || V013_INTEGRAL_DC92.equals(contrato) || V013_INTEGRAL_DC92_SIM.equals(contrato)
                || V013_INTEGRAL_DC92_SIM_F303R.equals(contrato)) {
            esperadas.addAll(TABLAS_DD02B);
            esperadas.addAll(TABLAS_N2);
            esperadas.addAll(TABLAS_D05);
        }
        if (V013_INTEGRAL_DC92.equals(contrato) || V013_INTEGRAL_DC92_SIM.equals(contrato)
                || V013_INTEGRAL_DC92_SIM_F303R.equals(contrato)) esperadas.addAll(TABLAS_DC92);
        if (V013_INTEGRAL_DC92_SIM.equals(contrato) || V013_INTEGRAL_DC92_SIM_F303R.equals(contrato)) {
            esperadas.addAll(TABLAS_SIM_A); esperadas.addAll(TABLAS_SIM_B);
        }
        if (V013_INTEGRAL_DC92_SIM_F303R.equals(contrato)) esperadas.addAll(TABLAS_F303R);
        if (V013_DD02B.equals(contrato) || V013_DD02B_SIM_A.equals(contrato) || V013_DD02B_SIM_AB.equals(contrato)) {
            esperadas.addAll(TABLAS_DD02B);
        }
        if (V013_SIM_A.equals(contrato) || V013_DD02B_SIM_A.equals(contrato)
                || V013_SIM_AB.equals(contrato) || V013_DD02B_SIM_AB.equals(contrato)) {
            esperadas.addAll(TABLAS_SIM_A);
        }
        if (V013_SIM_AB.equals(contrato) || V013_DD02B_SIM_AB.equals(contrato)) esperadas.addAll(TABLAS_SIM_B);
        Set<String> presentes = new TreeSet<>(jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema='public' AND table_type='BASE TABLE'
                  AND table_name<>'flyway_schema_history'
                """, String.class));
        var faltantes = new TreeSet<>(esperadas); faltantes.removeAll(presentes);
        var adicionales = new TreeSet<>(presentes); adicionales.removeAll(esperadas);
        if (!faltantes.isEmpty() || !adicionales.isEmpty()) {
            throw pendiente("identidad incompatible; faltantes=" + faltantes + "; adicionales=" + adicionales);
        }
        var referencia = referencia(contrato);
        if (!referencia.getProperty("structure-sha256").equals(huella(estructura(jdbc)))) {
            throw pendiente("estructura incompatible con " + contrato + "; revisar columnas, claves, indices y triggers");
        }
        if (!referencia.getProperty("history-sha256").equals(huella(historial(jdbc)))) {
            throw pendiente("historial Flyway incompatible con " + contrato + "; conciliar sin repair ni borrar filas");
        }
    }

    private static Properties referencia(String contrato) {
        try (var stream = M4SchemaContract.class.getResourceAsStream("/m4-schema/" + contrato + ".properties")) {
            if (stream == null) throw pendiente("contrato no disponible");
            var p = new Properties(); p.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            if (!p.getProperty("structure-sha256", "").matches("[a-f0-9]{64}")
                    || !p.getProperty("history-sha256", "").matches("[a-f0-9]{64}")) throw pendiente("referencia invalida");
            return p;
        } catch (java.io.IOException ex) { throw new IllegalStateException("M4-ESQUEMA-PENDIENTE: lectura de contrato", ex); }
    }

    // No OIDs, row data, owners, installation times or current sequence values enter the fingerprint.
    public static List<String> estructura(JdbcTemplate jdbc) {
        return jdbc.queryForList("""
                SELECT 'relation|'||c.relname||'|'||c.relkind::text||'|'||c.relrowsecurity||'|'||c.relforcerowsecurity AS definition
                FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                WHERE n.nspname='public' AND c.relkind IN ('r','p','v','m','f') AND c.relname<>'flyway_schema_history'
                UNION ALL
                SELECT 'column|'||c.relname||'|'||a.attnum||'|'||a.attname||'|'||format_type(a.atttypid,a.atttypmod)
                    ||'|'||a.attnotnull||'|'||a.attidentity::text||'|'||a.attgenerated::text||'|'||coalesce(pg_get_expr(d.adbin,d.adrelid),'')
                FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace
                LEFT JOIN pg_attrdef d ON d.adrelid=c.oid AND d.adnum=a.attnum
                WHERE n.nspname='public' AND c.relkind IN ('r','p','v','m','f') AND c.relname<>'flyway_schema_history'
                    AND a.attnum>0 AND NOT a.attisdropped
                UNION ALL
                SELECT 'constraint|'||c.relname||'|'||k.conname||'|'||k.convalidated||'|'||pg_get_constraintdef(k.oid,false)
                FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace
                WHERE n.nspname='public' AND c.relname<>'flyway_schema_history'
                UNION ALL
                SELECT 'index|'||c.relname||'|'||i.indisvalid||'|'||i.indisready||'|'||pg_get_indexdef(i.indexrelid)
                FROM pg_index i JOIN pg_class c ON c.oid=i.indrelid JOIN pg_namespace n ON n.oid=c.relnamespace
                WHERE n.nspname='public' AND c.relname<>'flyway_schema_history'
                UNION ALL
                SELECT 'trigger|'||c.relname||'|'||t.tgname||'|'||t.tgenabled::text||'|'||pg_get_triggerdef(t.oid,false)
                FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
                WHERE n.nspname='public' AND NOT t.tgisinternal AND c.relname<>'flyway_schema_history'
                UNION ALL
                SELECT 'function|'||p.proname||'|'||pg_get_function_identity_arguments(p.oid)||'|'||pg_get_functiondef(p.oid)
                FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public' AND p.prokind IN ('f','p')
                UNION ALL
                SELECT 'sequence|'||c.relname||'|'||format_type(s.seqtypid,null)||'|'||s.seqstart||'|'||s.seqincrement
                    ||'|'||s.seqmax||'|'||s.seqmin||'|'||s.seqcache||'|'||s.seqcycle
                FROM pg_sequence s JOIN pg_class c ON c.oid=s.seqrelid JOIN pg_namespace n ON n.oid=c.relnamespace
                WHERE n.nspname='public'
                UNION ALL
                SELECT 'policy|'||c.relname||'|'||p.polname||'|'||p.polcmd::text||'|'||p.polpermissive||'|'
                    ||coalesce(pg_get_expr(p.polqual,p.polrelid),'')||'|'||coalesce(pg_get_expr(p.polwithcheck,p.polrelid),'')
                FROM pg_policy p JOIN pg_class c ON c.oid=p.polrelid JOIN pg_namespace n ON n.oid=c.relnamespace
                WHERE n.nspname='public'
                """, String.class);
    }

    public static List<String> historial(JdbcTemplate jdbc) {
        return jdbc.queryForList("""
                SELECT coalesce(version,'<repeatable>')||'|'||type||'|'||script||'|'
                    ||coalesce(checksum::text,'<null>')||'|'||success FROM public.flyway_schema_history
                """, String.class);
    }

    public static String huella(List<String> filas) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            var normalizadas = filas.stream().map(s -> s.replace("\r\n", "\n")).sorted().toList();
            // Length-prefix prevents ambiguity when SQL function bodies contain row separators.
            for (var fila : normalizadas) {
                byte[] bytes = fila.getBytes(StandardCharsets.UTF_8);
                digest.update((bytes.length + ":").getBytes(StandardCharsets.UTF_8)); digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    private static IllegalStateException pendiente(String detalle) {
        return new IllegalStateException("M4-ESQUEMA-PENDIENTE: " + detalle);
    }
}
