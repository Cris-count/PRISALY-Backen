<#
PRISALY · integracion/alineacion-final · preparación y arranque del candidato coordinado (Backend + Frontend).

Uso típico (desde cualquier carpeta):
  powershell -ExecutionPolicy Bypass -File ACTUALIZAR-PRISALY.ps1 -Backend D:\src\PRISALY-Backen -Front D:\src\PRISALY-Front
  ... -SoloPreparar      # descarga, verifica SHA, crea worktrees y construye imágenes; no arranca
  ... -Detener           # detiene el proyecto (sin borrar volúmenes)

Modo local (DC-ORGANIZACION-LOCAL-02), para trabajar sobre los dos repositorios principales sin crear copias:
  ... -ModoLocal [-RamaLocal develop]   # usa -Backend/-Front tal cual: verifica rama y commits, actualiza por fast-forward,
                                        # construye desde esos repositorios (sin worktrees) y etiqueta las imágenes por HEAD
  ... -ModoLocal -RestaurarDesde <copia> # solo en un volumen NUEVO (nunca sobre una base existente):
                                        #   *.tar.gz de pg_basebackup -Ft -z -X fetch: copia física, catálogo idéntico (recomendada)
                                        #   *.dump de pg_dump -Fc: copia lógica. Restaura datos, pero PostgreSQL reescribe el texto de
                                        #   algunos CHECK y el guard de esquema M4 la rechaza al arrancar el Backend.
                                        # Con copia física, secretos\postgres-password debe ser la contraseña de la base de origen.
  ... -ModoLocal -Rollback              # vuelve a arrancar las imágenes de la ejecución anterior (estado-anterior.json)

Garantías:
  - No cambia ni reinicia las ramas de trabajo: usa worktrees separados en modo detached sobre los SHA del manifiesto.
  - Se detiene si hay cambios locales sin confirmar en los repositorios indicados.
  - No borra volúmenes ni datos. Usa un proyecto Docker propio (por defecto «prisaly-alineacion») con volúmenes propios.
  - Si el volumen de PostgreSQL ya existe, comprueba su historial Flyway contra el manifiesto ANTES de arrancar el
    Backend; si no coincide exactamente, se detiene. Nunca ejecuta repair, clean ni migraciones fuera de orden.
  - Los secretos se generan fuera del repositorio y nunca se imprimen.
#>
param(
  [string]$Backend,
  [string]$Front,
  [string]$Rama = 'integracion/alineacion-final',
  [string]$Proyecto = 'prisaly-alineacion',
  [string]$Ejecucion = (Join-Path $env:USERPROFILE 'prisaly-alineacion'),
  [switch]$SoloPreparar,
  [switch]$Detener,
  [switch]$Reconstruir,
  [int]$PuertoWeb = 18175,
  [int]$PuertoMailpit = 18030,
  [int]$PuertoSmtp = 11030,
  [switch]$ModoLocal,
  [string]$RamaLocal = 'develop',
  [string]$RestaurarDesde,
  [switch]$Rollback
)
# Continue: en PowerShell 5.1 el stderr de git/docker (progreso) no debe abortar; cada llamada nativa comprueba $LASTEXITCODE.
$ErrorActionPreference = 'Continue'
function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }
function Alto($t) { Write-Host "DETENIDO: $t" -ForegroundColor Red; exit 1 }
function Invoke-GitP($repo) { $a = $args; $o = & git.exe -C $repo @a 2>&1 | ForEach-Object { "$_" }; if ($LASTEXITCODE -ne 0) { Alto "git $($a -join ' ') en $repo :: $o" }; $o }

# 1. Rutas
Paso 'Repositorios'
foreach ($cand in @((Get-Location).Path, (Split-Path $PSScriptRoot -Parent | Split-Path -Parent | Split-Path -Parent))) {
  if (-not $Backend -and (Test-Path (Join-Path $cand 'PRISALY-Backen\.git'))) { $Backend = Join-Path $cand 'PRISALY-Backen' }
  if (-not $Front -and (Test-Path (Join-Path $cand 'PRISALY-Front\.git'))) { $Front = Join-Path $cand 'PRISALY-Front' }
}
if (-not $Backend -or -not (Test-Path (Join-Path $Backend '.git'))) { Alto 'Indica -Backend <ruta del repositorio PRISALY-Backen>.' }
if (-not $Front -or -not (Test-Path (Join-Path $Front '.git'))) { Alto 'Indica -Front <ruta del repositorio PRISALY-Front>.' }
"Backend: $Backend"; "Frontend: $Front"; "Ejecución: $Ejecucion"
$compose = $null

