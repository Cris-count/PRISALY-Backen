# DC-DIA-INTEGRACION-05 · Detiene MUNDO-24, la señalización Wilbur y (con -IncluirDocker) los contenedores del QA narrativo.
# Solo procesos identificados por su línea de órdenes; nunca dc105. `docker compose stop` conserva contenedores y volúmenes.
param([string]$Qa = 'C:\Users\Heiner\prisaly-narrativa-qa', [switch]$IncluirDocker)
$unreal = Get-CimInstance Win32_Process -Filter "Name='UnrealEditor.exe' OR Name='PrisalyPrototipo.exe'" | Where-Object { $_.CommandLine -match 'PrisalyPrototipo|PRISALY-LAB-03' }
foreach ($u in $unreal) { Stop-Process -Id $u.ProcessId -Force; Write-Host "MUNDO-24 detenido (PID $($u.ProcessId))." }
$wilbur = Get-CimInstance Win32_Process -Filter "Name='node.exe'" | Where-Object { $_.CommandLine -match 'dist[\\/]index\.js' -and $_.CommandLine -match '8898' }
foreach ($w in $wilbur) { Stop-Process -Id $w.ProcessId -Force; Write-Host "Señalización detenida (PID $($w.ProcessId))." }
if ($IncluirDocker) {
  Push-Location $Qa
  try { docker compose -p prisaly-narrativa-qa -f compose.yaml -f compose.narrativa.yaml -f compose.integracion.yaml stop } finally { Pop-Location }
}
