# DC-DIA-INTEGRACION-04 · MUNDO-24 + Pixel Streaming 2: primer diálogo real y regresión A → B → A → C

Fecha: 2026-11-30. QA aislado `prisaly-narrativa-qa` (http://localhost:18375). Señalización Wilbur UE5.8-0.1.0 (player 8898, streamer 8899, ID `PRISALY-LAB-03`). MUNDO-24 `b79df26` sobre UE 5.8.4 CL 58902052, sin recompilar. Frontend `feature/dialogos-dinamicos-integrados` con el perfil `narrativa-qa-sim`. Backend `feature/esquema-integral-m3-m5`.

Sin eventos artificiales en el puente: los eventos de Unreal (`interactuable.*`, `edificio.*`, `zona.*`) salen del juego y las órdenes de Angular reciben `orden.ack` de Unreal. Registro completo en los `*.jsonl` de esta carpeta (registro del puente de MUNDO-24).

La entrada del jugador viaja por la biblioteca oficial de Epic (`emitUIInteraction` y la entrada de teclado y ratón de Pixel Streaming):
- La E, la navegación «Caminar a…» y los clics se enviaron como pulsaciones y clics del navegador.
- Para mantener W pulsada durante 1–2,5 s se despacharon `keydown`/`keyup` sobre el documento. Las pulsaciones del navegador son instantáneas y no desplazan al avatar.

## 1. Primer diálogo real (caso A, guion publicado por el docente desde el Case Builder)

Caso «Caso integrado DIA-03: lesión en urgencias», guion v1, huella `8bb2b566…`. Estudiante `estudiante.dc106`, intento `063d1960` en `EXPLORACION`.

| Comprobación | Resultado |
|---|---|
| Vídeo real en el navegador | Sí: 1280×720 y la ciudad visible (`a1-video-plaza.jpg`) |
| DataChannel bidireccional | `mundo.listo` (Unreal→Angular), `sesion.iniciar` → `orden.ack` |
| `caso.configurar` y `orden.ack` | Aceptado; Unreal: «CB-04 caso.configurar aplicado … edificios [hospital_entrada], npcs [hosp-npc-doctor]» |
| Hospital habilitado | El visor ofrece solo «Caminar a Hospital»; `avatar.irA`, `puerta.abrir`, `edificio.entro` con ACK |
| Interacción con el médico real | Unreal: «Disponible: hosp-npc-doctor», «Activado hosp-npc-doctor: enviado a Angular» |
| Evento del NPC recibido por Angular | `interactuable.activado` → Angular envía `camara.enfocar` y `npc.reproducirAnimacion` («hablar»), ambos con ACK |
| Diálogo publicado, texto exacto | «Dra. Valeria Rivas: Buenas noches. El paciente llegó a las 23:40 con una herida en el antebrazo y dice que fue en una pelea.» y «Guardé la ropa en una bolsa sellada y avisé a la Policía antes de atenderlo.» (`a2-…`, `a3-…`) |
| Fin de la conversación | `npc.reproducirAnimacion` («idle»), `interactuable.estado` («completado») y `camara.liberar` con ACK; «Conversaciones terminadas: 1 de 1» (`a4-…`) |
| Reconexión sin contaminación | `caso.configurar`: «mismo contexto y misma huella, sin cambios»; `estado.restaurar` con ACK; «Acceso recuperado: Hospital»; sin personajes ajenos |

## 2. Regresión A → B → A → C (una sola instancia, D3D11)

| Paso | Estudiante | Caso / guion | `caso.configurar` aplicado (contexto, huella, contenido) | NPC activado | Diálogo mostrado |
|---|---|---|---|---|---|
| A | dc106 | DIA-03 Hospital, `8bb2b566` | `cv-113fe198`, `3ad3959ed641`, hospital + hosp-npc-doctor | hosp-npc-doctor | Dra. Valeria Rivas, texto exacto |
| B | demo | Fiscalía, `30abda1a` | `cv-af82a5e5`, `8c577a8ff384`, fiscalia + fis-npc-fiscal | fis-npc-fiscal | Fiscal Laura Méndez: «Revisé el informe médico…», «Antes de imputar…» |
| A | dc106 | DIA-03 Hospital, `8bb2b566` | `cv-90ece860`, `3ad3959ed641` (misma huella que el primer A), hospital + hosp-npc-doctor | hosp-npc-doctor | Dra. Valeria Rivas, sin rastro de la Fiscalía (`r3-…`) |
| C | demo | Comisaría, `70de32da` | `cv-5dba6211`, `ff9f8755099d`, policia + pol-npc-oficial | pol-npc-oficial | Subcomisario Héctor Torres: «Recibimos la denuncia…», «La bolsa con la ropa…» (`r4-…`) |
| Reconexión en C | demo | — | «mismo contexto y misma huella, sin cambios» + `estado.restaurar` | — | «Acceso recuperado: Comisaría», conversación completada conservada |

En cada paso el visor ofreció solo el edificio y el personaje del caso: el recorrido y la lista de personajes se reconstruyen con cada `caso.configurar`. `WaitForGPU`: 0 apariciones en toda la ejecución D3D11 (`regresion-d3d11-unreal-extracto.log`). Los guiones de B y C se escribieron con la API oficial del docente (`PUT/POST …/narrativa`, `mundo24/caso_mundo24.py`); el de A se escribió en la interfaz del Case Builder (DC-DIA-INTEGRACION-03).

## 3. Defecto encontrado y mitigación

- **D3D12 en GTX 1650 Ti Max-Q (este equipo).** Tras cambiar de interior (entrar a la Fiscalía o al Hospital) o reconectar, Unreal registra `LogPixelCapture: Error: UPixelCaptureMediaCapture::WaitForGPU: Timed out waiting for fence to be written!`. A partir de ahí el vídeo queda congelado (siguen llegando fotogramas con la misma imagen), la entrada deja de procesarse y en un caso el proceso terminó sin generar informe de fallo (`defecto-d3d12-waitforgpu.log`, 6 apariciones en 3 ejecuciones).
- **Mitigación sin recompilar:** arrancar con `-d3d11` (`mundo24/Iniciar-MUNDO-24-Wilbur.ps1 -Rhi d3d11`). Con D3D11 la regresión completa y la reconexión pasaron sin errores.
- **Aviso de Visual C++ Redistributable 14.42 (< 14.50).** Abre un cuadro modal «Warning» que detiene el arranque hasta cerrarlo. Instalar `Engine\Extras\Redist\en-us\vc_redist.x64.exe` requiere administrador.
- **Regla académica, sin cambios:** un estudiante no puede repetir el mismo caso (`409 REPETICION_NO_HABILITADA`). Por eso A usa a dc106 y B y C usan a demo.
