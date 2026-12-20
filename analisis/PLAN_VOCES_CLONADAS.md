# 🎙️ Plan vivo — Creación y clonado de voces 100 % local (PocketTTS MediaPipe + Supertonic 3)

> **Documento vivo de continuidad.** Aquí queda definido el flujo completo, las decisiones tomadas, el estado de implementación y lo que falta. Actualizar la sección de estado conforme avance el trabajo. Hermanos: [`CAMBIOS.md`](CAMBIOS.md) · [`PLAN_PRUEBAS.md`](PLAN_PRUEBAS.md) · [`BUGS.md`](BUGS.md).

Última actualización: **2026-12-20**

> **Decisión 2026-12-20:** de momento **no se integra ningún servidor ni servicio externo** (ni HF Spaces, ni Oracle, ni Colab, ni Cloudflare, ni backend propio). Se retiró `servidor_voces/` del repo. Todo lo que se implemente ahora debe funcionar en el dispositivo, importando archivos o usando las voces ya integradas en los modelos. El backend de clonado remoto queda aparcado para más adelante.

---

## 1. Objetivo

Permitir que un usuario cree/importe voces **desde Nexo**, sin PC ni servicios externos, y las use en personajes y llamadas:

- **PocketTTS vía Sherpa** (el que ya existe hoy): **se mantiene exactamente igual**. Voice Studio guarda la muestra WAV en local y Sherpa clona en el móvil con `referenceAudio` + `encoder.onnx`.
- **PocketTTS vía MediaPipe + LiteRT** (`pocket_tts_es_int8.litertlm`): motor estable para llamada/lectura, con **voces laterales** `voices/<id>.bin` (`PKTV`) cargadas automáticamente por MediaPipe sin tocar el `.litertlm`.
- **Supertonic 3** (sherpa-onnx, modelo ya existente en Nexo): voces de estilo (`style_ttl` + `style_dp`) que se pueden importar como JSON/`voice.bin` de una sola voz, sin duplicar los ~400 MB de ONNX.

En esta etapa **no hay creación remota desde un WAV nuevo** para MediaPipe ni para Supertonic: para esas dos se **importan voces ya preparadas** (archivos `.bin`/`.json` o catálogo de voces públicas preconvertidas) y se integran en la biblioteca. Pocket Sherpa sigue siendo la vía para clonar directamente un WAV grabado en el móvil.

---

## 2. Decisiones tomadas

### 2.1. Por motor

| Motor | Cómo se obtiene la voz | Dónde se procesa | Archivo/resultado en Nexo | Notas |
|---|---|---|---|---|
| **Pocket Sherpa** (actual) | Grabar/importar WAV → se guarda la muestra | 100 % en Android (sin cambios) | WAV de referencia en la biblioteca actual | No se toca el flujo actual. Sigue siendo el clonado instantáneo local. |
| **Pocket MediaPipe** (nuevo) | Importar una voz preparada: archivo `PKTV .bin` o voz del catálogo de voces públicas integradas | En el móvil solo se copia el archivo | `.../pocket_tts_es_int8.litertlm/voices/<id>.bin` | El `.litertlm` base **no se modifica nunca**. `listVoices()` no muestra las voces laterales; Nexo lleva su propia biblioteca. |
| **Supertonic 3** | Importar un estilo preparado: JSON (`style_ttl`/`style_dp`) o `voice.bin` de una sola voz; o usar los presets del modelo | En el móvil se convierte JSON → `voice.bin` si hace falta | Archivo de estilo propio de la voz (`<id>.bin`), cargado con `sid=0` | El modelo ONNX de Supertonic no se duplica; se extiende `SherpaSupertonicEngine` para `voiceStyle` propio. |

### 2.2. Descubrimientos técnicos confirmados (2026-12-20)

