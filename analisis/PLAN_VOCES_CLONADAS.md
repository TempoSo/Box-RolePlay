# 🎙️ Plan vivo — Creación y clonado de voces (PocketTTS MediaPipe + Supertonic 3)

> **Documento vivo de continuidad.** Aquí queda definido el flujo completo, las decisiones tomadas, el contrato de la API, el estado de implementación y lo que falta. Actualizar la sección de estado conforme avance el trabajo. Hermanos: [`CAMBIOS.md`](CAMBIOS.md) · [`PLAN_PRUEBAS.md`](PLAN_PRUEBAS.md) · [`BUGS.md`](BUGS.md).

Última actualización: **2026-12-20**

---

## 1. Objetivo

Que un usuario sin conocimientos técnicos pueda **crear una voz propia desde Nexo** (grabar o importar un WAV), ver el progreso dentro de la propia interfaz de Nexo y usarla después en personajes y llamadas, sin abrir Colab, sin PC encendida y sin tocar archivos del modelo.

El sistema cubre **dos motores de voz** desde una única pantalla y un único backend gratuito:

- **PocketTTS vía MediaPipe + LiteRT** (`pocket_tts_es_int8.litertlm`): voces laterales `voices/<id>.bin` (`PKTV`). Es el motor estable para llamada/lectura.
- **Supertonic 3** (sherpa-onnx, modelo ya existente en Nexo): voz de estilo (`style_ttl` + `style_dp`) convertible a `voice.bin` de una sola voz.
- **PocketTTS vía Sherpa** (el que ya existe hoy): **se mantiene exactamente igual** que hasta ahora (Voice Studio guarda la muestra WAV en local y Sherpa clona en el móvil con `referenceAudio` + `encoder.onnx`); no pasa por el servidor.

---

## 2. Decisiones tomadas

### 2.1. Por motor

| Motor | Cómo se crea la voz | Dónde se ejecuta | Archivo/resultado en Nexo | Notas |
|---|---|---|---|---|
| **Pocket Sherpa** (actual) | Grabar/importar WAV → se guarda la muestra | 100 % en Android (sin cambios) | WAV de referencia en la biblioteca actual | No se toca el flujo actual. Sigue siendo el clonado instantáneo local. |
| **Pocket MediaPipe** (nuevo) | Grabar/importar WAV → servidor; **o** importar voz preintegrada (pack de voces públicas) | Servidor (encoder oficial `pocket-tts`, CPU) | `.../pocket_tts_es_int8.litertlm/voices/<id>.bin` (`PKTV` bf16) | El `.litertlm` base **no se modifica nunca**. `listVoices()` no muestra las voces laterales; Nexo lleva su propia biblioteca. |
| **Supertonic 3** | Grabar/importar WAV (+ frase guía para transcripción) → servidor; **o** importar JSON/voice.bin ya integrado | Servidor (`supertonic3-tts`, Rust, CPU; lento) | `voice.bin` de una sola voz (dims `1,50,256,1,8,16` + float32 `style_ttl` + `style_dp`) | El modelo ONNX de Supertonic no se duplica; el motor de Nexo cargará un `voiceStyle` propio por voz (`sid=0`). |

### 2.2. Descubrimientos técnicos confirmados (2026-12-20)

