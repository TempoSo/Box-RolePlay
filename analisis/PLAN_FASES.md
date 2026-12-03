# Plan pendiente — fases 3 a 5 (audio, personajes y traducción)

> Documento de trabajo para no perder el hilo de lo acordado el 2026-12-02.
> Las **fases 1 y 2 ya están implementadas** en la rama `modelos-unificados` (ver la entrada de esa
> fecha en [`CAMBIOS.md`](CAMBIOS.md)). Aquí solo se planifican las tres que quedaron fuera.

## Criterios generales (valen para las tres fases)

- **Todo en CPU por defecto.** La GPU solo se activa a mano en «Editar» o en Rendimiento.
- **Nada de red obligatoria.** El roleplay es local; si una función usa un modelo, se elige entre los
  instalados y se avisa cuando falta.
- **Un cambio = una entrada arriba en [`CAMBIOS.md`](CAMBIOS.md)**, con rutas exactas y motivo.
- **No tocar** `analisis/PRUEBAS.md` ni los submódulos (`llama.cpp`, `stable-diffusion.cpp`,
  `whisper.cpp`) sin preguntar.
- Las piezas con lógica (emparejar hablantes, trocear tarjetas, reparar texto) van en objetos puros
  con pruebas unitarias, como `ProjectorLinks` o `ResidueScanner`. La UI solo pinta.
- Antes de dar una fase por cerrada: `:app:testDebugUnitTest` en verde y APK release arm64 para
  probar en el Xiaomi (sin ADB).

---

## Fase 3 — Audio unificado: hablarle al personaje y que responda con su voz

### Qué hay hoy (verificado en código)

| Pieza | Estado real |
|---|---|
| Dictado del sistema | `ui/common/textandvoiceinput/HoldToDictateViewModel.kt` usa `SpeechRecognizer` de Android. Lo usan «mantener para hablar» y el botón de manos libres. |
| Manos libres | `ui/common/chat/HandsFreeButton.kt` enlaza dictado → mensaje → TTS → volver a escuchar (`HandsFreePolicy`). El comentario del archivo ya dice que el siguiente paso es un reconocedor local. |
| Whisper | Existe como tarea suelta: `ui/whisper/` (`WhisperViewModel.stopRecordingAndTranscribe`, `WhisperTaskModule`) y motor en `WhisperEngine` (AAR de sherpa-onnx). **No está conectado al chat.** |
| Grabación | `ui/common/chat/AudioRecorderPanel.kt` graba con `AudioRecord` y entrega un `AudioClip`; `MessageInputText` lo usa para adjuntar audio al modelo (solo modelos con capacidad «Audio»). |
| TTS por personaje | `tts/TtsManager.kt` ya resuelve `voiceOverride → characterVoicePath(currentCharacterId) → defaultVoicePath`. `currentCharacterId` lo fija `LlmChatViewModel.setRoleplayChat(...)`. |
| Voz de escena | En escenas hay varios personajes, pero `currentCharacterId` es **uno solo**: todos hablan con la misma voz. |

### Problemas concretos

1. El reconocimiento depende de Google (red y disponibilidad); en un móvil sin servicios o sin
   conexión, el botón de voz no sirve. Hay que poder usar Whisper local.
2. Hay dos caminos de audio que no se hablan entre sí: el dictado (texto) y el adjunto de audio
   (modelo multimodal). El usuario no sabe cuál se usará.
3. En escenas, el TTS lee todo con la voz del personaje principal.
4. Elegir voz por personaje está escondido en «Ajustes de voz»; no se ofrece al crear/editar.

### Pasos propuestos

1. **Reconocedor local opcional** (sin quitar el del sistema):
   - Nuevo `SpeechInput` (interfaz) con dos implementaciones: `SystemDictation` (lo actual) y
     `WhisperDictation` (carga el modelo Whisper instalado con `WhisperEngine`, graba con el mismo
     `AudioRecord` de `AudioRecorderPanel` y transcribe).
   - Ajuste en «Ajustes de voz» o «Roleplay»: **«Reconocimiento de voz: Sistema / Local (Whisper)»**,
     con aviso y acceso a descargar el modelo si falta. Por defecto, el del sistema.
   - `HandsFreeButton` y el botón de mantener para hablar pasan a usar la interfaz; `HandsFreePolicy`
     no cambia.
2. **Un solo camino de audio en el chat**: si el modelo activo admite audio, el clip se adjunta; si
   no, se transcribe con el reconocedor elegido y el texto va al campo. Nunca las dos cosas a la vez,
   y el botón dice qué hará («Dictar» vs «Adjuntar audio»).
