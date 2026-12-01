# DC-DIA-INTEGRACION-04 · Arranca MUNDO-24 (b79df26) como streamer Pixel Streaming 2 contra la señalización oficial Wilbur
# UE5.8-0.1.0 (player 8898, streamer 8899). Mismos argumentos que mundo-24\5-Iniciar-MUNDO-24-PS2.ps1; la única diferencia
# es que Wilbur escucha en 0.0.0.0 (no tiene opción de enlace), así que la comprobación de puertos acepta cualquier dirección.
# Una sola instancia: se niega si hay otro Unreal de PRISALY en marcha.
param([ValidateSet('d3d12','d3d11')][string]$Rhi = 'd3d12')
$ErrorActionPreference = 'Stop'
$raiz = 'C:\Users\Heiner\Desktop\mundo Simulador\mundo-24'
$proyecto = Join-Path $raiz 'PrisalyPrototipo\PrisalyPrototipo.uproject'
$motor = 'C:\Program Files\Epic Games\UE_5.8\Engine\Binaries\Win64\UnrealEditor.exe'
$evidencias = Join-Path $raiz 'evidencias\ps2-front'
$log = Join-Path $evidencias ("unreal-ps2-{0}.log" -f (Get-Date -Format yyyyMMdd-HHmmss))
$otros = @(Get-CimInstance Win32_Process -Filter "Name='UnrealEditor.exe' OR Name='UnrealEditor-Cmd.exe' OR Name='PrisalyPrototipo.exe'" -ErrorAction SilentlyContinue)
if ($otros.Count) { throw "Ya hay una instancia Unreal en marcha (PID $($otros.ProcessId -join ', '))." }
foreach ($puerto in 8898, 8899) {
  if (-not (Get-NetTCPConnection -LocalPort $puerto -State Listen -ErrorAction SilentlyContinue)) { throw "No hay señalización en el puerto $puerto." }
}
New-Item -ItemType Directory -Force -Path $evidencias | Out-Null
$argumentos = @(
  "`"$proyecto`"", '-game', '-RenderOffScreen', '-ResX=1280', '-ResY=720', '-ForceRes', '-ExecCmds="scalability 1"',
  '-PixelStreamingConnectionURL=ws://127.0.0.1:8899/', '-PixelStreamingID=PRISALY-LAB-03', '-PixelStreamingEncoderCodec=H264',
  '-PixelStreamingWebRTCFps=30', '-PixelStreamingWebRTCMinPort=49152', '-PixelStreamingWebRTCMaxPort=49215',
  '-PixelStreamingAllowPixelStreamingCommands=false', '-PrisalyTransporte=ps2', '-PrisalySesion=ses-lab-ps2-0001',
  '-PrisalyDepuracion', "-abslog=`"$log`""
)
# Mitigación DC-DIA-INTEGRACION-04: en GPU de portátil (GTX 1650 Ti) D3D12 bloquea la captura PS2 (WaitForGPU) al cambiar de interior.
if ($Rhi -eq 'd3d11') { $argumentos += '-d3d11' }
$p = Start-Process -FilePath $motor -ArgumentList $argumentos -PassThru
[pscustomobject]@{ pid = $p.Id; registro = $log } | ConvertTo-Json -Compress