- El `.litertlm` de PocketTTS incluye las voces como secciones `GenericBinaryData` con `name=<voz>` y contenido `PKTV`.
- **`PKTV`** = `"PKTV"` (4 B) + `T` uint32 LE + `T` frames de KV-cache en **bfloat16** (redondeo al par): 6 capas × 2 (K,V) × 16 cabezas × 64 dim × 2 B = `T × 24.576` bytes. Verificado byte a byte con `lola.safetensors` y `alba.safetensors`: 0 diferencias.
- **MediaPipe PocketTTS carga voces laterales automáticamente** si existe `<directorio del .litertlm>/voices/<voiceId>.bin` con el `PKTV`. Probado con MediaPipe Python 1.5.0: `synthesize(..., voice_id="clon_side", locale="es-ES")` funcionó sin tocar el `.litertlm`. Un `.safetensors` directo en `voices/` **no** se acepta: tiene que ser el `PKTV` convertido.
- El nombre de la voz lateral puede ser arbitrario (`clon_side`, `clon_prueba`, etc.). `listVoices()` solo devuelve las voces conocidas (`lola`); el motor nativo sí sintetiza con el `voiceId` pasado en `SynthesisOptions`.
- Error nativo si falta: `PocketTTS voice embedding '<id>' not found or invalid in model_dir: <ruta>`.
- La API de MediaPipe TTS **no permite inyectar un encoder**: no hay `addVoice`/`registerVoice` ni campo de audio prompt en `Text2SpeechMetadata`; el bundle no trae `mimi.encoder`. Por eso el encoder corre fuera (servidor o PC).
- Bundle oficial español: `litert-community/pocket-tts → pocket_tts_es_int8.litertlm` (126.033.928 B; voces `lola` es-ES y `alba`; licencia **CC-BY-4.0** de Kyutai; CPU only; `com.google.mediapipe:tasks-audio:1.2.0`, `.so` arm64 ~19,9 MB).
- `kyutai/pocket-tts` es **gated**: hay que aceptar términos para el encoder (`mimi.encoder`). `kyutai/pocket-tts-without-voice-cloning` es público pero tiene el encoder a ceros; sirve para descargar embeddings ya calculados (`languages/spanish/embeddings/*.safetensors`, ~27 voces españolas).
- **PocketTTS tiene binario Rust standalone** (`pocket-tts export-voice --language spanish wav out.safetensors`), sin Python/PyTorch, ideal para el Space.
- **Supertonic 3**:
  - El Voice Builder oficial de Supertone cerró (31-ago-2026). Los clonadores comunitarios generan un JSON con `style_ttl` (dims `[1,50,256]`) y `style_dp` (`[1,8,16]`), `type: float32`, compatible con los presets.
  - Formato real de `voice.bin` de sherpa (verificado con `voice.bin` de 517.168 B): 6 × `int64` = dims (`10,50,256,10,8,16`) + `float32 style_ttl` + `float32 style_dp`. Una voz única = dims (`1,50,256,1,8,16`) + 51.200 B de TTL + 512 B de DP = 51.760 B.
  - Clonador elegido para el servidor gratuito: **`supertonic3-tts` (Rust, MIT)** con `clone --reference wav --ref-text "..." --output out.json --root-models-path <modelo> --language es` (CPU por defecto; usa `speaker_encoder.onnx` 3D-Speaker Apache-2.0). Es lento en CPU: ~25 min con 200 iteraciones en 2 núcleos; bajar con `--iters` y `--voice-quality 5` (configurable en el servidor). Alternativas GPU (`supertonic.embed`, `supertonic_embeddings_trainer`) piden CUDA 8–12 GB y 5–10 min; no entran en Space CPU gratis.
  - La transcripción de la referencia (`--ref-text`) es opcional pero muy recomendable: en Nexo se mostrará una **frase guía** para que el usuario la lea mientras graba; también se puede dejar vacía.
  - Los JSON de v2 y v3 **no son compatibles** entre sí. Nexo usa Supertonic 3 (31 idiomas).
- **Licencias**: código de `supertonic3-tts` MIT; modelo Supertonic 3 **OpenRAIL-M** (uso lícito y sin suplantación); PocketTTS/MediaPipe **CC-BY-4.0** (crédito a Kyutai); encoders y voces siempre con **consentimiento** de la persona grabada. Nunca extraer recursos de apps de pago.

### 2.3. Backend: HF Space CPU + FastAPI (con cola de trabajos)

- Un único **Hugging Face Space** gratuito con Docker + FastAPI, CPU Basic, sin tarjeta y sin PC 24/7.
- El Space se duerme por inactividad y despierta solo con la primera petición; Nexo muestra «Despertando servidor…» y reintenta. Si el proyecto crece, el mismo contenedor se migra a una VM gratis 24/7 o Cloud Run sin cambiar la API ni Nexo.
- Trabajos asíncronos: `POST /v1/voices` encola; Nexo consulta `GET /v1/voices/{id}` hasta `done` y descarga `GET /v1/voices/{id}/result`. Las peticiones HTTP no se quedan colgadas esperando a Supertonic.
- El WAV se borra al terminar el trabajo; los resultados caducan (~15 min) y se eliminan. Límite de subida y duración. `consent=true` obligatorio. API key opcional (`X-API-Key`) para reducir abuso.
- Secrets del Space: `HF_TOKEN` (para que el worker de Pocket descargue el modelo gated de Kyutai; el dueño del Space acepta la licencia) y `NEXO_API_KEY`. El token nunca va en el APK.
- Cola con un solo worker (CPU); si hay varios trabajos, se encolan. Pocket tarda segundos/decenas de segundos; Supertonic puede tardar minutos.