3. **Voz por personaje en escenas**:
   - Objeto puro `SpeakerVoices`: a partir del mensaje con formato `Nombre: texto` (el mismo que ya
     usa `ScenePromptBuilder`), reparte cada fragmento a la voz del personaje; lo que no tenga nombre
     cae en la voz por defecto.
   - `TtsManager.speak` acepta una lista de tramos `(texto, voiceRef)` y los lee en orden sin cortar
     entre ellos; `speak` actual se queda como atajo de un tramo.
   - `LlmChatViewModel` guarda el mapa `nombre → characterId` de la escena para resolver las voces.
4. **Elegir voz al editar el personaje**: botón «Voz» en el editor de personaje
   (`ui/roleplay/RoleplayScreens.kt`) que abre el selector que ya existe en `TtsSettingsDialog` y
   guarda con `setCharacterVoicePath`. Mostrar un resumen («Kokoro · Dora») en la ficha.
5. **Prueba de extremo a extremo** en el Xiaomi: pulsar manos libres → hablar → ver transcripción →
   respuesta → oírla con la voz del personaje → vuelve a escuchar sin tocar nada.

### Criterios de aceptación

- Con «Local (Whisper)» y sin datos móviles, el dictado transcribe en el teléfono.
- Un modelo sin capacidad de audio no recibe clips: se dicta.
- En una escena de dos personajes con voces distintas, cada uno se oye con la suya.
- Sin modelo Whisper instalado, el ajuste lo explica y no rompe el dictado del sistema.

### Riesgos y notas

- Whisper en CPU es lento con audios largos: limitar el clip (p. ej. 30 s) y mostrar progreso.
- El reconocedor del sistema puede seguir siendo mejor en español; no se elimina.
- Cambiar de voz a mitad de una respuesta ya generada no debe cortar la reproducción actual.

---

## Fase 4 — Reparar y traducir personajes importados

### Qué hay hoy (verificado en código)

- `data/characters/CharacterCardParser.kt` lee v1/v2/v3 y PNG, y es tolerante con campos ausentes,
  pero **no limpia ni mide** el contenido: pega el texto tal cual.
- `ui/roleplay/RoleplayScreens.kt` (editor de personaje) permite editar todos los campos a mano:
  descripción, personalidad, escenario, saludo inicial, saludos alternativos, diálogo de ejemplo y
  el resto.
- `CharacterPromptBuilder` mete el escenario, el ejemplo y el saludo en el prompt; `LorebookMatcher`
  elige las entradas de lore.

### Caso real medido: `Yes, My Liege.json`

- `first_mes`: **2.041** caracteres.
- 19 saludos en total (`first_mes` + 18 alternativos): **27.275** caracteres.
- `mes_example`: **9.543** caracteres.
- **29** entradas de lorebook.
- Con un contexto de 2.048-4.096 tokens, ese personaje se come el contexto antes de empezar: la IA
  olvida la escena y responde genérico. El usuario lo achacaba al modelo.

### Problemas concretos

1. No hay diagnóstico: la app no dice «este personaje ocupa X de tu contexto» ni qué campo se lleva
   la mayor parte.
2. No hay reparación: para arreglarlo hay que editar a mano 27 KB de saludos.
3. La tarjeta viene en inglés y no hay forma de traducirla sin copiar y pegar en otra app.

### Pasos propuestos

1. **Diagnóstico determinista** (sin IA, primero) — **hecho el 2026-12-02**:
   - Objeto puro `CharacterBudget`: cuenta caracteres/tokens aproximados por campo, estima el prompt
     fijo y compara con el contexto del modelo activo. Devuelve avisos ordenados por gravedad
     («los saludos alternativos ocupan el 60 % del contexto»).
   - Tarjeta/aviso en la ficha del personaje: «Este personaje usa ~X % de tu contexto» con desglose
     por campo y botón «Revisar».
   - Implementado en `data/characters/CharacterBudget.kt` y `ui/roleplay/CharacterDetailSheet.kt`;
     el contexto llega desde `GalleryNavGraph.kt` → `RoleplayScreens.kt` (motor guardado → Rendimiento
     para GGUF → `Max tokens` del modelo). Ver `CAMBIOS.md` (2026-12-02).
