# Inicia el backend de práctica con Gmail y la configuración de base de datos de .env.
param([string]$Java = "java", [string]$Jar = "app/target/app-0.0.1-SNAPSHOT.jar")
$ErrorActionPreference = "Stop"
$raiz = Split-Path $PSScriptRoot
$secreto = Join-Path $raiz ".env.gmail.local"
$inicio = [Diagnostics.ProcessStartInfo]::new()
$inicio.FileName = (Get-Command $Java -CommandType Application | Select-Object -First 1).Source
$inicio.WorkingDirectory = $raiz
$inicio.UseShellExecute = $false
foreach ($archivo in @((Join-Path $raiz ".env"), $secreto)) {
    foreach ($linea in [IO.File]::ReadAllLines($archivo)) {
        if ($linea -match '^\s*([A-Za-z_][A-Za-z0-9_]*)=(.*)$') {
            $inicio.EnvironmentVariables[$Matches[1]] = $Matches[2].Trim().Trim('"').Trim("'")
        }
    }
}
$usuario = $inicio.EnvironmentVariables["PRISALY_GMAIL_USUARIO"]
$clave = $inicio.EnvironmentVariables["PRISALY_GMAIL_APP_PASSWORD"] -replace '\s', ''
if ($usuario -notmatch '^[^\s@]+@[^\s@]+\.[^\s@]+$' -or $clave.Length -ne 16) {
    throw "Completa PRISALY_GMAIL_USUARIO y PRISALY_GMAIL_APP_PASSWORD en .env.gmail.local."
}
$inicio.EnvironmentVariables["PRISALY_GMAIL_APP_PASSWORD"] = $clave
$jarActual = (Resolve-Path (Join-Path $raiz $Jar)).Path
if (!$inicio.EnvironmentVariables["PRISALY_GMAIL_DESDE"]) {
    $desde = [DateTime]::UtcNow.ToString("yyyy-MM-ddTHH:mm:ss.ffffffZ")
    [IO.File]::AppendAllText($secreto, [Environment]::NewLine + "PRISALY_GMAIL_DESDE=" + $desde + [Environment]::NewLine)
    $inicio.EnvironmentVariables["PRISALY_GMAIL_DESDE"] = $desde
}
$opciones = @(
    '--spring.mail.host=smtp.gmail.com'
    '--spring.mail.port=587'
    '--spring.mail.username=${PRISALY_GMAIL_USUARIO}'
    '--spring.mail.password=${PRISALY_GMAIL_APP_PASSWORD}'
    '--spring.mail.test-connection=true'
    '--spring.mail.properties.mail.smtp.auth=true'
    '--spring.mail.properties.mail.smtp.starttls.enable=true'
    '--spring.mail.properties.mail.smtp.starttls.required=true'
    '--spring.mail.properties.mail.smtp.ssl.checkserveridentity=true'
    '--spring.mail.properties.mail.smtp.connectiontimeout=5000'
    '--spring.mail.properties.mail.smtp.timeout=10000'
    '--spring.mail.properties.mail.smtp.writetimeout=10000'
    '--prisaly.m7.correo.remitente=${PRISALY_GMAIL_USUARIO}'
    '--prisaly.m1.activacion-docente.remitente=${PRISALY_GMAIL_USUARIO}'
    '--prisaly.m7.worker.enabled=true'
    '--prisaly.m7.worker.enviar-desde=${PRISALY_GMAIL_DESDE}'
    '--prisaly.m7.worker.lote=5'
    '--prisaly.m7.worker.lease-segundos=120'
    '--prisaly.m7.worker.intervalo-ms=5000'
    '--prisaly.m7.codigo-acceso.worker.enabled=true'
    '--prisaly.m7.codigo-acceso.worker.lote=5'
    '--prisaly.m7.codigo-acceso.worker.intervalo-ms=3000'
)
$inicio.Arguments = '-jar "' + $jarActual + '" ' + ($opciones -join ' ')
$proceso = [Diagnostics.Process]::Start($inicio)
$proceso.WaitForExit()
exit $proceso.ExitCode