if ($Detener) {
  $cfg = Join-Path $Ejecucion 'compose.yaml'
  if (-not (Test-Path $cfg)) { Alto "No hay ejecución preparada en $Ejecucion" }
  docker compose -p $Proyecto --project-directory $Ejecucion -f $cfg --env-file (Join-Path $Ejecucion '.env') stop
  'Servicios detenidos. Volúmenes y datos conservados.'; exit 0
}

if ($Rollback) {
  $anterior = Join-Path $Ejecucion 'estado-anterior.json'
  if (-not (Test-Path $anterior)) { Alto "No hay estado anterior registrado en $anterior." }
  $prev = Get-Content $anterior -Raw | ConvertFrom-Json
  foreach ($img in "prisaly-alineacion-backend:$($prev.backend)", "prisaly-alineacion-frontend:$($prev.frontend)") {
    docker image inspect $img *> $null; if ($LASTEXITCODE -ne 0) { Alto "La imagen $img ya no existe; no se puede volver atrás." }
  }
  $envFile = Join-Path $Ejecucion '.env'
  @("WEB_PORT=$PuertoWeb", "MAILPIT_PORT=$PuertoMailpit", "SMTP_PORT=$PuertoSmtp", "PRISALY_BACKEND_SHA=$($prev.backend)", "PRISALY_FRONTEND_SHA=$($prev.frontend)") | Set-Content -Encoding ascii $envFile
  docker compose -p $Proyecto --project-directory $Ejecucion -f (Join-Path $Ejecucion 'compose.yaml') --env-file $envFile up -d --wait backend frontend
  if ($LASTEXITCODE -ne 0) { Alto 'El rollback no dejó los servicios saludables.' }
  "Rollback aplicado: Backend $($prev.backend), Frontend $($prev.frontend). Datos y volúmenes sin cambios."; exit 0
}

