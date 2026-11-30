# MUNDO-24 + Pixel Streaming 2 sobre el QA narrativo aislado (DC-DIA-INTEGRACION-04)

Solo QA local (`prisaly-narrativa-qa`, http://localhost:18375). No aplicar en dc105, Staging ni producción.

## Componentes y versiones

| Pieza | Origen | Versión / huella |
|---|---|---|
| Unreal Engine | Instalación local | 5.8.4, CL 58902052 (`Engine/Build/Build.version`) |
| MUNDO-24 | `Desktop\mundo Simulador\mundo-24.zip` (proyecto con binarios de editor ya compilados) | rama `feature/mundo-24-dc-mvp-07`, `b79df26`; compilado para 5.8.4 CL 58902052, sin recompilar |
| Catálogo visual | MUNDO-24 `protocolo/catalogo`, Backend M3 y Frontend | `catalogo-visual-1`, SHA-256 `bfa39caac8aaf2afb9c1177ac8024de14cac6a47a320f49e8b4813579ec7ccfe` (idéntico en los tres) |
| Señalización | Release oficial de Epic `EpicGamesExt/PixelStreamingInfrastructure` `UE5.8-0.1.0` | `UE5.8-0.1.0.zip` SHA-256 `215a6791d2a3ab3f7e50152cfd75c5584f69cb30721668ccaa9c3c469819f1c3`; Wilbur 3.0.0 |
| Biblioteca del visor | Frontend `@epicgames-ps/lib-pixelstreamingfrontend-ue5.8` | 0.1.4 |

La señalización propia del laboratorio PS2-LAB-03 (`infraestructura/senalizacion-local.mjs`, `C:\PRISALY\laboratorio-ps2`) no está en ningún repositorio ni en este equipo. Se sustituye por la señalización oficial de Epic con los mismos puertos e ID.

## Arranque (orden)

1. QA narrativo: `docker compose -p prisaly-narrativa-qa -f compose.yaml -f compose.narrativa.yaml -f compose.integracion.yaml up -d --wait`, con la imagen del Frontend construida con `ng build --configuration narrativa-qa-sim`.
2. Señalización (carpeta de trabajo `C:\Users\Heiner\prisaly-ps2`):
   - Descargar `https://github.com/EpicGamesExt/PixelStreamingInfrastructure/releases/download/UE5.8-0.1.0/UE5.8-0.1.0.zip` y comprobar la huella.
   - `npm install --ignore-scripts --workspace=Common --workspace=Signalling --workspace=SignallingWebServer`, después `npm run build:cjs` en `Common` y `Signalling`, y `npm run build` en `SignallingWebServer`.
   - `node SignallingWebServer/dist/index.js --player_port 8898 --streamer_port 8899 --http_root <carpeta> --log_folder <carpeta>`.
   - Wilbur escucha en todas las interfaces (no tiene opción de enlace): mantener el cortafuegos de Windows cerrado para 8898/8899.
3. MUNDO-24: los argumentos de `mundo-24\5-Iniciar-MUNDO-24-PS2.ps1` (`-PixelStreamingConnectionURL=ws://127.0.0.1:8899/`, `-PixelStreamingID=PRISALY-LAB-03`, `-PrisalyTransporte=ps2`, `-PrisalySesion=ses-lab-ps2-0001`). Ese script exige escucha en `127.0.0.1` exacto, y Wilbur escucha en `0.0.0.0`. Por eso se usa `mundo24/Iniciar-MUNDO-24-Wilbur.ps1`: mismos argumentos, una sola instancia, y `-Rhi d3d11` opcional. Las rutas son las de este equipo. **En este equipo usar `-Rhi d3d11`** (con D3D12 la captura se bloquea, ver «Resultados»). Al arrancar puede salir el cuadro «Warning» del Visual C++ Redistributable: hay que cerrarlo para que continúe.
4. Visor: portal del estudiante en http://localhost:18375 → intento en `EXPLORACION` → «Abrir simulación 3D». El visor usa `ws://127.0.0.1:8898/`, streamer `PRISALY-LAB-03` y sesión `ses-lab-ps2-0001`, y solo se habilita desde el Origin `http://localhost:18375`.

## Requisitos del equipo

- Visual C++ Redistributable ≥ 14.50.35719.0. UE 5.8.4 avisa si es más antiguo (este equipo tiene 14.42.34438.0) y lo incluye en `Engine\Extras\Redist\en-us\vc_redist.x64.exe`. Instalarlo requiere administrador.

## Resultados

Ver `evidencias/mundo24-ps2.md`:
- Primer diálogo real con el médico de MUNDO-24.
- Regresión A → B → A → C y reconexión, todo con D3D11.
- Con D3D12 esta GPU bloquea la captura de Pixel Streaming (`WaitForGPU`) al cambiar de interior o al reconectar.
