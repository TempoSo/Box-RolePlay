# 🐞 Inventario de bugs — Box RolePlay

> **Triaje 2026-11-29:** 43 cerrados (017, 029 y 045 cerrados el 25/11) · 3 abiertos (046, parcheado el 28/11; 047 y 048, parcheados el 29/11; los tres pendientes de re-prueba) · 2 herramientas abiertas (043, 044; se mantienen mientras se pule). Los cerrados se sustituyeron por una línea de referencia y su texto íntegro se conserva en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md); este documento sigue siendo el inventario de los activos; empieza por el § Orden sugerido.
>
> **Documento vivo.** Un bug = una entrada. Al cerrar uno: **no se marca ✅ dentro del texto**; se mueve el bloque entero a [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md), se deja aquí solo una línea de referencia y se añade una entrada en [`CAMBIOS.md`](CAMBIOS.md) con fecha, archivos tocados y motivo.
> Origen: pruebas del Bloque 2 (2026-11-16, POCO duchamp, HyperOS 3.0.9.0, Android 15 — fingerprint del crash) y de los Bloques 4 y 5 (2026-11-17, Xiaomi 2311DRK48G / POCO duchamp).

---

## 🧭 Orden sugerido (más fácil → más difícil)

> **Regla:** trabaja **un escalón a la vez**. Si un ID ya está en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md), sáltalo y avisa. Los pendientes del Escalón 0 ya llevan parche; solo falta tu re-prueba.

| Escalón | IDs | Coste | Qué es |
|---|---|---|---|
| **0 · Verificación gratis** | ✅ completo | 0 parche nuevo | 011, 015, 016, 021, 025, 026, 030 y 037 cerrados (015/021/025/026/030 el 19/11; 011/016 el 20/11; 037 el 21/11) |
| **1 · Rápidos** | ✅ completo | S | 008, 009, 010, 014, 019, 040 y 041 verificados y cerrados entre el 20 y el 21/11 |
| **2 · Medianos con tests** | ✅ completo | 0 | 041 (biblioteca de voces) y 042 (copia inteligente) verificados y cerrados el 21/11 |
| **3 · Duros / nativos** | ✅ completo | L | 017, 029 y 045 cerrados el 25/11 (Visión: el proyector BF16 era el cuello; `###`; caché de prefijo en texto) |