if ($ModoLocal) {
  Paso "Modo local sobre $RamaLocal (sin worktrees)"
  foreach ($r in $Backend, $Front) {
    $actual = Invoke-GitP $r branch --show-current
    if ($actual -ne $RamaLocal) { Alto "$r está en '$actual'. Cambia tú a '$RamaLocal' (git switch $RamaLocal); el script no cambia de rama." }
    $cambios = & git.exe -C $r status --porcelain --untracked-files=no
    if ($cambios) { "AVISO $r tiene cambios locales que se conservan: $(($cambios | ForEach-Object { $_.Substring(3) }) -join ', ')" }
    Invoke-GitP $r fetch --prune origin $RamaLocal | Out-Null
    $antes = Invoke-GitP $r rev-parse --short HEAD
    # merge --ff-only: nunca crea merges ni pisa cambios locales (git se niega si chocan con la actualización).
    & git.exe -C $r merge --ff-only "origin/$RamaLocal" 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { Alto "$r no puede avanzar por fast-forward hasta origin/$RamaLocal (rama divergente o cambios locales en archivos actualizados)." }
    "$r : $RamaLocal $antes -> $(Invoke-GitP $r rev-parse --short HEAD) (= origin/$RamaLocal)"
  }
  $m = Get-Content (Join-Path $Backend 'ops\alineacion-final\PRISALY-INTEGRACION-MANIFEST.json') -Raw -Encoding utf8 | ConvertFrom-Json
  foreach ($p in @(@($Backend, $m.backend.shaCodigo, 'Backend'), @($Front, $m.frontend.shaCodigo, 'Frontend'))) {
    & git.exe -C $p[0] merge-base --is-ancestor $p[1] HEAD
    if ($LASTEXITCODE -ne 0) { Alto "$($p[2]): HEAD no contiene el SHA validado del manifiesto $($p[1])." }
  }
  'HEAD de ambos repositorios contiene los SHA validados del manifiesto.'
  $sufijo = { param($r) if (& git.exe -C $r status --porcelain --untracked-files=no) { '-mod' } else { '' } }
  $shaBack = (Invoke-GitP $Backend rev-parse HEAD) + (& $sufijo $Backend)
  $shaFront = (Invoke-GitP $Front rev-parse HEAD) + (& $sufijo $Front)
  $wtB = $Backend; $wtF = $Front; $ops = Join-Path $Ejecucion 'ops'
  New-Item -ItemType Directory -Force $Ejecucion | Out-Null
  if (Test-Path $ops) { Remove-Item $ops -Recurse -Force }
  Copy-Item (Join-Path $Backend 'ops\alineacion-final') $ops -Recurse
  Copy-Item (Join-Path $ops 'compose.yaml') (Join-Path $Ejecucion 'compose.yaml') -Force
  Copy-Item (Join-Path $ops 'compose.bootstrap.yaml') (Join-Path $Ejecucion 'compose.bootstrap.yaml') -Force
} else {
# 2-3. Estado Git: no continuar con cambios que puedan perderse
Paso 'Estado Git'
foreach ($r in $Backend, $Front) {
  $sucio = Invoke-GitP $r status --porcelain --untracked-files=no
  if ($sucio) { Alto "Hay cambios sin confirmar en $r. Confírmalos o guárdalos (git stash) y vuelve a ejecutar." }
  "$r : limpio (rama actual $(Invoke-GitP $r branch --show-current)) — no se modificará."
}

# 4. Descargar referencias publicadas
Paso "Descargando $Rama"
foreach ($r in $Backend, $Front) { Invoke-GitP $r fetch origin "+refs/heads/${Rama}:refs/remotes/origin/$Rama" | Out-Null }

# 5. Manifiesto canónico (Backend) y verificación de SHA
Paso 'Manifiesto'
$texto = Invoke-GitP $Backend show "origin/${Rama}:ops/alineacion-final/PRISALY-INTEGRACION-MANIFEST.json"
$m = ($texto -join "`n") | ConvertFrom-Json
$shaBack = $m.backend.shaCodigo; $shaFront = $m.frontend.shaCodigo
foreach ($p in @(@($Backend, $shaBack, 'Backend'), @($Front, $shaFront, 'Frontend'))) {
  & git.exe -C $p[0] cat-file -e "$($p[1])^{commit}" 2>$null
  if ($LASTEXITCODE -ne 0) { Alto "$($p[2]): el SHA $($p[1]) del manifiesto no existe tras el fetch." }
  & git.exe -C $p[0] merge-base --is-ancestor $p[1] "origin/$Rama"
  if ($LASTEXITCODE -ne 0) { Alto "$($p[2]): $($p[1]) no pertenece a origin/$Rama. El manifiesto y la rama no coinciden." }
  "$($p[2]): $($p[1]) verificado en origin/$Rama"
}

# 6. Worktrees independientes (detached) — no tocan las ramas de trabajo
Paso 'Worktrees'
$wtB = Join-Path $Ejecucion 'backend'; $wtF = Join-Path $Ejecucion 'frontend'; $ops = Join-Path $Ejecucion 'ops'
New-Item -ItemType Directory -Force $Ejecucion | Out-Null
foreach ($w in @(@($Backend, $wtB, $shaBack), @($Front, $wtF, $shaFront))) {
  if (Test-Path $w[1]) {
    $sucio = & git.exe -C $w[1] status --porcelain --untracked-files=no
    if ($sucio) { Alto "El worktree $($w[1]) tiene cambios; no se sobrescribe." }
    Invoke-GitP $w[1] -c core.longpaths=true checkout --detach $w[2] | Out-Null
  } else { Invoke-GitP $w[0] worktree prune | Out-Null; Invoke-GitP $w[0] -c core.longpaths=true worktree add --detach $w[1] $w[2] | Out-Null; Invoke-GitP $w[1] config core.longpaths true | Out-Null }
  "$($w[1]) -> $(Invoke-GitP $w[1] rev-parse --short HEAD)"
}
# Configuración de ejecución tomada de la rama publicada (no del worktree de código).
if (Test-Path $ops) { Remove-Item $ops -Recurse -Force }
$tar = Join-Path $Ejecucion 'ops.tar'
& git.exe -C $Backend archive --format=tar -o $tar "origin/$Rama" ops/alineacion-final
if ($LASTEXITCODE -ne 0) { Alto 'git archive de ops/alineacion-final falló.' }
$tmp = Join-Path $Ejecucion 'ops-extraido'; if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force }
New-Item -ItemType Directory -Force $tmp | Out-Null
& tar -xf $tar -C $tmp; if ($LASTEXITCODE -ne 0) { Alto 'No se pudo extraer ops/alineacion-final.' }
Move-Item (Join-Path $tmp 'ops\alineacion-final') $ops
Remove-Item $tmp, $tar -Recurse -Force
Copy-Item (Join-Path $ops 'compose.yaml') (Join-Path $Ejecucion 'compose.yaml') -Force
Copy-Item (Join-Path $ops 'compose.bootstrap.yaml') (Join-Path $Ejecucion 'compose.bootstrap.yaml') -Force
}

