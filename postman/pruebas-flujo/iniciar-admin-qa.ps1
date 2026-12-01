# Arranca una instancia de práctica local con el administrador de la fixture oficial de QA.
param([string]$Java = "java", [string]$ArchivoJar = "app/target/app-0.0.1-SNAPSHOT.jar")
$ErrorActionPreference = "Stop"
$raiz = (Resolve-Path (Join-Path $PSScriptRoot "../..")).Path
$jar = (Resolve-Path (Join-Path $raiz $ArchivoJar)).Path
$ejecutable = (Get-Command $Java -CommandType Application | Select-Object -First 1).Source
$nombre = "prisaly-postman-admin-qa"
$puerto = 18081

if (Get-NetTCPConnection -LocalPort $puerto -State Listen -ErrorAction SilentlyContinue) {
    throw "El puerto $puerto está ocupado. Comprueba la instancia antes de iniciar otra."
}
$claveBd = [guid]::NewGuid().ToString("N")
# El entorno del script puede heredarse de la instalación principal. Aísla los ajustes del proceso hijo.
function Iniciar-JavaQa($jdbc) {
    $inicio = [Diagnostics.ProcessStartInfo]::new()
    $inicio.FileName = $ejecutable
    $inicio.WorkingDirectory = $raiz
    $inicio.UseShellExecute = $false
    $inicio.CreateNoWindow = $true
    $inicio.Arguments = "-jar `"$jar`" --server.address=127.0.0.1 --server.port=$puerto --prisaly.qa.alta-docente-con-password=true"
    foreach ($k in @($inicio.EnvironmentVariables.Keys)) {
        if ($k -match "^(PRISALY_|SPRING_|DATABASE_|APP_PORT$)") { $inicio.EnvironmentVariables.Remove($k) }
    }
    $inicio.EnvironmentVariables["DATABASE_URL"] = $jdbc
    $inicio.EnvironmentVariables["DATABASE_USER"] = "qa"
    $inicio.EnvironmentVariables["DATABASE_PASSWORD"] = $claveBd
    return [Diagnostics.Process]::Start($inicio)
}

$anterior = $env:POSTGRES_PASSWORD
try {
    $env:POSTGRES_PASSWORD = $claveBd
    $cid = docker run -d --rm --name $nombre -e POSTGRES_PASSWORD -e POSTGRES_USER=qa -e POSTGRES_DB=qa -p 127.0.0.1::5432 --tmpfs /var/lib/postgresql/data postgres:16.15
    if ($LASTEXITCODE -ne 0) { throw "Docker no pudo crear la base de práctica." }
} finally { $env:POSTGRES_PASSWORD = $anterior }
try {
    $puertoBd = (docker port $cid 5432/tcp).Split(":")[-1]
    for ($i = 0; $i -lt 45; $i++) {
        docker exec $cid pg_isready -h 127.0.0.1 -U qa -d qa *> $null
        if ($LASTEXITCODE -eq 0) { break }
        Start-Sleep -Seconds 1
    }
    $app = Iniciar-JavaQa "jdbc:postgresql://127.0.0.1:$puertoBd/qa?sslmode=disable"
    $lista = $false
    for ($i = 0; $i -lt 60; $i++) {
        if ($app.HasExited) { throw "El backend de QA terminó. Comprueba la versión de Java y el JAR." }
        try {
            $salud = Invoke-RestMethod "http://127.0.0.1:$puerto/api/health" -TimeoutSec 2
            if ($salud.service -eq "prisaly-backend") { $lista = $true; break }
        } catch {}
        Start-Sleep -Seconds 1
    }
    if (!$lista) { throw "El backend de práctica no respondió a tiempo." }
    foreach ($archivo in @("bruno/scripts/m1-bruno-seed-local.sql", "docs/provision/pd01-inicializacion.sql", "qa/m1-postman/fixture-administrador.sql")) {
        Get-Content -LiteralPath (Join-Path $raiz $archivo) -Raw -Encoding UTF8 | docker exec -i $cid psql -X -q -v ON_ERROR_STOP=1 -U qa -d qa
        if ($LASTEXITCODE -ne 0) { throw "Falló la carga de $archivo." }
    }
    Write-Output "API administrativa http://127.0.0.1:$puerto/api · PID $($app.Id) · base temporal $nombre"
} catch {
    if ($app -and !$app.HasExited) { $app.Kill() }
    docker stop $cid | Out-Null
    throw
}