- El `.litertlm` de PocketTTS incluye las voces como secciones `GenericBinaryData` con `name=<voz>` y contenido `PKTV`.
- **`PKTV`** = `"PKTV"` (4 B) + `T` uint32 LE + `T` frames de KV-cache en **bfloat16** (redondeo al par): 6 capas × 2 (K,V) × 16 cabezas × 64 dim × 2 B = `T × 24.576` bytes. Verificado byte a byte con `lola.safetensors` y `alba.safetensors`: 0 diferencias.
- **MediaPipe PocketTTS carga voces laterales automáticamente** si existe `<directorio del .litertlm>/voices/<voiceId>.bin` con el `PKTV`. Probado con MediaPipe Python 1.5.0: `synthesize(..., voice_id="clon_side", locale="es-ES")` funcionó sin tocar el `.litertlm`. Un `.safetensors` directo en `voices/` **no** se acepta: tiene que ser el `PKTV` convertido.
- El nombre de la voz lateral puede ser arbitrario (`clon_side`, `clon_prueba`, etc.). `listVoices()` solo devuelve las voces conocidas (`lola`); el motor nativo sí sintetiza con el `voiceId` pasado en `SynthesisOptions`.
- Error nativo si falta: `PocketTTS voice embedding '<id>' not found or invalid in model_dir: <ruta>`.
- La API de MediaPipe TTS **no permite inyectar un encoder**: no hay `addVoice`/`registerVoice` ni campo de audio prompt en `Text2SpeechMetadata`; el bundle no trae `mimi.encoder`. Por eso no se puede clonar un WAV nuevo con MediaPipe desde el móvil.
- Bundle oficial español: `litert-community/pocket-tts → pocket_tts_es_int8.litertlm` (126.033.928 B; voces `lola` es-ES y `alba`; licencia **CC-BY-4.0** de Kyutai; CPU only; `com.google.mediapipe:tasks-audio:1.2.0`, `.so` arm64 ~19,9 MB).
- **Supertonic 3**:
  - El Voice Builder oficial de Supertone cerró (31-ago-2026). Los estilos comunitarios son un JSON con `style_ttl` (dims `[1,50,256]`) y `style_dp` (`[1,8,16]`), `type: float32`, compatible con los presets.
  - Formato real de `voice.bin` de sherpa (verificado con `voice.bin` oficial de 517.168 B): 6 × `int64` = dims (`10,50,256,10,8,16`) + `float32 style_ttl` + `float32 style_dp`. Una voz única = dims (`1,50,256,1,8,16`) + 51.200 B de TTL + 512 B de DP = **51.760 B**.
  - Los JSON de v2 y v3 **no son compatibles** entre sí. Nexo usa Supertonic 3 (31 idiomas).
- **Licencias**: modelo/voces PocketTTS **CC-BY-4.0** (crédito visible a Kyutai); Supertonic 3 **OpenRAIL-M** (uso lícito, sin suplantación). Las voces importadas deben tener **consentimiento** de la persona grabada. Nunca extraer recursos de apps de pago.

### 2.3. Flujo de UI en Nexo («Crear voz»)

Todo dentro de Voice Studio, con la estética actual de Nexo y **sin conexiones de red**:

1. **Pocket Sherpa**: igual que hoy — grabar/importar WAV, guardar la muestra local y clonar con el motor Sherpa existente.
2. **Pocket MediaPipe**:
   - Enseñar las voces ya disponibles (`lola` integrada + voces laterales `voices/*.bin` que haya en el modelo).
   - **Importar voz**: elegir un archivo `.bin` (`PKTV`) del dispositivo o una voz de un catálogo empaquetado/integrado, ponerle nombre y copiarlo a `.../<modelo>/voices/<voiceId>.bin`.
   - La voz entra en la biblioteca de Nexo y se puede **Probar** y asignar.
3. **Supertonic 3**:
   - Enseñar los presets integrados (`sid` 0..9) y las voces personalizadas importadas.
   - **Importar voz**: elegir un JSON de estilo o un `voice.bin` de una voz; convertirlo a `voice.bin` de una sola voz en el móvil si es JSON; guardarlo como estilo propio de la voz (sin copiar los ONNX).
   - La voz entra en la biblioteca y se puede **Probar** y asignar.
4. **Biblioteca y «Probar»**: nombre editable, etiqueta de motor, duración, botón «Probar» (frase de prueba), borrar con confirmación, asignar a personaje o voz predeterminada.

No hay subida de audio, ni API, ni tokens, ni esperas de servidor.

---

## 3. Estado de implementación

### Fase 1 — Documentación y retirada de servicios
- [x] Plan local definido (este documento).
- [x] `servidor_voces/` retirado del repo y toda referencia a backend/API/servicios eliminada de los planes y pruebas.