> **Agrupaciones:** 032–035 (escenas), 007/039 (compartir), 041 y 042 quedaron verificados el 21/11. En 041 la parte «L» aparece solo si se decide incluir grabación de audio. BUG-042 nace de la re-prueba de 038: la copia ya funciona y distingue «idéntico» (no toca) de «parecido» (conserva tu versión y añade la de la copia); re-prueba OK el 21/11.
>
> **Mejora futura (anotada, NO implementada):** al duplicar un personaje, vincular sus recuerdos a la copia cuando exista; si el personaje no cambió, añadirlos al original. **Nunca sobrescribir**: se perderían los recuerdos nuevos. Punto de entrada: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/BackupRepository.kt`.

> **Decisión de formato (21/11):** `[...]` se reserva para **narración y acciones**. El encabezado `Narrador:` se mantiene porque el filtro de escenas identifica hablantes por `Nombre:`; el narrador escribe `Narrador: [texto]` y un personaje puede usar `[acción]` dentro de su bloque. No se aceptan bloques `[...]` sueltos sin encabezado (se perdería el filtrado). Pendiente de implementar en el prompt de escena.

---

## P0 — Críticos (bloquean el roleplay)

> **BUG-001** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-001).

> **BUG-002** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-002).

> **BUG-030** — cerrado y verificado el 2026-11-19. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-030).

## P1 — Correctitud del roleplay

> **BUG-013** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-013).

> **BUG-014** — cerrado y verificado el 2026-11-20. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-014).

> **BUG-003** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-003).

> **BUG-004** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-004).

> **BUG-005** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-005).

> **BUG-006** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-006).

> **BUG-015** — cerrado y verificado el 2026-11-19 (2.1b: calidad en GGUF y LiteRT). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-015). El recorte de respuestas largas en GGUF es otro bug: **BUG-029**.

> **BUG-016** — cerrado y verificado el 2026-11-20 (4.2c: GGUF→GGUF y LiteRT→GGUF sin «El modelo sigue cargando»). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-016).

> **BUG-021** — cerrado y verificado el 2026-11-19 (5.4b: rotar con y sin generación). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-021).

> **BUG-027** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-027).

> **BUG-029** — cerrado y verificado el 2026-11-25. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-029).

> **BUG-031** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-031).

> **BUG-046** — **abierto; parche aplicado el 2026-11-28, pendiente de re-prueba en el Xiaomi 2311DRK48G.** **Síntoma:** los GGUF descargados desde el navegador de Hugging Face dentro de Nexo no aparecen en la app Visión; los importados desde el teléfono sí. **Causa:** `GalleryNavGraph.kt` registraba todo modelo de HF con `setSupportImage(false)`, por lo que nunca entraba en `LLM_ASK_IMAGE`; además el mmproj bajado desde HF se guardaba en `filesDir/mmproj` pero no se seleccionaba en `engine_perf`, y `VisionScreen.kt` solo lee esa preferencia. **Fix aplicado:** `supportImage` se elige por archivo (Gemma 3/4 marcados por defecto) y se propaga al registrar el modelo; el mmproj se selecciona automáticamente al terminar; Visión limpia la preferencia si el proyector ya no existe. Las descargas nuevas pasan por la lista unificada de WorkManager. **Re-prueba pendiente:** descargar «Gemma 4 E2B Q4_K_M · Unsloth» y su proyector desde Descargas, abrir Visión, confirmar que el modelo aparece y que el mmproj queda seleccionado; repetir con descarga directa del navegador HF.

## P2 — UX

> **BUG-007** — cerrado y verificado el 2026-11-21 (se comparte `Nombre.json` con `FileProvider`; el texto sigue disponible). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-007).

> **BUG-008** — cerrado y verificado el 2026-11-20. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-008).

> **BUG-009** — cerrado y verificado el 2026-11-20. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-009).

> **BUG-010** — cerrado y verificado el 2026-11-20. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-010).

> **BUG-011** — cerrado y verificado el 2026-11-20 (ficha y tarjeta con la persona activa). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-011).

> **BUG-018** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-018).

> **BUG-020** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-020).

> **BUG-028** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-028).

> **BUG-022** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-022).

> **BUG-023** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-023).

> **BUG-025** — cerrado y verificado el 2026-11-19 (log 22:02:37: `Cleaning up model` + `Clean up done`, sin `ClassCastException`). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-025).

> **BUG-026** — cerrado y verificado el 2026-11-19 (generación de voz con Pocket sin `NoSuchMethodError`). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-026).

> **BUG-048** — **abierto; parcheado el 2026-11-29, pendiente de re-prueba en dispositivo.** **Síntoma:** en «Texto a voz» el botón «Parar» seguía activo después de que terminara de hablar y el usuario tenía que pulsarlo a mano; a veces se cortaba el final. **Causa:** `TtsManager.launchJob()` llamaba a `AudioTrack.stop()` justo antes de esperar a que `playbackHeadPosition` alcanzara `totalFrames`. `stop()` congela la cola y el contador deja de avanzar, así que el bucle nunca cumplía la condición y se salía solo por el plazo de `duración + 3 s`; mientras tanto `_speaking` seguía en `true` y el audio pendiente se descartaba al liberar la pista. **Fix aplicado:** se espera a que la pista consuma todas las muestras **antes** de pararla; la liberación en `finally` se encarga de detenerla, y el botón se apaga en cuanto termina. **Re-prueba pendiente:** leer un texto y comprobar que «Parar» se desactiva solo al acabar la frase y que no se corta la última sílaba; el texto exportado debe durar lo mismo que se escuchó. **Archivos:** `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`.

> **BUG-047** — **abierto; parcheado el 2026-11-29, pendiente de re-prueba en dispositivo (diagnóstico con WAV reales).** **Síntoma:** Pocket TTS 24l genera el texto correcto pero la voz exportada suena más ruidosa, más oscura y casi saturada frente al demo web (`tts_1795990899175.wav`: 20,48 s, pico −0,04 dBFS, RMS −11,9 dBFS, suelo p10 −60,25 dB, rolloff 750 Hz; `pocket-tts-web.wav`: 20,68 s, pico −7,11 dBFS, RMS −24,25 dBFS, suelo −78,75 dB, rolloff 1055 Hz). **Causa:** `saveVoice()` guarda siempre `result.reference.wav`, la variante «Referencia» de Voice Studio, que **no pasa por RNNoise**; esa variante (`lola_spanish_f_kyutai_24k.wav`) tiene el suelo de ruido en −41,8 dBFS por la doble normalización (`VoiceCleaner.normalize` deja la voz a −20 dBFS RMS y `VoiceLab.normalizePeak` vuelve a subir el pico a 0,92). La variante RNNoise (`lola_spanish_f_kyutai_24k_rnnoise.wav`) conserva el suelo en −78,3 dBFS y su timbre es mucho más parecido al del demo web (distancia cepstral 198 frente a 420 de la variante plana). Pocket TTS clona nivel y suelo de ruido de la referencia, así que el defecto está en la referencia que se guarda, no en el BOS ni en los int8: el log muestra el modelo 24l cargado (3523 ms, 1435 MB nativos) y 491.520 muestras a 24 kHz sin errores, y la envolvente web/app se correlaciona 0,53 a 0,5 s con desplazamiento 0 (mismo texto y ritmo). **Arreglo aplicado:** la variante «Referencia» se construye ahora con RNNoise (si está activo) y pausas NATURAL, de modo que `saveVoice()` sigue guardando siempre `result.reference.wav` pero con el suelo limpio; se desactiva por defecto el refuerzo `normalizePeak` (el limpiador ya fija el nivel) y `targetPeak` pasa a 0,55 con migración única de preferencias para las instalaciones que tenían 0,92. **Segundo parche (2026-11-29):** `VoiceCleaner.restoreHighs()` recupera 3,5–7,5 kHz desde la toma plana solo en frames con voz, sin levantar el suelo de los silencios; además `TtsSettingsStore` pasa de 3 a 5 pasos por defecto (valor recomendado por sherpa-onnx) con migración única. **Estado:** parche aplicado el 2026-11-29 (RNNoise en la referencia guardada, sin doble normalización, `targetPeak` 0,55 y migración única de preferencias); pendiente de re-prueba en dispositivo. **Actualización (2026-11-29, segunda tanda):** el usuario exportó de nuevo «Referencia», «Limpia» y «RNNoise» con la cadena de FX desactivada. Los tres son byte-idénticos a los de la primera tanda: `reference.wav` y `basic.wav` comparten SHA-256 `0466e19c…` con `lola_spanish_f_kyutai_24k.wav`, y `rnnoise.wav` comparte `fee3d874…` con `lola_spanish_f_kyutai_24k_rnnoise.wav` (el `..._fx.wav` sí es distinto, `22275710…`). Por tanto el FX no es la causa del suelo alto: viene de `VoiceCleaner.denoise()` + la doble normalización. Además «Referencia» y «Limpia» salieron iguales porque `bestWindow()` ya había eliminado la pausa larga de la toma, así que los modos NATURAL y COMPACT no tuvieron nada que recortar. Si se cambia la cadena de FX hay que pulsar «Aplicar cadena y analizar» (`VoiceStudioScreen.kt:683`) para que el análisis se recalcule. **Verificación intermedia (2026-11-29, tercera tanda, ya con el parche):** el usuario exportó seis variantes. `Lola_reference.wav` y `Lola_rnnoise.wav` salen con pico −9,98 dBFS, RMS −21,6 dBFS y suelo en silencio digital (p10 −240 dB), con las bandas altas de RNNoise (4800–7500 Hz a −32,7 dB): la referencia guardada ya pasa por RNNoise y ya no está casi saturada (antes pico −0,72 dBFS, suelo −41,8 dB). `Lola_basic.wav` queda a pico −9,70 dBFS y suelo −50,8 dB (sin doble normalización, pero sin RNNoise). Los tres `...fx.wav` son byte-idénticos entre sí (`22275710…`) y al FX crudo de la primera tanda: son la señal previa a la limpieza, con rumble en 0–80 Hz a −31,2 dB, y no sirven como referencia. **Comparación final (2026-11-29, cuarta tanda):** el usuario generó con la voz limpia y envió `tts_1795994030473.wav` (17,76 s, pico −9,29 dBFS, RMS −21,53 dBFS, p10 −63,95 dB, rolloff 738 Hz) frente a `pocket-tts-web.wav` (20,68 s, pico −7,11 dBFS, RMS −24,25 dBFS, p10 −78,75 dB, rolloff 1043 Hz). El nivel ya está corregido (antes pico −0,04 dBFS y RMS −11,90 dBFS, sin recorte), pero siguen dos diferencias: (1) el suelo de ruido solo baja 3,7 dB pese a que la referencia pasó de −41,8 dB a silencio digital, lo que indica que el piso −64 dB lo genera el propio muestreador del motor, no la referencia; (2) RNNoise recorta las altas y la salida queda más oscura: 4800–7500 Hz a −37,2 dB frente a −27,8 dB del demo, y 7500–12000 Hz a −57,9 dB frente a −41,1 dB. La distancia cepstral al demo empeora de 403 (generación vieja) a 533 (nueva), aunque la cercanía a la referencia limpia sube a 320. La duración y la correlación de envolvente también bajaron (0,31 frente a 0,53 a 0,5 s), así que conviene confirmar que se usó el mismo texto y la misma velocidad antes de comparar ritmo. **Estado revisado:** el pico y la saturación quedaron resueltos; el bug sigue abierto por brillo/suelo. **Siguiente paso:** re-prueba en dispositivo con la referencia ya realzada y 5 pasos (o 10 a mano para comparar techo de calidad). El usuario confirmó que usó el mismo texto, velocidad y 3 pasos en la cuarta tanda, y que tuvo que pulsar «Parar» a mano; el parón automático se arregla en BUG-048. **Archivos:** `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLabSettings.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLab.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceCleaner.kt`.

## P3 — Rendimiento

> **BUG-012** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-012).

> **BUG-017** — cerrado y verificado el 2026-11-25. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-017).

> **BUG-045** — cerrado y verificado el 2026-11-25. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-045).

> **BUG-019** — cerrado y verificado el 2026-11-20. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-019).

> **BUG-024** — cerrado y verificado. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-024).

## 🧩 Tanda final — Roleplay de grupo, copias y compartir *(documentado 2026-11-19, pendiente; hacer DESPUÉS de los bugs menores)*

> Origen: re-pruebas del humano del 19/11 (2.4, 2.4b, 4.4b, 5.6b) con capturas del chat de escena (`AI Chat`, LiteRT) y de la pantalla de grupo "Political Pundits". Referencia de diseño: [chats de grupo de SillyTavern](https://docs.sillytavern.app/usage/core-concepts/groupchats).

**Modelo objetivo del chat de escena (lo que el humano quiere):**
1. **Lo que escribe el usuario es solo contexto.** Enviar un texto lo guarda como mensaje (de su persona, de un personaje o del Narrador) y **el modelo NO responde**. Es como si el modelo hubiera escrito ese mensaje y se archivara como contexto.
2. **El modelo solo habla cuando el usuario lo pide:**
   - **🎲 Aleatorio:** elige un personaje al azar y habla **solo por él**, **añadiendo** un mensaje nuevo al hilo (nunca borra ni sustituye el anterior).
   - **Enviar con el campo vacío + personaje seleccionado:** el modelo escribe **por ese personaje** (el usuario decide quién habla, sin azar). Equivale al "forzar respuesta de un miembro" de SillyTavern (icono de burbuja junto al miembro).
3. **El usuario puede interpretar a cualquiera:** su persona, un personaje existente o el Narrador. Si interpreta a KIP, el siguiente turno (Aleatorio) no debe ser KIP.
4. **La persona del usuario se importa como un personaje más** en la escena: debe poder **quitarse** (papelera) cuando el usuario va a interpretar a un personaje ya creado; si se quita, desaparece de la barra de hablantes.
5. **En roleplay solo se usan `nombre`, `descripción` y `personalidad`** de cada ficha (no escenario, saludo, ejemplos de mensajes ni system prompt de la ficha). Así se ahorra contexto y el hilo se mantiene mejor. Distinto del chat 1 a 1, que usa la ficha completa.

**Cómo lo hace SillyTavern (verificado en su documentación):** estrategias de orden de respuesta *Manual* (solo responde el miembro elegido; los mensajes del usuario **nunca** disparan respuesta), *Natural* (menciones → "talkativeness" → un miembro al azar), *List* y *Pooled* (azar entre los que no han hablado desde el último mensaje del usuario). Con entrada vacía en modo manual responde un miembro no silenciado al azar; el botón junto a cada miembro fuerza que hable ese personaje aunque esté silenciado. El historial es **compartido** y por defecto se incluye solo la ficha del que habla (*Swap*); *Join* mezcla todas las fichas y la propia documentación avisa de que puede confundir a los personajes. Campos que une *Join*: descripción, escenario, personalidad, ejemplos. → Para Box RolePlay encaja el modo **Manual + Swap**, con nombre/descripción/personalidad.

> **BUG-032** — cerrado y verificado el 2026-11-21 (cada turno de Aleatorio añade una burbuja nueva). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-032).

> **BUG-033** — cerrado y verificado el 2026-11-21 (enviar en escena guarda contexto y no genera; interruptor por escena). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-033).

> **BUG-034** — cerrado y verificado el 2026-11-21 (enviar vacío con hablante elegido). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-034).

> **BUG-035** — cerrado y verificado el 2026-11-21 (persona opcional y barra que respeta «Incluir narrador»). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-035).

> **BUG-036** — **descartado el 2026-11-21 (falso positivo):** la captura de `[The studio lights…]` era de **Layla**, no de Box, y el prompt de escena ya usaba solo nombre/descripción/personalidad. El único cambio de este supuesto bug era el test `sceneUsesOnlyNameDescriptionPersonality`, que se ha retirado. Decisión: `[...]` se usará para narración/acciones, no para recortar campos de la ficha (ver «Decisión de formato» arriba).

> **BUG-037** — cerrado y verificado el 2026-11-21 (filtro de escenas: alias `Narrador` reconocido). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-037).

> **BUG-038** — cerrado y verificado el 2026-11-21 en su alcance base (copia v2 con selector y fusión por id). La afinación de identidad pasa a **BUG-042**. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-038).

> **BUG-042** — cerrado y verificado el 2026-11-21 (la copia conserva tu edición y duplica solo si cambia el personaje). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-042).

> **BUG-039** — cerrado y verificado el 2026-11-21 (mismo fix que BUG-007: `.json` real con `FileProvider`). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-039).

> **BUG-040** — cerrado y verificado el 2026-11-20. Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-040).

> **BUG-041** — cerrado y verificado el 2026-11-21 (biblioteca de voces: «todo funciona»). Su síntoma, causa, fix y commit están en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md#bug-041).


### BUG-043 · 🟡 Logs: se pierden al reiniciarse la app (sin diagnóstico de cierres)
**Esfuerzo:** M · **Escalón:** 2

- **Síntoma (humano, 2026-11-22):** el log exportado solo cubre la sesión actual; tras un cierre no hay rastro de lo anterior.
- **Causa:** logcat sin permisos de sistema es solo del proceso propio y se reinicia con él. Los logs de la app de referencia se guardan en archivos.
- **Parche aplicado (2026-11-22, pendiente de re-prueba):** log persistente por sesión, ver CAMBIOS. Re-prueba: (1) usar la app un rato, cerrarla deslizando y reabrirla; (2) Ajustes > exportar log: debe traer «Sesión actual» y «Sesión anterior 1» con líneas de memoria (MEM) y hitos (GGUF); (3) la cabecera de la sesión nueva dice el motivo de la salida anterior; (4) comprobar que no hay ruido de MIUI y que el tamaño del reporte es razonable.
- **Re-prueba 22/11 (log 16:18): OK.** El reporte trae «Sesión actual» + «Sesión anterior 1», el motivo de la salida anterior (`FORCE STOP` de MIUI), `[MEM]` cada 20 s, hitos `[GGUF]` y el ruido de MIUI fuera. Queda tu OK para moverlo a `BUGS_CERRADOS.md`.
- **Archivos:** `data/characters/PersistentLog.kt`, `LogLineFilter.kt`, `LogExporter.kt`, `GalleryApplication.kt`, `engine/LlamaCppEngine.kt`.

### BUG-044 · 🟡 Modo diagnóstico para cazar BUG-029 y BUG-017 (temporal)
**Esfuerzo:** M · **Escalón:** herramienta · Temporal: apagar/quitar cuando 029 y 017 estén cerrados

- **Qué es:** registro por generación (prompt, respuesta cruda, tokens/s, motivo de parada), ver CAMBIOS 2026-11-22.
- **Parche aplicado (2026-11-22, pendiente de re-prueba):** (1) tras el build, Ajustes > «Modo diagnóstico» aparece encendido; (2) conversa con un GGUF y un LiteRT; (3) «Exportar logs»: al final debe haber «Modo diagnóstico» con una entrada por respuesta; (4) provoca una respuesta cortada y mira «MOTIVO DE PARADA»; (5) con el modo apagado no debe guardar nada nuevo. Reenvía ese reporte para atacar 029 y 017.
- **Re-prueba 22/11 (log 16:18): funciona.** Cuatro generaciones registradas con parámetros, prompt completo, respuesta cruda, t/s y motivo de parada. **Limitación encontrada:** el motivo cae en el cajón «fin natural del modelo (EOS)» tanto si el EOG lo emite el modelo como si lo provoca un stop string del nativo, porque `LLMInference.cpp` devuelve un `[EOG]` genérico en los dos casos. Para cerrar BUG-029 hace falta exponer cuál de los dos fue.
- **Archivos:** `data/characters/DiagLog.kt`, `engine/LlamaCppEngine.kt`, `ui/llmchat/LlmChatViewModel.kt`, `LogExporter.kt`, `BoxSettingsScreen.kt`.

## ✅ Lo que ya funciona (Bloque 2, 2026-11-16)

Ficha de personaje (stats, descripción, escenario) · **chat 1 a 1: persona usada, personaje correcto, sin hablar por ti (GGUF y LiteRT, re-prueba OK)** · grupos con chips y persistencia · escenas: crear/guardar/chatear con varios personajes y narrador · barra de escena SOLO en chats de escena (correcto) · memoria: botones, guardado y borrado de recuerdos · cajón por swipe con chats agrupados por personaje · contador de rendimiento en escenas (743 tok @ 5 t/s, gen 3.7 t/s).

## ✅ Lo que ya funciona (Bloque 4 — descargas y modelos, 2026-11-17 · Xiaomi)

Navegador HF: búsqueda, listado con holgura de RAM y errores limpios ("Hugging Face respondió 401", "Este repositorio no tiene archivos .gguf ni .litertlm"); pegar enlace lleva directo al selector de archivos (colores del label → BUG-020) · descarga y cambio de modelo GGUF/LiteRT chateando tras el cambio (carrera del primer mensaje → BUG-016) · visión mmproj funcional, muy lenta (BUG-017) · motor guardado por personaje (GGUF/LiteRT, visión, persona, muestreo) y **fallback al motor general de roleplay al borrar el modelo ligado** (presets sin rendimiento → BUG-018) · benchmark de velocidad en GGUF y LiteRT (métrica LiteRT no comparable → BUG-019). Esta tanda cubre el resto del Bloque 1 (LiteRT).

## ✅ Lo que ya funciona (Bloque 5 — robustez y regresión, 2026-11-17 · POCO)

Segundo plano 10+ min: GGUF y LiteRT aguantan otra app y pantalla apagada y siguen al volver · LiteRT termina los turnos cortos aunque apagues la pantalla · presets de muestreo: guardar con nombre, cargar y borrar con ✕ (falta un pequeño retoque gráfico) · apps sin modelo: "Texto a voz" y el resto abren su UI sin cargar nada · exportación de copia de seguridad .zip y de logs funcionan (importación y crashes nativos → BUG-023/BUG-022) · turno GGUF de referencia: **carga 3.5 s · prompt 105 tok @ 7.9 t/s · gen 210 tok @ 5.06 t/s**; LiteRT por contador: **8.6 frag/s · 1er token 3.1 s**.
