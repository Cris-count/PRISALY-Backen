# DC-DIA-INTEGRACION-05 · Arranque reproducible del QA narrativo + señalización Pixel Streaming 2 + MUNDO-24.
# Solo QA local de este equipo. No toca dc105 ni Staging. Idempotente: lo que ya está en marcha se reutiliza.
#   1. Docker: postgres, mailpit, backend y frontend del proyecto prisaly-narrativa-qa (sin borrar volúmenes).
#   2. Señalización Wilbur UE5.8-0.1.0 en 127.0.0.1 (player 8898, streamer 8899) con la precarga enlazar-localhost.cjs.
#   3. MUNDO-24 (b79df26) como streamer PS2, D3D11 por defecto en este equipo (D3D12 congela la captura: WaitForGPU).
# La señalización y Unreal se crean con Win32_Process.Create (WMI): no son hijos de la consola ni de ninguna sesión,
# así que siguen en marcha al cerrarlas. Para detener: Detener-PRISALY-MUNDO24.ps1.
# -Paquete <carpeta>: usa el paquete Windows autónomo (<carpeta>\Windows) en lugar del proyecto con el editor.
# -ComposeAdicional <archivo[,archivo]>: Compose extra de la carpeta -Qa, aplicados después de los tres base en el mismo
#   `up` (p. ej. compose.correo-gmail.yaml, DC-CORREO-REAL-01-R1). Sin él, la orden es idéntica a la anterior.
param(
  [string]$Qa = 'C:\Users\Heiner\prisaly-narrativa-qa',
  [string]$Wilbur = 'C:\Users\Heiner\prisaly-ps2\infra\PixelStreamingInfrastructure-UE5.8-0.1.0\SignallingWebServer',
  [string]$Trabajo = 'C:\Users\Heiner\prisaly-ps2',
  [string]$Mundo = 'C:\Users\Heiner\Desktop\mundo Simulador\mundo-24',
  [string]$Motor = 'C:\Program Files\Epic Games\UE_5.8\Engine\Binaries\Win64\UnrealEditor.exe',
  [ValidateSet('d3d11', 'd3d12')][string]$Rhi = 'd3d11',
  [string]$Paquete = '',
  [int]$EsperaUnrealSeg = 900,
  [string[]]$ComposeAdicional = @()
)
$ErrorActionPreference = 'Stop'
function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }
function Crear($linea, $dir) {
  $r = Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{ CommandLine = $linea; CurrentDirectory = $dir }
  if ($r.ReturnValue -ne 0) { throw "Win32_Process.Create devolvió $($r.ReturnValue) para: $linea" }
  return [int]$r.ProcessId
}
function Escucha($puerto) { @(Get-NetTCPConnection -State Listen -LocalPort $puerto -ErrorAction SilentlyContinue) }

Paso 'Docker (QA narrativo)'
docker info --format '{{.ServerVersion}}' *> $null; if ($LASTEXITCODE -ne 0) { throw 'Docker Desktop no está en marcha: ábrelo y repite.' }
$archivos = @('compose.yaml', 'compose.narrativa.yaml', 'compose.integracion.yaml') + @($ComposeAdicional | Where-Object { $_ })
foreach ($a in $archivos) { if (-not (Test-Path -LiteralPath (Join-Path $Qa $a))) { throw "Falta el archivo Compose $a en $Qa." } }
$compose = @('compose', '-p', 'prisaly-narrativa-qa'); foreach ($a in $archivos) { $compose += @('-f', $a) }
Push-Location $Qa
try {
  docker @compose up -d --wait
  if ($LASTEXITCODE -ne 0) { throw 'El QA narrativo no quedó saludable (docker compose logs backend).' }
} finally { Pop-Location }

Paso 'Señalización Wilbur (127.0.0.1:8898/8899)'
$expuesta = @(Escucha 8898) + @(Escucha 8899) | Where-Object { $_.LocalAddress -notin '127.0.0.1', '::1' }
if ($expuesta) { throw "La señalización ya escucha en $($expuesta[0].LocalAddress) (PID $($expuesta[0].OwningProcess)): deténla con Detener-PRISALY-MUNDO24.ps1 y repite." }
if (-not (Escucha 8898)) {
  $logs = Join-Path $Trabajo 'logs'; New-Item -ItemType Directory -Force -Path $logs, (Join-Path $Trabajo 'www') | Out-Null
  $precarga = Join-Path $PSScriptRoot 'enlazar-localhost.cjs'
  $consola = Join-Path $logs ("wilbur-{0}.log" -f (Get-Date -Format yyyyMMdd-HHmmss))
  $node = (Get-Command node).Source
  $linea = "cmd.exe /d /c `"`"$node`" -r `"$precarga`" dist\index.js --player_port 8898 --streamer_port 8899 --sfu_port 8889 --http_root `"$Trabajo\www`" --log_folder `"$logs`" --console_messages verbose > `"$consola`" 2>&1`""
  $pidW = Crear $linea $Wilbur
  $t = Get-Date; while (-not (Escucha 8898) -and ((Get-Date) - $t).TotalSeconds -lt 30) { Start-Sleep 1 }
  if (-not (Escucha 8898)) { throw "Wilbur no arrancó; ver $consola" }
  Write-Host "Wilbur en marcha (cmd PID $pidW), registro $consola"
}
Escucha 8898; Escucha 8899