# 7. Dependencias
Paso 'Dependencias'
foreach ($c in 'docker', 'java', 'javac', 'node', 'npm') { if (-not (Get-Command $c -CommandType Application -ErrorAction SilentlyContinue)) { Alto "Falta $c en el PATH." } }
docker compose version | Out-Null; if ($LASTEXITCODE -ne 0) { Alto 'Docker Compose no disponible (¿Docker Desktop arrancado?).' }
$java = (& java -version 2>&1 | Select-Object -First 1).ToString()
if ($java -notmatch '"(2[1-9]|[3-9]\d)') { Alto "Se requiere JDK 21 o superior (detectado: $java)." }
"Docker, JDK ($java), Node $(node --version) — OK"

# Secretos locales (fuera del repositorio; nunca se imprimen)
$sec = Join-Path $Ejecucion 'secretos'; New-Item -ItemType Directory -Force $sec | Out-Null
function Aleatorio([int]$n) { $b = New-Object byte[] $n; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b) }
function Secreto($nombre, $valor) { $p = Join-Path $sec $nombre; if (-not (Test-Path $p)) { [IO.File]::WriteAllText($p, $valor) } }
Secreto 'postgres-password' (Aleatorio 32)
Secreto 'codigo.key' ('qa1:' + (Aleatorio 32))
Secreto 'sesion.key' ('qa1:' + (Aleatorio 32))
Secreto 'outbox.key' ('qa1:' + (Aleatorio 32))
Secreto 'admin-bootstrap' (Aleatorio 24)
if (-not (Test-Path (Join-Path $sec 'qa-admin.txt'))) { Copy-Item (Join-Path $sec 'admin-bootstrap') (Join-Path $sec 'qa-admin.txt') }
Secreto 'qa-docente.txt' ''
$envFile = Join-Path $Ejecucion '.env'
if ($ModoLocal -and (Test-Path $envFile)) {
  # Guarda las imágenes de la ejecución actual para poder volver atrás con -Rollback.
  $previo = @{}; Get-Content $envFile | ForEach-Object { if ($_ -match '^PRISALY_(BACKEND|FRONTEND)_SHA=(.+)$') { $previo[$Matches[1].ToLower()] = $Matches[2] } }
  if ($previo.backend -and ($previo.backend -ne $shaBack -or $previo.frontend -ne $shaFront)) { $previo | ConvertTo-Json | Set-Content -Encoding utf8 (Join-Path $Ejecucion 'estado-anterior.json') }
}
@("WEB_PORT=$PuertoWeb", "MAILPIT_PORT=$PuertoMailpit", "SMTP_PORT=$PuertoSmtp", "PRISALY_BACKEND_SHA=$shaBack", "PRISALY_FRONTEND_SHA=$shaFront") | Set-Content -Encoding ascii $envFile
"Secretos en $sec (generados solo si faltaban)."

# 8-9. Imágenes: reutilizar si ya existen para el mismo SHA
Paso 'Imágenes'
$imgB = "prisaly-alineacion-backend:$shaBack"; $imgF = "prisaly-alineacion-frontend:$shaFront"
$ctx = Join-Path $ops '.build'
docker image inspect $imgB *> $null
if ($LASTEXITCODE -ne 0 -or $Reconstruir -or $shaBack.EndsWith('-mod')) {
  Push-Location $wtB
  try { & .\mvnw.cmd -q -DskipTests package; if ($LASTEXITCODE -ne 0) { Alto 'Falló la compilación Maven del Backend.' } } finally { Pop-Location }
  $jar = Get-ChildItem (Join-Path $wtB 'app\target') -Filter 'app-*.jar' | Where-Object { $_.Name -notmatch 'plain|sources' } | Select-Object -First 1
  New-Item -ItemType Directory -Force (Join-Path $ctx 'backend'), (Join-Path $ctx 'health') | Out-Null
  Copy-Item $jar.FullName (Join-Path $ctx 'backend\app.jar') -Force
  & javac -d (Join-Path $ctx 'health') (Join-Path $ops 'Healthcheck.java'); if ($LASTEXITCODE -ne 0) { Alto 'Falló javac Healthcheck.' }
  docker build -q -f (Join-Path $ops 'Dockerfile.backend') -t $imgB --label "org.opencontainers.image.revision=$shaBack" $ops
  if ($LASTEXITCODE -ne 0) { Alto 'Falló la imagen del Backend.' }
} else { "Reutilizada $imgB" }
docker image inspect $imgF *> $null
if ($LASTEXITCODE -ne 0 -or $Reconstruir -or $shaFront.EndsWith('-mod')) {
  Push-Location $wtF
  try {
    if (-not (Test-Path 'node_modules')) { & npm ci --no-audit --no-fund; if ($LASTEXITCODE -ne 0) { Alto 'npm ci falló.' } }
    & npx ng build --configuration $m.frontend.perfilAngular; if ($LASTEXITCODE -ne 0) { Alto 'Falló ng build.' }
  } finally { Pop-Location }
  $dest = Join-Path $ctx 'frontend\browser'; if (Test-Path $dest) { Remove-Item $dest -Recurse -Force }
  New-Item -ItemType Directory -Force (Split-Path $dest) | Out-Null
  Copy-Item (Join-Path $wtF 'dist\PRISALY-Front\browser') $dest -Recurse
  docker build -q -f (Join-Path $ops 'Dockerfile.frontend') -t $imgF --label "org.opencontainers.image.revision=$shaFront" $ops
  if ($LASTEXITCODE -ne 0) { Alto 'Falló la imagen del Frontend.' }
} else { "Reutilizada $imgF" }
if ($SoloPreparar) { "`nPreparado. Ejecuta de nuevo sin -SoloPreparar para arrancar."; exit 0 }