### 2.4. Flujo de UI en Nexo («Crear voz»)

Todo dentro de Voice Studio, con la estética actual de Nexo, sin abrir navegador:

1. Elegir **motor de destino**: `Pocket (MediaPipe)` o `Supertonic 3`. (Pocket Sherpa sigue en su flujo actual de siempre: guardar muestra WAV local.)
2. Elegir origen:
   - **Grabar** una muestra nueva (5–10 s; para Supertonic se muestra una frase guía para leer y se guarda como transcripción, editable/borrable).
   - **Importar WAV** nuevo.
   - **Importar de voces ya integradas**: catálogo de voces públicas preconvertidas (Pocket: voces españolas de Kyutai → `voices/<id>.bin`; Supertonic: JSON/voice.bin integrados).
3. Limpieza local del WAV (lo que ya existe: limpieza/DPDFNet/normalización) y aviso de **consentimiento y privacidad** («tu audio se sube a un servidor para crear la voz»).
4. Botón **«Crear voz»** → subir → estados de progreso dentro de Nexo («Limpiando audio…», «Subiendo muestra…», «Procesando en el servidor…», «Descargando voz…»), con reintento si el Space está frío o falla.
5. La voz entra en la **biblioteca** de voces (nombre editable, etiqueta del motor, duración, borrar con confirmación) y tiene botón **«Probar»** (síntesis de una frase de prueba).
6. Se puede asignar a un personaje o elegir como voz predeterminada. Las voces descargadas funcionan **sin conexión**.

---

## 3. Contrato de la API (`servidor_voces/`)

Base URL configurable en Nexo (`BuildConfig`/ajustes), por defecto la URL pública del Space.

### `POST /v1/voices` (multipart/form-data)

| Campo | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `engine` | string | sí | `pocket` (MediaPipe) o `supertonic` |
| `lang` | string | no | BCP-47 corto; por defecto `es` |
| `name` | string | no | Nombre visible sugerido |
| `transcript` | string | no | Texto de la muestra (recomendado en Supertonic) |
| `consent` | bool | sí | Debe ser `true` |
| `wav` | archivo | sí | WAV mono/estéreo PCM16, 1–30 s, ≤16 MB |

Respuesta `202`: `{ "job_id": "...", "status": "queued", "engine": "pocket", "lang": "es" }`.

### `GET /v1/voices/{job_id}`

`200`: `{ "job_id", "engine", "lang", "status": "queued|processing|done|error", "progress": 0..100, "message": "...", "voice_id": "...", "filename": "...", "error": "..." }`.

### `GET /v1/voices/{job_id}/result`

Solo si `status == "done"`. Devuelve el archivo binario con cabeceras:

- `X-Nexo-Voice-Id`: id sugerido (`voz_XXXXXXXX`).
- `X-Nexo-Engine`: `pocket` | `supertonic`.
- `X-Nexo-Format`: `pktv` (Pocket) | `supertonic_voice_bin` (Supertonic).
- `X-Nexo-Filename`: nombre sugerido.

Destino en Nexo:
- **Pocket**: `<dir modelo MediaPipe>/voices/<voice_id>.bin` (contenido `PKTV`).
- **Supertonic**: archivo de estilo propio de la voz (`<id>.bin`), cargado por `SherpaSupertonicEngine` como `voiceStyle` con `sid=0`.

### Otros

- `GET /health` → `{ "ok": true, "engines": {...}, "modelos": {...} }` (sin auth).
- Errores: `400` (validación/consentimiento), `401` (API key), `404` (job), `409` (resultado aún no listo), `413` (WAV demasiado grande), `503` (engine no disponible en el servidor).

---

## 4. Estado de implementación

