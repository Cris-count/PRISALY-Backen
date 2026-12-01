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

## 4. Regresión original A → B → A → C (DC-DIA-INTEGRACION-05)

Casos del contrato creados con la API oficial del docente (`mundo24/contrato_abac.py`, `contrato-abac-publicaciones.json`); estudiante `estudiante.demo`, que no había hecho ninguno: un caso nuevo por paso y, en el regreso, el mismo intento A reanudado. Sin cambios de reglas. Un solo conjunto de binarios Unreal durante toda la prueba (`binarios-unreal-sha256.txt`), una sola instancia (editor, D3D11). Para medir la contaminación con el criterio más estricto se conversó siempre con el **mismo NPC** (`hosp-npc-doctor`).

| Paso | Edificios / NPC activos (Unreal) | Huella `caso.configurar` | Contexto | Publicación narrativa (idGuion · hashDefinicion) | Diálogo del médico mostrado |
|---|---|---|---|---|---|
| A | hospital + policia / hosp-npc-doctor + pol-npc-oficial | `dfcd097048fa6419…` | `cv-bc1130db…` | `56262970…` · `e5662436…` | «Dra. Ana Mora: A · El paciente ingresó con un corte limpio en la mano izquierda.» |
| B | fiscalia + hospital / fis-npc-fiscal + hosp-npc-doctor | `6c78b55d65f9c17c…` | `cv-b3a78502…` | `d809cd86…` · `53189bb4…` | «Dr. Luis Vega: B · Las lesiones son compatibles con una caída desde la escalera.» |
| A (regreso) | hospital + policia / hosp-npc-doctor + pol-npc-oficial | `dfcd097048fa6419…` | `cv-7875d915…` | `56262970…` · `e5662436…` (misma) | «Dra. Ana Mora: A · El paciente ingresó…» (sin rastro de B) |
| C | hospital + policia / hosp-npc-doctor + pol-npc-oficial | `dfcd097048fa6419…` | `cv-598cecbf…` | `541d09d0…` · `1005f2aa…` | «Dra. Inés Paz: C · La paciente llegó acompañada y con miedo de hablar.» |

- **Huellas visuales A/C:** idénticas (`dfcd097048fa6419b906964eba95cb2ad494801ff3059fba1f4984861eed63aa`). B difiere (`6c78b55d…`). La huella solo depende de la versión del catálogo, los edificios y los NPC (`derivarCasoConfigurar`).
- **Publicaciones A/C:** distintas en `idGuion`, `hashDefinicion`, nombres y textos. Cada intento abre su propio contexto visual (`cv-…`), así que la misma escena no reutiliza el estado narrativo de otro intento.
- `WaitForGPU`: 0. Registros: `contrato-abac-unreal-extracto.log` y `contrato-abac-puente.jsonl` (88 eventos); capturas `contrato-1-A.jpg` … `contrato-4-C.jpg`.

## 5. Arranque reproducible desde una sesión nueva

1. `Detener-PRISALY-MUNDO24.ps1 -IncluirDocker` dejó los puertos 8898, 8899 y 18375 libres, sin Unreal y sin contenedores del QA en marcha; dc105 no se tocó.
2. `Iniciar-PRISALY-MUNDO24.ps1` se lanzó en un `powershell.exe` nuevo, sin perfil y oculto, y levantó PostgreSQL, Mailpit, Backend y Frontend (sanos), Wilbur en 127.0.0.1 y Unreal (D3D11). El cuadro del VC++ se cerró solo.
3. El proceso del lanzador terminó. Unreal (padre ya inexistente: creado por WMI) y Wilbur (padre `cmd.exe` creado por WMI) siguieron en marcha y sirvieron toda la regresión del apartado 4.
4. Puertos de señalización solo en `127.0.0.1` (`senalizacion-puertos.txt`).

## 6. Paquete autónomo

Recuperado de `Saved\StagedBuilds\Windows` (salida `-stage` del empaquetado `b79df26`), con la fase de archivo completada sin recompilar (`paquete-b79df26-VERSION.txt`). Arrancado con `Iniciar-PRISALY-MUNDO24.ps1 -Paquete …`:
- Arranque en unos 6 s.
- Esquemas cargados desde `MUNDO-24-Win64-b79df26/Windows/protocolo/esquemas/v1`.
- Misma huella `dfcd0970…` para el caso C.
- El médico presenta el diálogo C exacto.
- Sin aviso de VC++ ni `WaitForGPU` (`paquete-b79df26-unreal-extracto.log`).

## 7. Validación manual (persona física): PENDIENTE

Todo lo anterior es **automatizado**, desde el navegador integrado controlado por el asistente:
- Clics y pulsaciones de E y Enter del navegador.
- W mantenida mediante `keydown`/`keyup` despachados en la página, por la entrada oficial de Pixel Streaming.

No se acredita interacción manual. Una persona debe comprobar en http://localhost:18375, con el teclado y el ratón físicos:
1. Mover el avatar (WASD, clic, girar la cámara con el botón derecho).
2. Entrar y salir de un edificio (E y salida por la puerta).
3. Activar al personaje (E) y ver la cámara de conversación y la animación «hablar».
4. Leer el diálogo publicado completo y terminar la conversación (animación «idle» y cámara liberada).
5. Desconectar y «Reconectar y recuperar recorrido».
6. Volver al portal → «Finalizar investigación» → confirmar → cuestionario.

## 8. DC-DIA-CIERRE-06 · Incidencia «La sesión todavía no está abierta» y actividad para la prueba manual

**Diagnóstico** (antes de tocar la interfaz; reproducido con `estudiante.demo`):
- Las sesiones siguen `EnCurso` después de `finPrevisto` por diseño. M4 solo las cierra el docente o el cierre automático DD-01 (`PRISALY_M4_CIERRE_AUTOMATICO_ENABLED`, apagado en este QA; margen P1D).
- Iniciar fuera de horario → **HTTP 403 `INICIO_NO_AUTORIZADO`** («El estudiante no cumple las condiciones para iniciar el intento»), según RF-22 (`LimiteTemporalDesdeM4`: solo mientras `ahora < finPrevisto`).
- Caso ya hecho → 409 `REPETICION_NO_HABILITADA`. Intento previo → 200 «reanudado».
- El portal decide «Abierta» y el botón solo con `estadoSesion`, sin mirar `finPrevisto`. Traduce ese 403 como «La sesión todavía no está abierta por tu docente», un texto engañoso cuando el periodo ya terminó.
- No se cambió ninguna regla ni fecha.

**Actividad preparada** (`mundo24/actividad_prueba_manual.py`, endpoints oficiales de administrador, docente y estudiante; sin SQL):
- Estudiante nuevo `estudiante.manual01@prisaly.test`, con 1 convocatoria.
- Caso «Prueba manual MUNDO-24: herida en urgencias» (`093c5706…`), Hospital + Comisaría con médico + oficial; guion v1 `8ad57ac4…`.
- Sesión `79a8e35b…`: 2026-11-30 20:54 → 2026-12-01 04:53 (hora local), abierta.
- Intento `ecab54f2…` iniciado para comprobarlo: `EXPLORACION`, P1 igual a la publicación, límite 04:44.