# 10. Compatibilidad del esquema ANTES de arrancar el Backend
Paso 'Esquema'
$dc = @('compose', '-p', $Proyecto, '--project-directory', $Ejecucion, '--env-file', $envFile, '-f', (Join-Path $Ejecucion 'compose.yaml'))
$volumen = "${Proyecto}_pg_data"
docker volume inspect $volumen *> $null
$baseNueva = ($LASTEXITCODE -ne 0)
if ($RestaurarDesde -and -not $baseNueva) { Alto "-RestaurarDesde solo se admite sobre un volumen nuevo; $volumen ya existe y no se toca." }
$fisica = $RestaurarDesde -and $RestaurarDesde.EndsWith('.tar.gz')
if ($fisica) {
  if (-not (Test-Path $RestaurarDesde)) { Alto "No existe la copia $RestaurarDesde." }
  Paso "Restauración física de $(Split-Path $RestaurarDesde -Leaf) en el volumen nuevo $volumen"
  docker @dc create postgres | Out-Null; if ($LASTEXITCODE -ne 0) { Alto 'No se pudo crear el volumen de PostgreSQL.' }
  $dir = Split-Path (Resolve-Path $RestaurarDesde) -Parent; $archivo = Split-Path $RestaurarDesde -Leaf
  docker run --rm -v "${volumen}:/var/lib/postgresql/data" -v "${dir}:/copia:ro" --entrypoint sh postgres:16.15 -c "test `$(ls -A /var/lib/postgresql/data | wc -l) -eq 0 && tar -xzf /copia/$archivo -C /var/lib/postgresql/data && chown -R postgres:postgres /var/lib/postgresql/data && chmod 700 /var/lib/postgresql/data"
  if ($LASTEXITCODE -ne 0) { Alto 'La restauración física falló (o el volumen no estaba vacío); el volumen queda para inspección.' }
  $baseNueva = $false
  'Copia física extraída en el volumen nuevo.'
}
docker @dc up -d --wait postgres mailpit; if ($LASTEXITCODE -ne 0) { Alto 'PostgreSQL o Mailpit no arrancaron.' }
if ($RestaurarDesde -and -not $fisica) {
  if (-not (Test-Path $RestaurarDesde)) { Alto "No existe el volcado $RestaurarDesde." }
  Paso "Restauración de $(Split-Path $RestaurarDesde -Leaf) en el volumen nuevo $volumen"
  docker @dc cp $RestaurarDesde 'postgres:/tmp/restaurar.dump' | Out-Null
  docker @dc exec -T postgres pg_restore --exit-on-error --no-owner -U $m.postgres.usuario -d $m.postgres.baseDatos /tmp/restaurar.dump
  if ($LASTEXITCODE -ne 0) { Alto 'pg_restore falló; el volumen queda para inspección (no se borra).' }
  docker @dc exec -T postgres rm -f /tmp/restaurar.dump | Out-Null
  $baseNueva = $false
  'Restauración completada.'
}
if (-not $baseNueva) {
  $psql = @('exec', '-T', 'postgres', 'psql', '-U', $m.postgres.usuario, '-d', $m.postgres.baseDatos, '-At', '-c')
  $hay = ((docker @dc @psql "select to_regclass('public.flyway_schema_history') is not null") | Out-String).Trim()
  if ($hay -eq 't') {
    $hist = ((docker @dc @psql "select string_agg(version, ',' order by installed_rank) from flyway_schema_history where success") | Out-String).Trim()
    $esperado = ($m.flyway.historialEsperado -join ',')
    if ($hist -ne $esperado) { Alto "Historial Flyway incompatible.`n  Base:      $hist`n  Manifiesto: $esperado`nNo se arranca el Backend. No se ejecuta repair ni clean." }
    "Historial Flyway idéntico al manifiesto ($esperado)."
  } else { $baseNueva = $true }
}
if ($baseNueva) { "Base nueva: Flyway aplicará $($m.flyway.historialEsperado -join ',') y se creará el administrador QA."; $dc += @('-f', (Join-Path $Ejecucion 'compose.bootstrap.yaml')) }