### Fase 2 — Nexo Android: motor Pocket MediaPipe
- [ ] Añadir `com.google.mediapipe:tasks-audio:1.2.0` a `Android/src/app/build.gradle.kts`.
- [ ] Nuevo `TtsModelType.MEDIAPIPE_POCKET` y soporte en `TtsModels`/descarga (`litert-community/pocket-tts`, `pocket_tts_es_int8.litertlm`, commit fijado) + importación de carpeta; `looksLike`/`missing` propios.
- [ ] `MediaPipePocketEngine`: hilo dedicado, crear `TextToSpeech`, `synthesizeStream`, `cancel()`, `SynthesisOptions(voiceId, locale="es-ES")`, PCM float 24 kHz → pipeline de `TtsManager`; voces laterales en `voices/<id>.bin`; lista de voces propia (no depender de `listVoices()`).
- [ ] Integrar en `TtsManager`/`TtsVoiceRef`/`TtsSettingsStore`/`TtsModelDownloadDialog`/UI de modelos; crédito CC-BY-4.0 a Kyutai visible.
- [ ] Probar en Motorola (Android 11) y Xiaomi: `lola` + una voz lateral en `voices/`, latencia/RTF y memoria.

### Fase 3 — Nexo Android: Supertonic con estilos propios
- [x] Extender `SherpaSupertonicEngine`/`SupertonicModelFiles` para aceptar `voiceStyle` propio por voz (`sid=0`) sin copiar los ~400 MB de ONNX (`SupertonicModelFiles.copy(voiceStyle=…)` + clave de caché con la ruta).
- [x] Lógica pura de importación JSON → `voice.bin` (51.760 B) y validación de `voice.bin` de una voz (`SupertonicVoiceStyle`) con tests.
- [x] Referencias `supertonic_file:<ruta>` en `TtsVoiceRef`/`TtsManager`.
- [ ] Guardar los estilos importados en `files/tts/voices/supertonic/<id>.bin` y mostrarlos en la biblioteca/selector.
- [ ] Pantalla de importación en Voice Studio (elegir JSON/voice.bin) y probar una voz importada en la mini app y en un personaje, alternando con un preset.

### Fase 4 — Nexo Android: pantalla «Crear voz» + biblioteca + «Probar»
- [ ] Selector de motor destino y origen local (Pocket Sherpa = flujo actual; MediaPipe = importar `.bin`/catálogo; Supertonic = importar JSON/voice.bin).
- [ ] Guardar en el destino correcto (`voices/*.bin` Pocket; estilo Supertonic) y registrar en la biblioteca de voces (nombre, etiqueta motor, duración, borrar, Probar).
- [ ] Asignación a personaje y voz predeterminada; funcionamiento 100 % offline.
- [ ] Catálogo de voces públicas españolas preconvertidas (Pocket `PKTV`) como archivos empaquetados/importables sin red (decidir si van como assets pequeños o se dejan para importar desde almacenamiento).

### Fase 5 — Pruebas y cierre
- [ ] Pruebas en dispositivo Motorola (Android 11) y Xiaomi: importar/crear voz, probar, asignar a personaje, llamada.
- [ ] Pruebas de fallo: archivo inválido, voz duplicada/nombre repetido, `.bin` corrupto, JSON de v2 rechazado, borrar voz en uso, sin espacio.
- [ ] Actualizar `CAMBIOS.md` y `PLAN_PRUEBAS.md` con resultados reales al cerrar cada fase.

---

## 4. Notas para retomar sin perder el hilo

- **No tocar** `analisis/PRUEBAS.md` ni submódulos.
- **Sin servicios externos** en esta etapa: nada de backend, API, tokens, Oracle, HF Spaces, Colab ni Cloudflare en el código de la app.
- El flujo de **Pocket Sherpa** actual no se modifica; el selector solo añade Pocket MediaPipe y Supertonic.
- El **`.litertlm` de Pocket MediaPipe es read-only**; las voces son archivos laterales `voices/<id>.bin` (`PKTV`).
- Los convertidores de formato (`safetensors → PKTV` y `JSON → voice.bin`) ya no están en el repo: si se necesitan para preparar voces fuera de la app, se pueden recrear; dentro de la app solo hace falta la conversión JSON → `voice.bin` y la importación de `.bin`.
- Mantener todo en **español** (código nuevo, comentarios, docs y commits).
- Registrar cada cambio de código/docs arriba en [`CAMBIOS.md`](CAMBIOS.md) con fechas y rutas exactas.