Paso "MUNDO-24 ($Rhi)"
$unreal = @(Get-CimInstance Win32_Process -Filter "Name='UnrealEditor.exe' OR Name='PrisalyPrototipo.exe'" | Where-Object { $_.CommandLine -match 'PrisalyPrototipo|PRISALY-LAB-03' })
if ($unreal.Count) { Write-Host "MUNDO-24 ya está en marcha (PID $($unreal.ProcessId -join ', '))."; return }
$evid = Join-Path $Mundo 'evidencias\ps2-front'; New-Item -ItemType Directory -Force -Path $evid | Out-Null
$log = Join-Path $evid ("unreal-ps2-{0}.log" -f (Get-Date -Format yyyyMMdd-HHmmss))
$proyecto = Join-Path $Mundo 'PrisalyPrototipo\PrisalyPrototipo.uproject'
$argumentos = @('-RenderOffScreen', '-ResX=1280', '-ResY=720', '-ForceRes', '-ExecCmds="scalability 1"',
  '-PixelStreamingConnectionURL=ws://127.0.0.1:8899/', '-PixelStreamingID=PRISALY-LAB-03', '-PixelStreamingEncoderCodec=H264',
  '-PixelStreamingWebRTCFps=30', '-PixelStreamingWebRTCMinPort=49152', '-PixelStreamingWebRTCMaxPort=49215',
  '-PixelStreamingAllowPixelStreamingCommands=false', '-PrisalyTransporte=ps2', '-PrisalySesion=ses-lab-ps2-0001',
  '-PrisalyDepuracion', "-abslog=`"$log`"")
if ($Rhi -eq 'd3d11') { $argumentos += '-d3d11' }
if ($Paquete) {
  # Ejecutable real del paquete (el PrisalyPrototipo.exe de la raíz solo lanza este y termina).
  $exe = Join-Path $Paquete 'Windows\PrisalyPrototipo\Binaries\Win64\PrisalyPrototipo.exe'
  if (-not (Test-Path $exe)) { throw "No existe $exe" }
  if (-not (Test-Path (Join-Path $Paquete 'Windows\protocolo\esquemas\v1'))) { throw 'Falta Windows\protocolo junto al ejecutable.' }
  $pidU = Crear ("`"$exe`" " + ($argumentos -join ' ')) (Split-Path $exe)
} else {
  $pidU = Crear ("`"$Motor`" `"$proyecto`" -game " + ($argumentos -join ' ')) (Split-Path $Motor)
}
Write-Host "Unreal PID $pidU ($(if ($Paquete) { "paquete $Paquete" } else { "editor" })), registro $log"
# Mientras el VC++ Redistributable del equipo sea < 14.50, UE abre un cuadro «Warning» modal que detiene el arranque.
Add-Type -Namespace Prisaly -Name Ventana -MemberDefinition '[DllImport("user32.dll")] public static extern System.IntPtr PostMessage(System.IntPtr h, uint m, System.IntPtr w, System.IntPtr l);'
$t = Get-Date
while (((Get-Date) - $t).TotalSeconds -lt $EsperaUnrealSeg) {
  $p = Get-Process -Id $pidU -ErrorAction SilentlyContinue
  if (-not $p) { throw "UnrealEditor terminó durante el arranque; ver $log" }
  if ($p.MainWindowTitle -eq 'Warning') { [Prisaly.Ventana]::PostMessage($p.MainWindowHandle, 0x0010, [IntPtr]::Zero, [IntPtr]::Zero) | Out-Null; Write-Host 'Aviso de VC++ cerrado (instala vc_redist 14.50 para evitarlo).' }
  if ((Test-Path $log) -and (Select-String -Path $log -Pattern 'CB-04 catalogo visual' -Quiet)) { break }
  Start-Sleep 3
}
if (-not ((Test-Path $log) -and (Select-String -Path $log -Pattern 'CB-04 catalogo visual' -Quiet))) { throw "MUNDO-24 no terminó de cargar en $EsperaUnrealSeg s; ver $log" }
Write-Host "`nListo: portal http://localhost:18375 · señalización ws://127.0.0.1:8898 · MUNDO-24 PID $pidU ($Rhi)." -ForegroundColor Green