### Fase 1 — Backend (en curso)
- [x] Definición del flujo y contrato (este documento).
- [x] Estructura `servidor_voces/`: `app.py` (FastAPI + cola + TTL + validación WAV + API key), `engines/pocket.py`, `engines/supertonic.py`.
- [x] Convertidor `safetensors_to_pktv.py` (formato `PKTV` bf16).
- [x] Convertidor `supertonic_style_to_voice_bin.py` (JSON → `voice.bin` de una voz).
- [x] `Dockerfile` para HF Space + `requirements.txt` + `.dockerignore` + `README.md` + script de descarga de modelo Supertonic.
- [ ] Desplegar el Space real, configurar `HF_TOKEN`/`NEXO_API_KEY` y probar un clon real de Pocket con un WAV limpio.
- [ ] Probar un clon real de Supertonic en CPU del Space y ajustar iteraciones/tiempos.

### Fase 2 — Nexo Android: motor Pocket MediaPipe
- [ ] Añadir `com.google.mediapipe:tasks-audio:1.2.0` a `Android/src/app/build.gradle.kts` (y versión en catálogo si aplica).
- [ ] Nuevo `TtsModelType.MEDIAPIPE_POCKET` y `TtsModels`/descarga (`litert-community/pocket-tts`, `pocket_tts_es_int8.litertlm`, commit `00c866f...` o el fijado) + importación de carpeta.
- [ ] `MediaPipePocketEngine`: hilo dedicado, crear `TextToSpeech`, `synthesizeStream`, `cancel()`, `SynthesisOptions(voiceId, locale="es-ES")`, PCM float 24 kHz → pipeline de `TtsManager`; voces laterales en `voices/<id>.bin`; `listVoices()` no basta → lista de voces propia.
- [ ] Integrar en `TtsManager`/`TtsVoiceRef`/`TtsSettingsStore`/`TtsModelDownloadDialog`/UI de modelos (crédito Kyutai visible).
- [ ] Probar en Motorola/Xiaomi: `lola` + `voices/clon.bin` lateral, latencia/RTF y memoria.

### Fase 3 — Nexo Android: Supertonic con estilos propios
- [ ] Extender `SherpaSupertonicEngine`/`SupertonicModelFiles` para aceptar `voiceStyle` propio por voz (`sid=0`) sin copiar los ~400 MB de ONNX.
- [ ] Almacén de voces Supertonic clonadas en `files/tts/voices/supertonic/<id>.bin` + referencia en `TtsVoiceRef`/biblioteca.
- [ ] Probar `style JSON → voice.bin` en el móvil.

### Fase 4 — Nexo Android: pantalla «Crear voz» + biblioteca + «Probar»
- [ ] Selector de motor destino y origen (grabar / importar WAV / voces integradas); mantener Pocket Sherpa como hoy.
- [ ] Cliente HTTP del backend (subida multipart, polling, timeout/cold start, reintento), consentimiento/privacidad y estados de progreso.
- [ ] Guardar resultado en el destino correcto (`voices/*.bin` Pocket; estilo Supertonic) y registrar en la biblioteca de voces (nombre, etiqueta motor, duración, borrar, Probar).
- [ ] Asignación a personaje y voz predeterminada; funcionamiento offline.
- [ ] Catálogo de voces españolas preconvertidas (Pocket) como importación instantánea sin servidor.

### Fase 5 — Pruebas y cierre
- [ ] Pruebas de UI en dispositivo Motorola (Android 11) y Xiaomi: crear voz desde WAV, importar integrada, probar, asignar a personaje, llamada.
- [ ] Pruebas de fallo: sin red, servidor dormido, WAV inválido/demasiado largo, sin consentimiento, job caducado.
- [ ] Actualizar `CAMBIOS.md` y `PLAN_PRUEBAS.md` con resultados reales al cerrar cada fase.

---

## 5. Notas para retomar sin perder el hilo

- **No tocar** `analisis/PRUEBAS.md` ni submódulos.
- El flujo de **Pocket Sherpa** actual no se modifica; el nuevo selector solo añade Pocket MediaPipe y Supertonic.
- El **`.litertlm` de Pocket MediaPipe es read-only**; las voces son archivos laterales `voices/<id>.bin` (`PKTV`).
- El **encoder de Supertonic** corre en el servidor en CPU (Rust); si tarda demasiado, ajustar `SUPERTONIC_CLONE_ARGS` (p. ej. `--iters 60 --voice-quality 5`) o pasar a GPU/ZeroGPU más adelante.
- Mantener todo en **español** (código nuevo, comentarios, docs y commits).
- Registrar cada cambio de código/docs arriba en [`CAMBIOS.md`](CAMBIOS.md) con fechas y rutas exactas.
