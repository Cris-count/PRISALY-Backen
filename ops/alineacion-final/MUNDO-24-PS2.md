# MUNDO-24 + Pixel Streaming 2 sobre el QA narrativo aislado (DC-DIA-INTEGRACION-04/05)

Solo QA local (`prisaly-narrativa-qa`, http://localhost:18375). No aplicar en dc105, Staging ni producción.

## Componentes y versiones

| Pieza | Origen | Versión / huella |
|---|---|---|
| Unreal Engine | Instalación local | 5.8.4, CL 58902052 |
| MUNDO-24 (proyecto) | `Desktop\mundo Simulador\mundo-24.zip` → `mundo-24\` | `b79df26`; binarios de editor ya compilados para 5.8.4 (SHA-256 en `evidencias/mundo24-ps2/binarios-unreal-sha256.txt`) |
| MUNDO-24 (paquete autónomo) | `Desktop\mundo Simulador\MUNDO-24-Win64-b79df26\` | Salida `-stage` del empaquetado `b79df26` (BUILD SUCCESSFUL, 27-nov) + `protocolo`; ejecutable `315e6264…` |
| Catálogo visual | MUNDO-24, Backend M3 y Frontend | `catalogo-visual-1`, `bfa39caac8aaf2afb9c1177ac8024de14cac6a47a320f49e8b4813579ec7ccfe` |
| Señalización | Release oficial `EpicGamesExt/PixelStreamingInfrastructure` `UE5.8-0.1.0` | ZIP `215a6791d2a3ab3f7e50152cfd75c5584f69cb30721668ccaa9c3c469819f1c3`; Wilbur 3.0.0 |
| Biblioteca del visor | Frontend `@epicgames-ps/lib-pixelstreamingfrontend-ue5.8` | 0.1.4 |

La señalización propia PS2-LAB-03 no está en ningún repositorio ni en este equipo; la sustituye Wilbur con los mismos puertos e ID.

## Perfil operativo de este equipo

- **D3D11** (`-d3d11`). Con D3D12, la GTX 1650 Ti Max-Q congela la captura de Pixel Streaming (`WaitForGPU: Timed out waiting for fence`) al cambiar de interior o al reconectar.
- **Señalización solo en `127.0.0.1`.** Wilbur no tiene opción de enlace y el cortafuegos de Windows permite «Node.js JavaScript Runtime» en redes públicas. La precarga `mundo24/enlazar-localhost.cjs` fuerza `127.0.0.1` sin tocar el código de Epic. Esto basta porque el vídeo WebRTC va directo entre Unreal y el navegador y no pasa por Wilbur.
- **Paquete autónomo recomendado.** Arranca en segundos, sin editor y sin el aviso de VC++. El modo editor queda para depurar.

## Arranque y detención (`ops/alineacion-final/mundo24/`)

Preparación una sola vez:
1. Descargar el release `UE5.8-0.1.0` en `C:\Users\Heiner\prisaly-ps2\infra` y comprobar la huella.
2. `npm install --ignore-scripts --workspace=Common --workspace=Signalling --workspace=SignallingWebServer`.
3. `npm run build:cjs` en `Common` y en `Signalling`, y `npm run build` en `SignallingWebServer`.

Iniciar todo; es idempotente y reutiliza lo que ya está en marcha:

```powershell
.\Iniciar-PRISALY-MUNDO24.ps1 -Paquete 'C:\Users\Heiner\Desktop\mundo Simulador\MUNDO-24-Win64-b79df26'
```

```powershell
.\Iniciar-PRISALY-MUNDO24.ps1            # modo editor (proyecto + UnrealEditor -game), 3-8 min la primera vez
```

1. `docker compose … up -d --wait` del QA: postgres, mailpit, backend y frontend. Conserva volúmenes. Docker Desktop debe estar abierto.
2. Wilbur en 127.0.0.1:8898/8899, con registro en `prisaly-ps2\logs\wilbur-*.log`.
3. MUNDO-24 con D3D11 y los argumentos de `5-Iniciar-MUNDO-24-PS2.ps1`. Si sale el cuadro «Warning» del VC++, el script lo cierra; espera hasta «CB-04 catalogo visual».

Wilbur y Unreal se crean con `Win32_Process.Create` (WMI): no son hijos de la consola ni de ninguna sesión, así que siguen en marcha al cerrarlas. Comprobado: el lanzador terminó y Unreal y Wilbur siguieron en marcha (`evidencias/mundo24-ps2.md`).

Detener:

```powershell
.\Detener-PRISALY-MUNDO24.ps1               # Unreal + Wilbur
```

```powershell
.\Detener-PRISALY-MUNDO24.ps1 -IncluirDocker # y docker compose stop (sin borrar contenedores ni volúmenes)
```

Visor: portal del estudiante en http://localhost:18375 → intento en `EXPLORACION` → «Abrir simulación 3D» → «Conectar ciudad 3D». Usa `ws://127.0.0.1:8898/`, streamer `PRISALY-LAB-03` y sesión `ses-lab-ps2-0001`, y solo se habilita desde el Origin `http://localhost:18375` (perfil Angular `narrativa-qa-sim`).

## Editor frente a paquete distribuible

| | Proyecto con el editor (`UnrealEditor.exe proyecto -game`) | Paquete (`Windows\PrisalyPrototipo\Binaries\Win64\PrisalyPrototipo.exe`) |
|---|---|---|
| Requisitos | Unreal Engine 5.8.4 instalado (~decenas de GB) y los módulos de editor compilados para ese CL exacto | Solo el paquete (0,93 GB) y la carpeta `protocolo` junto al ejecutable |
| Contenido | Assets sin cocinar; usa la DDC y compila shaders la primera vez | Contenido cocinado en `.pak`/IoStore |
| Arranque | Minutos (DDC, shaders) | Segundos |
| Cambios | Refleja el código y los assets actuales del proyecto | Fijo a `b79df26`; cualquier cambio exige reempaquetar (`11-Empaquetar-MUNDO-24-Windows.ps1`, ~4-40 min, requiere cerrar el editor) |
| Avisos | VC++ < 14.50 abre un cuadro modal | No apareció |

No se reempaquetó: el paquete recuperado corresponde exactamente al código ejecutado (`b79df26`).

## Requisito pendiente del equipo (administrador)

Visual C++ Redistributable ≥ 14.50.35719.0; el equipo tiene 14.42.34438.0. El instalador oficial viene con el motor:

- Ruta: `C:\Program Files\Epic Games\UE_5.8\Engine\Extras\Redist\en-us\vc_redist.x64.exe`
- Versión 14.50.35719.0, firma Microsoft válida.
- SHA-256 `6ffdeeff6aae9f5dcd52217571b2c2a47de367af8aa3db953542bf25c4c29a0d`.

Ejecutarlo como administrador con la opción reparar o instalar. Solo afecta al modo editor.

## Resultados

Ver `evidencias/mundo24-ps2.md`.