# 11-12. Arranque y healthchecks
Paso 'Arranque'
docker @dc up -d --wait backend frontend
if ($LASTEXITCODE -ne 0) { docker @dc logs --tail 60 backend; Alto 'Backend o Frontend no quedaron saludables (logs arriba).' }
if ($baseNueva) {
  # PD-01: datos iniciales oficiales e idempotentes (roles y catálogo de permisos; no crean usuarios ni asignan
  # permisos), tomados del mismo SHA. Después se reinicia el Backend para que el inicializador oficial cree el
  # administrador QA.
  Paso 'Aprovisionamiento PD-01 (base nueva)'
  if (-not $psql) { $psql = @('exec', '-T', 'postgres', 'psql', '-U', $m.postgres.usuario, '-d', $m.postgres.baseDatos, '-At', '-c') }
  foreach ($sql in 'pd01-inicializacion.sql', 'pd01-p78-rol-estudiante.sql') {
    docker @dc cp (Join-Path $wtB "docs\provision\$sql") "postgres:/tmp/$sql" | Out-Null
    docker @dc exec -T postgres psql -v ON_ERROR_STOP=1 -q -U $m.postgres.usuario -d $m.postgres.baseDatos -f "/tmp/$sql" | Out-Null
    if ($LASTEXITCODE -ne 0) { Alto "Falló el aprovisionamiento $sql." }
    "$sql aplicado"
  }
  docker @dc restart backend | Out-Null
  docker @dc up -d --wait backend; if ($LASTEXITCODE -ne 0) { Alto 'El Backend no volvió a quedar saludable tras el aprovisionamiento.' }
  $consulta = Join-Path $Ejecucion 'contar-administradores.sql'
  [IO.File]::WriteAllText($consulta, 'select count(*) from "Usuario" u join "Rol" r on r."idRol" = u."idRol" where r.nombre = ''ADMINISTRADOR'';')
  docker @dc cp $consulta 'postgres:/tmp/contar-administradores.sql' | Out-Null
  $admin = ((docker @dc exec -T postgres psql -At -U $m.postgres.usuario -d $m.postgres.baseDatos -f /tmp/contar-administradores.sql) | Out-String).Trim()
  if ($admin -ne '1') { docker @dc logs --tail 40 backend; Alto "El administrador QA no se creó (administradores: $admin)." }
  'Administrador QA creado por el inicializador oficial.'
}
docker @dc ps --format 'table {{.Service}}\t{{.Status}}'

# 13. URL
Paso 'Listo'
"Portal:  http://localhost:$PuertoWeb/acceso$(if ($PuertoWeb -ne 18175) { ' (acceso rápido QA solo funciona en 18175: su Origin está fijado)' })"
"Mailpit: http://localhost:$PuertoMailpit"
"API:     http://localhost:$PuertoWeb/api/health"
"Detener: powershell -File `"$PSCommandPath`" -Backend `"$Backend`" -Front `"$Front`" -Detener"
if ($ModoLocal -and (Test-Path (Join-Path $Ejecucion 'estado-anterior.json'))) { "Volver a la versión anterior: añade -ModoLocal -Rollback (mismos -Proyecto/-Ejecucion)." }
if ($baseNueva) { 'Administrador QA: administrador.dc106@prisaly.test (botón «Administrador QA»). Docente y estudiantes: crearlos desde el panel de administración (ver HANDOFF-NICOLAS.md).' }