2. **Reparación guiada** (determinista, con vista previa y confirmación):
   - Quitar HTML y `<br>` sobrantes, normalizar espacios y saltos, quitar `\r`.
   - Separar `mes_example` por `<START>` en bloques y avisar de bloques gigantes.
   - Marcar saludos duplicados o casi duplicados (mismo inicio normalizado) y ofrecer conservar uno.
   - Ofrecer mover el lore del JSON a la tabla de lore si aún no está importado (hoy
     `character_book` se conserva pero el chat no lo usa: ver `CharacterCard.characterBookJson`).
   - Nada se aplica sin «Ver antes/después»; siempre se puede cancelar.
3. **Traducción por campos** (opcional, con el modelo de chat local):
   - Elegir campos (descripción, personalidad, escenario, saludo, ejemplos, lore), idioma destino
     (por defecto el del dispositivo) y modelo.
   - Traducir **por bloques** con el mismo prompt de sistema del roleplay, mostrando progreso y
     permitiendo cancelar. Guardar el original en un campo oculto/backup para poder volver.
   - No traducir `mes_example` entero de golpe: bloque a bloque, y conservar `<START>` y los nombres.
   - Advertir de que un modelo pequeño puede empeorar el texto; permitir editar el resultado antes de
     guardar.
4. **Medir después de reparar**: el mismo `CharacterBudget` debe bajar y la ficha reflejarlo.

### Criterios de aceptación

- Importar `Yes, My Liege.json` y ver el diagnóstico con el desglose real (2.041 / 27.275 / 9.543,
  29 entradas) sin que la app se quede pensando.
- Reparar sin IA reduce el tamaño y no altera el texto visible más allá de espacios/HTML.
- Traducir el saludo y la descripción funciona con un GGUF local y se puede deshacer.
- Cancelar a mitad no deja la tarjeta a medias ni pierde el original.

### Riesgos y notas

- Traducir 27 KB con un modelo local puede tardar mucho: hacerlo por campos y en segundo plano, con
  notificación/progreso y sin bloquear el chat.
- La traducción automática de nombres propios y muletillas debe ser conservadora (lista de términos
  que no se traducen).
- El backup debe entrar en `BackupFormat` para no perder el original al exportar.

---

## Fase 5 — Traducir tarjetas de la tienda

### Qué hay hoy (verificado en código)

- `ui/apps/CharacterStoreScreen.kt` + `StoreCardPreviewSheet.kt`: la vista previa ya lista saludo y
  saludos alternativos antes de importar.
- `CharacterStoreViewModel.importBytes(...)` importa la tarjeta tal cual llega del catálogo.

### Propuesta

1. Reutilizar el pipeline de la fase 4: en la vista previa de la tienda, botón **«Traducir»** sobre
   los textos mostrados (no sobre el JSON original).
2. Traducir **solo la vista previa** y, si el usuario importa, preguntar si quiere la tarjeta
   original o la traducida. Nada de reescribir el catálogo ni cachear traducciones dentro del
   archivo de la tienda.
3. Caché local por `(id de tarjeta, idioma, modelo)` para no repetir la traducción al volver a abrir
   la vista previa; se puede borrar desde Ajustes.
4. Si no hay modelo de chat cargado, ofrecer el diagnóstico de la fase 4 y dejar la tarjeta original.

### Criterios de aceptación

- Abrir una tarjeta en inglés, traducir la vista previa y poder importar la versión traducida.
- Volver a abrirla no vuelve a traducir (usa caché).
- Sin modelo, el botón explica qué falta y no rompe la importación.

---

## Pendientes sueltos (no son fase)

- **Auto-activar el proyector al descargarlo**: bajar un `mmproj` desde el catálogo no fija
  `EnginePerfStore.mmproj`, así que la visión sigue pidiendo elegirlo a mano en Rendimiento. Es un
  bug de UX pequeño; decidir si se activa solo cuando el modelo del grupo ya está instalado.
- Revisar si `EngineApply` debe avisar (en vez de ignorar en silencio) cuando un `mmproj` guardado ya
  no existe, ahora que el borrado es más fácil.

## Orden recomendado

1. **Fase 4, diagnóstico** (barato, sin IA, resuelve el caso real de `Yes, My Liege`).
2. **Fase 3, reconocedor local + voz por personaje** (es lo que más se nota en el uso diario).
3. **Fase 4, reparación y traducción**.
4. **Fase 5** (depende de la traducción de la fase 4).

Cada fase se cierra con su entrada en `CAMBIOS.md`, pruebas unitarias y APK para el Xiaomi.
