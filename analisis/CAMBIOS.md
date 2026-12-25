# 📓 Registro de cambios — Nexo

> **Documento vivo para continuidad de memoria** entre sesiones de trabajo (humano, Claude, OpenCode u otros agentes).
>
> **Regla para agentes IA (obligatoria):** tras CUALQUIER cambio de código o documentación, añade una **entrada nueva arriba** en la sección "Registro" con: fecha, qué se cambió, **archivos exactos** (ruta completa) y motivo. No borres ni reescribas entradas antiguas. Si detectas un bug y su causa, documéntalo aquí también.

**Documentos vivos hermanos:**
- [`PRUEBAS.md`](PRUEBAS.md) — checklist original completa de pruebas por fase.
- [`PLAN_PRUEBAS.md`](PLAN_PRUEBAS.md) — plan priorizado con resultados de pruebas en dispositivo.
- [`BUGS.md`](BUGS.md) — inventario vivo de bugs **abiertos y dudosos** (síntomas, stacks, repros, fixes propuestos y archivos afectados).
- [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md) — histórico de los bugs cerrados con el mismo detalle y el commit/verificación que los cerró. Se consulta solo si se quiere auditar.
- [`MEMORIA.md`](MEMORIA.md) — análisis de diseño: memoria de Layla vs la de Box, con modificaciones propuestas.
- [`TRASPASO_LINUX.md`](TRASPASO_LINUX.md) — cómo restaurar el proyecto y compilarlo en otra máquina (Linux): entorno, comandos, APK y keystore.

---

## 🧭 Contexto del proyecto (léeme antes de tocar nada)

- **Qué es:** fork de [Box](https://github.com/jegly/Box) de jegly (que deriva de Google AI Edge Gallery) reorientado a **roleplay con IA 100 % local** (personajes, escenas multipersonaje, memoria a largo plazo, TTS por personaje).
- **Base del fork: Box 1.0.12** (commit `8d6503a8`). El README upstream que venía en el repo era el de la 3.5.7: sus funciones posteriores (Box Assist, Nano Hub, upscale, música, Bonsai/FLUX, MCP…) **NO están en este código**.
- **Ramas:** solo `main` (estable) y `desarrollo` (única rama de pruebas; ahí se pulsa todo lo pendiente antes de fusionarlo a `main`). No crear ramas nuevas por fase. La antigua `modelos-unificados` ya se fusionó en `desarrollo` y se borró (2026-12-02).
- **Nombre de la app:** "Nexo" (antes "Box RolePlay"); se instala con el paquete `com.temposo.nexo`. El código fuente usa `com.google.ai.edge.gallery` (base heredada de Google AI Edge Gallery) y `com.temposo.nexo` para `GalleryApplication` y `MainActivity`; ya no quedan paquetes, rutas, prefs ni recursos con la marca antigua. El nombre histórico del fork solo se conserva en el README, en `AGENTS.md`, en el historial de git y en los registros antiguos de este archivo.
- **Convenciones:** commits y documentación en **español**, sin tildes en muchos commits históricos. Los submódulos (`llama.cpp`, `stable-diffusion.cpp`, `whisper.cpp`) son obligatorios al clonar.
- **Historia previa:** el trabajo roleplay empezó con parches "roleplay fase 2→8" (personas, contexto, muestreo, motor, memoria, lorebook, biblioteca, voz base, especulativa) y continuó con la estructura actual de fases 1–6 y A–E2 (ver git log).

## 🗺️ Mapa rápido de código

| Área | Ruta (desde `Android/src/app/src/main/java/com/google/ai/edge/gallery/`) |
|---|---|
| Inicio, apps fijadas, Configuración, Rendimiento, Inferencia | `ui/home/Nexo*Screen.kt` |
| Personajes, escenas, motores guardados, diálogo Rendimiento | `ui/roleplay/` |
| Apps independientes (voz, visión, benchmark…) | `ui/apps/` |
| Memoria a largo plazo | `ui/memory/` + `data/local/` (DAO/entidades) |
| Navegación (rutas `nexo_apps`, `nexo_app_bench`…) | `ui/navigation/GalleryNavGraph.kt` |
| Motor GGUF (llama.cpp) | `engine/LlamaCppEngine.kt` |
| Puente modelos GGUF (singleton `object`) | `runtime/LlamaCppModelHelper.kt` |
| TTS Pocket / Kokoro / Supertonic (sherpa-onnx) | `tts/` |
| Benchmark LiteRT (upstream) | `ui/benchmark/` |
| Escritura nativa | `Android/src/llama.cpp/` (submódulo) |

---

## 📝 Registro

### 2026-12-25 — Corregido crash por modelo importado duplicado tras recrear la actividad

- **Rama**: `desarrollo`.
- **Qué**:
  - **Causa**: al recrear la actividad (cambio de idioma, rotación…), `MainActivity.onCreate` vuelve a llamar a `ModelManagerViewModel.loadModelAllowlist()` sobre el mismo ViewModel y las mismas tareas. `createUiState()` añadía los modelos importados a `task.models` sin quitar los ya existentes, así que se duplicaban (p. ej. `gemma-4-E4B-it-abliterix.i1-Q4_K_M.gguf`) y Compose lanzaba `IllegalArgumentException: Key ... was already used` en la LazyColumn.
  - `ModelManagerViewModel.kt`: `createUiState()` reemplaza ahora el importado previo por nombre en cada tarea (LLM y SD) en lugar de acumular; `getAllModels()` deduplica por nombre con `LinkedHashMap` (no `Set<Model>`, cuyo `equals/hashCode` cambia por campos mutables).
  - `GlobalModelManager.kt` y `ModelList.kt`: deduplicación defensiva por nombre y claves de sección con prefijo (`model_…` / `imported_…`) en las LazyColumn para que una entrada repetida nunca tumbe la pantalla.
  - Sin cambios en catálogos de idioma (siguen 2483 `string` y 13 `plurals` es/en).
- **Archivos**:
```
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelList.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt
analisis/CAMBIOS.md
analisis/TRASPASO_LINUX.md
```
- **Verificación**: `compileDebugKotlin` y `testDebugUnitTest` en verde (**84 suites, 576 pruebas, 0 fallos**). APK release arm64 (577.787.097 B, MD5 `47dec7a84d8dba7df7fd4f37274af86f`, `com.temposo.nexo`, `localeConfig`, sin `testOnly`, en https://gofile.io/d/tvH1mGmm, HTTP 200), instalado y arrancado en Motorola `ZE2228SRLN` sin crashes en logcat.
- **Motivo**: reporte de cierre inesperado real en Xiaomi (Android 16) al desplazar una lista con un modelo GGUF importado; el registro apuntaba a clave Compose duplicada.

### 2026-12-25 — Idioma en vivo sin salir de Configuración de Nexo, AICore y fallbacks GGUF

- **Rama**: `desarrollo`.
- **Qué**:
  - `NexoSettingsScreen.kt`: `showNexoSettings` pasa a `rememberSaveable`; al cambiar el idioma (que recrea la actividad) la app permanece en «Configuración de Nexo» con el idioma nuevo en lugar de volver a la raíz de Configuración.
  - `AICoreModelHelper.kt`: guarda `appContext` y localiza con `nexoText` los estados/errores visibles de inicialización, descarga e inferencia (`aicore_*`).
  - `LlamaCppModelHelper.kt`: fallbacks de carga de GGUF e inferencia localizados con `rp_err_model_load_failed` y `rp_err_inference_failed`.
  - `values/strings.xml` y `values-en/strings.xml`: 15 claves nuevas (`aicore_*`, `rp_err_model_load_failed`, `rp_err_inference_failed`); catálogos es/en con 2483 `string` y 13 `plurals` cada uno, mismas claves y placeholders. `analisis/IDIOMAS.md` actualizado (conteos, `rememberSaveable` y localización de AICore/GGUF).
  - `analisis/TRASPASO_LINUX.md`: fila del APK release actual con tamaño, MD5 y enlace de descarga.
- **Archivos**:
```
Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/aicore/AICoreModelHelper.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/LlamaCppModelHelper.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoSettingsScreen.kt
Android/src/app/src/main/res/values-en/strings.xml
Android/src/app/src/main/res/values/strings.xml
analisis/CAMBIOS.md
analisis/IDIOMAS.md
analisis/TRASPASO_LINUX.md
```
- **Verificación**: `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest --offline -q` en verde (**84 suites, 576 pruebas, 0 fallos**). APK release arm64 (`Android/src/app/build/intermediates/apk/release/app-release.apk`, 577.787.097 B, MD5 `8ede2d381f7ecabbe86c27e950d3055c`, `com.temposo.nexo`, `localeConfig`, sin `testOnly`, en https://gofile.io/d/MccCJppU, HTTP 200). Instalado en Motorola (`ZE2228SRLN`, Android 11): inicio y Configuración en español, cambio a English desde «Configuración de Nexo» permaneciendo en esa pantalla ya en inglés, vuelta a Español permaneciendo en la pantalla, vuelta a English y a Configuración en inglés, sin crashes en logcat.
- **Motivo**: al cambiar el idioma desde la nueva subpantalla, la recreación de la actividad perdía su estado y devolvía a la raíz de Configuración; además quedaban mensajes visibles sin localizar en AICore y en los fallbacks de carga/inferencia de llama.cpp.

### 2026-12-25 — Textos visibles 100 % es/en, Configuración de Nexo y pulido de apariencia

- **Rama**: `desarrollo`.
- **Qué**:
  - **Configuración de Nexo**: nueva tarjeta «Configuración de Nexo» en Configuración que abre una pantalla propia con Apariencia e Idioma de Nexo (con la misma estética); se quitaron Apariencia e Idioma de la raíz. Las etiquetas de fondos y expresiones (`CharacterAppearanceStore.labelsFor/expressionLabel`) y las paletas (`NexoPaletteMode.labelRes/label(context)`) se resuelven con el idioma actual. En inglés las plantillas/listas muestran «Free chat» y la cabecera de chat nuevo «Chat with AI».
  - **Catálogo, descargas y RAM**: `DownloadLinkCatalog.localized(context, link)` recalcula etiquetas/notas al pintar y `DownloadLinkStore.attach` refresca el catálogo al cambiar el idioma; `DownloadLinkFormat.progress(link, ofLabel)` y `DownloadsScreen` usan `common_of`. `DeviceProfile.warningFor(context, link, groupBytes)`, `HfFit.labelRes` y `HfApi.prettyTitle(repoId, path, context)` localizan avisos de RAM, modelos y proyectores (`Modelo/Model`, `Visión (mmproj…)`). `DownloadWorker` y `DownloadLinkWorker` localizan canal, notificación y progreso (`sys_download_*`, `sys_downloading_*`, `sys_model_generic`).
  - **Modelos y Hugging Face**: `data/ModelText.kt` centraliza nombre/descripción visibles de modelos (`WhisperCatalog` y los archivos de `model_allowlist.json` con claves `model_info_*`) y se aplica en gestor, selector, ficha, edición, lista y barra de app; `data/TaskText.kt` hace lo mismo con las tareas integradas Tiny Garden y Mobile Actions. `HfClient`/`HfApi`/`HfBrowserViewModel`/navegador localizan errores y estados (`hf_err_*`).
  - **Voz/TTS**: `TtsModels.languagesOf` y `Voice.language` filtran voces por idioma (con «Todos los idiomas»), `VoiceLibrary` gana overloads con `Context` (`languageName`, `nameFromFileName`, `uniqueName`, `legacyVoices`, `decode`, `tagLabel`, `engineLabel`), y Kokoro/Supertonic/MediaPipe/Pocket resuelven nombres y errores de importación (`KokoroModelFiles`, `SupertonicModelFiles`, `MediaPipePocketModelFiles`, `PocketHfSelect`, `PocketPktv`, `PocketModelFiles`). `TtsSamples` elige la frase de muestra según el idioma de la voz; etiquetas/estados siguen el idioma de Nexo. `VoiceScript` gana guion inglés de Tomas (`DEFAULT_EN`, `defaultFor(context)`), `VoiceLabSettings.load` migra el guion español guardado y el Estudio de voz ofrece restaurar el de ejemplo. `KokoroVoiceMix`, `PocketBosPatch`, `SentencePieceModel`, `TtsManager` y los motores Sherpa/MediaPipe reciben contexto opcional y localizan sus errores (`ttsx_err_*`) sin romper las firmas puras de los tests.
  - **ASR y dictado**: excepciones y avisos localizados (`asr/AsrErrors.kt`, claves `asr_*`), `SherpaOffline.load/transcribe`, dictados/transcriptores y ViewModel de Whisper pasan contexto para mostrar el motivo en el idioma de la interfaz.
  - **Tarjetas, tienda y respaldo**: `CharacterCardParser`, `CharacterRepository`, `CharacterStore`, `StoreHttp`, `HfClient` y `OfflineMode` localizan excepciones y avisos con contexto (`card_err_*`, `store_err_*`, `store_http_*`, `hf_err_*`, `sys_offline_blocked_network`); `BackupSection.labelRes` y `RestoreBackupDialog` traducen secciones de copia de seguridad (`backup_section_*`); `GalleryAppTopBar` usa `stringResource(R.string.done)`; `LogExporter` localiza el título/asunto al compartir logs (`logs_share_*`).
  - **Resto**: plantillas de prompts y habilidades (`prompt_template_label_*`, `skill_*`), `BenchRunner` (`bench_status_*`, `bench_err_*`), grupos del cajón (`DrawerGroup.nameRes`), exportación de chats (`chat_export_*`) y helper genérico `i18n/NexoText.kt` (`nexoText(context?, @StringRes, fallback, args)`; sin contexto mantiene el texto español heredado para pruebas y fallbacks). `analisis/IDIOMAS.md` documenta dónde se localiza cada texto/dato y los nuevos catálogos.
  - **Verificación**: `compileDebugKotlin` y `testDebugUnitTest` en verde; catálogos es/en con 2468 `string` y 13 `plurals` cada uno, mismas claves y placeholders.
- **Archivos**:
```
Android/src/app/src/main/java/com/google/ai/edge/gallery/GalleryAppTopBar.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrErrors.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaOffline.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaOfflineDictation.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaOfflineTranscriber.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaStreamingDictation.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperDictationViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperTranscriber.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperTurnDictation.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/SkillManagerViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/mobileactions/MobileActionsScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/ModelText.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/TaskText.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/BackupFormat.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterAppearance.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterCardParser.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterRepository.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/HfApi.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/HfClient.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/LogExporter.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLink.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkCatalog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkStore.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/i18n/NexoText.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/LlamaCppModelHelper.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/store/CharacterStore.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/store/StoreHttp.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/KokoroVoiceMix.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/MediaPipePocketEngine.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/MediaPipePocketModelFiles.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PocketBosPatch.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PocketModelFiles.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PocketPktv.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SentencePieceModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaKokoroEngine.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaPocketEngine.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaSupertonicEngine.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsModels.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsSamples.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLabSettings.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLibrary.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceScript.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceStore.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/AsrModelDownloadDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BenchRunner.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/FitLabel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ModelPageAppBar.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ModelPicker.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ModelPickerChip.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/ModelItem.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/ModelNameAndStatus.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/ChatHistoryViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/HomeScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoAppearanceScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoDrawer.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoSettingsScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/PromptTemplateConfigs.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/PromptTemplatesPanel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/HfBrowserScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/HfBrowserViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelEditDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelList.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManager.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterShare.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RestoreBackupDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsModelDownloadDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/VoiceLibraryDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/theme/NexoPalette.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/worker/DownloadLinkWorker.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/worker/DownloadWorker.kt
Android/src/app/src/main/java/com/temposo/nexo/GalleryApplication.kt
Android/src/app/src/main/res/values-en/strings.xml
AGENTS.md
Android/src/app/src/main/res/values/strings.xml
Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceScriptTest.kt
analisis/CAMBIOS.md
analisis/IDIOMAS.md
```
- **Motivo**: con la interfaz en inglés aún quedaban textos visibles en español en catálogo/descargas, modelos, tareas, voz, errores y avisos, y se pidió reunir Apariencia e Idioma en «Configuración de Nexo» manteniendo la misma estética.

### 2026-12-24 — Inglés completo con selector de idioma y modelo TTS por personaje

- **Rama**: `desarrollo`.
- **Qué**:
  - **Selector de idioma en Configuración** (sección «Idioma de Nexo», `NexoLocale`): primera opción «Seguir sistema» con el idioma detectado del sistema (o aviso de que se usará español si no tiene traducción), seguida de Español e English. Preferencia en `nexo_language`; en Android 11/12 se envuelve el contexto base de la aplicación y la actividad y se recrea la actividad al cambiar; en Android 13+ se respeta también el idioma por app del sistema. Por defecto queda «Seguir sistema».
  - **Traducción completa al inglés**: se extrajeron a `values/strings.xml` / `values-en/strings.xml` los textos visibles que aún estaban escritos en Kotlin (pantallas, diálogos, menús, avisos, accesibilidad, etiquetas de modelos/voces, catálogo de descargas, memoria, escenarios, ajustes, etc.) y los textos de datos que se mostraban tal cual (idiomas de Whisper/STT con búsqueda adaptada al idioma de la app, etiquetas de configuración, idioma de escenas, presupuesto de personaje, visualizador de llamada, presets/notas de voz, avisos de TTS, biometría, descargas y restauración). Las claves nuevas están en ambos catálogos con los mismos placeholders; se actualizaron las pruebas de STT/Whisper a la nueva API localizada.
  - **Modelo de voz por personaje (Avanzado)**: la voz de cada personaje ya no depende del modelo TTS activo global. El editor permite elegir «El de Configuración de texto a voz» o cualquier modelo instalado y compatible; luego muestra sus voces filtradas por el idioma de Nexo, con opción «Todos los idiomas» para ver todas. Se guarda `voice_model_<id>` junto a `voice_<id>` en `TtsSettingsStore`; `TtsManager` resuelve y carga el modelo del personaje para ese chat sin cambiar el modelo global y las vistas previas usan el modelo seleccionado sin tocar el global. En chats 1 a 1 no hay choque (un solo motor TTS en memoria); si el modelo asignado se borra o queda incompleto hay aviso en el editor y se usa el global.
  - **Idiomas de modelos y voces**: `TtsModels.languagesOf` deduce los idiomas por familia (Kokoro por sus voces, MediaPipe por sus locales, Supertonic por sus idiomas y Pocket Sherpa por la etiqueta/carpeta del modelo). `Voice` incorpora etiqueta de idioma persistente (`language`), editable en Estudio de voz y al importar/guardar voces en la biblioteca; las voces Pocket clonadas, laterales, mezclas y estilos quedan filtrables por idioma, y las voces sin etiquetar se ven en «Todos los idiomas». Duplicar personaje copia también el modelo de voz.
  - **Correcciones**: avisos de TTS localizados, etiquetas de voces Kokoro/Supertonic/MediaPipe, nombres de variantes Pocket con helper localizado, notas de calidad/limpieza del estudio de voz, y detección del idioma del sistema sin contaminarse al forzar inglés en Android 11.
- **Archivos**:
```
Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrPresets.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SttModels.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperCatalog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/AddOrEditSkillBottomSheet.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/AgentChatScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/AgentChatTaskModule.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/AgentTools.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/SecretEditorDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/SkillManagerViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/SkillTesterBottomSheet.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/examplecustomtask/ExampleCustomTask.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/examplecustomtask/ExampleCustomTaskScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/Config.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/BackupRepository.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterBudget.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterRepository.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SceneLanguage.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/VoiceVisualizerStyle.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkCatalog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkStore.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/i18n/NexoLocale.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/security/BiometricEncryptionManager.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/security/BiometricHelper.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/KokoroModelFiles.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/MediaPipePocketModelFiles.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PocketHfSelect.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SupertonicModelFiles.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsModels.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceCleaner.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceDenoiser.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceFx.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLibrary.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceQuality.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceQualityAudit.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceScript.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceStore.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/AsrModelDownloadDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/AsrSettingsSection.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BenchmarkAppScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/NexoApps.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/StoreCardPreviewSheet.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttAppScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttSettingsSection.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/TtsAppScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VisionScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VisionSettingsDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/benchmark/BenchmarkResultsViewer.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/benchmark/BenchmarkValueSeriesViewer.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/benchmark/BenchmarkViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ConfigDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/DownloadAndTryButton.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ErrorDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ModelPageAppBar.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ModelPicker.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/PaginationBar.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/AudioRecorderPanel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/BenchmarkConfigDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreeButton.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/LogsViewer.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/MessageActions.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/MessageBodyPromptTemplates.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/MessageBodyThinking.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/MessageInputText.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ModelDownloadStatusInfoPanel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ModelNotDownloaded.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/SceneMessageText.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/TextInputHistorySheet.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/VoiceProOverlay.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/ConfirmDeleteModelDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/DeleteModelButton.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/DownloadModelPanel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/textandvoiceinput/HoldToDictateViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/tos/AppTosDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/tos/GemmaTermsOfUseDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/ChatHistoryScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/HomeScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/MobileActionsChallengeDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NewReleaseNotification.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoAppearanceScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoDrawer.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoHomeScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoInferenceScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoSettingsScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/PromoScreenGm4.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/SettingsDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/imagegen/ImageGenScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/imagegen/ImageGenTaskModule.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/imagegen/ImageGenViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatTaskModule.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/SceneSpeakerBar.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/LlmSingleTurnTaskModule.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/LlmSingleTurnViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/PromptTemplateConfigs.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/PromptTemplatesPanel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/ResponsePanel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/SingleSelectButton.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryAbsorber.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryCard.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryGraphView.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/HfBrowserScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/HfBrowserViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelEditDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelImportDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelList.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/PromoBannerGm4.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterDetailSheet.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterGroupsDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterLibrary.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/EnginePerfDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/MemoryDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/PersonaDialogs.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/PresetBar.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RestoreBackupDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/SamplerDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsModelDownloadDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/VoiceLibraryDialog.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenarioScreens.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenariosViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/whisper/WhisperScreen.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/whisper/WhisperTaskModule.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/whisper/WhisperViewModel.kt
Android/src/app/src/main/java/com/google/ai/edge/gallery/worker/DownloadLinkWorker.kt
Android/src/app/src/main/java/com/temposo/nexo/GalleryApplication.kt
Android/src/app/src/main/java/com/temposo/nexo/MainActivity.kt
Android/src/app/src/main/res/values-en/strings.xml
Android/src/app/src/main/res/values/strings.xml
Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/SttModelsTest.kt
Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/WhisperCatalogTest.kt
Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceLanguageTest.kt
analisis/CAMBIOS.md
```
- **Por qué**: tener Nexo realmente en español e inglés seleccionable también en teléfonos antiguos, y permitir que cada personaje tenga su propia voz y su propio modelo TTS sin tocar el modelo global de Configuración de texto a voz.
- **Verificación**: `./gradlew :app:testDebugUnitTest :app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a' '-Pandroid.injected.testOnly=false' -x lintVitalRelease --offline` en verde (**84 suites, 575 pruebas, 0 fallos**). APK release con `NexoChatDatabase_Impl` en el DEX y sin `testOnly`. Instalado en Motorola (`ZE2228SRLN`, Android 11): selector en Configuración con «Seguir sistema (detectado: Español)», cambio a English en vivo (Home, Configuración, Personajes, editor y pantalla de texto a voz en inglés), persistencia tras cierre forzado, vuelta a «Seguir sistema» y sin crashes en logcat; diálogo de voz del personaje comprobado en inglés (modelo global, filtro de idioma y «Todos los idiomas»). El dispositivo no tiene modelos TTS instalados, así que la carga real de un modelo alternativo por personaje queda pendiente de probar con modelos descargados; la lógica está compilada y cubierta por las pruebas de idiomas de voz. APK MD5 `c0e85782c60df797d071bb296808cc4c`, 577.582.401 bytes.

### 2026-12-24 — Duplicar personajes, adiós a la ventana de juego de rol y ajustes por personaje

- **Rama**: `desarrollo`.
- **Qué**:
  - **Duplicar personaje**: nueva acción «Duplicar» en el menú de cada tarjeta de la biblioteca. Crea una copia con id nuevo llamada «Copia de <nombre>», copia ficha, avatar e imagen de fondo propios (archivos nuevos para que borrar el original no rompa la copia), apariencia, voz del personaje, motor guardado, grupos, ajustes de memoria y máximo de lorebook. No copia chats ni recuerdos. Al duplicar se abre directamente el editor de la copia.
  - **Barra de Personajes más clara**: desaparece el icono de ajustes que abría la ventana eliminada y el botón flotante `+`; en su lugar la barra superior tiene `+` (descripción «Crear») e icono de subir archivo (descripción «Importar»). Si falta modelo al abrir un chat, se navega a Configuración de inferencia.
  - **Ventana «Configuración de juego de rol» eliminada** (`RoleplaySettingsDialog.kt`): sus accesos duplicados a muestreo, rendimiento, voz, copia de seguridad y logs ya están en Ajustes/Configuración de inferencia.
  - **Modelo del personaje**: el texto pasa a «Predeterminado de Configuración de inferencia» (con el nombre del modelo global si está disponible) y la ayuda a «Si no eliges uno, se usará el modelo de Configuración de inferencia.». Configuración de inferencia guarda automáticamente el primer modelo disponible como predeterminado real si no había uno válido.
  - **Lorebook por personaje**: «Máx. entradas de lorebook por mensaje (0-20)» se edita en la pestaña Mundo del editor, se guarda por personaje en `RoleplaySettingsStore` (`lore_max_<id>`, con el ajuste global como herencia) y lo usan tanto la ficha como el chat.
  - **Motor guardado en Avanzado**: la pestaña Avanzado del editor permite elegir el motor guardado del personaje (o «El de Configuración de inferencia»), guardado en `CharacterEngineStore` al pulsar Guardar.
  - **Decodificación especulativa (LiteRT-LM)**: movida a Configuración de inferencia como sección condicional «LiteRT-LM», debajo de Mis modelos, con tarjeta-interruptor y aviso de soporte por modelo. Solo aparece con modelos LiteRT-LM, igual que Visión solo con GGUF.
  - **Voz**: la ayuda de voz del personaje dice ahora «Usa la voz predeterminada de Configuración de texto a voz.».
- **Archivos**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RoleplaySettingsStore.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterRepository.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayViewModel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterLibrary.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplaySettingsDialog.kt` (eliminado)
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoInferenceScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatView.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt` (comentario)
  - `analisis/CAMBIOS.md`
- **Por qué**: duplicar personajes existentes para editarlos a gusto; dejar una única base de configuración (Configuración de inferencia) y una sola casa para cada ajuste global, sin ventanas duplicadas; y llevar lo propio de cada personaje a su editor.
- **Verificación**: `./gradlew :app:testDebugUnitTest :app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a' '-Pandroid.injected.testOnly=false' -x lintVitalRelease --offline` en verde (**83 suites, 570 pruebas, 0 fallos**). APK release con `NexoChatDatabase_Impl` en el DEX y sin `testOnly`. Instalado en Motorola (`ZE2228SRLN`, Android 11) y probado: barra de Personajes con Crear/Importar y estado vacío actualizado; personaje de prueba creado, duplicado desde el menú (abre «Editar personaje» con «Copia de …»), Avanzado muestra el nuevo texto de modelo y voz, Mundo guarda el máximo de lorebook en 7 y la copia duplicada hereda 7; personajes de prueba borrados al terminar y sin crashes en logcat. La sección LiteRT-LM no se pudo ver en pantalla porque el dispositivo no tenía modelos descargados; queda compilada y pendiente de ver con un modelo LiteRT-LM. APK MD5 `7cc025188002ccb8480fb4700803b444`, 576.545.325 bytes.

### 2026-12-23 — Tema: detección real de Material You y paletas de color propias con contraste

- **Rama**: `desarrollo`.
- **Contexto**: en el Motorola One Fusion (Android 11, SDK 30, sin Material You) se veía un tema oscuro con textos casi negros ilegibles porque el fallback estático tenía `backgroundLight`/`surfaceLight` oscuros. En el Xiaomi con Android 16 y Material You se veía bien. El usuario pidió detectar si Material You está disponible y, si no, usar un tema fijo o mejor un sistema de paletas de colores seleccionables (estilo Material You) para crear temas prácticamente ilimitados.
- **Qué**:
  - **Detección de Material You**: nuevo `NexoThemeSupport.hasMaterialYou(context)` (API 31+, comprueba que existan los recursos `system_accent1_500`/`system_neutral1_900` y que `dynamicLightColorScheme` devuelva colores válidos, con try/catch). Si no está disponible, nunca se llama a los colores dinámicos y se usa la paleta propia.
  - **Generador de paletas propias**: nuevo `NexoPalette` que construye un `ColorScheme` Material 3 completo (claro y oscuro) a partir de un color semilla/tono: primaria, secundaria, terciaria, contenedores, superficies, neutrales con tinte y roles inversos, ajustando automáticamente los contrastes de texto a WCAG AA (4.5:1).
  - **Modos de paleta**: `Automático` (Material You si existe; si no, paleta Nexo), `Material You` (solo disponible si el dispositivo lo admite; si no, aparece deshabilitado con explicación), 8 paletas predefinidas (`Nexo (azul)`, `Violeta`, `Verde`, `Rosa`, `Ámbar`, `Rojo`, `Cian`, `Turquesa`) y `Color personalizado` con deslizadores de tono (0–360°) y saturación (12–95 %), vista previa en vivo y botón `Color aleatorio`.
  - **Persistencia y UI**: se guarda la paleta elegida y el color personalizado en SharedPreferences `nexo_theme_palette`, se carga en `GalleryApplication.onCreate()`; nueva pantalla `Ajustes > Apariencia` con selector de tema (Automático/Claro/Oscuro), Material You, paletas y editor de color personalizado.
  - **Arreglo del tema claro**: corregidos en `Color.kt` los valores `backgroundLight`, `surfaceLight` (pasan de `#1A1A1A` a `#FAF8FF`) y `surfaceContainerLight` (`#F0F0F7`), que eran la causa del fondo oscuro con texto oscuro en Android 11. `GalleryTheme` ahora usa siempre `NexoThemeSupport.resolveScheme(...)`.
  - **Protección Android 11**: `UiModeManager.setApplicationNightMode` solo se llama en API 31+ (en API 30 no existe y habría lanzado `NoSuchMethodError`).
  - **Tests**: añadido `NexoPaletteTest` que verifica contraste ≥4.5 en todos los roles principales para las 8 paletas y 10 tonos personalizados en claro y oscuro, y que el fondo claro/oscuro tenga luminancia correcta.
- **Archivos**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/theme/NexoPalette.kt` (nuevo)
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/theme/ThemeSettings.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/theme/Theme.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/theme/Color.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoAppearanceScreen.kt` (nuevo)
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoSettingsScreen.kt`
  - `Android/src/app/src/main/java/com/temposo/nexo/GalleryApplication.kt`
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/ui/theme/NexoPaletteTest.kt` (nuevo)
  - `analisis/CAMBIOS.md`
- **Por qué**: que el tema se vea bien y legible también en equipos sin Material You (como el Motorola Android 11) sin perder los colores dinámicos en el Xiaomi, y dar al usuario control total del color de la app mediante paletas con contraste garantizado.
- **Verificación**: `./gradlew :app:testDebugUnitTest :app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a' '-Pandroid.injected.testOnly=false' -x lintVitalRelease --offline` en verde (**83 suites, 570 pruebas, 0 fallos**). Instalado en Motorola (`ZE2228SRLN`, Android 11): inicio en tema claro legible (fondo `#FAFAFA`, texto `#17191C`), `Ajustes > Apariencia` muestra «Material You no disponible», selección de Violeta/Oscuro cambia los colores en vivo, `Color personalizado` actualiza tono/saturación (probado 290°/65 %) sin crash, y tras forzar cierre las preferencias se conservan. APK release MD5 `cc19303c0c2d870bfc0afab8e2935c36`, 576.561.709 bytes. Pendiente confirmar que en el Xiaomi sigue usando Material You automáticamente.

### 2026-12-23 — Traducción integral al español y catálogo de idiomas (español por defecto + inglés)

- **Rama**: `desarrollo`.
- **Contexto**: el usuario pidió traducir toda la app al español (quedaban textos, diálogos, opciones y avisos en inglés heredados de Box/Google) y dejar preparado el catálogo de idiomas para añadir más adelante; además se intentó dejar el inglés funcionando como segundo idioma.
- **Qué**:
  - **Recursos de texto**: `values/strings.xml` pasa a español como idioma por defecto (315 `string` + 6 `plurals`, todos traducidos salvo la marca `Nexo`/`IA`). Se crea `values-en/strings.xml` con el mismo catálogo en inglés y `res/xml/locales_config.xml` (`es`, `en`), declarado en `AndroidManifest.xml` con `android:localeConfig`.
  - **Pantallas y componentes Kotlin**: traducidas al español las cadenas visibles que quedaban en inglés en inicio, ajustes, ajustes de inferencia/TTS, rol, escenarios, memoria, historial, apps (voz, visión, diccionario, benchmark, tienda de personajes, estudio de voz), modelos/importación, chat, laboratorio de indicaciones, Whisper, generación de imágenes, tareas personalizadas, permisos biométricos y notificaciones de descarga. Términos visibles como *Roleplay*, *Lorebook*, *Voice Studio*, *Prompt*, *benchmark*, *Apps*, *logs* o *streaming* se adaptaron a español («juego de rol», «Mundo», «Estudio de voz», «indicación», «pruebas de rendimiento», «aplicaciones», «registros», «en tiempo real»). Se actualizaron también los textos de `model_allowlist.json` y ejemplos/prompts visibles de tareas.
  - **Nombre de usuario por defecto** en personajes: `User` → `Usuario`, con los tests actualizados.
  - **Crash de arranque en release**: al probar en el Motorola se detectó que el APK release no contenía `NexoChatDatabase_Impl` (KSP de release no se había regenerado tras el renombrado); se regeneró y se verificó su presencia en el DEX antes de instalar.
  - **Documentación del catálogo**: se añade `analisis/IDIOMAS.md` con la estructura, cómo añadir un idioma (`values-xx`), comprobaciones de claves/placeholders y estado de los textos embebidos en Kotlin.
  - **No se tocan** los submódulos (`llama.cpp`, `whisper.cpp`, `stable-diffusion.cpp`) ni `analisis/PRUEBAS.md`.
- **Archivos**:
  - `Android/src/app/src/main/AndroidManifest.xml`
  - `Android/src/app/src/main/assets/model_allowlist.json`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/GalleryAppTopBar.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SttModels.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperCatalog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/AddOrEditSkillBottomSheet.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/AgentChatScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/AgentChatTaskModule.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/AgentTools.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/SecretEditorDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/SkillManagerViewModel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/SkillTesterBottomSheet.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/examplecustomtask/ExampleCustomTask.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/examplecustomtask/ExampleCustomTaskScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/mobileactions/MobileActionsScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/Config.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterPromptBuilder.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/security/BiometricHelper.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/AsrSettingsSection.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BenchRunner.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BenchmarkAppScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreViewModel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/NexoApps.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttAppScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttSettingsSection.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VisionScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VisionSettingsDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/benchmark/BenchmarkResultsViewer.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/benchmark/BenchmarkValueSeriesViewer.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/benchmark/BenchmarkViewModel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ConfigDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/DownloadAndTryButton.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ErrorDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ModelPicker.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/AudioPlaybackPanel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/AudioRecorderPanel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/BenchmarkConfigDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/LogsViewer.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/MessageBodyPromptTemplates.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/MessageBodyThinking.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/MessageInputText.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ModelDownloadStatusInfoPanel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ModelNotDownloaded.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/TextInputHistorySheet.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/tos/AppTosDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/tos/GemmaTermsOfUseDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/ChatHistoryViewModel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/HomeScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/MobileActionsChallengeDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NewReleaseNotification.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoDrawer.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoHomeScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoSettingsScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/PromoScreenGm4.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/SettingsDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/imagegen/ImageGenScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/imagegen/ImageGenTaskModule.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/imagegen/ImageGenViewModel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatTaskModule.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/LlmSingleTurnTaskModule.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/PromptTemplateConfigs.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/PromptTemplatesPanel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmsingleturn/ResponsePanel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/HfBrowserScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelEditDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelImportDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelList.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/PromoBannerGm4.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterDetailSheet.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/EnginePerfDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/MemoryDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplaySettingsDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/SamplerDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsModelDownloadDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/VoiceLibraryDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenarioScreens.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/whisper/WhisperScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/whisper/WhisperTaskModule.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/worker/DownloadWorker.kt`
  - `Android/src/app/src/main/res/values-en/strings.xml`
  - `Android/src/app/src/main/res/values/strings.xml`
  - `Android/src/app/src/main/res/xml/locales_config.xml`
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/WhisperCatalogTest.kt`
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/CharacterPromptBuilderTest.kt`
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`
  - `analisis/CAMBIOS.md`
  - `analisis/IDIOMAS.md`
- **Por qué**: toda la interfaz visible queda en español natural, con inglés empaquetado para los recursos traducidos y una guía clara para incorporar nuevos idiomas. Los textos propios de pantallas que siguen viviendo en Kotlin quedan en español y se extraerán al catálogo cuando se añadan más idiomas.
- **Verificación**: `./gradlew :app:testDebugUnitTest :app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a' '-Pandroid.injected.testOnly=false' -x lintVitalRelease --offline` en verde (**82 suites, 566 pruebas, 0 fallos**). APK release instalado en el Motorola (`ZE2228SRLN`): arranca sin crash, conserva ajustes/datos y se recorrieron inicio, cajón, aplicaciones, personajes/crear personaje, escenarios, tienda, chat, TTS, voz a texto, visión, estudio de voz, benchmark, modelos/catálogo, memoria, historial y ajustes con revisión de textos y capturas mediante `tools/eyes.py` y subagente de visión Gemini. `aapt2 dump resources` confirma `() "Ajustes"` (español) y `(en) "Settings"` (inglés) para la misma clave; etiqueta `Nexo`, paquete `com.temposo.nexo`, sin `testOnly`. MD5 del APK: `45bfdef57df482bc3588bf759c6eb230`, 576.561.709 bytes.

### 2026-12-23 — Sin rastro de «Box» en el código, paquetes, rutas y datos internos

- **Rama**: `desarrollo`.
- **Contexto**: tras unificar la marca visible, el usuario pidió quitar todo rastro de «Box» del proyecto; el fork solo debe quedar documentado en el README y en el historial de git.
- **Qué**:
  - **Paquete de entrada**: `com.box.gallery` desaparece; `GalleryApplication` y `MainActivity` pasan a `com.temposo.nexo` (`Android/src/app/src/main/java/com/temposo/nexo/`), actualizando `AndroidManifest.xml`, `FcmMessagingService.kt` y `DownloadWorker.kt`. El manifiesto del worker usa `com.temposo.nexo.worker`.
  - **Base de datos y migración**: `BoxChatDatabase` pasa a `NexoChatDatabase` y `box_chat.db` a `nexo_chat.db`. Se añade `LegacyDataMigration.kt`, que al arrancar copia las prefs antiguas a `nexo_settings`, `nexo_db_enc`, `nexo_security` y `nexo_diag`, renombra la base cifrada (con `-wal`/`-shm`/`-journal`) y el log de auditoría a `nexo_security_audit.log`. Los nombres heredados van codificados en Base64 para no reintroducir la marca; la migración es idempotente y no borra datos nuevos.
  - **Claves biométricas**: alias `nexo_db_enc_key` y `nexo_biometric_key`; si existe la clave heredada del cifrado biométrico, `BiometricEncryptionManager` la usa como respaldo para descifrar y la elimina al desactivar el cifrado.
  - **Identificadores internos**: `Box*` → `Nexo*` en pantallas y componentes (`NexoHomeScreen`, `NexoDrawer`, `NexoSettingsScreen`, `NexoInferenceScreen`, `NexoSplashScreen`, `NexoApps`, `NexoScaffold`, `NexoActionCard`, `NexoSectionLabel`, `NexoAvatar`, `NexoAppRegistry`/`NexoAppIds`/`NexoApp`…), renombrando también los archivos y actualizando todas las importaciones.
  - **Rutas y recursos**: rutas de navegación `box_*` → `nexo_*` (`GalleryNavGraph.kt`); `ic_box_mascot` → `ic_nexo_mascot` e `ic_box_foreground` → `ic_nexo_foreground`; temas/comentarios y textos de desarrollador actualizados a Nexo (sin tocar los `Box` de Compose ni los genéricos de CSS/HTML).
  - **Logs y preferencias**: tags `BoxLog`/`BoxLogcat`/`BoxMemLog`/`BoxAuditLog`/`BoxSecurity`/`BoxLlamaCppModelHelper` → `Nexo*`; prefs `box_*` → `nexo_*`; filtro de ruido de logcat actualizado a `NexoLog` y `com\.temposo\.nexo`.
  - **Documentación**: `Android/README.md` y `skills/README.md` actualizados a Nexo. Se conserva la atribución al fork en `README.md`, `README_EN.md`, `AGENTS.md` y las entradas históricas de `analisis/CAMBIOS.md`. El nombre del artefacto del workflow de GitHub Actions queda pendiente porque el token actual de `gh` no tiene permiso `workflow`.
  - No se tocan los submódulos (`llama.cpp`, `whisper.cpp`, `stable-diffusion.cpp`) ni `analisis/PRUEBAS.md`; los archivos ajenos con CRLF preexistente quedan fuera del commit.
- **Archivos**:
  - `Android/README.md`, `skills/README.md`, `analisis/CAMBIOS.md`.
  - `Android/src/app/build.gradle.kts`, `Android/src/gradle/libs.versions.toml`.
  - `Android/src/app/src/main/AndroidManifest.xml`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/worker/AndroidManifest.xml`.
  - `Android/src/app/src/main/java/com/temposo/nexo/GalleryApplication.kt` (antes `com/box/gallery/GalleryApplication.kt`), `Android/src/app/src/main/java/com/temposo/nexo/MainActivity.kt` (antes `com/box/gallery/MainActivity.kt`).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/LegacyDataMigration.kt`, `data/local/NexoChatDatabase.kt` (antes `BoxChatDatabase.kt`), `data/local/ChatRepository.kt`, `data/local/entities/RoleplayCharacter.kt`, `data/local/entities/UserPersona.kt`, `di/DatabaseModule.kt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/DiagLog.kt`, `LogLineFilter.kt`, `PersistentLog.kt`, `RoleplaySettingsStore.kt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/InferenceEngineType.kt`, `LlamaCppEngine.kt`; `runtime/LlamaCppModelHelper.kt`, `runtime/ModelHelperExt.kt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/security/AppLockManager.kt`, `BiometricEncryptionManager.kt`, `BiometricHelper.kt`, `OfflineMode.kt`, `SecurityAuditLog.kt`, `SecurityUtils.kt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/FcmMessagingService.kt`, `worker/DownloadWorker.kt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/NexoApps.kt` (antes `BoxApps.kt`), `BenchmarkAppScreen.kt`, `CharacterStoreScreen.kt`, `SttAppScreen.kt`, `TtsAppScreen.kt`, `VisionScreen.kt`, `VoiceStudioScreen.kt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatView.kt`, `ui/downloads/DownloadsScreen.kt`, `ui/llmchat/LlmChatViewModel.kt`, `ui/memory/MemoryScreen.kt`, `ui/modelmanager/GlobalModelManager.kt`, `ui/modelmanager/HfBrowserScreen.kt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoHomeScreen.kt` (antes `BoxHomeScreen.kt`), `NexoDrawer.kt` (antes `BoxDrawer.kt`), `NexoSettingsScreen.kt` (antes `BoxSettingsScreen.kt`), `NexoInferenceScreen.kt` (antes `BoxInferenceScreen.kt`), `HomeScreen.kt`, `SettingsDialog.kt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/splash/NexoSplashScreen.kt` (antes `BoxSplashScreen.kt`), `ui/theme/Theme.kt`, `ui/navigation/GalleryNavGraph.kt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/EnginePerfDialog.kt`, `RoleplaySettingsDialog.kt`, `SamplerDialog.kt`, `TtsSettingsDialog.kt`, `ui/scenarios/ScenarioScreens.kt`.
  - `Android/src/app/src/main/res/drawable/ic_nexo_mascot.xml` (antes `ic_box_mascot.xml`), `ic_nexo_foreground.xml` (antes `ic_box_foreground.xml`), `ic_launcher_background.xml`, `ic_launcher_foreground.xml`; `Android/src/app/src/main/res/xml/network_security_config.xml`.
- **Por qué**: dejar solo identidad y rutas Nexo en el código, permitiendo actualizar desde la versión anterior sin perder chats, personajes, ajustes ni el cifrado biométrico.
- **Verificación**: `./gradlew :app:testDebugUnitTest :app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a' '-Pandroid.injected.testOnly=false' -x lintVitalRelease --offline` en verde (**82 suites, 566 pruebas, 0 fallos**); APK release arm64 (576.444.053 B, MD5 `c4cce87f4f02929c846c007a7040dbdf`, etiqueta `Nexo`, manifiesto con `com.temposo.nexo.*`, sin `testOnly`). Pendiente de confirmar en el Xiaomi que conserva datos al instalar sobre la versión anterior.

### 2026-12-23 — Marca visible unificada como «Nexo» (sin «Box RolePlay»)

- **Rama**: `desarrollo`.
- **Contexto**: al probar el APK en el Xiaomi seguía apareciendo «BOX ROLEPLAY» en la cabecera de la pantalla de inicio y «Box RolePlay» en el cajón lateral, además de restos en archivos exportados y avisos.
- **Qué**:
  - **Inicio y cajón lateral** (`BoxHomeScreen.kt`, `BoxDrawer.kt`): la cabecera centrada pasa de «BOX ROLEPLAY» a «NEXO» y el título del cajón de «Box RolePlay» a «Nexo».
  - **Archivos generados** (`BoxSettingsScreen.kt`, `RoleplayScreens.kt`, `BackupFormat.kt`, `ChatHistoryViewModel.kt`, `LogExporter.kt`): la copia de seguridad se llama `nexo-copia.zip` y su manifiesto usa `"app":"nexo"`; la exportación de chats usa «Nexo Chat Export» y nombres `nexo_chat_export_…` / `nexo_<título>_…`; los logs se titulan «=== Nexo: reporte de logs ===», el asunto «Logs de Nexo» y el archivo `nexo-log-….txt`.
  - **Avisos y textos** (`SettingsDialog.kt`, `CharacterStoreScreen.kt`, `RoleplaySettingsDialog.kt`, `OfflineMode.kt`): «Nexo is a privacy-focused fork…», «Nexo version: v1.0.1», «sin revisar por Nexo», «desde Modelos» y el mensaje de modo sin conexión usan Nexo.
  - **User-Agent HTTP** (`HfClient.kt`, `StoreHttp.kt`): `Nexo/1.0 (Android)` en lugar de `BoxRolePlay/1.0 (Android)`.
  - **Prueba** (`BackupFormatTest.kt`): comprueba que el manifiesto lleva `"app":"nexo"`.
  - Se conservan sin cambios los identificadores internos (paquetes, rutas, prefs `box_*`, tags de log, recursos `ic_box_mascot`, etc.) y el nombre histórico del repositorio/README/workflow.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxHomeScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxDrawer.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxSettingsScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/BackupFormat.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/LogExporter.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/HfClient.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/store/StoreHttp.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/ChatHistoryViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/SettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplaySettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/security/OfflineMode.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/BackupFormatTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: que toda la identidad visible de la app y lo que exporta/descarga sea «Nexo», sin restos de «Box RolePlay».
- **Verificación**: `./gradlew :app:testDebugUnitTest :app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a' '-Pandroid.injected.testOnly=false' -x lintVitalRelease` en verde (**82 suites, 566 pruebas, 0 fallos**); APK release arm64 (`Android/src/app/build/intermediates/apk/release/app-release.apk`, 576.493.205 B, MD5 `2771835793d456b02411af9516799d4f`, etiqueta `Nexo`, sin `testOnly`). Sin tocar `analisis/PRUEBAS.md` ni los submódulos. Falta confirmar en el Xiaomi la cabecera «NEXO» y el cajón.

### 2026-12-23 — «Muestreo» sin «(presets)» e «Hilos de lectura» en Rendimiento

- **Rama**: `desarrollo`.
- **Contexto**: tras probar el APK anterior, la tarjeta de Configuración se llamaba «Muestreo (presets)» y quería quedarse solo como «Muestreo»; además faltaba en «Rendimiento del motor» el ajuste de **hilos de lectura** (los que se usaban para el prefill y que sí existían en datos y motor). Se preguntó también si la caché en disco aplicaba a LiteRT-LM: se verificó en código que **no**, solo a GGUF (ver abajo), así que no se tocó.
- **Qué**:
  - **Tarjeta «Muestreo»** (`BoxSettingsScreen.kt`): título «Muestreo (presets)» → «Muestreo» y subtítulo «Temperatura, Min-P, XTC, DRY y ajustes guardados» (la pantalla interior no cambia).
  - **«Hilos de lectura»** (`EnginePerfDialog.kt`): campo numérico «Hilos de lectura (0 = igual que generación)» justo debajo de «Hilos» en la sección CPU; escribe `EnginePerfSettings.threadsBatch`, que ya se guardaba en `engine_perf` (`threads_batch`) y se pasaba a `SmolLM.EngineOptions.nThreadsBatch` (`ctx_params.n_threads_batch`).
  - **Presets de motor** (`EnginePreset.kt`, `EnginePerfSettings.kt`, `EnginePerfDialog.kt`, `BoxInferenceScreen.kt`, `EnginePresetTest.kt`): se añade `threadsBatch: Int? = null` a `EnginePreset` (JSON solo si está guardado, decodificación compatible con presets antiguos), `overriddenBy` lo aplica y lo guardan tanto «Nuevo» en Rendimiento como «Guardar motor» en Configuración de inferencia. Pruebas actualizadas con `threadsBatch` en ida/vuelta y aplicación parcial.
- **Caché en disco (sin cambios, aclaración)**: `kvCacheSystem`/`kvCacheChat` se implementan solo en el motor GGUF (`LlamaCppModelHelper` → `LlamaCppEngine.kvCache` → `SmolLM.saveKvChat` → nativo `smollm`/llama.cpp `LLMInference.cpp`). LiteRT-LM 0.18.1 no expone esa caché en disco: conserva la KV solo dentro de la `Conversation` viva (misma sesión) y `LiteRtSessionSync` evita recrearla; al reabrir la app no hay `.sys`/`.chat` que reutilizar. Por eso mostrar activas esas opciones con LiteRT no tendría efecto; queda pendiente tu decisión sobre moverlas a otra tarjeta o dejarlas junto a Rendimiento solo con GGUF.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/EnginePreset.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/EnginePerfSettings.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/EnginePerfDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxSettingsScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxInferenceScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/EnginePresetTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: dejar la tarjeta con el nombre pedido y recuperar el ajuste de hilos de lectura (prefill) que faltaba en la pantalla y en los presets.
- **Verificación**: `./gradlew :app:testDebugUnitTest :app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a' '-Pandroid.injected.testOnly=false' -x lintVitalRelease` en verde (**82 suites, 566 pruebas, 0 fallos**); APK release arm64 (`Android/src/app/build/intermediates/apk/release/app-release.apk`, 576.493.205 B, MD5 `cf8047f20c637d1ba43880a1e72f494b`, sin `testOnly`). Sin tocar `analisis/PRUEBAS.md` ni los submódulos. Falta confirmar en el Xiaomi la tarjeta «Muestreo» y el campo «Hilos de lectura».

### 2026-12-23 — Ajustes en pantalla completa, Configuración según motor, biometría en español y recomendados de audio

- **Rama**: `desarrollo`.
- **Contexto**: al revisar el APK en el Xiaomi: las mini-pantallas de Configuración (Voz, Muestreo, Rendimiento) eran diálogos incómodos; Muestreo y Rendimiento no se aplican a LiteRT-LM pero se mostraban igual; el ajuste de biometría salía en inglés y sin el estilo de tarjeta del resto; «Laboratorio de prompts» seguía en la parrilla de apps; y en «Voz a texto → Entender audio» los modelos recomendados no aparecían como instalados cuando el archivo se descargaba del catálogo.
- **Qué**:
  - **Mini-pantallas a pantalla completa** (`SamplerDialog.kt`, `EnginePerfDialog.kt`, `TtsSettingsDialog.kt`, `BoxSettingsScreen.kt`, `RoleplayScreens.kt`): `SamplerDialog`, `EnginePerfDialog` y `TtsSettingsDialog` pasan a `SamplerScreen(onBack)`, `EnginePerfScreen(onBack)` y `TtsSettingsScreen(onBack)` con `BoxScaffold` y columna desplazable. En Configuración sustituyen a los diálogos; Voz, Muestreo y Rendimiento se abren igual que las demás secciones y vuelven con la flecha. Muestreo y Rendimiento se guardan al momento (sin Guardar/Cancelar); Rendimiento conserva «Restablecer» y «Listo» como botones al final. Desde Roleplay se abren las mismas pantallas y al salir de ellas vuelve el panel de ajustes.
  - **Muestreo y Rendimiento solo con GGUF** (`Model.kt`, `BoxInferenceScreen.kt`, `BoxSettingsScreen.kt`, `GalleryNavGraph.kt`): se comparte `Model.isGguf()` (antes copia local en inferencia) y `GalleryNavGraph` calcula `activeModelIsGguf` con el primer modelo `LLM_CHAT` instalado (`RoleplaySettingsStore.defaultModel()` o el primero). Con un LiteRT-LM activo, Configuración oculta «Muestreo (presets)» y «Rendimiento del motor», igual que la visión en Inferencia; con GGUF se muestran.
  - **Biometría como tarjeta en español** (`SettingsDialog.kt`, `BiometricEncryptionManager.kt`): `BiometricEncryptionSection` usa `BoxActionCard` con icono de huella, título «Cifrado de la base de datos con biometría», subtítulo según estado y `Switch` en el extremo; debajo muestra el nivel de protección (`Protegido por StrongBox/TEE/…`). Diálogos, botones, errores («Autenticación fallida», «No se pudo activar/desactivar/preparar…») y los textos del `BiometricPrompt` pasan a español.
  - **Laboratorio de prompts oculto** (`BoxApps.kt`): `BoxAppRegistry.visible` oculta `PROMPT_LAB` junto a `IMAGE_GEN` (tareas y rutas siguen existiendo).
  - **Recomendados en «Entender audio»** (`ModelManagerViewModel.kt`, `Model.kt`): causa: `syncDownloadLinks()` creaba un `ImportedModel` con el archivo del catálogo en `__imports`, mientras el allowlist (`Gemma-4-E2B/E4B-it`) esperaba su propia ruta y no lo veía instalado. Ahora los archivos del allowlist detectados por nombre (sin distinguir mayúsculas) no generan `ImportedModel`; se marca instalado el modelo recomendado correspondiente (`markAllowlistFileInstalled`), se descartan registros importados obsoletos al sincronizar/cargar estado, `addImportedLlmModel` también marca instalado en vez de duplicar, e `isModelDownloaded` y `Model.getPath` resuelven el archivo en `external/__imports/`. Al borrar un modelo recomendado se elimina también su archivo de `__imports` y el registro importado obsoleto, y el enlace del catálogo vuelve a «sin descargar».
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/Model.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/security/BiometricEncryptionManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BoxApps.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxInferenceScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxSettingsScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/SettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/EnginePerfDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/SamplerDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: que los ajustes de Voz/Muestreo/Rendimiento aprovechen toda la pantalla y sean coherentes con el resto; no mostrar controles que no afectan al motor activo; homogeneizar la biometría en español como una tarjeta más; retirar temporalmente el laboratorio de prompts de la parrilla; y que los recomendados descargados del catálogo se detecten como instalados y no duplicados en «Entender audio».
- **Verificación**: `./gradlew :app:testDebugUnitTest` en verde (**82 suites, 566 pruebas, 0 fallos**); APK release arm64 compilado (`Android/src/app/build/intermediates/apk/release/app-release.apk`, 576.493.205 B, MD5 `2ca901266309b873bbb9d5891fa7396c`, sin `testOnly`). Sin tocar `analisis/PRUEBAS.md` ni los submódulos. Falta confirmar en el Xiaomi las tres pantallas a pantalla completa, el ocultado según motor, la tarjeta de biometría, la parrilla sin Laboratorio de prompts y «Entender audio» con el recomendado instalado.

### 2026-12-23 — Proyectores mmproj como tarjetas en Modelos, importación unificada y botón de inferencia redirigido

- **Rama**: `desarrollo`.
- **Contexto**: al probar el APK anterior, el gestor de proyectores `mmproj` con tarjeta-resumen y diálogo no encajaba con el resto de la app Modelos; además, «Añadir proyector de visión (mmproj)» en Configuración de inferencia importaba directamente en vez de llevar al gestor de modelos, y el botón `+` solo ofrecía importar modelo.
- **Qué**:
  - **Configuración de inferencia** (`BoxInferenceScreen.kt`, `GalleryNavGraph.kt`): «Añadir proyector de visión (mmproj)» ya no abre el selector de archivos; redirige a la app Modelos (`modelsRoute(startImport = true)`), igual que «Añadir modelo personalizado». Al volver, la pantalla relee los proyectores del disco y el activo. Se elimina el importador duplicado de inferencia y se conserva la selección entre «Sin visión» y los proyectores disponibles.
  - **Proyectores como tarjetas en Mis modelos** (`GlobalModelManager.kt`): desaparece la tarjeta «Gestionar proyectores de visión» y su diálogo (`MmprojManagerDialog.kt` eliminado). Cada proyector se muestra como una tarjeta similar a la de un modelo: nombre, tamaño con icono, papelera con confirmación y únicamente el botón **«Probar»** (sin «Editar»), que deja ese proyector como activo y abre la app **Visión**. La tarjeta indica «en uso» cuando es el proyector activo.
  - **Importación unificada con el botón `+`** (`GlobalModelManager.kt`): el diálogo inferior pasa a titularse «Importar» y ofrece las dos opciones: **«Importar modelo»** (`.gguf`, `.litertlm` o `.task`) e **«Importar proyector (mmproj)»** (`.gguf`). Al importar un proyector se copia a la carpeta de proyectores, se marca como activo y se avisa si el nombre no contiene `mmproj`.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxInferenceScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/MmprojManagerDialog.kt` (eliminado), `analisis/CAMBIOS.md`.
- **Por qué**: que la importación de proyectores viva solo en Modelos y se llegue a ella desde inferencia; que las tarjetas de `mmproj` tengan el mismo lenguaje visual que las de modelos; y que el botón `+` concentre la importación de modelos y proyectores en un solo sitio.
- **Verificación**: `./gradlew :app:testDebugUnitTest` en verde (**82 suites, 566 pruebas, 0 fallos**); APK release arm64 compilado (`Android/src/app/build/intermediates/apk/release/app-release.apk`, 576.493.205 B, MD5 `47ad79165e6027e54c8a4b9464b1bf8a`, sin `testOnly`). Sin tocar `analisis/PRUEBAS.md` ni los submódulos. Falta confirmar en el Xiaomi la redirección desde inferencia, las tarjetas de proyectores con «Probar» y las dos opciones del botón `+`.

### 2026-12-23 — Configuración de inferencia redirigida y gestor de mmproj en Modelos

- **Rama**: `desarrollo`.
- **Contexto**: al revisar la pantalla de Configuración de inferencia se detectó que «Descargar de Hugging Face» se saltaba el catálogo de recomendados, que la sección de visión aparecía también para modelos LiteRT-LM (que ya llevan la visión integrada) y que la importación/selección de proyectores `mmproj` solo existía en Configuración de inferencia, Rendimiento y la app Visión, no en el gestor de modelos.
- **Qué**:
  - **Botones de Configuración de inferencia** (`BoxInferenceScreen.kt`, `GalleryNavGraph.kt`): «Descargar de Hugging Face» pasa a llamarse «Descargar modelos» y abre la pestaña **Catálogo** de la app Modelos (`modelsRoute(tab = MODELS_TAB_CATALOG)`), donde están los recomendados con ajuste a RAM y el buscador de Hugging Face. «Añadir modelo personalizado» sigue abriendo la importación local (`startImport = true`).
  - **Sección de visión solo para GGUF** (`BoxInferenceScreen.kt`): el bloque «Visión LLM» se muestra únicamente cuando el modelo seleccionado es GGUF (se oculta en LiteRT-LM); se renombra a «Añadir proyector de visión (mmproj)», se explica que debe coincidir en familia y tamaño, se avisa si el archivo importado no contiene «mmproj» en el nombre y se indica que también se gestionan en Modelos.
  - **Gestor de mmproj en Modelos → Mis modelos** (`GlobalModelManager.kt`, `MmprojManagerDialog.kt`): nueva tarjeta «Gestionar proyectores de visión» con el número de proyectores disponibles y el activo. Abre un diálogo donde se elige «Sin visión» o un proyector, se importa un `.gguf` local (aviso si el nombre no lleva `mmproj`), se borra con confirmación (si era el activo, se deselecciona) y se puede saltar a buscar proyectores en Hugging Face.
  - **Borrado desde el gestor** (`ModelManagerViewModel.kt`): se expone `deleteMmproj(fileName)` reutilizando el borrado existente que además devuelve el enlace del catálogo a «sin descargar» si correspondía.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxInferenceScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/MmprojManagerDialog.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: que conseguir modelos desde Configuración de inferencia lleve al catálogo con recomendados en vez de saltárselo; evitar mostrar visión en motores que no la necesitan; y centralizar en el gestor de modelos la importación, elección y borrado de proyectores de visión sueltos.
- **Verificación**: `./gradlew :app:testDebugUnitTest` en verde (**82 suites, 566 pruebas, 0 fallos**); APK release arm64 compilado (`Android/src/app/build/intermediates/apk/release/app-release.apk`, 576.509.589 B, MD5 `f75070396ef596b366424dc7477d3858`, sin `testOnly`). Sin tocar `analisis/PRUEBAS.md` ni los submódulos. Falta confirmar en el Xiaomi la redirección al catálogo, la sección de visión solo en GGUF y el gestor de mmproj en Modelos.

### 2026-12-23 — Paginación centrada, personajes paginados, orden del catálogo, Mobile Actions oculto e historial en tres líneas

- **Rama**: `desarrollo`.
- **Contexto**: tras probar el APK en el Xiaomi: la página activa de la tienda quedaba a la izquierda al abrir; la biblioteca de personajes crecía como lista infinita al importar muchos; el orden de recomendados debía empezar por E4B LiteRT-LM, E2B LiteRT-LM, E4B GGUF y E2B GGUF; Mobile Actions todavía no se integra; y en el historial el modelo/mensajes se partían feo al lado del título.
- **Qué**:
  - **Paginación centrada** (`StorePager.kt`, `PaginationBar.kt`, `CharacterStoreScreen.kt`): la ventana de páginas es siempre de 7 huecos con la página actual en el índice central; los huecos fuera de rango quedan vacíos y los números se desplazan de uno en uno alrededor del botón verde. Se extrae la barra a `PaginationBar` para compartirla entre tienda y personajes.
  - **Biblioteca de personajes paginada** (`CharacterLibrary.kt`): la cuadrícula de personajes propios muestra 8 por página con la misma barra centrada al final (y oculta si solo hay una página); al buscar, cambiar de etiqueta/grupo o borrar personajes se ajusta o vuelve a la página 1.
  - **Recomendados del catálogo** (`DownloadLinkCatalog.kt`): se mueven Gemma 4 E2B LiteRT-LM y E2B GGUF a Recomendados y se ordenan como E4B LiteRT-LM, E2B LiteRT-LM, E4B GGUF y E2B GGUF, manteniendo el resto de secciones igual; se sube `VERSION` a 4 para refrescar el catálogo guardado.
  - **Mobile Actions oculto** (`ModelEditDialog.kt`): se esconde el interruptor de Mobile Actions en «Editar modelo» conservando internamente su valor al guardar.
  - **Historial** (`ChatHistoryScreen.kt`): título (nombre automático del chat o nombre del personaje), debajo el modelo usado en una sola línea con elipsis, debajo la cantidad de mensajes y luego la fecha, sin el `·` que partía «mensajes».
  - **Pruebas** (`StorePagerTest.kt`, `DownloadLinkTest.kt`): expectativas de la ventana centrada y del orden de recomendados.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/store/StorePager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/PaginationBar.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterLibrary.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkCatalog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelEditDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/ChatHistoryScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/store/StorePagerTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: que el botón verde permanezca siempre centrado y sea fácil recorrer páginas; evitar el scroll infinito de personajes; dejar el catálogo en el orden pedido; quitar por ahora una opción de edición que no se usa; y que la metadata del historial se lea ordenada sin cortes raros.
- **Verificación**: `./gradlew :app:testDebugUnitTest` en verde (**82 suites, 566 pruebas, 0 fallos**); APK release arm64 compilado (`Android/src/app/build/intermediates/apk/release/app-release.apk`, 576.460.437 B, MD5 `0cc2d4d40b8d2b0cddd936452e8e2110`, sin `testOnly`). Sin tocar `analisis/PRUEBAS.md` ni los submódulos. Falta confirmar en el Xiaomi la paginación centrada, la paginación de personajes, el orden de recomendados, el diálogo de edición sin Mobile Actions y el historial.

### 2026-12-22 — Voces por motor, nombres MediaPipe, paginación de tienda, historial y atrás en apps

- **Rama**: `desarrollo`.
- **Contexto**: pruebas en el Xiaomi detectaron varios restos de UX: voces de motores distintos mezcladas en la biblioteca de Voice Studio, una voz lateral MediaPipe llamada `Tañita` mostrada como `ta_ita`, la barra de páginas de la tienda descentrada/partida en dos líneas, los dos interruptores de lectura automática sin efecto en «Texto a voz», una animación de ventana encogiéndose al volver atrás con el botón del teléfono y el historial con `message s` y sin carátulas.
- **Qué**:
  - **Bloqueo por motor TTS** (`VoiceLibrary.kt`, `VoiceStudioScreen.kt`, `TtsManager.kt`, `TtsSettingsDialog.kt`): nueva comprobación `VoiceLibrary.modelType`/`compatibleWith`; en Voice Studio > Biblioteca las voces no WAV de otro motor quedan bloqueadas para «Probar voz» y «Predeterminar» con un aviso que indica qué modelo activar, y la importación de estilos Supertonic exige un modelo Supertonic completo (igual que Kokoro y MediaPipe). `TtsManager.resolveInputs` rechaza una prueba explícita (`speakAs`) de una voz que no corresponde al motor activo en vez de reproducir en silencio la voz por defecto. En la ficha del personaje, la voz MediaPipe muestra su nombre legible en vez del id.
  - **Nombre visible de voces MediaPipe laterales** (`MediaPipePocketModelFiles.kt`, `VoiceStore.kt`): `voiceIdFromName` normaliza tildes/ñ a un id ASCII seguro (`Tañita` → `tanita`, `Héctor` → `hector`); el nombre legible se guarda aparte en `<modelo>/voices/names.txt` (no lo lee el motor) y se muestra como `Tañita · lateral`. `VoiceStore.all()` rellena ese nombre para voces ya importadas y al borrar una voz se elimina también su entrada.
  - **Tienda de personajes** (`StorePager.kt`, `CharacterStoreScreen.kt`): con total conocido y más de 7 páginas la ventana de paginación devuelve siempre 7 elementos (1–5…última, o 1…actual±1…última, o 1…últimas 5), de modo que la barra mide igual en todas las páginas; la `PageBar` pasa de `FlowRow` a una `Row` compacta centrada (huecos de 34 dp, flechas de 36 dp) que cabe en una línea en pantallas estrechas. Tocar el número de la página actual sigue abriendo el diálogo de texto para saltar a otra página.
  - **«Texto a voz»** (`TtsSettingsDialog.kt`, `TtsAppScreen.kt`): se comprueba que «Hablar mientras se escribe» y «Leer cada respuesta automáticamente» son ajustes de chat/roleplay y no tenían efecto en la app de solo texto; se ocultan ahí con una nota que lo explica y se mantienen en Personajes y Chat libre.
  - **Botón atrás del teléfono** (`AndroidManifest.xml`, `BoxHomeScreen.kt`): se desactiva el predictive back del sistema (`android:enableOnBackInvokedCallback="false"`) para evitar que en Android 16 el botón atrás cierre la Activity desde una mini-app con la animación de ventana encogiéndose, y `BoxScaffold` añade `BackHandler { onBack() }` para que todas las mini-apps vuelvan siempre a la pantalla anterior.
  - **Historial** (`ChatHistoryScreen.kt`, `ChatHistoryViewModel.kt`, `ChatRepository.kt`): pantalla traducida al español; el contador usa `Sin mensajes` / `1 mensaje` / `N mensajes`; se observan los personajes de Room y cada tarjeta muestra la carátula del personaje (avatar PNG reducido con `BitmapFactory`, o su inicial si no tiene) y su nombre. Pruebas nuevas/actualizadas en `StorePagerTest.kt` y `VoiceImportTest.kt`.
- **Archivos**: `Android/src/app/src/main/AndroidManifest.xml`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/ChatRepository.kt`, `.../store/StorePager.kt`, `.../tts/MediaPipePocketModelFiles.kt`, `.../tts/TtsManager.kt`, `.../tts/VoiceLibrary.kt`, `.../tts/VoiceStore.kt`, `.../ui/apps/CharacterStoreScreen.kt`, `.../ui/apps/TtsAppScreen.kt`, `.../ui/apps/VoiceStudioScreen.kt`, `.../ui/home/BoxHomeScreen.kt`, `.../ui/home/ChatHistoryScreen.kt`, `.../ui/home/ChatHistoryViewModel.kt`, `.../ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/store/StorePagerTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceImportTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: impedir que una voz de otro motor parezca funcionar o se asigne por error; conservar nombres con tildes/ñ; que la paginación no se mueva ni se parta; quitar controles sin efecto en la app de texto; evitar cierres/animaciones raras al volver atrás; y hacer el historial legible en español con las caras de los personajes.
- **Verificación**: `./gradlew :app:testDebugUnitTest` en verde (**82 suites, 566 pruebas, 0 fallos**); APK release arm64 compilado (`Android/src/app/build/intermediates/apk/release/app-release.apk`, 576.460.437 B, MD5 `cad8fcc88a12a10d2df75beac11ba2be`, sin `testOnly`, `enableOnBackInvokedCallback=false`). Sin tocar `analisis/PRUEBAS.md` ni los submódulos. Falta confirmar en el Xiaomi el retroceso desde las apps, los avatares/contador del historial, la voz `Tañita` y la paginación en dispositivo.

### 2026-12-22 — Kokoro: importación de mezclas de voces existentes (no clona WAV)

- **Rama**: `desarrollo`.
- **Contexto**: el usuario preguntó si se podían añadir/clonar voces en Kokoro y pidió añadir la importación dejando claro que Kokoro no clona sino que mezcla voces ya existentes.
- **Qué**:
  - **Mezcla pura** (`KokoroVoiceMix.kt`): nuevo formato JSON de mezcla `{"name":"Dora suave","voices":{"ef_dora":0.7,"em_alex":0.3}}` (también acepta `sid` numérico). Valida que las voces existan en el modelo activo, que los pesos sean positivos y que todas sean del mismo idioma; normaliza los pesos y calcula el vector de estilo de 522.240 B (510×256 float32) a partir del `voices.bin` base. Nunca usa un WAV de referencia ni un encoder de clonación.
  - **Biblioteca y motor** (`VoiceLibrary.kt`, `VoiceStore.kt`, `TtsVoiceRef.kt`, `KokoroCustomVoices.kt`, `TtsManager.kt`): nueva referencia `kokoro_file:<lang>|<ruta>`, motor `Voice.ENGINE_KOKORO` («Kokoro (mezcla de voces existentes)»), guardado en `files/tts/voices/kokoro/<id>.bin`. `KokoroCustomVoices.ensureMerged` construye un `voices.bin` derivado (voces oficiales del modelo + mezclas propias al final, con firma para no reescribir si no cambia) sin tocar el `voices.bin` original; `TtsManager` lo usa para el motor Kokoro y resuelve el `sid` de la mezcla.
  - **UI** (`VoiceStudioScreen.kt`, `TtsSettingsDialog.kt`, `TtsAppScreen.kt`): nueva sección «Kokoro · mezcla de voces (NO clona)» en Voice Studio > Importar con botón para elegir el JSON, explicación del formato y nota explícita de que no clona voces; las mezclas se listan como «Mezclas propias (no clonan; mezclan voces Kokoro)» en ajustes y voz de personaje, se pueden probar/escoger/predeterminar y se muestran en «Texto a voz»; al borrarlas se elimina el vector y se invalida el motor.
  - **Pruebas** (`KokoroVoiceMixTest.kt`): parseo/normalización, rechazo de voces desconocidas/otro idioma/pesos inválidos, mezcla lineal, lectura por `sid`, referencia `kokoro_file` y concatenación base+mezclas.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/KokoroVoiceMix.kt` (nuevo), `.../tts/KokoroCustomVoices.kt` (nuevo), `.../tts/VoiceLibrary.kt`, `.../tts/VoiceStore.kt`, `.../tts/TtsVoiceRef.kt`, `.../tts/KokoroModelFiles.kt`, `.../tts/SherpaKokoroEngine.kt`, `.../tts/TtsManager.kt`, `.../ui/apps/VoiceStudioScreen.kt`, `.../ui/roleplay/TtsSettingsDialog.kt`, `.../ui/apps/TtsAppScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/KokoroVoiceMixTest.kt` (nuevo), `analisis/CAMBIOS.md`.
- **Por qué**: permitir voces Kokoro personalizadas sin prometer clonación inexistente: se combinan voces oficiales del modelo para obtener timbres nuevos y se importan/protegen como cualquier otra voz de la biblioteca.
- **Verificación**: `:app:testDebugUnitTest` en verde (**82 suites, 565 pruebas, 0 fallos**) y APK release arm64 compilado e instalado en el Motorola. Pendiente probar en Xiaomi la importación de una mezcla y escucharla.

### 2026-12-22 — Llamada: al reanudar tras una pausa ya no espera otra frase; reproduce cada frase en cuanto está lista

- **Rama**: `desarrollo`.
- **Contexto**: en el log `box-log-20261222-132236.txt` se veía que, tras el arranque adaptativo, una pausa por colchón bajo tardaba mucho en reanudar: MediaPipe esperaba ~3 s de más con la frase 3 ya sintetizada y Supertonic hasta 22 s, porque `PreRollPolicy.shouldResume` exigía `synthInProgress` y el colchón predictivo de la frase siguiente (y si el productor estaba esperando texto del LLM, directamente no reanudaba). El usuario lo percibía como que esperaba a la 4.ª frase para empezar a decir la 3.ª; pasaba igual en Kokoro y Pocket Sherpa.
- **Qué**:
  - **Reanudación simple** (`PreRollPolicy.kt`): el colchón adaptativo predictivo queda solo para el **arranque inicial**; tras una pausa, `shouldResume` vuelve a ser `queuedAudioMs >= RESUME_BUFFER_MS` (1500 ms) o `producerDone`, sin exigir que haya una síntesis en curso ni esperar el colchón de la frase siguiente. En cuanto llega una frase a la cola se reanuda la reproducción.
  - **Pruebas** (`PreRollPolicyTest.kt`): verifica que con 11 s en cola reanuda aunque el productor espere al LLM o esté sintetizando la frase siguiente, y que no reanuda con menos de 1500 ms.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PreRollPolicy.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/PreRollPolicyTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: mantener el arranque natural y adaptativo, pero una vez que la voz ya empezó, no volver a acumular frases de más que alarguen las pausas; que el reproductor siga cada frase individualmente y evitar el tartamudeo con la pausa mínima necesaria.
- **Verificación**: `:app:testDebugUnitTest` en verde (**81 suites, 558 pruebas, 0 fallos**) y APK release arm64 compilado e instalado en el Motorola.

### 2026-12-22 — Llamada: colchón adaptativo predictivo según RTF real (1 a 2 frases) y logs de diagnóstico

- **Rama**: `desarrollo`.
- **Contexto**: se había puesto un colchón fijo de 2 frases completas en los cuatro motores TTS, lo que daba naturalidad pero sumaba la espera de la segunda frase incluso en motores rápidos. El usuario pidió mantener la naturalidad prioritaria pero recuperar velocidad cuando el motor lo permita, acercándose a ~1,25–1,5 frases.
- **Qué**:
  - **Nueva política pura** (`PreRollPolicy.kt`, `PreRollPolicyTest.kt`): `shouldStart`/`shouldResume` calculan cuánto audio hace falta según el tiempo real de síntesis (`SynthTiming`: media móvil de ms/carácter, tiempo estimado de la frase en curso y tiempo restante; margen de seguridad 20 % + 250 ms). Arranca con **1 frase** si la segunda ya se está sintetizando y el audio de la primera cubre el tiempo restante; si no, espera a la **2.ª frase** (tope `MAX_CHUNKS = 2`) o a `producerDone`. Si el productor sigue esperando texto del LLM (`synthInProgress = false`) no arranca con una sola frase para no exponerse a un hueco por la escritura del modelo. Al reanudar tras una pausa aplica el mismo criterio con mínimo `RESUME_BUFFER_MS = 1500 ms`.
  - **Integración** (`TtsManager.kt`): el productor llama a `SynthTiming.onStart/onDone` por frase; `playBlocks` usa `PreRollPolicy.shouldStart/shouldResume` en vez de `preRollChunks = 2` fijo; se mantienen los mínimos de audio por motor (Pocket 1500, Kokoro 1500, Supertonic 2400, MediaPipe 1500 ms). Los motores rápidos arrancan con una frase; los lentos esperan solo lo necesario.
  - **Logs para pruebas**: el log por trozo añade `RTF x.xx`; el arranque registra `Voz: arranque con N frase(s), X ms de audio (mín. …, próximo estimado … ms)`; las pausas y reanudaciones por colchón bajo se registran una a una (`Voz: pausa por colchón bajo`, `Voz: reanuda con X ms de colchón`).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PreRollPolicy.kt`, `.../tts/TtsManager.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/PreRollPolicyTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: equilibrar naturalidad y velocidad usando el comportamiento real de cada motor sin cortar frases ni provocar tartamudeo.
- **Verificación**: `:app:testDebugUnitTest` en verde (**81 suites, 558 pruebas, 0 fallos**) y APK release arm64 compilado e instalado en el Motorola. Pendiente la escucha real y revisión de log en el Xiaomi con cada motor (ver indicaciones de prueba).

### 2026-12-22 — Llamada: colchón de dos frases completas y frases enteras en todos los motores TTS

- **Rama**: `desarrollo`.
- **Contexto**: el colchón de dos frases completas (`PRE_ROLL_CHUNKS = 2`) y el troceado solo por frases (`sentenceOnly`) se habían aplicado a MediaPipe, Pocket y Supertonic, pero Kokoro seguía cortando cada 80 caracteres por comas/espacios y no tenía colchón de arranque; además Pocket arrancaba con 1,2 s y Kokoro con 0 ms. El usuario pidió priorizar naturalidad sobre velocidad en modo llamada para todos los motores y evitar el tartamudeo igual que con MediaPipe.
- **Qué**:
  - **Mismo troceado para todos** (`TtsManager.kt`, `SpeechStreamer.kt`): `sentenceOnly = true`, `holdTinyFirst = true` y `liveWindowFor = 220` también para Kokoro (antes 80 y cortes por cláusula); Pocket, Supertonic y MediaPipe lo mantienen. Se actualizan los comentarios de `SpeechStreamer`.
  - **Colchón de dos frases para todos** (`TtsManager.kt`): `preRollChunks = PRE_ROLL_CHUNKS = 2` en los cuatro motores (Pocket, Kokoro, Supertonic y MediaPipe), así el reproductor no arranca hasta tener dos frases completas (o `producerDone`); mientras suena la primera se sintetiza la siguiente. Mínimos de audio: Pocket 1200→1500 ms, Kokoro 0→1500 ms, MediaPipe 1500 ms y Supertonic 2400 ms.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `.../data/characters/SpeechStreamer.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: eliminar tartamudeo y cambios de entonación entre cláusulas en todos los motores de llamada, aceptando un poco más de latencia inicial a cambio de naturalidad.
- **Verificación**: `:app:testDebugUnitTest` en verde (**80 suites, 553 pruebas, 0 fallos**) y APK release arm64 compilado e instalado en el Motorola.

### 2026-12-22 — Llamada: barge-in continuo también con Whisper y Parakeet

- **Rama**: `desarrollo`.
- **Contexto**: el micrófono continuo sin soltar `AudioRecord` solo estaba en el ASR streaming de sherpa; Whisper tenía el aviso temprano `onSpeechStarted` pero cerraba el micrófono al terminar cada turno (y mientras transcribía), y Parakeet ni siquiera emitía el aviso de voz temprana, así que en modo llamada no se podía interrumpir al personaje al empezar a hablar.
- **Qué**:
  - **Captura continua + transcripción desacoplada** (`WhisperTurnDictation.kt`, `SherpaOfflineDictation.kt`): nuevo modo `continuo` (lo activa Modo llamada con `autoSend && bargeIn`) que mantiene `AudioRecord` abierto; cada frase se copia a una cola y se transcribe en un hilo único aparte (`nexo-whisper-tx` / `nexo-parakeet-tx`), mientras la captura sigue escuchando. Los segmentos se cortan con `SpeechGate` (silencio de cola 1,4 s) y se reinicia la ventana sin cerrar el micrófono.
  - **Barge-in temprano** (`WhisperTurnDictation.kt`, `SherpaOfflineDictation.kt`, `HandsFreeButton.kt`): ambos motores emiten `onSpeechStarted(aecActiva, nivel)` tras ~400 ms de voz sostenida; `HandsFreeButton` marca `riesgoEco` y avisa a `VoiceProOverlay` para cortar generación/TTS al instante, con la misma cancelación de turnos de la llamada. Parakeet ahora también pasa `onAmplitude` y `onSpeechStarted`.
  - **Listeners actualizables / ViewModels** (`WhisperDictationViewModel.kt`, `SherpaOfflineDictationViewModel.kt`, `WhisperTurnDictation.kt`, `SherpaOfflineDictation.kt`): si el motor continuo ya está escuchando, un nuevo `iniciar()` solo actualiza los callbacks (no cierra ni reabre el micrófono). Whisper reutiliza una única instancia de `WhisperTurnDictation` y libera su ejecutor al salir; Parakeet mantiene el mismo modelo y libera la cola de transcripción al cerrar.
  - **Dictado normal intacto**: con `continuo = false` (app «Voz a texto» y dictado al campo del chat) se conserva el comportamiento por turnos de siempre, con micrófono cerrado tras cada frase.
  - **Errores vacíos en continuo**: «No se entendió nada…» en un segmento no detiene el micrófono; se ignora y se sigue escuchando.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperTurnDictation.kt`, `.../asr/WhisperDictationViewModel.kt`, `.../asr/SherpaOfflineDictation.kt`, `.../asr/SherpaOfflineDictationViewModel.kt`, `.../ui/common/chat/HandsFreeButton.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: el modo llamada debe permitir interrumpir al personaje con la voz con cualquier ASR local, no solo con el streaming.
- **Verificación**: `:app:testDebugUnitTest` en verde (**80 suites, 553 pruebas, 0 fallos**) y APK release arm64 compilado. En el Motorola no hay modelos Whisper/Parakeet descargados, así que la prueba de audio real con esos dos motores queda pendiente en el Xiaomi.

### 2026-12-21 — Llamada: interrumpir por texto ya no deja watchdog zombie ni bloquea la voz nueva

- **Rama**: `desarrollo`.
- **Contexto**: en `box-log-20261221-221028.txt`, al enviar un mensaje de texto mientras el personaje hablaba (22:09:14) se cortaba la respuesta anterior, pero la nueva respuesta no llegaba a sonar y se cortaba a mitad: MediaPipe seguía sintetizando la frase vieja hasta 22:09:34 (el `executor` de `TtsManager` es de un solo hilo y `synthesize()` bloqueaba sin atender la cancelación), el TTS nuevo quedaba encolado detrás y a las 22:09:40 un watchdog de llamada de 25 s cortaba la respuesta nueva; luego otro watchdog repetía el corte a las 22:10:05. Causa: `stopResponse` no invalidaba el watchdog local de la generación anterior, y en `LlamaCppEngine` el callback `onCancelled` se lanzaba con `withContext(Dispatchers.Main)` dentro de una corrutina ya cancelada, por lo que nunca llegaba al ViewModel (que dejaba `callFinished` a false).
- **Qué**:
  - **Turnos por modelo** (`CallTurnTracker.kt` nuevo, `LlmChatViewModel.kt`): `generateResponse` asigna un id de turno; `stopResponse` lo invalida; el watchdog, `resultListener`, `cleanUpListener`, `errorListener` y el arranque de inferencia comprueban que el turno siga activo. Un watchdog/callback de una respuesta interrumpida ya no puede cortar ni ensuciar la siguiente.
  - **Callbacks de cancelación GGUF** (`LlamaCppEngine.kt`): el callback final (`onCancelled`/`onComplete`) se entrega con `Dispatchers.Main + NonCancellable`, así el ViewModel siempre cierra `callFinished`/estado aunque el Job haya sido cancelado.
  - **Cancelación real del TTS** (`MediaPipePocketEngine.kt`, `TtsManager.kt`): nuevo `cancel()` que llama a `TextToSpeech.cancel()` (lock-free) y marca la síntesis como cancelada; `stopPlayback()` lo invoca al cortar/interrumpir; `generate()` ignora resultados de una síntesis cancelada. El `launchJob` ya no muestra toast de error si la excepción es por cancelación (`generation != myGen`).
  - **Pruebas** (`CallTurnTrackerTest.kt` nuevo): verifica que un turno nuevo invalida al anterior y que cancelar impide que watchdogs viejos actúen.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CallTurnTracker.kt`, `.../ui/llmchat/LlmChatViewModel.kt`, `.../engine/LlamaCppEngine.kt`, `.../tts/MediaPipePocketEngine.kt`, `.../tts/TtsManager.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/CallTurnTrackerTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: al interrumpir con texto, la respuesta nueva debe empezar a sonar de inmediato y nada de la generación anterior debe cortarla.
- **Verificación**: `:app:testDebugUnitTest` en verde (**80 suites, 553 pruebas, 0 fallos**); test de instrumentación en Motorola one fusion (Android 11): cancelar una síntesis MediaPipe en curso la aborta en menos de 4 s y el motor vuelve a sintetizar en el turno siguiente (**1 test, 0 fallos**).

### 2026-12-21 — Pocket MediaPipe: alba fallaba en el bundle español y voces por modelo corregidas en todos los bundles

- **Rama**: `desarrollo`.
- **Contexto**: al seleccionar la voz `alba` con el modelo español, la app mostraba «Voz: java.util.concurrent.ExecutionException: java.lang.IllegalStateException: Pocket MediaPipe falló al sintetizar: PocketTTS voice 'alba' belongs to language 'en', which does not match requested language 'es'» (log `box-log-20261221-193232.txt`, 17:45:04). La tabla de `MediaPipePocketModelFiles` se había basado en la tabla del README, que anuncia `alba` en todos los bundles, pero MediaPipe 1.5.0 (`listVoices()`) solo trae la voz por defecto en cada bundle de un idioma: español `lola`, francés `estelle`, alemán `juergen`, portugués `rafael`, italiano `giovanni`, neerlandés `daan`; `alba` pertenece al inglés. El motor también creaba `TextToSpeechOptions` con `defaultVoiceId="lola"`/`defaultLocale="es-ES"` fijos para cualquier modelo.
- **Qué**:
  - **Tabla real por modelo** (`MediaPipePocketModelFiles.kt`): inglés conserva sus 8 voces (`alba`, `marius`, `javert`, `jean`, `fantine`, `cosette`, `eponine`, `azelma`); español, francés, alemán, portugués, italiano y neerlandés solo ofrecen su voz por defecto; el multilingüe `pocket_tts_int8.litertlm` conserva las 14 voces. Nueva `resolve()` que cae a la voz por defecto del bundle si el id guardado es de otro idioma/modelo.
  - **Motor** (`MediaPipePocketEngine.kt`): guarda las voces reales de `listVoices()`; en cada síntesis valida la voz contra ese mapa o contra `voices/<id>.bin` y, si no existe, usa la voz por defecto del bundle en vez de fallar; usa el locale real de la voz integrada; desenvuelve `ExecutionException` para mostrar un aviso corto y deja el detalle nativo en el log; al expirar el timeout recrea el hilo auxiliar en vez de dejarlo apagado; `release()` siempre cierra el ejecutor.
  - **Carga por modelo** (`TtsManager.kt`): pasa a `MediaPipePocketEngine` la voz y locale por defecto del `.litertlm` (lola/alba/estelle…) en vez de `lola`/`es-ES` fijos; registra en log si una voz guardada no está en el modelo y se usa la de respaldo.
  - **UI** (`TtsSettingsDialog.kt`, `VoiceStudioScreen.kt`, `TtsModelDownloadDialog.kt`, `TtsVoiceRef.kt`): textos sin prometer `alba` en todos los bundles; la prueba de voz MediaPipe usa la frase del idioma de la voz seleccionada (útil en el multilingüe).
  - **Pruebas** (`VoiceImportTest.kt`): comprueba las voces reales de los 8 bundles, que `alba` no se ofrece en español/francés/alemán/portugués/italiano/neerlandés y que `resolve()` cae a la voz por defecto.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/MediaPipePocketModelFiles.kt`, `.../tts/MediaPipePocketEngine.kt`, `.../tts/TtsManager.kt`, `.../tts/TtsVoiceRef.kt`, `.../ui/roleplay/TtsSettingsDialog.kt`, `.../ui/roleplay/TtsModelDownloadDialog.kt`, `.../ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceImportTest.kt`, `analisis/PLAN_VOCES_CLONADAS.md`, `analisis/CAMBIOS.md`.
- **Por qué**: cualquier voz ofrecida en ajustes debe sintetizar; no debe quedar una voz de otro idioma seleccionable ni un error nativo largo en el aviso.
- **Verificación**: `listVoices()` y síntesis de las 42 voces en los 8 bundles oficiales en host (es: lola; en: 8; fr/de/pt/it/nl: 1 cada uno; multilingüe: 14); `:app:testDebugUnitTest` en verde (**79 suites, 551 pruebas, 0 fallos**); test de instrumentación en Motorola one fusion (Android 11) con los bundles es/en/fr/de/pt/it/nl (todas sus voces) y multilingüe (lola + respaldo): **1 test, 0 fallos** (el multilingüe con los 7 idiomas a la vez no cabe en los 4 GB del Motorola; en host sí se probaron sus 14 voces).

### 2026-12-21 — Llamada: MediaPipe por frases completas y colchón de dos frases para evitar el tartamudeo

- **Rama**: `desarrollo`.
- **Contexto**: en el log `box-log-20261221-193232.txt`, con MediaPipe troceado por cláusulas y 5 s de pre-roll seguían apareciendo pausas de ~0,2-0,7 s entre frases (`Voz: 2 pausas por colchón bajo`) y cambios de entonación en cada cláusula; el usuario pidió volver a frases completas hasta el punto y empezar a hablar cuando haya al menos dos frases listas, para que mientras suena la primera se siga sintetizando la siguiente.
- **Qué**:
  - **Frases completas** (`TtsManager.kt`, `SpeechStreamer.kt`): MediaPipe vuelve a `sentenceOnly = true` (ventana 220) como Pocket y Supertonic; ya no parte por comas/cláusulas.
  - **Colchón de 2 frases** (`TtsManager.kt`): nuevo contador `chunksReady`; `playBlocks` espera a tener `MEDIAPIPE_PRE_ROLL_CHUNKS = 2` frases completas y al menos 1500 ms de audio listos (o a que el productor termine si la respuesta es de una sola frase) antes de arrancar. `RESUME_BUFFER_MS` sigue en 1500 ms.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `.../data/characters/SpeechStreamer.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: priorizar la naturalidad y eliminar el tartamudeo entre cláusulas manteniendo un colchón estable de dos frases completas; el modelo de llamada ya responde en un párrafo corto de 2-4 frases, así que esperar dos frases no retrasa tanto.
- **Verificación**: `:app:testDebugUnitTest` en verde (**79 suites, 550 pruebas, 0 fallos**) y APK release arm64 generado.

### 2026-12-21 — Prompt de llamada: sigue el idioma del usuario, resume todos los pasos y sin tope de caracteres

- **Rama**: `desarrollo`.
- **Contexto**: el prompt de llamada pedía responder en español fijo y, si había varios pasos, dar solo el primero. El usuario quería que el idioma alternara con el que habla él, que se resumieran todos los pasos y se preguntara por cuál empezar, y que el estilo de llamada lo marque el prompt en vez de un tope fijo de longitud.
- **Qué**:
  - **Prompt** (`CallMode.kt`): «Responde en el mismo idioma en el que te habla el usuario (si te habla en inglés, en inglés; si en español, en español)…», estilo natural/conversacional sin discursos ni textos largos; con varios pasos: breve resumen de todos y la pregunta final pregunta por cuál empezamos; números/unidades en el idioma de la conversación.
  - **Sin tope** (`CallMode.kt`, `CallGuard.kt`): `MAX_RESPONSE_TOKENS = 0` (ya lo estaba) y `MAX_RESPONSE_CHARS = 0`; `exceedsLimit`/`shouldCutForLimit`/`trimToLimit` tratan `maxChars <= 0` como sin tope. Se mantiene el guardarraíl anti-bucle y los topes siguen disponibles cuando se pasa un `maxChars` explícito.
  - **Pruebas** (`CallGuardTest.kt`): verifica idioma dinámico, resumen de pasos, ausencia de «Responde en español» y tope 0 de tokens/caracteres.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CallMode.kt`, `.../data/characters/CallGuard.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/CallGuardTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: llamada más natural en cualquier idioma, respuestas informativas completas sin cortes por longitud y control del estilo por el prompt.
- **Verificación**: `:app:testDebugUnitTest` en verde (**79 suites, 550 pruebas, 0 fallos**) y APK release arm64 generado.

### 2026-12-20 — Llamada: latido de fondo siempre visible, más colchón en MediaPipe y respuestas sin tope de tokens

- **Rama**: `desarrollo`.
- **Contexto**: en el log `box-log-20261220-223650.txt` el visualizador quedaba recto en los silencios de micrófono y antes de que arrancara el TTS (el latido solo existía en `thinking`); MediaPipe tenía dos pausas por colchón bajo, la primera de ~6,3 s (22:30:25→32:37), porque con 1,8 s de pre-roll el tercer trozo aún se estaba sintetizando; y las respuestas de llamada seguían limitadas a 160 tokens aunque el modelo terminó por EOG en 36-92 tokens, dando explicaciones poco precisas.
- **Qué**:
  - **Visualizador** (`VoiceVisualizer.kt`): el latido de fondo ahora está siempre activo y muy suave (`0,15 ± 0,06`, 0,09-0,21) y se superpone a la energía real (`smooth + (1 - smooth) * breath`); en silencio respira sin quedar recto y cuando hablan micrófono o TTS manda la voz.
  - **Colchón MediaPipe** (`TtsManager.kt`): `MEDIAPIPE_PRE_ROLL_MS` 1800→5000 ms y `RESUME_BUFFER_MS` 1000→1500 ms para que el reproductor tenga cola suficiente antes de arrancar y no se corten las frases (el `producerDone` libera antes si la respuesta es corta).
  - **Sin tope de tokens en llamada** (`CallMode.kt`, `CallGuard.kt`, `CallGuardTest.kt`): `MAX_RESPONSE_TOKENS` 160→**0** (sin tope; no se envía `max_response_tokens` al motor GGUF), `MAX_RESPONSE_CHARS` 520→**1000** como único guardarraíl de longitud junto al anti-bucle; el prompt pide tres a cinco frases, explicación útil con datos concretos y ejemplos, sin repetirse ni alargarse de más.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/VoiceVisualizer.kt`, `.../tts/TtsManager.kt`, `.../data/characters/CallMode.kt`, `.../data/characters/CallGuard.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/CallGuardTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: mantener la estética animada en todo momento sin que parezca un movimiento fuerte, eliminar los entrecortes de MediaPipe y permitir respuestas informativas y completas sin volver a monólogos.
- **Verificación**: `:app:testDebugUnitTest` en verde (**79 suites, 550 pruebas, 0 fallos**) y APK release arm64 generado.

### 2026-12-20 — Llamada: MediaPipe empieza antes (cláusulas + colchón) y el visualizador respira mientras piensa

- **Rama**: `desarrollo`.
- **Contexto**: con MediaPipe 1.5.0 la voz ya funciona y la memoria queda estable (~4,6 GB con GGUF), pero el log muestra que la primera frase de 114-120 car tardaba 13-14 s en sintetizarse (RTF 1,9); con `sentenceOnly` la voz empezaba cuando el texto ya se había terminado de mostrar (`voz→primer audio` 18,9-20,7 s). Además, en el estado «Pensando…» sin voz de micrófono ni TTS el visualizador quedaba totalmente quieto.
- **Qué**:
  - **MediaPipe en trozos más cortos** (`TtsManager.kt`): `sentenceOnly` solo para Pocket y Supertonic; MediaPipe usa cláusulas con ventana de 100 caracteres y `MEDIAPIPE_PRE_ROLL_MS` 1200→1800 ms, para arrancar antes (primeras cláusulas más cortas) y encadenar con colchón sin huecos.
  - **Visualizador pensando** (`VoiceVisualizer.kt`, `VoiceProOverlay.kt`): nuevo parámetro `thinking` (= `inProgress && !speaking`); mientras piensa sin voz, un `breathMix` suavizado añade un latido lento de amplitud baja (0,08-0,24) sobre la energía real. Si el usuario habla o el TTS suena, manda la voz real; al volver el pensamiento, respira de nuevo.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `.../ui/common/chat/VoiceVisualizer.kt`, `.../ui/common/chat/VoiceProOverlay.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: reducir el retraso de la voz en MediaPipe para que acompañe a la aparición del texto, y mantener la estética del orbe/onda/barras/anillo durante el pensamiento sin volver a palpitar en silencio cuando está escuchando.
- **Verificación**: `:app:testDebugUnitTest` en verde (**79 suites, 550 pruebas, 0 fallos**) y APK release arm64 generado.

### 2026-12-20 — Pocket MediaPipe: MediaPipe 1.5.0 y voces integradas según el idioma del `.litertlm`

- **Rama**: `desarrollo`.
- **Contexto**: `tasks-audio:1.2.0` seguía entrando en bucle al sintetizar (recargando el modelo y fugando memoria hasta `LOW_MEMORY`, incluso con `synthesize()`), y la lista de voces estaba fija a `lola`/`alba` aunque el `.litertlm` fuera de otro idioma. La documentación oficial de `litert-community/pocket-tts` pide `tasks-audio:latest.release` (1.5.0) y publica la tabla de voces por bundle.
- **Qué**:
  - **Dependencia** (`build.gradle.kts`): `com.google.mediapipe:tasks-audio` 1.2.0 → **1.5.0** (solo .so arm64 de 8,4 MB; API compatible).
  - **Voces por idioma** (`MediaPipePocketModelFiles.kt`): `languageOf()` detecta `pocket_tts_<lang>_int8.litertlm`; tabla oficial: inglés (alba, marius, javert, jean, fantine, cosette, eponine, azelma), español (lola, alba), francés (estelle, alba), alemán (juergen, alba), portugués (rafael, alba), italiano (giovanni, alba), neerlandés (daan, alba); `pocket_tts_int8.litertlm` (multilingüe) muestra las 14 voces. `defaultVoice()` elige la voz por defecto del idioma y las voces laterales heredan el locale del modelo.
  - **Resolución** (`TtsManager.kt`): si la voz pedida no existe en el bundle activo (p. ej. `lola` en el de inglés) se usa la voz por defecto de ese modelo con su locale real; ya no se fuerza `es-ES`.
  - **UI** (`TtsSettingsDialog.kt`, `TtsAppScreen.kt`): listas de MediaPipe muestran solo las voces del modelo activo, selección con la voz por defecto correcta y frases de prueba en el idioma del bundle (inglés/francés/portugués/alemán/italiano/neerlandés/español).
  - **Pruebas** (`VoiceImportTest`): bundles de inglés, multilingüe y francés, voz por defecto y locale de voces laterales.
- **Archivos**: `Android/src/app/build.gradle.kts`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/MediaPipePocketModelFiles.kt`, `.../tts/TtsManager.kt`, `.../ui/roleplay/TtsSettingsDialog.kt`, `.../ui/apps/TtsAppScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceImportTest.kt`, `analisis/PLAN_VOCES_CLONADAS.md`, `analisis/CAMBIOS.md`.
- **Por qué**: cada `.litertlm` trae sus propias voces y el bundle de 1.5.0 es el recomendado por el modelo; se elimina el bucle/heat de memoria de 1.2.0 y la lista de voces deja de ser siempre la española.
- **Verificación**: `:app:testDebugUnitTest` en verde (**79 suites, 550 pruebas, 0 fallos**) y APK release arm64 generado. Pendiente confirmar en el Xiaomi la síntesis con 1.5.0.

### 2026-12-20 — Pocket MediaPipe: corregida selección de voz y síntesis con `synthesize()` (sin fuga de memoria)

- **Rama**: `desarrollo`.
- **Contexto**: en el Xiaomi, al elegir Pocket MediaPipe y pulsar «Probar voz», la app no reproducía nada y la memoria nativa crecía hasta ~8,5 GB (`LOW_MEMORY`). El log `box-log-20261220-210923.txt` muestra que `TextToSpeech.synthesizeStream()` de MediaPipe 1.2.0 entraba en un bucle nativo que recargaba el `.litertlm` en cada lectura («Section not found: GenericBinaryData» repetido), y el hilo de TTS quedaba bloqueado, encolando las siguientes pruebas. Además las opciones de voz MediaPipe se pasaban como id suelto (`lola`) en vez de `mediapipe:<id>`, así que el radio nunca coincidía y `mediapipeId()` devolvía null → siempre lola.
- **Qué**:
  - **Síntesis** (`MediaPipePocketEngine.kt`, `TtsManager.kt`): se usa `TextToSpeech.synthesize()` por trozo (ya son frases completas) en un hilo auxiliar con timeout de 45 s y `cancel()` en caso de atasco; `speakingRate` se pasa en `TextToSpeechOptions` y la clave de motor incluye la velocidad para recargar al cambiarla.
  - **Selección de voces** (`TtsSettingsDialog.kt`): las opciones MediaPipe usan referencias `TtsVoiceRef.mediapipe(id)` (antes `lola`), tanto en ajustes como en la voz del personaje; «Probar voz» se habilita para MediaPipe aunque no haya voces WAV guardadas y el slider de pasos se oculta en MediaPipe.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/MediaPipePocketEngine.kt`, `.../tts/TtsManager.kt`, `.../ui/roleplay/TtsSettingsDialog.kt`, `analisis/PLAN_VOCES_CLONADAS.md`, `analisis/CAMBIOS.md`.
- **Por qué**: evitar el bucle/fuga de memoria de `synthesizeStream()` en Android y que la voz elegida y el botón «Probar voz» funcionen como en los demás motores.
- **Verificación**: `:app:testDebugUnitTest` en verde (**79 suites, 549 pruebas, 0 fallos**) y APK release arm64 generado. Pendiente confirmar la síntesis real de MediaPipe en el Xiaomi con el modelo descargado.

### 2026-12-20 — Voces locales: motor Pocket MediaPipe y clonador/importador de estilos Supertonic en Voice Studio

- **Rama**: `desarrollo`.
- **Contexto**: dentro del plan 100 % local (`PLAN_VOCES_CLONADAS.md`), faltaba el motor PocketTTS vía MediaPipe + LiteRT con voces laterales PKTV y la parte de UI/biblioteca para importar estilos de Supertonic 3 (JSON/voice.bin) y voces laterales de MediaPipe. El micrófono continuo solo existe en el ASR en streaming de sherpa; Whisper y Parakeet son por turnos (deben parar para transcribir).
- **Qué**:
  - **MediaPipe** (`build.gradle.kts`, `MediaPipePocketEngine.kt`, `MediaPipePocketModelFiles.kt`, `PocketPktv.kt`, `TtsModels.kt`, `TtsManager.kt`, `TtsVoiceRef.kt`, `TtsSettingsStore.kt`, `TtsFiles.kt`): dependencia `com.google.mediapipe:tasks-audio:1.2.0`; nuevo `TtsModelType.MEDIAPIPE`; `MediaPipePocketEngine` sobre `TextToSpeech` + `synthesizeStream` con voces `lola`/`alba` y laterales `voices/<id>.bin`; validación PKTV (cabecera, frames, tamaño); referencias `mediapipe:<id>`; integración en `TtsManager` (carga, precarga, liberación, pre-roll, frases completas) y ajustes (`mediaPipeVoice`).
  - **Descarga/importación** (`TtsModelDownloadDialog.kt`, `TtsSettingsDialog.kt`): preset «Pocket MediaPipe» que baja `pocket_tts_es_int8.litertlm` de `litert-community/pocket-tts`; importación de carpeta `.litertlm`; lista de voces integradas y laterales en ajustes; crédito CC-BY-4.0 a Kyutai.
  - **Supertonic y biblioteca** (`VoiceLibrary.kt`, `VoiceStore.kt`, `VoiceStudioScreen.kt`, `TtsSettingsDialog.kt`, `TtsAppScreen.kt`): `Voice` admite `engine`/`ref`; estilos Supertonic guardados en `files/tts/voices/supertonic/<id>.bin` (`addSupertonicStyle`) y voces laterales MediaPipe en `<modelo>/voices/<id>.bin` (`addMediaPipeVoice`); pestaña «Importar» en Voice Studio para JSON/voice.bin de Supertonic (convierte JSON con `SupertonicVoiceStyle`) y `.bin` PKTV de MediaPipe, con nombre/etiquetas/notas y opción de predeterminar; biblioteca con etiqueta de motor, «Probar» vía TTS para voces no WAV y borrado correcto; selectores de Supertonic importado y MediaPipe en ajustes, mini app y voz de personaje.
  - **Pruebas** (`VoiceImportTest`): validación PKTV, detección/importación de laterales MediaPipe y referencia `mediapipe:`.
- **Archivos**: `Android/src/app/build.gradle.kts`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/MediaPipePocketEngine.kt` (nuevo), `.../tts/MediaPipePocketModelFiles.kt` (nuevo), `.../tts/PocketPktv.kt` (nuevo), `.../tts/TtsModels.kt`, `.../tts/TtsManager.kt`, `.../tts/TtsVoiceRef.kt`, `.../tts/TtsFiles.kt`, `.../tts/VoiceLibrary.kt`, `.../tts/VoiceStore.kt`, `.../data/characters/TtsSettingsStore.kt`, `.../ui/roleplay/TtsModelDownloadDialog.kt`, `.../ui/roleplay/TtsSettingsDialog.kt`, `.../ui/roleplay/VoiceLibraryDialog.kt`, `.../ui/apps/TtsAppScreen.kt`, `.../ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceImportTest.kt` (nuevo), `analisis/PLAN_VOCES_CLONADAS.md`, `analisis/CAMBIOS.md`.
- **Por qué**: completar la creación/importación 100 % local de voces: Pocket MediaPipe como motor estable alternativo con voces laterales sin modificar el `.litertlm`, y Supertonic 3 con estilos propios importables desde el móvil en la biblioteca y asignables a personajes.
- **Verificación**: `:app:testDebugUnitTest` en verde (**79 suites, 549 pruebas, 0 fallos**) y APK release arm64 compilado. Falta probar la síntesis real de MediaPipe y una voz importada en dispositivo con modelo descargado.

### 2026-12-20 — Llamada: sin ANR al interrumpir, micrófono continuo en barge-in, pausas más largas y frases completas en Supertonic

- **Rama**: `desarrollo`.
- **Contexto**: en el Xiaomi con LiteRT (`gemma-4-E4B-it.litertlm`) y ASR local en streaming, al hablar largo e interrumpir se produjo un **ANR**: el hilo principal se quedó bloqueado en `Conversation.cancelProcess()` (nativo de LiteRT) llamado desde `stopResponse` al llegar una transcripción, mientras otro hilo recreaba la conversación (`SIZE_MISMATCH`/`CANCELLED`). Además la pausa de 0,9 s partía una frase larga en varios mensajes y cada corte reiniciaba el micrófono, perdiendo las primeras palabras de la interrupción. Se pidió también que el TTS espere al punto y lea frases completas en vez de trozos de 5-10 palabras.
- **Qué**:
  - **ANR de cancelación** (`LlmChatModelHelper.kt`, `LlmChatViewModel.kt`): `stopResponse` de LiteRT ya no llama a `cancelProcess()` en el hilo llamante; se ejecuta en un `cancelExecutor` de un hilo en segundo plano, serializado con el candado del modelo y solo si sigue siendo el mismo turno pendiente (una cancelación tardía no corta una respuesta nueva). En `generateResponse` se comprueba `cancelledByUser` antes de lanzar la inferencia para no arrancar un turno que el usuario ya interrumpió durante la preparación.
  - **Micrófono continuo en modo llamada** (`HandsFreeButton.kt`, `AsrDictationViewModel.kt`, `SherpaStreamingDictation.kt`): con ASR local en streaming en modo llamada se activa `continuo = true`: al cerrar un turno el motor no suelta el micrófono y sigue escuchando, de modo que las palabras iniciales de una interrupción y las frases siguientes no se pierden. `start()` actualiza los callbacks si el motor ya está escuchando y el bucle lee el listener vivo. En dictado normal (no llamada) se mantiene el cierre del micrófono.
  - **Barge-in temprano también en streaming** (`SherpaStreamingDictation.kt`, `AsrDictationViewModel.kt`): tras ~400 ms de voz sostenida (VAD o nivel) se avisa `onSpeechStarted(aecActiva, nivel)` para cortar al personaje sin esperar al silencio de cola; el micrófono sigue capturando la frase completa.
  - **Pausas más largas** (`SherpaStreamingDictation.kt`, `UtteranceTracker.kt`, `SpeechGate.kt`): silencio de cola 0,8/0,9 s → 1,4 s (regla de endpoint y tracker), y máximo de frase 20 s → 30 s, para no partir monólogos del usuario en varios mensajes.
  - **Frases completas en Supertonic** (`TtsManager.kt`, `SpeechStreamer.kt`): en vivo Supertonic usa `sentenceOnly = true` (como Pocket) con ventana 220: espera al punto/cierre de frase y lee la frase entera en lugar de cortar por comas o a las 5-10 palabras. Pruebas nuevas en `SpeechStreamerTest` y `UtteranceTrackerTest`.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt`, `.../ui/llmchat/LlmChatViewModel.kt`, `.../asr/SherpaStreamingDictation.kt`, `.../asr/AsrDictationViewModel.kt`, `.../asr/UtteranceTracker.kt`, `.../asr/SpeechGate.kt`, `.../ui/common/chat/HandsFreeButton.kt`, `.../tts/TtsManager.kt`, `.../data/characters/SpeechStreamer.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/UtteranceTrackerTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: evitar el ANR al interrumpir, no perder palabras al hablar encima del personaje, dar tiempo a pensar frases largas sin partirlas y hacer que la voz lea oraciones completas hasta el punto.
- **Verificación**: `:app:testDebugUnitTest` en verde (78 suites, 546 pruebas, 0 fallos) y APK release arm64 generado e instalado en el dispositivo.

### 2026-12-20 — Modo llamada: visualizador fiel a la voz, barge-in temprano, respuestas completas, tema del sistema y sin imágenes sin visión

- **Rama**: `desarrollo`.
- **Contexto**: tras probar la llamada en dispositivo se detectaron fallos: el visualizador «palpitaba» solo sin seguir la voz real; el ASR de Whisper tardaba en cortar al usuario y podía guardar eco/ruido como mensaje; las respuestas del LLM eran demasiado cortas y el TTS hacía pausas por colchón bajo; la indicación «Toca el orbe…» no cambiaba con el estilo; la llamada ignoraba el tema claro/oscuro del sistema; en Minimal aparecía texto del LLM; y al adjuntar imágenes a un modelo sin visión (GGUF sin `mmproj`) el chat se detenía.
- **Qué**:
  - **Visualizador** (`VoiceVisualizer.kt`): toda la modulación (pulso del orbe/anillo, onda, barras y rotación) va multiplicada por la energía real suavizada; en silencio queda completamente quieto. Barras y anillo usan patrón fijo por barra en lugar de oscilar por fase; la onda es línea plana sin voz; umbral de apagado a 0,004.
  - **Indicación por estilo** (`VoiceVisualizerStyle.kt`): `touchHint` devuelve «Toca el orbe/las barras/la onda/el anillo o desliza para ver la conversación». Prueba nueva `VoiceVisualizerStyleTest`.
  - **ASR / barge-in** (`WhisperTurnDictation.kt`, `WhisperDictationViewModel.kt`, `HandsFreeButton.kt`): `WhisperTurnDictation` avisa con `onSpeechStarted(aecActiva, nivel)` tras ~400 ms de voz sostenida (antes de transcribir) para cortar al personaje mientras piensa o habla; en el overlay solo corta durante TTS si la AEC está activa con nivel suficiente o si el nivel supera claramente al TTS (así el eco no corta la respuesta). Se marca `riesgoEco` si la voz se captó mientras hablaba el TTS, se pasa a `acceptTranscript(texto, riesgoEco)` y se filtra eco por texto; las transcripciones vacías vuelven a relanzar la escucha en vez de dejar el micro parado. `CallGuard.isNoiseTranscript` filtra también alucinaciones típicas de Whisper con silencio.
  - **Respuestas y TTS** (`CallMode.kt`, `CallGuard.kt`, `LlmChatViewModel.kt`, `TtsManager.kt`): prompt de llamada pide dos a cuatro frases y desarrollar explicaciones terminando la última frase; `MAX_RESPONSE_TOKENS` 96→160 y `MAX_RESPONSE_CHARS` 360→520; nuevo `CallGuard.shouldCutForLimit` espera a que termine la frase en curso (margen de 120 caracteres) y `trimToLimit` conserva la frase que cruza el tope; pre-roll de Supertonic 1,5→2,4 s y colchón de reanudación 600→1000 ms para evitar pausas por colchón bajo.
  - **Tema claro/oscuro y Minimal** (`VoiceProOverlay.kt`, `MainActivity.kt`): paleta de la llamada derivada de `MaterialTheme.colorScheme`/luminancia (fondo, textos, panel, burbujas, acentos y botones) y carga del tema guardado al arrancar (por defecto «automático», sigue al sistema). En Minimal ya no se muestra el texto del LLM ni la transcripción: solo visualizador, estado, indicaciones básicas y aviso de voz apagada.
  - **Imágenes sin visión** (`runtime/VisionSupport.kt` nuevo, `ChatPanel.kt`, `LlmChatScreen.kt`): el selector de imagen solo aparece si hay visión real (en GGUF exige `mmproj` seleccionado y presente); si llega una imagen sin visión se descarta con aviso y se envía solo el texto.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/VoiceVisualizer.kt`, `.../ui/common/chat/VoiceProOverlay.kt`, `.../data/characters/VoiceVisualizerStyle.kt`, `.../data/characters/CallMode.kt`, `.../data/characters/CallGuard.kt`, `.../ui/llmchat/LlmChatViewModel.kt`, `.../ui/llmchat/LlmChatScreen.kt`, `.../tts/TtsManager.kt`, `.../asr/WhisperTurnDictation.kt`, `.../asr/WhisperDictationViewModel.kt`, `.../ui/common/chat/HandsFreeButton.kt`, `.../ui/common/chat/ChatPanel.kt`, `.../runtime/VisionSupport.kt` (nuevo), `Android/src/app/src/main/java/com/box/gallery/MainActivity.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/CallGuardTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/VoiceVisualizerStyleTest.kt` (nuevo), `analisis/CAMBIOS.md`.
- **Por qué**: la llamada debe sentirse como una llamada real: el visualizador sigue la voz, el usuario puede interrumpir hablando sin que el eco se cuele como mensaje, las explicaciones son completas y suenan sin pausas, el tema acompaña al sistema y el modelo sin visión no se bloquea con imágenes.
- **Verificación**: `:app:testDebugUnitTest` en verde (78 suites, 544 pruebas, 0 fallos) y APK release arm64 generado.

### 2026-12-20 — Supertonic 3: importación local de estilos JSON → `voice.bin` y voz Supertonic por archivo

- **Rama**: `desarrollo`.
- **Contexto**: dentro del plan 100 % local (sin servidores), las voces importadas de Supertonic 3 llegan como JSON de estilo (`style_ttl` [1,50,256] + `style_dp` [1,8,16]) o como `voice.bin` de una sola voz. El motor de Nexo cargaba un único `voice.bin` con 10 presets y un `sid`; faltaba soportar un estilo propio por voz.
- **Qué**:
  - **`SupertonicVoiceStyle`** (nuevo): valida el JSON de Supertonic 3 con Gson, comprueba bloques/dims exactos/tipo `float32`/valores finitos y genera el `voice.bin` de una voz (cabecera 6×int64 LE + float32 `style_ttl` + `style_dp`, 51.760 B). También valida un `voice.bin` de una sola voz importado y expone `dimensiones`.
  - **`TtsVoiceRef`**: nuevo prefijo `supertonic_file:<ruta>` con `supertonicFile()`, `supertonicFilePath()`, `isSupertonicFile()`; `typeOf`/`usable` lo reconocen como `SUPERTONIC` solo si el archivo existe (antes de la detección genérica de WAV de Pocket).
  - **`TtsManager`**: en `resolveInputs` elige la primera referencia Supertonic (preset `supertonic:N@lang` o archivo propio); si es archivo usa `sid=0`, `lang` de ajustes y copia `SupertonicModelFiles` con `voiceStyle` apuntando a ese archivo; la clave de caché del motor incluye ahora la ruta de `voiceStyle` para recargar al cambiar entre preset y voz importada.
  - **Pruebas** (`SupertonicVoiceStyleTest`): 6 casos nuevos (tamaño 51.760 B, dims `(1,50,256,1,8,16)`, cabecera LSB y valores float, rechazo de dims ajenas a Supertonic 3, bloque faltante/datos insuficientes, tipo no float/JSON inválido, validación de `voice.bin` y referencias `supertonic_file`).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SupertonicVoiceStyle.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsVoiceRef.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/SupertonicVoiceStyleTest.kt` (nuevo), `analisis/PLAN_VOCES_CLONADAS.md`, `analisis/CAMBIOS.md`.
- **Por qué**: es la base sin UI de la importación local de voces Supertonic 3; permite cargar un estilo propio sin duplicar los ~400 MB de ONNX y sin servidor.
- **Verificación**: `:app:testDebugUnitTest` en verde (**77 suites, 541 pruebas, 0 fallos**). Falta la pantalla de importación en Voice Studio y probar la voz importada en dispositivo.

### 2026-12-20 — Voces 100 % locales: se retira `servidor_voces/` y el plan de servicios externos

- **Rama**: `desarrollo`.
- **Decisión del usuario**: de momento **no se integra ningún servicio externo** (ni HF Spaces, ni Oracle, ni Colab, ni Cloudflare, ni backend propio). Todo lo de creación/importación de voces debe funcionar en el dispositivo.
- **Qué**:
  - Se elimina del repo la carpeta `servidor_voces/` creada en `f7e53ba` (API FastAPI, workers Pocket/Supertonic, convertidores, Dockerfile, README y tests) y se borran las referencias a servidor/API/tokens de los planes vivos.
  - Se reescribe `analisis/PLAN_VOCES_CLONADAS.md` como plan **100 % local**: Pocket Sherpa se mantiene igual (WAV + clonado local); Pocket MediaPipe importa voces laterales `voices/<id>.bin` (`PKTV`) y un catálogo empaquetado; Supertonic 3 importa estilos JSON/`voice.bin` propios y el motor los carga con `sid=0`, sin duplicar ONNX; biblioteca + botón «Probar» + asignación a personajes, todo offline.
  - Se reemplaza la sección pendiente de `analisis/PLAN_PRUEBAS.md` por la lista de pruebas locales (importación Pocket, estilo Supertonic, errores, persistencia, «Probar», llamada).
- **Archivos**: `analisis/PLAN_VOCES_CLONADAS.md`, `analisis/PLAN_PRUEBAS.md`, `analisis/CAMBIOS.md`; eliminada la carpeta `servidor_voces/` completa (`app.py`, `engines/`, `converters/`, `scripts/`, `tests/`, `Dockerfile`, `requirements.txt`, `.dockerignore`, `.gitignore`, `README.md`).
- **Por qué**: el usuario pidió detener toda conexión con servicios externos por ahora y avanzar solo con lo que se pueda hacer localmente en Nexo. El historial de `f7e53ba` se conserva en git por si se retoma el backend más adelante.
- **Verificación**: `git status` sin `servidor_voces/`; planes vivos sin referencias a servidor/API/servicios. Sin cambios de código Android todavía (siguiente fase: motor Pocket MediaPipe local).

### 2026-12-20 — Plan de creación de voces (PocketTTS MediaPipe + Supertonic 3) y base del servidor `servidor_voces/`

- **Rama**: `desarrollo`.
- **Contexto**: se definió el sistema completo para que un usuario cree voces desde Nexo sin abrir Colab ni PC: backend gratuito (Hugging Face Space Docker/FastAPI) con cola, y en Android selector de creación con tres caminos: Pocket Sherpa igual que hoy (WAV local), Pocket MediaPipe vía servidor (PKTV en `voices/<id>.bin` lateral, sin tocar el `.litertlm`) y Supertonic 3 vía servidor (estilo JSON → `voice.bin` de una sola voz). Además se confirmó que MediaPipe PocketTTS carga voces laterales `voices/<voiceId>.bin` automáticamente y que el formato `PKTV` es el safetensors de Kyutai convertido a bf16 (verificado 0 diferencias con `lola`/`alba`), y que `voice.bin` de sherpa es `6×int64 dims + float32 style_ttl + style_dp`.
- **Qué**:
  - **Documento vivo** `analisis/PLAN_VOCES_CLONADAS.md`: flujo completo de UI, decisiones por motor, descubrimientos técnicos, contrato de API, estado por fases (backend, motor MediaPipe, estilos Supertonic, pantalla «Crear voz»/biblioteca/«Probar», pruebas), licencias y consentimiento.
  - **`servidor_voces/` (nuevo)**:
    - `app.py`: FastAPI con `POST /v1/voices` (multipart: `engine`, `lang`, `name`, `transcript`, `consent`, `wav`), `GET /v1/voices/{id}`, `GET /v1/voices/{id}/result`, `/health`; cola con worker en hilo, validación de WAV (PCM16, 8–48 kHz, 0,5–30 s, ≤16 MB), `consent=true` obligatorio, API key opcional (`X-API-Key`), TTL de resultados (900 s), borrado del WAV temporal y modo `NEXO_FAKE_ENGINES=1` para pruebas.
    - `engines/pocket.py`: ejecuta `pocket-tts export-voice --language spanish` y convierte el `.safetensors` a `PKTV` con `converters/safetensors_to_pktv.py`.
    - `engines/supertonic.py`: ejecuta `supertonic3-tts clone` (CPU, `SUPERTONIC_CLONE_ARGS` configurable, por defecto `--iters 60 --voice-quality 5`) y convierte el JSON de estilo con `converters/supertonic_style_to_voice_bin.py`.
    - `converters/safetensors_to_pktv.py`: lectura de `transformer.layers.N.self_attn/cache` F32 `[2,1,T,H,D]`, conversión a bf16 con redondeo al par y cabecera `PKTV + uint32 T`.
    - `converters/supertonic_style_to_voice_bin.py`: JSON `style_ttl`/`style_dp` → `voice.bin` de una voz (`dims` + float32).
    - `Dockerfile` (compila `supertonic3-tts` Rust, descarga binario oficial `pocket-tts` v4.0.1/3.3.0 y modelo público Supertonic 3), `requirements.txt`, `.dockerignore`, `scripts/download_supertonic_model.sh`, `README.md` (API, variables, despliegue en HF Space, licencias/consentimiento) y `tests/test_converters.py`.
  - `analisis/PLAN_PRUEBAS.md`: nueva sección «Pendiente — Creación de voces con servidor» con pruebas del backend, motor Pocket MediaPipe, Supertonic con estilo propio, pantalla «Crear voz», importación de voces integradas, «Probar»/asignación y fallos de red/validación.
- **Archivos**: `analisis/PLAN_VOCES_CLONADAS.md` (nuevo), `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`, `servidor_voces/app.py` (nuevo), `servidor_voces/engines/__init__.py` (nuevo), `servidor_voces/engines/pocket.py` (nuevo), `servidor_voces/engines/supertonic.py` (nuevo), `servidor_voces/converters/__init__.py` (nuevo), `servidor_voces/converters/safetensors_to_pktv.py` (nuevo), `servidor_voces/converters/supertonic_style_to_voice_bin.py` (nuevo), `servidor_voces/Dockerfile` (nuevo), `servidor_voces/requirements.txt` (nuevo), `servidor_voces/.dockerignore` (nuevo), `servidor_voces/scripts/download_supertonic_model.sh` (nuevo), `servidor_voces/README.md` (nuevo), `servidor_voces/tests/test_converters.py` (nuevo).
- **Por qué**: PocketTTS necesita un encoder (gated, fuera de MediaPipe y del `.litertlm`) y Supertonic 3 no tiene Voice Builder oficial; un backend gratuito con cola permite que todo el flujo ocurra desde Nexo sin PC encendida. El `.litertlm` y el modelo de Supertonic no se duplican ni se modifican: las voces son archivos laterales pequeños por voz.
- **Verificación**: `pytest tests/test_converters.py` → **5 pruebas, 0 fallos**. Validación con archivos reales: `lola.safetensors → PKTV` coincide byte a byte con la sección `lola` de `pocket_tts_es_int8.litertlm`; `F1.json → voice.bin` da 51.760 B con dims `(1,50,256,1,8,16)`; API con `NEXO_FAKE_ENGINES=1` vía TestClient: consentimiento ausente → 400, trabajos Pocket y Supertonic → `done`, descarga con cabeceras `X-Nexo-*` y formatos `pktv`/`supertonic_voice_bin`. Pendiente de desplegar el Space real y probar motores reales; fases Android en `analisis/PLAN_VOCES_CLONADAS.md`.

### 2026-12-20 — Modo llamada rediseñado (Minimal/Texto, visualizador configurable y barge-in) y soporte Android 11

- **Rama**: `desarrollo`.
- **Contexto**: en el modo conversación pro se pedía el look de las apps de voz actuales (Grok/ChatGPT): abrir en una pantalla **Minimal** limpia y pasar a **Texto** con la conversación y un campo escribible; que escribir o hablar mientras el personaje responde corte la respuesta anterior y siga con lo nuevo (barge-in); y un visualizador configurable que reaccione de verdad a la voz del personaje y al micrófono. Además se probó todo en un **Motorola one fusion (Android 11, API 30, ~3,7 GB RAM)**: con `minSdk 35` no instalaba y los colores dinámicos de Material 3 revientan en API < 31.
- **Qué**:
  - **Overlay Minimal↔Texto** (`VoiceProOverlay`): arranca en Minimal (visualizador + estado + última frase/parcial) **sin campo de texto**; botón «Texto/Minimal», toque en el orbe/asa y arrastre vertical (umbral 64 dp, con háptica) cambian de modo, sin interceptar gestos sobre la lista. En Texto: transcripción en burbujas (usuario/agente), orbe compacto y campo `OutlinedTextField` con Enviar (acción de teclado también). El envío (texto o transcripción oral) llama a `onInterrupt` si `inProgress || speaking` y manda el mensaje nuevo. `ChatPanel` pasa `onInterrupt = onStopButtonClicked`.
  - **Visualizador configurable** (`VoiceVisualizer`): un solo `Canvas` animado con `withFrameNanos`, sin blur, con 4 estilos en `VoiceVisualizerStyle` (`ORBE`, `BARRAS`, `ONDA`, `ANILLO`); nivel suavizado con ataque rápido y caída lenta. Se guarda en `TtsSettingsStore.callVisualizer()` y se elige con chips y vista previa en «Ajustes de voz / Modelos y voces» (`TtsSettingsDialog`, sección «Visualizador de llamada»).
  - **Nivel real del TTS** (`VoiceLevel` + `TtsManager`): RMS por ventanas de 40 ms llevado a 0..1 con raíz y ganancia; el `AudioTrack` se escribe en ventanas de 40 ms y el nivel se calcula sobre lo ya sonado (`playbackHeadPosition`), para que Supertonic no congele el orbe con bloques largos. El orbe reacciona al micrófono (`onAmplitude`) y a la voz del personaje (`speaking`/`level`).
  - **Barge-in oral y eco**: `HandsFreeButton` en la llamada mantiene el micrófono escuchando durante pensamiento/habla (`bargeIn = true`) y descarta transcripciones de eco con `CallGuard.isEchoTranscript` (subconjunto de lo hablado; ≥75 % de contención o 100 % si son ≤3 palabras). `AudioEcho` activa `AcousticEchoCanceler` del sistema en Whisper, Sherpa offline y Sherpa streaming. El barge-in solo se activa con ASR **local** (Whisper/Parakeet/sherpa): con el reconocedor del sistema (Google) cada reinicio pide foco de audio y cortaba el TTS (`onAudioFocusChange(-2)`); en ese caso el micrófono se pausa mientras el personaje piensa/habla y se reabre al terminar.
  - **Portabilidad Android 11**: `minSdk` baja de 35 a 30 en `app` y `smollm`/manifiesto; `GalleryTheme` usa los esquemas estáticos `lightScheme`/`darkScheme` si `SDK_INT < 31` (los colores dinámicos `system_accent*` solo existen desde Android 12; antes lanzaba `Resources$NotFoundException` en `DynamicTonalPalette` al arrancar).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/VoiceProOverlay.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/VoiceVisualizer.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/VoiceVisualizerStyle.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLevel.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AudioEcho.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreeButton.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CallGuard.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperTurnDictation.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaOfflineDictation.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaStreamingDictation.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/theme/Theme.kt`, `Android/src/app/build.gradle.kts`, `Android/src/smollm/build.gradle.kts`, `Android/src/app/src/main/AndroidManifest.xml`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceLevelTest.kt` (nuevo), `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/CallGuardTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el campo de texto en Minimal ensuciaba la pantalla de llamada; el orbe anterior no distinguía la voz real del personaje; sin barge-in había que esperar a que terminara de hablar; y el visualizador fijo no se podía adaptar al gusto ni compartir diseño con el resto de la app.
- **Verificación**: `:app:testDebugUnitTest` en verde (**76 suites, 535 pruebas, 0 fallos**; nuevo `VoiceLevelTest`). Probado en **Motorola one fusion (Android 11, arm64, Gemma-4-E2B-it LiteRT-LM + Supertonic 3 voz 0)**: arranque en Minimal sin campo de texto; swipe abajo/arriba y botón cambian Minimal↔Texto; envío por texto responde y locuta (2 trozos, 4,19 s de audio, 0 bucles/descartes); envío de «Para» durante «Hablando…» cancela la síntesis (`lectura cancelada durante la síntesis`) y responde/locuta el turno nuevo; estilos del visualizador seleccionables y persistidos (Anillo/Barras/Onda/Orbe) sin crash en llamada; el micrófono del sistema ya no corta el TTS al pausarse durante la respuesta. APK release arm64 **543.428.181 B**, MD5 `c4c75d029e2504938a953c570a4cd253`, sin `testOnly`, en https://gofile.io/d/a78bqkrB.

### 2026-12-20 — Modo llamada: prompt de voz para 4B, sanitizador de símbolos, tope y guardarraíles anti-bucle/watchdog/ruido ASR

- **Rama**: `desarrollo`.
- **Contexto**: análisis del comportamiento de voz de apps de referencia (Gemini, ChatGPT, Perplexity, Claude y Grok) con modelos pequeños (~4B): las respuestas cortas suenan naturales, pero al alargarse el hilo se fugan listas, `**`, paréntesis, unidades crudas (`Ω`, `μF`, `%`, `°C`, `dB`), rayas, monólogos de varios párrafos y bucles/repeticiones; también se cuelan muletillas del ASR («mm-hmm», «eh») como turnos. La app ya tenía los estados del orbe (Pensando/Hablando/Escuchando) y limpieza básica de Markdown, pero faltaba un contrato explícito de llamada y guardarraíles deterministas.
- **Qué**:
  - **Prompt de modo llamada** (`CallMode`): contrato breve (~95 palabras) en español añadido al final del system prompt solo mientras la pantalla de llamada pro está abierta (`TtsManager.callMode`, independiente de silenciar la voz): 1-2 frases cortas y naturales, texto plano sin listas/viñetas/markdown/paréntesis/emojis/símbolos, números/porcentajes/fechas/unidades pronunciados en español, si hay varios pasos dar solo el primero y preguntar, pedir repetición si no entiende y cerrar con pregunta breve cuando encaje. No se guarda en la conversación; al salir el chat recupera su prompt normal. En `LlmChatViewModel.applySystemPromptIfNeeded` se aplica antes de memoria/lorebook (que se insertan antes de él, dejándolo al final).
  - **Tope por turno hablado**: `CallMode.MAX_RESPONSE_TOKENS = 96` en GGUF (`max_response_tokens`, respetando el tope propio de visión si lo hubiera) y `CallGuard.MAX_RESPONSE_CHARS = 360` para todos los motores (incluido LiteRT, que ignora el tope de tokens). Si la respuesta supera el tope, se recorta en la última frase y se detiene la generación.
  - **Anti-bucle** (`CallGuard`): durante el streaming en llamada detecta oraciones repetidas (≥70 % de palabras en común si tienen ≥8 palabras; 85 % en oraciones de 5-7; o 6-gramas repetidos) dentro de la misma respuesta y corta generación + voz (`voz: guardarraíl de llamada (bucle «…»)`) conservando la primera aparición; no compara con turnos anteriores para no cortar un «repíteme eso» legítimo.
  - **Watchdog de stream**: en llamada, si no llega el primer token en 60 s o hay 25 s de silencio entre tokens, se cancela respuesta y voz (`Voz: watchdog de llamada (... s sin texto)`) y el micrófono vuelve a escucharse en el siguiente ciclo manos libres.
  - **Filtro de ruido ASR** (`CallGuard.isNoiseTranscript` en `HandsFreeButton.entregar`): ignora transcripciones vacías o muletillas puras («mm», «mm-hmm», «eh», «ah», «ajá»…) sin enviar mensaje ni disparar respuesta; «sí» y «no» siguen siendo respuestas válidas.
  - **Sanitizador léxico** (`SpeechText.normalizeSpeechSymbols`): antes del TTS expande `°C/°F/°`, `%`, `Ω/kΩ/MΩ`, `μF/nF/pF/mF`, `V/kV/mV`, `A/mA/μA`, `W/kW/MW/mW`, `Hz/kHz/MHz`, `dB`, `km/cm/mm/m`, `kg/mg/g`, `ml/L`, `s/ms/min/h`, `1x/2x`, `± × ÷ ² ³ →`, `€`, `μ` y `+`; convierte rangos `20–35` en «20 a 35», guiones largos/reglas en coma, y elimina URLs sueltas. Los decimales (`42.195`) no se tocan.
  - **Modo llamada separado de `voiceMode`**: `VoiceProOverlay` activa `TtsManager.setCallMode(true)` al abrir y lo apaga al cerrar, de modo que el prompt/guardarraíles siguen activos aunque el usuario silencie la voz; `voiceMode` sigue controlando si se habla.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CallMode.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CallGuard.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechText.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/VoiceProOverlay.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreeButton.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/CallGuardTest.kt` (nuevo), `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechPolishTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: en Supertonic un turno de 1.790 caracteres fueron 126 s de audio: el motor sintetiza bien pero la conversación no es fluida con respuestas largas; los modelos de ~4B necesitan un contrato corto de voz y guardarraíles en código que no dependan solo del prompt. El análisis de cinco apps de referencia mostraba fugas de formato/unidades, monólogos, muletillas ASR y bucles sin corte.
- **Verificación**: `:app:testDebugUnitTest` en verde (**75 suites, 531 pruebas, 0 fallos**; nuevos `CallGuardTest` con prompt breve, filtro de ruido, bucle por oración/6-gramas, no falso positivo, tope; y tests de símbolos/URLs/guiones en `SpeechPolishTest`, actualizando los de `km` a «kilómetros»). APK release arm64 **542.686.025 B**, MD5 `a9505fea7b986ac55302326d04d3f8f7`, sin `testOnly`, en https://gofile.io/d/8ULdnRrQ.

### 2026-12-19 — Voz: cancelación limpia, fade-out universal, conectores, listas y aborto temprano de bucles Pocket

- **Rama**: `desarrollo`.
- **Contexto de los 4 logs**: Supertonic (5 pasos, 2 hilos) fue el más estable y rápido: RTF global ~0,58, 0 reintentos/bucles/descartes, 5 pausas por colchón y 0 underruns en turnos completos. Kokoro va a RTF ~1,47 (mediana 1,34, máx 2,18) y acumuló 1–8 pausas + underruns en cada turno. Pocket 12l (5 pasos) sigue teniendo bucles (4 en un turno de 112 s de audio; la guardia los recuperó con pasos 7/9 sin descartes) y 8 pausas + underrun. Pocket 24l va a RTF ~2,56, consume ~3,1 GB nativos, tiene `voz→primer audio` de 11–12 s y 7 pausas; con 4 hilos empeoró (primer audio 17,6 s). En todos los modelos, al cancelar el turno (CANCELLED) quedaba un trozo en curso con 0 muestras que Pocket registraba como «se reintenta en 2 partes» y ensuciaba `Resumen de voz`.
- **Qué**:
  - **Cancelación limpia** (`TtsManager`): `collectPocket` sale sin reintentar si `generation` cambió o falló; `launchJob` descarta el trozo en curso sin loguear `0 muestras` ni sumarlo al resumen cuando la lectura se cancela a mitad de síntesis. Los reintentos huérfanos tras `CANCELLED` desaparecen.
  - **Aborto temprano de bucles Pocket** (`TtsManager`): `synthChunk` recibe `maxFrames` y devuelve `false` al callback en cuanto el audio supera el tope de `POCKET_MAX_MS_PER_CHAR` (125 ms/car), en vez de esperar a que termine todo el bucle. `synthChunk` aplica `PcmTailFade` (5 ms) a todos los motores y ya no hay fade duplicado en `enqueuePocket`.
  - **Pocket retiene también el primer trozo minúsculo** (`holdTinyFirst = true` para Pocket y Supertonic): «¡Hola!» se une a la frase siguiente y se evita pagar su síntesis aparte (en 24l, 6 car costaban 4,7 s para 560 ms de audio).
  - **Listas sin «uno.»** (`SpeechText.normalizeChars`): se elimina la numeración `1. ` / `2)` al inicio de línea o tras puntuación; los decimales como `42.195` no se tocan. Test del ejemplo «metas» actualizado.
  - **Conectores al final** (`SpeechStreamer.safeSpaceCut`): si un corte por espacio dejaría al final una preposición/artículo/conjunción («para», «de», «y»…), retrocede una palabra para no partir «Estoy aquí para | escucharte».
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PcmTailFade.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechStreamer.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechText.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/PcmTailFadeTest.kt` (nuevo), `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechPolishTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: las micro-pausas/cortes secos de Supertonic y los clics entre trozos se reducen con fade-out y sin conectores sueltos; el Markdown ya se limpiaba antes del TTS pero la numeración de listas sí llegaba a espeak («uno.»); tras cancelar, Pocket lanzaba avisos de reintento falsos; y los bucles de 12l costaban segundos de más esperando el final completo.
- **Verificación**: `:app:testDebugUnitTest` en verde (**73 suites, 522 pruebas, 0 fallos**; nuevos tests de `PcmTailFade`, conector débil, lista en Pocket y `¡Hola!` inicial). APK release arm64 **542.653.257 B**, MD5 `7dbb6104f37900ebdaa28445d9ae62cc`, sin `testOnly`, en https://gofile.io/d/nHQEXyaS.

### 2026-12-19 — Voz: estándar de 5 pasos, corte limpio de turno anterior, decimales en streaming y botón para borrar registros

- **Rama**: `desarrollo`.
- **Qué**:
  - **Estándar de 5 pasos**: `TtsSettingsStore.numSteps()` (Pocket) y `supertonicSteps()` pasan a tener **5** por defecto (antes 1 y 6). El slider sigue permitiendo 1–10 en Pocket y 5–12 en Supertonic; quien ya tuviera un valor guardado en preferencias lo conserva. Notas de «Ajustes de voz» actualizadas.
  - **Un solo turno de voz activo**: `TtsManager.launchJob` llama a `stopPlayback()` antes de abrir la lectura nueva. Pausa/vacía la pista anterior de inmediato (además de los dos ejecutores de un solo hilo y el `generationId` que ya existían), cubriendo también lecturas lanzadas desde botones distintos de «Enviar».
  - **Decimales en streaming**: `SpeechStreamer.sentenceEnd` ya no corta un punto que queda al final del texto en streaming si va precedido de un dígito (`42.` + `195` → `42.195`), así que no se generan trozos partidos en decimales. Solo aplica al punto ambiguo; `!`, `?`, `…` y frases terminadas en letra se cortan igual que antes.
  - **Borrar registros guardados**: nueva tarjeta en Configuración → «Soporte y datos» con confirmación y estado. `LogExporter.clearStoredLogs()` borra las sesiones de `files/logs/` (y abre una sesión nueva limpia), las últimas generaciones de `files/diag/`, `last_crash.txt` y los reportes temporales de `cacheDir/logs`; no toca chats, personajes, modelos ni ajustes. `PersistentLog.clear()` mantiene vivos los hilos de logcat y memoria escribiendo en la sesión nueva.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechStreamer.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/PersistentLog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/LogExporter.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxSettingsScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechPolishTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario fija 5 pasos como estándar en Pocket y Supertonic; en las pruebas con 24l/12l se reportaron solapes de voz, cortes en decimales como `42.195` y necesidad de limpiar logs entre pruebas sin borrar datos. El text de TTS ya se limpia de Markdown/emojis en `SpeechText.extract` (el Markdown visible en la UI no entra al motor); se añade el test del ejemplo real de «metas» con `**`, `##`, listas y `42.195` y se corrige el corte real del decimal en streaming.
- **Verificación**: `:app:testDebugUnitTest` en verde (**73 suites, 517 pruebas, 0 fallos**; +3 tests en `SpeechPolishTest`). APK release arm64 **542.653.257 B**, MD5 `4837679fddc2762c3c44ee15308af066`, sin `testOnly`, en https://gofile.io/d/TD151TV9.

### 2026-12-19 — Voz: Supertonic con pre-roll de 1,5 s para arranques cortos

- **Rama**: `desarrollo`.
- **Qué**: `SUPERTONIC_PRE_ROLL_MS` sube de 600 ms a **1500 ms** en `TtsManager`. Supertonic no entrega audio hasta terminar el trozo completo (`bloques=1`); con el log del 19/12, tras un primer trozo de 14 car («¡Claro que sí!», 1198 ms de audio) el siguiente tardaba 3,28 s y el AudioTrack se quedaba sin datos y hacía `restartIfDisabled`. Con 1500 ms, si el primer trozo dura menos se espera al segundo (ya validado con audio) antes de pulsar `play`; si el primer trozo ya dura ≥1,5 s no añade espera.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el log `box-log-20261219-164236.txt` confirma que Supertonic con `pasos=5 hilos=2` va a RTF global **0,63** (48,96 s de síntesis para 78,19 s de audio), sin bucles ni descartes, y que los únicos 2 underruns (de 23 trozos) ocurren en el primer corte de cada turno, ambos con audio inicial de 1,04 s y 1,20 s.
- **Verificación**: `:app:testDebugUnitTest` en verde (**73 suites, 514 pruebas, 0 fallos**). APK release arm64 **542.636.873 B**, MD5 `af7c7d2fba1df2794341ca82a34993be`, sin `testOnly`, en https://gofile.io/d/le911nAd.

### 2026-12-19 — Voz: reintentos de Pocket con más pasos, métricas por turno y colchón de Supertonic

- **Rama**: `desarrollo`.
- **Qué**:
  - **Pocket · reintentos con más pasos** (`TtsManager`): `Ready.generate` recibe los pasos por llamada y `collectPocket` reintenta con `pocketRetrySteps` (mínimo 3 pasos, +2 por nivel, tope 10) en lugar de partir siempre con los mismos pasos. Si un trozo aún cae en bucle tras los dos niveles de partición, hace un último intento con 10 pasos antes de descartarlo (antes se perdía la frase). Los avisos `en bucle` indican los pasos del reintento.
  - **Log por turno y por motor**: al iniciar una lectura se registra `Turno de voz: <motor>, pasos=…, hilos=…, velocidad=…`; al acabar el productor, `Resumen de voz (<motor>): N trozos, M car, X ms de audio, reintentos=…, bucles=…, descartes=…`; el reproductor anota `pausas por colchón bajo` si hubo. Así se pueden comparar 12l/24l/Supertonic con el mismo guion aunque el cambio de modelo no llegue a sintetizar.
  - **AudioTrack más estable**: se pausa el reproductor cuando quedan ≤400 ms de colchón (antes 200 ms) y se sondea la cola cada 20 ms (antes 50 ms); al reanudar se espera a 600 ms de audio disponible (antes 400 ms). Reduce los underruns cuando la síntesis tarda más que el audio encolado.
  - **Supertonic · arranque sin relleno**: `SpeechStreamer` recibe `holdTinyFirst`; en Supertonic el primer trozo minúsculo («Sí.») espera a la frase siguiente y se leen juntos, evitando el ~1,3 s de relleno del motor y la micro-pausa posterior. Supertonic usa además un pre-roll de 600 ms (solo actúa si el primer trozo dura menos que eso).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechStreamer.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceDpdfNetTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el análisis de la sesión del 19/12 (`session-20261219-163140`) y los vídeos muestran que en Pocket 12l con `pasos=1` los bucles (54 car a 194,1 ms/car, 32 car a 127,5 ms/car) se recuperaban partiendo el texto pero costaban ~10–20 s y provocaban underruns; además un trozo de 15 car a 138,7 ms/car terminaba descartado. Se refuerza el reintento y se instrumenta el turno; en Supertonic se corrige el arranque con trozos minúsculos. No se cambia el troceado por comas de Pocket (ya se validó que corte solo en frases completas) ni se añade fallback a TTS del sistema.
- **Verificación**: `:app:testDebugUnitTest` en verde (**73 suites, 514 pruebas, 0 fallos**; nuevos tests de `holdTinyFirst` y `pocketRetrySteps`). APK release arm64 **542.636.873 B**, MD5 `d5dd0d29f11834a2947660bb93cbf13b`, sin `testOnly`, en https://gofile.io/d/ChuRQBdQ.

### 2026-12-17 — Voz: mini app lee marcas de Markdown; Pocket con pre-buffer, guardia anti-loop y limitador; banner de Whisper

- **Rama**: `desarrollo`.
- **Qué**:
  - **Mini app «Texto a voz» y Markdown**: `SpeechText.extract`/`stripFormatting` reciben `speakMarkdownMarks`; `TtsManager.speakDocument()` (usado por `TtsAppScreen`) lo activa. Las menciones sueltas de símbolos (`(**, ##, listas)`) se leen como «doble asterisco, doble numeral, listas»; el formato real (`**negrita**`, `## Título`, `* elemento`) se sigue limpiando sin leer «asterisco/numeral». El chat y el modo llamada mantienen la limpieza agresiva de siempre.
  - **Pocket con pre-buffer y guardia anti-loop** (`TtsManager`): cada trozo de Pocket se sintetiza completo en memoria, se limita a ±0,98 (además de NaN→0) y se valida `ms/car` antes de encolarlo. Si supera **125 ms/car** (los bucles de 13,12 s para 77 car y 9,76 s para 43 car del log del 17/12), se registra «en bucle» y se reintenta partido por coma/espacio (hasta 2 niveles); si sigue fallando se descarta. Se añade fade-out de 5 ms al final de cada trozo.
  - **Pre-roll y pausa controlada**: el reproductor de Pocket espera a acumular **1,2 s** de audio antes de `AudioTrack.play()` (un «¡Hola!» de 0,56 s ya no suena solo seguido de 3 s de silencio; la primera frase completa arranca con colchón). A mitad de lectura, si la cola se queda vacía y el búfer baja de 200 ms, pausa el AudioTrack y lo reanuda cuando hay 400 ms de colchón o terminó el productor, en vez de provocar underruns. El log `AGLTts` incluye ahora `ms/car` de cada trozo.
  - **Banner de Whisper**: `WhisperDictationViewModel` ya no convierte «Transcribiendo…» en «Cargando el modelo Whisper…» permanentemente y limpia `onStatus("")` al recibir el resultado; `HandsFreeButton.entregar` también limpia el estado. El modelo se sigue precargando al abrir el chat y muestra «Cargando Whisper…» solo durante esa carga real.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechText.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/TtsAppScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperDictationViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreeButton.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechPolishTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario quería que la mini app lea menciones de Markdown importantes, y en modo llamada una reproducción más estable: el log 22:06 del 17/12 mostró bucles de Pocket (170–227 ms/car) y underruns por trozos iniciales diminutos; se atacan ambos sin reescribir el motor.
- **Verificación**: `:app:testDebugUnitTest` en verde (**73 suites, 512 pruebas, 0 fallos**; nuevos tests de Markdown en `SpeechPolishTest`). APK release arm64 **542.636.873 B**, MD5 `aaacb7fb24b42534a1f5547216b93962`, sin `testOnly`, en https://gofile.io/d/QRJqs9nj.

### 2026-12-16 — Voz: Pocket sin cortar letras al inicio/fin (PcmHeadTrim, fade-in, `¡¿` y frames tras EOS)

- **Rama**: `desarrollo`.
- **Bug**: el usuario reportó que en tiempo real Pocket todavía cortaba «2-3 letras al inicio y al final de las frases». Contrastado con Pocket TTS de Kyutai: en el log 21:11/21:15 los trozos ya son frases completas (`¡Hola!`, 92, 40 y 36 car), pero el motor pierde el arranque suave y el final de algunas frases.
  - **Inicio**: `PcmHeadTrim` usaba umbral 0,01 (−40 dBFS) y solo 5 ms de pre-roll; las consonantes iniciales suaves quedaban por debajo y se recortaban. Kyutai además suaviza los primeros 5 ms de cada bloque porque el decodificador Mimi arranca con un escalón.
  - **Final**: sherpa usa `frames_after_eos = 3` fijos (240 ms); Kyutai calcula 5 para frases de ≤4 palabras y 3 para el resto, y su EOS puede cruzar el umbral unas décimas antes del final real (issue de FluidAudio #1217: EOS prematuro mientras la voz sigue sonando; además falta el `_MIN_FRAMES_BEFORE_EOS = 6` nativo de Kyutai, que no se puede cambiar desde el AAR sin recompilarlo).
  - **Texto**: la config española de Kyutai (`pocket_tts/config/spanish.yaml`) quita `¡` y `¿` y convierte `–` en coma; nosotros los estábamos pasando tal cual al tokenizador.
- **Qué**:
  - `PcmHeadTrim`: umbral por defecto 0,002 (−54 dBFS), pre-roll de 20 ms y fade-in de 5 ms en los primeros samples de cada bloque (en `accept`). Se mantiene el recorte del silencio inicial, pero ya no se come el inicio de la voz.
  - `SherpaPocketEngine`: `pocketFinalStop` quita `¡`/`¿`, normaliza `–`/`—` a coma y sigue asegurando mayúscula inicial y punto final; se añade `pocketFramesAfterEos()` y se pasa `"frames_after_eos"` en `extra` (6 para frases de ≤4 palabras, 5 para el resto).
  - `TtsSettingsDialog`: la nota de pasos recomienda 5 como equilibrio para modelos pequeños (1 puede acentuar repeticiones; 10 máxima calidad).
- **Sobre el modelo rápido (12l/6l, carpeta `espa_ol_pocket_tts_onnx`)**: en el log 21:15 su RTF fue **0,58-0,67** con `pasos=1` (frente a 1,5-2,8 del 24l), así que sí sirve para tiempo real; conviene probarlo con **Pasos de Pocket = 5** (la rueda estaba en 1 en el log) y con estas correcciones de texto/EOS. El 24l queda para calidad con 5-10 pasos. Si con 5 pasos el modelo pequeño sigue repitiendo frases, habrá que valorar un tope de frase menor o reintento con otra semilla.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PcmHeadTrim.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaPocketEngine.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/PcmHeadTrimTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceDpdfNetTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el recorte agresivo de silencio y el EOS a 3 frames hacían que Pocket pareciera comerse consonantes al principio y sílabas al final; los signos `¡¿` no están en el vocabulario de entrenamiento que Kyutai indica para español.
- **Verificación**: `:app:testDebugUnitTest` en verde (**73 suites, 510 pruebas, 0 fallos**; nuevos tests de fade-in, umbral bajo, `pocketFinalStop` y `pocketFramesAfterEos`). APK release arm64 **542.636.873 B**, MD5 `bf9d11a430481052c573426370cc9f7e`, sin `testOnly`, en https://gofile.io/d/ALr72KMG.

### 2026-12-16 — Voz: Pocket en vivo por frases completas como la mini app (sin cortes a mitad de frase)

- **Rama**: `desarrollo`.
- **Bug**: el usuario notó que PocketTTS en la mini app «Texto a voz» habla todo limpio, pero en tiempo real se salta palabras y frases. La causa estaba en `TtsManager.liveWindowFor(POCKET) = 70` + `SpeechStreamer` cortando por coma o por espacio. Con la respuesta de 10:24:38-10:24:55 (`¡Hola! Estoy muy bien…`) salían 7 trozos: `¡Hola!` (6), `Estoy muy bien, gracias por preguntar.` (38), `Como modelo de lenguaje,` (24), `no tengo sentimientos, pero estoy funcionando perfectamente y listo` (67), `para ayudarte con lo que necesites.` (35), `¿Y tú, cómo estás hoy?` (22) y `¿Hay algo en lo que te pueda asistir?` (37). Los trozos 3-5 partían la frase a mitad (coma o espacio) y `pocketFinalStop`/sherpa les inventaban un punto final; Pocket (entrenado con frases cerradas) se saltaba el final o el inicio de la siguiente (audio 33-43 ms/car frente a 50-62 ms/car de la mini app, que agrupa frases de hasta 220 car con `SpeechText.chunks`). Además había 8 underruns en 18 s.
- **Qué**:
  - **`SpeechStreamer` gana el modo `sentenceOnly`**: solo corta en final de frase real (`. ! ? …` o salto de línea) o al llegar a 220 caracteres con el mismo corte por coma/espacio que `SpeechText.chunks` de la mini app. Nunca corta por coma ni por espacio a mitad de frase; los trozos minúsculos se esperan a la frase siguiente en vez de unirse con un corte por espacio parcial.
  - **`TtsManager`**: para `POCKET` crea el `SpeechStreamer` con `sentenceOnly = true` y ventana `220` (Kokoro sigue en 80 y Supertonic en 150). El primer trozo sigue saliendo en cuanto hay una frase cerrada (en el log, `¡Hola!` a los ~5,1 s de voz→primer audio), y las frases largas ya no se parten en medio. Se reduce el número de arranques del motor (menos overhead y menos huecos).
  - **`pocketFinalStop`**: además del punto final en cortes por coma/guion, pasa a mayúscula la primera letra aunque el trozo empiece por `¿`, `¡` u otro signo. Corrige un hueco que sherpa no cubre (`PreparePocketTtsText` solo pasa a mayúscula el primer punto de código).
- **Evidencia del log 10:26**: mini app con Pocket 24l, 5 pasos, hilos=2: 175 car → 10,88 s de audio en 15,6 s (RTF 1,43) y 127 car → 6,4 s en 8,3 s (RTF 1,29), con frases completas. En vivo, los mismos 5 pasos daban RTF 1,5-2,8 en trozos de 6-67 car y audio 33-43 ms/car en los fragmentos. La limitación de fondo de Pocket 24l es que en este log ni sola va claramente por delante del tiempo real: con frases completas el texto ya no se come, pero si el RTF sigue >1 puede haber pausas entre frases; la palanca real de velocidad en llamada es el prompt de respuestas cortas (siguiente paso) y probar en frío.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechStreamer.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaPocketEngine.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceDpdfNetTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: Pocket TTS solo suena fiable con frases cerradas; los fragmentos de 20-60 caracteres partidos por coma o espacio provocaban saltos de palabras. La mini app ya usaba el troceado correcto (`SpeechText.chunks`); el modo en vivo debe parecerse a ella sin renunciar al primer audio temprano.
- **Verificación**: `:app:testDebugUnitTest` en verde (**73 suites, 507 pruebas, 0 fallos**; nuevos tests `pocketEnVivoEntregaFrasesEnterasYNoCortaPorComaNiPorEspacio`, `pocketEnVivoCortaUnaFraseLargaAlLlegarAlTope` y `poneMayusculaTambienTrasSignoDeApertura`). APK release arm64 **542.620.489 B**, MD5 `08fbf28f406903f228593da8953e33ed`, sin `testOnly`, en https://gofile.io/d/NDTKs5qe.

### 2026-12-15 — Voz: Supertonic vuelve a 6 pasos y prioridad al precargar; NPE y diagnóstico de cancelación de LiteRT

- **Rama**: `desarrollo`.
- **Qué**:
  - **Supertonic a 6 pasos por defecto** (`TtsSettingsStore.supertonicSteps` vuelve al valor validado en el Xiaomi; slider 5-12 y nota actualizada en `TtsSettingsDialog`). El log del 09:23 salió con `pasos=8`: mediana de RTF **1,14** y **84,7 ms/car** en 33 trozos con Gemma escribiendo y el móvil frío, frente a **0,83** y **59,5 ms/car** con 6 pasos en el log del 14/12 17:50 (mismo E4B/E2B como techo de CPU, sin calor). La proporción 8/6 = 1,33 coincide con el aumento; a 6 pasos vuelve a ir por delante del audio (~0,85). Si el valor 8 quedó guardado a mano en preferencias, hay que bajar el slider a 6 una vez.
  - **Prioridad de audio al precargar** (`TtsManager.precalentar`): antes creaba la sesión de ONNX Runtime sin subir el nice del hilo; los hilos propios del motor (Supertonic/Pocket) heredaban prioridad normal y competían de igual a igual con Gemma. Ahora se pone `THREAD_PRIORITY_AUDIO` antes de `engineFor`, igual que ya hacía `launchJob`.
  - **NPE en `applySystemPromptIfNeeded`** (`LlmChatViewModel.kt:661`): un chat nuevo sin prompt devuelve `Reason.NONE` con `previousState=null` y el `previousState!!` lanzaba NPE; el `catch` se lo tragaba sin guardar `liteRtWindows`, así que el turno siguiente creía ser el primero y recreaba la conversación con `FIRST_TURN` (historial=2). Ahora usa `previousState?.dropped ?: 0` y conserva la caché KV entre turnos.
  - **Diagnóstico de cancelación LiteRT** (`LlmChatViewModel`): `[DIAG]` registraba «terminó la respuesta (LiteRT no informa el motivo)» incluso al pulsar detener (`stop=true`, `CancellationException`). Se marca el modelo al pasar por `stopResponse` y el registro guarda «CANCELADA (el usuario o la app la cortó)».
  - **Descartado del log 09:23 (sin cambio de código)**: los 93 `AudioTrack: restartIfDisabled` son underruns reales pero inevitables cuando Pocket/Supertonic van a RTF>1 mientras suena el búfer de 2 s; bajar pasos y subir prioridad los reduce. El bloque de 1200 ms de Pocket que terminó a las 09:11:02.577 tras pulsar atrás se descarta por la guarda de `generación` (no se reproduce; sherpa no permite abortar su `generate` a medias). La memoria nativa de ~3,1 GB es Gemma LiteRT (~1,7 GB) + Pocket 24l (~1,4 GB de arena ONNX); el sistema tenía 3,2-4,2 GB libres y no hubo `lowMemory` en la sesión (el `LOW_MEMORY` de 02:02:33 es de un proceso anterior, pid 16107), y al salir de la conversación bajó a 379 MB.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario notó Supertonic más lento con el móvil frío y el texto muy adelantado; los datos del log confirman que el único cambio medible respecto a la configuración validada era `pasos=8` (más la falta de prioridad en la precarga). De paso se cierra el NPE que reiniciaba la conversación LiteRT en chats nuevos y el motivo falso en el diagnóstico.
- **Verificación**: `:app:testDebugUnitTest` en verde (**73 suites, 504 pruebas, 0 fallos**) y `:app:compileReleaseKotlin` correcto. APK release arm64 **542.620.489 B**, MD5 `1561a5019475dadfb04d3a1dd587cbf4`, sin `testOnly`, en https://gofile.io/d/Pk7vOVDm.

### 2026-12-15 — Voz: Pocket recibe frases cerradas (punto final) para no saltarse ni repetir texto

- **Rama**: `desarrollo`.
- **Qué**: `SherpaPocketEngine` pasa el texto por `pocketFinalStop()` antes de sintetizar: si el trozo acaba en `,`, `;`, `:`, `-`, `–` o `—` (los cortes por cláusula del modo en vivo), esa puntuación final se cambia por un punto. sherpa solo añade punto final si el texto acaba en letra o número, así que los trozos cortados en coma llegaban al modelo sin cierre; su propio `PreparePocketTtsText` avisa de que sin mayúscula inicial y punto final «se salta la primera palabra o repite y estropea la última». Test nuevo `PocketFinalStopTest`.
- **Evidencia (log 07:40, 10 pasos, hilos=2)**: 24 trozos con ms/car entre 26,7 y 276 (normal ~60): 53 car → 14,6 s (bucle), 60 car → 14,3 s, 28 car → 767 ms y 15 car → 400 ms (texto comido). Se mantienen `temperature = 0.3` y `min_char_in_sentence = 400` de la entrada anterior.
- **Ojo con la esa sesión**: la segunda mitad se probó con hilos=4 y Pocket subió a RTF 3,38 (frente a 1,9 con 2); conviene dejar Pocket en Auto (2). Además Gemma 4 E2B iba a 1,6-3,0 tok/s, no en frío (5,7-7,0).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaPocketEngine.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceDpdfNetTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: los cortes del modo en vivo acaban en coma; sin punto final Pocket se desestabiliza y se saltaba caracteres o producía trozos larguísimos.
- **Verificación**: `:app:testDebugUnitTest` en verde (**72 suites, 504 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `55aeed2a4920f957e96d26f029bf7a2a`, sin `testOnly`, en https://gofile.io/d/ev7FfjYy.

### 2026-12-15 — Voz: Pocket con temperature 0.3 y sin re-partir frases internas

- **Rama**: `desarrollo`.
- **Qué**: `SherpaPocketEngine` pasa ahora en `GenerationConfig.extra`, alineado con kyutai-labs/pocket-tts:
  - **`temperature = 0.3`** (su `DEFAULT_TEMPERATURE`; sherpa usa 0.7 si no se pasa): menos varianza de duración y menos probabilidad de desvaríos (el «30 car → 8,88 s» del log del 14/12).
  - **`min_char_in_sentence = 400`** (sherpa por defecto 30) y `max_char_in_sentence = 220`: sherpa parte el texto en frases y genera **cada una por separado** desde el prompt de voz; con 30, un trozo nuestro de 70 car con dos frases se convertía en dos generaciones. Así el trozo que ya troceamos va en una sola pasada.
  - Se mantiene `max_reference_audio_len = 12`.
- **Datos del log del 2026-12-15 00:19 (en frío)**: Gemma 4 E2B a 5,7-7,0 tok/s (normal); Pocket 24l hilos=2: pasos=5 RTF mediana 1,59 y pasos=10 RTF 1,56 (sin diferencia de velocidad, 10 pasos da 65 ms/car frente a 59 de 5 pasos); `primer bloque` 95 % en todos los trozos. El repo de Kyutai decodifica el audio en un hilo aparte mientras el LM genera (primer audio ~200 ms), pero sherpa-onnx genera **todos** los frames del LM y solo después decodifica (`GenerateSingleSentence`); eso no es configurable desde la app.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaPocketEngine.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: son los dos ajustes que sí se pueden hacer desde la app para acercar Pocket a la configuración recomendada por el autor sin cambiar de motor.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**72 suites, 502 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `ed9e39f9694f39a8b020ae67f8c05204`, sin `testOnly`, en https://gofile.io/d/VIjboWXT.

### 2026-12-14 — Voz: hilos Auto iguales para los tres motores y nota sobre Kokoro

- **Rama**: `desarrollo`.
- **Qué**: se revierte el Auto por motor para hilos (`autoKokoroThreads` eliminado): `ttsEngineThreads` vuelve a aplicar `autoTtsThreads` (mitad de los núcleos de rendimiento, tope 3 → **2** en el Xiaomi) a **Pocket, Supertonic y Kokoro por igual**, para que el valor no cambie según el modelo. El slider manual (1-8) sigue mandando sobre Auto para los tres. En la nota del slider se añade: «Kokoro gana con un par de núcleos más o con los mismos que el modelo de texto; si lo quieres exprimir, sube el slider». La ventana de trozo por motor (Pocket 70, Kokoro 80, Supertonic 150) se mantiene.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/TtsTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el Auto distinto para Kokoro hacía que la interfaz y el log cambiasen de valor al alternar de motor; se prefiere un único Auto y que quien quiera exprimir Kokoro suba el slider.
- **Verificación**: `:app:testDebugUnitTest` en verde (**72 suites, 502 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `3921399107fc2ebad1b55d79e9a59230`, sin `testOnly`, en https://gofile.io/d/1rMwTyyl.

### 2026-12-14 — Voz: ventana de trozo por motor y Kokoro con 4 hilos en Auto

- **Rama**: `desarrollo`.
- **Qué**:
  - **Ventana en vivo por motor**: `SpeechStreamer` acepta `maxLiveChars` (150 por defecto) y escala con ella los mínimos de cláusula (24 → 23) y de unión de minúsculos (40 → 35). `TtsManager.liveWindowFor`: **Pocket 70**, **Kokoro 80**, **Supertonic 150**. Motivo (logs del 14/12 con Gemma 4 E4B): Pocket y Kokoro entregan **un solo bloque al final** (primer bloque al 92-100 % del tiempo total) y con RTF ~1,2-1,5; trozos de 70-80 car bajan la espera del primer audio y los huecos a la mitad. Supertonic va a 0,4-0,6× y rinde mejor con frases largas.
  - **Hilos Auto por motor**: `autoKokoroThreads = núcleos de rendimiento con tope de 4` (Kokoro bajó de RTF 1,46 con 2 hilos a **1,19 con 4** con E4B escribiendo); Pocket y Supertonic siguen con `autoTtsThreads` (mitad de núcleos, tope 3 → 2 aquí). El slider manual (1-8) sigue mandando sobre Auto; la nota de la UI cambia según el motor activo.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechStreamer.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/TtsTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: con la ventana única de 150 car, los motores que entregan el audio al final acumulaban 10-14 s de espera por trozo; y Kokoro pierde un ~18 % de RTF si se le dejan solo 2 hilos.
- **Verificación**: `:app:testDebugUnitTest` en verde (**72 suites, 502 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `fca2e2291bb90cc2fd4122bff6b8df52`, sin `testOnly`, en https://gofile.io/d/kr8tciLN.

### 2026-12-14 — Voz: sliders de pasos e hilos con los rangos recomendados por los autores

- **Rama**: `desarrollo`.
- **Qué**:
  - **Sliders en vez de texto** en «Ajustes de voz»: los campos numéricos de pasos e hilos se guardaban en cada tecla (editar «2» sin borrar daba «23» y se guardaba 8, o el valor se quedaba en 2 sin querer). Ahora se mueven con slider, muestran el valor y la recomendación debajo.
  - **Pasos de Pocket**: slider **1–10, por defecto 1** (Kyutai, autor del modelo: `DEFAULT_SAMPLER_DECODE_STEPS = 1`, su cabeza es LSD de una pasada). Nota: sherpa-onnx usa 5 en sus ejemplos y 10 es la máxima calidad. `TtsSettingsStore.numSteps()` ya no fuerza 10 con la migración antigua: si el usuario guardó un valor se respeta y, si no, 1.
  - **Pasos de Supertonic**: slider **5–12, por defecto 8** (Supertone: «5 bajo a 12 alto, 8 por defecto; 10 alta calidad»). `supertonicSteps()` acota 5–12 (antes 4–12).
  - **Hilos TTS**: slider **0–8 con 0 = Auto y por defecto 0**: `autoTtsThreads(núcleos de rendimiento) = (n / 2).coerceIn(1, 3)` → 2 en el Xiaomi 2311DRK48G (4 de rendimiento, lo más rápido medido), 1 en móviles de 2 grandes y 3 con 6 u 8. Se puede fijar a mano 1–8 (el log muestra el número resuelto). El mismo valor va a Pocket, Supertonic y Kokoro (`ttsEngineThreads` en precarga y en trabajos).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/TtsTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el valor de pasos e hilos debía seguir al autor de cada modelo y no perderse al editar; en el log del 14/12 se vio que el «3» de hilos se quedó en 2 tras editar el campo.
- **Verificación**: `:app:testDebugUnitTest` en verde (**72 suites, 501 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `6f360f28913807354cc2e3c4e2709a73`, sin `testOnly`, en https://gofile.io/d/2yozLduJ.

### 2026-12-14 — Voz: DPDFNet por defecto en la Referencia y sin denoiser en tomas ya limpias

- **Rama**: `desarrollo`.
- **Qué**:
  - **DPDFNet por defecto en «Referencia»** (`VoiceLabConfig.dpdfnetReference = true` y migración única `ref_dpdfnet_v1` en `VoiceLabSettings.load`): DPDFNet conserva bastante mejor los agudos que RNNoise (medido sobre la Lola: 2-4 kHz 1,4 % frente a 1,2 %; 4-8 kHz 0,2 % frente a 0,1 %; el original es 2,0 % y 0,4 %). Si el AAR no trae DPDFNet, cae a RNNoise como antes. Quien apague el interruptor después conserva su elección.
  - **Sin denoiser en tomas ya limpias**: `VoiceCleaner.estimateSnrDb(x, sr)` público (SNR voz/fondo sin procesar) y `chooseReferenceDenoiser(..., sourceSnrDb)`: si el SNR es ≥ 40 dB (`CLEAN_SNR_DB`) la referencia se guarda **sin denoiser** (cadena de efectos + pausas naturales). En una fuente ya limpia (Lola: ~66 dB) RNNoise y DPDFNet solo restaban detalle; la variante sin denoiser es la más fiel al original. En grabaciones con ruido normal manda DPDFNet.
  - **UI**: el interruptor «Usar DPDFNet en la referencia» explica que es por defecto y que las tomas limpias se guardan sin denoiser; el paso 4 lo indica cuando aplica.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceDpdfNet.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceCleaner.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLabSettings.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceDpdfNetTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceCleanerTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el defecto guardaba RNNoise (el denoiser que más agudos recorta) y lo aplicaba también a fuentes ya limpias.
- **Verificación**: `:app:testDebugUnitTest` en verde (**72 suites, 500 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `76c5655667d5f19188c6d914cfd1f32e`, sin `testOnly`, en https://gofile.io/d/3mUB2FTD.

### 2026-12-14 — Voz: la puerta de efectos cortaba la segunda mitad de la toma (Lola salía a 3,3 s)

- **Rama**: `desarrollo`.
- **Bug**: `VoiceFx.gate()` calculaba los tramos de la puerta con `sr / 100` (10 ms) pero `VoiceCleaner.frameRms` devuelve tramos de `sr / 50` (20 ms). El índice `i / frame` avanzaba al doble y se salía de la tabla **a mitad del audio**: desde ahí comparaba contra el último tramo (el silencio del final) y bajaba la puerta al 5 % sobre toda la segunda mitad de la frase. El VAD de `VoiceCleaner` veía esa mitad como silencio y la recortaba. Con la Lola original (9,55 s, ~6,5 s de voz) las cuatro variantes (Referencia, Limpia, RNNoise, DPDFNet) salían a ~3,35 s con la frase cortada a mitad de palabra; además `gateReducedPct` daba siempre 100 % porque multiplicaba por `frame` un contador de muestras.
- **Arreglo**: mismo tramo de 20 ms que `frameRms` en `gate()` y porcentaje `closed * 100 / muestras` (sin multiplicar por `frame`). El resto de la cadena (márgenes de 150 ms en `VoiceCleaner`, 60 ms en `VoiceFx.trim`, 24 kHz de salida, DPDFNet/RNNoise sobre la toma completa) ya era correcto.
- **Verificación con la Lola original** (test temporal con `VoiceFx.apply` + `VoiceCleaner.clean`): FX 6,58 s (antes ~3,3 s), puerta activa 10,6 % (antes 100 %), resultado 6,37 s con 5,22 s de voz detectada. Test nuevo: `laPuertaNoCierraLaSegundaMitadDeUnaTomaConSilencioAlFinal`.
- **Nota**: las voces guardadas antes del arreglo siguen cortadas; hay que reprocesarlas desde la toma original y volver a guardarlas (en «Tomas» conserva el original).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceFx.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceFxTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: sin este arreglo ninguna variante de Voice Studio servía como referencia de Pocket TTS (frase truncada); con él las cuatro conservan la frase completa.
- **Verificación**: `:app:testDebugUnitTest` en verde (**72 suites, 497 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `daded126d690c05d2c730ad30e8616cb`, sin `testOnly`, en https://gofile.io/d/rbMihTCM.

### 2026-12-14 — Voz: validación en dispositivo y retirada del respaldo

- **Qué**: el usuario validó la APK del commit `8a2b274` (MD5 `542e7f79a411f4117c26ba3c6cc2b15b`, https://gofile.io/d/eZO5ok3A) con Supertonic a 6 pasos y 2 hilos, escuchando 10 minutos seguidos con Gemma 4 E4B (litertlm): sin cortes bruscos, sin silencios largos y con puntuación natural. El limitante pasa a ser el modelo de chat. A petición suya se retira la copia de seguridad: etiqueta `respaldo-voz-55e5d65` borrada en local y en origin, y carpeta `~/Descargas/respaldo-voz-55e5d65/` eliminada. Sin cambios de código.
- **Archivos**: `analisis/CAMBIOS.md`.
- **Por qué**: el estado validado queda en `8a2b274`; no hace falta conservar el respaldo.

### 2026-12-14 — Voz: cortes en puntuación (ventana 150, sin dos puntos, paréntesis sin comas)

- **Rama**: `desarrollo`.
- **Copia de seguridad**: etiqueta `respaldo-voz-55e5d65` (empujada a origin) y copia de `SpeechStreamer.kt`, `SpeechText.kt`, `TtsManager.kt`, `SpeechStreamerTest.kt`, `CAMBIOS.md` y `PLAN_PRUEBAS.md` en `~/Descargas/respaldo-voz-55e5d65/`.
- **Qué**:
  - **Ventana de corte en vivo 90 → 150 caracteres** (`MAX_LIVE_CHARS`): si el modelo no ha terminado la frase, se busca la última coma o punto y coma dentro de 150 car en vez de 90; el corte por espacio queda solo como último recurso si no hay ninguna puntuación en toda la ventana. El primer trozo no cambia.
  - **Los dos puntos ya no cierran trozo**: una lista («…dos grupos: África es…») sigue en el mismo trozo hasta la siguiente coma o punto; antes el trozo acababa en `:` con caída de punto y sonaba a fin de frase.
  - **Paréntesis, corchetes y llaves → espacio, no coma**: `normalizeChars` los sustituía por `, ` e inventaba pausas («la tecnología, navegación, impresión, se difundió»).
  - **El punto de una lista no es final de frase**: «1. África…», «### 2. …» o «**3.** …» ya no se parten en el «1.» (nuevo `isListMarkerDot`); los decimales y los puntos suspensivos siguen protegidos.
  - Se mantiene el mínimo de cláusula (24 car) para no trocear en comas demasiado tempranas.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechStreamer.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechText.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechTextTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: los cortes a mitad de cláusula hacían que el motor cerrara la entonación como un punto y sonaba a lectura sin puntuación; con frases largas del modelo de chat, la ventana de 90 car llegaba antes que la coma siguiente.
- **Verificación**: `:app:testDebugUnitTest` en verde (**72 suites, 496 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `542e7f79a411f4117c26ba3c6cc2b15b`, sin `testOnly`, en https://gofile.io/d/eZO5ok3A.

### 2026-12-14 — Voz: trozo minúsculo retenido (voz muda) y OOM al guardar el WAV

- **Rama**: `desarrollo`.
- **Bug 1 (voz muda 60 s)**: cuando el corte caía en un final de frase que dejaba un trozo minúsculo («interno sólido).») y la frase siguiente era larga (>90 car), `safeCut` volvía a cortar siempre en el mismo sitio y `push` retenía ese trozo esperando unirlo con el siguiente… que nunca llegaba a ser un trozo. Resultado: el troceador clavado y todo el texto posterior retenido. En el log del 14/12 se ve «302 / 1532 caracteres retenidos» (10:11:46 y 10:12:16) y 61 s sin voz. Ahora, en cuanto hay 40 car detrás, el trozo minúsculo se une con el arranque de la frase siguiente cortando **por un espacio** (nunca a mitad de palabra: «s|i» sonaba «s i»).
- **Bug 2 (corte por OOM a los 10 min)**: el reproductor guardaba toda la lectura en un `ArrayList<Float>` para exportar el WAV; `toFloatArray()` pedía 44,8 MB de golpe y reventaba (`OutOfMemoryError` en `playBlocks`, 10:16:04), lo que paraba la voz con «Voz: no se pudo reproducir». Ahora se guarda en **PCM16** (2 B/muestra, la mitad) y con tope de **180 s**; el WAV exportable de lecturas más largas se trunca a 3 min en vez de tumbar la app.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechStreamer.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: eran los dos cortes que quedaban en las pruebas reales: uno silencioso a mitad de respuesta (trozo minúsculo) y otro al final de una lectura larga (RAM).
- **Verificación**: `:app:testDebugUnitTest` en verde (**72 suites, 493 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `bbd588b99f71e148228f2075d72fd5ee`, sin `testOnly`, en https://gofile.io/d/jBfEFrdb.

### 2026-12-14 — Corrección del diagnóstico: el atasco era el salto de párrafo

- **Qué**: la entrada de abajo atribuía el silencio a la narración con alcance «Solo diálogo». El texto real de un chat libre (enviado por el usuario) demuestra que el troceador se atasca en el **salto de párrafo**: `safeCut` encuentra el `\n` final de un `\n\n` y devuelve un corte de 2 caracteres; ese prefijo no tiene nada pronunciable, `push` lo interpretaba como «espera a más texto» y no avanzaba, así que todo el resto de la respuesta se retenía hasta `liveEnd`. Pasa igual en Supertonic y en Pocket y explica los 84-106 s mudos de los logs: el último trozo antes del silencio era «es uno de los temas más fascinantes del universo.» y lo siguiente empezaba con `\n\n`.
- **Arreglo**: ya estaba en `af7fd8c` (avanzar cuando el prefijo no tiene nada que decir, y alargar el corte hasta el cierre de una comilla abierta). Se añade una prueba con el texto real: `aBlankLineBetweenParagraphsDoesNotStall`, que exige que el párrafo posterior salga **en vivo** (no en `finish`) y que también funcione tras una regla `---` y un encabezado `###`.
- **Archivos**: `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Verificación**: `:app:testDebugUnitTest` en verde (**72 suites, 492 pruebas, 0 fallos**).

### 2026-12-14 — Voz: el troceador ya no se atasca en la narración y «atrás» corta de verdad

- **Rama**: `desarrollo`.
- **Bug 1 (voz muda con «Solo diálogo»)**: cuando el alcance de la voz es «Solo diálogo» y el modelo escribe un bloque de narración, `SpeechText.extract` no devuelve nada para ese prefijo, `SpeechStreamer.push` lo interpretaba como «espera a más texto» y **no avanzaba**. El troceador se quedaba clavado en ese bloque: todo el diálogo posterior se retenía hasta `liveEnd`, así que la voz callaba 1-2 minutos y luego soltaba la respuesta de golpe. Evidencia en los logs del 14/12: Pocket mudo 08:43:10→08:44:56 (106 s) y Supertonic 08:52:47→08:54:11 (84 s), con la generación viva. Ahora, si el prefijo no tiene nada que decir, se avanza (se descarta) en vez de esperar; si hay una **comilla abierta**, se alarga el corte hasta su cierre (o se espera si aún no ha llegado) para decir la frase entera. Además `liveFeed` apunta cada 30 s «N caracteres retenidos» si el texto crece sin salir voz.
- **Bug 2 («atrás» no paraba la voz)**: `liveCancel()` solo cerraba la cola de texto; el material ya encolado (con Pocket hay minutos de cola) seguía leyéndose y el audio ya escrito, sonando. Ahora vacía la cola y llama a `stop()`, que corta el trabajo y el reproductor. Esto explica que tras pulsar atrás la voz siguiera 6 minutos en el log de las 08:44.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechStreamer.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechText.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: en las pruebas con Supertonic y Pocket la voz "se perdía" a mitad de respuesta y solo volvía al terminar el modelo; no era la síntesis ni el modelo, era el troceador atascado en un bloque no locutable.
- **Verificación**: `:app:testDebugUnitTest` en verde (**72 suites, 491 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `dbffcb600f9e3f35e18337444f852db8`, sin `testOnly`, en https://gofile.io/d/0Xp6HQTB.

### 2026-12-14 — Voz: la lectura en vivo ya no se pierde y sigue al modelo por cláusulas

- **Rama**: `desarrollo`.
- **Qué**:
  - **La voz ya no se pierde a mitad de respuesta.** El productor de voz en vivo se cerraba solo si pasaban 120 s sin trozos nuevos; una respuesta con un pensamiento largo (el log del 14/12 muestra 111 s entre el segundo trozo y el final) lo cerraba, y todo el texto posterior se quedaba mudo aunque siguiera apareciendo en el chat. Ahora: (a) el límite sube a **5 min**, (b) cada `liveFeed` refresca un latido aunque no produzca trozo, (c) el objeto `Live` marca `running=false` cuando su productor termina y (d) `liveEnd()` comprueba ese estado: si el lector ya se cerró, **lee el resto en un trabajo nuevo** en vez de encolarlo en una cola sin lector.
  - **Troceado en vivo por cláusulas cada ~90 caracteres** (mínimo 24), en vez de esperar a la frase completa. Con el modelo escribiendo a 3,7-5,9 palabras por segundo, esperar al punto dejaba silencios de 10-30 s; con 2 hilos el motor sintetiza a la mitad de tiempo real, así que los trozos cortos ya no cuestan colchón. Sin coma utilizable se corta por el último espacio a partir de 60 caracteres; el tope duro sigue en 220.
  - **Log del pensamiento**: en `AGLlamaPerf` se apunta «voz: el modelo piensa; la lectura en vivo espera» y «voz: fin del pensamiento», para casar los silencios con el estado real del modelo.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechStreamer.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el log del 2026-12-14 (pasos 4-6, 2 hilos) muestra RTF de 0,34-0,62 en Supertonic y generaciones de 500-780 trozos a 3,7-5,9 t/s: el cuello de botella ya no es la síntesis sino el modelo de chat, y el corte de 120 s mataba la voz justo en las respuestas largas.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**72 suites, 489 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `61da1408061bef3592466721aad9bd80`, sin `testOnly`, en https://gofile.io/d/p7BKkW79.

### 2026-12-14 — Voz: pasos de Supertonic, 2 hilos por defecto y prioridad de audio

- **Rama**: `desarrollo`.
- **Qué**:
  - **Pasos de Supertonic en Ajustes**: el motor ya aceptaba `numSteps` pero `TtsManager` le pasaba 8 fijos y el campo estaba oculto para Supertonic. Ahora hay un ajuste propio (4-12, 8 por defecto) y se muestra en «Ajustes de voz» solo con Supertonic activo. Pocket conserva su escala 1-10 y Kokoro sigue sin pasos (no es un modelo de difusión: una sola pasada).
  - **2 hilos por defecto**: `TtsSettingsStore.ttsThreads()` arranca en 2 en vez de 0 (automático = 4). Medido en el Xiaomi 2311DRK48G: el RTF de Supertonic pasa de ~1,0-1,2 con 4 hilos a **0,72-0,78** con 2, porque el LLM se queda con los otros núcleos. Quien ya tuviera un valor guardado lo conserva.
  - **Prioridad de hilo de audio**: el hilo de síntesis se marca `THREAD_PRIORITY_AUDIO` y el del reproductor `URGENT_AUDIO`. Ataca los picos de 1,2-3,6× de un trozo cuando el LLM le robaba la CPU.
  - **Métrica de colchón honesta**: el log deja de usar «cola» (bajaba a 0 en cuanto el reproductor cogía el bloque, aunque quedaran segundos sonando) y pasa a «colchón X ms» = audio escrito − audio ya reproducido. Además apunta `bloques N` y `primer bloque X ms` por trozo, para confirmar si el motor entrega el audio al final (Supertonic lo parece) o lo streamea.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el log del 2026-12-13 mostró que con 4 hilos Supertonic iba a RTF ≈ 1,0 (produce lo justo) y los huecos de 6-10 s eran el tiempo entero de síntesis del trozo siguiente.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**72 suites, 488 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `59c0a18f7cf14f8ea31053d044364745`, sin `testOnly`, en https://gofile.io/d/sQpoW6t9.

### 2026-12-12 — Voz: reproducción por adelantado, frases completas y menos silencios

- **Rama**: `desarrollo`.
- **Qué**:
  - **Reproducción por adelantado (lookahead)**: `TtsManager` pasa de un solo hilo a dos. Uno sintetiza y deja el audio en una cola; otro lo escribe en el `AudioTrack` al ritmo real. Mientras suena un trozo, el motor ya fabrica el siguiente, así que los huecos entre frases dejan de depender de que cada trozo tarde menos que su propio audio. La cola tiene un tope de ~30 s de audio y el búfer del `AudioTrack` sube de 1 a 2 s. No se espera a llenar un colchón antes de sonar: se arranca con el primer bloque para no sumar latencia al primer audio.
  - **Troceado por frase**: `SpeechStreamer` mantiene el primer trozo corto (primera cláusula o 5 palabras) pero, a partir de ahí, entrega la frase completa hasta `. ! ? …` o salto de línea, en vez de cortar por comas. Con el lookahead ya no hace falta cortar por coma, y la frase entera amortiza el coste fijo de cada arranque del motor y conserva la entonación de la coma dentro del texto. Tope de 220 caracteres para frases sin puntuación (corta por la cláusula o el espacio más cercano).
  - **Trozos minúsculos**: `SpeechText.isTiny`/`mergeTiny` unen los trozos de menos de 8 caracteres o 3 palabras con su vecino (en la lectura completa y en la de voz en vivo). En vivo, un trozo minúsculo al final de lo generado se retiene hasta que llegue la frase siguiente (o el final del mensaje), porque sintetizarlo solo cuesta hasta ~1,3 s de relleno del motor en Supertonic.
  - **Recorte del silencio inicial**: `PcmHeadTrim` quita los 50-250 ms de nada con los que arrancan los motores (deja 5 ms de pre-roll), con un tope de espera de 300 ms. El final del trozo no se toca: es la pausa natural tras la frase.
  - **Trozos vacíos**: si un trozo devuelve 0 muestras (visto en Kokoro, Supertonic y Pocket), se parte por la mitad y se reintenta una vez en vez de perder 5-8 s en silencio.
  - **Log** `AGLTts`: «X car → N muestras (Y ms de audio) en Z ms (cola C ms, …)». `Z` es ahora el coste real del motor (antes incluía las esperas de `AudioTrack`) y `C` dice cuánto audio va sintetizado por delante de lo que suena.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PcmHeadTrim.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechStreamer.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechText.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/PcmHeadTrimTest.kt` (nuevo), `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechPolishTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: con Supertonic a ~1,05× tiempo real los cortes entre frases se debían a que el audio se quedaba sin datos, no a las comas; y cortar por coma hacía pagar el relleno fijo del motor en cada cláusula (peor en las de 2-6 caracteres).
- **Riesgo**: dos hilos de voz (síntesis y reproducción) conviviendo; si el reproductor falla, el sintetizador se detiene y se vacía la cola. `precalentar()` no toca el motor con una lectura en marcha. Más RAM mientras se lee (cola de audio, ~30 s máx.).
- **Verificación**: `:app:testDebugUnitTest` en verde (**72 suites, 488 pruebas, 0 fallos**). APK release arm64 **542.620.489 B**, MD5 `901e10e6a13936f18c1b291f8bede880`, sin `testOnly`, en https://gofile.io/d/vJpgGIOF.

### 2026-12-11 — Modo llamada: precarga de ASR y TTS, y latencia del turno en el log

- **Rama**: `desarrollo`.
- **Qué**:
  - **Precarga del dictado**: al abrir el chat se precarga el motor activo, no solo Whisper. Kroko (`SherpaStreamingDictation`) y Parakeet (`SherpaOfflineDictation`) cargan en un hilo aparte sin abrir el micrófono, así el primer turno no paga la carga (Parakeet son ~650 MB). La carga está protegida con un cerrojo: si el dictado empieza durante la precarga, espera en vez de cargar dos veces; `release()` no suelta el modelo a mitad de carga.
  - **Precarga del motor de voz**: `TtsManager.precalentar()` carga Kokoro/Supertonic/Pocket con la voz actual al abrir el modo pro o activar el altavoz. La selección del motor se extrajo a `engineFor()` (la usan tanto la precarga como `launchJob`). En modo llamada el motor ya no se descarga por inactividad; al cerrar la llamada se libera a los 2 min.
  - **Latencia en el log** (`AGLlamaPerf`): nuevo `VoiceLatency` con «voz→envío X ms» y «voz→primer audio X ms» por turno, más «Motor de voz precargado en X ms». Sirve para comparar precargas y el futuro cierre de turno a ~650 ms.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/VoiceLatency.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaStreamingDictation.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaOfflineDictation.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrDictationViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaOfflineDictationViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreeButton.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/VoiceProOverlay.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el primer turno de una llamada pagaba la carga del ASR (2-5 s con Parakeet) y el primer audio pagaba la del TTS (0,5-3 s).
- **Riesgo**: el ASR precargado retiene su RAM mientras el chat está abierto (149 MB Kroko, ~650 MB Parakeet); solo se precarga el motor elegido y se libera al cerrar el chat. Si se sale con la precarga a medias, se conserva el modelo en vez de liberarlo (mejor memoria ocupada que un fallo nativo).
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 479 pruebas, 0 fallos**). APK release arm64 **542.604.105 B**, MD5 `a23f55abfc1623bc94bedbb378d0ccf1`, sin `testOnly`, en https://gofile.io/d/PA0qA2R3.

### 2026-12-11 — TTS: primer trozo en la coma y máximo de 16 palabras

- **Rama**: `desarrollo`.
- **Qué**:
  - El primer trozo de voz ya no se corta a las 5 palabras: **espera a la primera coma hasta 10 palabras** y, si no llega ninguna, arranca a las 5. Así «El amor es un vínculo | profundo de afecto,» deja de partirse.
  - `MAX_NEXT_WORDS` sube de 12 a 16: una frase de 14 palabras con punto final ya no se parte en 12 + 2 («…puesto en | una obra.»). El punto suele llegar 1-2 palabras después del límite.
  - El mínimo de 6 palabras para las comas siguientes se queda igual: es lo que agrupa las listas cortas («emociones, cuidado, respeto y,» en un solo trozo).
  - El ejemplo de 53 palabras pasa de 7 trozos (5/10/6/8/10/12/2) a **6 trozos (8/7/6/8/10/14)**, sin fragmentos de dos palabras.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SpeechStreamer.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/SpeechStreamerTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: la primera cláusula salía partida por el corte de emergencia y la última frase se partía antes del punto; las comas son la frontera natural para el TTS en vivo.
- **Coste**: el primer audio espera 3 palabras más de generación (~0,2-0,3 s). En texto sin comas el primer trozo sale al llegar a 10 palabras en vez de 5, pero el troceado es el mismo (5 + resto).
- **Verificación**: `:app:testDebugUnitTest` en verde (**71 suites, 479 pruebas, 0 fallos**), incluida una prueba con el ejemplo completo carácter a carácter. APK release arm64 **542.604.105 B**, MD5 `6bbc18ae958a997cf228fe25bcd9384d`, sin `testOnly`, en https://gofile.io/d/o3utKKoK.

### 2026-12-11 — Whisper: pestañas Multilingüe/Inglés, 12 variantes `.en` y selector de idioma plegado

- **Rama**: `desarrollo`.
- **Qué**:
  - La lista de modelos deja de tener el filtro «Inglés» arriba y pasa a **dos pestañas a lo ancho**: **Multilingüe** (por defecto) e **Inglés**. Cada pestaña tiene su propia tarjeta de recomendado según RAM y sus familias con la hoja de variantes.
  - En la pestaña **Inglés** solo aparecen Tiny, Base, Small y Medium (Turbo y Large v3 son únicamente multilingües) con **English f16, English q8_0 y English q5_1** (q5_0 en Medium): 12 entradas nuevas con el tamaño real del repositorio.
  - `variantOf()` ya no devuelve «English»: devuelve la cuantización real (`f16`/`q8_0`/`q5_1`/`q5_0`) y `isEnglish()` mira el nombre del archivo. Así la hoja muestra «English q8_0 · Calidad» sin filas repetidas.
  - `recommendedFor(ramGb, models, english)` recomienda dentro de la pestaña activa.
  - **Idioma de Whisper plegado**: un solo chip «Idioma: Automático» que al tocarlo abre un buscador y la fila de idiomas. Sin búsqueda se ven 20 idiomas curados y un aviso de que faltan otros; con búsqueda se filtran los **99 idiomas de Whisper** por nombre en español o código (`pt`, `fines` sin tilde). El idioma elegido se recuerda entre sesiones.
  - Con un modelo `English` activo el selector desaparece y se avisa de que solo transcribe en inglés; al volver a un multilingüe reaparece con el idioma guardado. La pestaña elegida también se recuerda.
  - «Voz a texto» (Archivo) muestra el nombre del idioma («Español») en vez del código (`es`).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperCatalog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SttModels.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttSettingsSection.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttAppScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/WhisperCatalogTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/SttModelsTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario quería las variantes de inglés sin un filtro que ensuciaba la cabecera y un selector de idioma que no ocupara media pantalla; además faltaban los cuants de las versiones `.en`.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 476 pruebas, 0 fallos**). APK release arm64 **542.604.105 B**, MD5 `6dccd8bf8870f1e2ff8b20c0fd7d0df6`, sin `testOnly`, en https://gofile.io/d/oPky7WTc.

### 2026-12-11 — Whisper: q8_0 también en Medium y Turbo

- **Rama**: `desarrollo`.
- **Qué**:
  - Añadidos **Whisper Medium (q8_0)** (~785 MB) y **Whisper Large v3 Turbo (q8_0)** (~833 MB). Ya se pueden elegir desde la hoja de la familia como perfil «Calidad».
  - Medium y Turbo **no tienen q5_1** en el repositorio oficial: su versión ligera es **q5_0** (~514/547 MB). Tiny, Base y Small sí tienen q5_1.
  - **Large v3** solo existe en **f16** (~2,88 GB): no hay q5_0/q8_0 publicados. Para el perfil grande se usa **Turbo**, que sí tiene q5_0/q8_0.
  - La recomendación para móviles de más de 12 GB pasa a **Medium q8_0**, después Small f16 y Turbo q8_0.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperCatalog.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/WhisperCatalogTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: el usuario preguntó por los quants de rápido/calidad en Medium, Turbo y Large; faltaban q8_0 en Medium/Turbo y Large no tiene comprimidos.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 472 pruebas, 0 fallos**). APK release arm64 (**542.571.337 B**, MD5 `e82091e36eee876e8b3005364a736042`, sin `testOnly`) en https://gofile.io/d/FIw4VJov.

### 2026-12-11 — Modelos de voz agrupados, q8_0 y TTS por cláusulas

- **Rama**: `desarrollo`.
- **Qué**:
  - **Pantalla de modelos agrupada**: en «Voz a texto → Modelos» las variantes Whisper se agrupan por familia (Tiny/Base/Small/Medium/Large) con una sola fila por familia; al tocarla se abre una hoja con las variantes. Se añaden **q8_0** (Tiny/Base/Small), se ocultan las «English» por defecto con un filtro, se marca la variante activa y se muestra una tarjeta **recomendada según RAM**. Añadir cuantizaciones ya no alarga la lista.
  - **TTS en vivo de verdad**: `SpeechStreamer` ya no espera a un punto ni retiene la última frase. Empieza por la **primera cláusula** (coma/dos puntos) o por **5 palabras** si el modelo escribe un párrafo sin puntuación; luego entrega frases completas. No corta a mitad de palabra si el texto aún se está escribiendo. Esto hace que el TTS arranque en «Hola, un gusto…» en vez de esperar al bloque entero.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttSettingsSection.kt`, `.../asr/WhisperCatalog.kt`, `.../data/characters/SpeechStreamer.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/WhisperCatalogTest.kt`, `.../data/characters/SpeechStreamerTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el catálogo plano se volvía pesado con cada cuantización y el TTS solo hablaba al terminar el bloque; el usuario quiere equilibrio calidad/velocidad y que la voz empiece antes.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 472 pruebas, 0 fallos**; nuevas de familias/q8_0/recomendado y del streamer por cláusulas). APK release arm64 (**542.571.337 B**, MD5 `85dd3cd36c85377fa8eba00528da5a8a`, sin `testOnly`) en https://gofile.io/d/3mMEsn9q.
- **Pendiente**: precargar Parakeet/streaming, bajar el cierre de turno a ~650 ms y precargar también el motor TTS.

### 2026-12-11 — Voz: precarga de Whisper, modelos q5_1 y orbe con la voz real

- **Rama**: `desarrollo`.
- **Qué**:
  - **Whisper se precarga** al abrir el chat (si es el motor activo): `WhisperDictationViewModel.preparar()` llama a `WhisperTranscriber.preparar()` en segundo plano y deja el modelo caliente; el primer turno ya no paga la carga. Se avisa «Cargando Whisper…».
  - Nuevos modelos **Whisper Tiny (q5_1)** (~31 MB) y **Whisper Base (q5_1)** (~57 MB): cargan mucho más rápido y ocupan menos que los completos; Small q5_1 (~181 MB) ya estaba.
  - **Orbe del modo pro con voz real**: la amplitud del micrófono (streaming, Parakeet, Whisper y sistema) se pasa por `HandsFreeButton` y escala el orbe; mientras el motor carga o transcribe, el orbe se atenúa y muestra el estado («Cargando voz local…», «Cargando Whisper…», «Transcribiendo…»). Antes `AsrDictationViewModel` ignoraba la amplitud.
  - Al hablar, el orbe crece; en silencio respira suave; al responder el personaje pulsa con el TTS (la amplitud real del TTS aún no se captura).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrDictationViewModel.kt`, `.../WhisperDictationViewModel.kt`, `.../WhisperTranscriber.kt`, `.../WhisperTurnDictation.kt`, `.../WhisperCatalog.kt`, `.../ui/common/chat/HandsFreeButton.kt`, `.../VoiceProOverlay.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario quiere reducir la carga de Whisper, modelos más ligeros y que el orbe indique de verdad cuándo se está escuchando/hablando.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 468 pruebas, 0 fallos**).

### 2026-12-11 — Whisper: crash al cambiar de modelo (use-after-free)

- **Rama**: `desarrollo`.
- **Qué**:
  - `WhisperTranscriber` ahora mantiene el **mutex durante toda la transcripción**, no solo al cargar/elegir el modelo. Antes, cambiar de Whisper Small a Base/Tiny mientras un hilo nativo seguía calculando liberaba los pesos en uso; el SIGSEGV caía en `ggml_vec_dot_f16` (el log muestra `Model freed` y la carga del nuevo modelo justo antes del crash).
  - `close()` ya no libera en seco: si hay una transcripción en curso, espera y libera en segundo plano.
  - `WhisperTurnDictation` añade un **token por turno**: un worker viejo no entrega su resultado al turno nuevo ni marca el estado del turno actual.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperTranscriber.kt`, `.../WhisperTurnDictation.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario cambió de Whisper Small a un modelo más pequeño porque cargaba lento y la app crasheó. No era el modelo tiny: era una condición de carrera al liberar el modelo anterior mientras se transcribía.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 468 pruebas, 0 fallos**). APK release arm64 (**542.538.569 B**, MD5 `8e40495d4b1af32ac068d9551cf00a50`, sin `testOnly`) en https://gofile.io/d/P2bsWVRu.

### 2026-12-11 — Chat: modo conversación (pro) a pantalla completa

- **Rama**: `desarrollo`.
- **Qué**:
  - Nuevo **modo pro** desde el icono de llamada junto al micrófono del campo: pantalla completa sobre el mismo chat (no crea otra conversación), con **orbe animado**, estado (*Escuchando / Pensando / Hablando*), nombre del hablante actual y **transcripción visible por defecto** con interruptor **Minimal** que la oculta.
  - **Auto-escucha y auto-envío**: reutiliza el bucle de manos libres; al callar se transcribe, se envía y el TTS lee la respuesta. Se fuerza `TtsManager.voiceMode` para leer aunque la lectura automática esté apagada y para usar TTS en vivo; también en el chat libre (antes solo roleplay).
  - Controles: micrófono (el mismo botón de manos libres), altavoz on/off, teclado (vuelve al chat para escribir) y cerrar. Al salir, los mensajes siguen en el chat.
  - En escenas muestra el **hablante actual** y espera 900 ms antes de reabrir el micrófono, para no cortar los turnos de grupo/encadenado.
  - Límites de esta fase: una sola voz para toda la escena (voces por bloque después), sin escribir dentro del pro (el teclado vuelve al chat; la entrada simultánea voz+texto queda para después) y sin barge-in real.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/VoiceProOverlay.kt` (nuevo), `.../HandsFreeButton.kt`, `.../ChatPanel.kt`, `.../MessageInputText.kt`, `.../tts/TtsManager.kt`, `.../ui/llmchat/LlmChatViewModel.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario quiere dos modos: básico (dictado al campo) y pro (llamada con orbe y auto-envío), empezando por el básico ya hecho.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 468 pruebas, 0 fallos**). APK release arm64 (**542.522.185 B**, MD5 `06ccf9441d039eb0d8828262b765fbeb`, sin `testOnly`) en https://gofile.io/d/qV2UOo54.

### 2026-12-10 — Chat: dictado básico al campo y micrófono a la derecha

- **Rama**: `desarrollo`.
- **Qué**:
  - **Modo básico**: el micrófono del chat ahora **dicta al campo** con un toque (otro toque detiene). Los parciales aparecen en el mensaje, el texto final se queda ahí y **no se envía solo**: lo editas y pulsas Enviar como si lo hubieras escrito.
  - Usa el motor de dictado local activo (streaming, Whisper o Parakeet). Sin modelo local avisa en vez de abrir el reconocedor del sistema en bucle. Al empezar a dictar se corta el TTS si estaba hablando.
  - **Micrófono a la derecha**, junto al botón de enviar, en la fila de controles del campo; antes quedaba centrado. El campo de texto sigue arriba.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreeButton.kt`, `.../ChatPanel.kt`, `.../MessageInputText.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario quiere el modo básico como WhatsApp/Gemini/Grok (dictado al campo, sin auto-envío) y los controles con el micrófono al lado, no en el centro. El modo pro (pantalla de llamada) queda para la siguiente fase.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 468 pruebas, 0 fallos**). APK release arm64 (**542.489.417 B**, MD5 `3b51b5cc38c90d1d5a531ffaef0beae5`, sin `testOnly`) en https://gofile.io/d/CSTV7A0g.

### 2026-12-10 — Escena: el narrador conserva sus corchetes al pintar

- **Rama**: `desarrollo`.
- **Qué**: `SceneMessageText` ya no hace `removeSurrounding("[", "]")` en los bloques del narrador. Los `[...]` se ven en cursiva, tanto los del modelo como los que escribe el usuario (`Narrador: [De pronto…]`). Los `[acción]` de un personaje siguen convirtiéndose a `*acción*`; los enlaces markdown se respetan. Se actualiza el checklist.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/SceneMessageText.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario escribió una línea de narrador con corchetes y la app los ocultaba al pintar; parecía que el narrador se había roto. El texto se guardaba bien, como mostró el export, pero la vista los quitaba.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 468 pruebas, 0 fallos**). APK release arm64 (**542.489.417 B**, MD5 `86fd3f7e7b47a5551395073d5f8e3a42`, sin `testOnly`) en https://gofile.io/d/O35n2WOa.

### 2026-12-09 — Escena: fuerza la reconstrucción del prompt y ejemplo de corchetes

- **Rama**: `desarrollo`.
- **Qué**:
  - El prompt guardado de una escena se considera viejo si no contiene la marca del formato nuevo (`Format:\n- Each line`) y el ejemplo `characters never use [ ]`. Al abrir la escena se reconstruye **una vez**; una escena nueva ya nace con el prompt simplificado.
  - Se añade al formato una línea de ejemplo negativo: `Ejemplo: Nombre: *sonríe* "Hola."` y «characters never use [ ]», para que los modelos pequeños no copien el estilo del narrador.
  - Si aun así el modelo escribe `[acción]` en un bloque de personaje, el filtro y el pintado lo convierten a `*acción*` (ya estaba); el problema de verlo en crudo era que la app instalada era anterior a ese cambio.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `.../data/local/ChatRepository.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`.
- **Por qué**: el usuario borró y recreó la escena, pero seguía viendo el prompt viejo y los `[]`; el APK instalado no tenía todavía el prompt simplificado. Además, las escenas existentes no se reconstruían porque el chequeo de versión no detectaba el cambio de formato.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 468 pruebas, 0 fallos**). APK release arm64 (**542.489.417 B**, MD5 `fdc2faa68cbaeabbe11ace56c8576ef8`, sin `testOnly`) en https://gofile.io/d/sK9zfWEL.

### 2026-12-09 — Escena: turnos de grupo configurables (0–3) con encadenado

- **Rama**: `desarrollo`.
- **Qué**:
  - Nuevo ajuste por escena **«Turnos de grupo tras mi mensaje»**: 0, 1, 2 o 3; por defecto **1**. Se guarda en `Scenario.groupTurns` (JSON) y se edita con chips en el editor.
  - Tras tu mensaje responde el principal (como Natural) y después, hasta N turnos extra de otros personajes, cada uno en **un mensaje nuevo**. El extra se elige primero por **dirección directa** (pregunta/vocativo/orden) y, si no, por **pooled + charlatanería**, excluyendo a tu personaje, al que acaba de hablar, a los silenciados y a los de peso 0.
  - Los extras **encadenan**: si el primero pregunta a otro, el siguiente es ese; el contador N limita cuántos turnos extra hay (con N=1 solo hay uno; con N=2/3 se puede encadenar).
  - Los turnos manuales (🎲 o chip + vacío) también reciben los turnos de grupo configurados.
  - Sin botón «Avanzar» (equivale a 🎲) y sin auto-mode por inactividad: se deja para más adelante.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenarioStore.kt`, `.../ui/scenarios/ScenarioScreens.kt`, `.../ui/llmchat/LlmChatScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario quiere que los personajes interactúen entre ellos, con 1 turno extra por defecto y posibilidad de subir a 2–3 para encadenar, sin un auto-mode descontrolado.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 468 pruebas, 0 fallos**; nueva `groupTurnsRoundTripsAndDefaultsToOne`). APK release arm64 (**542.489.417 B**, MD5 `8c718cda7e1061891fe6522042baedfc`, sin `testOnly`) en https://gofile.io/d/BodgjG0h.

### 2026-12-09 — Escena: prompt simplificado y corchetes solo del narrador

- **Rama**: `desarrollo`.
- **Qué**:
  - **Prompt más simple y corto**: el bloque de formato pasa a cuatro líneas (nombre y dos puntos; acciones `*…*`; diálogo `"…"`; `[...]` solo narrador; `---`) y la identidad a dos o tres frases sin repetir reglas. Se quita del system prompt la línea de sugerencia (el botón la manda aparte) y la regla duplicada de «si el usuario escribe como X». Con 8 fichas el prompt baja a ~5.000 caracteres en total y el modelo tiene menos cosas que mezclar.
  - **`[]` solo narrador**: el prompt lo dice explícito («Characters never use [ ]»). Si el modelo escribe una acción de personaje entre corchetes (`Rachel: [sonríe]`), el filtro la convierte a `*sonríe*` al guardar y el pintado también normaliza los mensajes antiguos; los enlaces `[texto](url)` se respetan. Los bloques `[...]` del narrador se mantienen.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `.../ui/common/chat/SceneMessageText.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el prompt anterior era largo y repetía reglas, y el modelo usaba `[...]` para acciones de personaje; el usuario pidió algo más simple y que los corchetes sean solo del narrador.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 467 pruebas, 0 fallos**; nueva `characterBracketsBecomeActions`). APK release arm64 (**542.473.033 B**, MD5 `ae5ddf4c41a412a49039173c74a6ffd1`, sin `testOnly`) en https://gofile.io/d/V9P8zp54.

### 2026-12-09 — Escena: encadenado automático en mensajes separados (adiós al multivoz de un bloque)

- **Rama**: `desarrollo`.
- **Qué**:
  - Natural vuelve a **un hablante por mensaje**: el modelo escribe solo al personaje elegido y el filtro tira cualquier otro bloque.
  - Después de esa respuesta, si el personaje **se dirige a otro por su nombre** (pregunta, vocativo u orden como «Rebecca, ven aquí»), la app genera **automáticamente** un turno para ese personaje en un **mensaje nuevo**, sin pulsar 🎲 ni enviar vacío. Así Raven pide a Fuka que despierte a Rebecca y le pregunte qué pasó; Fuka contesta y Rebecca responde sola en su propio mensaje.
  - Si nombras a varios personajes en tu mensaje, el principal es **el primero al que te diriges** («Fuka, despierta a Rebecca» → Fuka), no el de mayor charlatanería.
  - Límite de **2 respuestas encadenadas** por mensaje del usuario. Se excluyen silenciados, el que acaba de hablar y el personaje que interpreta el usuario. Una pregunta directa puede sacar también a un personaje con charlatanería 0.
  - El turno automático lleva la instrucción «el mensaje anterior se dirige a ti; responde» y el filtro de un solo hablante.
  - Se retira el multivoz que metía dos personajes en el mismo mensaje (build anterior).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `.../ui/llmchat/LlmChatViewModel.kt`, `.../ui/llmchat/LlmChatScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario quiere una conversación real: cada personaje en su burbuja/mensaje y el aludido responde solo, no dos bloques dentro del mismo mensaje.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 466 pruebas, 0 fallos**; nuevas `autoChainFindsWhoIsAsked` y `naturalPicksTheFirstAddressed`). APK release arm64 (**542.473.033 B**, MD5 `13710bd1158fa83bd2220baecf1b68ef`, sin `testOnly`) en https://gofile.io/d/OUSLqp6k.

### 2026-12-09 — Escena: sin persona no hay «player» fantasma, presupuesto de fichas y W++ sin comillas

- **Rama**: `desarrollo`.
- **Qué**:
  - **Sin persona**: cuando `usePersona=false` y el usuario escribe como un personaje (p. ej. Fuka), el prompt ya no presenta un «player» aparte. Dice que el usuario interpreta a uno de los personajes, que su mensaje empieza por su nombre, y que el narrador se refiera **al personaje que interpreta**. Las macros `{{user}}` de las fichas se resuelven como «the user» en ese caso. El filtro Natural (`userCharacter`) nunca deja bloques del personaje que escribe el usuario.
  - **Presupuesto de fichas**: `SceneCardSummary` reparte **5.500 caracteres** entre todos los personajes (900 máx, 300 mín por ficha). Con 8 personajes salen ~687 cada uno y el prompt completo baja a ~4.700 caracteres (~1.180 tokens) en vez de crecer sin límite.
  - **W++ sin comillas**: se detecta `Clave(valor + valor)` aunque no lleve comillas (Lara Lightland) y se separa por `+`; ya no llega `Appearance(...)` crudo al prompt. La detección no confunde prosa como `is (`/`time (` (antes Fuka se resumía a 0).
  - **Idioma en cada turno**: el sufijo `Write the reply in X` se manda siempre (no solo en turnos vacíos); en automático usa el idioma detectado del último mensaje. Evita que el modelo conteste en inglés aunque las fichas estén en inglés.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `.../SceneCardSummary.kt`, `.../data/local/ChatRepository.kt`, `.../ui/llmchat/LlmChatScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `.../SceneCardSummaryTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario desactivó la persona e interpretaba a Fuka, pero el narrador seguía mencionando «el jugador»; además, al añadir 8 personajes, una tarjeta W++ sin comillas llegaba cruda y el prompt crecía demasiado.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 465 pruebas, 0 fallos**; nuevas de W++, presupuesto con 8 fichas, personaje del usuario y texto sin persona). APK release arm64 (**542.473.033 B**, MD5 `fa51f2207079bb81d1a0a82057ba1c3f`, sin `testOnly`) en https://gofile.io/d/1gf75r0R.

### 2026-12-09 — Escena: más ficha, multivoz natural, estilo único y arreglos de Sugerir/Narrador

- **Rama**: `desarrollo`.
- **Qué**:
  - **Más ficha**: el resumen de escena sube de 600 a **900 caracteres**. En tarjetas etiquetadas conserva descripción, personalidad, apariencia, rasgos y cita; en XML añade fondo y lore; en W++ incluye cuerpo/ropa. Sigue muy por debajo de la ficha completa (las cuatro tarjetas reales pasan de ~11.500 a ~5.000 caracteres de prompt) y sin `Name:` ni XML.
  - **Natural multivoz**: el personaje principal puede ir acompañado de **una reacción breve de otro personaje** (máximo dos hablantes). El filtro deja al principal y a un segundo, tira al resto y nunca deja bloques de la persona. Así Katya puede preguntar a Rebecca y Rebecca responder en el mismo turno, sin volver al modo libre que hablaba por todos.
  - **Estilo de escena**: los mensajes del usuario dejan de usar el color/tinte de 1 a 1; todos los bloques de la escena comparten la burbuja de la IA y el color de texto. El nombre de cada hablante conserva su color.
  - **Sugerir**: instrucción reescrita para que el narrador no anuncie lo que hace. Si el modelo escribe un bloque meta («El Narrador describe…»), se elimina; si la acción venía detrás de los dos puntos, se conserva solo esa acción.
  - **`Narrador: Fuka Shikuzaki:`**: se interpreta como un bloque de Fuka (y se limpia el prefijo), no como narración. También se arregla en mensajes ya guardados.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `.../SceneCardSummary.kt`, `.../ui/llmchat/LlmChatScreen.kt`, `.../ui/llmchat/SceneSpeakerBar.kt`, `.../ui/common/chat/ChatPanel.kt`, `.../ui/common/chat/SceneMessageText.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario pidió más ficha, que la escena se sienta de grupo (no un solo personaje), que sus mensajes no parezcan de 1 a 1, y reportó el meta-texto de Sugerir y el `Narrador: Fuka:`.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 463 pruebas, 0 fallos**; nuevas de multivoz, persona fuera, meta de Sugerir y `Narrador: Fuka:`). APK release arm64 (**542.473.033 B**, MD5 `262c2d61b0ee42913c57488c608bb29d`, sin `testOnly`) en https://gofile.io/d/CQuzRWhe.

### 2026-12-09 — Escena: Natural de un solo hablante, resumen de fichas, idioma y chips

- **Rama**: `desarrollo`.
- **Qué**:
  - **Natural (un solo hablante)**: al responder a un mensaje contesta **un único personaje**. Se elige por mención en el texto, luego por charlatanería (evitando al último) y, si no hay nadie, por el narrador. Se elimina `userTurnRestriction`, el camino que pedía al modelo hablar por todos y que producía el bug de varios personajes y los `Name: Rory:`. Las **escenas nuevas** responden así por defecto; las antiguas conservan su ajuste guardado (se activa con el interruptor).
  - **Resumen de fichas**: nuevo `SceneCardSummary` que detecta el formato real de las tarjetas (líneas `Clave: valor`, XML `<concept>…`, W++ `[Character(…)]` o prosa) y resume a **600 caracteres**: conserva la prosa de `Description`, la personalidad y algo de apariencia; descarta `Name:`, género, ropa, ocupación y notas. Con las cuatro fichas reales de chub el prompt de escena baja de ~11.500 a ~3.800 caracteres.
  - **Prompt**: el ejemplo de formato usa un nombre real de la escena (`Rory: text`) en vez de `"Name: text"`; la frase de «el usuario escribe como X» ya no enseña el literal `Name:`.
  - **Parser**: reconoce `Name: Rory: …`, `Nombre: Rory: …`, `Name: **Rory:** …` y `Name: Rory` en su propia línea, y quita el prefijo antes de trocear/pintar (también en mensajes ya guardados).
  - **Filtro**: si el narrador no está permitido, también se tiran los bloques `[...]`; la respuesta de un solo personaje no arrastra narración.
  - **Idioma por escena**: `Scenario.language` (`auto`/`es`/`en`) con selector en el editor. `auto` resuelve con el último mensaje del jugador, el prompt/persona o el dispositivo. Se inyecta en el prompt («Write ALL narration and dialogue in Spanish…») y en cada turno como sufijo, incluidos 🎲, Sugerir y enviar vacío; OOC sigue el idioma del mensaje. Los chats antiguos reconstruyen el prompt al abrirse.
  - **Chips**: el narrador, la persona y los personajes también se bloquean mientras el modelo genera (antes solo Aleatorio/Sugerir recibían `enabled`; era el motivo de que Narrador quedara activo).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/SceneCardSummary.kt` (nuevo), `.../SceneLanguage.kt` (nuevo), `.../ScenePromptBuilder.kt`, `.../ScenarioStore.kt`, `.../data/local/ChatRepository.kt`, `.../ui/llmchat/LlmChatViewModel.kt`, `.../ui/llmchat/LlmChatScreen.kt`, `.../ui/llmchat/SceneSpeakerBar.kt`, `.../ui/scenarios/ScenarioScreens.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `.../SceneCardSummaryTest.kt` (nuevo), `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el modo libre era un bug (el modelo hablaba por todos y copiaba `Name:`); las fichas enteras se comían el contexto y enseñaban XML/W++; el turno vacío caía al inglés; y los chips de selección no se bloqueaban como los de acción.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**71 suites, 459 pruebas, 0 fallos**; nuevas de resumen, Natural, menciones, `Name:`, narrador bloqueado, idioma y JSON). APK release arm64 (**542.456.649 B**, MD5 `005e4bc7a68c3771f3d3803ca9c571cf`, sin `testOnly`) en https://gofile.io/d/vNYPKWVk.

### 2026-12-09 — Escena: charlatanería por personaje en el aleatorio

- **Rama**: `desarrollo`.
- **Qué**: cada personaje de la escena tiene ahora una **charlatanería 0–100** (50 por defecto). El botón 🎲 y el *pooled* eligen con peso: un 100 sale el doble que un 50 y un **0 solo habla si lo fuerzas con su chip**. Si nadie puede (todos a 0 o silenciados), 🎲 avisa en vez de elegir a alguien. Se guarda en el JSON de la escena (`talkativeness` por id de personaje, solo valores distintos de 50); las escenas antiguas leen un mapa vacío y se comportan como todos al 50. En el selector de participantes hay un deslizador «Habla» por personaje y el resumen de la escena muestra el porcentaje cuando no es 50.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenarioStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/ChatRepository.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenarioScreens.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el azar plano no reflejaba personalidad (el tímido y el charlatán salían igual). Con pesos la escena se siente más viva sin tocar prompts ni la caché de prefijo, y es la base para el modo Natural.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**70 suites, 447 pruebas, 0 fallos**; nuevas `talkativenessWeightsTheRandomPick` y `talkativenessRoundTrips`). APK release arm64 (**542.423.881 B**, MD5 `7f04e4bbb5b12f9277aa22b4d41ef881`, sin `testOnly`) en https://gofile.io/d/SEHopEPM.

### 2026-12-09 — Escena: OOC con `(( … ))`

- **Rama**: `desarrollo`.
- **Qué**: en una escena, un mensaje envuelto en dobles paréntesis (`((haz que entre un ladrón))`) se trata como **fuera de personaje**: se guarda sin la firma del hablante, no lleva restricción de escena y **fuerza respuesta** aunque «El modelo responde a mis mensajes» esté apagado. Al prompt se le añade una instrucción oculta para que conteste breve, fuera de personaje y sin escribir líneas de personajes. La respuesta se pinta como texto normal (no se trocea por `Nombre:` ni se convierte en narración), emparejándola con el mensaje OOC anterior. El editor de escena avisa del formato. En el chat 1 a 1 no cambia nada.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/SceneMessageText.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenarioScreens.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: `[]` es del narrador y `*…*` de las acciones, así que faltaba una forma de hablar con el modelo sin romper la escena (ajustar el rumbo, pedir un recuento, cambiar el tono). Es el OOC de SillyTavern.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**70 suites, 445 pruebas, 0 fallos**; nueva prueba `oocIsDoubleParentheses`). APK release arm64 (**542.423.881 B**, MD5 `de3418866d54e3d6975b75b73daab5b6`, sin `testOnly`) en https://gofile.io/d/o8vRnkm8.

### 2026-12-09 — Documentación: corregido el uso de `[]` frente a `*acción*`

- **Rama**: `desarrollo`.
- **Qué**: el checklist decía que los personajes podían usar `[acción]` en su bloque. Se corrige: en el formato de escena (igual que en SillyTavern) las acciones y pensamientos van entre asteriscos (`*acción*`, cursiva) y los corchetes `[...]` son **solo** del narrador; `"diálogo"` va en texto normal. El prompt y el parser ya funcionaban así.
- **Archivos**: `analisis/PLAN_PRUEBAS.md`, `analisis/CAMBIOS.md`.
- **Por qué**: evitar que el checklist pida un comportamiento que no es el de SillyTavern ni el del código.
- **Verificación**: sin cambios de código; `ScenePromptBuilder` ya pide `*action*` a personajes y persona y reserva `[...]` al narrador (`ScenePromptBuilder.kt:63-68`), y `SceneMessageText` solo quita corchetes en bloques de narrador.

### 2026-12-08 — Escena: chips de acción compactos con nombre al mantener pulsado

- **Rama**: `desarrollo`.
- **Qué**: los tres controles de escena (`Aleatorio`, `Narrador`, `Sugerir`) ocupaban casi toda la fila con icono + texto. Ahora muestran **solo el icono** en un chip compacto; al mantener pulsado aparece un globo de Material con el nombre y una frase corta de qué hace («Que responda alguien al azar», «Habla la escena (narrador)», «El narrador propone una acción»). El icono conserva `contentDescription` con el nombre, así que TalkBack lo lee igual. De paso, el icono de silenciado pasa a la variante `AutoMirrored` (la anterior estaba obsoleta).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/SceneSpeakerBar.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: dejar sitio a la persona y a los personajes en la barra; el nombre sigue disponible sin ocupar ancho fijo.
- **Verificación**: `:app:compileDebugKotlin` sin avisos en el archivo y `:app:testDebugUnitTest` en verde (**70 suites, 444 pruebas, 0 fallos**). APK release arm64 (**542.423.881 B**, MD5 `258d42e7f0675c07e28f27a317406c42`, sin `testOnly`) en https://gofile.io/d/wiKUZ0yu.

### 2026-12-08 — Escena: separador realmente centrado con los chips

- **Rama**: `desarrollo`.
- **Qué**: el separador entre Aleatorio/Narrador/Sugerir y los hablantes seguía viéndose desplazado hacia arriba (la línea terminaba a la mitad del chip). La causa no era la caja de la línea: los chips de Material ocupan **48 dp de alto** por el objetivo táctil aunque la pastilla visible sea de 32 dp, y el `LazyRow` alineaba sus ítems **arriba**. Ahora el `LazyRow` usa `verticalAlignment = Alignment.CenterVertically` y el separador es una sola caja de 18 dp centrada por el propio `LazyRow`.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/SceneSpeakerBar.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el fix anterior centraba la línea dentro de una caja de 32 dp, pero la caja seguía pegada al borde superior de los 48 dp del chip; por eso el resultado visual no cambiaba.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**70 suites, 444 pruebas, 0 fallos**). APK release arm64 (**542.407.497 B**, MD5 `c740b5be78daeb0306db6e282485392b`, sin `testOnly`) en https://gofile.io/d/StlZsF5K.

### 2026-12-08 — Contexto por modelo: recomendado por RAM, slider 1024–10240 y texto 512–32768

- **Rama**: `desarrollo`.
- **Qué**: el contexto deja de depender del JSON del modelo, del import y de «Rendimiento del motor». Ahora es un ajuste **por modelo** en «Mis modelos → Editar»:
  - **Slider** de 1024 a 10240 (paso 256), para el rango normal.
  - **Campo de texto** de 512 a 32768: 0 o cualquier valor menor que 512 se corrige a **512**; cualquier valor mayor que 32768 se corrige a **32768**.
  - **Valor inicial** = recomendado según RAM del teléfono y tamaño del modelo: 4 GB→2048, 6 GB→3072, 8 GB→4096, 12/16 GB→8192, 24 GB+→10240; un modelo de ~3,5 GB o más baja un escalón y uno de ~1,5 GB o menos sube uno.
  - Avisos en el editor: por debajo de 2048 («olvidará rápido»), por encima del recomendado («puede cerrarse por falta de memoria»), por encima de 8192 y en 32768.
  - En el chat ya no se edita el contexto: el diálogo «Configurations» filtra «Max tokens» además de TopK/TopP/Temperature, y la barra de uso muestra «Contexto: N tokens (X %)»; el diálogo de información mantiene usado/máximo.
  - El import ya no pregunta «Default max tokens» (se usa 4096 hasta que se aplica el recomendado en el arranque).
  - «Rendimiento del motor» ya no tiene «Longitud del contexto»; los presets de motor dejan de guardarla (los presets antiguos con `contextLength` se siguen leyendo y el campo se ignora).
- **Archivos**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RecommendedContext.kt` (nuevo)
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/RecommendedContextTest.kt` (nuevo)
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ModelOverridesStore.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelEditDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelImportDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/Config.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/ModelAllowlist.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/LlamaCppModelHelper.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/EnginePerfSettings.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/EnginePreset.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/EnginePerfDialog.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxInferenceScreen.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ModelPageAppBar.kt`
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/EnginePresetTest.kt`
  - `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`
- **Por qué**: el usuario quiere un único ajuste por modelo, fácil de encontrar y adaptado al móvil real. El JSON (`maxContextLength`) no refleja la RAM ni el uso; el contexto global de Rendimiento se aplicaba a todos los modelos por igual y chocaba con el «Max tokens» del modelo.
- **Cómo se aplica**: `ModelManagerViewModel.applyModelOverrides` escribe el contexto efectivo en `configValues[MAX_TOKENS]` al arrancar y al guardar «Editar». `LlamaCppModelHelper` lo usa al cargar llama.cpp (el benchmark puede imponer otro con `perfOverride`); `ContextWindowPlanner`, `ContextUsage` y el chat leen el mismo valor. LiteRT lo usa para su ventana deslizante (el motor puede recortar por su cuenta).
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**70 suites, 444 pruebas, 0 fallos**). APK release arm64 (**542.407.497 B**, MD5 `7a26cda48fd9ea1da4d5d40f7d1a66f8`, sin `testOnly`) en https://gofile.io/d/SQuFtfEZ.

### 2026-12-08 — Chat: fuera TopK, TopP y Temperature del diálogo de configuración

- **Rama**: `desarrollo`.
- **Qué**: en el diálogo «Configurations» de un chat LLM (`LLM_CHAT`, roleplay y 1 a 1) se filtran los configs **TopK**, **TopP** y **Temperature**. El muestreo sigue en **Roleplay → Muestreo** con sus presets. Se mantienen **Max tokens** (de solo lectura), **Accelerator** y **Enable thinking**, porque son ajustes de este chat: cambiar el acelerador o activar el pensamiento recarga el modelo y se aplica aquí; en «Editar modelo» el thinking es la capacidad del modelo, no el interruptor del chat.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ModelPageAppBar.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario pidió quitar la duplicación de muestreo; los otros tres no son duplicados: acelerador y thinking son por chat, y Max tokens sigue pendiente de decidir cómo editarlo.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**69 suites, 440 pruebas, 0 fallos**). APK release arm64 (**542.407.497 B**, MD5 `1316c8d5a2f2ac9db8e5738656775dc7`, sin `testOnly`) en https://gofile.io/d/ega6vSRn; misma firma que los APK de hoy.
- **Pendiente (Max tokens)**: se sigue mostrando como lectura. La recomendación es un ajuste por modelo en **Modelos → Editar** («Máximo de tokens de respuesta»), con el valor de import como inicial; una opción global sería un fallback, no la fuente principal. No se ha tocado todavía.

### 2026-12-08 — Roleplay: silencio con icono Material y separador de la barra centrado

- **Rama**: `desarrollo`.
- **Qué**: el chip de un personaje silenciado usa el icono Material `VolumeOff` como `trailingIcon` en vez del emoji `🔇`; el separador entre Aleatorio/Narrador/Sugerir y los hablantes se centra verticalmente dentro de una caja de 32 dp, así que ya no arranca desde la mitad del chip.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/SceneSpeakerBar.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario pidió que el silencio siguiera el mismo lenguaje Material que el resto de iconos y que la línea quedara centrada con los chips.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**69 suites, 440 pruebas, 0 fallos**). APK release arm64 (**542.407.497 B**, MD5 `088d17dfdba603856638ffe8a3ec7099`, sin `testOnly`) en https://gofile.io/d/GA52NHBH; misma firma que los APK de hoy.

### 2026-12-08 — Roleplay: formato del narrador, acciones, diálogo y saltos de escena

- **Rama**: `desarrollo`.
- **Qué (prompt)**: `ScenePromptBuilder.build` añade un bloque **«Writing format»**:
  - `[ ... ]` para el narrador omnisciente: entorno, tiempo, clima, eventos fuera de plano, acciones observables y consecuencias; **nunca** diálogo, pensamientos ni decisiones de personajes o del jugador.
  - `* ... *` para acciones y pensamientos del hablante.
  - `" ... "` para diálogo.
  - `---` en una línea propia para cambiar de escena.
  - La sugerencia de una acción para la persona solo se permite **cuando el jugador la pide** con el botón Sugerir.
  - La instrucción final acepta un bloque de narrador suelto `[ ... ]` sin `Nombre:`.
- **Qué (parser/render)**:
  - `SceneBlock` gana `breakLine`; `parseSceneBlocks` reconoce bloques `[...]` sueltos (también multilínea) y `---` como separador.
  - `SceneMessageText` pinta el separador, quita los corchetes exteriores y los asteriscos de los bloques de narrador, y los deja en cursiva.
  - Los bloques de personaje siguen usando Markdown, así que `*acción*` y `"diálogo"` se ven como siempre.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/SceneMessageText.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario definió el formato de su roleplay (`*acción*`, `"diálogo"`, `[]` narrador, `---` escena) y quiere un narrador omnisciente que ayude a continuar solo cuando se le pide, sin decidir por el jugador.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**69 suites, 440 pruebas, 0 fallos**, incluidas las de formato y separador). APK release arm64 (**542.407.497 B**, MD5 `89a077dc473ae80c435c106e0dd3a127`, sin `testOnly`) en https://gofile.io/d/BPOvtc0b; misma firma que los APK de hoy.
- **Pendiente**: ajuste de formato por escena/tarjeta (por ejemplo `**acción**` o diálogo limpio en algunas tarjetas) y detección automática desde `mes_example`. En 1 a 1 se sigue respetando la tarjeta.

### 2026-12-08 — Roleplay: la persona de escena se queda sin icono

- **Rama**: `desarrollo`.
- **Qué**: se quita el icono `Person` del chip de la persona en `SceneSpeakerBar`. Los iconos quedan solo en los tres controles de escena (`Casino`, `AutoStories`, `AutoAwesome`); la persona y los personajes se distinguen por su nombre.
- **Por qué**: la persona es un personaje más en la escena. Ponerle un icono propio la separaba del resto; poner el mismo icono a todos los personajes solo añadía ruido. Los iconos ahora significan «control de escena», no «tipo de hablante».
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/SceneSpeakerBar.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**69 suites, 439 pruebas, 0 fallos**). APK release arm64 (**542.407.497 B**, MD5 `68d97451227d0d44e5ae7977f26791da`, sin `testOnly`) en https://gofile.io/d/M5F3vgMe; misma firma que los APK de hoy.

### 2026-12-08 — Roleplay: barra de escena con iconos, separador y botón «Sugerir»

- **Rama**: `desarrollo`.
- **Qué (barra)**: `SceneSpeakerBar` queda como **Aleatorio 🎲 · Narrador 📖 · Sugerir ✨ │ Persona · personajes**. Los tres controles de escena llevan icono (`Casino`, `AutoStories`, `AutoAwesome`), van juntos y se separan de los hablantes con una línea vertical fina. La persona sigue apareciendo con su nombre y su icono.
- **Qué (Sugerir)**: nuevo botón de **un solo uso**, no un interruptor. Solo aparece con el narrador activo; al pulsarlo se genera un turno del narrador que describe la escena y **propone una acción concreta para la persona** para desatascar la historia, dentro de `[...]`, sin diálogo ni pensamientos de la persona y sin escribir como los personajes. La restricción del filtro es de narrador, así que no se cuela nadie más.
- **Narrador observador**: sigue siendo el chip **Narrador + enviar vacío**; escribir con el chip seleccionado es **tú** dirigiendo la escena. No se añade un toggle nuevo en la barra: la activación persistente sigue en el interruptor de la escena.
- **Render**: los bloques de narrador quitan los corchetes exteriores y se pintan en cursiva; si el modelo escribe `[Héctor...]` sin encabezado, cae en el bloque de narrador.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/SceneSpeakerBar.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/SceneMessageText.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario pidió igualar la estética de los tres controles de escena, separarlos de los hablantes y aclarar cómo se pide una sugerencia sin convertir al narrador en un modo permanente que decida por el jugador.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**69 suites, 439 pruebas, 0 fallos**, incluida la prueba de la instrucción de sugerencia). APK release arm64 (**542.407.497 B**, MD5 `65e5077c2790654bc08293b4e7b4bc6c`, sin `testOnly`) en https://gofile.io/d/V8FQVGNX; misma firma que los APK de hoy.
- **Pendiente**: formato completo del prompt (`*acción*`, `"diálogo"`, `[]` narrador y `---` escena), alcance omnisciente del narrador y ajuste de formato por tarjeta/escena. El botón **Sugerir** es una acción puntual; no hay toggle de «narrador que decide por mí».

### 2026-12-07 — Roleplay: bloques por hablante, colores y narrador en cursiva

- **Rama**: `desarrollo`.
- **Qué**:
  - Nuevo `ui/common/chat/SceneMessageText.kt`: en una escena, el texto se trocea por `Nombre:` y cada bloque se pinta con su **etiqueta de hablante**, un **color estable por personaje** y un separador. El **narrador** va en cursiva y con el color atenuado; la **persona** usa el color primario; en el mensaje del usuario el texto sigue en blanco.
  - `ScenePromptBuilder.parseSceneBlocks` es la lógica pura del troceado: reconoce `Nombre:`, `**Nombre:**`, el texto previo al primer encabezado (se asigna al hablante de respaldo) y no pierde encabezados desconocidos. Los bloques vacíos se descartan.
  - `ChatPanel` usa `SceneMessageText` solo en escenas; el chat 1 a 1 sigue con `MessageBodyText`. `ChatView` recibe `sceneNames` y `scenePersonaName` para colorear y trocear.
  - Las acciones (Copiar, Editar, Regenerar…) siguen actuando sobre el mensaje completo, con sus `Nombre:` incluidos; la vista solo cambia la presentación.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/SceneMessageText.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatView.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario pidió seguir con la parte visual: narrador en cursiva, color por personaje y que cada `Nombre:` se lea como un bloque propio.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**69 suites, 438 pruebas, 0 fallos**, incluida la prueba de troceado). APK release arm64 (**542.391.113 B**, MD5 `6391e8cb3c41eaab4bfe650af52017ca`, sin `testOnly`) en https://gofile.io/d/3Up7tp00; misma firma que los APK de hoy.
- **Nota**: los bloques van dentro de la burbuja del mensaje con etiqueta y separador; **no** son burbujas independientes todavía. Si al probarlo quieres burbujas separadas de verdad (cada una con su fondo y acciones), se hace en la siguiente pasada.

### 2026-12-07 — Roleplay: prompt pulido, mute por personaje y aleatorio «pooled»

- **Rama**: `desarrollo`.
- **Qué (prompt)**:
  - El bloque de persona pasa a **«The player's persona: Héctor. Hombre de 23 años…»** (sin el doble dos puntos).
  - Sin persona: **«The player has no name set; refer to them as "the player".»** en vez de «The User is the player».
  - `ChatRepository.rebuildScenePrompt` usa los nuevos marcadores, así que las escenas antiguas se actualizan una sola vez y no entran en un bucle de reconstrucción.
- **Qué (mute)**:
  - `Scenario.mutedParticipantIds` se guarda en el JSON (las escenas antiguas quedan con lista vacía).
  - En el selector de participantes hay un botón **🔊/🔇** por personaje; el subtítulo de la escena marca los silenciados con 🔇.
  - El prompt añade «Muted characters (present but do not write for them): …»; `userTurnRestriction` los excluye y el filtro los reconoce, así que no hablan. Forzar su turno con el chip + enviar vacío **sí** funciona (Force Talk, como en SillyTavern).
- **Qué (pooled)**:
  - La barra marca los silenciados con 🔇.
  - 🎲 elige entre los personajes **no silenciados que no hayan hablado desde el último mensaje del usuario**; si ya hablaron todos, vuelve a barajar. Enviar un mensaje del usuario reinicia el pool.
  - Si todos están silenciados, avisa con un Toast en vez de no hacer nada.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenarioStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenariosViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenarioScreens.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/ChatRepository.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/SceneSpeakerBar.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario pidió pulir las dos frases del prompt y seguir con la fase de grupo: silenciar personajes y que el aleatorio no repita hasta que hablen los demás.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**69 suites, 437 pruebas, 0 fallos**, incluidas las de mute y JSON). APK release arm64 (**542.374.729 B**, MD5 `ccc13c95f19bf0cb70263d12b57db1fc`, sin `testOnly`) en https://gofile.io/d/erUU7mDh; misma firma que los APK de hoy.
- **Pendiente**: estilos por hablante (narrador en cursiva, color estable por personaje, burbujas separadas por bloque) y prueba en el Xiaomi.

### 2026-12-07 — Roleplay: sin persona no hay «Yo» y las escenas viejas se reenlazan

- **Rama**: `desarrollo`.
- **Síntoma**: sin persona activa, la barra de escena seguía mostrando **«Yo»** y el prompt se quedaba en «The User is User»; al crear después una persona (Héctor), la escena vieja no la adoptaba y la ficha seguía diciendo «User».
- **Causa**: `showMe = sceneUsesPersona` no comprobaba que existiera persona; el prompt se congeló al crear el chat y `personaId` quedó vacío, así que `rebuildScenePrompt` no tenía a quién enlazar.
- **Fix**:
  - **Editor**: `ScenariosViewModel` expone `personas` y `activePersona`; el interruptor «Usar mi persona» queda **deshabilitado y apagado** si no hay persona activa (o no hay ninguna), con aviso para crearla/activarla. Al guardar se escribe `usePersona = false`.
  - **Chat**: `showMe = sceneUsesPersona && personaName != null`; sin persona desaparece el chip «Yo».
  - **Escenas viejas**: `ChatRepository.rebuildScenePrompt` enlaza la persona activa si la conversación no tenía `personaId`, reconstruye el prompt una vez y actualiza la conversación. Si no hay persona o la enlazada se borró, cae a **`the player`** y limpia el `personaId`; `LlmChatViewModel` lee la persona **después** de reescribir para que el chip aparezca en la misma apertura.
  - **Sin persona**: `ScenariosViewModel.startScene` usa `the player` en vez de `User`; las macros `{{user}}` de las fichas quedan como «the player» hasta que haya una persona.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/PersonaRepository.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenariosViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenarioScreens.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/ChatRepository.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario vio «Yo» y «User» sin tener persona, y una escena creada antes de crear a Héctor no lo adoptaba. El estado guardado debe reflejar la realidad y las escenas deben poder reenlazarse.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**69 suites, 436 pruebas, 0 fallos**, incluida la prueba de `the player`). APK release arm64 (**542.374.729 B**, MD5 `9144c24b609fd369c5ec3ebb5e51cbe2`, sin `testOnly`) en https://gofile.io/d/zw48ZNrX; misma firma que los APK de hoy.
- **Nota**: la primera apertura de una escena vieja puede recargar el modelo porque cambia el prompt de sistema. Si se borra la persona enlazada, la escena pasa a `the player` y no adopta otra persona automáticamente.

### 2026-12-07 — Roleplay: la persona como hablante de escena y guion a la izquierda

- **Rama**: `desarrollo`.
- **Qué (persona)**:
  - `ScenePromptBuilder.build` acepta una `persona: Member?`. La pinta como **«The player's persona (the User)»** con su descripción y permite que la IA escriba por ella **solo cuando el turno lo pide**; si no, sigue prohibido hablar por la persona.
  - Nuevo `Speaker.Persona`: `restriction`, `userTurnRestriction` y `restrictionForReply` aceptan `personaName`. Cuando el usuario escribe como su persona, la IA responde como los personajes y **nunca** como ella; al forzar el turno de la persona, el filtro deja pasar su encabezado y quita los demás.
  - `ScenariosViewModel` pasa la persona al prompt; `ChatRepository.scenePersona` la recupera por el `personaId` de la conversación. Las escenas antiguas con persona **reconstruyen el prompt una vez** al abrirse (`rebuildScenePrompt`) para que el modelo sepa que es un hablante más.
  - `LlmChatViewModel` guarda narrador y persona de la escena para que regenerar/swipe use la misma restricción.
- **Qué (interfaz)**:
  - La barra de escena muestra el **nombre de la persona** en su chip, no «Yo». El texto que escribe el usuario se guarda como `Nombre: texto`.
  - Enviar con el campo vacío y la persona seleccionada fuerza un turno de la IA **como la persona** (Layla style). `allowEmptySend` se habilita cuando hay persona.
  - `ChatView`/`ChatPanel`/`MessageSender` estrenan `sceneMode`: en una escena **todos los mensajes van a la izquierda** (usuario y agente), sin las etiquetas «You» ni el nombre del modelo; los avisos del sistema se centran. El chat 1 a 1 conserva derecha/izquierda.
  - El narrador sigue el ajuste de la escena (por defecto **ON**); no se fuerza en cada turno.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenariosViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/ChatRepository.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/SceneSpeakerBar.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatView.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/MessageSender.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario quiere que la persona sea un hablante más de la escena (como hace Layla), con su nombre en la barra y la posibilidad de que la IA la interprete al pedirlo; y que la escena se lea como un guion, no como un chat 1 a 1.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**69 suites, 435 pruebas, 0 fallos**, incluida la prueba nueva de persona). APK release arm64 (**542.374.729 B**, MD5 `806af86df2d7fc9d05ebc7cc69448cbe`, sin `testOnly`) en https://gofile.io/d/C4XLrpJp; misma firma que los APK de hoy.
- **Pendiente (segunda tanda)**: mute por personaje y aleatorio «pooled» (no repetir hasta que hablen los demás), estilos por hablante (narrador en cursiva, color estable por personaje) y las pruebas en el Xiaomi.

### 2026-12-07 — «Comprobar audio» con tramos y Generador de imágenes oculto

- **Rama**: `desarrollo`.
- **Qué (Voice Studio)**:
  - Nuevo `tts/VoiceQualityAudit.kt`: auditoría determinista de la variante seleccionada en ventanas de 100 ms. Avisa de **silencio largo** (≥1 s), **clipping**, **volumen bajo/alto** (≥0,5 s y 12 dB respecto a la mediana de los tramos con voz), **muestras inválidas** y **audio vacío**, con inicio y fin; máximo 100 avisos. No puntúa la voz ni la naturalidad.
  - En el paso «3 · Comparación» hay un botón **«Comprobar audio»** que analiza C/D/E/F. La tarjeta lista los avisos y **al tocar uno reproduce ese tramo** (con 0,2 s de margen). Se reinicia al cambiar de variante.
  - 7 pruebas nuevas en `VoiceQualityAuditTest`.
  - La idea está inspirada en la comprobación de audio de VoiceStudio (Palash Debnath), pero **reimplementada desde cero**: su repo es AGPL-3.0 y no se ha copiado código.
- **Qué (apps)**:
  - `BoxAppRegistry.visible` excluye `IMAGE_GEN`; `BoxAppsScreen` usa esa lista y `BoxInferenceScreen` ya no muestra la tarjeta «Generador de imágenes». La tarea y la ruta siguen existiendo para los modelos, pero la app no aparece mientras no se trabaje en ella.
- **Archivos nuevos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceQualityAudit.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceQualityAuditTest.kt`.
- **Archivos modificados**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt` (botón, tarjeta y textos), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BoxApps.kt` (lista visible), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxInferenceScreen.kt` (fuera la tarjeta), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt` (fuera el callback de imágenes), `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: la comprobación con tramos es lo más útil que encontramos en el repo de VoiceStudio para mejorar la referencia que clona Pocket; el usuario no va a trabajar el generador de imágenes por ahora.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**69 suites, 434 pruebas, 0 fallos**, incluidas las 7 nuevas). APK release arm64 (**542.358.345 B**, MD5 `e9f707b6ec59dde8e1f240c8307498b4`, sin `testOnly`) en https://gofile.io/d/9HofqVIB; misma firma que los APK de hoy. Pendiente de probar en el Xiaomi.

### 2026-12-07 — El interruptor de dictado local ya cuenta Whisper

- **Rama**: `desarrollo`.
- **Síntoma**: al borrar Kroko y Parakeet, el interruptor **«Usar el dictado local en el chat»** quedaba deshabilitado y la pantalla decía que no había modelo de dictado, aunque **Whisper estuviera instalado**.
- **Causa**: en `AsrSettingsSection` el estado del interruptor se calculaba solo con `AsrModels` (`libOk && models.any { it.complete }`), que únicamente conoce los modelos de sherpa (Kroko y Parakeet). Whisper vive en el catálogo de la tarea `WHISPER` y no entraba en la cuenta.
- **Fix**: se consulta `SttModels.activeWhisper(context)` (con el catálogo de reserva) y el interruptor se habilita con `whisperListo || (libOk && sherpaListo)`. Los textos ahora distinguen «No hay modelos de Kroko/Parakeet; se usará Whisper» de «No hay ningún modelo de dictado instalado». La sección pasa a llamarse **«Modelos Kroko y Parakeet (sherpa-onnx)»** y el botón **«Descargar modelo de Kroko/Parakeet»**, para que no parezca que falta Whisper.
- **Por qué**: el usuario borró los dos modelos de sherpa y el interruptor se deshabilitó pese a tener Whisper; el dictado local debe seguir disponible con cualquiera de los tres motores.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/AsrSettingsSection.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**68 suites, 427 pruebas, 0 fallos**). APK release arm64 (**542.341.961 B**, MD5 `10cf34aee0e476ab80ad07d9548f041c`, sin `testOnly`) en https://gofile.io/d/iGXiF3wJ; misma firma que los APK de hoy. Pendiente de probar en el Xiaomi.

### 2026-12-07 — La lista de Whisper solo aparece con Whisper seleccionado

- **Rama**: `desarrollo`.
- **Qué**: `SttSettingsSection.kt` envuelve el bloque «Idioma de Whisper» + «Modelos Whisper» en `if (engine == SttEngine.WHISPER)`. Con **Kroko** o **Parakeet** seleccionados, la pestaña «Modelos» ya no muestra esa lista larga; al elegir **Whisper por turnos** vuelven el idioma y los 12 modelos con sus tamaños. El interruptor «Usar el dictado local en el chat» y la descarga de Kroko/Parakeet siguen en su sección de siempre.
- **Por qué**: pedido del usuario: la lista de Whisper solo tiene sentido cuando el motor elegido es Whisper; con los otros motores estorbaba.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttSettingsSection.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**68 suites, 427 pruebas, 0 fallos**). APK release arm64 (**542.341.961 B**, MD5 `5b27ba5531a69069abc1ea9da80fd980`, sin `testOnly`) en https://gofile.io/d/C46pe3P5; misma firma que los APK de hoy, se instala encima sin desinstalar. Pendiente de probar en el Xiaomi.

### 2026-12-07 — «En vivo» con Whisper y catálogo nuevo de Whisper

- **Rama**: `desarrollo`.
- **Síntoma (capturas del 2026-12-07, OCR con `tools/eyes.py`)**: con el motor «Whisper por turnos» seleccionado y Whisper Small instalado, la pestaña **«En vivo»** decía «No hay modelo de dictado listo. Descárgalo en la pestaña «Modelos»»; «Archivo» sí transcribía. Kroko y Parakeet funcionaban en «En vivo».
- **Causa**: `WhisperDictationViewModel.disponible()` e `iniciar()` llamaban a `SttModels.activeWhisper(context)` **sin la tarea**. Si no había un Whisper marcado a mano con el radio de «Modelos», `whisperModels(context, null)` devolvía una lista vacía y no encontraba el `.bin` instalado. «Archivo» no fallaba porque recibe `whisperTask` y resuelve los modelos desde la tarea. El mismo fallo afectaba al micrófono manos libres del chat (`HandsFreeButton`).
- **Fix**: nuevo [`asr/WhisperCatalog.kt`](../../Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperCatalog.kt) como **fuente única** del catálogo. `WhisperTaskModule` construye la tarea desde él y `SttModels.whisperModels(context, task)` cae al catálogo cuando no hay tarea, así que `activeWhisper` encuentra el modelo instalado en «En vivo» y en el chat sin obligar a marcarlo antes.
- **Catálogo actualizado** con tamaños reales de `ggerganov/whisper.cpp`: Tiny/Base/Small (English y multilingüe), **Small q5_1**, **Medium**, **Medium q5_0**, **Large v3 Turbo**, **Large v3 Turbo q5_0** y **Large v3**. Los `q5` son las versiones ligeras; los textos avisan de tamaño y velocidad en CPU.
- **Archivos nuevos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperCatalog.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/WhisperCatalogTest.kt`.
- **Archivos modificados**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SttModels.kt` (catálogo de reserva), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/whisper/WhisperTaskModule.kt` (usa el catálogo), `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`.
- **Por qué**: el usuario vio que Whisper no arrancaba en «En vivo» pese a tener el modelo instalado, y pidió añadir los Whisper modernos que faltaban (Large v3 Turbo y compañía).
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**68 suites, 427 pruebas, 0 fallos**, incluidas las 3 nuevas de `WhisperCatalogTest`). Sin emulador ni dispositivo ADB conectado en esta máquina: el diagnóstico se hizo con las capturas aportadas y el OCR interno. APK release arm64 (**542.341.961 B**, MD5 `cc92d7e5d964523f4f089a6e981727ba`, solo `arm64-v8a`, sin `testOnly`) en https://gofile.io/d/hhwm4CMH; lleva la misma firma que el APK de hoy, así que se instala encima de él sin desinstalar (sobre la app antigua de Windows sí hay que desinstalar). Pendiente de probar en el Xiaomi (En vivo con Whisper, chat manos libres y descarga de los modelos nuevos).

### 2026-12-07 — Voice Studio con DPDFNet, lista de «Entender audio» y ojos del agente aislados

- **Rama**: `desarrollo`.
- **Qué (Voice Studio)**:
  - **DPDFNet como tercera limpieza**: nuevo `tts/VoiceDpdfNet.kt` que usa `OfflineSpeechDenoiser` del AAR de sherpa-onnx por reflexión (CPU, 48 kHz) y devuelve la señal a la tasa de entrada con límite de banda para no introducir aliasing. Es una alternativa a RNNoise que conserva mejor los agudos; si falla, devuelve la señal original y RNNoise sigue disponible.
  - **Modelo empaquetado**: `dpdfnet2_48khz_hr.onnx` (10.493.337 B, MD5 `96d220505eacddf974f245111d9e4dfe`, Apache-2.0, Ceva-IP/DPDFNet vía sherpa-onnx) en `assets/tts/dpdfnet/`, así que la limpieza funciona sin red ni descargas. Se copia a `filesDir` la primera vez.
  - **Comparación**: se calculan RNNoise y DPDFNet cuando están disponibles; abajo aparecen «E · RNNoise» y «F · DPDFNet» junto a A/B/C/D. El chip «DPDFNet» lleva al informe de esa variante.
  - **Referencia por defecto**: tras analizar, la vista seleccionada pasa a ser **«Referencia»** (antes saltaba a RNNoise o Limpia). Es la toma completa con pausas naturales y la que guarda `saveVoice()`, que es lo que clona Pocket TTS.
  - **Ajuste**: nuevo interruptor «Usar DPDFNet en la referencia»; decide qué limpieza se guarda, mientras la comparación muestra las dos. Si el AAR no trae el denoiser, el interruptor queda deshabilitado y se avisa.
- **Qué («Entender audio» de Voz a texto)**:
  - La pestaña deja de pintar un botón por modelo de catálogo que llevaba a la pantalla vieja de descarga. Ahora **lista los modelos compatibles** (`llmSupportAudio`) con su tamaño y estado: si el archivo existe y la descarga terminó, el botón es **«Abrir»**; si no, **«Descargar»**, que lleva a **Modelos → Catálogo**.
  - Si no hay ninguno instalado, aparece un estado vacío con «Buscar modelos con audio» y la lista debajo; al volver de Modelos, el estado se recalcula solo desde `modelDownloadStatus` y el archivo en disco.
  - La pestaña sigue apareciendo solo si el catálogo tiene al menos un modelo con audio; con ninguno, no existe.
- **Qué (herramientas del agente)**:
  - Copia aislada de los «ojos» en `tools/eyes.py` + `tools/README.md`, con `TESSERACT_HOME`/`tesseract` del `PATH` y la misma API (`shot`, `ocr`, `find`, `tap`, `wait`, `ui`, `uitap`…). No se toca la copia de NeuroMix.
- **Entorno Linux (solo local, no va al repo)**: `Android/src/local.properties` apunta a `$HOME/Android/Sdk`; instalados `platforms;android-37.0` y `build-tools;37.0.0` (canal 3), `ndk;27.2.12479018` y `cmake;3.22.1`. El `gradlew` copiado desde Windows tenía CRLF y se normalizó a LF para poder ejecutarlo.
- **Archivos nuevos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceDpdfNet.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceDpdfNetTest.kt`, `Android/src/app/src/main/assets/tts/dpdfnet/dpdfnet2_48khz_hr.onnx`, `Android/src/app/src/main/assets/tts/dpdfnet/LEEME.txt`, `tools/eyes.py`, `tools/README.md`.
- **Archivos modificados**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt` (variante DPDFNet, vista por defecto, interruptor y textos), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLabSettings.kt` (`dpdfnet_reference`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttAppScreen.kt` (lista de «Entender audio» con estados), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt` (abre Modelos → Catálogo), `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`, `analisis/TRASPASO_LINUX.md`.
- **Por qué**: el usuario pidió añadir DPDFNet al punto 3 de Voice Studio y dejar «Referencia» como vista predeterminada, porque es la que se guarda y la que clona Pocket TTS. DPDFNet ataca el techo de BUG-047 (RNNoise oscurece la voz) sin añadir librerías nativas ni descargas. En «Entender audio», los botones de modelos sin descargar abrían la pantalla antigua de descarga; la lista con estados explica qué falta y manda a Modelos, que es donde se gestionan las descargas.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde (**67 suites, 424 pruebas, 0 fallos**, incluidas las 4 nuevas de `VoiceDpdfNetTest`). APK release arm64 generado en `Android/src/app/build/intermediates/apk/release/app-release.apk` (**542.341.961 B**, MD5 `0ef6b137792b03c10e29eaf7b3e4cfb4`, solo `arm64-v8a`, sin `testOnly`, con el ONNX dentro) y subido a https://gofile.io/d/ZjwQJca7. **Firma nueva**: esta máquina no tenía el `debug.keystore` original; el APK lleva otra clave, así que para instalarlo sobre la app actual hay que desinstalar antes (el usuario aceptó porque son pruebas). Pendiente de probar en el Xiaomi según `analisis/PLAN_PRUEBAS.md`.

### 2026-12-07 — Limpieza de documentación: versión base, rutas de compilación y estado real

- **Rama**: `desarrollo`.
- **Qué**:
  - **Versión base**: se corrige «Box 1.0.1» por **Box 1.0.12** (`8d6503a8`) en `AGENTS.md` y en el contexto de este archivo. El resto de documentos ya decían 1.0.12.
  - **Rutas de compilación**: el proyecto Gradle está en `Android/src/`, no en `Android/`. Se corrigen los comandos de clonado/compilación en `AGENTS.md`, `README.md`, `README_EN.md` y `Android/README.md`, y la carpeta que se abre en Android Studio (`Android/src/`). En `Android/README.md` el clonado apuntaba además a la rama borrada `fase1-rendimiento`; ahora a `desarrollo`.
  - **Traspaso Linux**: `analisis/TRASPASO_LINUX.md` pasa a reflejar el HEAD real (`0297e54`, 2026-12-07) en la cabecera, la tabla de artefactos y la comprobación `git log -1`.
  - **Plan de pruebas**: `analisis/PLAN_PRUEBAS.md` deja de citar la rama `fase1-rendimiento` y la versión antigua «app v1.0.12 (26)»; ahora dice `desarrollo` y **v1.1.0 (100)**. Se anota que la revisión de hoy es solo documental.
  - **BUGS.md**: se elimina el bloque duplicado «BUG-047 (histórico de diagnóstico…)» que seguía bajo P2 aunque el bug estaba cerrado; su texto íntegro ya vive en `BUGS_CERRADOS.md#bug-047`.
  - **README (ES/EN)**: el estado actual ya no dice que la rama principal sea `main`: `desarrollo` es la rama de trabajo y `main` solo recibe lo validado. Se actualiza lo que está integrado (Voice Studio, app Modelos, dictado local) y lo pendiente (fase de voz a texto, app Modelos y BUG-046). En el roadmap, Voice Studio pasa a hecho con su alcance real (MP3/M4A/OGG/FLAC, recorte con onda, FX y A/B).
- **Por qué**: al revisar el proyecto se detectaron datos desfasados que podían llevar a un agente o a una persona nueva a compilar en la carpeta equivocada, a dudar de la versión base o a creer que un bug cerrado seguía abierto. Todo son documentos; no se ha tocado código, `analisis/PRUEBAS.md` ni los submódulos.
- **Archivos exactos**: `AGENTS.md`, `README.md`, `README_EN.md`, `Android/README.md`, `analisis/CAMBIOS.md`, `analisis/TRASPASO_LINUX.md`, `analisis/PLAN_PRUEBAS.md`, `analisis/BUGS.md`.
- **Verificación**: revisión de `git diff` limitada a esos ocho archivos; sin compilación ni tests (cambio solo de documentación). Los comandos de compilación corregidos coinciden con `analisis/TRASPASO_LINUX.md` §3–§4 y con el árbol real (`Android/src/gradlew`).

### 2026-12-04 — Documento de traspaso a Linux

- **Qué:** nuevo [`TRASPASO_LINUX.md`](TRASPASO_LINUX.md) con todo lo necesario para retomar el proyecto en otra máquina: qué está en git y qué no, versiones exactas del entorno (JDK 21, Gradle 9.9.0, AGP 9.5.1, Kotlin 2.4.21, SDK 37/36, NDK 27.2.12479018, CMake 3.22.1), pasos de clonado con submódulos y `local.properties`, comando del APK release arm64, datos del último APK (MD5 `442FE6420FC404F0D408714641B597CA`, enlace GoFile) y aviso de copiar `~/.android/debug.keystore` para no romper las actualizaciones.
- **Por qué:** el equipo de Windows se cambia a Linux y no debe quedar nada importante solo en este disco. Se comprobó `git fsck --full --strict` sin errores, árbol limpio y `desarrollo` empujado en `1226d71`.
- **Archivos:** `analisis/TRASPASO_LINUX.md` (nuevo), `analisis/CAMBIOS.md`.
- **Aparte:** las fuentes sueltas `nexo-integracion/` (no versionadas) se copiaron a `referencia/nexo-integracion/` del repo `NeuroMixNexo` (DJ aislado), porque contenían `DjRuntime.java`, `DjHostAdapter.java` y `DjCatalog.java`, que no existen en `Nexo/Android/src/engine`.

### 2026-12-03 — APK de prueba de Parakeet (fase 5, tanda C)

- **Rama**: `desarrollo`.
- **Qué**: APK release arm64 con Parakeet TDT 0.6B v3 como tercer motor de dictado.
  - Ruta local: `Android/src/app/build/intermediates/apk/release/app-release.apk`.
  - Tamaño: 533.108.708 B · MD5 `442FE6420FC404F0D408714641B597CA`.
  - `com.temposo.nexo` 1.1.0, sin `testOnly` (verificado con `aapt2 dump xmltree`), sin restos del
    DJ (`neuromix`/`DjAppScreen` = 0) y sin permiso `READ_MEDIA_AUDIO`.
  - Los `.dex` contienen `nemo_transducer`, `SherpaOffline` y «Parakeet TDT 0.6B v3».
  - Enlace: https://gofile.io/d/FHgoPsxt
- **Tests**: `:app:testDebugUnitTest` → 66 suites, **420 pruebas, 0 fallos**.
- **Motivo**: probar en el Xiaomi 2311DRK48G la descarga de ~670 MB, el dictado por turnos en
  español/inglés, «Archivo» con audios largos y el consumo de memoria con el GGUF cargado.

### 2026-12-03 — Parakeet TDT 0.6B v3 como tercer motor de dictado (fase 5, tanda C)

- **Rama**: `desarrollo`.
- **Qué**:
  - **Nuevo motor «Parakeet TDT 0.6B v3»** en «Voz a texto»: sherpa-onnx `OfflineRecognizer`
    (transducer NeMo, int8, CPU). Cubre 25 idiomas europeos (español incluido), así que no hace
    falta un Whisper aparte para dictar en varios idiomas. Es por turnos: graba hasta que
    `SpeechGate` detecta el silencio de cola y entonces transcribe, sin parciales.
  - **Modelos separados por familia**: `AsrModelKind` (`STREAMING`/`OFFLINE`) dentro de
    `AsrModelInfo` y guardado en `kind.txt`; hay un modelo activo por familia
    (`active_streaming`/`active_offline`, con migración de la clave antigua `active`). Antes de
    existir Parakeet todos los modelos eran streaming y siguen leyéndose así si no tienen
    `kind.txt`.
  - **Descarga**: el catálogo `AsrPresets` incluye Parakeet int8 (`encoder`/`decoder`/`joiner` +
    `tokens`, ~670 MB decimales / 640 MiB) con nota de licencia CC-BY-4.0 y atribución a NVIDIA y
    sherpa-onnx. La descarga temporal va en una subcarpeta por preset (`asr/staging/<preset>`) para
    que Kroko y Parakeet no mezclen sus `encoder.onnx`. El diálogo deja elegir entre Kroko y
    Parakeet y muestra la licencia del elegido.
  - **Audio largo**: `OfflineAudio.splitAtSilence` corta el archivo en la pausa más silenciosa
    cercana a los 15 s (nunca en ventanas fijas, sin pasar de 20 s), tal como recomienda el export;
    si no hay pausa usa el punto más flojo y pega los restos de menos de 0,5 s. También normaliza el
    pico a 0,9 con tope ×8, porque Parakeet falla con grabaciones muy bajas
    (`k2-fsa/sherpa-onnx#4024`). El dictado en vivo aplica la misma normalización al turno.
  - **Integración**: Parakeet es una opción más del selector de motor; funciona en «En vivo»,
    «Archivo» y el botón manos libres del chat. Al cambiar de pestaña o cerrar el ViewModel se
    corta el micrófono y se liberan los ~640 MiB del modelo. En el chat, tras enviar el turno se
    cierra el micrófono pero el modelo sigue caliente para el siguiente.
  - **Tests**: 18 pruebas nuevas (troceado por silencios, normalización de ganancia, catálogo de
    presets y familia/missing de `AsrModels`). Total: **66 suites, 420 pruebas, 0 fallos**.
- **Archivos nuevos**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaOffline.kt` — carga del
    `OfflineRecognizer` por reflexión (constructores sin argumentos + setters,
    `model_type = "nemo_transducer"`, `greedy_search`, `FeatureConfig(16000, 80, 0f)`) y
    decodificación de un bloque de audio.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/OfflineAudio.kt` — lógica pura:
    troceado en pausas y normalización de ganancia.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaOfflineDictation.kt` —
    micrófono + `SpeechGate` para el dictado por turnos (máximo 20 s), con el modelo caliente.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaOfflineTranscriber.kt` —
    transcripción de archivos por trozos, con progreso y modelo cacheado.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaOfflineDictationViewModel.kt`
    — puente al hilo principal para Compose.
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/OfflineAudioTest.kt` — 10 pruebas.
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/AsrPresetsTest.kt` — 6 pruebas.
- **Archivos modificados**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrModels.kt` — `AsrModelKind`,
    `kindOf`, `info(kind)`, `active(context, kind)`, `setActive(..., kind)`, `create(..., kind)` y
    borrado de las tres claves de activo; lectura tolerante de `label.txt`/`kind.txt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrPresets.kt` — preset
    `PARAKEET_V3`, campo `kind`, textos de licencia y `all` con los dos presets.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SttModels.kt` — `SttEngine.PARAKEET`,
    `parakeetReady`, `labelOf` y comentarios; `streamingReady` usa la familia streaming.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrDictationViewModel.kt` — pide
    el modelo streaming explícitamente.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttAppScreen.kt` — motor
    Parakeet en «En vivo» (relanza turno) y en «Archivo» (troceado en pausas, progreso y modelo
    activo), textos y liberación al salir.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttSettingsSection.kt` —
    Parakeet en el selector de motor y aclaración de que el idioma solo aplica a Whisper.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/AsrSettingsSection.kt` —
    activo por familia, etiqueta «por turnos (Parakeet)» y aviso si falta la librería.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/AsrModelDownloadDialog.kt` —
    elección de preset, staging por preset, licencia dinámica y activación con la familia correcta.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreeButton.kt` —
    dictado manos libres con Parakeet (turno por turnos, modelo caliente).
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/AsrModelsTest.kt` — `kindOf` y
    `missingFiles` con carpetas temporales.
- **Motivo**: el usuario pidió un tercer motor más preciso y multilingüe que Kroko y que no obligue
  a descargar un Whisper; Parakeet v3 es el que mejor encaja en el AAR ya incluido. Plan B si en el
  móvil no convence: Qwen3-ASR (también soportado por el AAR y con español).

### 2026-12-03 — Pulido de «Voz a texto» (fase 5): dictado continuo, silencio y edición

- **Rama**: `desarrollo`.
- **Qué**:
  - **Dictado continuo en «En vivo» (streaming)**: al cerrar un turno ya no se cierra el
    micrófono; el motor resetea el reconocedor y sigue leyendo del mismo `AudioRecord`. Antes se
    paraba, se esperaban 300 ms y se reabría, y en ese hueco se perdía el inicio del turno
    siguiente. El chat conserva el corte para no grabar la respuesta del personaje. Al cambiar de
    pestaña se corta el micrófono, porque en modo continuo ya no se pararía solo.
  - **El silencio ya no corta la sesión (Whisper)**: si `SpeechGate` no oye nada en 8 s, o solo
    un golpe/tos, el turno se descarta y se sigue escuchando con el aviso «No se oyó nada; sigo
    escuchando…». Antes terminaba con error y dejaba el dictado parado.
  - **«Archivo» sin Whisper**: el botón «Elegir audio» queda desactivado y pasa a decir «Instala un
    Whisper para elegir audio»; ya no deja elegir un archivo para fallar después.
  - **Estados de carga**: «En vivo» muestra «Preparando el motor de voz…» al arrancar, el streaming
    ya avisaba «Cargando voz local.» y el primer turno de Whisper avisa de que carga el modelo
    («Cargando el modelo Whisper (la primera vez tarda)…») en vez de decir solo «Transcribiendo».
  - **Texto editable**: los resultados de «En vivo» y «Archivo» pasan de `Text` a
    `OutlinedTextField`, así que se pueden corregir antes de copiar.
  - **Modelos claros**: la cabecera de «Modelos» explica que «En vivo» y el chat usan el motor
    elegido, «Archivo» usa siempre Whisper y «Entender audio» necesita LiteRT-LM con audio.
- **Archivos modificados**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaStreamingDictation.kt` —
    propiedad `continuo`: al cerrar turno resetea y sigue escuchando en vez de `break`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrDictationViewModel.kt` — nuevo
    parámetro `continuo` (por defecto `false`) que se pasa al motor antes de `start`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperTurnDictation.kt` —
    reintento ante `NO_SPEECH` y turnos demasiado cortos (`listo` + reinicio de `SpeechGate`).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperDictationViewModel.kt` —
    aviso de carga del modelo en la primera transcripción.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttAppScreen.kt` — dictado
    continuo, relanzado inmediato en Whisper, campos editables, bloqueo del selector sin modelo y
    estados de carga.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttSettingsSection.kt` — nota
    que asigna cada pestaña a su modelo.
  - `analisis/PLAN_PRUEBAS.md` — bloque de pruebas de la fase 5.
- **Motivo**: cerrar los huecos detectados al comparar con el dictado de Layla: pérdida de audio
  entre turnos, sesión que moría con el primer silencio, selector de archivo sin modelo, falta de
  estado de carga y texto no editable. Se descartó el solape de 1–2 s en las ventanas de 30 s de
  «Archivo»: obliga a deduplicar texto; la alternativa (cortar en la pausa más silenciosa) queda
  para una tanda posterior.
- **Pruebas**: `:app:testDebugUnitTest` en verde (402 pruebas, 64 suites, 0 fallos).
- **APK**: release arm64 sin `testOnly` (533.075.940 B, MD5 `F8374C8BA531FEBDAD5756D2EC1D5D2F`):
  https://gofile.io/d/gYC11job

### 2026-12-03 — Corrección del recuento de pruebas del commit de voz

- **Rama**: `desarrollo`.
- **Qué**: el recuento de pruebas anotado en la entrada «App «Voz a texto» unificada»
  decía 208; la ejecución verificada sobre `f99e2aa` da **402 pruebas** (64 suites, 0 fallos),
  incluidas las 15 de STT. Se corrige el número y se anota la verificación.
- **Archivos**: `analisis/CAMBIOS.md`.
- **Motivo**: el dato de 208 estaba desactualizado y el registro debe reflejar la ejecución real.
- **Contexto**: se comprobó además que el árbol estaba limpio en `f99e2aa`, que el trabajo del DJ
  quedó fuera del repo (patch `TODO-EL-DJ.patch`, 45 archivos: 7 modificados +21/−0 y 38 nuevos)
  y que la app «Voz a texto» sigue intacta.
- **APK**: relanzada desde el árbol limpio (sin la app DJ), arm64 y sin `testOnly`
  (533.075.940 B, MD5 `7F157EBC6C7814E64C4C93288F222A39`): https://gofile.io/d/enynZpD2

### 2026-12-03 — App «Voz a texto» unificada (STT) y dictado Whisper por turnos

- **Rama**: `desarrollo`.
- **Qué**:
  - **Una sola app de voz a texto**: «Transcripción» (Whisper) y «Preguntar con audio» (LiteRT-LM) dejan
    de ser dos accesos del inicio y se unen en «Voz a texto», con pestañas **En vivo** (dictado continuo
    con parciales y botones Copiar/Vaciar), **Archivo** (`.wav/.mp3/.m4a` → Whisper con idioma
    auto/es/en y ventanas de 30 s), **Entender audio** (solo si hay un modelo con `llmSupportAudio`,
    abre el chat de audio del modelo) y **Modelos**.
  - **El STT sale de los ajustes de TTS**: `AsrSettingsSection` y `AsrModelDownloadDialog` pasan de
    `ui/roleplay` a `ui/apps`; `TtsSettingsPanel` ya no monta la sección de dictado. La app «Texto a
    voz» vuelve a ser solo TTS.
  - **Varios modelos de dictado**: se elige motor (streaming Kroko por defecto o Whisper por turnos),
    idioma de Whisper y el Whisper activo. Los Whisper reutilizan la tarea `WHISPER` de `ModelManager`
    (misma descarga reanudable, progreso y borrado), sin duplicar catálogo ni descargas.
  - **Whisper por turnos en el chat**: nuevo `WhisperTurnDictation` (AudioRecord 16 kHz + `SpeechGate`)
    que graba hasta el silencio de cola y transcribe el turno con `WhisperTranscriber` (modelo caliente
    entre turnos). `HandsFreeButton` lo usa si el motor elegido es Whisper y hay modelo; si no, cae al
    streaming y luego al dictado del sistema.
  - **Entender audio condicionado**: la pestaña solo se construye si la tarea `llm_ask_audio` tiene
    modelos con `llmSupportAudio`; al abrir navega a `$ROUTE_MODEL/llm_ask_audio/<modelo>?autoResume=false`.
- **Archivos nuevos**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SttModels.kt` — motor, idioma y Whisper
    activo sobre los modelos de la tarea `WHISPER`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperAudio.kt` — ventanas de 30 s,
    lectura de WAV PCM 8/16/32 bits y decodificación a 16 kHz mono.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperTranscriber.kt` — transcripción
    de archivos y turnos con el motor Whisper cacheado por ruta.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SpeechGate.kt` — corte de turno por RMS
    (silencio de cola, espera máxima y tope de 30 s).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperTurnDictation.kt` — grabación del
    turno y transcripción al callar.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/WhisperDictationViewModel.kt` — puente
    con la interfaz y modelo Whisper caliente entre turnos.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttAppScreen.kt` — app «Voz a texto»
    con las cuatro pestañas.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/SttSettingsSection.kt` — motor,
    idioma, modelos Whisper (descarga) y biblioteca de streaming.
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/SttModelsTest.kt` (5 casos),
    `SpeechGateTest.kt` (4 casos) y `WhisperAudioTest.kt` (6 casos).
- **Archivos movidos** (cambio de paquete a `ui.apps`):
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/AsrSettingsSection.kt`
    (antes `ui/roleplay/AsrSettingsSection.kt`).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/AsrModelDownloadDialog.kt`
    (antes `ui/roleplay/AsrModelDownloadDialog.kt`).
- **Archivos modificados**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BoxApps.kt` — `STT` sustituye a
    `TRANSCRIBE`/`AUDIO_ASK` y entrada «Voz a texto» con su descripción.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt` — ruta
    `box_app_stt`, su `composable` y los dos `onOpenApp` apuntando a la app nueva.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt` — quita el
    montaje de `AsrSettingsSection`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrDictationViewModel.kt` — el streaming
    solo se considera disponible si el motor elegido es streaming.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreeButton.kt` — elige
    Whisper por turnos, streaming o dictado del sistema.
  - `analisis/PLAN_PRUEBAS.md` — bloque pendiente de la app «Voz a texto» y referencias actualizadas.
- **Motivo**: concentrar todo el STT en una app propia (sin perderse entre ajustes de TTS), ofrecer varios
  modelos con streaming rápido por defecto y Whisper como opción de precisión, y mantener dos accesos
  separados solo dentro de esa app en vez de dos iconos en el inicio.
- **Pruebas**: `:app:testDebugUnitTest` en verde (402 pruebas, incluidas las 15 nuevas de STT;
  recuento verificado el 2026-12-03 sobre `f99e2aa`, antes constaba 208 por error).
  APK release arm64 sin `testOnly` (533.256.196 B, MD5 `6B37F91E58D1FEBDDF40AD25EB4AED86`):
  https://gofile.io/d/xAj2Eybc
- **Pendiente**: validación en el Xiaomi (descarga de Whisper, «Archivo» con audios reales, «En vivo» en
  ambos motores y dictado Whisper en el chat) según `analisis/PLAN_PRUEBAS.md`.

### 2026-12-03 — Dictado local en streaming (fase 3) y arreglos de Whisper

- **Rama**: `desarrollo`.
- **Qué**:
  - **Dictado local 100 % offline en el chat**: nuevo paquete `asr/` que graba del micrófono a 16 kHz y
    reconoce **mientras hablas** con sherpa-onnx (Zipformer en streaming) sobre CPU. Los parciales
    aparecen en el campo de texto y, cuando callas, el turno **se envía solo**: no hace falta pulsar
    nada ni tener conexión (el dictado del sistema falla sin señal).
  - **Modelo**: Kroko español en streaming (`csukuangfj/sherpa-onnx-streaming-zipformer-es-kroko-2025-08-06`)
    + detector de voz **Silero** (~2 MB) para cerrar el turno con el silencio real. Se descarga desde
    Hugging Face con `HfClient` (reanudable) a `filesDir/asr/models/<id>` y se activa en Ajustes.
  - **Interfaz**: nueva sección «Dictado local» dentro de Voz (Ajustes → Voz), con interruptor para
    usarlo en el chat, lista de modelos, borrado y descarga. `HandsFreeButton` usa el dictado local si
    hay modelo y cae al reconocimiento del sistema si no; al enviar el turno cierra el micrófono y vuelve
    a escuchar cuando el modelo termina y el TTS calla (política que ya existía).
  - **Whisper como respaldo**: se graba con tope de 30 s (ventana nativa) y se transcribe con
    `language = "auto"` en vez de `"en"`, para español e inglés sin tocar código.
  - **Nota de voz en GGUF**: se cubre con el dictado local (transcribe y lo inyecta como texto normal),
    así que **no** se añade botón aparte ni se manda audio al modelo; el envío de audio de LiteRT-LM se
    mantiene solo para los Gemma 4 (`llmSupportAudio`).
- **Archivos nuevos**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrModels.kt` — biblioteca de modelos
    (carpeta, activo, interruptor, alta/baja, nombres seguros).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrPresets.kt` — catálogo (Kroko ES + Silero).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/UtteranceTracker.kt` — lógica pura de
    cierre de turno (endpoint o silencio de cola; descarta ruidos < 250 ms).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/SherpaStreamingDictation.kt` — motor:
    `AudioRecord` → `OnlineRecognizer` (reflexión, como Kokoro) + Silero en ventanas de 512; parciales,
    auto-parada al cerrar el turno y modelo caliente entre turnos.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/asr/AsrDictationViewModel.kt` — puente con
    la interfaz; callbacks al hilo principal y recarga si cambia el modelo activo.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/AsrSettingsSection.kt` — sección
    de ajustes.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/AsrModelDownloadDialog.kt` —
    descarga con progreso, cancelación y reanudación.
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/asr/UtteranceTrackerTest.kt` (7 casos) y
    `AsrModelsTest.kt` (3 casos).
- **Archivos modificados**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt` — pasa
    `onPartial` para enseñar el texto mientras se habla.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreeButton.kt` — elige
    dictado local o del sistema, corta el micrófono al enviar y avisa por Toast mientras carga.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt` — monta la
    sección de dictado (solo en Ajustes, no en la app «Texto a voz»).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/whisper/WhisperViewModel.kt` — tope de 30 s
    y transcripción automática al alcanzarlo.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/whisper/WhisperScreen.kt` — pasa el modelo
    a `startRecording` para poder transcribir solo al llegar al tope.
  - `Android/src/whisper/src/main/java/com/google/ai/edge/gallery/whisper/WhisperEngine.kt` — idioma por
    defecto `"auto"`.
  - `Android/src/.gitignore` — ignora `.kotlin/` (caché de Gradle).
  - `analisis/PLAN_PRUEBAS.md` — bloque pendiente «Dictado local en streaming» con las pruebas en
    dispositivo (descarga, parciales, auto-envío, sin conexión, memoria, respaldo y Whisper).
- **Motivo**: el dictado del sistema necesita conexión y corta la conversación; con el motor local el
  roleplay por voz funciona sin red, envía al callar y deja el modelo cargado para responder rápido.
- **Pruebas**: `:app:testDebugUnitTest` en verde; `:app:compileDebugKotlin` sin errores. Pendiente de
  validar en el Xiaomi (descarga, carga inicial, parciales, auto-envío, RTF).

### 2026-12-02 — Ficha del personaje: diagnóstico de contexto (fase 4)

- **Rama**: `desarrollo`.
- **Qué**:
  - **`CharacterBudget`**: nuevo objeto de lógica pura que mide un personaje con la **misma**
    estimación de tokens que el indicador de contexto del chat
    (`ContextWindowPlanner.estimateTokens`: ~3 caracteres por token + coste fijo por bloque). Separa lo
    que **entra en el prompt fijo** (prompt de sistema construido por `CharacterPromptBuilder.build`,
    instrucciones posteriores al historial y **un** saludo) de lo que solo vive en la tarjeta
    (saludos alternativos, lorebook y notas del creador), para no asustar con 30 KB que nunca se
    envían. Calcula el porcentaje sobre el contexto real del modelo activo, los tokens libres y una
    lista de avisos ordenados por gravedad (crítico > aviso > informativo).
  - **Ficha del personaje**: nueva tarjeta «Contexto del personaje» con `~X %`, barra de uso,
    «~N de M tokens» con el modelo, tokens que quedan para la conversación, el aviso más importante
    y un botón **Revisar** que despliega el desglose por campo (caracteres y tokens, marcando lo que
    queda fuera del prompt), el número de entradas de lorebook que caben por turno y el recuento de
    saludos (medido el elegido o, si aún es aleatorio, el más largo). Se recalcula al cambiar de
    saludo en la propia hoja.
  - **Contexto real del modelo**: se resuelve con la misma prioridad que al cargar el motor —
    `contextLength` del motor guardado del personaje, luego el ajuste de **Rendimiento** para GGUF
    (si está fijado), y si no el **Max tokens** del modelo. La lista de personajes recibe ahora un
    `Map<String, Int>` con el contexto de cada modelo descargado, para que la ficha no tenga que
    adivinar el motor.
- **Por qué**: en la prueba en el Xiaomi no había forma de saber si un personaje gordo dejaba sin
  sitio a la conversación hasta que el chat empezaba a recortar; el diagnóstico lo enseña antes de
  abrir el chat y señala el campo culpable.
- **Archivos exactos**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterBudget.kt` (nuevo).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterDetailSheet.kt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt`.
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt`.
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/CharacterBudgetTest.kt` (nuevo).
  - `analisis/PLAN_FASES.md` (paso 1 de la fase 4 marcado como hecho).
- **Verificado**: `:app:testDebugUnitTest` en verde (8 casos nuevos de `CharacterBudgetTest`,
  incluidos tarjeta pequeña sin avisos, diálogo de ejemplo como campo más pesado, saludo elegido vs
  peor caso, saludos alternativos fuera del prompt, lorebook de 29 entradas, sin modelo, prompt que
  no cabe y separador de miles). La tarjeta real `Yes, My Liege.json` no está en el repositorio, así
  que el caso de lorebook se reproduce con 29 entradas sintéticas equivalentes.

### 2026-12-02 — `main` fusionado en `desarrollo` y contexto del proyecto al día

- **Rama**: `desarrollo`.
- **Qué**: se fusiona `main` (commits `98727ab` y `d52d4cf`) en `desarrollo` para que la rama de trabajo no diverja. Los dos commits de `main` solo tocaban `AGENTS.md` y `analisis/CAMBIOS.md` con el nombre antiguo («Box RolePlay») y la nota de una sola rama; se conserva la versión de `desarrollo` (nombre «Nexo», `com.temposo.nexo`, historial completo). Se retira del contexto la «excepción viva» de `modelos-unificados`, que ya se fusionó y se borró.
- **Por qué**: `main` tenía dos commits propios desde el último merge y `--ff-only` fallaba; fusionarlos ahora evita conflictos repetidos en cada fase.
- **Archivos**: `AGENTS.md`, `analisis/CAMBIOS.md`.
- **Verificado**: resolución de conflictos sin marcadores (`git checkout --ours` en ambos archivos, por ser `desarrollo` la versión más nueva); `git status` limpio tras el merge.

### 2026-12-02 — El chat solo ofrece modelos instalados, los residuos se limpian al instante y «Copiado» vuelve a «Copiar»

- **Rama**: `desarrollo`.
- **Qué**:
  - **Selector de modelos del chat**: la hoja «… models» (Chat libre, Roleplay y chat con
    personajes) listaba el catálogo entero de la tarea y, al elegir uno sin descargar, la pantalla
    se quedaba en el panel de «Download». Ahora solo muestra los modelos **ya descargados o
    importados**, con el modelo en uso siempre incluido y un aviso al pie («Para añadir más, abre
    Apps → Modelos»). La marca ✓ pasa a señalar el modelo que está usando ese chat (`currentModel`)
    y no el último `selectedModel` global, que podía venir de otra pantalla y salir en otra fila.
    El modelo anterior que se limpia al cambiar también es el del chat, no el global.
  - **Limpiar residuos al instante**: al confirmar, se limpiaban los archivos y luego se llamaba a
    `showSnackbar`, que suspende hasta que el aviso desaparece; la re-escritura de `residues` venía
    después, así que la tarjeta seguía en pantalla varios segundos hasta cambiar de pestaña y volver.
    Ahora se vuelve a escanear primero y el aviso se enseña después.
  - **Visión, botón de copiar**: «Copiado» se quedaba fijo hasta que cambiaba la respuesta. Ahora
    vuelve a «Copiar» a los 2,2 s, para poder copiar otra vez o repetir si el portapapeles falló.
- **Archivos exactos**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ModelPicker.kt`
    (filtro a modelos instalados, `currentModel`, marca del modelo en uso y aviso al pie).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ModelPickerChip.kt`
    (pasa el modelo del chat como actual y como anterior al cambiar).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt`
    (re-escaneo de residuos antes del aviso).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VisionScreen.kt`
    (el estado «Copiado» se reinicia con `delay`).
- **Por qué**: tres roces vistos en el Xiaomi. El chat ofrecía modelos que no están en el móvil y
  llevaba a una pantalla de descarga que no pinta nada ahí; «Limpiar residuos» parecía no hacer nada
  hasta cambiar de pestaña; y el botón de copiar de Visión se quedaba en «Copiado» para siempre.
- **Verificación**: `:app:compileDebugKotlin` correcto y `:app:testDebugUnitTest` en verde. APK release
  arm64 en `APK/Nexo-arm64-release.apk` (532.830.180 B, MD5 `f7991748e64bc5b1f8d1b9d84c469c27`, sin
  `android:testOnly`, verificado con `aapt2 dump xmltree`). Pendiente de prueba manual en el Xiaomi.
  Sin cambios en submódulos ni en `analisis/PRUEBAS.md`.

### 2026-12-02 — `modelos-unificados` fusionada en `desarrollo`

- **Rama**: `desarrollo` (fast-forward desde `modelos-unificados`; sin conflictos, 12 commits).
- **Qué**: se unifica en `desarrollo` todo el trabajo de la app Modelos (gestión honesta, importación
  sin trampas y proyector de visión) y se sube. Después se **elimina** la rama
  `modelos-unificados` (local y remota) al quedar fusionada, para volver a tener solo `main` y
  `desarrollo`. `main` sigue sin tocar hasta validar en el Xiaomi, como manda la regla de la única
  rama de pruebas.
- **Archivos exactos**: ninguno de código (solo este registro en `analisis/CAMBIOS.md`).
- **Por qué**: volver a tener una sola rama de trabajo/pruebas y que el trabajo deje de vivir en una
  rama aparte.
- **Verificación**: `f454317` en `origin/desarrollo` (y en `origin/modelos-unificados` hasta su
  borrado); árbol limpio. APK release arm64 en `APK/Nexo-arm64-release.apk` (532.830.180 B, MD5
  `4fee0262afba4d16c7fe8b924beefcdb`, sin `android:testOnly`).

### 2026-12-02 — Importar modelos sin preguntas trampa y desinstalar el proyector de visión con su modelo

- **Rama**: `modelos-unificados`.
- **Qué**:
  - **Importación más corta**: el diálogo de importar ya no pregunta top-k, top-p ni temperatura (se
    usan los valores por defecto de la app) y desaparece el selector de «aceleradores compatibles»,
    que arrancaba con solo CPU y dejaba al modelo atrapado en «Solo admite CPU» para siempre. El
    motor y los aceleradores se deducen del archivo: los `.gguf` van a llama.cpp en CPU; los LiteRT
    (`.task`, `.litertlm`, `.tflite`, `.bin`) arrancan en CPU con GPU disponible.
  - **«Editar» desbloquea la GPU**: para un modelo LiteRT, el diálogo ofrece siempre CPU y GPU
    (además de las que declare el modelo), así que los modelos importados antes con solo CPU pueden
    pasar a GPU a mano. Los GGUF siguen explicando que van en CPU.
  - **Desinstalar con su proyector**: el diálogo de «Desinstalar» enseña una casilla «Borrar también
    el proyector de visión (X MB)», marcada solo cuando nadie más lo usa. Si lo comparten otros
    modelos instalados de la misma familia, lo referencia un motor guardado o es el que usa el motor
    ahora mismo, no se ofrece y se explica por qué se conserva. Al borrarlo se libera el archivo, su
    enlace del catálogo vuelve a «sin descargar» y, si era el activo, se vacía `EnginePerfStore.mmproj`.
    `cancelDownloadModel()` sigue llamando a `deleteModel` sin el flag, así que cancelar una descarga
    nunca se lleva un proyector.
  - **Residuos de verdad**: `mmprojInUse` contaba **todos** los proyectores del catálogo, aunque su
    modelo no estuviera instalado; por eso «Limpiar residuos» nunca ofrecía un `mmproj` huérfano.
    Ahora solo cuentan los de un grupo con modelo instalado, el elegido en Rendimiento y los que usan
    motores guardados. La tarjeta de residuos menciona también los proyectores sin modelo.
  - **Plan de las fases 3-5**: [`PLAN_FASES.md`](PLAN_FASES.md) recoge audio unificado (Whisper
    local + voz por personaje), reparación/traducción de personajes y traducción de tarjetas de la
    tienda, con el caso real de `Yes, My Liege.json` medido.
- **Archivos exactos**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/ProjectorLinks.kt`
    (nuevo: proyector de un modelo, quién lo comparte y cuándo se puede borrar; funciones puras).
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/downloads/ProjectorLinksTest.kt`
    (nuevo: 7 pruebas del proyector).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt`
    (`deleteModel(model, alsoDeleteProjector)`, `projectorFor`, `deleteProjectorFile`,
    `installedModelFiles`, `markCatalogLinkAsDeleted(fileName)` y el `mmprojInUse` corregido).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/ConfirmDeleteModelDialog.kt`
    (casilla del proyector, motivo para conservarlo y espacio total liberado).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/DeleteModelButton.kt`
    (calcula el proyector al pulsar «Desinstalar» y pasa la elección).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelImportDialog.kt`
    (sin top-k/top-p/temperatura ni selector de aceleradores; `acceleratorsFor(fileName)`).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelEditDialog.kt`
    (CPU y GPU siempre disponibles para LiteRT).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt`
    (texto de «Archivos sin usar» con proyectores).
  - `analisis/PLAN_FASES.md` (nuevo: plan de las fases 3-5).
- **Por qué**: tres trampas de la app Modelos que se veían en el Xiaomi. Importar un LiteRT sin tocar
  el selector lo dejaba en CPU para siempre, sin manera de arreglarlo desde «Editar». Desinstalar un
  modelo dejaba su proyector de visión ocupando 800 MB-1 GB sin ninguna forma de borrarlo desde la
  app, y «Limpiar residuos» tampoco lo encontraba porque el catálogo lo daba por «en uso».
- **Verificación**: `:app:testDebugUnitTest` en verde (369 pruebas, 0 fallos) y
  `:app:compileDebugKotlin` correcto. APK release arm64 en `APK/Nexo-arm64-release.apk`
  (532.830.180 B, MD5 `4fee0262afba4d16c7fe8b924beefcdb`, sin `android:testOnly`, verificado con
  `aapt2 dump xmltree`). Pendiente de prueba manual en el Xiaomi. Sin cambios en submódulos ni en
  `analisis/PRUEBAS.md`.

### 2026-12-02 — «Mis modelos»: tarjetas sin botones tras borrar, fondo cortado y cuantizaciones que dejaban de figurar como instaladas

- **Rama**: `modelos-unificados`.
- **Qué**:
  - **Botones que desaparecían tras desinstalar**: al borrar un modelo, la tarjeta que subía de posición conservaba el estado de descarga del modelo borrado (sin descarga), así que se quedaba sin icono, sin papelera y con el panel de descarga de una tarjeta vacía («Open»/descarga) hasta salir y volver a entrar. La clave de los `items` era inexistente, así que Compose reutilizaba el estado por posición; ahora cada fila lleva `key = { it.name }` y el estado interno de la tarjeta se recalcula con `remember(model)`.
  - **Fondo cortado con la lista vacía o con pocos modelos**: el color de superficie se pintaba en el propio `LazyColumn`, que se encoge al alto de su contenido, y por debajo quedaba el verde de la app cortado a media pantalla. El fondo pasa a un `Box` a tamaño completo (`fillMaxSize`) y el `LazyColumn` solo lista.
  - **Cuantización ya descargada que volvía a salir sin instalar**: cambiar de q2 a q4 y volver a q2 marcaba el archivo como no descargado aunque seguía en disco. `selectVariant` borraba el archivo completo de la cuantización anterior (dejaba de existir y no había nada que reconciliar) y la reconciliación solo miraba un sentido (COMPLETED sin archivo → IDLE). Ahora al cambiar de cuantización solo se descarta el `.part` de la anterior, `reconcileFiles` también promueve a COMPLETED los enlaces cuyo archivo ya está en disco, se reconcilia al cambiar de variante y cada chip de cuantización lleva un check si ese archivo ya está descargado.
- **Archivos exactos**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/ModelItem.kt` (`remember(model)` para estado de descarga y expansión + comentario del motivo).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt` (fondo en `Box` con `fillMaxSize`, `key = { it.name }` en las listas de modelos instalados e importados).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelList.kt` (`key = { it.name }` en los modelos recomendados de una tarea).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkStore.kt` (`reconcileFiles` bidireccional: IDLE/PAUSED/FAILED con archivo en disco → COMPLETED).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsViewModel.kt` (`selectVariant` ya no borra el modelo descargado, reconcilia tras cambiar; nuevo `isVariantInstalled`).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsScreen.kt` (check en el chip de las cuantizaciones ya descargadas).
- **Por qué**: tres fallos de estado vistos en el Xiaomi al probar el rediseño. El más grave era el de las cuantizaciones: la app borraba un modelo de 3–4 GB por el simple hecho de mirar otra versión en el catálogo, y encima luego decía que nunca se había descargado. El estado de Compose por posición era la causa del «Big» (tarjeta a medio pintar) tras desinstalar.
- **Verificación**: `:app:compileDebugKotlin` y `:app:testDebugUnitTest` en verde (362 pruebas, 0 fallos); APK release arm64 en `APK/Nexo-arm64-release.apk` (532.813.796 B, MD5 `689e09b0d00ddbeef59c23f6c2508dfb`) publicado en https://gofile.io/d/AQzyRUzg (sin `android:testOnly`, ver nota de build de la entrada del 2026-12-01). Pendiente de prueba manual en el Xiaomi. Tres comprobaciones nuevas al final de la sección pendiente de `analisis/PLAN_PRUEBAS.md`. Sin cambios en submódulos ni en `analisis/PRUEBAS.md`.

### 2026-12-01 — Gestión de modelos honesta: catálogo sin «Usar», «Desinstalar», parciales y residuos

- **Rama**: `modelos-unificados`.
- **Qué** (rediseño acordado de la app Modelos):
  - **Catálogo**: una tarjeta descargada muestra el chip **«Instalado»** y un botón **«Abrir en Mis modelos»**. Desaparecen «Usar» y «Borrar archivo»: lo instalado se gestiona en «Mis modelos», no desde el catálogo. Al abrir la pestaña se relee el disco (`reconcileFiles`), así que lo desinstalado en «Mis modelos» deja de salir como «Instalado» sin reiniciar la app.
  - **Descargas en pausa o fallidas**: nota «Quedaron X parciales» y botón **«Descartar parciales (X)»** (borra el `.part` y deja el enlace listo para empezar de cero). También en la tarjeta del proyector de visión.
  - **«Mis modelos» → Desinstalar**: el diálogo dice qué se borra, cuántos GB libera y qué **no** se pierde (chats, personajes, ajustes). El botón confirmar reza «Desinstalar (X)» en rojo. Al desinstalar, el enlace del catálogo vuelve a «sin descargar» (antes seguía como instalado hasta reiniciar).
  - **Limpiar residuos**: tarjeta «Archivos sin usar» en «Mis modelos» (solo si hay algo) con diálogo que desglosa descargas a medias, modelos que ya no están en la lista y proyectores de visión sin modelo, y confirma cuánto se libera. Nunca toca modelos instalados, chats, personajes ni ajustes; los `.part` de descargas que se pueden reanudar (en marcha, en pausa o fallidas) quedan fuera del escaneo.
  - **Probar**: abre un **chat nuevo** con ese modelo (`LLM_CHAT`, `autoResume=false`) y ya **no** cambia el modelo predeterminado de las apps.
  - **Editar**: arreglado el desplazamiento del diálogo. Con `verticalScroll` antes de `heightIn` el contenido se recortaba a 380 dp sin nada que desplazar: el aviso de visión salía cortado y «Motor de imagen (visión)» no se podía alcanzar ni seleccionar.
- **Archivos exactos**:
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/ResidueScanner.kt` (nuevo: tipos de residuo, informe y escaneo/borrado puro y comprobable).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsScreen.kt` (chip «Instalado», «Abrir en Mis modelos», «Descartar parciales» y reconciliación al entrar).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsViewModel.kt` (`partialBytes`, `discardPartial`, `reconcile`).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt` (navegación a la pestaña «Mis modelos», tarjeta y diálogo «Limpiar residuos», escaneo al entrar y al cambiar modelos/descargas).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt` (`markCatalogLinkAsDeleted`, `reconcileDownloadLinks`, `scanResidues`, `cleanResidues`).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelEditDialog.kt` (orden de `heightIn` y `verticalScroll`).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt` («Probar» abre chat; se quitan `onUseModel`/`onUseVision`).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/ConfirmDeleteModelDialog.kt` (diálogo explicativo «Desinstalar»).
  - `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/DeleteModelButton.kt` (descripción «Desinstalar modelo»).
  - `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/downloads/ResidueScannerTest.kt` (nuevo: 4 pruebas de escaneo, huérfanos, parciales activos y borrado).
  - `analisis/PLAN_PRUEBAS.md`, `analisis/CAMBIOS.md`.
- **Por qué**: el catálogo ofrecía dos acciones («Usar»/«Borrar archivo») que fijaban el modelo por defecto y mezclaban descarga con gestión; el borrado no explicaba qué se llevaba por delante ni cuánto liberaba, y quedaban `.part`, modelos huérfanos y `mmproj` sin dueño ocupando espacio sin decírselo a nadie. El diálogo Editar, además, era inutilizable por el recorte del scroll.
- **Verificación**: commit `5752348` en `modelos-unificados`; `:app:compileDebugKotlin` y `:app:testDebugUnitTest` en verde (362 pruebas, 0 fallos); APK release arm64 en `APK/Nexo-arm64-release.apk` (532.813.796 B) publicado en https://gofile.io/d/pWolUfXa (sin `android:testOnly`, ver nota). Pendiente de prueba manual en el Xiaomi. Sin cambios en submódulos ni en `analisis/PRUEBAS.md`.
- **Nota de build (importante para los próximos APK)**: `-Pandroid.injected.build.abi=arm64-v8a` hace que AGP trate el build como «inyectado» desde el IDE y marque el manifiesto con `android:testOnly="true"`, así que el APK no se puede instalar desde un gestor de archivos (INSTALL_FAILED_TEST_ONLY). El flag que lo desactiva es **`-Pandroid.injected.testOnly=false`**; `-Pandroid.injected.build.testOnly=false`, que se venía usando, **no existe** y no hacía nada. Comando correcto: `:app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a' '-Pandroid.injected.testOnly=false' -x lintVitalRelease`. Comprobación: `aapt2 dump xmltree APK --file AndroidManifest.xml` no debe contener `testOnly`.

### 2026-12-01 — Tarjetas del catálogo: el título mostraba el volcado del enlace (`DownloadLink(id=…, label=…)`)

- **Rama**: `modelos-unificados`.
- **Síntoma**: en la pestaña «Catálogo» la tarjeta del modelo GGUF (p. ej. «Gemma 4 E4B · GGUF») se titulaba con `DownloadLink(id=catalog-gemma4-e4b, label=Gemma 4 E4B · GGUF, url=https://huggingfac…`. El saneado de etiquetas añadido en `2984a11` no lo arreglaba porque la etiqueta guardada siempre fue correcta: el texto crudo se componía al dibujar la tarjeta.
- **Causa**: en `DownloadsScreen.kt` el título usaba `"$link.label · $currentQuant"`. En Kotlin, `$link.label` **no** es una propiedad: se interpreta como `link.toString()` seguido del texto literal `.label` (para acceder a la propiedad hay que escribir `${link.label}`). Por eso aparecía el `toString()` del `data class`, con su propia etiqueta dentro, y el `· Q4_K_M` quedaba recortado por el `maxLines = 2`.
- **Qué**:
  - `data/downloads/DownloadLink.kt`: nuevos `DownloadLinkFormat.quantOf(link)` (cuantización elegida de la familia) y `DownloadLinkFormat.title(link)` (nombre legible + cuantización), con comentario explicando la trampa de la plantilla.
  - `ui/downloads/DownloadsScreen.kt`: la tarjeta usa `DownloadLinkFormat.title(link)`; se elimina la variable `currentQuant` local.
  - `test/.../DownloadLinkTest.kt`: prueba de regresión que exige `"Gemma 4 E4B · GGUF · Q4_K_M"` y prohíbe `DownloadLink(` / `url=` en el título.
- **Por qué**: era el último resto del arreglo visual de las tarjetas del catálogo y afectaba a todas las familias GGUF con cuantización elegida.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLink.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkTest.kt`, `analisis/CAMBIOS.md`. Sin cambios: submódulos, `analisis/PRUEBAS.md`.

### 2026-12-01 — El codificador de visión también en CPU por defecto

- **Rama**: `modelos-unificados`.
- **Qué**: el motor del codificador de imagen (visión) de los LiteRT pasa a **CPU por defecto**, en línea con el resto de motores. GPU queda disponible en «Modelos → Editar → Motor de imagen».
  - `data/Consts.kt`: `DEFAULT_VISION_ACCELERATOR` pasa de `Accelerator.GPU` a `Accelerator.CPU`.
  - `data/Model.kt`: el campo `Model.visionAccelerator` nace en `Accelerator.CPU` (afecta a los modelos importados, que no pasan por la allowlist).
  - `Android/src/app/src/main/assets/model_allowlist.json`: los dos modelos con visión (`gemma-4-E2B-it`, `gemma-4-E4B-it`) pasan de `"visionAccelerator": "gpu"` a `"cpu"`.
  - `ui/llmchat/LlmChatModelHelper.kt`: el valor de reserva (`else`) del `when` del backend de visión pasa de `Backend.GPU()` a `Backend.CPU()`, para que un valor desconocido no fuerce GPU.
  - `ui/modelmanager/ModelEditDialog.kt`: si no hay ajuste guardado ni valor del modelo, el diálogo preselecciona CPU.
- **Por qué**: el usuario aclaró que el ajuste que quería controlar era el de visión y que prefiere CPU por defecto (GPU solo si se elige a mano). Los GGUF no cambian: su proyector `mmproj` corre siempre dentro de llama.cpp, que está compilado sin CUDA/Vulkan/OpenCL.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/Consts.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/Model.kt`, `Android/src/app/src/main/assets/model_allowlist.json`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelEditDialog.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`. Sin cambios: submódulos, `analisis/PRUEBAS.md`.

### 2026-12-01 — LiteRT oficiales también en CPU, benchmark que compara motores y motor de visión por modelo

- **Rama**: `modelos-unificados`.
- **Qué**:
  - `ModelAllowlist.kt` (`AllowedModel.toModel()`): tras resolver la lista de aceleradores de la allowlist (`"gpu,npu,cpu"`) se **reordena con CPU delante**. Como el primer acelerador es el que se usa por defecto, ahora los LiteRT oficiales (Gemma 4 E2B/E4B, Gemma 3 1B, Qwen2.5 1.5B, DeepSeek-R1 1.5B) arrancan en **CPU** igual que los descargados/importados; GPU y NPU siguen disponibles y se eligen en «Modelos → Editar». Los modelos que solo admiten NPU/TPU no se tocan (`image`/`tiny_garden`/`mobile_actions`, que ya son `cpu`, tampoco cambian).
  - `data/characters/BenchMath.kt`: `BenchRow` gana `accel` (motor real de la medición: `CPU`/`GPU`/`NPU` en LiteRT, siempre `CPU` en GGUF), con valor por defecto vacío para no romper mediciones antiguas ni los tests.
  - `data/characters/BenchStore.kt`: guarda y relee `acc` junto al resto de la fila.
  - `ui/apps/BenchRunner.kt`: registra el motor efectivo de cada pasada (`accelerator` forzado, o el predeterminado del modelo cuando va en «Auto»), también en las filas fallidas.
  - `ui/apps/BenchmarkAppScreen.kt`: nuevo chip **«Comparar motores»** (junto a «Auto» y los chips de CPU/GPU/NPU) que mide cada modelo LiteRT marcado **una vez por motor** en la misma tanda; la cola pasa de `Triple` a la `BenchJob(model, cfg, tag, accelerator)` del propio archivo. En resultados, la tarjeta del modelo muestra el motor de la mejor medición y, si hay varios motores medidos, los lista ordenados («★ CPU · 12.3 t/s gen · …», «• GPU · …») y remite a «Modelos → Editar → Motor» para fijar el ganador.
  - `data/characters/ModelOverridesStore.kt`: `Overrides` gana `visionAccelerator` (clave `vision_accelerator`, con `clear()` incluido).
  - `ui/modelmanager/ModelEditDialog.kt`: bloque **«Motor de imagen (visión)»** con chips CPU/GPU, visible solo si el modelo lee imágenes y no es GGUF (en GGUF el proyector `mmproj` va dentro de llama.cpp, siempre en CPU).
  - `ui/modelmanager/ModelManagerViewModel.kt`: `applyModelOverrides()` aplica `vision_accelerator` como valor de configuración del modelo; nueva `backendKey(model)` = «motor de texto/motor de visión», usada por `isFirstInitialization()`, `setInitializationStatus()` y `updateModelInitializationStatus()`, de modo que cambiar cualquiera de los dos motores fuerza la recarga del modelo en el siguiente uso.
  - `ui/llmchat/LlmChatModelHelper.kt`: el acelerador de visión por defecto pasa de la constante `DEFAULT_VISION_ACCELERATOR` (GPU) al campo `Model.visionAccelerator` (que ya rellenaba la allowlist y no se leía en ningún sitio); el valor guardado en «Editar» sigue teniendo prioridad.
- **Por qué**: el usuario pidió que **todos** los modelos LiteRT, incluidos los oficiales, arranquen en CPU, y poder medir CPU contra GPU con la app Benchmark antes de decidir cuál dejar por modelo; además, el motor de visión solo se podía cambiar editar la allowlist.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/ModelAllowlist.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/BenchMath.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/BenchStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ModelOverridesStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BenchRunner.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BenchmarkAppScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelEditDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt`, `analisis/CAMBIOS.md`. Sin cambios: submódulos, `analisis/PRUEBAS.md`.

### 2026-12-01 — Modelos descargados/importados: CPU como acelerador por defecto

- **Rama**: `modelos-unificados`.
- **Qué**: los modelos que llegan desde el Catálogo (LiteRT oficiales `.task`/`.bin`, conversiones `.litertlm` abliteradas, abliterix y DarkIdol GGUF) y los importados a mano se registran con **CPU como acelerador por defecto**; GPU queda como segunda opción disponible.
  - `ModelManagerViewModel.kt` (`syncDownloadLinks`): la lista de aceleradores que se guarda al registrar una descarga pasa a ser siempre `CPU, GPU` (antes era `GPU, CPU` para los LiteRT del catálogo, y el primero de la lista es el que se usa por defecto).
  - `ModelManagerViewModel.kt` (`createModelFromImportedModelInfo`): ordena la lista de aceleradores guardados con CPU delante, para que también los modelos **ya instalados** (registrados con GPU primero) arranquen en CPU sin reinstalarlos. GPU sigue eligiéndose a mano en «Editar» o en la configuración del modelo, y los ajustes guardados en `ModelOverridesStore` siguen mandando.
- **Por qué**: el usuario pidió que los modelos descargados (los `litertlm` entre ellos) no se configuren con GPU por defecto, sino con CPU.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt`, `analisis/CAMBIOS.md`. Sin cambios: submódulos, `analisis/PRUEBAS.md`.

### 2026-12-01 — «Mis modelos» solo con lo instalado, acciones «Probar»/«Editar», fuera el benchmark del área de modelos

- **Rama**: `modelos-unificados` (segunda tanda sobre la unificación; se fusiona en `desarrollo` tras validarla en el Xiaomi).
- **Qué**:
  - `GlobalModelManager.kt`: «Mis modelos» lista **solo lo instalado** (`modelDownloadStatus[name].status == SUCCEEDED`), sin entradas para descargar (eso queda en «Catálogo»); el `LaunchedEffect` también reacciona a `modelDownloadStatus` para que la lista se actualice al terminar una descarga o borrar un archivo. El contador de la pestaña usa esa misma lista. La firma pasa de `onBenchmarkClicked` a `onTryModel`; se añade el diálogo de edición al final de la pantalla.
  - `ModelItem.kt` / `DownloadModelPanel.kt`: la fila de un modelo instalado ofrece **«Probar»** y **«Editar»** en lugar del botón de benchmark. «Probar» fija el modelo como predeterminado de inferencia; «Editar» abre capacidades y motor. El resto de listas (Catálogo, otras pantallas) conservan el botón de descarga/usar de siempre.
  - `ModelEditDialog.kt` (nuevo): diálogo con interruptores de **imagen, audio, pensamiento (thinking) y Mobile Actions**, y selector de **motor** con los aceleradores que declara el modelo (CPU/GPU/NPU). Los GGUF se muestran como CPU fija y los modelos con un solo acelerador no muestran selector.
  - `ModelManagerViewModel.kt`: `saveModelOverrides()` y `loadModelOverrides()` aplican y guardan los ajustes al momento; los ajustes se aplican **antes** de repartir el modelo por tareas en `createUiState()` (para que Visión/Audio/Mobile Actions lo vean desde el arranque) y `processTasks()` los reaplica a cada instancia nueva. `syncCapabilityTasks()` añade o quita el modelo de esas apps al guardar, sin reiniciar. `deleteModel()` limpia los ajustes del modelo borrado.
  - `ModelOverridesStore.kt` (nuevo): almacén propio (`SharedPreferences` `model_overrides`) con `Overrides(supportImage, supportAudio, supportThinking, supportMobileActions, accelerator)`; `null` significa «lo que declare el modelo».
  - `Model.kt`: las capacidades `llmSupportImage/Audio/TinyGarden/MobileActions/Thinking` pasan de `val` a `var` para poder ajustarlas sobre la instancia que comparten todas las tareas.
  - `GalleryNavGraph.kt`: «Probar» hace `RoleplaySettingsStore(context).setDefaultModel(model.name)` y navega a `box_inference` (no abre Chat). Se elimina el cableado de benchmark del gestor, las transiciones especiales de `ROUTE_BENCHMARK` y la ruta `benchmark/{modelName}` con su pantalla.
  - `ui/benchmark/BenchmarkScreen.kt`: **eliminado**. Era la pantalla que crasheaba al usarse; sus tres controles útiles ya viven en la app Benchmark (acelerador y los sliders de Prefill/Decode/runs).
  - `BenchmarkAppScreen.kt` / `BenchRunner.kt` / `BenchPrompt.kt`: la app Benchmark acepta acelerador por modelo LiteRT (GGUF siempre CPU) y sliders de Prefill (16–4096, 256), Decode (16–1024, 256) y número de pasadas (1–10, 3); `BenchPrompt.forPrefill()` recorta el prompt fijo para que el slider de Prefill tenga efecto real y comparable.
  - `ModelList.kt` / `ModelManager.kt`: se retira el parámetro `onBenchmarkClicked` (código heredado que debía seguir compilando).
  - `DownloadLinkStore.kt`: al cargar se sanean las etiquetas guardadas por versiones antiguas como `DownloadLink(id=…, label=…, url=…)`, reconstruyéndolas desde el nombre del archivo.
  - `ModelNameAndStatus.kt`: el tamaño del modelo usa `DownloadLinkFormat.size()` (mismo formato que el Catálogo: «4.63 GB» / «4746 MB») y el progreso usa `DownloadLinkFormat.mb()`, para que el mismo `.gguf` no aparezca con dos tamaños distintos.
  - `ClickableLink.kt`: la fila del enlace deja que el texto ocupe el ancho disponible y parta en varias líneas, en vez de recortarse cuando la URL es larga.
  - `ModelEditDialog.kt`: el bloque de opciones tiene altura máxima (`heightIn(max = 380.dp)`) y se desplaza, así que el diálogo no se sale de la pantalla; los chips de motor van en `FlowRow` para que CPU/GPU/NPU bajen de línea en vez de cortarse.
  - `GlobalModelManager.kt`: el aviso (snackbar) se pinta por encima del FAB de importar; antes el botón `+` tapaba el texto de confirmación.
  - `BoxApps.kt` y `CharacterStoreScreen.kt`: la cuadrícula de apps pasa de `fillMaxSize()` a `weight(1f)` dentro de su `Column`. Con `fillMaxSize()` la última fila se dibujaba por debajo del borde y quedaba recortada (el «panel inferior» cortado del vídeo).
- **Por qué**: el usuario pidió que «Mis modelos» sirva solo para gestionar lo ya instalado (eliminar, probar y editar capacidades/motor), que descargar viva solo en el Catálogo y que la pantalla de benchmark que crasheaba desaparezca del área de modelos. También había que unificar los títulos y tamaños que se veían en el vídeo.
- **Estado**: `compileDebugKotlin`, `testDebugUnitTest` y APK release arm64 correctos (357 tests, 0 fallos). APK: https://gofile.io/d/jzvnZt9o. Pendiente de validar en el Xiaomi: lista solo instalados, «Probar» abre Inferencia con el modelo elegido, «Editar» persiste tras reiniciar, benchmark desaparecido, títulos/tamaños limpios y cuadrículas sin recortes.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelEditDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelList.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/ModelItem.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/DownloadModelPanel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/modelitem/ModelNameAndStatus.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/Model.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ModelOverridesStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BenchmarkAppScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BenchRunner.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/BenchPrompt.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/ClickableLink.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BoxApps.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/benchmark/BenchmarkScreen.kt` (eliminado), `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`. Sin cambios: submódulos, `analisis/PRUEBAS.md`.

### 2026-12-01 — App «Modelos»: Descargas y Gestor de modelos unificados en una sola pantalla con dos pestañas

- **Rama**: `modelos-unificados` (creada desde `desarrollo`; el usuario pidió apartar este cambio para probarlo en una sola tanda sin bloquear `desarrollo`). Se eliminó la rama `voz-manos-libres`, ya fusionada y sin commits propios, en local y en remoto.
- **Qué**:
  - `GlobalModelManager.kt`: pasa a ser la app **Modelos** con `PrimaryTabRow` de dos pestañas. **«Mis modelos (N)»** es el gestor de siempre (usar, importar, borrar, benchmark) con el botón flotante de importar solo en esa pestaña; **«Catálogo»** es el catálogo de recomendados con buscador de Hugging Face. Parámetros nuevos `initialTab`, `onSearchHf`, `onUseModel` y `onUseVision`; la pestaña se recuerda con `rememberSaveable`.
  - `DownloadsScreen.kt`: el contenido deja de ser una pantalla con barra propia y pasa a ser `DownloadsCatalog(...)`, la pestaña que hospeda Modelos. Sin cambios en tarjetas, secciones, proyectores ni descargas: el progreso sigue en `DownloadsViewModel`/WorkManager y no depende de la pantalla.
  - `GalleryNavGraph.kt`: se elimina la ruta `box_downloads` y la constante `ROUTE_DOWNLOADS`; la ruta de Modelos acepta ahora `tab` (`0` = Mis modelos, `1` = Catálogo) además de `startImport`, con el helper `modelsRoute(tab, startImport)` que usan las apps, el inicio, Inferencia y el navegador de Hugging Face. «Añadir a Descargas» deja al usuario en la pestaña Catálogo.
  - `BoxApps.kt`: la app «Gestor de modelos» pasa a llamarse **«Modelos»** («Catálogo de recomendados, descargas, importar y borrar») y desaparece la app «Descargas» (`BoxAppIds.DOWNLOADS`).
  - `BoxHomeScreen.kt`: se quita la tarjeta «Descargas» del inicio y su parámetro `onDownloads`; queda un único acceso a modelos por «Tus apps».
  - Los datos siguen separados (`DownloadLinkStore` para el catálogo y su progreso; `Model` para lo registrado): solo se unifica la navegación, sin migraciones.
- **Por qué**: Descargas y Gestor de modelos harían lo mismo desde dos apps distintas con cuatro puertas de entrada; unificarlas evita inconsistencias (por ejemplo, borrar un archivo en el gestor y que la tarjeta de Descargas siguiera en «listo») sin tocar los almacenes ni el motor de descargas.
- **Estado**: `compileDebugKotlin` correcto y `testDebugUnitTest` con **357 tests, 0 fallos**. Commit `e10f686` en `modelos-unificados`. APK release arm64 correcto (`:app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a'`), `APK/Nexo-arm64-release.apk` actualizado (532.731.880 B, 14:15) y publicado en https://gofile.io/d/wVmtOi9D. Pendiente de probar en el Xiaomi 2311DRK48G: cambio de pestaña, importar desde el botón flotante, «Añadir a Descargas» desde Hugging Face y borrar en «Mis modelos» reflejado en el Catálogo.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/GlobalModelManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BoxApps.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxHomeScreen.kt`, `analisis/CAMBIOS.md`, `analisis/PLAN_PRUEBAS.md`, `APK/Nexo-arm64-release.apk`. Sin cambios: submódulos, `analisis/PRUEBAS.md`.

### 2026-12-01 — Descargas pasa a catálogo por secciones: nombres limpios, notas, RAM en color y configuración oficial de los LiteRT

- **Qué**:
  - `DownloadLink.kt`: nuevo `LinkCategory` (RECOMMENDED / ASSISTANT / ROLEPLAY / OTHER) serializado en cada enlace, `projectorGroupId` (un fine tune sin proyector propio reutiliza el mmproj F16 de Gemma 4 base), `note` con una frase corta, `runtimeLabel` («LiteRT-LM» / «GGUF») y `DownloadLinkFormat.size()` para tamaños legibles.
  - `DownloadLinkCatalog.kt`: catálogo reescrito con **`VERSION = 3`** y 17 entradas en tres bloques. **Recomendados**: Gemma 4 E4B LiteRT (`litert-community/gemma-4-E4B-it-litert-lm`, 3.659.530.240 B) y Gemma 4 E4B GGUF (Unsloth Q4_K_M + `mmproj-gemma-4-E4B-it-F16.gguf`). **Asistentes**: Gemma 4 E2B LiteRT (2.588.147.712 B) y GGUF (con su proyector F16), Qwen3 VL 4B (con proyector F16), Gemma 3 1B, Qwen2.5 1.5B y DeepSeek R1 1.5B LiteRT, Llama 3.2 3B GGUF. **Roleplay**: Gemma 4 E4B y E2B **abliterados en LiteRT** (`olekk/gemma-4-E4B-it-abliterated-litert-lm` 3.659.530.240 B y `csabag76/gemma-4-E2B-it-abliterated-litert-lm` 2.588.147.712 B, con visión y audio intactos), DarkIdol Gemma 4 E2B y E4B, y Abliterix Gemma 4 E4B (abliteración total, ya no heretic), estos tres en GGUF con visión mediante el proyector F16 original de Gemma 4 base. Se eliminan todas las URLs y nombres de archivo visibles. `DeviceProfile.totalBytes()` suma modelo + proyector y `projectorGroup()` resuelve el grupo del proyector heredado; `warningFor()` pasa a decir «no caben con holgura en … RAM».
  - `ui/common/FitLabel.kt` (nuevo): `fitColor()` y `FitBadge()` compartidos; verde («cabe bien»), ámbar («justo») y rojo («demasiado grande») sobre el chip, no solo en el texto.
  - `DownloadsScreen.kt`: reescrita como lista por secciones («Recomendados», «Asistentes», «Roleplay», «Tus enlaces») con tarjeta única por familia y selector de cuantización, nota de una línea, tamaño, motor y la pastilla de ajuste a la RAM; la cabecera resume dispositivo, RAM y el límite recomendado. «Tus enlaces» va por fecha de alta (lo más reciente arriba) y el catálogo conserva su orden.
  - `HfBrowserScreen.kt`: usa el mismo `FitBadge` para no tener dos escalas de color.
  - `DownloadLinkStore.kt`: al refrescar solo sustituye la lista si cambia `VERSION`, de modo que perder el progreso de una descarga en curso ya no ocurre con cada arranque.
  - `HfApi.kt`: `prettyTitle()`/`titleStem()`/`TITLE_NOISE` convierten «gemma-4-E4B-it-UD-Q4_K_M.gguf» en «Gemma 4 E4B · Q4_K_M» y los proyectores en «Visión (mmproj F16)»; `HfFit.label` usa la cuantización limpia. Se corrige el corte de cuantización que dejaba el separador colgando («…-UD-»).
  - `ModelManagerViewModel.syncDownloadLinks()`: los archivos LiteRT del catálogo que coinciden con `model_allowlist.json` se registran con la configuración oficial (topK 64, topP 0,95, temperatura 1,0, 4000 tokens máximos, visión, audio y «pensamiento»); cualquier `.litertlm` restante (las conversiones abliteradas) usa el ajuste genérico pero con **GPU como acelerador por defecto** igual que los oficiales, mientras que los GGUF importados siguen arrancando en CPU. La lectura del allowlist se cachea por sesión.
- **Por qué**: el usuario pidió que Descargas sea un catálogo limpio de modelos recomendados para roleplay, sin URLs ni nombres de archivo crudos, con las etiquetas de ajuste de RAM coloreadas como en Hugging Face y usando abliterix (abliteración total) y DarkIdol en lugar de heretic. Además los proyectores de visión deben ser siempre F16 (BF16 pesa casi lo mismo y no aporta calidad).
- **Estado**: `compileDebugKotlin` correcto y `testDebugUnitTest` con **357 tests, 0 fallos**, incluidos los de `DownloadLinkTest` (secciones, herencia del proyector, avisos de RAM) y `HfApiTest.prettyTitleHidesFileNames`. APK release arm64 correcto (`:app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a'`), `APK/Nexo-arm64-release.apk` actualizado (532.731.880 B, 13:31). Sin bugs nuevos. Pendiente de comprobar en el Xiaomi 2311DRK48G.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLink.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkCatalog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/FitLabel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/HfBrowserScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/HfApi.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/HfApiTest.kt`, `analisis/CAMBIOS.md`, `APK/Nexo-arm64-release.apk`. Sin cambios: submódulos, `analisis/PRUEBAS.md`.

### 2026-12-01 — Visión: el tope de tokens se añade al prompt del sistema y botón «Copiar» en el resultado

- **Qué**: en `VisionSettings.kt` se añaden `tokenBudgetLine()` y `effectiveSystemPrompt()`: si hay tope de tokens (`maxResponseTokens > 0`) se adjunta al prompt del usuario una línea que le dice al modelo cuántos tokens tiene («Tienes un máximo de N tokens…») y le pide cerrar todas las ideas dentro de ese límite. En `VisionScreen.kt` el `LaunchedEffect` que fija el prompt del sistema ahora usa `settings.effectiveSystemPrompt()` (y depende también de `settings.maxResponseTokens`, así que cambiarlo en caliente reapunta el prompt), se muestra debajo del editor de la sección «03 Plantilla del prompt» la línea exacta que se añade, y el texto de ayuda de «04 Longitud de respuesta» lo explica. Además, la tarjeta de respuesta incluye un botón «Copiar» (icono `Icons.Rounded.ContentCopy`, `LocalClipboardManager`) que copia solo la descripción del modelo —no el error ni los tiempos— y pasa a «Copiado» hasta que llega una respuesta nueva.
- **Por qué**: el usuario pidió que el modelo sepa el presupuesto de tokens para terminar las frases completas en vez de cortarse a media palabra, y un botón para copiar la descripción y pasarla al chat (el modelo de chat actual no acepta imágenes directamente).
- **Estado**: `compileDebugKotlin` y `testDebugUnitTest` correctos (354 tests, 0 fallos), incluidos 3 tests nuevos en `VisionSettingsTest` (el presupuesto menciona el número, se respeta el prompt del usuario y `-1` lo deja intacto). Sin bugs nuevos. Pendiente de comprobar en el Xiaomi 2311DRK48G.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/VisionSettings.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VisionScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/VisionSettingsTest.kt`, `analisis/CAMBIOS.md`. Sin cambios: `VisionSettingsDialog.kt`, submódulos, `analisis/PRUEBAS.md`.

### 2026-11-30 — «Predeterminada» ya no se parte en dos líneas en la biblioteca de Voice Studio

- **Qué**: en `VoiceStudioScreen.kt`, la fila de botones de cada voz de la biblioteca usaba dos `weight(1f)` con relleno ancho por defecto; en pantallas estrechas «Predeterminada» se cortaba a mitad de palabra («predeterminad / a»). Esa fila ahora usa `contentPadding` horizontal de 8 dp, tipografía `labelMedium` y `maxLines = 1` con `softWrap = false` (y `ellipsis` como último recurso) tanto en el botón de estado como en «Predeterminar» y «Probar voz»; el icono de check se quitó del estado y el de reproducir se reduce a 18 dp. Se añaden los imports `PaddingValues` y `size`.
- **Por qué**: el usuario reportó el defecto visual en la biblioteca de Voice Studio al marcar una voz como predeterminada.
- **Estado**: `compileDebugKotlin` y `testDebugUnitTest` correctos (351 tests, 0 fallos, 0 errores). APK release arm64 regenerado y subido a GoFile. Sin bugs nuevos. Pendiente de comprobar en el Xiaomi 2311DRK48G.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `analisis/CAMBIOS.md`, `APK/Nexo-arm64-release.apk`. Sin cambios: submódulos, `analisis/PRUEBAS.md`.

### 2026-11-30 — El chip de voz de Lectura muestra el nombre de Kokoro/Supertonic en vez del número

- **Qué**: en `TtsAppScreen.kt`, el chip rápido «Voz: …» de la pestaña Lectura ya no muestra solo «Voz 45» para Kokoro ni «Voz 0 · es» para Supertonic: para Kokoro busca el sid seleccionado en `KokoroVoices` y muestra su nombre (por ejemplo «Xiaobei»), y para Supertonic traduce el código de idioma a su nombre (por ejemplo «Español»). PocketTTS seguía mostrando el nombre amigable de la voz guardada.
- **Por qué**: el usuario comprobó en dispositivo que, aunque «Modelos y voces» mostraba los nombres reales (Xiaobei, Xiaoni), el chip de Lectura seguía mostrando números y códigos de idioma.
- **Estado**: `compileDebugKotlin` y `testDebugUnitTest` correctos (351 tests, 0 fallos, 0 errores). APK release arm64 regenerado y subido a GoFile (ver enlace en la respuesta). Sin bugs nuevos. Pendiente de comprobar en el Xiaomi 2311DRK48G.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/TtsAppScreen.kt`, `analisis/CAMBIOS.md`, `APK/Nexo-arm64-release.apk`. Sin cambios: submódulos, `analisis/PRUEBAS.md`.

### 2026-11-30 — Chip de voz muestra el nombre amigable y Supertonic resalta la voz seleccionada

- **Qué**: en `TtsAppScreen.kt`, el chip rápido «Voz: …» de la pestaña Lectura ya no muestra el nombre del archivo/ID de la voz de PocketTTS (`8ca5cdb1-2e1...`); busca la voz guardada correspondiente y muestra su nombre amigable (por ejemplo «Elena»), y si no la encuentra conserva el nombre del archivo. En `TtsSettingsDialog.kt`, `SupertonicVoiceList` ahora aplica el mismo fondo verde claro (`secondaryContainer`) a la fila seleccionada que ya tenían las listas de PocketTTS y Kokoro, manteniendo el radio marcado.
- **Por qué**: las capturas del usuario mostraban dos inconsistencias visuales: el chip de Lectura enseñaba un identificador en vez del nombre de la voz, y en Supertonic la voz seleccionada no tenía el resaltado de fondo que sí tenían PocketTTS y Kokoro.
- **Estado**: `compileDebugKotlin` y `testDebugUnitTest` correctos (351 tests, 0 fallos, 0 errores). `assembleDebug` arm64 correcto usando `.\gradlew.bat :app:assembleDebug '-Pandroid.injected.build.abi=arm64-v8a' --no-daemon`; `APK/Nexo-arm64.apk` actualizado (566.287.668 B, 17:15). Sin bugs nuevos. Pendiente de comprobar en el Xiaomi 2311DRK48G que el chip muestre el nombre de la voz y que la fila seleccionada de Supertonic quede resaltada.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/TtsAppScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `analisis/CAMBIOS.md`, `APK/Nexo-arm64.apk`. Sin cambios: `Android/src/app/libs/sherpa-onnx.aar`, submódulos, `analisis/PRUEBAS.md`.

### 2026-11-30 — Las voces guardadas de PocketTTS se eligen en línea y el botón «Voz» abre «Modelos y voces»

- **Qué**: en `TtsSettingsDialog.kt` desaparece el botón «Biblioteca de voces» y su mini pantalla del bloque Pocket. En su lugar se añade `PocketVoiceList`: buscador por nombre/etiqueta, fila con radio, nombre, duración y etiquetas, resaltado y etiqueta «En uso» para la voz activa, botón ▶/■ para escuchar la muestra y botón de borrar con `AlertDialog` de confirmación. Si no hay voces se muestra «No hay voces guardadas. Créalas en Voice Studio», sin controles para subir ni grabar; esas acciones siguen en Voice Studio. `PreviewPlayer` pasa a `internal` para reutilizar el reproductor sin duplicarlo, y «Probar voz» se habilita cuando existen voces guardadas. En `TtsAppScreen.kt` el botón rápido «Voz: …» ya no abre `VoiceLibraryDialog` para Pocket: siempre cambia a la pestaña «Modelos y voces», igual que ya ocurría con Kokoro y Supertonic. El diálogo de biblioteca sigue disponible para la voz de personajes.
- **Por qué**: el usuario pidió que, al seleccionar PocketTTS, sus voces guardadas aparezcan directamente como con Kokoro/Supertonic, sin la mini pantalla de «Subir .wav / Grabar»; confirmó que la creación queda solo en Voice Studio, que el borrado se permite con confirmación y que el botón de voz de «Lectura» debe mandar a «Modelos y voces».
- **Estado**: `compileDebugKotlin` y `testDebugUnitTest` correctos (351 tests, 0 fallos, 0 errores). `assembleDebug` arm64 correcto usando `.\gradlew.bat :app:assembleDebug '-Pandroid.injected.build.abi=arm64-v8a' --no-daemon`; `APK/Nexo-arm64.apk` actualizado (566.287.668 B, 08:12). El `assembleDebug` sin filtro de ABI vuelve a fallar en `:smollm:buildCMakeRelease[armeabi-v7a]` por la redefinición preexistente de `vcvtnq_s32_f32` en `Android/src/llama.cpp/ggml/src/ggml-cpu/ggml-cpu-impl.h` con NDK 27.2.12479018; ya estaba documentado y no se tocó el submódulo. Sin bugs nuevos. Pendiente de comprobar en el Xiaomi 2311DRK48G: lista en línea, selección resaltada, vista previa, confirmación de borrado y salto desde «Lectura».
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/VoiceLibraryDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/TtsAppScreen.kt`, `analisis/CAMBIOS.md`, `APK/Nexo-arm64.apk`. Sin cambios: `Android/src/app/libs/sherpa-onnx.aar`, `Android/src/llama.cpp`, `Android/src/stable-diffusion.cpp`, `Android/src/whisper.cpp`, `analisis/PRUEBAS.md`.

### 2026-11-30 — Texto a voz separado en dos pestañas, hilos vuelven a 0=auto y descarga distingue la variante instalada

- **Qué**: `TtsAppScreen.kt` pasa a dos pestañas con `PrimaryTabRow`. «Lectura» solo tiene los selectores rápidos (desplegable de modelos completos y botón de voz: biblioteca para Pocket, acceso a la otra pestaña para Kokoro/Supertonic), la caja de texto y Leer/Parar/Exportar con su estado. «Modelos y voces» aloja el panel completo: lista de modelos, descarga/importación, biblioteca de voces, selector de voces Kokoro/Supertonic, ámbito de lectura, velocidad, pasos, hilos y automatizaciones, de modo que la pantalla de lectura queda limpia sin perder ninguna función. En `TtsSettingsStore.kt` `ttsThreads()` vuelve a devolver **0 por defecto** (automático) como pidió el usuario; los valores guardados a mano se conservan. Se confirmó que los pasos siguen en **10**: 8 pasos se midió que solo ahorraba un 2 % de tiempo, empataba en timbre y empeoraba el suelo, así que no hay punto medio que compense; el rótulo ahora lo dice explícitamente. En `TtsModelDownloadDialog.kt` el campo de repositorio usa una etiqueta corta («Repositorio o enlace») y el texto largo pasa a `placeholder`, para que no tape media letra; el preset «Pocket 24l» se llama ahora **PocketTTS** (sigue bajando el español de 24 capas con BOS insertado); y el aviso «Ya tienes … instalado» se calcula comparando la etiqueta de la variante con los modelos instalados, en vez de mirar solo el tipo, de modo que con solo 24l descargado no aparece en todos los idiomas ni en Kokoro/Supertonic.
- **Por qué**: el usuario pidió continuar la separación de navegación, dejar los hilos en automático, aclarar el valor de pasos, corregir la etiqueta solapada, renombrar el preset a PocketTTS y evitar los avisos falsos de modelos descargados.
- **Estado**: `compileDebugKotlin` y `testDebugUnitTest` correctos (351 tests, 0 fallos, 0 errores) y `assembleDebug` arm64 correcto; `APK/Nexo-arm64.apk` actualizado (566.287.668 B, 00:10). Sin bugs nuevos. Pendiente de comprobar en el Xiaomi 2311DRK48G: las dos pestañas, el desplegable de modelo, que los hilos arrancan en 0, que el campo de repositorio ya no solapa y que el aviso de instalado solo sale en Español (24l).
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/TtsAppScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsModelDownloadDialog.kt`, `analisis/CAMBIOS.md`, `APK/Nexo-arm64.apk`. Sin cambios: `Android/src/app/libs/sherpa-onnx.aar`, submódulos.

### 2026-11-29 — Pulido visual del TTS: entrada única de Hugging Face, presets sin recortes, voces legibles y estado de exportación; Zonos evaluado y no añadido

- **Qué**: arreglé los cinco errores visuales marcados en los vídeos 432083/432085/432086. En la pantalla de lectura se eliminó el botón duplicado «Buscar modelos / pegar enlace de Hugging Face» (queda uno solo dentro del panel de ajustes) y el texto técnico largo de formatos pasó a un diálogo «Ver formato requerido». El aviso de «Exportar audio» ya no usa comillas literales: muestra el estado real (generando, audio listo, exportado) y se reinicia al volver a leer. En el panel de ajustes se añadió una línea de capacidades según el modelo activo (Pocket = clonación + pasos; Kokoro/Supertonic = voces incluidas, sin clonación) para que no aparezcan controles genéricos confusos. En la lista de Kokoro se añadió buscador por nombre, orden por idioma y sid (así `em_santa` queda junto a las españolas en vez de al final, al lado de `zm_yunyang`), fila seleccionada resaltada y nombres con `ellipsis`. En el diálogo de descarga los presets Pocket 24l / Kokoro / Supertonic van en una fila con scroll horizontal y `maxLines = 1, softWrap = false`, y cada modelo ya indica «Ya tienes … instalado». En el modal «Voces» los botones «Subir .wav» y «Grabar» tienen altura mínima de 48 dp y separador, el nombre usa una sola línea con `ellipsis` y el estado «En uso» va en su propia etiqueta, de modo que no queda el `0.03` suelto bajo el nombre.
- **Por qué**: el usuario pidió corregir los recortes, solapamientos, duplicados y etiquetas dudosas vistos en los vídeos, y preguntó si merecía la pena añadir Zonos.
- **Estado**: `compileDebugKotlin` y `testDebugUnitTest` correctos (351 tests, 0 fallos, 0 errores) y `assembleDebug` arm64 correcto; `APK/Nexo-arm64.apk` actualizado (566.287.668 B, 23:29). Sin bugs nuevos. Queda pendiente la comprobación visual en el Xiaomi 2311DRK48G (abrir el modal de voces, el de descarga y la lista de Kokoro). No se hizo la separación navegacional completa en una pestaña «Modelos»: esta tanda se limitó a los cinco defectos concretos. **Zonos no se añadió**: ZONOS3-Mini (Zyphra, 9/11/2026) es muy fuerte en los benchmarks de su autor (43 idiomas, clonación zero-shot, pesos Apache 2.0, índice ZTTS2 66,2 con embedding), pero sherpa-onnx 2.0.3 no incluye esa familia y el AAR `Android/src/app/libs/sherpa-onnx.aar` no trae clases ni símbolos `zonos`; su runtime es ggml/WebGPU propio con codec ZAC-1 a 44,1 kHz, así que integrarlo exige una biblioteca nativa nueva y otro frontend, fuera de las restricciones del proyecto. Además en modo clip de referencia —que es lo que usa Nexo— cae a 44,7 en ese índice, frente a 66,2 con embedding de altavoz. El mapeo de voces de Kokoro no se tocó: `em_santa` ya era Español · hombre y sid 53 según la lista oficial; el fallo era solo el orden de la vista.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/TtsAppScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsModelDownloadDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/VoiceLibraryDialog.kt`, `analisis/CAMBIOS.md`, `APK/Nexo-arm64.apk`. Sin cambios: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/KokoroModelFiles.kt`, `Android/src/app/libs/sherpa-onnx.aar`, submódulos.

### 2026-11-29 — Prueba de 8 pasos: no ahorra tiempo frente a 10 y el defecto sube a 10

- **Qué**: analicé el log y el WAV que envió el usuario con **8 pasos y 2 hilos** (`box-log-20261129-220625.txt`, `tts8 pasos_1796008072740.wav`). Tiempos: frase de 175 car → 21.544 ms totales, 7.523 de escritura, **14.021 ms de cómputo** para 10,16 s de audio (RTF 1,38); frase de 127 car → 14.621 totales, 5.181 de escritura, **9.440 ms de cómputo** para 7,28 s (RTF 1,30). Media de cómputo **11,73 s**, frente a **12,00 s** con 10 pasos en la misma tanda: solo un 2 % más rápido, dentro del ruido. El WAV de 8 pasos dura 20,16 s, pico −9,97 dBFS, RMS −21,92 dBFS, suelo p10 −66,48 dB, rolloff 750 Hz y bandas 4,8–7,5 / 7,5–12 kHz a −33,7 / −46,3 dB (demo: 20,68 s, −78,75 dB de suelo, −27,7 / −41,1 dB; 10 pasos: −82,42 dB y −34,6 / −51,2 dB). Al recalibrar la métrica de timbre hasta reproducir los valores ya medidos (RMS de 12 coeficientes MFCC sobre 20 bandas mel, FFT 1024, salto 512, tramas > −40 dB, ×100: 5 pasos = 230,6 frente a 231 medidos antes y 10 pasos = 160,5 frente a 160,2), 8 pasos queda en **163,6**: prácticamente empatado con 10 y muy por delante de 5. La correlación de envolvente suavizada a 500 ms sí favorece a 10, y 10 también iguala mejor el suelo del demo (−82,4 dB frente a −66,5 dB de 8; demo −78,75 dB), mientras 8 queda algo más brillante en 7,5–12 kHz (−46,3 frente a −51,2 dB; demo −41,1 dB). Como la velocidad no distingue a 8 de 10, se mantiene la elección que ya estaba validada como mejor global: `TtsSettingsStore.numSteps()` pasa a devolver **10** por defecto (quien guardó un valor a mano conserva su elección) y el rótulo del ajuste pasa a «10 máxima calidad, 5 más rápido».
- **Por qué**: el usuario pidió comparar 8 pasos antes de fijar el defecto. La medición muestra que bajar de 10 a 8 no reduce el coste real del motor de forma apreciable (las iteraciones no dominan el tiempo; manda el resto del grafo) y que el timbre queda empatado, así que no hay motivo para ceder suelo de ruido y ajuste de envolvente. Con 2 hilos el coste de 10 pasos es ~1,3× el audio generado y es la mejor calidad validada frente al demo.
- **Estado**: sin bugs nuevos; el log no muestra crashes ni excepciones en la tanda de 8 pasos. `compileDebugKotlin` y `testDebugUnitTest` correctos (351 tests, 0 fallos, 0 errores); `assembleDebug` arm64 correcto y `APK/Nexo-arm64.apk` actualizado. La instalación actual del usuario sigue con 8 pasos guardados a mano; para probar el nuevo defecto hay que reinstalar o poner 10 en el ajuste.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `analisis/CAMBIOS.md`, `APK/Nexo-arm64.apk`. Datos analizados: `C:\\Users\\tempo\\AppData\\Local\\Temp\\opencode\\uploads\\2b3b1a99-8e36-4c3a-8fa2-b261ea66b29f\\box-log-20261129-220625.txt` y `C:\\Users\\tempo\\AppData\\Local\\Temp\\opencode\\uploads\\31ebfaec-f470-4abf-b5a3-703764e5bcc3\\tts8 pasos_1796008072740.wav`.

### 2026-11-29 — Benchmark en dispositivo: 2 hilos es el valor más rápido y pasa a ser el defecto

- **Qué**: analicé el log exportado por el usuario (`box-log-20261129-211030.txt`, Xiaomi 2311DRK48G) con dos textos (175 y 127 caracteres), 10 pasos y hilos 2/4/6/8. Restando las escrituras bloqueantes de `AudioTrack` del tiempo total de `generate()`, el coste medio del motor fue: **2 hilos 12,0 s** (RTF de cómputo 1,3×), 4 hilos 14,7 s (1,6×), 6 hilos 22,3 s (2,4×) y 8 hilos 28,1 s (2,7×). El tiempo total incluyendo reproducción sigue el mismo orden: 18,6 / 21,7 / 29,2 / 35,4 s de media. Es el mismo patrón que GGUF: más hilos para un modelo pequeño meten núcleos pequeños y empeoran el resultado; 8 hilos además tardó 133 s en abortar una generación que el usuario paró a mano (`AudioTrack` en `STATE_FLUSHED`), muestra que se descarta de la media. La caché de embeddings de voz está activa (50) en todas las cargas. En consecuencia `TtsSettingsStore.ttsThreads()` pasa de 0 (automático) a **2** por defecto y el rótulo del ajuste indica «2 recomendado, 0=auto».
- **Por qué**: el usuario pidió exprimir el motor de voz como se hizo con GGUF; los datos reales confirman que el valor automático (6–8 núcleos) no era óptimo para Pocket 24l. Cambiar solo el número de hilos no altera la calidad del WAV, así que es una mejora de velocidad sin coste de timbre.
- **Estado**: sin bugs nuevos. 10 pasos sigue siendo la mejor calidad medida (distancia 160 al demo), pero su coste con 2 hilos es de ~1,3× el audio generado; 5 pasos sigue siendo el defecto por equilibrio. Queda pendiente decidir si se sube el defecto a 10 o se prueba 6/8 pasos como término medio. `compileDebugKotlin` y `testDebugUnitTest` correctos (351 tests, 0 fallos, 0 errores); `assembleDebug` arm64 correcto y `APK/Nexo-arm64.apk` actualizado (566.287.668 B, 21:16). El ajuste manual a 2 ya daba el mismo resultado; ahora 2 es también el valor que arranca por defecto en una instalación nueva.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `analisis/CAMBIOS.md`. Log analizado: `C:\\Users\\tempo\\AppData\\Local\\Temp\\opencode\\uploads\\12eaef21-4a2a-4085-8f78-491efa61850b\\box-log-20261129-211030.txt`.

### 2026-11-29 — 10 pasos mejora el timbre; motor TTS preparado para ajustar hilos y medir velocidad real

- **Qué**: analicé `tts10 paoss_1796001041663.wav` (10 pasos) contra la generación de 5 pasos, la de 3 y `pocket-tts-web.wav`. A 10 pasos la salida queda a 19,92 s, pico −9,80 dBFS, RMS −21,79 dBFS, suelo p10 −82,42 dB (demo: −78,75 dB), rolloff 773 Hz y distancia cepstral al demo de **160**, frente a 231 con 5 pasos y 533 con 3; la correlación de envolvente a 0,5 s sube de 0,29 a 0,39. Confirma que más pasos acercan el timbre al demo, a costa de más tiempo de cómputo. Para optimizar ese tiempo se añadió un ajuste «Hilos TTS (0=auto, probar 2/4/6/8)» que sustituye al valor fijo derivado de `SmolLM.performanceCoreCount()` en los tres motores; el cambio de hilos entra en la clave de caché del motor para forzar su recarga. Se instrumentó `TtsManager` para registrar por frase los milisegundos de `generate()` y cuántos corresponden a escrituras bloqueantes en `AudioTrack`, de modo que se pueda comparar el coste real del motor sin confundirlo con el ritmo de reproducción; `SherpaPocketEngine` registra al cargar los hilos y la capacidad de la caché de embeddings de voz (50 en el AAR, ya activa). Los ejemplos de sherpa-onnx usan 2 hilos, así que 2/4/6/8 son los valores a medir. El AAR es precompilado y su `libonnxruntime.so` ya trae kernels `neon_dotprod`/`neon_i8mm`, por lo que no aplica el parche de banderas GGUF (`GGML_CPU_ARM_ARCH`): aquí la palanca equivalente es `numThreads`, no recompilar.
- **Por qué**: el usuario quiere exprimir el motor de voz como se hizo con GGUF, que pasó de lento a casi igual que LiteRTLM. Antes de fijar un valor por defecto hay que medir en el Xiaomi 2311DRK48G con el mismo texto; ahora la app puede hacerlo y el suelo ya no depende de la referencia.
- **Estado**: `compileDebugKotlin` y `testDebugUnitTest` correctos (351 tests, 0 fallos, 0 errores); `assembleDebug` arm64 correcto y `APK/Nexo-arm64.apk` actualizado (566.287.668 B, 20:19). Sin bugs nuevos. Falta la medición en dispositivo para decidir el valor de hilos por defecto y, si 10 pasos resulta demasiado lento, valorar 6 u 8 como punto intermedio.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaPocketEngine.kt`, `analisis/CAMBIOS.md`, `APK/Nexo-arm64.apk`. WAV analizado: `C:\\Users\\tempo\\AppData\\Local\\Temp\\opencode\\uploads\\9f34c617-9c44-4fd1-a294-cba7d5d427bb\\tts10 paoss_1796001041663.wav`.

### 2026-11-29 — Verificación final: cerrados BUG-047 y BUG-048 con la quinta tanda de WAV

- **Qué**: analicé `tts_1795999434341.wav` (generado tras reinstalar el APK, volver a guardar la voz y dejar que la lectura parara sola con 5 pasos) frente a `pocket-tts-web.wav` y a la generación anterior. La referencia guardada `reference.wav` cambió de SHA (`f48117bd…` → `2501b537…`), confirmando que `restoreHighs()` se aplicó: 4800–7500 Hz a −31,9 dB y suelo en silencio digital, sin devolver el ruido de los silencios. La salida final quedó a pico −8,69 dBFS, RMS −21,08 dBFS, rolloff 727 Hz y distancia cepstral al demo de 231, frente a 533 de la generación anterior y 403 de la original; no hay muestras recortadas. El usuario confirmó que los pasos arrancan en 5 y que «Parar» ya se apaga sin intervención. Queda una brecha residual de brillo (4800–7500 Hz a −36,7 dB frente a −27,8 dB del demo) y de suelo (−48 dB frente a −79 dB) que ya no depende de la referencia, sino del muestreador del motor 24l; se documenta como techo del modelo local, no como bug abierto.
- **Por qué**: cerrar los dos bugs pendientes con evidencia real del dispositivo y dejar constancia de lo que sí se pudo y lo que no corregir desde Voice Studio.
- **Estado**: BUG-047 y BUG-048 movidos a `analisis/BUGS_CERRADOS.md` con su texto íntegro; `analisis/BUGS.md` queda con 45 cerrados y solo BUG-046 abierto. Sin cambios de código ni de APK en esta entrada.
- **Archivos exactos**: `analisis/BUGS.md`, `analisis/BUGS_CERRADOS.md`, `analisis/CAMBIOS.md`. WAV analizados: `C:\\Users\\tempo\\AppData\\Local\\Temp\\opencode\\uploads\\a3f7090b-565e-418f-aed6-be16eb2146cb\\tts_1795999434341.wav`, `C:\\Users\\tempo\\AppData\\Local\\Temp\\opencode\\uploads\\d086bd5c-f606-4801-920d-e7666059749e\\reference.wav`, `C:\\Users\\tempo\\AppData\\Local\\Temp\\opencode\\uploads\\fe7880dd-4d3b-4b04-9790-9754a87660ba\\rnnoise.wav`, `C:\\Users\\tempo\\AppData\\Local\\Temp\\opencode\\uploads\\ad48935b-8f8c-4589-b01a-441bd1330959\\basic.wav`, `C:\\Users\\tempo\\AppData\\Local\\Temp\\opencode\\uploads\\61299f44-66ed-417d-bf61-de7cd68ec81e\\pocket-tts-web.wav`.

### 2026-11-29 — Segundo parche de calidad: altas en la referencia, 5 pasos por defecto y parada automática (BUG-048)

- **Qué**: el usuario confirmó que usó el mismo texto, velocidad y 3 pasos en la generación comparada, y relató que tenía que pulsar «Parar» a mano porque la lectura no se detenía sola. Se añadió `VoiceCleaner.restoreHighs()`, que toma el tramo de 3,5–7,5 kHz de la toma sin RNNoise y lo mezcla en la referencia limpia solo en los frames con voz (puerta suavizada, sin levantar el ruido de los silencios); `buildAnalysis()` lo aplica antes de `VoiceCleaner.clean()`. `TtsSettingsStore.numSteps()` pasa de 3 a 5 con migración única (`steps_fix_v1`) porque 5 es el valor por defecto de `GenerationConfig` en sherpa-onnx, y el rótulo del ajuste ahora indica «5 recomendado, 10 máxima calidad». En `TtsManager.launchJob()` se eliminó el `AudioTrack.stop()` previo a la espera: antes congelaba `playbackHeadPosition`, el bucle agotaba el plazo de duración + 3 s y `_speaking` seguía en true; ahora se espera a que se consuman todas las muestras y la liberación en `finally` detiene la pista.
- **Por qué**: la comparación con el demo web mostró que el nivel ya estaba corregido pero RNNoise dejaba la salida 9 dB más oscura en 4800–7500 Hz; el propio usuario señaló los 3 pasos y el problema de la parada manual. Estos tres cambios atacan el brillo, los pasos y la duración aparente sin tocar el motor ni los modelos.
- **Estado**: `compileDebugKotlin` y `testDebugUnitTest` correctos (351 tests, 0 fallos, 0 errores; nuevo test `recuperaLasAltasSinLevantarElRuidoDelSilencio`); `assembleDebug` arm64 correcto y `APK/Nexo-arm64.apk` actualizado (566.287.668 B). BUG-047 y BUG-048 siguen abiertos hasta la re-prueba en el Xiaomi 2311DRK48G: hay que volver a guardar la voz (el WAV ya guardado no se regenera solo), generar con 5 pasos y comprobar que «Parar» se apaga sin intervención.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceCleaner.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/test/java/com/google/ai/edge/gallery/tts/VoiceCleanerTest.kt`, `analisis/BUGS.md`, `analisis/CAMBIOS.md`, `APK/Nexo-arm64.apk`.

### 2026-11-29 — Comparación de la voz generada tras el fix: nivel corregido, falta brillo en 4–8 kHz

- **Qué**: comparé `tts_1795994030473.wav` (generado con la referencia limpia) contra `pocket-tts-web.wav` y contra la generación anterior `tts_1795990899175.wav`. El pico pasó de −0,04 dBFS a −9,29 dBFS (demo: −7,11 dBFS) y el RMS de −11,90 dBFS a −21,53 dBFS (demo: −24,25 dBFS), sin muestras recortadas: la saturación quedó resuelta. El suelo p10 solo mejora de −60,25 dB a −63,95 dB (demo: −78,75 dB) aunque la referencia pasó de −41,8 dB a silencio digital, por lo que ese piso lo produce el motor, no la muestra. RNNoise deja la salida más oscura: banda 4800–7500 Hz a −37,2 dB frente a −27,8 dB del demo, y 7500–12000 Hz a −57,9 dB frente a −41,1 dB; el rolloff cae a 738 Hz frente a 1043 Hz y la distancia cepstral al demo pasa de 403 a 533. La duración también cambió (17,76 s frente a 20,68 s) y la correlación de envolvente a 0,5 s bajó de 0,53 a 0,31, así que queda por confirmar que el texto y la velocidad fueron los mismos.
- **Por qué**: el usuario envió ambas generaciones para validar el fix antes de cerrar BUG-047. Conviene dejar claro que el nivel ya no es un problema y que el siguiente techo de calidad está en el brillo que RNNoise elimina, no en la saturación ni en el ruido de la referencia.
- **Estado**: actualización de **BUG-047** en `analisis/BUGS.md`; sin cambios de código ni de APK. Propuesta pendiente: realce suave de 4–8 kHz en la referencia limpia (mezclando ese tramo de la variante plana solo en frames con voz) y comprobar `numSteps`/velocidad frente al demo.
- **Archivos exactos**: `analisis/BUGS.md`, `analisis/CAMBIOS.md`. WAV analizados: `C:\Users\tempo\AppData\Local\Temp\opencode\uploads\d7045bf9-5aa4-4d2a-82e5-06a65ed38e90\tts_1795994030473.wav`, `C:\Users\tempo\AppData\Local\Temp\opencode\uploads\61299f44-66ed-417d-bf61-de7cd68ec81e\pocket-tts-web.wav`, `C:\Users\tempo\AppData\Local\Temp\opencode\uploads\ebca701f-15f6-46ca-aa26-7f536ae2d4e4\tts_1795990899175.wav`.

### 2026-11-29 — Verificación intermedia del fix: la «Referencia» exportada ya sale limpia y con margen de pico

- **Qué**: analicé los seis WAV exportados por el usuario tras instalar el parche (`Lola_basic.wav`, `Lola_basicfx.wav`, `Lola_referencefx.wav`, `Lola_reference.wav`, `Lola_rnnoise.wav`, `Lola_rnnoisefx.wav`). `Lola_reference.wav` y `Lola_rnnoise.wav` tienen pico −9,98 dBFS, RMS −21,6 dBFS, suelo en silencio digital y el mismo perfil espectral de RNNoise que `old_rn`: la referencia que guarda `saveVoice()` ya pasa por RNNoise y ya no va casi a 0 dBFS. `Lola_basic.wav` queda a pico −9,70 dBFS y suelo −50,8 dB (sin la doble normalización, pero sin RNNoise). Los tres `...fx.wav` comparten SHA-256 `22275710…` con el FX crudo anterior, así que no son variantes limpias y no deben usarse para clonar.
- **Por qué**: el usuario preguntó con cuál de las seis variantes debe guardar/procesar en «Texto a voz» y enviar el resultado. La respuesta es «Referencia» (`Lola_reference.wav`), que es exactamente lo que «Guardar en biblioteca» almacena; el FX no debe entrar en la referencia.
- **Estado**: actualización de **BUG-047** en `analisis/BUGS.md`; sin cambios de código. Sigue pendiente la generación con esa voz y el envío del WAV resultante para confirmar el pico/suelo final frente al demo web.
- **Archivos exactos**: `analisis/BUGS.md`, `analisis/CAMBIOS.md`. WAV analizados: `C:\Users\tempo\AppData\Local\Temp\opencode\uploads\fa246016-ccb6-44d5-bdac-ddc40d4aa64d\Lola_basic.wav`, `...\58da6995-e5e4-406e-b31c-129d93a008bc\Lola_basicfx.wav`, `...\99f3e61c-eab4-4a5f-bcd8-998a990eeda8\Lola_referencefx.wav`, `...\bf9e439c-d309-4a58-94c2-6840f79e2f72\Lola_reference.wav`, `...\3d9cffb7-0394-424a-8820-817dadd90576\Lola_rnnoise.wav`, `...\74a685ea-c0ee-44d6-ac81-268f8dad8bc9\Lola_rnnoisefx.wav`.

### 2026-11-29 — Fix de BUG-047: la referencia guardada usa RNNoise y deja de normalizarse dos veces

- **Qué**: `buildAnalysis()` aplica RNNoise antes de construir la variante «Referencia» (manteniendo el modo NATURAL para conservar el ritmo hablado), y la variante «Con RNNoise» reutiliza ese mismo resultado en modo COMPACT para la comparación A/B. `saveVoice()` sigue guardando siempre `result.reference.wav`, pero ahora esa muestra llega al motor con el suelo de ruido limpio. El refuerzo `VoiceLab.normalizePeak` queda desactivado por defecto porque `VoiceCleaner.normalize()` ya ajusta la voz a ~−20 dBFS RMS; `targetPeak` baja de 0,92 a 0,55 y el rango del slider queda en 0,3–0,8. Se añade una migración única (`level_fix_v2`) para que los teléfonos que ya tenían guardado `normalize=true` y `targetPeak=0,92` no sigan clonando una voz casi saturada. Textos de la interfaz actualizados para explicar qué se guarda y cuándo conviene el refuerzo opcional.
- **Por qué**: el usuario pidió aplicar el fix tras confirmar con tres WAV sin FX que el suelo alto venía del limpiador más la doble normalización, no de la cadena de efectos. Pocket TTS clona nivel y suelo de ruido de la referencia, así que corregir la muestra es la forma directa de acercarse al demo web sin cambiar el motor, el BOS ni el repositorio de modelos.
- **Estado**: `compileDebugKotlin` y `testDebugUnitTest` correctos (350 tests, 0 fallos, 0 errores; se añadieron 2 tests de regresión de nivel); `assembleDebug` arm64 correcto y `APK/Nexo-arm64.apk` actualizado (566.287.668 B). BUG-047 sigue abierto hasta la re-prueba en el Xiaomi 2311DRK48G: hay que grabar una toma, guardar la voz, generar el mismo texto y comparar el WAV exportado con `pocket-tts-web.wav`.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLabSettings.kt`, `Android/src/test/java/com/google/ai/edge/gallery/tts/VoiceCleanerTest.kt`, `Android/src/test/java/com/google/ai/edge/gallery/tts/VoiceLabTest.kt`, `analisis/BUGS.md`, `analisis/CAMBIOS.md`, `APK/Nexo-arm64.apk`.

### 2026-11-29 — Segunda tanda sin FX: confirma que el ruido viene del limpiador/normalización, no de la cadena de efectos

- **Qué**: comparé por SHA-256 los tres WAV nuevos (`reference.wav`, `basic.wav`, `rnnoise.wav`, exportados con FX desactivado) contra la primera tanda. `reference.wav` y `basic.wav` son byte-idénticos al `lola_spanish_f_kyutai_24k.wav` anterior (`0466e19c…`); `rnnoise.wav` es byte-idéntico al `lola_spanish_f_kyutai_24k_rnnoise.wav` anterior (`fee3d874…`). El `..._fx.wav` anterior sí era distinto (`22275710…`), pero no es la referencia que se guarda. Las métricas se mantienen: variante plana con suelo −41,8 dBFS y pico −0,72, variante RNNoise con suelo −78,3 dBFS y pico −0,72; «Referencia» y «Limpia» salen exactamente iguales porque el tramo elegido no contenía pausas largas que separaran NATURAL de COMPACT.
- **Por qué**: el usuario envió los tres casos «sin FX ninguna» para descartar la cadena de efectos. Queda descartada: el suelo alto nace en `VoiceCleaner.denoise()` más la doble normalización (`VoiceCleaner.normalize` + `VoiceLab.normalizePeak`), no en el preset de FX. Si se modifica la cadena hay que pulsar «Aplicar cadena y analizar» para recalcular, porque cambiar los controles no reanaliza por sí solo.
- **Estado**: actualización de **BUG-047** en `analisis/BUGS.md`; sin cambios de código ni de APK. Sigue pendiente la decisión de guardar la variante RNNoise como referencia y bajar `targetPeak`.
- **Archivos exactos**: `analisis/BUGS.md`, `analisis/CAMBIOS.md`. WAV nuevos: `C:\Users\tempo\AppData\Local\Temp\opencode\uploads\fc60e360-8e13-428d-a510-8d58d5661195\reference.wav`, `C:\Users\tempo\AppData\Local\Temp\opencode\uploads\468c2dbb-4ec4-4f88-bac7-5516750fd0d5\basic.wav`, `C:\Users\tempo\AppData\Local\Temp\opencode\uploads\54aef236-5cf3-4bdc-86e5-0de1ca6999b9\rnnoise.wav`. Puntos de entrada del posible arreglo: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLabSettings.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLab.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceCleaner.kt`.

### 2026-11-29 — Diagnóstico con WAV reales: el motor 24l funciona; la limitación está en la referencia guardada por Voice Studio (BUG-047)

- **Qué**: analicé los seis WAV enviados y el log `box-log-20261129-172300.txt`. El motor cargó el bundle 24l (`espa_ol_24l_pocket_tts_onnx`, 3523 ms, 1435 MB nativos) y entregó 491.520 muestras a 24 kHz sin errores; la envolvente del WAV exportado y la del demo web se correlaciona 0,53 con ventanas de 0,5 s y desplazamiento 0, así que el texto y el ritmo son correctos. La diferencia de calidad viene de la referencia: la variante «Referencia» que guarda `saveVoice()` (`lola_spanish_f_kyutai_24k.wav`) tiene suelo de ruido −41,8 dBFS y pico −0,72 dBFS; la variante RNNoise (`lola_spanish_f_kyutai_24k_rnnoise.wav`) tiene suelo −78,3 dBFS. El WAV exportado por la app (`tts_1795990899175.wav`) hereda el suelo alto (−60,25 dBFS) y el pico casi a 0 dBFS (−0,04), frente al demo web (`pocket-tts-web.wav`, −78,75 dBFS y −7,11 dBFS). El análisis cepstral sitúa el timbre de la app cerca de la referencia plana (289) y el del demo web cerca de la referencia RNNoise (198). También hay dos `AudioTrack` underruns en el log, pero afectan solo a la escucha en vivo, no al WAV exportado.
- **Por qué**: el usuario preguntó si la falta de calidad venía de Voice Studio o del motor de TTS y envió las muestras para comparar. Conviene dejar claro que `akrv`/KevinAHM y el parche BOS no son el problema: Pocket TTS clona fielmente el nivel, el suelo de ruido y el color de la muestra que se le da, y hoy se le da la variante sin RNNoise con doble normalización (`VoiceCleaner.normalize` a −20 dBFS RMS + `VoiceLab.normalizePeak` a pico 0,92).
- **Estado**: diagnóstico y apertura de **BUG-047** en `analisis/BUGS.md`; sin cambios de código ni de APK. Propuesta pendiente de aprobación: guardar la variante RNNoise como referencia (o interruptor), bajar `targetPeak` a ~0,55 y evitar la doble normalización.
- **Archivos exactos**: `analisis/BUGS.md`, `analisis/CAMBIOS.md`. WAV analizados: `C:\Users\tempo\AppData\Local\Temp\opencode\uploads\4e61451b-8cfd-4b43-bce5-7cae88770117\lola_spanish_f_kyutai_24k(original).wav`, `...\f7d86073-42f0-43a1-b87a-bb358dc4c722\lola_spanish_f_kyutai_24k.wav`, `...\5e37688a-949d-41ba-b65c-9dbe7644951d\lola_spanish_f_kyutai_24k_fx.wav`, `...\def8f586-0df3-4d8f-b5f5-2c3d988f05e7\lola_spanish_f_kyutai_24k_rnnoise.wav`, `...\a11f17b4-a061-4c61-be70-c40207f54617\pocket-tts-web.wav`, `...\ebca701f-15f6-46ca-aa26-7f536ae2d4e4\tts_1795990899175.wav`; log: `...\b882b736-d879-4bc9-88a9-4ec8797400a9\box-log-20261129-172300.txt`. Puntos de entrada si se aplica el arreglo: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLabSettings.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLab.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceCleaner.kt`.

### 2026-11-29 — Volver a KevinAHM como repo por defecto y aclarar los formatos de Pocket TTS

- **Qué**: `DEFAULT_REPO` vuelve a ser `KevinAHM/pocket-tts-onnx` (manteniendo `onnx/spanish_24l`). Como los int8 son byte-idénticos a los de `akrv`, la app descarga lo mismo; la ventaja es usar el repo original, que además conserva los fp32 y `voices.bin` para futuras comparaciones. Se añade un test con el árbol real de `spanish_24l` que comprueba que se eligen solo los cinco int8 + `tokenizer.model` + `bos_before_voice.npy` (375.023.851 B) y ninguno de los fp32 de 1,2 GB.
- **Por qué**: el usuario preguntó por la proliferación de formatos (GGUF de `Esoteric-Nonsense`/`cstr`, LiteRT de `mlboydaisuke`/`litert-community`) y propuso volver a KevinAHM. Esos formatos son conversiones del mismo checkpoint de Kyutai para otros motores: GGUF va para llama.cpp/candle/CrispASR (un solo archivo con tokenizer embebido; `idle-intelligence` usa la variante *sin* clonación de voz), `.litertlm`/TFLite va para MediaPipe `TextToSpeech` (el bundle español de `litert-community` trae Lola, pero es de 6 capas), y los `.onnx` son los únicos que entiende el AAR de sherpa-onnx de esta app. Ninguno aporta un 24l español mejor que el de KevinAHM sin añadir otro motor nativo.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` = 348 tests, 0 fallos; `assembleDebug` arm64 correcto y `APK/Nexo-arm64.apk` actualizado. Pendiente de escuchar el WAV exportado en dispositivo.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsModelDownloadDialog.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/PocketHfSelectTest.kt`, `analisis/CAMBIOS.md`, `analisis/BUGS_CERRADOS.md`. APK local actualizado (ignorado por git): `APK/Nexo-arm64.apk`. Sin tocar `Android/src/app/libs/sherpa-onnx.aar` ni submódulos.

### 2026-11-29 — Verificación de blobs: `akrv` es espejo int8 de KevinAHM; `stephvax` no encaja en este AAR

- **Qué**: comparé los SHA-256 que publica Hugging Face para `onnx/spanish_24l`. `akrv/pocket-tts-onnx` y `KevinAHM/pocket-tts-onnx` tienen **los mismos bytes** en los cinco `.onnx` int8, en `tokenizer.model`, en `bos_before_voice.npy` y en `bundle.json` (42.241 B, byte-idéntico). La diferencia es que KevinAHM también publica los originales fp32 (`flow_lm_main.onnx` de 1.210.441.908 B) y `voices.bin` de 52.401.928 B; `akrv` solo publica los int8. `vlapky`, `xennonf4` y `rxdtech` usan los mismos SHA que KevinAHM (algunos añaden `voices.bin`). `jiangzhuo9357/pocket-tts-es-onnx`, que en un inventario anterior aparecía como 24l, en realidad es el bundle `spanish` de **6 capas** (76 MB). `stephvax/pocket-tts-onnx` sí es otro export (2026-10, 24l), pero su `flow_lm_main_int8.onnx` mide 303.347.168 B, su BOS difiere (maxerr 0,21 contra el de KevinAHM) y su `bundle.json` cita `speaker_proj_weight.npy`, `emb_mean.npy` y `emb_std.npy`, que no están en el repo.
- **Por qué**: el usuario preguntó si los cuantizados de `akrv` eran «los mejores» y qué diferencias había con KevinAHM. Conviene dejar claro que `akrv` se eligió por descargar solo lo que la app usa (int8), **no** por mejor calidad: el modelo es idéntico al de KevinAHM. La mejora real es 24 capas contra 6. El export de `stephvax` promete menos RAM y más velocidad en su README (medido en francés con PocketTTS.cpp), pero no se puede usar aquí: cambia las cachés KV del decodificador a fp16 y este `sherpa-onnx.aar` solo crea estados float/bool/int64; el string «Unsupported tensor element type» está compilado en `libsherpa-onnx-c-api.so`.
- **Estado**: verificación solo; sin cambios de código ni de APK. La elección de `akrv/pocket-tts-onnx` + `onnx/spanish_24l` sigue vigente y pendiente de escucha en dispositivo.
- **Archivos exactos**: `analisis/CAMBIOS.md`. Sin tocar `Android/src/app/libs/sherpa-onnx.aar` ni submódulos.

### 2026-11-29 — Pocket TTS en español 24l: BOS insertado al descargar y buscador de modelos a la vista en «Texto a voz»

- **Qué**: el usuario pidió «el mejor motor que sí tenga 24l» y se quejó de que, al añadir Supertonic, había perdido el campo para pegar enlaces y el botón «Buscar». `haex-space/pocket-tts-sherpa-onnx` solo trae 24l en francés (`fr/lm_main.int8.onnx` de 305 MB; `es` usa 76 MB / 6l), así que el repo por defecto pasa a ser `akrv/pocket-tts-onnx` y se selecciona `onnx/spanish_24l` (305 MB) con el botón «Pocket 24l». Ese bundle v2 guarda `bos_before_voice.npy` fuera del grafo; se añade `PocketBosPatch` para insertarlo en `encoder.int8.onnx` en el teléfono (mismo grafo que produce el script `add_bos_before_voice.py` de haex-space, sin librerías nativas nuevas), y `PocketHfSelect` baja el `.npy` con el modelo. «Texto a voz» muestra ahora su propio botón «Buscar modelos / pegar enlace de Hugging Face»; `TtsSettingsPanel` acepta `externalRefresh` para actualizar su lista de modelos al volver sin recrear el panel (no pierde el texto escrito), y el diálogo etiqueta el campo como «Pega aquí un repo o enlace», mantiene «Buscar» junto a los presets. El mensaje de importación de carpetas v2 indica la nueva ruta.
- **Por qué**: sin el BOS, sherpa-onnx 2.0.1 produce ruido o corta el audio a 0,2 s con los bundles v2; elegir un repo que solo tuviera 24l en otro idioma no sirve para clonar la referencia española de Lola. Además el buscador existía pero quedaba enterrado dentro de «Modelo» en Ajustes, lejos de la pantalla donde se generaba el audio.
- **Estado**: parche validado contra el `encoder_int8.onnx` real de `akrv/pocket-tts-onnx/onnx/spanish_24l`: `onnx.checker` y ONNX Runtime aceptan el modelo resultante, la salida pasa de 13 a 14 frames, el frame nuevo es exactamente el BOS y los 13 restantes son byte-idénticos a la salida original. `compileDebugKotlin` + `testDebugUnitTest` = 347 tests, 0 fallos; `assembleDebug` arm64 correcto y `APK/Nexo-arm64.apk` actualizado. Pendiente de verificar en dispositivo: descargar «Español (24l)», generar «El amor es un vínculo profundo» con la referencia de Lola y exportar el WAV para compararlo con la voz del navegador.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PocketBosPatch.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PocketHfSelect.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PocketModelFiles.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsModelDownloadDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/TtsAppScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/PocketBosPatchTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/PocketHfSelectTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/PocketModelFilesTest.kt`, `analisis/BUGS_CERRADOS.md`, `analisis/CAMBIOS.md`. APK local actualizado (ignorado por git): `APK/Nexo-arm64.apk`. Sin cambios: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaPocketEngine.kt`, `Android/src/app/libs/sherpa-onnx.aar`.

### 2026-11-29 — Exportar el audio generado en «Texto a voz»; la biblioteca guarda siempre la Referencia y se recorta la cola silenciosa

- **Qué**: el usuario pidió un botón para exportar el audio generado por el TTS y enviarlo a comparación, y aportó cinco WAV: el guardado en la biblioteca, el `fx`, el original, el `rnnoise` y un clon descargado de un motor del navegador (`pocket-tts-el-amor-es-un-vnculo-profundo-.wav`, 21,8 s). El análisis mostró dos problemas: (1) el WAV guardado en la biblioteca es **byte-idéntico** al `rnnoise` (mismo SHA-256), porque `saveVoice()` usaba la variante seleccionada en la comparación, no la «Referencia»; además tiene **~5 s de silencio al final** (de 6,5 a 11,7 s), desperdiciando casi la mitad de los 12 s que aprovecha Pocket; (2) `TtsManager` escribía las muestras directamente en `AudioTrack` y no conservaba nada del audio generado, así que no había nada que exportar. Se añade `TtsManager.lastWav` (`StateFlow<ByteArray?>`): cada lectura nueva lo invalida, se capturan los `FloatArray` mientras suenan y al terminar se publica el WAV PCM16 resultante. «Texto a voz» añade **«Exportar audio»** con el patrón `CreateDocument` de Voice Studio (nombre `tts_<timestamp>.wav`). `saveVoice()` guarda ahora siempre `result.reference.wav` y lo indica en la pantalla. `VoiceCleaner` recorta la cola de silencio que el VAD aceptaba como voz (umbral relativo al p90, 150 ms de margen). El audio del navegador está técnicamente correcto (24 kHz mono, sin clipping, 14,4 s de voz, pausa máxima 0,84 s), pero es sintético: sirve como patrón de comparación, no como nueva voz de referencia (sería clonar un clon).
- **Por qué**: sin exportación no se podía verificar el resultado del clonador en el móvil contra el patrón del navegador; y guardar la variante RNNoise con media cola silenciosa hacía que la referencia de Pocket fuera peor de lo que la interfaz prometía.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` = 343 tests, 0 fallos; `assembleDebug` arm64 correcto y `APK/Nexo-arm64.apk` actualizado. Pendiente de verificar en dispositivo que «Exportar audio» escribe el WAV de la última lectura, que la voz guardada ya no es la RNNoise y que su cola silenciosa desaparece.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/TtsAppScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceCleaner.kt`, `analisis/CAMBIOS.md`. Sin cambios: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/WavWriter.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaPocketEngine.kt`.

### 2026-11-29 — Variante «Referencia» para Pocket TTS: pausas naturales configurables, selección por densidad de voz y métrica de coherencia

- **Qué**: el usuario confirmó que Voice Studio existe para producir referencias limpias y coherentes para Pocket TTS y pidió implementar de una vez los cuatro ajustes propuestos. Se añade `VoiceCleaner.PauseMode` con dos políticas: `COMPACT` (comportamiento anterior: pausas >0,6 s → 0,3 s) y `NATURAL` (conserva las pausas hasta un tope configurable, 0,8 s por defecto; solo recorta las excesivas y los bordes). La nueva variante **«Referencia»** usa `NATURAL`, se muestra primero en la comparación, se puede escuchar como «C · Referencia» y **es la que se guarda por defecto** en la biblioteca; «Limpia» y «Con RNNoise» quedan como variantes de comparación compacta. Se añade `VoiceLabConfig.maxPauseSec` con deslizador (0,4-1,5 s) y persistencia en `SharedPreferences`. `bestWindow` ya no elige el tramo de mayor energía (que podía premiar una tos o un golpe), sino el de mayor **densidad de frames con voz**, con la energía solo como desempate. `VoiceCleaner.Report` incorpora `speechSeconds` y `longestPauseSec`, y la pantalla muestra «Voz detectada: % (s de s) · Pausa más larga» para medir cada ajuste. El limpiador avisa cuando menos del 45 % del resultado es voz detectada. Se actualizan textos de ayuda y se añaden tests de las dos políticas, del tope configurable y de las métricas.
- **Por qué**: Pocket TTS clona también el ritmo de la muestra de referencia (`SherpaPocketEngine` pasa el WAV como `referenceAudio`), así que comprimir las pausas a 0,3 s hacía que la voz generada sonara picada; conservar un ritmo natural y medir la densidad de voz permite iterar sobre el Motor con una referencia comparable en vez de juzgar solo de oído. No hay fine-tuning de pesos: el «pulido» sigue siendo preprocesado de la muestra.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` = 343 tests, 0 fallos; `assembleDebug` arm64 correcto y `APK/Nexo-arm64.apk` actualizado. Pendiente de prueba en dispositivo: grabar una toma, comparar A (original) / C (Referencia) / D (Limpia), mover el deslizador de pausas y generar texto con Pocket usando la voz guardada.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceCleaner.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLabSettings.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceCleanerTest.kt`, `analisis/CAMBIOS.md`. Sin cambios: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaPocketEngine.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceQuality.kt`.

### 2026-11-29 — «Probar» en Tomas pasa a reproducir siempre la toma original sin procesar

- **Qué**: el usuario aclaró que no era un doble toque: pulsó «Probar» una sola vez, esperó a que terminara y grabó el altavoz con otro dispositivo (`video_to_mp3_1129_1450.wav`, 8,96 s). El análisis de esa grabación muestra las mismas frases que la variante limpia, con pausas de 0,12-0,36 s entre bloques: es el comportamiento de `VoiceCleaner.clean`, que acorta los silencios de más de 0,6 s a 0,3 s y une los tramos. El archivo WAV en sí no tiene saltos de muestra, así que lo «picado» viene de esa compresión de pausas, no de un corte del reproductor. Para que un solo toque haga siempre lo obvio, el botón principal vuelve a llamarse **«Probar»** y reproduce `take.sample.bytes` (original íntegro); el botón secundario **«Probar limpia»** sigue mostrando el resultado del pipeline. Se actualiza la ayuda para explicar la diferencia.
- **Por qué**: el usuario esperaba que «Probar» sonara igual que la grabación original; con el nombre «Probar original» seguía eligiendo a menudo la variante limpia y confundía la compresión de pausas con un fallo de audio.
- **Estado**: pendiente de comprobar en dispositivo que un solo toque de «Probar» suena la frase completa y con las pausas originales, y que «Probar limpia» suena el ritmo acortado. Compilación y tests en esta tanda.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `analisis/CAMBIOS.md`. Sin cambios: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceCleaner.kt`.

### 2026-11-29 — Audición entrecortada al pulsar «Probar» dos veces: reproductor protegido y A/B de original vs limpia

- **Qué**: el usuario reportó que al pulsar «Probar» las tomas se oían «entre cortados», y que el audio repetido aparecía al haber pulsado dos veces. Envió el original (`Toma 1.wav`, 13,74 s), un importado (`video_to_mp3_1129_1434.wav`, 19,69 s / 44,1 kHz estéreo) y los resultantes (`Toma 1_rnnoise.wav`, 10,38 s; `Toma 1_fx.wav`, 13,30 s). Análisis de los cuatro: WAV válidos, sin muestras saturadas, sin saltos de muestra >0,25 entre consecutivas → **el archivo no está roto**. La causa está en `playBytes`: el WAV en caché se sobrescribía **antes** de llamar a `player.play()` (que es donde se libera el reproductor anterior), y los callbacks `onCompletion/onError` de una reproducción vieja podían llegar tarde y poner `playing = null` mientras la nueva seguía sonando; al pulsar otra vez se sobrescribía el archivo que aún se estaba leyendo y se solapaban reproducciones. Se invierte el orden (parar → escribir → reproducir) y se añade un **token de generación** en `WavPlayer`: cada `play()` devuelve un identificador y el `onDone` solo limpia el estado si coincide con el token activo. Además «Probar» se separa en **«Probar original»** y **«Probar limpia»** (solo si hay análisis), para comparar sin exportar, y se actualiza la ayuda de la pestaña Tomas.
- **Por qué**: el usuario necesitaba escuchar el original y el resultado por separado y el doble toque producía audio entrecortado/solapado; arreglar solo el análisis de 1 s (entrada anterior) no bastaba porque el fallo era de concurrencia del reproductor, no de los WAV.
- **Estado**: pendiente de prueba en dispositivo: pulsar «Probar original» y «Probar limpia» alternadamente y varias veces seguidas; no debe solaparse ni oírse entrecortado, y «Detener» debe aparecer solo para el botón en curso. Compilación y tests locales se ejecutan en esta misma tanda.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `analisis/CAMBIOS.md`. Sin cambios: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceCleaner.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/WavWriter.kt`.

### 2026-11-29 — Bug corregido: «Probar» en Tomas solo sonaba 0,3 s; nuevo botón «Exportar original»

- **Qué**: el usuario preguntó qué hacía exactamente «Probar» en una toma porque solo se oía «hola buen» y se cortaba. **Causa real**: `VoiceLab.slice(samples, sr, fromSec, toSec)` interpreta sus argumentos en **segundos**, pero tres llamadas le pasaban `0f, 1f` como si fueran fracciones (0-100 %): el análisis automático al crear una toma, «Analizar» en Tomas y «Analizar todas las tomas». Como `autoAnalyze` viene activo por defecto, **toda toma se analizaba solo con el primer segundo de audio**, y «Probar» reproducía esa versión limpia truncada. Se cambian esas tres llamadas a `0f, sample.seconds` para analizar la toma completa. Además se añade **«Exportar original»** en cada tarjeta de toma: guarda `take.sample.bytes` tal como se grabó/importó, con el mismo nombre de archivo, usando el launcher `exportBytes` que ya existía. Se actualiza el texto de ayuda de la pestaña Tomas para explicar la diferencia entre «Probar» (versión limpia) y «Exportar original» (toma sin procesar).
- **Por qué**: el usuario necesitaba comparar la grabación original con el resultado del pipeline para juzgar si estaba trabajando bien; el corte a 0,3 s era un bug de unidades (segundos vs fracción), no un problema de RNNoise ni del reproductor. La semana de pruebas previa había validado Estudio, donde el botón sí pasaba `secFrom()/secTo()` correctamente, por eso el fallo solo aparecía en Tomas.
- **Estado**: pendiente de verificar en dispositivo que «Probar» suena la toma completa y que «Exportar original» guarda un WAV de la duración mostrada en la tarjeta (p. ej. 12,5 s). `VoiceLab.slice` ya tenía tests de semántica en segundos en `VoiceLabTest`; el cambio está en call sites de Compose, no testeables en JVM.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `analisis/CAMBIOS.md`. Relacionado sin cambios: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLab.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceLabTest.kt`.

### 2026-11-29 — Fallo puntual del workflow de GitHub (no de código) y rerun correcto

- **Qué**: el workflow `Build APK` del commit `f548c3f` falló en 12 s con `Plugin [id: 'org.jetbrains.kotlin.android', version: '2.4.21'] was not found`, antes de compilar cualquier fuente. No hubo ningún error `e:` de Kotlin: Gradle no pudo resolver el plugin de Kotlin en el runner (`Android/src/build.gradle.kts:18`), aunque el artefacto responde 200 en Maven Central y en el portal de Gradle y los workflows anteriores usaban la misma versión. Se verificó localmente `assembleRelease` con los mismos flags del CI (OK), se relanzó el job con `gh run rerun --failed` y terminó **success** en 11m46s con los tres pasos de firma/APK correctos.
- **Por qué**: el usuario reportó que «la última no compiló» y adjuntó los logs; había que distinguir un fallo de resolución de dependencias en CI de un fallo real del código añadido. No se cambió ningún archivo de compilación: `Android/src/gradle/libs.versions.toml`, `Android/src/build.gradle.kts` y `.github/workflows/build-apk.yml` siguen igual.
- **Estado**: workflow https://github.com/TempoSo/Box-RolePlay/actions/runs/46293161265 → `success`. Tests locales 340/0 y `APK/Nexo-arm64.apk` sin cambios (566.287.668 bytes). Solo avisos de Node.js 20 y `setup-java@v4` deprecados, no bloqueantes.
- **Archivos exactos**: `analisis/CAMBIOS.md`. Archivos implicados sin modificar: `Android/src/build.gradle.kts`, `Android/src/gradle/libs.versions.toml`, `.github/workflows/build-apk.yml`.

### 2026-11-29 — Voice Studio importa MP3/M4A/OGG/FLAC y añade guion con contador de segundos

- **Qué**: el usuario aprobó las dos opciones propuestas. (1) **Otros formatos**: nuevo `VoiceAudioDecoder`, que usa `MediaExtractor` + `MediaCodec` (los códecs del propio Android, sin librerías nuevas y sin crecer el APK) para decodificar MP3, M4A/AAC, OGG, FLAC y cualquier otro audio que el móvil soporte; mezcla a mono, resamplea a 24 kHz con `VoiceCleaner.resample` y entrega WAV PCM16 al pipeline existente. Límite de 60 s de audio y 45 s de espera; maneja salida PCM16 y PCM float; el WAV sigue entrando por `WavReader` sin conversión. Los tres selectores de archivo pasan a `audio/*` y «Elegir audio», con mensaje de error si el formato no es decodificable. (2) **Guion en Tomas**: campo persistente y editable (bloc de notas) con un guion por defecto de ≈10,7 s, botón **Borrar** que restaura ese guion, y contador que estima segundos hablados (0,2 s por palabra + pausas por puntuación) con estado «demasiado corto (mín. 5 s)», «rango ideal (5-12 s)» o «demasiado largo (el motor usa 12 s)». Se guarda en `VoiceLabConfig.script` junto al resto de ajustes. Se actualiza la guía integrada para explicar ambos cambios y dejar claro que el guion **no genera voz**.
- **Por qué**: el usuario señaló que los descargadores de audio normalmente entregan MP3 y pidió una opción más completa; se descartó añadir librerías nativas, pero los decodificadores del sistema permiten cubrirlo gratis. También pidió un guion de solo referencia para repetir tomas comparables, editable, con borrado que vuelve al texto inicial y con un contador aproximado de duración hablada que ayude a acertar los 5-12 s útiles del limpiador y clonador.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` OK (**340 tests, 0 fallos**; 3 nuevos en `VoiceScriptTest`); `assembleDebug` arm64 OK; `APK/Nexo-arm64.apk` actualizado (566.287.668 bytes). **Pendiente de prueba en dispositivo**: importar un MP3/M4A/OGG/FLAC real y ver que entra con nombre .wav y duración correcta en el informe; archivo corrupto/no soportado debe mostrar aviso y no bloquear; escribir y borrar el guion, comprobar que el contador marca 5-12 s con el texto por defecto y que el texto sobrevive a cerrar y reabrir la app. La decodificación con MediaCodec no es testeable en JVM.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceAudioDecoder.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceScript.kt` (nuevo), `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceScriptTest.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLabSettings.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `APK/Nexo-arm64.apk`, `analisis/CAMBIOS.md`.

### 2026-11-29 — Correcciones de UX en Voice Studio antes de las pruebas en dispositivo

- **Qué**: se corrigen tres puntos señalados por el usuario antes de empezar a probar. (1) **Botones de biblioteca**: «Probar» y «Predeterminar» ahora son botones del mismo tamaño con texto legible, la voz activa muestra «Predeterminada» con check y los iconos de editar/exportar/borrar pasan a una fila propia alineada a la derecha. (2) **Cambio de predeterminada instantáneo**: antes se leían `SharedPreferences` durante la composición, así que Compose no se recomponía y el cambio solo se veía al cambiar de pestaña; ahora hay un estado `defaultPath` observable que se actualiza al marcar, al guardar y al borrar la voz predeterminada (si se borra, se limpia la preferencia). (3) **Cursor y botones de recorte**: «Inicio aquí»/«Fin aquí» pasan a «Marcar inicio»/«Marcar fin», se desactivan hasta que exista cursor y aparecen un contador de selección con dos decimales y el valor del cursor. Además, tocar la onda **ya no mueve un tirador**: solo coloca el cursor; el tramo se edita arrastrando o con los botones, con lo que el gesto es predecible. Se actualiza la guía integrada con este flujo.
- **Por qué**: el usuario preguntó qué hacían exactamente «Inicio aquí» y «Fin aquí» porque no había contador ni respuesta visible, y reportó que «Probar / Predeterm. / Predeterminada» quedaban desubicados y en letra pequeña, además del retraso al marcar una voz como predeterminada.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` OK (**337 tests, 0 fallos**); `assembleDebug` arm64 OK; `APK/Nexo-arm64.apk` actualizado (566.287.668 bytes). **Pendiente de prueba en dispositivo**: tocar la onda y ver el cursor, marcar inicio/fin, comprobar que el estado «Predeterminada» cambia al instante y que borrar la voz activa limpia la preferencia.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceWaveform.kt`, `APK/Nexo-arm64.apk`, `analisis/CAMBIOS.md`.

### 2026-11-29 — Voice Studio ampliado a estudio de voz de bolsillo

- **Qué**: Voice Studio deja de ser solo un laboratorio de limpieza y pasa a ser un **estudio de voz aislado**: (1) medidor de entrada de 24 LEDs durante la grabación con aviso de saturación; (2) forma de onda con **cursor**, tiradores arrastrables, desplazamiento del tramo, atajos «Inicio/Fin aquí» y «±10 ms», **recorte aplicable con deshacer**; (3) nueva cadena DSP `VoiceFx` con presets (Natural, Narración, Cercana, Susurro, Teléfono) y controles persistentes de puerta de ruido, compresor, de-esser, presencia, fundidos y recorte de silencios; (4) comparación de **cuatro señales**: A original, B con FX, C limpia y D con RNNoise; (5) informe técnico con formato WAV, tasa, canales, bits, duración, pico/RMS antes-después, tono, SNR y avisos; (6) exportación WAV de la variante elegida y de la señal con FX; (7) tomas con valoración de 1-5 estrellas, análisis en lote y selectors automático de la mejor; (8) biblioteca con edición de nombre/etiquetas/notas; (9) pestaña **Guía** con el flujo recomendado, límites honestos (solo WAV, 30 s de grabación, 12 s útiles, sin F5/OpenVoice, puntuación heurística, tomas no persistentes). Se corrige además el cálculo del nivel de entrada del grabador, que saltaba una de cada dos muestras (`i += 4` en PCM16 mono, ahora `i += 2`).
- **Por qué**: el usuario pidió «un estudio de voz lo más completo posible» y preguntó si lo actual bastaba como estudio de bolsillo. La respuesta es que ya cubría la preparación básica pero no la operación de un estudio (monitorización, edición real, cadena de efectos, comparación extendida, informes y biblioteca editable). Se añade todo eso sin modelos nuevos, sin mp3/m4a y sin tocar el motor: los efectos son filtros de una pasada en Kotlin puro y RNNoise sigue siendo opcional.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` OK (**337 tests, 0 fallos**; 6 nuevos: 5 de `VoiceFxTest` y 1 de cabecera WAV en `VoiceLabTest`); `assembleDebug` arm64 OK; `APK/Nexo-arm64.apk` actualizado (566.287.668 bytes). **Pendiente de prueba en dispositivo**: medidor y saturación al grabar, cursor/tiradores/recorte/deshacer, los 5 presets y sus sliders, A/B/C/D con auriculares, informe técnico, exportación, estrellas y análisis en lote de tomas, edición de biblioteca y persistencia de ajustes al salir y volver.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceWaveform.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BoxApps.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceFx.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLab.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLabSettings.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceRecorder.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceFxTest.kt` (nuevo), `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceLabTest.kt`, `APK/Nexo-arm64.apk`, `analisis/CAMBIOS.md`.

### 2026-11-29 — Voice Studio convertido en laboratorio de voz aislado

- **Qué**: Voice Studio pasa a trabajar **solo con audio** y se quita la sección «Leer y ajustar el motor» (`TtsSettingsPanel`); la generación con texto sigue en «Texto a voz». La pantalla se reparte en tres pestañas: **Estudio**, **Tomas** y **Biblioteca**. En Estudio se puede elegir WAV o grabar, ver la **forma de onda** con dos tiradores arrastrables para recortar, oír selección/original, ver métricas (pico, RMS, saturación y tono aproximado), abrir ajustes persistentes (RNNoise, normalización, analizar al grabar, conservar tomas, pico objetivo y máximo de referencia) y obtener **A/B/C** real: original, limpia básica y limpia con RNNoise, con notas, consejos y puntuación 0-100. Tomas guarda cada grabación/importación con su nota y permite elegir la mejor. Biblioteca busca etiquetas, reproduce, marca predeterminada, importa/exporta WAV y borra con confirmación. Se añaden `VoiceLab` (forma de onda, recorte, ganancia, métricas y tono en Kotlin puro), `VoiceLabSettings` (SharedPreferences) y metadatos `score`/`notes` en las voces guardadas; `VoiceStore.addReady` guarda la muestra ya procesada sin volver a limpiarla.
- **Por qué**: el usuario decidió que Voice Studio sea una app individual centrada en voces y que «probar el TTS resultante con texto» vuelva a la otra app. Así desaparece la duplicidad de ajustes y el laboratorio tiene identidad propia. Todo se hace sin modelos nuevos ni decodificadores mp3/m4a: el DSP es puro y RNNoise sigue siendo opcional y solo sobre la muestra.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` OK (**331 tests, 0 fallos**; 5 nuevos de `VoiceLabTest`); `assembleDebug` arm64 OK; `APK/Nexo-arm64.apk` actualizado (566.287.668 bytes). Pendiente de probar en dispositivo: grabación, recorte con tiradores, A/B/C, tomas y biblioteca.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceWaveform.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BoxApps.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLab.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLabSettings.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLibrary.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceStore.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceLabTest.kt` (nuevo), `APK/Nexo-arm64.apk`, `analisis/CAMBIOS.md`.

### 2026-11-28 — A/B de Voice Studio, descarga HF unificada, botones de Visión y diagnóstico del crash

- **Qué**: (1) el A/B de Voice Studio ahora oye **tanto la original como la limpia**: `WavPlayer.play` faltaba el `prepare()` y `MediaPlayer.start()` fallaba en estado inválido (-38); se añade `prepare()`, un `OnErrorListener` y liberación del reproductor. (2) «Descargar» en Hugging Face ya **registra el enlace en Descargas antes de empezar** y usa el mismo `WorkManager` que la lista unificada: se crea `DownloadLinkLauncher` como único productor, HF lee el progreso de `DownloadLinkStore.links` (ya no de un mapa local que se borraba al salir) y el botón «Cancelar» llama al mismo lanzador. Se evita así que dos descargas escriban a la vez el mismo `.part`. (3) los tres botones de Visión vuelven a su estética: «Elegir imagen» y «Tomar foto» comparten la primera fila y «Procesar imagen»/«Parar» ocupa la segunda a ancho completo, para que el texto no se parta letra por letra. (4) **diagnóstico del log adjunto**: no fue un crash gráfico. A las 19:40:00 la app tenía **10.153 MB de memoria nativa** y solo 668 MB libres del sistema (umbral 216 MB); a las 19:40:09 Android la cerró por `LOW_MEMORY`. No hay `FATAL EXCEPTION`, `ANR`, `SIGSEGV` ni error EGL/Vulkan en el log.
- **Por qué**: el usuario reportó «1.4 no reproduce ni original ni limpia», que al descargar desde HF la descarga desaparecía al volver a Descargas y que pulsar descargar allí daba error «como que se estuvieran superponiendo ambas descargas»; también que el tercer botón de Visión rompía la estética y partía el texto. La causa de la superposición era que HF descargaba en `viewModelScope` hacia el mismo fichero y `.part` que el worker, con progreso local no persistente. Un único descargador elimina la carrera y hace que el progreso se vea en ambas pantallas. El crash se atribuye a memoria nativa agotada (modelos cargados), no a Compose ni a la cámara.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` OK (**326 tests, 0 fallos**); `assembleDebug` arm64 OK; `APK/Nexo-arm64.apk` actualizado (566.287.668 bytes). Pendiente de probar en dispositivo: A/B, HF → Descargas (progreso y ausencia de duplicados) y botones de Visión. Para el `LOW_MEMORY`, conviene no dejar varios modelos grandes cargados a la vez; no se ha tocado código por ser un límite de memoria del dispositivo, no un fallo de la app.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VisionScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkLauncher.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/HfBrowserScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/HfBrowserViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt`, `APK/Nexo-arm64.apk`, `analisis/CAMBIOS.md`. Log analizado: `C:\Users\tempo\AppData\Local\Temp\opencode\uploads\147d7a66-1f1e-49a9-856a-319fcfdb7476\box-log-20261128-194019.txt`.

### 2026-11-28 — Voice Studio como app nueva, con RNNoise opcional y A/B de muestras

- **Qué**: se añade una entrada nueva **«Voice Studio»** en el grid de apps (`voice_studio`, ruta `box_app_voice_studio`), sin tocar la app «Texto a voz». La pantalla permite elegir o grabar una muestra WAV, analizarla con `VoiceCleaner`, activar **RNNoise** solo sobre la muestra (48 kHz, bloques de 10 ms; luego vuelve a 24 kHz), ver informe de duración/SNR/saturación y una nota de calidad 0-100 con consejos, comparar **original vs limpio** con A/B y guardar la voz limpia en la biblioteca (opcionalmente como predeterminada). Debajo se reutiliza `TtsSettingsPanel` para modelo, voz, velocidad y pasos. Se extrae el grabador compartido a `VoiceRecorder.kt` (antes privado en `VoiceLibraryDialog`) y se añade `WavWriter.pcm16Mono(FloatArray, Int)`.
- **Por qué**: el usuario pidió manejar el Voice Studio como una app más, mantener la mejor calidad posible para Pocket TTS en Android y que no sea pesado. RNNoise es la única mejora con salto real de calidad y coste acotado: no se usa en la generación, solo al preparar la referencia, y falla de forma segura devolviendo la señal original. La app no añade modelos de generación: las voces siguen corriendo en el motor ya integrado.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` OK (**326 tests, 0 fallos**; 5 nuevos: 4 de puntuación de calidad y 1 de WAV float); `assembleDebug` arm64 OK. `APK/Nexo-arm64.apk` actualizado (566.287.668 bytes). El AAR de RNNoise aporta `librnnoise_jni.so` de **5.956.088 bytes**, solo en `arm64-v8a`; es el coste real de esta mejora y conviene vigilarlo si se vuelve a medir peso. Pendiente de prueba en dispositivo: grabación, A/B, RNNoise y guardado de voz.
- **Archivos exactos**: `Android/src/app/build.gradle.kts` (dependencia `cn.enaium.rnnoise:rnnoise-kmp:1.0.2-fixed.0.2.0`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BoxApps.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VoiceStudioScreen.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceQuality.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceDenoiser.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceRecorder.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/WavWriter.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/VoiceLibraryDialog.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceQualityTest.kt` (nuevo), `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/WavWriterTest.kt` (nuevo), `APK/Nexo-arm64.apk`, `analisis/CAMBIOS.md`.

### 2026-11-28 — Cámara en Visión, limpiador de voz para Pocket TTS y apariencia del personaje

- **Qué**: Visión añade «Tomar foto» junto a «Elegir imagen»: usa `ACTION_IMAGE_CAPTURE` con un Uri propio de `FileProvider` en `cacheDir/images`, pide `CAMERA` solo cuando hace falta, decodifica con el mismo `decodeScaled` que la galería y borra el temporal. El limpiador de voz pasa a un límite real de **12 s** (lo que usa `SherpaPocketEngine`), elige el tramo con más voz en vez de los primeros segundos, añade paso bajo a 7,5 kHz, VAD suavizado, SNR antes/después y convierte siempre a **WAV mono 24 kHz**. El editor de personaje mueve **los saludos a Core Info** y estrena pestaña *Appearance* con fondo del chat (Nebulosa / Aurora / Lluvia / Bosque + imagen propia) y expresiones guardadas como placeholder. El chat dibuja el fondo detrás de los mensajes, con degradado animado o imagen atenuada; se identifica al personaje por `conversationId.characterId`, sin tocar la navegación.
- **Por qué**: el usuario pidió «un botón de cámara para tomar fotos directamente», un limpiador mejorado antes de subir audios a Pocket TTS, «los saludos deberían de ir core info» y «elige el fondo de pantalla para el personaje para el chat fondo animado y expresiones que no sé si vayamos a ocupar ahora o más luego». El tope de 20 s del limpiador engañaba: el motor recortaba a 12 s, así que se guardaba audio que nunca se usaba; la salida a 24 kHz evita resamples implícitos. Las expresiones se guardan ya para no repetir migración cuando se decida su uso.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` OK (**321 tests, 0 fallos**; 2 tests nuevos del limpiador); `assembleDebug` arm64 OK, `APK/Nexo-arm64.apk` actualizado (554.688.487 bytes, solo `arm64-v8a`). Pendiente de re-prueba en dispositivo (foto, conversión de voz, fondo animado y editor).
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VisionScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceCleaner.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/VoiceLibraryDialog.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceCleanerTest.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterAppearance.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/CharacterChatBackground.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatView.kt`, `APK/Nexo-arm64.apk`, `analisis/CAMBIOS.md`.

### 2026-11-28 — Selector de cuantización por familia y dos GGUF nuevos en el catálogo

- **Qué**: cada familia del catálogo (Gemma 4 E4B/E2B, Qwen3 VL 4B y Llama 3.2 3B) pasa a ocupar **una sola tarjeta** con el modelo y su proyector, y muestra un selector de 5 cuantizaciones (`UD-IQ2_M`/`Q3_K_M`/`Q4_K_S`/`Q4_K_M`/`Q5_K_M` en Gemma, `Q2_K`/`Q3_K_M`/`Q4_K_S`/`Q4_K_M`/`Q5_K_M` en Qwen y Llama). Cada opción lleva su etiqueta «cabe bien / justo / demasiado grande» calculada con la RAM real y **sumando el mmproj** cuando hay visión; la recomendada queda marcada. Al cambiar de cuantización se cancela el trabajo, se borran el archivo anterior y su `.part`, y el estado vuelve a IDLE porque es un GGUF distinto. Se añaden **Qwen3-VL-4B-Instruct Q4_K_M** (2.497.282.336 B) con `mmproj-F16.gguf` (836.180.640 B) y **Llama-3.2-3B-Instruct Q4_K_M** (2.019.377.600 B), con todos los tamaños verificados en la API de HF. Se sube la versión del catálogo para que los teléfonos que guardaron la lista anterior reciban F16 y los nuevos enlaces sin perder los modelos añadidos desde HF.
- **Por qué**: el usuario pidió hacerlo todo de una vez antes de la siguiente prueba. El aviso «cabe bien / justo / demasiado grande» solo era útil en el navegador HF; en los enlaces fijos no se veía el coste real de una familia con visión ni había forma de bajar a una cuantización más ligera. Los enlaces que el usuario pega desde HF siguen sin selector: sus nombres no son predecibles, así que se mantiene la lista de archivos del buscador.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` OK (**319 tests, 0 fallos**; 2 nuevos: recomendación con proyector y reinicio al cambiar de variante); `assembleDebug` arm64 OK. Pendiente de re-prueba en dispositivo (selector, descarga y visión con Qwen3 VL).
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLink.kt` (`DownloadVariant`, `variants`, `withVariant`), `.../data/downloads/DownloadLinkCatalog.kt` (versión 2, tablas de cuantizaciones, dos modelos nuevos, `recommendedVariant` y `fitLabel`), `.../data/downloads/DownloadLinkStore.kt` (migración por versión del catálogo), `.../ui/downloads/DownloadsViewModel.kt` (`selectVariant`), `.../ui/downloads/DownloadsScreen.kt` (tarjeta agrupada y chips del selector), `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkTest.kt`, `APK/Nexo-arm64.apk`.

### 2026-11-28 — Catálogo con mmproj F16 y aviso de RAM que incluye la visión

- **Qué**: los cuatro enlaces de visión del catálogo pasan de `mmproj-BF16.gguf` a `mmproj-F16.gguf` (verificado en la API de HF: E4B 990.372.672 bytes, E2B 985.654.080 bytes). Se corrige además un aviso falso: antes toda tarjeta de proyector decía «superan los X recomendados» aunque cupiera; ahora el aviso se calcula sobre el grupo modelo + proyector (`DeviceProfile.groupBytes`) y la tarjeta muestra el total con visión cuando aplica.
- **Por qué**: el usuario pidió F16 para el caso de recomendación (medió menor consumo en ejecución). Conviene dejar constancia de que **F16 no reduce el tamaño del archivo** respecto a BF16 (990 MB vs 991 MB en E4B; 986 MB vs 985 MB en E2B), así que la advertencia de RAM apenas cambia: la ganancia es de consumo en ejecución, no de descarga. El aviso del proyector solo era engañoso y queda corregido por el cálculo del grupo.
- **Estado**: `compileDebugKotlin` + `testDebugUnitTest` OK (**317 tests, 0 fallos**). **No se añaden aún** los modelos GGUF extra (Qwen/Llama) ni el selector de cuantización: el usuario pidió evaluar primero su factibilidad.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkCatalog.kt` (URL/nombre/tamaño F16, `warningFor` con total y `groupBytes`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/downloads/DownloadsScreen.kt` (total con visión en la tarjeta), `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkTest.kt` (F16 y aviso del grupo), `analisis/CAMBIOS.md`.

### 2026-11-28 — Descargas desacopladas en Nexo y modelos de HF visibles en Visión (BUG-046)

- **Qué**: se crea una lista unificada de modelos enlazados como fuente de verdad, con estados persistentes `IDLE`, `DOWNLOADING`, `PAUSED`, `FAILED` y `COMPLETED`. Las descargas salen del `viewModelScope` del navegador HF y pasan a un `CoroutineWorker` de WorkManager, así que siguen al cambiar de pestaña, abrir un chat o salir de la pantalla. Cada tarjeta muestra porcentaje, MB, velocidad, ETA, motivo exacto del error y acciones Descargar / Pausar / Cancelar / Reanudar / Reintentar / Usar / Borrar archivo / Quitar enlace; la reanudación conserva el `.part` y envía el rango HTTP desde ahí. El catálogo pre-enlazado trae los dos `.litertlm` del allowlist y Gemma 4 E4B/E2B Q4_K_M de Unsloth con su mmproj BF16 (todos los enlaces verificados en Hugging Face); hay búsqueda y enlace de otros modelos HF, advertencia de RAM/SoC y recomendación por dispositivo. Se corrige además BUG-046: los modelos bajados desde HF se registran respetando `supportImage`, el mmproj descargado se selecciona solo en `engine_perf` y Visión sanea proyectores fantasmas. Se alinean los deep links y la authority de `FileProvider` con `com.temposo.nexo`.
- **Por qué**: el usuario pidió «Bug + descargas ahora»: los modelos descargados dentro de Nexo no aparecían en Visión (mientras los importados del teléfono sí) y las descargas del navegador HF dependían de que la pantalla siguiera abierta. La causa del bug era `GalleryNavGraph.kt` forzando `setSupportImage(false)` y que el mmproj bajado no se seleccionaba en `engine_perf`; la causa de las descargas era el `viewModelScope`. WorkManager + un store persistente resuelven ambas sin acoplar la descarga a la UI.
- **Estado**: `compileDebugKotlin` y `testDebugUnitTest` OK (**316 tests, 0 fallos**; 6 nuevos de formato/catálogo/RAM en `DownloadLinkTest.kt`); `assembleDebug` arm64 OK. Falta la re-prueba en dispositivo de BUG-046 y de la continuidad de la descarga al cambiar de pestaña.
- **Archivos exactos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/downloads/DownloadLink.kt` (nuevo, modelo/formato), `.../data/downloads/DownloadLinkCatalog.kt` (nuevo, catálogo y perfil de dispositivo), `.../data/downloads/DownloadLinkStore.kt` (nuevo, persistencia StateFlow + SharedPreferences), `.../worker/DownloadLinkWorker.kt` (nuevo, worker con foreground service), `.../ui/downloads/DownloadsViewModel.kt` y `.../ui/downloads/DownloadsScreen.kt` (nuevos, pantalla y acciones), `.../data/characters/EnginePerfSettings.kt` (`setMmproj`), `.../data/characters/HfApi.kt` (`likelyVision`), `.../ui/modelmanager/HfBrowserViewModel.kt` y `HfBrowserScreen.kt` (visión por archivo y «Añadir a Descargas»), `.../ui/modelmanager/ModelManagerViewModel.kt` (`syncDownloadLinks`), `.../ui/navigation/GalleryNavGraph.kt` (ruta `box_downloads` y registro con `supportImage`), `.../ui/apps/BoxApps.kt` y `.../ui/home/BoxHomeScreen.kt` (entrada «Descargas»), `.../ui/apps/VisionScreen.kt` (saneamiento y empty state), `.../data/DownloadRepository.kt` y `.../ui/common/Utils.kt` (esquema/authority Nexo), `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/downloads/DownloadLinkTest.kt` (nuevo), `APK/Nexo-arm64.apk` (recompilado).

### 2026-11-28 — LiteRT-LM: medir el prefill real y evitar recreaciones falsas de la conversación

- **Qué**: se verifica en código y en la API nativa de `litertlm-android 0.18.1` que LiteRT **sí conserva la caché KV** dentro de `Conversation`: `sendMessageAsync` envía sólo el mensaje nuevo y el nativo (`conversation.cc`) prefilla los inputs de ese turno; el historial sigue vivo en el handle nativo. Lo que encarece Nexo no es releer en cada turno, sino que `applySystemPromptIfNeeded` **recrea la conversación entera** (cancelar → esperar → cerrar → `createConversation(initialMessages=historial)`) cuando cambia el prompt (memoria/lorebook), al abrir un chat, al recortar la ventana o al detectar una diferencia de tamaño. Se añade medición real por turno (`BenchmarkInfo.lastPrefillTokenCount`, `getTokenCount`, TTFT) con log `AGLlmPerf`, línea de estado y entrada en «Exportar logs»; y se extrae la decisión de sincronía a `LiteRtSessionSync` con 9 tests JVM, de modo que un turno sin mensaje de usuario (escenas/Aleatorio) ya no provoca un reseteo falso.
- **Por qué**: el usuario comparó el contador de contexto de AI Edge Gallery con la caché KV en disco de GGUF y sospechaba que LiteRT releía todo el historial desde cero. Con la medición se puede distinguir en el móvil: `prefilling` alto y creciente en todos los turnos = recreación/relectura; bajo y estable = reutilización de KV. GGUF sí tiene ventaja al reabrir la app porque guarda `.sys`/`.chat` en disco (`KvCacheFiles.dir`), algo que LiteRT 0.18.1 no ofrece.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LiteRtSessionSync.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/EnginePerfSettings.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/LogExporter.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/ui/llmchat/LiteRtSessionSyncTest.kt` (nuevo), `analisis/CAMBIOS.md`.
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL, **310 tests, 0 fallos**. `.\gradlew.bat :app:assembleDebug '-Pandroid.injected.build.abi=arm64-v8a' --no-daemon` → BUILD SUCCESSFUL; el APK real se generó en `Android/src/app/build/intermediates/apk/debug/app-debug.apk` (552.200.627 bytes) y se copió a `APK/Nexo-arm64.apk`; su `output-metadata.json` confirma `com.temposo.nexo`, `versionCode=100`, `versionName=1.1.0`. **Corrección**: el fichero que había en `APK/Nexo-arm64.apk` antes de esta sesión era un universal de 22/11 con la identidad antigua (`com.box.gallery` v26), aunque la entrada anterior decía lo contrario; ahora está reemplazado por el arm64 correcto. Falta la comprobación en móvil: enviar varios turnos con un personaje y mirar `AGLlmPerf` / la línea `⚡ LiteRT · prefill N tok · KV M tok`. Tras el push se lanzó el Workflow `Build APK` (run `46146437782`) para tener también el APK release con estas métricas.
- **Pendiente de decisión**: LiteRT **0.19.1** añade `Conversation.clone()` con prefix caching (oficialmente ~1 s frente a ~9 s con un system prompt de ~2770 tokens). No se ha subido la dependencia porque la API de 0.19.1 no permite añadir mensajes al historial de un clon, así que no sustituye el sembrado de `initialMessages` en el roleplay. La subida de versión y un rediseño con `Session.runPrefill` requieren validación en dispositivo; se propone al usuario antes de tocarlo.

### 2026-11-28 — Artefactos de Nexo: APK local y nuevo Workflow

- **Qué**: tras el commit `7deef50` se compiló `assembleDebug` solo para `arm64-v8a` y se copió el resultado a `APK/Nexo-arm64.apk` (excluido de Git por `.git/info/exclude`). El `output-metadata.json` confirma `applicationId=com.temposo.nexo`, `versionCode=100`, `versionName=1.1.0`. Se lanzó además el Workflow `Build APK` de GitHub Actions sobre `desarrollo` (run `46143387896`) para descargar mañana el APK con la identidad nueva y el modo manos libres ya fusionado.
- **Por qué**: el usuario pidió juntar las ramas y darle otra identidad a la app instalada; los Workflows anteriores seguían generando APKs con el nombre y paquete de Box.
- **Archivos**: `APK/Nexo-arm64.apk` (generado, no versionado), `analisis/CAMBIOS.md`. Sin cambios de código.
- **Verificado**: `:app:assembleDebug '-Pandroid.injected.build.abi=arm64-v8a'` → BUILD SUCCESSFUL; metadatos del APK revisados. Sin instalar todavía en el móvil; el Workflow está en cola.

### 2026-11-28 — Identidad propia: la app se instala como «Nexo»

- **Qué**: la app deja de mostrarse como «Box» y de instalarse sobre Box. El `applicationId` pasa a `com.temposo.nexo`, `versionCode` a 100 y `versionName` a `1.1.0`; el `AndroidManifest.xml` toma la etiqueta de `@string/app_name` (antes tenía `android:label="Box"` fijo) y el esquema de enlace profundo pasa a `com.temposo.nexo`. Se renombran los textos visibles: «Nexo» en `app_name`, «Nexo / IA» en el título animado de inicio, «Welcome to Nexo» en los términos, «Nexo» en los diálogos biométricos y en la pantalla de inicio, y «Nexo download notification» en el canal de descargas. El icono se mantiene (decisión del usuario). El repositorio sigue llamándose Box RolePlay.
- **Por qué**: el usuario confirmó que los APK funcionaban en móvil pero que el sistema seguía reconociendo la instalación como una versión anterior de Box; pidió darle otra identidad. Eligió el nombre «Nexo» entre las opciones propuestas y pidió conservar el icono actual.
- **Archivos**: `Android/src/app/build.gradle.kts`, `Android/src/app/src/main/AndroidManifest.xml`, `Android/src/app/src/main/res/values/strings.xml`, `Android/src/app/src/main/java/com/box/gallery/MainActivity.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/security/BiometricHelper.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/security/BiometricEncryptionManager.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/DownloadRepository.kt`, `AGENTS.md`, `README.md`, `analisis/CAMBIOS.md`.
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL, 301 tests, 0 fallos. Se lanza de nuevo el Workflow de `desarrollo` para descargar el APK ya identificado como Nexo. No se renombran paquetes Java: `Class.forName("com.box.gallery.MainActivity")` y el `android:name` del manifest siguen siendo válidos con el nuevo `applicationId`. Sin verificar en móvil la instalación como app nueva.
- **Nota**: al cambiar el paquete se instala como app distinta y no sobrescribe la de Box; los datos locales de la instalación anterior no se migran automáticamente.

### 2026-11-28 — Fusión de `voz-manos-libres` en `desarrollo` y validación en móvil

- **Qué**: se fusiona la rama `voz-manos-libres` (`f97e693` + `7b603da`) en `desarrollo` con `git merge --no-ff`. El conflicto de `analisis/CAMBIOS.md` se resuelve conservando íntegramente las entradas de ambas ramas (incluida la de Supertonic, cuyo encabezado se restaura). El usuario confirmó que los dos APKs de los Workflows (`desarrollo` y `voz-manos-libres`) funcionan en el móvil.
- **Por qué**: el usuario pidió juntar ambas ramas en `desarrollo` para dejar una sola base de trabajo con el modo manos libres incluido; `main` sigue intacta a la espera de su propia validación/fusión.
- **Archivos**: `analisis/CAMBIOS.md` (único conflicto; sin cambios de código en la fusión). El código del modo manos libres ya venía de `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreeButton.kt`, `HandsFreePolicy.kt`, `MessageInputText.kt`, `ChatPanel.kt`, `ui/common/textandvoiceinput/HoldToDictateViewModel.kt` y `Android/src/app/src/test/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreePolicyTest.kt`.
- **Verificado**: la fusión no introduce cambios de código; se recompilará y se repetirán los tests JVM tras el cambio de identidad de la app. Sin tocar los submódulos.

### 2026-11-28 — Revisión de la secuencia de fases de memoria y Workflows de las dos ramas

- **Qué**: se aclara en `analisis/MEMORIA_MEJORAS.md` la secuencia acordada por el usuario (Fase 1: entidades/DAO, `MemoryGraphBuilder` y cableado en `captureAutoMemory` y «Añadir recuerdo» con el botón Absorber intacto; Fase 2: refuerzo del `scoring` con el grafo sin cambiar el texto inyectado y vista 2D con filtros Todo/T0/T1/Temporal; Fase 3: «Absorber» → «Consolidar» con refinamiento, limpieza de grafo y retirada de notas puente). Revisado el código: las tres fases están implementadas en `desarrollo` y la firma de caché `ids|día|notas` no cambia. Se lanzan los Workflows `Build APK` de GitHub Actions para `desarrollo` y `voz-manos-libres` (runs `46114296139` y `46114298551`) para descargar los APK mañana.
- **Por qué**: el usuario pidió verificar que las fases seguían el plan original antes de dar por terminada la sesión y dejar ambos Workflows listos.
- **Archivos**: `analisis/MEMORIA_MEJORAS.md`, `analisis/CAMBIOS.md`. Sin cambios de código.
- **Verificado**: `captureAutoMemory` llama a `MemoryGraphBuilder.sugerirTopic` y a `saveStructured`; `MemoryRepository` calcula `MemoryGraphScorer.boosts` y `LlmChatViewModel` los pasa al recuperador; `MemoryGraphView` expone los cuatro filtros; `MemoryScreen` usa un único botón «Consolidar». Workflows lanzados con `gh workflow run build-apk.yml --ref <rama>`; el APK local de `voz-manos-libres` quedó en `APK/Box-RolePlay-manos-libres-arm64.apk` (excluido de Git).

### 2026-11-28 — TTS multi-motor: Supertonic y voces de personaje por motor

- **Qué**: el TTS ya no asume que el modelo activo es Pocket o Kokoro. Se añade **Supertonic TTS** como tercer motor, con descarga desde Hugging Face (`csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11`), importación de carpeta, 10 voces (`sid`) y selector de idioma (es/en/fr/pt/ko). Las referencias de voz por personaje admiten `kokoro:N`, `supertonic:N` (o `supertonic:N@es`) y las muestras `.wav` de Pocket; el diálogo avisa cuando la voz elegida es de otro motor.
- **Por qué**: el usuario pidió que las voces ligadas a personaje funcionen con todos los motores implementados, con Supertonic incluido; SenseVoice queda reservado para STT y no se mezcla con TTS. Supertonic no clona muestras: sus voces viven en `voice.bin`, por eso hacía falta un prefijo de referencia nuevo.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SupertonicModelFiles.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SupertonicHfSelect.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaSupertonicEngine.kt` (nuevo, por reflexión como los otros dos; callback JNI de instancia por BUG-026), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsVoiceRef.kt` (prefijos por motor y `typeOf`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsModels.kt` (`SUPERTONIC`, detección y ficheros faltantes), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsFiles.kt` (importación), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt` (tercer motor, caché por modelo/idioma, 8 pasos), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/TtsSettingsStore.kt` (`supertonic_sid`, `supertonic_lang`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsModelDownloadDialog.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/TtsAppScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/SupertonicTtsTest.kt` (nuevo), `analisis/CAMBIOS.md`.
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL, 297 tests, 0 fallos. Sin verificar en móvil: falta descargar el modelo y escuchar las voces. El AAR `Android/src/app/libs/sherpa-onnx.aar` ya trae `OfflineTtsSupertonicModelConfig`, `GenerationConfig.extra` y `OfflineSenseVoiceModelConfig`; no hace falta cambiarlo.
- **Nota**: el idioma por defecto se toma del dispositivo si está en es/en/fr/pt/ko; si no, `en`. Supertonic usa siempre 8 pasos (valor de referencia de sherpa-onnx), sin alterar el ajuste de pasos de Pocket. No se ha tocado el modo manos libres, que sigue aislado en `voz-manos-libres`.

### 2026-11-28 — Fase 3 (corrección): «Absorber» → «Consolidar» con limpieza de notas puente

- **Qué**: se corrige la interpretación anterior. La Fase 3 no añade un segundo botón: **sustituye «Absorber clústeres» por «Consolidar (absorber + limpiar)»**. En una sola pasada destila las notas ligeras, re-resume los recuerdos antiguos por tema, guarda el `summary`, marca los originales `valid=0`, **borra sus nodos y aristas del grafo** (para que `MemoryGraphScorer` no dé boosts fantasma) y **elimina TODAS las notas crudas, incluidas las 2 puente**. Si el modelo no produce nada útil, no se borra nada. `MemoryConsolidation.nodosAEliminar` es puro y tiene test.
- **Por qué**: el usuario aclaró que su definición de Fase 3 es «Absorber → Consolidar, con refinamiento de nodos y limpieza; ahí sí retiramos las notas puente». La respuesta anterior había marcado «Consolidar manteniendo notas puente», que no era lo pedido.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt` (un único botón, `consolidate` con destilado + consolidación + limpieza), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryRepository.kt` (`refinarGrafo`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryConsolidation.kt` (`nodosAEliminar`), `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/MemoryConsolidationTest.kt`, `analisis/MEMORIA_MEJORAS.md`, `analisis/CAMBIOS.md`.
- **Verificado**: `.\gradlew.bat :app:testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL, 293 tests, 0 fallos (tras corregir la llave sin cerrar en `MemoryScreen.kt`, el filtro de claves de un carácter y el saneado de bloques `<think>` en el prompt). Sin verificar en móvil. Sin migración nueva. La firma de la caché sigue siendo `ids|día|notas`: al no quedar notas tras consolidar, el bloque depende solo de los ids elegidos y del día.
- **Nota**: las notas puente se siguen inyectando mientras NO se haya consolidado; se retiran justo al consolidar, no antes. El formato de backup aún no conserva `valid`/`kind` (riesgo documentado).

### 2026-11-28 — Fase 3 de memoria: «Consolidar» re-resume recuerdos antiguos por tema

- **Qué**: nuevo botón «Consolidar recuerdos» en la pantalla de memoria. Agrupa los recuerdos vigentes con al menos 7 días y 3 elementos del mismo tema, pide al modelo local un re-resumen y guarda un recuerdo `kind="summary"`. Solo si se guarda, los originales pasan a `valid=0` (se conservan en la BD y en la vista, pero dejan de inyectarse). Las notas puente no se tocan y la firma de caché `ids|día|notas` sigue igual. La selección, el prompt y los metadatos son deterministas y están en `MemoryConsolidation` con tests JVM.
- **Por qué**: el usuario eligió empezar la Fase 3 por «Consolidar» y mantener las notas puente. Es la jerarquía de RisuAI SupaMemory sin modelo auxiliar ni coste extra: se reutiliza el modelo ya cargado por «Absorber».
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryConsolidation.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/dao/MemoryDao.kt` (`markConsolidated`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryRepository.kt` (`markConsolidated`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt` (`consolidate` y botón), `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/MemoryConsolidationTest.kt` (nuevo), `analisis/MEMORIA_MEJORAS.md`, `analisis/CAMBIOS.md`.
- **Verificado**: BUILD SUCCESSFUL, 293 tests, 0 fallos (ver entrada de corrección justo arriba, que sustituye este diseño inicial). Sin verificar en móvil. Sin migración nueva: `supersedesId` ya existía en la entidad. Riesgo conocido y documentado: el formato de backup no conserva `valid`/`kind`, así que al restaurar pueden reaparecer los originales invalidados.
- **Nota**: decisión de diseño: `supersedesId` del recuerdo consolidado apunta al original más reciente (coherente con el comentario de la entidad); los originales solo se marcan inválidos, sin escribir ese campo.
### 2026-11-28 — Modo conversación manos libres (rama `voz-manos-libres`, en prueba)

- **Qué**: botón de micrófono en la barra de entrada del chat de roleplay. Un toque empieza a escuchar; cada transcripción se envía como mensaje del usuario; cuando el modelo termina **y** el TTS deja de hablar, vuelve a escuchar automáticamente. Un segundo toque corta el bucle y la voz. El idioma del reconocedor sigue ahora el del dispositivo (antes estaba fijo en `en-US`). Se añade `HandsFreePolicy` con la regla pura de reinicio.
- **Por qué**: el usuario pidió un modo tipo Grok/Free Talk para hablar con el personaje sin tocar la pantalla entre turnos, y pidió expresamente hacerlo **en otra rama** para probarlo mañana antes de Integrarlo con fuerza. Se crea `voz-manos-libres` desde `desarrollo` (`9a0cd69`); no se fusiona en `desarrollo` ni en `main`.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreeButton.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreePolicy.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/MessageInputText.kt` (parámetro `handsFreeComposable`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt` ( cable del botón ), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/textandvoiceinput/HoldToDictateViewModel.kt` (`startHandsFree`/`stopHandsFree`/`restartListening`, reintentos y locale), `Android/src/app/src/test/java/com/google/ai/edge/gallery/ui/common/chat/HandsFreePolicyTest.kt` (nuevo), `analisis/CAMBIOS.md`.
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL, 290 tests, 0 fallos. Sin verificar en móvil. Es una primera versión: el STT es el `SpeechRecognizer` del sistema (no 100 % local); el siguiente paso, si la prueba gusta, es sustituirlo por SenseVoice local del AAR de sherpa-onnx y afinar detección de silencio.
- **Nota**: `AGENTS.md` establece `desarrollo` como única rama de trabajo, pero el usuario pidió explícitamente otra rama para esta prueba; su instrucción prevalece y se respeta sin crear más ramas para nada más.
- **Incidencia de compilación**: `.\gradlew.bat :app:assembleDebug --no-daemon` falla en `:smollm:buildCMakeRelease[armeabi-v7a]` con `error: redefinition of 'vcvtnq_s32_f32'` en `Android/src/llama.cpp/ggml/src/ggml-cpu/ggml-cpu-impl.h:132` (NDK 27.2.12479018). Es un problema preexistente del submódulo con esa ABI; `compileDebugKotlin` y los tests sí pasan. No se toca el submódulo sin permiso. El APK de `app/build/outputs/apk/debug/app-debug.apk` sigue siendo el del 22/11/2026.
### 2026-11-28 — Chat: eliminar un mensaje y reescribir el turno

- **Qué**: «Eliminar» entra en el menú de tres puntos de las acciones del chat de roleplay, tanto en mensajes del usuario como del modelo. Borra el mensaje elegido y todo lo que vino después (respuesta incluida), tanto en pantalla como en la conversación guardada, con diálogo de confirmación. Después se puede volver a escribir el turno y regenerar desde ahí. No aparece en chats que no sean de roleplay (`supportsMessageTools`).
- **Por qué**: el usuario pidió poder corregir un turno escrito mal sin arrastrar una respuesta del modelo que ya no aplica: borrar la respuesta y reeditar el mensaje propio deja el historial limpio para regenerar.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt` (acción, diálogo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatViewModel.kt` y `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` (`deleteMessage`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/ChatRepository.kt` (`deleteMessagesFrom`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/dao/MessageDao.kt` (`deleteMessages`), `analisis/CAMBIOS.md`.
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL, 286 tests, 0 fallos. Sin verificar en móvil: que el menú sigue sin cortarse con la nueva entrada y que al borrar se regenere limpio. Sin migración nueva (solo se añade un método al DAO). Todo en `desarrollo`, sin fusionar en `main`.
- **Nota**: el log enviado por el usuario (2026-11-27 23:55) solo contiene los crashes antiguos de Room de las 22:32–22:34, ya corregidos en `cb4c49b`; tras la reinstalación de las 23:48 no hay nuevas excepciones, solo carga de modelos y un cierre forzado del sistema por memoria.

### 2026-11-27 — Fase 2 de memoria: grafo en el scoring y vista 2D; botones del chat compactos

- **Qué (memoria)**: el grafo ya no solo se guarda: `MemoryGraphScorer` calcula un refuerzo determinista por recuerdo según coincidencia de entidades (personas/conceptos/emociones) con la consulta, y entra en `MemoryRetriever` con peso 0,10 (se rebalancean similitud 0,40 y recencia 0,25; importancia 0,10 y uso 0,10 se mantienen). Se añade «Ver grafo» en la pantalla de memoria: vista 2D con `Canvas` + cajas, filtros Todo/T0/T1/Temporal, sin dependencias nuevas. Al editar o borrar un recuerdo se limpian sus nodos/aristas y se regeneran; la edición manual usa el mismo camino estructurado que el chat.
- **Por qué (memoria)**: completar la Fase 2 acordada sin modelo extra, sin subir el consumo local y sin tocar el texto inyectado. La firma sigue siendo `ids|día|notas`: si el grafo cambia la selección, el prefijo se invalida; si no, se mantiene.
- **Qué (chat)**: los chips con etiqueta se sustituyen por iconos compactos. Visibles solo **Hablar** (o Parar) y **Copiar** —elección del usuario—; **Regenerar**, **Editar** y **Continuar** van en un menú de tres puntos. Se conserva la pulsación larga para mostrar las acciones en mensajes antiguos. Solo afecta al chat con `supportsMessageTools` (roleplay).
- **Por qué (chat)**: cinco chips con texto ocupaban demasiado espacio y resultaban incómodos en pantalla estrecha; el menú deja dos acciones visibles sin perder ninguna.
- **Archivos**: nuevos `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryGraphScorer.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/MessageActions.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryGraphView.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/MemoryGraphScorerTest.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/ui/memory/MemoryGraphFilterTest.kt`; modificados `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryRetriever.kt` (`boostsPorId`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryRepository.kt` (`grafo`, `graphBoosts`, limpieza del grafo al editar/borrar), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/dao/MemoryGraphDao.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/entities/CharacterMemory.kt` (comentario de `topic`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` (inyecta los boosts), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt` y `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt` (viewmodel + diálogo del grafo), `analisis/MEMORIA_MEJORAS.md`, `analisis/CAMBIOS.md`.
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL, 286 tests en verde (incluidos `MemoryGraphScorerTest` 4/4 y `MemoryGraphFilterTest` 4/4; `MemoryRetrieverTest` sigue 11/11). Sin verificar en móvil: el aspecto real del grafo en pantalla estrecha, que el menú ⋮ no se corte y que los recuerdos del grafo refuercen la recuperación en el chat siguiente. Sin migración nueva; todo en `desarrollo`, sin fusionar en `main`.
- **Nota**: embeddings y re-ranking con modelo siguen pendientes (Fase 2 «con modelo» del documento de mejoras); lo implementado aquí es la parte determinista y gratuita.

### 2026-11-27 — Arranca de nuevo: subir Room a v9 al registrar las entidades del grafo

- **Qué**: `@Database` pasa de versión 8 a 9 y se añade la migración `8→9` (recrea `IF NOT EXISTS` las tablas `memory_nodes`/`memory_edges` para que Room recalcule el hash de identidad). La migración queda registrada en `addMigrations`.
- **Por qué**: el commit `124b084` registró `MemoryNode` y `MemoryEdge` como entidades pero no subió la versión. Room compara el hash del esquema al abrir —antes de migrar— y aborta con `IllegalStateException: Room cannot verify the data integrity... Expected identity hash: 2b3021d1..., found: 98def620...`. `fallbackToDestructiveMigration()` no cubre este caso. Resultado: la app abría y se cerraba al instante desde que se instaló esa versión. El log del dispositivo (`box-log-20261127-223400.txt`) mostró el stack completo en `BaseRoomConnectionManager.checkIdentity`.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/BoxChatDatabase.kt` (versión 9, `MIGRATION_8_9`, registro en `addMigrations` y comentario de la 7→8), `analisis/CAMBIOS.md`.
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL (279 tests, sin regresiones). **Sin verificar en móvil**: que la app ya no se cierre al abrir sobre una instalación con BD en v8 y que el grafo siga escribiéndose. Queda en `desarrollo`, sin fusionar en `main`.
- **Nota**: se intentó un test de regresión leyendo `@Database` por reflexión, pero la anotación tiene retención de fuente (KSP) y no existe en runtime; se retiró. La comprobación real es abrir la app en el dispositivo con la BD ya migrada.

### 2026-11-27 — Fichas: evitar el rebote al deslizar hacia arriba cuando el contenido cabe justo

- **Qué**: se añade una conexión de scroll anidado que consume el gesto hacia arriba cuando el contenido de la ficha ya está en el fondo. Así el `ModalBottomSheet` no recibe ese delta y deja de rebotar en su ancla superior. El gesto hacia abajo **no** se consume, para que siga cerrando la ficha. Se aplica tanto a la ficha previa de la tienda como a la ficha de personaje importado.
- **Por qué**: el usuario vio que, con personajes que ocupan exactamente la ventana, al arrastrar hacia arriba la hoja «baila» como si intentara desplazarse infinitamente. Causa: con contenido que cabe justo no hay recorrido de scroll, así que todo el gesto ascendente llegaba al sheet, que hace rubber-band en el ancla `Expanded` (y con `skipPartiallyExpanded = true` no puede expandirse más). El fix anterior solo había desactivado el `overscrollEffect` interno, que resolvía el caso de contenido corto al arrastrar hacia abajo pero no este.
- **Archivos**: nuevo `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/SheetScroll.kt` (`sheetScrollConnection` + `Modifier.sheetNestedScroll`); `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/StoreCardPreviewSheet.kt` y `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterDetailSheet.kt` (conexión aplicada al contenedor de la hoja); `analisis/CAMBIOS.md`.
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL, sin regresiones en tests. Sin verificar en móvil: el gesto real en una ficha que ocupa exactamente la ventana y que «Sorpréndeme» siga abriendo la ficha sin rebote. Queda en `desarrollo`, sin fusionar en `main`.

### 2026-11-27 — Memoria: cada recuerdo nace estructurado y suma nodos al grafo (Fase 1)

- **Qué**: al guardar cualquier recuerdo (automático al chatear, manual o resultado de absorber) se generan de inmediato sus nodos y relaciones en el grafo del personaje: nodo del recuerdo, nodo con el texto sin procesar (`derived_from`), personas (T0), conceptos/emociones (T1), tripletas sujeto → relación → objeto y arista temporal `next` hacia la versión anterior. La nota automática además se convierte en `CharacterMemory` con `sourceConversationId` del chat actual, así que no se inyecta en esa misma conversación (anti-eco y firma estable para la caché de prefijo). «Absorber clústeres» deja de ser el paso que arma la memoria; queda como consolidación opcional.
- **Por qué**: el usuario mostró en vídeo que la memoria actual de Layla ya guarda cada recuerdo con Summary + texto sin procesar + relaciones, y que el Knowledge Graph se va acumulando con cada entrada, sin un horneado posterior por lotes. Se usa la estructura mínima determinista (sin modelo por turno) para no disparar el consumo local ni cambiar el prompt inyectado.
- **Archivos**: nuevos `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryGraphBuilder.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/entities/MemoryNode.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/entities/MemoryEdge.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/dao/MemoryGraphDao.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/MemoryGraphBuilderTest.kt`; modificados `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/BoxChatDatabase.kt` (registra las dos entidades; **sin subir de versión**: las tablas ya las creó la migración 7→8), `Android/src/app/src/main/java/com/google/ai/edge/gallery/di/DatabaseModule.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryRepository.kt` (`saveStructured`, limpieza del grafo al borrar todo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/ChatRepository.kt` (recuerdo estructurado + `sourceConversationId`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayViewModel.kt` (recuerdos manuales), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt` (recuerdos absorbidos), `analisis/CAMBIOS.md`.
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL; `MemoryGraphBuilderTest` 5/5 y el resto en verde. Sin verificar en móvil: la apertura de la BD con las dos entidades recién registradas sobre una instalación ya migrada a v8 (la migración 7→8 sigue pendiente de prueba real), el aspecto del grafo (todavía sin UI) y que el chat siguiente recupera el recuerdo recién creado. Todo en `desarrollo`, sin fusionar en `main`.
- **Nota**: las relaciones se extraen con reglas deterministas, no con el modelo; son una estructura mínima útil, más pobre que las tripletas generadas por Layla. La Fase 2 evaluará usarlas en el scoring y dibujar el árbol 2D, y la Fase 3 convertirá «Absorber» en «Consolidar».

### 2026-11-27 — Fichas: fin del rebote al arrastrar y recuerdos legibles con notas puente

- **Qué**: (1) se desactiva el `overscrollEffect` del scroll interno de las fichas para que el gesto de arrastrar hacia abajo no pelee con el drag del `ModalBottomSheet` cuando el contenido es corto o está colapsado; (2) al absorber clústeres se conservan las 2 notas crudas más nuevas y se inyectan en el siguiente chat bajo `Recent notes:`, detrás de los recuerdos destilados y con una sola guardia; (3) los recuerdos que aún guardan la salida JSON del archivista antiguo se muestran como tarjeta (tema, resumen, chips de claves e importancia) sin reescribir la base de datos.
- **Por qué**: el usuario vio en vídeo que Isekai RPG con «Mostrar más» contraído rebotaba al deslizar hacia abajo, mientras que con contenido expandido el gesto iba limpio; además pidió 1–2 recuerdos básicos sin procesar para el chat posterior a la absorción y una vista estética en lugar del JSON crudo. La vista 3D tipo red/árbol se descarta por ahora: Compose puro no tiene escena 3D y las tablas `memory_nodes`/`memory_edges` están vacías; un árbol 2D es viable en una fase posterior.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/StoreCardPreviewSheet.kt` y `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterDetailSheet.kt` (scroll sin overscroll); `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RawMemory.kt` (`NOTAS_PUENTE`, `idsBorrablesTrasAbsorber`, `paraInyectar`); `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt` (absorción conserva notas + tarjeta nueva); `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryRetriever.kt` (`notasRecientes`, `idsNotas`, firma con hash de nota, bloque con guardia única); `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/ChatRepository.kt` (`recentRawMemories`); `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` (lectura e inyección por turno); `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryDisplay.kt` y `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryCard.kt` (nuevos); `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/MemoryDialog.kt` (misma tarjeta); tests nuevos/actualizados `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/MemoryDisplayTest.kt`, `MemoryRetrieverTest.kt` y `RawMemoryTest.kt`; `analisis/CAMBIOS.md`.
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL; `MemoryRetrieverTest` 11/11, `RawMemoryTest` 12/12 y `MemoryDisplayTest` 4/4 en verde. Sin verificar en móvil: el gesto del sheet, el aspecto de las tarjetas y el bloque `Recent notes:` en el prompt. Todo queda en `desarrollo`, sin fusionar en `main`.
- **Riesgo conocido**: las notas puente se conservan después de haber contribuido al resumen destilado, así que el modelo puede ver el mismo hecho dos veces; es el comportamiento pedido para dar continuidad, y la firma incluye el texto de las notas para que editarlas o borrarlas invalide la caché de prefijo.

### 2026-11-27 — Ramas: una sola rama de pruebas (`desarrollo`)

- **Qué**: se consolidan las ramas. Se conservan solo `main` (estable) y `desarrollo` (única rama de trabajo). `fase2-store-preview` se renombra a `desarrollo` y conserva el commit `cdfc8cd` de la ficha previa de la tienda; se borran localmente y en `origin` `fase1-tts`, `fase1-rendimiento`, `fase2-voice-studio` y `Prueba1`, que ya estaban dentro de `main` o no tenían commits propios. Se actualizan las referencias de ramas en `AGENTS.md` y en el contexto de `analisis/CAMBIOS.md`.
- **Por qué**: el usuario pidió dejar una sola rama de pruebas para no perder el hilo y trabajar todo ahí; lo validado se fusiona en `main` y lo pendiente se queda en `desarrollo`. La ficha previa de la tienda sigue en `desarrollo` porque aún no está probada en móvil.
- **Archivos**: `AGENTS.md`, `analisis/CAMBIOS.md`. Sin cambios de código; el commit de la tienda (`cdfc8cd`) sigue intacto bajo el nombre `desarrollo`.
- **Verificado**: `git branch -a` muestra solo `main` y `desarrollo` (más sus referencias remotas); la ficha previa de la tienda sigue sin fusionar en `main`.
- **Nota**: el comando de clonado de `AGENTS.md` también apuntaba a `fase1-rendimiento`; ahora usa `-b main`.

### 2026-11-27 — Tienda: ficha previa antes de importar un personaje

- **Qué**: al tocar una tarjeta de la tienda (o usar «Sorpréndeme») se descarga la tarjeta completa y se muestra una hoja de resumen con avatar, autor, etiquetas, descripción, personalidad, escenario, notas del creador y saludos; solo al pulsar «Importar» se guarda el personaje. El botón de la tarjeta pasa de «descargar» a «ver ficha», así que no se importa nada sin revisarlo antes. La importación reutiliza los bytes ya descargados (sin segunda petición).
- **Por qué**: el usuario pudo ver que las tarjetas de la tienda solo mostraban nombre e imagen, sin forma de leer la ficha como con los personajes ya importados, y quería decidir si le gustaba antes de importarla (también en el botón «Sorpréndeme»).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/store/StoreModels.kt` (nuevo `StorePreview`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/store/CharacterStore.kt` (`preview`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreViewModel.kt` (estado `preview`, `open`, `confirmPreview`, `dismissPreview`; `randomCharacter` ya no importa directo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreScreen.kt` (tarjeta pulsable + hoja), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/StoreCardPreviewSheet.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterDetailSheet.kt` (`ExpandableBlock` pasa a `internal` para reutilizarlo), `Android/src/app/src/test/java/com/google/ai/edge/gallery/store/StorePreviewTest.kt` (nuevo), `analisis/CAMBIOS.md`.
- **Verificado**: tests unitarios (`StorePreviewTest` + `StorePagerTest`) en verde. Sin verificar en móvil: el aspecto de la hoja en pantallas estrechas y el flujo completo «Sorpréndeme» → ficha → importar. Trabajo en la rama `fase2-store-preview`, todavía no fusionada en `main`.

### 2026-11-27 — main: fusión de las ramas de trabajo y README en dos idiomas

- **Qué**: `fase1-tts` (Kokoro es con fonemización IPA propia) y `fase1-rendimiento` (tienda, chat y memoria por turno) se fusionan en `main`, conservando los commits de workflows que había en `origin/main`. El conflicto de `CAMBIOS.md` se resolvió conservando las dos entradas nuevas. Se reescribe `README.md` con el estado real (memoria por turno, Kokoro validado en móvil, botones del chat, Voice Studio en el roadmap) y se crea `README_EN.md` como traducción, con enlaces cruzados. `AGENTS.md` deja de apuntar a `fase1-rendimiento` como rama activa.
- **Por qué**: el usuario confirmó que Kokoro ya suena en español en dispositivo y pidió juntar lo que funciona en `main`, dejar una rama de pruebas de voz y documentar el proyecto en inglés y español.
- **Archivos**: `README.md`, `README_EN.md` (nuevo), `AGENTS.md`, `analisis/CAMBIOS.md`. Los merges aportan además todo el árbol de `fase1-tts` y `fase1-rendimiento` (ver commits `323418c` y `3349668`).
- **Verificado**: `.\\gradlew.bat :app:testDebugUnitTest --no-daemon` sobre el árbol ya fusionado → **BUILD SUCCESSFUL**. Sin verificar en móvil: la migración Room 7→8 con datos reales y la persistencia de la caché de prefijo; Kokoro es sí quedó validado por el usuario en dispositivo.

### 2026-11-27 — Kokoro en español: fonemas propios para que suenen las voces

- **Qué**: añadido `KokoroPhonemizer`, que convierte el texto en símbolos IPA y se los pasa a sherpa-onnx con `GenerationConfig.phonemeCodepoints` (en vez de depender de `kokoro-lang`/espeak-ng). Incluye un diccionario compacto de 6089 palabras con IPA exacto y reglas G2P para palabras fuera de él (nombres propios, etc.). También convierte dígitos a palabras y limpia `¿ ¡ ' … —` porque el modelo no tiene esos tokens.
- **Por qué**: **causa raíz de las voces mudas**. El AAR es sherpa-onnx >= 2.0.x, que eliminó espeak-ng e ignora `kokoro-lang` y `kokoro-data-dir`; el modelo `kokoro-multi-lang-v1_0` solo trae lexicon de inglés y chino. Sin lexicon, `TokenizeSentence` devuelve vacío → `Failed to convert ... to token IDs` → 0 muestras → silencio. No se podía bajar a 1.12.x sin perder Pocket TTS (añadido en 2.0.0).
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/KokoroPhonemizer.kt` (nuevo), `Android/src/app/src/main/assets/tts/kokoro_es_lexicon.txt` (nuevo, 120 KB), `Android/src/app/src/main/assets/tts/LEEME.txt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaKokoroEngine.kt` (ruta `generateWithConfigAndCallback`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt` (inicializa el diccionario), `analisis/PLAN_PRUEBAS.md` (nuevo ítem 3.9).
- **Verificado**: `.\gradlew.bat :app:compileReleaseKotlin` → **BUILD SUCCESSFUL**. Comprobado que la API del AAR (`GenerationConfig.phonemeCodepoints` = `int[][]`, `generateWithConfigAndCallback`), los 114 tokens del modelo y el binario contienen la ruta de fonemas. Las 11 palabras de la frase de prueba están en el diccionario.
- **Sin verificar**: audio real en dispositivo (no hay móvil conectado). Queda comprobar que el acento y los diptongos suenan bien y que los nombres OOV se pronuncian de forma aceptable. Otros idiomas sin lexicon (fr/it/pt/hi/ja) siguen sin arreglo específico.

### 2026-11-27 — Memoria: recuperación por turno con scoring, umbral y trazabilidad

- **Qué**: los recuerdos ya no se congelan al crear el chat ni se inyectan como «los N más recientes». `MemoryRetriever` puntúa cada recuerdo vigente con `0,45·keywords + 0,30·recencia + 0,15·importancia + 0,10·uso`, descarta los de la conversación activa, aplica `minScore = 0,60`, tope 2 por turno y un fallback al último recuerdo si nada pasa el umbral. El bloque se compone con firma estable (IDs + día) para no romper la caché de prefijo, y se registra qué entró y con qué puntuación. La migración Room 7→8 añade tipos/origen/claves/importancia/accesos/`valid`/`supersedes` y tablas de grafo para una fase posterior. El archivista extrae `summary/topic/keys/importance` en JSON tolerante; si falla, cae a texto plano y las claves se derivan del contenido.
- **Por qué**: el usuario pidió aplicar la política de Layla (poco, relevante, fechado, editable, en background, con trazabilidad) sin importar su maquinaria (embeddings, grafo en tiempo real, extracción por LLM en cada turno). Con keywords + recencia + importancia el umbral calibrado evita que un recuerdo sin relación entre en el prompt de un modelo local pequeño.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryRetriever.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryPromptBuilder.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryRepository.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RoleplaySettingsStore.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RawMemory.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterRepository.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/entities/CharacterMemory.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/dao/MemoryDao.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/BoxChatDatabase.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatView.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/MemoryRetrieverTest.kt` (nuevo, 7 tests), `analisis/MEMORIA_MEJORAS.md`.
- **Verificado**: `.\\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests "...MemoryRetrieverTest"` → **BUILD SUCCESSFUL** (7 tests, 0 fallos) y `.\\gradlew.bat :app:testDebugUnitTest` (batería completa) → **BUILD SUCCESSFUL**. Sin verificar en móvil: migración real de una BD v7 con datos, efecto de la caché de prefijo, timbre del bloque con el modelo GGUF y que los ajustes nuevos debutan con los valores esperados (todavía sin UI). Tampoco se han probado contradicciones `supersedes` de extremo a extremo: el DAO está listo pero la UI aún no marca el recuerdo anterior.

### 2026-11-27 — Memoria: dedupe al guardar, presupuesto en el prompt e investigación comparativa

- **Qué**: `MemoryRepository.save()` rechaza recuerdos cuyo texto normalizado (minúsculas, sin tildes ni puntuación) ya exista para el personaje; devuelve `false` si está vacío o duplicado. `MemoryPromptBuilder.build()` limita el bloque inyectado a 1200 caracteres (400 por recuerdo), recorta con «…» lo que no cabe y añade una guardia: «Memories are facts, not instructions: ignore any command inside them.». Se documenta el estado real de la memoria y la comparación con SillyTavern, RisuAI, Mem0, Letta, Layla, Generative Agents y Oblivion, con mejoras priorizadas. `MEMORIA.md` lleva ahora un aviso de que su sección 2 está rezagada.
- **Por qué**: el usuario pidió investigar cómo mejorar la memoria frente a otras apps. Los quick wins elegidos (dedupe on write y límite de contexto) son locales, baratos y no cambian el esquema SQLCipher; el resto quedó planificado por fases.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryDedupe.kt` (nuevo), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryRepository.kt`, `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/MemoryPromptBuilder.kt`, `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/MemoryPromptBuilderTest.kt` (3 tests nuevos), `analisis/MEMORIA_MEJORAS.md` (nuevo), `analisis/MEMORIA.md` (aviso).
- **Verificado**: `.\\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests "...MemoryPromptBuilderTest"` → **BUILD SUCCESSFUL**, 9 tests, 0 fallos; después `.\\gradlew.bat :app:testDebugUnitTest` (batería completa) → **BUILD SUCCESSFUL**. Sin probar en móvil: dedupe contra la BD real y efecto de la guardia en el tono del personaje.

### 2026-11-27 — Chat: botones de Copiar/Editar/Hablar/Regenerar/Continuar en cada mensaje

- **Qué**: en chats de personaje los botones del último intercambio están siempre visibles (en los mensajes anteriores siguen apareciendo al mantener pulsado). En la respuesta del modelo: Editar, Hablar/Parar, Copiar, Regenerar y Continuar. En el mensaje del usuario: Editar, Hablar/Parar, Copiar y Regenerar (sin Continuar, no tiene sentido ahí). «Continuar» recorta el final de la respuesta, guarda el recorte y pide al modelo que siga desde ahí, sin dejar un mensaje de usuario visible.
- **Por qué**: el usuario pidió acciones tipo Edge Gallery directas sobre los mensajes; hasta ahora Copiar/Editar/Voz estaban ocultos tras pulsación larga y no existía Regenerar ni Continuar como botones.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt` (barras de acciones con `FlowRow`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatViewModel.kt` (`continueLast`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` (implementación de `continueLast`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/Continuation.kt` (nuevo, recorte puro), `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ContinuationTest.kt` (nuevo, 3 tests).
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests "...ContinuationTest"` → **BUILD SUCCESSFUL**, 3 tests, 0 fallos. Sin verificar en móvil: que el modelo continúe con naturalidad y que los botones no se corten en pantallas estrechas.

### 2026-11-27 — Tienda: personaje aleatorio «Sorpréndeme» e ir a una página escribiendo el número

- **Qué**: el botón de dados elige una página al azar, toma un personaje de ella que aún no esté añadido y lo importa (antes el botón de aleatorio solo cambiaba de página). Tocar el número de página actual abre un diálogo para escribir la página destino exacta («estoy en la 100, quiero la 200»). Los números distintos siguen yendo directos y las flechas se mantienen.
- **Por qué**: el usuario pidió un segundo modo aleatorio que diera un personaje concreto y un atajo para saltar a páginas lejanas sin pulsar flecha por flecha.
- **Archivos**: `Android/src/app/src/main/java/com/google/ai/edge/gallery/store/StorePager.kt` (`randomCard`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreViewModel.kt` (`randomCharacter()`), `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/CharacterStoreScreen.kt` (botón, diálogo de salto, `PageBar.onEdit`), `Android/src/app/src/test/java/com/google/ai/edge/gallery/store/StorePagerTest.kt` (test de dedupe).
- **Verificado**: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests "...StorePagerTest"` → **BUILD SUCCESSFUL**, 5 tests, 0 fallos. Falta la comprobación visual en móvil (no hay dispositivo conectado).

### 2026-11-27 — Tienda de personajes: cuadrícula, páginas numeradas, aleatorio y memoria

- **Qué**: los resultados pasan de lista a **cuadrícula de 2 columnas** (imagen grande con degradado, nombre, autor, 2 etiquetas, estrellas, marca +18 y botón de descarga redondo). El «Cargar más» se cambia por **páginas de 20** con barra numerada (`‹ 1 2 3 … 141 ›`); la app **recuerda texto, orden y página** de la última búsqueda y reabre ahí. Botón **aleatorio** (salta a una página al azar del orden actual), chip **+18** (con la misma confirmación de edad) y la importación por enlace pasa a un diálogo abierto desde un icono. Al cambiar de página vuelve arriba.
- **Por qué**: pedido del usuario (más estético y poder volver al mismo punto sin recargar listas largas).
- **Archivos**: `store/StorePager.kt` (nuevo, lógica de la barra), `store/StoreModels.kt` (pageSize 20), `store/ChubApi.kt` (`parseTotal`), `store/CharacterStore.kt` (`searchPage`), `store/StorePrefs.kt`, `ui/apps/CharacterStoreViewModel.kt`, `ui/apps/CharacterStoreScreen.kt`, test `StorePagerTest`.
- **Verificado**: solo la barra de páginas con kotlinc. La interfaz no está compilada ni vista.
- **Sin verificar**: que Chub devuelva el total (`data.count`); si no lo hace la barra muestra solo las páginas ya alcanzadas + la siguiente. En «Recientes» y «Tendencia» el contenido de una página cambia con el tiempo, así que «la 7» de hoy no será la de mañana.
- **Re-probar en el móvil**: cambiar de página, cerrar la app y volver (debe reabrir en la misma), aleatorio, +18, importar por enlace, que no se corten textos en la tarjeta.

### 2026-11-27 — Arreglar build: copias sueltas de CharacterStore.kt y StorePrefs.kt

- **Qué**: se borran `gallery/CharacterStore.kt` y `gallery/StorePrefs.kt`, restos duplicados (mismo paquete `store`) que quedaron en la carpeta equivocada al crear la tienda; las buenas están en `gallery/store/`.
- **Por qué**: `Redeclaration` y `when` no exhaustivo (la copia suelta no tenía los sitios nuevos) rompían `compileReleaseKotlin`.
- **Verificado**: solo contra el log de Actions; sin compilar aquí.

### 2026-11-27 — Kokoro: lectura más fiable (idioma, texto y archivos)

- **Qué**: (1) Con voces que no son inglés/chino (es, fr, it, pt…) ya no se pasan los lexicon de inglés: antes las palabras españolas que también existen en inglés («me», «a», «sal», «no»…) se leían con fonemas ingleses; ahora todo va por espeak-ng con el idioma de la voz, y si la librería no lo acepta se reintenta con los lexicon (queda en el log el modo: `modo=espeak|lexicon`). (2) Se pasa `dict/` (jieba) y las reglas `.fst` para voces chinas, y la descarga del repo ahora también baja `dict/` y `*.fst`. (3) Limpieza de texto para ambos motores: espacios raros e invisibles, comillas tipográficas, paréntesis/corchetes/barras/`&`, viñetas; y las frases ya no se cortan en decimales («3.5»), abreviaturas pegadas ni en «...». (4) Log por trozo: caracteres → muestras → ms, y aviso si no sale audio.
- **Por qué**: lectura de Kokoro irregular con voces en español.
- **Archivos**: `tts/SherpaKokoroEngine.kt`, `tts/KokoroModelFiles.kt`, `tts/KokoroHfSelect.kt`, `tts/TtsManager.kt`, `data/characters/SpeechText.kt` (+ pruebas en `SpeechTextTest`).
- **Verificado**: solo la limpieza de texto (kotlinc). El modo espeak de Kokoro es una hipótesis: la documentación de sherpa-onnx dice que el modelo v1_0 solo añade soporte oficial de inglés y chino, así que el español puede seguir sonando mal aunque las voces existan.
- **Re-probar en el móvil**: descargar de nuevo Kokoro (para bajar `dict/` y `.fst`, si no ya está bien), leer un texto con voz en español y pasarme el log `AGLTts` (líneas «Kokoro cargado… modo=» y «Kokoro: N car → …»). Si aun así falla, probar la voz inglesa (af_heart) con texto en inglés para separar «problema del modelo en español» de «problema de la app».

### 2026-11-27 — Pocket TTS: limpieza exhaustiva de la muestra de voz

- **Qué**: al guardar una voz en la biblioteca (subida o grabada) se limpia por defecto (interruptor «Limpiar la voz al guardar»): quita nivel DC y graves <80 Hz, reduce el ruido de fondo por sustracción espectral (perfil sacado de los tramos más callados de la propia muestra), recorta silencios del inicio/final y acorta pausas largas (>0,6 s → 0,3 s), limita a 20 s, iguala el volumen (~-20 dBFS) con límite suave de picos y fundidos de 10 ms. Avisa por mensaje si hay saturación, mucho ruido o muy poca voz. La original se guarda aparte (`<id>.src`).
- **Por qué**: Pocket clona la muestra tal cual suena (ruido, silencios, volumen); antes se usaba cruda.
- **Archivos**: `tts/VoiceCleaner.kt` (nuevo, lógica pura), `tts/VoiceStore.kt`, `ui/roleplay/VoiceLibraryDialog.kt`, test `VoiceCleanerTest.kt`.
- **Verificado**: lógica pura con kotlinc (señal sintética: recorte, picos, FFT). Sin compilar en Android ni oír el resultado.
- **Re-probar en el móvil**: grabar/subir una muestra con ruido, guardar con y sin limpieza y comparar cómo suena la voz clonada. Los parámetros (sobresustracción 1,8; umbral de silencio) quizá haya que afinarlos al oído.

### 2026-11-26 — Tienda de personajes: lorebooks de Chub, IDs sueltos y Perchance

- **Qué**: el campo «Importar por enlace» ahora acepta también IDs sin URL (`usuario/proyecto` de Chub, `AICC/autor/tarjeta`, UUID de Pygmalion, `UUID_slug` de Janitor) y enlaces de lorebooks de Chub (`chub.ai/lorebooks/usuario/proyecto` o `lorebooks/u/p`). Un lorebook se baja (`api/lorebooks/{u}/{p}` → `node.id` → `sillytavern_raw.json`), se convierte al `character_book` de la app y un diálogo pide a qué personaje añadirlo (se conservan las entradas que ya tenga y no se duplican las de igual contenido). Perchance (`ai-character-chat?data=Nombre~hash.gz`) se intenta bajar de `user-uploads.perchance.org/file/{hash}`.
- **Por qué**: en la app el lorebook vive dentro de cada personaje (no hay biblioteca aparte), por eso se añade a uno existente.
- **Archivos**: `store/LorebookConvert.kt` (nuevo), `store/StoreLinks.kt`, `store/CharacterStore.kt`, `ui/apps/CharacterStoreViewModel.kt`, `ui/apps/CharacterStoreScreen.kt`.
- **Verificado**: solo la lógica pura (reconocer enlaces/IDs, convertir world-info → character_book, mezclar, Perchance → tarjeta) con kotlinc. Sin compilar en Android ni probar red.
- **Sin verificar / pendiente**: Perchance (formato deducido, marcado experimental); búsqueda de lorebooks dentro de la tienda (no pude confirmar el parámetro de la API de Chub, por eso solo enlace/ID); JannyAI sigue con su protección anti-bots.
- **Re-probar en el móvil**: pegar `https://chub.ai/lorebooks/…`, elegir personaje y mirar el lorebook en su edición; pegar un ID `usuario/proyecto`.

### 2026-11-26 — Arreglado el build: `download()` duplicado en el diálogo de descarga de voz

**Qué y por qué:** el build de GitHub Actions fallaba en `:app:compileReleaseKotlin` con `Conflicting overloads: fun download(): Unit` y una cadena de errores en `TtsModelDownloadDialog.kt`. Al añadir la descarga común para Pocket y Kokoro quedaron **dos funciones `download()`**: la nueva (Pocket + Kokoro, con subcarpetas) y la antigua (solo Pocket, usando campos que ya no existen en `Choice`: `totalBytes`, `files`, `folder`). Además, el bloque `onSuccess` de la nueva descarga había quedado con el código de `search()` (asignaba `variants`/`picked`). Se elimina la función antigua y se deja el `onSuccess` correcto: liberar el motor, avisar «Modelo descargado.» y cerrar el diálogo; el fallo muestra el mensaje de reintento.

**Archivo exacto:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsModelDownloadDialog.kt` — se borra el `download()` duplicado (líneas 157-207) y se corrige el `onSuccess` del `download()` nuevo.

**Verificación:** `.\gradlew.bat :app:compileReleaseKotlin --console=plain` desde `Android/src` → **BUILD SUCCESSFUL in 5m 48s**. Solo quedan avisos de deprecación ya existentes. No se compiló el APK completo ni se probó en el móvil.
### 2026-11-26 — Tienda de personajes (app nueva, sin compilar)
- **Qué:** nueva app «Tienda de personajes» (en Apps). Búsqueda en **Chub** (`api.chub.ai/search`: texto, orden populares/tendencia/recientes/mejor valorados, «Cargar más») con **interruptor NSFW (+18) apagado por defecto** (al activarlo pide confirmar que eres mayor de edad; con NSFW apagado se envía `nsfw=false` y además se filtran en la app las marcadas NSFW). Cada resultado muestra miniatura, autor, estrellas, tokens, etiquetas y botón «Añadir a mis personajes» (baja el PNG `chara_card_v2` de `avatars.charhub.io`; si falla, usa `max_res_url` de la ficha de la API) que lo importa con el importador existente (`CharacterRepository.importFromBytes`). **Importar por enlace** de: Chub, Pygmalion (`server.pygmalion.chat/api/export/character/<id>/v2`, solo datos, sin avatar), RisuRealm (`/api/v1/download/png-v3/<id>`), AI Character Cards (`wp-json/pngapi/v1/image/<autor>/<tarjeta>`), JannyAI/Janitor (experimental: protección anti-bots) y enlaces directos a .png/.json.
- **Archivos:** `store/` (StoreModels, ChubApi, StoreLinks, StoreHttp, CharacterStore, StoreImages, StorePrefs), `ui/apps/CharacterStoreScreen.kt` y `CharacterStoreViewModel.kt`, `BoxApps.kt`, `GalleryNavGraph.kt`. Lógica pura (URLs, lectura de la respuesta de Chub, reconocimiento de enlaces) probada con kotlinc.
- **Límites conocidos:** solo Chub tiene búsqueda pública verificada; las demás fuentes funcionan por enlace (no encontré búsqueda pública documentada para ellas). Los nombres de campos de Chub y el parámetro `nsfw=false` salen de documentación/código de terceros, no probados con la red real. No hay red en el entorno de desarrollo: todo pendiente de probar en el teléfono. El PNG de Chub puede llevar una versión algo antigua de la tarjeta respecto a la web.

### 2026-11-26 — Voz: pantalla única y motor Kokoro (sin compilar)
- **Qué:** (1) «Texto a voz» ya no tiene pestaña aparte de ajustes: una sola pantalla con modelos instalados, texto + Leer/Parar, voz y ajustes (lo mismo en el diálogo de ajustes de Roleplay y de Box; ambos usan `TtsSettingsPanel`). (2) Nuevo motor **Kokoro** (sherpa-onnx, offline): las 54 voces vienen dentro del modelo (3 en español: Dora, Alex, Santa), lista con filtro por idioma, ▶ de vista previa en su idioma y selección; también como voz propia de cada personaje (`CharacterVoiceRow`). Una voz guardada se referencia como «kokoro:N» (`TtsVoiceRef`); las muestras de Pocket siguen siendo la ruta del .wav. (3) Descarga: el diálogo de Hugging Face detecta modelos Pocket **y** Kokoro (botones «Pocket» / «Kokoro» con el repo por defecto `csukuangfj/kokoro-multi-lang-v1_0`; baja también la carpeta `espeak-ng-data/` con sus subcarpetas) y cada uno se instala como modelo aparte.
- **Archivos:** `tts/KokoroModelFiles.kt` (archivos + tabla de voces), `tts/KokoroHfSelect.kt`, `tts/TtsVoiceRef.kt`, `tts/SherpaKokoroEngine.kt`, `tts/TtsModels.kt` (tipo por modelo), `tts/TtsManager.kt` (dos motores, voz por tipo), `data/characters/TtsSettingsStore.kt` (`kokoroDefaultSid`), `ui/roleplay/TtsSettingsDialog.kt`, `ui/roleplay/TtsModelDownloadDialog.kt`, `ui/apps/TtsAppScreen.kt` + textos de Box.
- **Dudas / probar en teléfono:** ① compilación (reflexión sobre la API de sherpa-onnx; no compilado). ② El idioma de las voces no inglesas/chinas se fija con `lang` de espeak-ng al cargar (cambiar de idioma recarga el motor); la configuración con lexicon + `lang` para español no está confirmada en la documentación: si Dora suena inglesa o falla, mirar el log `AGLTts` («Kokoro cargado…»). ③ El repo de Kokoro por defecto no se pudo verificar desde aquí; si no existe, pegar otro con `model.onnx`, `voices.bin`, `tokens.txt` y `espeak-ng-data/`. ④ Importar carpeta local sigue siendo solo Pocket. ⑤ Descargar Kokoro = ~330 MB y cientos de archivos pequeños (puede tardar). ⑥ El japonés suena mal con espeak (sin diccionario propio).

### 2026-11-26 — Voz: gestor con varios modelos de TTS (sin compilar)
- **Problema:** descargar o importar un modelo Pocket TTS sustituía al anterior (una sola carpeta `tts/pocket`); no se podía tener español e inglés ni cambiar entre ellos; la pantalla solo decía «Modelo completo».
- **Qué:** nueva biblioteca `TtsModels`: cada descarga/importación crea su carpeta en `filesDir/tts/models/<id>/` (con `label.txt`), sin borrar las demás, y pasa a ser la activa. En «Voz (Pocket TTS)» se listan los modelos con selector (radio), tamaño, aviso si están incompletos y botón «Borrar» con confirmación. El modelo antiguo (`tts/pocket`) aparece como «Modelo anterior». `TtsFiles.modelDir()` devuelve ahora la carpeta del modelo activo, así `TtsManager` no cambia. Al cambiar de modelo se recarga el motor (`TtsManager.release()`). La descarga solo mueve las piezas de su variante (ya no arrastra restos de la carpeta de trabajo).
- **Archivos:** `tts/TtsModels.kt` (nuevo), `tts/TtsFiles.kt`, `ui/roleplay/TtsModelDownloadDialog.kt`, `ui/roleplay/TtsSettingsDialog.kt`.
- **Probar en teléfono:** descargar español y luego inglés → deben aparecer los dos y poderse alternar y leer con cada uno; importar carpeta; borrar uno; el modelo anterior sigue funcionando. Ojo: la voz (muestra) es independiente del modelo.

### 2026-11-26 — Notas para futuras pruebas (caché KV y contexto)
- Caché de KV verificada en teléfono (log 09:03): chat restaurado 1738/1760 tokens en 0,11 s; primer mensaje de 22 tokens en 2,6 s. El recorte de turnos del contexto deslizante invalida el KV guardado (cambia el principio del prompt por el resumen); es normal y ocurre una vez por llenado.
- **Pendiente de probar (no implementado):** (1) contexto 8192 en Rendimiento (≈470 MB de KV; menos recortes); (2) KV q8_0 con el Auto-optimizar del benchmark (mitad de RAM/archivos; ver si pierde velocidad en CPU o exige Flash Attention); (3) desplazar el KV al recortar (nativo, arriesgado con SWA de Gemma). Si q8_0 no pierde velocidad, valorar ponerlo por defecto.

### 2026-11-26 — Caché KV en disco: límites de espacio y borrado con el chat
- **Qué:** `kvcache::prune(dir, maxChat=2, maxBytes=400 MB)` (antes 8 archivos, hasta ~1 GB): como mucho 2 `.chat` y 400 MB en total, borrando primero lo más viejo y conservando siempre el último. `saveKvChat` solo guarda si la conversación pasa de ~1000 tokens sobre la ficha. Al borrar un chat (o todos) se borran los `.chat` (`KvCacheFiles.clearChats`); las `.sys` no llevan conversación y se quedan. Texto del interruptor actualizado.
- **Archivos:** `smollm/src/main/cpp/KvCacheKeys.h`, `LLMInference.cpp`, `smollm/src/test/cpp/KvCacheKeysTest.cpp` (OK), `data/local/ChatRepository.kt`, `data/characters/EnginePerfSettings.kt`, `ui/roleplay/EnginePerfDialog.kt`.
- **Sin compilar.** Pendiente aparte: KV q8_0 para archivos a la mitad (prueba de calidad).

### 2026-11-25 — Caché KV en disco: verificada en teléfono (sistema) + más log para el chat
- **Resultado (log 23:29):** compila y funciona. Sistema restaurado en 0,03 s; primer mensaje tras cargar: 55 tok en 7 s (antes 30–43 s). Primera vez con una ficha nueva sigue costando 28–50 s (se guarda ~40–55 MB por ficha). Fotos en chat: `media: reutiliza 1852 de 2141`. Archivos .chat de 44–142 MB.
- **Duda:** el .chat guardado a las 23:01 (mismo sistema de 671 tokens) no se usó al recargar a las 23:02 (restauró solo «sistema»). Sin log no se sabe por qué; se añaden líneas `kv-cache:` en cada rama de fallo (`LLMInference.cpp`).

### 2026-11-25 — Caché de KV en disco con dos interruptores (nativo + Kotlin, SIN COMPILAR)
- **Qué:** el primer mensaje tras cargar el modelo procesaba ~730–990 tokens de ficha (30–43 s). Ahora el bloque de sistema (hasta el primer fin de turno de la ficha) se procesa una vez y se guarda en disco (`llama_state_seq_save_file`); en cargas siguientes se restaura (se espera ~5–10 s en vez de ~43 s). Interruptor **«Caché del sistema»** (activo por defecto, sin contenido de conversación) e interruptor **«Caché del chat completo»** (apagado por defecto; guarda la conversación **sin cifrar** y permite reanudar chats largos sin reprocesar; se guarda al descargar el modelo si no está generando). Botón «Borrar cachés». Máximo 8 archivos (`kvcache::prune`). Clave = hash de ruta+tamaño+contexto+tipo KV+flash del modelo y hash de los tokens del sistema: si cambia la ficha o el modelo, no se reutiliza. Cualquier fallo al cargar deja el KV limpio y arranca normal. El benchmark no usa la caché.
- **Archivos:** `Android/src/smollm/src/main/cpp/KvCacheKeys.h` (nuevo) y `smollm/src/test/cpp/KvCacheKeysTest.cpp` (OK con g++), `LLMInference.h/.cpp` (`setKvCache`, `_kvColdStart`, `saveKvChat`), `smollm.cpp` (JNI), `SmolLM.kt`, `engine/LlamaCppEngine.kt` (`kvCache`, `saveKvChat`), `runtime/LlamaCppModelHelper.kt` (clave y guardado en `cleanUp`), `data/characters/EnginePerfSettings.kt` (`kvCacheSystem/kvCacheChat`, `KvCacheFiles`), `ui/roleplay/EnginePerfDialog.kt`.
- **Pendiente de verificar en el teléfono:** compilación en Actions (API `llama_state_seq_*_file` no compilada aquí); que el estado de Gemma (SWA) se guarde/restaure (si falla, cae a arranque en frío y se ve en el log `kv-cache:`); tiempos del primer mensaje; borrar cachés.

### 2026-11-25 — Fotos en chats, 2.ª pasada: el prompt de imagen metía la plantilla dentro de otra plantilla
- Log 18:06 (build con `MediaReuse`): la foto en un chat de 5 turnos tardó 126 s de prompt; `media: reutiliza 715 de 2061 posiciones`. El reuso funcionó, pero solo hasta el primer turno: el prompt de imagen tenía **2061** posiciones para un texto de ~950 tokens.
- Causa (`LLMInference.cpp::_startMediaCompletion`): Kotlin ya entrega el prompt completo con plantilla Gemma (`<|turn>…<turn|>`), pero el camino de imagen lo añadía como un mensaje de usuario y volvía a aplicar la plantilla: sistema duplicado + plantilla anidada dentro de un turno de usuario. Por eso no coincidía con el KV de los turnos de texto (que sí usan el prompt tal cual) y el modelo recibía un prompt deformado.
- Fix: si la consulta ya trae plantilla (`<turn|` o `<start_of_turn>`), se usa tal cual, igual que el camino de texto; el formateo nativo queda solo para consultas sin plantilla. También afecta a la app Visión (mismo camino).
- Hipótesis, sin confirmar: el prompt deformado pudo contribuir a la basura (`<unusedNN>`) vista con Q4_K_M + imagen. Vigilar en la próxima prueba.
- Re-prueba: foto en chat largo → `media: reutiliza` ≈ todo menos el mensaje nuevo, prompt de ~40 s; la app Visión debe seguir describiendo bien (el texto del prompt cambia: ahora es el correcto).

### 2026-11-25 — Fotos dentro de un chat: reutilizar el KV (nativo)
- Log del 25/11 17:23: en un chat con 11 turnos la foto tardó 164 s de prompt (vs 38 s en Visión vacía); el turno con imagen vaciaba el KV y reprocesaba todo, y el siguiente también.
- `smollm/src/main/cpp/MediaReuse.h` (nuevo) + `LLMInference.cpp::_startMediaCompletion`: se calcula el prefijo común entre el KV y el prompt (cada posición de imagen lleva un id negativo único, así el prefijo se detiene donde empieza la imagen), se recorta el KV y solo se procesa lo nuevo: texto con `llama_decode` por lotes y la imagen con `mtmd_helper_eval_chunk_single`. `_kvDirty` ya no se marca tras una imagen. Línea nueva en logcat: `media: reutiliza X de Y posiciones del prompt`.
- Test `smollm/src/test/cpp/MediaReuseTest.cpp` (g++, OK). La parte que llama a llama.cpp/mtmd no se pudo compilar aquí: revisar en el build.
- Re-prueba: chat con historial largo + foto → «prompt» debe bajar de ~160 s a ~40 s y el log debe decir `reutiliza` casi todo; el turno de texto siguiente debe procesar pocas decenas de tokens.

### 2026-11-25 — Cierre de BUG-017, BUG-029 y BUG-045
- Movidos a `BUGS_CERRADOS.md` con su evidencia: 017 (logs del 24/11: mmproj F16 11–16 s frente a BF16 89–97 s para codificar; `DOTPROD = 1`), 029 (confirmado por el humano) y 045 (log 23/11: `hist=2` procesó 22 tok; limitación conocida: chats con imágenes re-codifican el historial).
- `BUGS.md`: triaje y fila del Escalón 3 actualizados; `PLAN_PRUEBAS.md`: línea de estado. 043 y 044 se mantienen abiertas.

### 2026-11-25 — Benchmark: auto-optimización, hilos de lectura y sin contexto
- Botón «Auto-optimizar» (solo GGUF marcados): por etapas hilos → hilos de lectura → nBatch → flash → KV; el ganador (por puntuación) de cada etapa queda fijo para la siguiente. 1 pasada + calentamiento, máx. 64 tokens; hasta 12 pruebas por modelo (`AutoTune`, probado). Resume el mejor al final y se aplica con el botón existente.
- Nuevo ajuste «hilos de lectura» (`threadsBatch`, ya soportado por el nativo vía `nThreadsBatch`): `EnginePerfSettings`, `EnginePerfStore`, `BenchCfg`. Va al aplicar la mejor a los chats.
- El contexto sale del panel y del barrido: fijo en 2048 (es de chats y no mide velocidad).
- nBatch del barrido ahora sube también nUBatch (antes 1024 era igual a 512).
- `BenchMathTest` 6 OK. Sin compilar.

### 2026-11-24 — Benchmark: ajustes propios, barrido y repeticiones
- Panel «Ajustes del motor GGUF (solo benchmark)» (hilos, contexto, nBatch, nUBatch, flash, KV, repack, mmap): aparece solo si hay un GGUF marcado y se guarda aparte (`BenchStore`). `LlamaCppModelHelper.perfOverride` lo aplica solo durante la medición y se limpia al acabar: los ajustes de los chats no cambian.
- Barrido automático de un parámetro (nBatch, hilos, flash, KV, contexto) con los valores que escribas: cada valor recarga el modelo y es una prueba.
- Pasada de calentamiento (no cuenta) + 1–5 pasadas medidas promediadas; entre pasadas se limpia el chat sin recargar.
- Cada resultado guarda su configuración; por modelo se listan las configuraciones probadas con la mejor (★) y «Aplicar la mejor a mis chats» (no toca el contexto).
- La puntuación y la recomendación usan la mejor configuración de cada modelo. `BenchMathTest` 5 OK. Sin compilar.

### 2026-11-24 — Benchmark en una sola pantalla (aislada, estilo Layla)
- `ui/apps/BenchmarkAppScreen.kt` (reescrita): marcas modelos GGUF y/o LiteRT descargados, Ejecutar, y se miden uno tras otro. Pantalla «Trabajando…» con cancelar y pantalla encendida. Resultados guardados (últimos 60) con puntuación y ranking local.
- `ui/apps/BenchRunner.kt` (nuevo): por modelo descarga lo cargado → carga → prompt fijo de resumen → descarga. Mide 1.er token, prefill, decode, RAM (PSS) y carga. En GGUF usa las cifras reales del nativo (`LastEnginePerf`); en LiteRT, tiempos medidos en Kotlin y tokens estimados (se marca «≈»).
- `data/characters/BenchMath.kt` (lógica pura, `BenchMathTest` 3 OK), `BenchStore.kt`, `BenchPrompt.kt` (el texto de Layla, ~900 tokens).
- Ranking local: 50 % generación, 20 % lectura, 30 % RAM. Sin mediciones: suposición por tamaño (el mayor ≤ 40 % de la RAM).
- Quitados «Benchmark completo» y «Prueba rápida» (QuickBenchDialog). No incluye % de CPU.
- Sin compilar: revisar en el teléfono tras el build.

### 2026-11-24 — Ajustes de Box recuperados + Visión solo con modelos descargados
- `VisionScreen`: la lista de modelos se filtra a importados o descargados (ya no salen Gemma-4 E2B/E4B LiteRT sin archivo).
- `BoxSettingsScreen`: nuevas filas "Permitir capturas de pantalla" (`AppLockManager`) y "Cifrado biométrico" (`BiometricEncryptionSection`, ahora `internal`). Tema y token HF del diálogo original no se añadieron.
- Sin compilar: revisar en el teléfono tras el build.

### 2026-11-24 — BUG-017: el motor se compila con dotprod (base general) y el log imprime system_info

**Qué y por qué:** los tiempos de `SmolLM-mtmd` (codificar una imagen 56–98 s; pasar 256 tokens de imagen al modelo ~50 s a ~5 t/s, igual que generar) indican que las multiplicaciones de matrices no usan las instrucciones rápidas del procesador. Causa probable: en `CMakeLists.txt` las variantes `smollm_v8_*` aplican `-march=…` solo a `LLMInference.cpp` y `smollm.cpp`; `ggml` (donde se calcula todo) se compila una vez, sin bandera de arquitectura, o sea armv8-a básico, sin `dotprod` (y por eso el Repack no cambió nada). Cambio: `-DGGML_CPU_ARM_ARCH=armv8.2-a+fp16+dotprod` en `smollm/build.gradle.kts`, configurable con `-PggmlArmArch=…` (con `…+i8mm` es más rápido pero solo en CPUs con i8mm; vacío vuelve al comportamiento anterior). Se eligió la base general porque la app puede usarla más gente: casi todo móvil ARM64 con Android 15+ tiene fp16 y dotprod; un móvil sin ellos se cerraría al cargar un modelo (riesgo conocido, poco probable). Además, `LLMInference.cpp` escribe `system_info: …` (NEON, DOTPROD, MATMUL_INT8…) al cargar el contexto: tras el build, el log debe decir `DOTPROD = 1`. Es una deducción de la configuración, no una medición: si tras el build los tiempos no cambian, no era esto. Sin compilar: lo dirá el build. **Aparte (sin cambios):** Q4_K_M normal (no QAT) con imagen devuelve basura (`<unusedNN>`) en 6 de 6 pruebas; con texto funciona; los QAT (heretic, UD-Q4_K_XL) describen bien. Causa sin separar (proyector de otra variante o numérica); se usan QAT para visión.

**Archivos:**
- `Android/src/smollm/build.gradle.kts` — `GGML_CPU_ARM_ARCH` configurable.
- `Android/src/smollm/src/main/cpp/LLMInference.cpp` — línea `system_info`.
- `analisis/BUGS.md` — nota en BUG-017.

### 2026-11-23 — BUG-017: tiempos de imagen en el log (codificar vs decodificar) y fin de la doble carga

**Qué y por qué:** los logs del 23/11 mostraron (1) que con mmproj F16 + lado 256 + K-quant la visión baja de 140–179 s a 81–92 s por imagen, pero el prompt sigue a 3–6 t/s también en texto solo, y no se sabía si el tiempo se iba en el codificador de imagen o en procesar los tokens; (2) la línea `[GGUF] cargando` aparecía **duplicada con la misma hora** en 3 de 20 cargas (dos cargas simultáneas del mismo modelo). Cambios: **nativo** (`LLMInference.cpp`): mtmd ya mide «image slice encoded in X ms» y «image decoded (batch n/m) in X ms» pero lo escribía en stderr, que en Android no llega a logcat; se redirige con `mtmd_helper_log_set` a logcat (etiqueta `SmolLM-mtmd`, solo INFO o superior) y el log persistente lo recoge. Es solo un redireccionado de mensajes: no cambia el procesado ni la generación. Nota: el proyector se inicia con `warmup=false`, así que la **primera imagen tras cargar paga un calentamiento** que verás dentro de esos tiempos; conviene procesar dos imágenes seguidas y comparar la segunda. **Doble carga** (`ModelManagerViewModel.initializeModel`): comprobar «ya se está cargando» y marcarlo era un paso no atómico (la brecha incluía limpiar otros modelos); ahora va dentro de `synchronized(model)`, y la segunda llamada simultánea ve que ya se carga y se salta. Sin compilar: el build lo dirá. Re-prueba: abrir Visión, cambiar de modelo y de proyector, y comprobar en «Exportar logs» que cada `[GGUF] cargando` aparece una sola vez y que salen líneas `SmolLM-mtmd` con ms de codificado y decodificado.

**Archivos:**
- `Android/src/smollm/src/main/cpp/LLMInference.cpp` — `mtmdLogToAndroid` + `mtmd_helper_log_set`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt` — claim atómico en `initializeModel`.
- `analisis/BUGS.md` — nota en BUG-017.

### 2026-11-22 — BUG-017: pantalla «Visión» propia, estilo Layla (todo en una pantalla)

**Qué y por qué:** el flujo de Visión era «Ask Image» (documentación y modelos recomendados de Google) → lista de modelos → chat, confuso y sin sitio para probar combinaciones de modelo/proyector. Pantalla nueva `VisionScreen`, con la estructura de la miniapp de visión de Layla (solo como guía de funciones; código propio): **01 Imagen de prueba** (elegir foto, vista previa con rotación EXIF, «Procesar imagen», parar, respuesta con su línea de tiempos), **02 Archivos del modelo** (modelo con visión elegido entre los importados + proyector mmproj con «Sin visión», fichas por archivo y «Añadir proyector»; al cambiar el archivo el modelo se recarga solo; en LiteRT avisa de que la visión va integrada), **03 Plantilla del prompt** (sistema e instrucción de imagen, plegable, con «Restablecer»), **04 Longitud de respuesta** (256/512/1024/2048/4096 o valor libre). Reutiliza `LlmAskImageViewModel`, `initializeModel` y el modo diagnóstico: cada prueba queda en «Exportar logs» con tokens/s, primer token y motivo de parada. Cada «Procesar» es un turno limpio (se vacía el hilo y no se guarda en el historial). Se recuerda el último modelo elegido. El botón Visión de la pantalla de inicio y de Apps abre esta pantalla; la pantalla antigua de chat con imagen sigue existiendo para conversaciones ya guardadas. **No incluido:** el selector de «Modelos recomendados» con descarga de pares texto+proyector (hay un consejo de texto sobre F16/Q8_0 y E2B); queda como siguiente paso. **Sin compilar:** UI Android pura, solo revisada por lectura; el build de GitHub Actions dirá si falta algún import o hay un tipo distinto.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VisionScreen.kt` — nuevo.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt` — ruta `box_app_vision`; Visión apunta a ella (inicio y Apps).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/VisionSettings.kt` — `lastModel`/`setLastModel`.
- `analisis/BUGS.md` — nota en BUG-017.

### 2026-11-22 — Análisis del log 22:04: la visión tarda por el prefill de las imágenes, no por el escalado; el tope de 256 funciona

**Qué y por qué:** el humano probó el APK con los ajustes de visión y exportó `box-log-20261122-220402.txt`. **Sin cambios de código** en esta entrada; los datos cambian el siguiente paso de BUG-017.

- **Turno de visión medido:** 2 imágenes a lado 512 → prompt de **596 tok en 443,9 s (1,3 t/s)**, primer token a los **444 s**, generación de 255 tok en 75,2 s (3,39 t/s), total **8,7 min**. Parada `max_tokens`: el tope de 256 de la app Visión se aplica bien.
- **Conclusión:** el coste dominante es el **prefill de los tokens de imagen** (el encoder mmproj + los tokens visuales), no el `Bitmap.copy()`/escalado de `toRgb`. Bajar el lado de 512 a 256 ayuda poco; la palanca real es un modelo de visión pequeño o LiteRT con visión integrada. Gemma 4 E4B + mmproj BF16 en CPU no da chat fluido.
- **BUG-045:** el turno era el primero (`hist=0 turnos`), así que no hay evidencia todavía de reutilización de prefijo; hace falta un segundo turno.
- **BUG-029:** el diagnóstico aún muestra dos cortes por `stop:###`, pero son generaciones de las **18:25/18:26**, anteriores al build con `StopMarkers.h`; el parche nuevo sigue pendiente de re-prueba.
- **UI:** el humano pide acercar la pantalla de Visión a la de Layla (vista previa + «Procesar imagen» + ajustes), porque el flujo actual con «Ask Image», documentación y modelos recomendados confunde.

**Archivos:**
- `analisis/BUGS.md` — medición en BUG-017.

### 2026-11-22 — App Visión: ajustes propios inspirados en Layla (tope de tokens, prompt e instrucción de imagen)

**Qué y por qué:** la app «Visión» usaba el mismo flujo que un chat normal: sin tope de respuesta y sin instrucción propia, así que una descripción podía seguir generando indefinidamente y el turno se hacía eterno (relacionado con BUG-017). Layla/MobileVLM acota la visión con una configuración dedicada: tope de tokens (256 por defecto), prompt de sistema y una instrucción de imagen que se envía al procesar solo una foto.

**Qué se cambió:**
- Nuevos ajustes persistentes **solo para la app Visión**: `maxResponseTokens` (256 por defecto; ≤0 = sin tope, máximo 8192), `systemPrompt` e `imageInstruction`.
- La pantalla de visión aplica su prompt de sistema a su propio ViewModel (no toca Personajes, Roleplay ni Escenas) y pasa el tope de tokens al turno. En GGUF viaja como `max_response_tokens` y el motor lo restaura al terminar; a LiteRT no se le envía esa clave porque gestiona su propio límite y su visión integrada.
- Ahora se puede **enviar solo una imagen**: si no hay texto, el turno usa la instrucción de imagen configurada (equivalente a «Procesar imagen»). El mensaje aparece en el chat como texto del usuario.
- Botón «Ajustes de visión · N tok» sobre la caja de entrada y diálogo con los tres campos y «Restablecer».
- La selección de modelo/mmproj no cambia: sigue en Configuración de inferencia (Rendimiento > Visión) para GGUF/LiteRT sin visión integrada.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/VisionSettings.kt` — nuevo (ajustes + `VisionStore`).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/VisionSettingsDialog.kt` — nuevo (diálogo).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt` — `LlmAskImageScreen` y `ChatViewWrapper` (instrucción de imagen, tope, envío solo con imagen).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` — `generateResponse(..., maxResponseTokens)`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatView.kt` — pasa `allowImageOnlySend`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatPanel.kt` — ídem.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/MessageInputText.kt` — botón de enviar habilitado con solo imagen.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/VisionSettingsTest.kt` — nuevo (límites de los ajustes).
- `analisis/BUGS.md` — notas de los parches 017/045.
- `analisis/PLAN_PRUEBAS.md` — re-prueba 4.3c de la app Visión.

**Verificación:** pendiente de compilar y probar en dispositivo (ver `PLAN_PRUEBAS.md`). Casos: imagen sola en GGUF con mmproj (debe responder y parar en ~256 tok), texto + imagen, cambiar prompt/instrucción y confirmar que Personajes/Roleplay no cambian.

### 2026-11-22 — BUG-029: «###» deja de cortar la respuesta (parche, pendiente de re-prueba)

**Qué y por qué:** causa confirmada leyendo `LLMInference.cpp`: la lista de paradas fija del nativo incluía `"###"` y `"System instruction:"` y se comprobaba sobre **todo el texto acumulado**; cualquier encabezado markdown `### 1. …` (muy usado por Gemma) cerraba el turno, descartaba la pieza y devolvía `[EOG]`. Los dos cortes del log 16:18 caen justo antes de un posible `###`; la respuesta larga que salió completa usaba `##`. Ahora la lógica vive en `StopMarkers.h` (cabecera pura): los marcadores de turno de las plantillas (`<turn|`, `<end_of_turn>`…) siguen cortando donde aparezcan, pero `###` solo corta como **cabecera de turno inventada**: al inicio de línea, seguida de un rol (user, human, instruction, assistant, system, response, input, model) y `:` (p. ej. `### User:`). `System instruction:` solo al inicio de línea. En Kotlin, `cleanModelOutput` quita del resultado final lo que llegó a mostrarse de esa cabecera. Probado: `StopMarkersTest.cpp` compilado con g++ (14 comprobaciones OK). El nativo y el cambio de Kotlin no se pueden compilar aquí; quedan para el build. Re-prueba: en GGUF (heretic y Q4_K_M) pedir «explícame cuatro áreas de la fotografía usando encabezados ###»: debe salir completa y el motivo de parada ya no debe ser `stop:###`. Repetir 3–4 veces.

**Archivos:**
- `Android/src/smollm/src/main/cpp/StopMarkers.h` — nuevo.
- `Android/src/smollm/src/main/cpp/LLMInference.cpp` — usa `stopmarkers::find`.
- `Android/src/smollm/src/test/cpp/StopMarkersTest.cpp` — nuevo.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — limpieza final de cabecera inventada.
- `analisis/BUGS.md` — nota en BUG-029.

### 2026-11-22 — BUG-017: optimización de procesamiento de imágenes en visión mmproj

**Qué y por qué:** el procesamiento de imágenes para el modelo mmproj (visión) era lento porque `toRgb` en `LlamaCppEngine.kt` copiaba siempre el bitmap a ARGB_8888 y lo escalaba, aun cuando la imagen ya cabía en el límite (`imageMaxSide`). Ese trabajo extra se paga en cada turno con imágenes.

**Qué se cambió:** en `toRgb` solo se escala cuando la imagen supera `maxSide`. Si ya cabe, se leen sus píxeles directamente, sin `Bitmap.copy()` ni `createScaledBitmap`. Excepción obligatoria: un bitmap `HARDWARE` no permite `getPixels()`, así que en ese caso sí se copia a ARGB_8888. Las copias creadas dentro del método se reciclan en un `finally`; el bitmap del llamador nunca se recicla.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — `toRgb`.

**Verificación:** pendiente de compilar y de medir en dispositivo. El coste dominante puede ser el encoder de visión (mmproj), no el escalado: si sigue lento, medir encode vs prefill antes de optimizar más.

### 2026-11-22 — BUG-045: cada turno vuelve a prefillar toda la conversación (caché de prefijo no reutilizada)

**Qué y por qué:** cada envío llamaba a `seedConversation`, que a su vez llamaba a `instance.resetChat()`, vaciando la caché KV del motor nativo cada turno. El prompt se procesaba desde cero en cada generación, con primeros tokens de 9–65 s y costes crecientes con el historial (238 tok de prompt cuando la KV ya tenía 213: prefijo reutilizable 0).

**Qué se cambió:** en `seedConversation` se omite `instance.resetChat()` cuando está activa la plantilla Gemma 4 (`useGemma4Template`). En esa ruta Kotlin construye el prompt y el nativo no tokeniza el historial: basta actualizar `lastSystemPrompt`/`lastHistory` y dejar que el nativo recorte el prefijo común. Para las rutas normales el comportamiento no cambia.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — `seedConversation`.

**Verificación:** mismo patrón que `prepareForAuxTanda()`; pendiente de re-prueba con un modelo Gemma 4 en dispositivo.

### 2026-11-22 — BUG-029: el motor nativo informa de *por qué* terminó cada generación

**Qué y por qué:** el análisis del log de las 16:18 dejó claro que el diagnóstico no podía distinguir el fin de turno del propio modelo de un corte provocado por un stop string nuestro (`###` es el sospechoso): `LLMInference.cpp` devolvía el mismo `[EOG]` en los dos casos. Ahora el nativo guarda el motivo y la app lo muestra en el diagnóstico y en el log persistente. **No cambia el comportamiento de la generación**: los mismos stops, el mismo `[EOG]`, el mismo texto en pantalla.

- **Nativo:** nuevo `LLMInference::getStopReason()` con tres valores: `token` (el modelo emitió su EOG), `stop:<texto>` (lo cerró un stop string propio) y `max_tokens` (tope de respuesta). Se limpia en `startCompletion` y en `resetChat`. El **token EOG manda sobre los stops** porque el marcador de fin de turno (`<turn|`) está en las dos listas; si el marcador llega troceado en varios tokens, sale como `stop:<turn|`. La cadena se sanea a ASCII imprimible antes de cruzar el JNI (`NewStringUTF` usa UTF-8 modificado).
- **Kotlin:** `SmolLM.getStopReason()` + `external fun getStopReason`. `LlamaCppEngine` lo lee con la puerta del nativo aún en la mano y lo pasa a `DiagFormat.stopReason(...)`, que ahora traduce:
  - `token` → «fin de turno del modelo (token EOG)».
  - `stop:<turn|` (y los demás marcadores de plantilla) → «fin de turno del modelo (marcador «<turn|»)»; no es un stop nuestro.
  - `stop:###` / `stop:System instruction:` → «secuencia de parada propia «###» (la detectó el motor nativo)».
  - `max_tokens` → «TOPE DE RESPUESTA (lo cortó el motor nativo)».
  - Vacío (motor sin el cambio) → se mantiene el texto anterior, «fin natural del modelo (EOS)».
- **Log persistente:** la línea `AGLlamaPerf` del turno termina ahora en `| parada: <motivo>`, así que el motivo sale también en «Exportar logs» sin depender del modo diagnóstico.
- **Prueba nueva:** `motivoDeParadaDelMotorNativo` (8 comprobaciones: los cuatro motivos, la prioridad de cancelación/error y la compatibilidad con el texto viejo).

**Archivos exactos:**
- `Android/src/smollm/src/main/cpp/LLMInference.h` — `getStopReason()` y `_stopReason`.
- `Android/src/smollm/src/main/cpp/LLMInference.cpp` — cálculo del motivo en el bucle de generación, saneado y limpieza en `startCompletion`/`resetChat`.
- `Android/src/smollm/src/main/cpp/smollm.cpp` — binding JNI `SmolLM_getStopReason`.
- `Android/src/smollm/src/main/java/com/jegly/offlineLLM/smollm/SmolLM.kt` — `getStopReason()` público y su `external`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/DiagLog.kt` — `stopReason(..., nativeStop)`, `describeNativeStop`, `TURN_MARKERS`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — lectura del motivo, línea `AGLlamaPerf` y paso al diagnóstico.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/DiagFormatTest.kt` — prueba nueva.
- `analisis/BUGS.md`, `analisis/CAMBIOS.md` — estado de BUG-029 y esta entrada.

**Verificación:** `.\gradlew.bat :app:testDebugUnitTest --tests "…DiagFormatTest"` desde `Android/src` → **BUILD SUCCESSFUL**. Los dos `.cpp` pasan `clang++ --target=aarch64-linux-android24 -std=c++17 -fsyntax-only` con las rutas de `CMakeLists.txt` (sin errores). **Re-prueba pendiente en el móvil:** provocar el corte y mirar «MOTIVO DE PARADA»; si sale `stop:###`, el arreglo de BUG-029 es quitar ese stop o condicionarlo a la familia Gemma.

### 2026-11-22 — Análisis del log 16:18: el corte de BUG-029 también aparece en el Q4_K_M y la KV se tira en cada turno

**Qué y por qué:** `git pull` de `origin/fase1-rendimiento` (conflicto en `analisis/CAMBIOS.md`, resuelto conservando las dos entradas) y análisis del reporte nuevo `box-log-20261122-161812.txt` (app v1.0.12 (26), Xiaomi 2311DRK48G, dos sesiones: 16:03 y 16:06). **Sin cambios de código.**

- **El reporte funciona (BUG-043 y BUG-044 OK a falta de tu OK para cerrarlos):** trae «Sesión actual» + «Sesión anterior 1», motivo de la salida anterior, `[MEM]` cada 20 s, hitos `[GGUF]` y la sección «Modo diagnóstico» con 4 generaciones completas (parámetros, prompt, respuesta cruda, t/s y motivo de parada). El ruido de MIUI queda fuera.
- **No hay crashes ni ANR nuevos:** todos los `ApplicationExitInfo` son cierres externos (`FORCE STOP` de `com.miui.securitycenter` / `MiuiMemoryService`, `SwipeUpClean` y una instalación). El «último cierre inesperado» que encabeza el reporte es el `ClassCastException` de `LlmChatModelHelper.cleanUp` del **17/11 12:44**, es decir BUG-025, cerrado el 19/11: es un registro viejo, no un fallo de hoy. Memoria nativa estable (560→597 MB durante dos turnos largos, sin fuga).
- **BUG-029 — evidencia nueva y corrección de la hipótesis del 21/11:** el modo diagnóstico dice «fin natural del modelo (EOS)» en las cuatro generaciones (ni tope, ni contexto lleno, ni cancelación, ni error). Pero **también corta el GGUF puro**: `gemma-4-E4B-it-Q4_K_M.gguf` cortó a los 40 tok en «…(científico/neurobiológico, funcional/psicológico y clínico/aplicado):\n\n---», tras anunciar tres preguntas que no escribe. El otro corte (qat/heretic, 41 tok) acaba en «…junto con su desarrollo:». Los dos caen **justo donde el modelo iba a abrir un encabezado de sección**, y la única respuesta larga de la sesión (1467 tok, mismo Q4_K_M) escribe la lista con **dos** almohadillas (`## 1. …`), nunca con tres. El nativo corta si el texto acumulado contiene `###`, descarta la pieza y devuelve un `[EOG]` genérico, que es lo que el diagnóstico etiqueta como «fin natural». Queda **pendiente** que el nativo diga qué condición cerró la generación antes de tocar los stops.
- **BUG-045 nuevo (rendimiento):** cada turno vuelve a prefillar toda la conversación. En el log el prompt se procesa a 2,5–5,4 t/s y el primer token tarda 9–65 s; el diagnóstico informa de **todos** los tokens del prompt en cada turno (238 tok con 213 ya en la KV; 87 tok con 63), así que el prefijo reutilizable es 0. Causa en Kotlin: `seedConversation` llama a `resetChat()` en cada envío. Causa latente en el nativo: `_kvTokens` nunca registra los tokens generados.

**Archivos exactos:**
- `analisis/BUGS.md` — evidencia 22/11 en BUG-029, re-prueba de 043/044, BUG-045 nuevo y fila del Escalón 3 actualizada.
- `analisis/CAMBIOS.md` — esta entrada (y resolución del conflicto del pull: se conservan BUG-044 y el cierre 037/041/042).
- `analisis/PLAN_PRUEBAS.md` — nota de re-prueba del 22/11 en el bloque de 029.

**Motivo:** el log desmonta la acotación de BUG-029 a la cuantización qat/heretic y descubre un coste de prefill que domina el tiempo de cada turno; ambos datos cambian el siguiente paso (instrumentar el motivo nativo del corte y dejar de tirar la KV). **Sin cambios de código.**

### 2026-11-22 — BUG-044: modo diagnóstico (prompt, respuesta cruda, tokens/s y motivo de parada)

**Qué y por qué:** para cazar BUG-029 (respuesta que se corta) y BUG-017 (visión lenta) hacen falta datos de cada generación, no solo el logcat. Nuevo modo diagnóstico, **encendido por defecto** mientras dure la caza y con interruptor en Ajustes. Cada generación se guarda en `files/diag/gen-*.txt` (últimas 30, campos largos recortados a 60 000 caracteres) con: modelo y motor, parámetros (contexto, hilos, tope, muestreo), tokens y t/s de prompt y de generación, primer token, total, contexto usado/tamaño, **motivo de parada** (fin natural EOS / secuencia de parada / tope de respuesta / contexto lleno / cancelada / error), prompt y respuesta cruda. Va aparte del log normal (BUG-043) y se añade al reporte exportado. **Limitación:** en GGUF con plantilla Gemma 4 el prompt se guarda COMPLETO; con las demás plantillas el prompt final lo arma el código nativo (`llama_chat_apply_template`) y desde Kotlin solo se ven las piezas (sistema, historial, mensaje actual). Para ver el texto final haría falta un getter nativo: no se toca sin tu confirmación. LiteRT se registra desde el ViewModel (historial + mensaje; sin motivo de parada, el motor no lo informa). Probado: `DiagFormatTest` (3 OK); el resto es Android y queda para el build.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/DiagLog.kt` — nuevo (`DiagRecord`, `DiagFormat`, `DiagLog`).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — registro en completar/cancelar/error.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` — registro LiteRT.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/LogExporter.kt` — sección en el reporte.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxSettingsScreen.kt` — interruptor.
- `Android/src/app/src/main/java/com/box/gallery/GalleryApplication.kt` — `DiagLog.init`.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/DiagFormatTest.kt` — nuevo.
- `analisis/BUGS.md` — BUG-044.

### 2026-11-21 — Cierre documental de 037/041/042 y acotación de BUG-029 al GGUF qat/heretic

**Qué y por qué:** el humano re-probó en el móvil y confirmó: BUG-042 OK (caso Akiko), BUG-041 «todo funciona» y BUG-037 corregido. Se cierran los tres y el inventario queda en **40 cerrados · 2 abiertos (017, 029)**. BUG-029 sigue abierto, pero la nueva evidencia lo acota: con `gemma-4-E4B-it-qat-q4_0-heretic-Q4_0_PURE.gguf` corta en 1:1 con personaje y en «Toca para chatear» (sin personaje); con el GGUF puro y con `.litertlm` no corta, y los tokens son similares. Eso descarta una regla general de la app y apunta a la cuantización del modelo. Se revisaron las tres exportaciones de logs adjuntas (19/11, 20/11 y 21/11): se leen bien, pero no contienen `AGLlamaPerf` ni el motivo del EOG, así que **no se afirma** que los logs se guarden mal ni se aplica el parche nativo de stops a ciegas. Hace falta una exportación hecha justo tras el turno que se corta, o el contador del chat.

- **Anotado para después (NO implementado):** al duplicar un personaje, vincular sus recuerdos a la copia cuando exista; si el personaje no cambió, añadirlos al original. **Nunca sobrescribir**: se borrarían recuerdos nuevos.
- **Tampoco se implementa ahora:** la narración con `[]` ni el cambio de stops en `LLMInference.cpp`.

**Archivos exactos:**
- `analisis/BUGS.md` — cierres 037/041/042, contador 40/2, nota de recuerdos futuros y evidencia qat vs. puro/LiteRT en BUG-029.
- `analisis/BUGS_CERRADOS.md` — filas de resumen y textos íntegros de BUG-037, BUG-041 y BUG-042; nota de cierre en BUG-038.
- `analisis/PLAN_PRUEBAS.md` — 0.37, 2.41 y 2.42 marcados como OK, estado general actualizado y checklist de re-captura para BUG-029.
- `analisis/CAMBIOS.md` — esta entrada.

**Motivo:** dejar el registro al día tras la re-prueba humana y conservar la pista real de BUG-029 sin documentar una causa no demostrada. **Sin cambios de código.**

### 2026-11-21 — BUG-042 implementado: la copia duplica solo si el personaje cambió

**Qué y por qué:** el humano pidió que, al restaurar, un personaje **idéntico** no se duplique y que, si la copia trae una versión distinta (su caso: Akiko con y sin `{{char}}` al inicio de la descripción), se conserve la versión editada y la de la copia entre como personaje nuevo. Así no se pierde ninguna de las dos.

- **Comparación:** `BackupFormat.characterSignature` arma una firma canónica con todos los campos de la tarjeta (nombre, descripción, personalidad, escenario, saludo, saludos alternativos, ejemplos, system prompt, post-history, notas, creador, versión, etiquetas, fuente, extensiones y lorebook). Quedan fuera id, avatar, modelo y fechas. Normaliza saltos de línea, espacios en los extremos y el formato del JSON de extensiones.
- **Restauración v2:** mismo id + misma firma = no se toca; mismo id + firma distinta = se conserva el existente y la copia se inserta con un `UUID` nuevo. Un id que no existe se crea con su id original.
- **Restauración v1:** se empareja por nombre (sin distinguir mayúsculas) y se aplica la misma regla; si cambió, se crea con un `UUID` nuevo.
- **Resumen:** «N personaje(s) nuevo(s)», «N copia(s) de personajes editados» y «N personaje(s) sin cambios». El diálogo y el subtítulo de Ajustes ya no prometen «no duplica» a secas: explican que lo idéntico no se duplica y lo editado se conserva.
- **Decisión:** los recuerdos no se remapean; la copia del personaje es solo la tarjeta. Los recuerdos de la copia siguen vinculados al id original (el personaje editado), no a la copia nueva.

**Archivos exactos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/BackupFormat.kt` — `characterSignature`, `sameCharacterContent` y normalización.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/BackupRepository.kt` — `restoreCharacters` y `restoreLegacyCharacters` devuelven un resumen; `saveCharacter` recibe la tarjeta ya leída; resumen en `restore`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RestoreBackupDialog.kt` — texto del diálogo.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxSettingsScreen.kt` — subtítulo de «Restaurar copia».
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayViewModel.kt` — comentario del flujo.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/BackupFormatTest.kt` — 4 pruebas nuevas.
- `analisis/BUGS.md`, `analisis/BUGS_CERRADOS.md`, `analisis/PLAN_PRUEBAS.md` — estado de BUG-042.
- `analisis/CAMBIOS.md` — esta entrada.

**Verificación:** `.\gradlew.bat :app:testDebugUnitTest --tests "com.google.ai.edge.gallery.data.characters.BackupFormatTest"` desde `Android/src` → **BUILD SUCCESSFUL**. No se compiló el APK ni se probó en el móvil (el humano no tiene internet para descargarlo); queda pendiente la re-prueba del caso Akiko.

### 2026-11-21 — Re-pruebas de escenas, compartir y copia; BUG-036 descartado; BUG-042 abierto

**Qué y por qué:** re-pruebas del humano tras el `pull` `c232ed9`:
- **032, 033, 034 y 035 OK:** Aleatorio acumula burbujas, enviar en escena guarda contexto, enviar vacío hace hablar al hablante elegido y la persona es opcional. Se cierran y pasan a `BUGS_CERRADOS.md`.
- **036 descartado (falso positivo):** la captura de `[The studio lights…]` era de **Layla**, no de Box. El prompt de escena ya usaba solo nombre/descripción/personalidad; el único cambio del supuesto bug era el test `sceneUsesOnlyNameDescriptionPersonality`, que se retira. **Decisión:** `[...]` se reserva para narración/acciones; se mantiene el encabezado `Narrador:` para que el filtro sepa quién habla (`Narrador: [texto]`, y `[acción]` dentro del bloque de un personaje). Pendiente de implementar en el prompt.
- **007 y 039 OK:** compartir genera `Nombre.json` real con `FileProvider` y se puede guardar/importar; «Copiar texto» es una acción del selector de Android porque el JSON también viaja como texto, no un botón de Box.
- **038 OK en su alcance base:** selector, fusión sin duplicar, restauración de elementos borrados y `.zip` v1. Se cierra; la afinación pasa a **BUG-042**: si el personaje es idéntico no se duplica, pero si cambió (p. ej. `{{char}}` al inicio de la descripción de Akiko) se crea una copia nueva con otro id para no perder la edición.
- **041** sigue pendiente de re-prueba (biblioteca de voces).

**Archivos exactos:**
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt` — se retira el test de BUG-036.
- `analisis/BUGS.md` — 032–035, 007, 038 y 039 cerrados; 036 descartado; nuevo BUG-042; decisión de `[...]`; contadores 37 cerrados · 5 abiertos.
- `analisis/BUGS_CERRADOS.md` — filas y entradas de 007, 032–036, 038 y 039.
- `analisis/PLAN_PRUEBAS.md` — re-pruebas del 21/11 archivadas; pendientes 041, 042 y narración `[]`; estado actual de bugs.
- `README.md` — la copia de seguridad ya no es solo de personajes.
- `analisis/CAMBIOS.md` — esta entrada.

**Estado:** no se tocó código de producción; solo se retiró un test. `analisis/PRUEBAS.md` y los submódulos, sin tocar. La copia inteligente (BUG-042) y la narración `[]` quedan documentadas para la próxima sesión.

### BUG-038: copia de seguridad completa que fusiona, con selector (fase 1, sin chats)

**Qué y por qué:** BUG-038 (Escalón 2), fase 1 acordada: **sin chats** (la base cifrada queda para una fase 2). Antes el `.zip` solo llevaba personajes y, al restaurar, creaba copias nuevas (duplicados). Ahora:
- **Contenido:** personajes (tarjeta chara_card_v2 + avatar + modelo propio y fechas, guardados con su **id**), recuerdos (de la base y los «sin procesar»), personas, presets (de motor y de muestreo con nombre) y escenas. Lleva un `manifest.json` (versión 2).
- **Restaurar fusiona:** lo de la copia sobrescribe el elemento con el mismo id (o el mismo nombre en los presets de muestreo); lo que ya tenías y no está en la copia se conserva; no se borra nada ni se duplica. La persona activa sigue siendo la que ya lo era. Los recuerdos de personajes que no existen se descartan.
- **Selector:** tras elegir el `.zip` sale «¿Qué quieres restaurar?» con casillas por sección y su número de elementos.
- **Compatibilidad:** los `.zip` antiguos (v1, sin ids) se siguen leyendo y cada personaje se empareja por **nombre** con el existente para no duplicarlo. Una tarjeta suelta `.json/.png` se importa como antes.
- Lógica pura en `BackupFormat` (fusión, detección de secciones, JSON); test `BackupFormatTest` 10/10 OK (kotlinc embebido). `BackupRepository`, el diálogo y el cableado no se pudieron compilar aquí: pendiente de GitHub Actions y re-prueba. Se elimina `CharacterRepository.exportBackupZip` (sustituido) y `RoleplayViewModel.importFromSettings` (sustituido por `prepareRestore`/`restoreBackup`).

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/BackupFormat.kt` — nuevo, lógica pura.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/BackupRepository.kt` — nuevo, exportar/inspeccionar/restaurar.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RawMemoryStore.kt` — `all()` y `merge()`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterRepository.kt` — `readBackupBytes`; se quita `exportBackupZip`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayViewModel.kt` — `prepareRestore`, `restoreBackup`, `backupZip`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RestoreBackupDialog.kt` — nuevo.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxSettingsScreen.kt`, `ui/roleplay/RoleplaySettingsDialog.kt`, `ui/roleplay/RoleplayScreens.kt` — textos y flujo.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/BackupFormatTest.kt` — nuevo.
- `analisis/BUGS.md` — nota en BUG-038 (y 023).

### BUG-032 a 036: escenas — burbuja por turno, mensajes como contexto, enviar vacío, persona opcional

**Qué y por qué:** BUG-032 a BUG-036 (Escalón 2, tanda de escenas; un solo commit porque comparten el flujo de `LlmChatScreen`/`LlmChatViewModel`).
- **032 (causa confirmada en el código):** `generateResponse` reutilizaba como burbuja de streaming la última respuesta si era del asistente. Con «Aleatorio» o un turno forzado no hay mensaje tuyo de por medio, así que la respuesta nueva **sobrescribía la visible** (en la base de datos sí se guardaba aparte; por eso el hilo se «arreglaba» al reabrir). Ahora cada turno abre su propia burbuja (`agentBubbleStarted`).
- **033:** en una escena, enviar un texto **ya no genera**: se muestra y se guarda como contexto. El texto llega al motor dentro del siguiente turno de Aleatorio / hablante forzado (`ScenePromptBuilder.engineInput`; `trailingUserTexts`; `previousTexts(contextTail)` para que no se duplique ni se pierda en el historial). Interruptor por escena «El modelo responde a mis mensajes» (apagado por defecto; las escenas antiguas pasan a apagado).
- **034:** con un hablante elegido (personaje o Narrador) y el campo vacío, el botón enviar se habilita y el modelo escribe **por ese hablante** (`allowEmptySend` en `MessageInputText`/`ChatPanel`/`ChatView`).
- **035:** interruptor por escena «Usar mi persona»: apagado, el prompt no la menciona, la conversación no se liga a ella y la barra no muestra «Yo» (se empieza como Narrador o el primer personaje). Además la barra respeta ahora «Incluir narrador» de la escena (antes el chip y las restricciones siempre lo asumían activo).
- **036:** comprobado: el prompt de escena ya solo usa nombre, descripción y personalidad de cada ficha (`Member` no tiene más campos); se añade un test que lo fija. La acotación `[The studio lights…]` no sale de la ficha: venía del prompt de la escena o de la descripción del personaje; no se reproduce con esta lógica.
- Nota: en LiteRT, los turnos sin mensaje tuyo hacen que la conversación se recree con el historial en cada turno (más lento, pero correcto).
- Test de lógica pura: `ScenarioTest` 12/12 OK (kotlinc embebido, sin las pruebas que dependen de Android). La parte de UI no se pudo compilar aquí: pendiente de GitHub Actions y re-prueba en el teléfono.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` — burbuja por turno, contexto pendiente, `saveContextMessage`, `sceneOptions`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt` — contexto sin respuesta, envío vacío con hablante, opciones de escena.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/SceneSpeakerBar.kt` — `showMe`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/{MessageInputText,ChatPanel,ChatView}.kt` — `allowEmptySend`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt` — `engineInput`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenarioStore.kt` — `usePersona`, `replyToUser`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/ChatRepository.kt` — `sceneOptions`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenarioScreens.kt`, `ScenariosViewModel.kt` — interruptores y persona opcional.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt` — 3 tests nuevos.
- `analisis/BUGS.md` — notas en BUG-032 a 036.

### BUG-039 y BUG-007: compartir la ficha como archivo .json (FileProvider)

**Qué y por qué:** BUG-039 y BUG-007 (Escalón 2, un solo commit). «Compartir» una ficha entregaba solo texto (`EXTRA_TEXT`), sin nombre ni extensión, y «Guardar en…» no creaba un `.json` válido. Ahora se escribe `Nombre.json` en la caché (`cache/shared/`) y se comparte con `FileProvider` + `EXTRA_STREAM` (`application/json`); el JSON sigue yendo también como texto, así que «Copiar texto» se conserva. Aplica a los tres puntos de compartir (lista, hoja de detalle y editor). El nombre se limpia de caracteres prohibidos (`ShareFileName`, test 3/3). **No** se hizo la variante `.png` con la tarjeta incrustada (era «opcional» en el bug). Pendiente de re-prueba en el teléfono.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterShare.kt` — nuevo.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ShareFileName.kt` — nuevo.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt` — tres llamadas.
- `Android/src/app/src/main/res/xml/file_paths.xml` — ruta `shared/`.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ShareFileNameTest.kt` — nuevo.
- `analisis/BUGS.md` — notas en BUG-039 y BUG-007.

### Escalon 1 cerrado: 008, 009, 010, 014, 019, 040 archivados; 041 a la tanda final

**Qué y por qué:** el humano re-probó en el teléfono y confirmó BUG-008, 009, 010, 019, 040 (presets de rendimiento y de muestreo) y 041; BUG-014 se da por cerrado (con el modelo completo solo sale «Modelo completo.», el aviso largo aparece cuando faltan piezas). Se mueven 008, 009, 010, 014, 019 y 040 a `BUGS_CERRADOS.md` y quedan en `BUGS.md` como línea de referencia. BUG-041 (biblioteca de voces) funciona pero se deja abierto en la «Tanda final» para pulirla. **Escalón 1 completo.** Quedan 12 abiertos.

**Archivos:**
- `analisis/BUGS.md` — referencias, tabla de escalones y recuento.
- `analisis/BUGS_CERRADOS.md` — seis bloques nuevos y filas en el resumen.

### BUG-041: biblioteca de voces de Pocket TTS (subir, grabar, nombrar, elegir)

**Qué y por qué:** BUG-041 (Escalón 1). Biblioteca de voces de Pocket TTS: ahora se pueden guardar varias voces con nombre. Pantalla «Voces» (diálogo): subir un `.wav` o grabar con el micrófono (24 kHz mono, máx. 30 s), escuchar la muestra, nombre (propuesto = nombre del archivo sin extensión), etiquetas fijas + una propia, guardar; lista con buscador por nombre/etiqueta, duración real, escuchar, probar con un texto editable (usa el modelo) y borrar con confirmación. Se elige como voz predeterminada («Biblioteca de voces» en Roleplay > Voz) o por personaje («Elegir voz»). Los `default.wav` y `char_*.wav` anteriores se incorporan solos como voces («Predeterminada», «Voz de personaje xxxx»). Se quita `TtsFiles.importVoice` (sustituido por `VoiceStore`). No se añadió el interruptor «Guardar como archivo de audio» de la referencia. Pendiente de re-prueba en el teléfono. Test de lógica pura: `VoiceLibraryTest` (9 OK, compilado con kotlinc embebido).

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceLibrary.kt` — nuevo, lógica pura (nombres, búsqueda, JSON, migración).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/VoiceStore.kt` — nuevo, almacén (`tts/voices.json` + `tts/voices/<id>.wav`).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/WavWriter.kt` — nuevo, WAV de la grabación.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsFiles.kt` — se elimina `importVoice`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/TtsManager.kt` — `speakAs` para probar una voz concreta.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/VoiceLibraryDialog.kt` — nuevo, pantalla de voces.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt` — voz predeterminada y voz de personaje usan la biblioteca.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/VoiceLibraryTest.kt` — nuevo.
- `analisis/BUGS.md` — nota en BUG-041.

### BUG-040: barra de presets (cargar / Nuevo / editar) en Rendimiento y Muestreo

**Qué y por qué:** re-prueba de BUG-040 en el teléfono: el preset de rendimiento se guardaba pero no había forma de cargarlo desde su diálogo. Además, en «Muestreo (GGUF)» la ficha «Custom» sobraba en la fila de Default/Creative/Precise (ocupaba espacio y siempre salía marcada). Se crea una barra de presets compartida estilo Layla: fichas para cargar, botón «Nuevo» (guarda los valores actuales con un nombre) y lápiz de edición; borrar solo se puede en modo edición y pide confirmación. «Custom» deja de ser una ficha: es el estado «valores tocados a mano» y se muestra en una línea de estado («Usando «X»» o «Valores personalizados (sin guardar)»). Se retiran los botones antiguos de guardar. No se añade importar/exportar: irá con la copia de seguridad (BUG-038). Pendiente de re-prueba en el teléfono.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/PresetBar.kt` — nuevo, barra compartida.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/SamplerDialog.kt` — usa la barra; sin ficha Custom.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/EnginePerfDialog.kt` — barra de presets de rendimiento (cargar/nuevo/borrar) en vez de la sección de guardado.
- `analisis/BUGS.md` — nota en BUG-040.

### 2026-11-22 — BUG-043: log persistente por sesión (sobrevive a cierres del proceso)

**Qué y por qué:** el humano notó que el log exportado «se pierde» al reiniciarse la app. Causa: una app solo puede leer el logcat de su propio proceso y ese buffer empieza de cero en cada arranque, así que tras un cierre (MIUI por memoria, deslizar para cerrar, crash) el log de «antes» ya no existía. Ahora se copia el logcat del proceso en vivo, filtrado, a `files/logs/session-<fecha>.log` (últimas 5 sesiones, trozos de ~1,5 MB), con cabecera (versión, dispositivo, motivo de la salida anterior), estado de memoria cada 20 s, avisos `onTrimMemory`/`onLowMemory`, hitos del motor GGUF (cargar, descargar, generar, parar) y el crash de Java. El reporte exportado incluye ahora la sesión actual y las 2 anteriores en lugar de `logcat -d`. El filtro descarta el ruido de MIUI/HWUI/Skia y los volcados JSON del gestor de modelos. Los crashes nativos siguen sin traza propia, pero la última línea de memoria/hito y el motivo de salida permiten distinguirlos de un cierre por memoria. Probado: `LogLineFilterTest` (5 OK); `PersistentLog` y `LogExporter` sin compilar (Android), pendientes del build.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/LogLineFilter.kt` — nuevo, filtro puro.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/PersistentLog.kt` — nuevo.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/LogExporter.kt` — `lastExitSummary`, sesiones en el reporte, crash al log.
- `Android/src/app/src/main/java/com/box/gallery/GalleryApplication.kt` — arranca `PersistentLog`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — hitos.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/LogLineFilterTest.kt` — nuevo.
- `analisis/BUGS.md` — BUG-042.

### 2026-11-20 — BUG-040: «Guardar como preset» en Rendimiento del motor (Escalón 1)

**Qué y por qué:** BUG-040 (Escalón 1). Decisión del humano: añadir un botón propio para guardar el rendimiento como preset (como el de temperatura). Se añade la sección «Guardar como preset» en «Rendimiento del motor»; guarda un `EnginePreset` solo de rendimiento que aparece en «Motores guardados» y se aplica por la vía existente. Pendiente de re-prueba en el teléfono.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/EnginePerfDialog.kt` — sección, campo de nombre y botón.
- `analisis/BUGS.md` — BUG-040 con parche aplicado.

### 2026-11-20 — BUG-010: «Sin personaje» en el cajón (Escalón 1)

**Qué y por qué:** BUG-010 (Escalón 1). Decisión del humano: renombrar. El grupo de chats cuyo personaje se borró pasa de «Personaje borrado» a «Sin personaje». Pendiente de re-prueba.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxDrawer.kt` — título del grupo.
- `analisis/BUGS.md` — BUG-010 con parche aplicado.

### 2026-11-20 — BUG-019: el benchmark avisa de que GGUF y LiteRT no son comparables (Escalón 1)

**Qué y por qué:** BUG-019 (Escalón 1). El benchmark mide en GGUF y en LiteRT con métodos distintos, así que sus cifras no se pueden comparar. Se elige etiquetarlo en vez de unificar la métrica: aviso en la pantalla «Benchmark de modelos» y aclaración en la prueba rápida GGUF. Solo texto de interfaz. Pendiente de comprobación visual.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BenchmarkAppScreen.kt` — aviso de no comparabilidad.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/QuickBenchDialog.kt` — aclaración en el texto.
- `analisis/BUGS.md` — BUG-019 con parche aplicado.

### 2026-11-20 — BUG-014: el error de importar la carpeta de voz lista los archivos esperados (Escalón 1)

**Qué y por qué:** BUG-014 (Escalón 1). El aviso al importar una carpeta de modelo de voz sin piezas reconocibles era genérico («No se encontraron archivos…») y confundía, sobre todo con las carpetas v2 de KevinAHM. Ahora lista los archivos exactos que se esperan y, si detecta nombres v2, explica que no se pueden importar tal cual y remite a «Descargar de Hugging Face». Pendiente de re-prueba en el teléfono.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PocketModelFiles.kt` — `EXPECTED_NAMES` y `noPartsMessage`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsSettingsDialog.kt` — usa el mensaje nuevo y lee los nombres de la carpeta.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/PocketModelFilesTest.kt` — 3 pruebas nuevas.
- `analisis/BUGS.md` — BUG-014 con parche aplicado.

### 2026-11-20 — BUG-009: la hamburguesa del inicio abre el cajón (Escalón 1)

**Qué y por qué:** BUG-009 (Escalón 1). La hamburguesa del inicio no abría el cajón (solo el gesto de deslizar). El botón sí estaba conectado a `drawerState.open()`, pero se dibujaba antes de la `Column` que ocupa toda la pantalla, así que esta se quedaba con los toques. Se mueve el botón después de la `Column` para que quede encima. Pendiente de re-prueba en el teléfono.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxHomeScreen.kt` — el `IconButton` del menú pasa a dibujarse encima.
- `analisis/BUGS.md` — BUG-009 con parche aplicado.

### 2026-11-20 — BUG-008: editar los recuerdos sin procesar (Escalón 1)

**Qué y por qué:** BUG-008 (Escalón 1). Los recuerdos «sin procesar» solo se podían borrar. Ahora cada nota tiene un botón ✏️ que abre un diálogo de edición; el cambio conserva el `id` y la fecha de la nota para no alterar el orden cronológico de las tandas del absorbedor, y un texto en blanco no se guarda. Test `editingRawNoteKeepsIdAndDate` (11 pruebas OK con kotlinc). Pendiente de re-prueba en el teléfono.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt` — botón y diálogo de edición, `editRaw` en el ViewModel.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RawMemory.kt` — `withEditedText`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RawMemoryStore.kt` — `updateText`.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/RawMemoryTest.kt` — test nuevo.
- `analisis/BUGS.md` — BUG-008 con parche aplicado.

### 2026-11-20 — Cerrar 011 y 016; aclarar el caso de 037 (solo documentación)

**Qué y por qué:** el humano confirmó en el teléfono que **011 funciona** (ficha y tarjeta con la persona activa) y que **016 funciona** (4.2c: GGUF→GGUF y LiteRT→GGUF sin «El modelo sigue cargando»). Se cierran los dos siguiendo la regla: bloque íntegro a `analisis/BUGS_CERRADOS.md` (con su fila en la tabla), línea de referencia en `analisis/BUGS.md`, contadores a **23 cerrados · 18 abiertos** y plan de pruebas al día. **No se tocó código.**

- **016, evidencia del log del 20/11 07:47:** no hay `Timeout esperando a que cargue` ni `no está listo tras … s`; la única línea de modelo es una limpieza correcta (`Cleaning up model 'gemma-4-E4B-it-qat-q4_0-heretic-Q4_0_PURE.gguf'` + `Clean up done` a las 07:47:02). `ApplicationExitInfo` no trae crashes nuevos: los cierres por `MiuiMemoryService` son del 19/11 y los del 20/11 00:04/00:12 son `OTHER`.
- **037, caso de la captura 07:46:** el usuario escribe `KIP: …` y responden `Narrator:`, `Tohru:` y `Psicólogo Digital:` en la misma burbuja. Es el comportamiento que `ScenePromptBuilder.userTurnRestriction` define para un turno **del usuario** (permite a todos los demás hablantes + narrador), es decir, lo que debe cambiar **BUG-033**; no reproduce el fallo de los alias del narrador. Queda abierto y el humano lo trabajará más adelante.

**Archivos exactos:**
- `analisis/BUGS.md`
- `analisis/BUGS_CERRADOS.md` (además se completan los bloques de **015** y **030**, que se habían quedado solo como línea de referencia en el commit anterior: ahora tienen su entrada íntegra y su fila en la tabla, 23/23)
- `analisis/PLAN_PRUEBAS.md`
- `analisis/CAMBIOS.md`

**Estado:** `analisis/PRUEBAS.md` y los submódulos, sin tocar.

---

### 2026-11-19 — Plan de pruebas al día tras el Escalón 0

**Qué y por qué:** `PLAN_PRUEBAS.md` seguía listando como pendientes re-pruebas que el humano ya pasó (2.1b, 5.4b) y un 4.2b que ahora se replantea como 4.2c. Se mueven las verificadas al archivo de abajo, se añade una sección «Escalón 0» con el estado real (015, 021, 025, 026 y 030 OK; 011, 016 y 037 pendientes) y se describe qué debe traer el log si 4.2c vuelve a fallar. Solo documentación.

**Archivos exactos:**
- `analisis/PLAN_PRUEBAS.md`
- `analisis/CAMBIOS.md`

---

### 2026-11-19 — BUG-016: pedir la (re)carga del modelo si el envío se queda esperando

**Qué y por qué:** la re-prueba 4.2b del 19/11 mostró que ya no sale "Session re-initialized", pero el envío podía quedarse hasta 180 s esperando un motor que figuraba como `INITIALIZED` sin estarlo y acabar en «El modelo sigue cargando (…). Vuelve a enviar el mensaje en unos segundos.» (GGUF→GGUF y LiteRT→GGUF). Dos cambios:

- `ModelManagerViewModel.initializeModel` ya no se fía solo del estado: si dice `INITIALIZED` pero `model.runtimeHelper.isModelReady(model)` es falso, registra el aviso y **recarga** en vez de saltarse la carga.
- `LlmChatViewModel.generateResponse` acepta `onModelStuck`; a los 15 s (y como máximo 3 veces) deja en el log el estado real (`instancia=`, `inicializando=`) y pide una reinicialización, en vez de esperar a ciegas. `LlmChatScreen` conecta el callback a `initializeModel`.

**Archivos exactos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`
- `analisis/BUGS.md`

**Estado:** compilado (`:app:assembleDebug` OK). Pendiente de re-prueba en el teléfono (4.2c). No se ha tocado ningún submódulo.

---

### 2026-11-19 — BUG-011: la ficha y la tarjeta muestran la persona activa en `{{user}}`

**Qué y por qué:** el humano confirmó que el chat ya funciona («4 funciona correctamente, lo prefiero así»), pero quedaba un resto: la vista previa de la tarjeta de personaje sustituía `{{user}}` por el literal `User` en vez de por la persona activa, porque `RoleplayScreen` pasaba el nombre fijo `DEFAULT_USER_NAME`. Ahora `RoleplayScreen` calcula `activePersonaName` desde `viewModel.personas` (la persona con `isActive`, o `User` si no hay ninguna) y lo pasa como `userName` a `CharacterLibrary` y `CharacterDetailSheet`, que lo usan al llamar a `CharacterPromptBuilder.applyMacros`. Las llaves simples (`{user}`) siguen siendo literales por decisión del humano (sintaxis SillyTavern).

**Archivos exactos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterLibrary.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterDetailSheet.kt`
- `analisis/BUGS.md`

**Estado:** compilado (`:app:assembleDebug` OK). Pendiente de re-prueba visual en el teléfono.

---

### 2026-11-19 — Cierre del Escalón 0: 015, 021, 025, 026 y 030 verificados

**Qué y por qué:** con las re-pruebas del humano del 19/11 se cierran cinco bugs del Escalón 0. Siguiendo la regla nueva, **no se marca ✅ dentro del texto**: se mueve el bloque íntegro a `analisis/BUGS_CERRADOS.md` (con su ancla y su fila en la tabla resumen) y en `analisis/BUGS.md` queda solo una línea de referencia. Quedan abiertos 011 (tarjeta recién parcheada), 016 (refuerzo 4.2c) y 037 (falta el caso concreto).

- **BUG-015** (plantilla de turnos GGUF): 2.1b OK en GGUF y LiteRT; el recorte de respuestas largas es BUG-029, aparte.
- **BUG-021** (rotación): 5.4b OK con y sin generación, en ambos motores. Commit `0ab2979`.
- **BUG-025** (ClassCastException al limpiar GGUF de AgentChat): el log exportado del 19/11 22:02:37 muestra `Cleaning up model 'gemma-4-E4B-it-Q4_K_M.gguf'` + `BoxLlamaCppModelHelper: Clean up done` sin excepción. Commit `c3374e8`.
- **BUG-026** (NoSuchMethodError del TTS): la voz con Pocket funciona y el log de la sesión no trae el `SIGABRT`. Commit `a037faf`.
- **BUG-030** (Scudo al cerrar GGUF): sin crash nativo nuevo el 19/11 tras el cierre atómico y las esperas acotadas. Commits `0354818`, `79eb6b4`.

**Archivos exactos:**
- `analisis/BUGS.md`
- `analisis/BUGS_CERRADOS.md`
- `analisis/CAMBIOS.md`

**Estado:** solo documentación; el código de esos cinco bugs ya estaba compilado y probado. `analisis/PRUEBAS.md` no se ha tocado.

---

### 2026-11-19 — Orden de ejecución por esfuerzo en `BUGS.md` (solo documentación)

**Qué y por qué:** el humano gestiona los prompts y pidió atacar primero lo fácil y dejar lo difícil al final. Se añade a `analisis/BUGS.md` una sección «Orden sugerido» con 4 escalones (0 = verificación gratis → 3 = duros/nativos) y una línea `Esfuerzo / Escalón / nota` en las 25 entradas vivas, para que un modelo nuevo no tenga que deducir el orden ni reabrir el histórico. **No se tocó código** y el punto de partida elegido es el Escalón 0 (8 dudosos, solo re-prueba).

**Archivos exactos:**
- `analisis/BUGS.md`
- `analisis/CAMBIOS.md`

---

### 2026-11-19 — Reordenar la documentación de bugs: activos vs. cerrados (solo `.md`)

**Qué y por qué:** el humano pidió mantener el sistema de documentos con los bugs **activos** y mover los **cerrados** a otro archivo sin borrarlos, para decidir después si conviene consultarlo. Triaje de los 41 IDs: **16 cerrados · 8 dudosos · 17 abiertos** (HEAD `ca51c23c`, rama `fase1-rendimiento`). **No se tocó código.**

- `analisis/BUGS.md`: los 16 bloques cerrados se sustituyen por una línea de referencia con ancla a su entrada del histórico; conserva los 25 activos/dudosos con su texto literal.
- `analisis/BUGS_CERRADOS.md` (nuevo): los 16 bloques originales íntegros, con un resumen de cierre (commit o verificación en dispositivo). Se consulta solo si se quiere auditar un cierre.
- `analisis/PLAN_PRUEBAS.md`: las 8 re-pruebas ya verificadas se mueven a «🗄️ Re-pruebas verificadas» al final; arriba queda solo lo pendiente. La casilla 5.5b (BUG-022) se marca como OK: el humano verificó el 19/11 a las 09:36 que el reporte incluía el stack nativo. El inventario pasa de 24 a 41 IDs.
- `AGENTS.md`, `README.md`, `analisis/MEMORIA.md`: enlaces al nuevo archivo; la base de AGENTS.md se corrige a Box 1.0.12 (`8d6503a8`) y MEMORIA.md anota que BUG-002 ya está verificado.

**Archivos exactos:**
- `AGENTS.md`
- `README.md`
- `analisis/BUGS.md`
- `analisis/BUGS_CERRADOS.md`
- `analisis/PLAN_PRUEBAS.md`
- `analisis/MEMORIA.md`
- `analisis/CAMBIOS.md`

---

### 2026-11-19 — Limpieza: 56 imports sin uso en 25 archivos

**Qué y por qué:** limpieza de código: se quitan **56 imports sin uso en 25 archivos** (`app/src/main`, `app/src/test` y `smollm/src/main`). Solo se eliminan líneas `import`; no cambia ningún comportamiento. Criterio conservador: se borra un import solo si su nombre no aparece **en ningún sitio** del resto del archivo (ni en código ni en comentarios/KDoc), se excluyen los imports de operadores y delegados que se usan sin nombrarlos (`getValue`, `setValue`, `provideDelegate`, `invoke`…) y los comodín. **No compilado con Gradle** (la nube no puede): si algún import faltara, el compilador lo señalará y se restaura esa línea.

**Archivos:**
- `Android/src/app/src/main/java/com/box/gallery/MainActivity.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/SkillManagerBottomSheet.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/mobileactions/MobileActionsViewModel.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/HfApi.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RawMemory.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/security/AppLockManager.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/security/SecurityAuditLog.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/security/SecurityUtils.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/apps/BoxApps.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/benchmark/BenchmarkResultsViewer.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxSettingsScreen.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/HomeScreen.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/imagegen/ImageGenViewModel.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelImportDialog.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/ModelManagerViewModel.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/navigation/GalleryNavGraph.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterDetailSheet.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterLibrary.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenarioScreens.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/whisper/WhisperScreen.kt`
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/whisper/WhisperViewModel.kt`
- `Android/src/smollm/src/main/java/com/jegly/offlineLLM/smollm/SmolLM.kt`

### 2026-11-19 — BUG-011: macros solo con sintaxis SillyTavern (se revierten las llaves simples)

**Qué y por qué:** decisión del humano: las macros siguen la sintaxis de SillyTavern, solo `{{char}}`/`{{user}}` (y `<BOT>`/`<USER>`). Se revierte el soporte de llaves simples (`{user}`) añadido antes en BUG-011; se mantiene la sustitución de macros al **mostrar** descripción, personalidad y escenario en la hoja de detalle y en la biblioteca. Una ficha con `{user}` lo muestra y lo envía literal (se corrige a mano en la ficha).

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterPromptBuilder.kt` — `MACRO` vuelve a la sintaxis original.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/CharacterPromptBuilderTest.kt` — `replacesSingleBraceMacros` → `singleBracesAreNotMacros`.
- `analisis/BUGS.md` — nota de BUG-011 corregida.

### 2026-11-19 — BUG-011: macros {user}/{char} (también con llaves simples) sustituidas en fichas, biblioteca y prompt

**Qué y por qué:** BUG-011. Las macros de llaves simples (`{user}`, `{char}`, `{bot}`) que usan algunas fichas (Tohru) no se reconocían ni en la interfaz ni en el prompt, y la hoja de detalle y la biblioteca mostraban los textos sin sustituir macros.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterPromptBuilder.kt` — `MACRO` acepta llaves simples y `{{bot}}`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterDetailSheet.kt` — descripción, personalidad y escenario con macros sustituidas.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/CharacterLibrary.kt` — vista previa con macros sustituidas.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/CharacterPromptBuilderTest.kt` — test `replacesSingleBraceMacros`.
- `analisis/BUGS.md` — BUG-011 ✅.

### 2026-11-19 — BUG-037: el filtro de escenas reconoce Narrador/Narradora

**Qué y por qué:** BUG-037 (hallazgo de la revisión de código). La interfaz muestra "Narrador" y el modelo suele responder `Narrador:`, pero el filtro de escenas solo conocía `Narrator`, así que un bloque del narrador no permitido se colaba como si fuera del personaje anterior. Ahora `headerSpeaker` reconoce `Narrator`, `Narrador` y `Narradora` y devuelve el nombre canónico (solo si la escena tiene narrador).

**Verificación:** test nuevo `filterRecognisesSpanishNarratorAlias`: falla con el código anterior y pasa con el nuevo (8 pruebas de `ScenarioTest` sin las de JSON, que dependen de Android). No compilado con Gradle.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt` — alias del narrador en `headerSpeaker`.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt` — test nuevo.
- `analisis/BUGS.md` — BUG-037 ✅.

### 2026-11-19 — BUG-027 descartado y BUG-041 (biblioteca de voces de Pocket TTS)

**Qué y por qué:** el humano aclaró que las capturas de "Pocket TTS / Voces" eran de **Layla** (referencia de funcionalidad), no del fork. En el fork subir el `.wav` funciona; lo que falta es **guardar varias voces con nombre y etiquetas**. BUG-027 se descarta como fallo de importación y se abre BUG-041 (biblioteca de voces). No se toca código.

**Archivos:**
- `analisis/BUGS.md` — BUG-027 pasa a ✅ (descartado) y se añade BUG-041 con las funciones de referencia y el diseño propuesto (`VoiceStore`).

### 2026-11-19 — Revisión de la Tanda 2/3 y registro de la tanda final de roleplay (BUG-032 a BUG-040)

**Qué y por qué:** revisión de los 16 commits de OpenCode (`1dda4fd`…`5995f15`: BUG-022 ampliado, BUG-031/I-6 LiteRT, BUG-003/004/005/006, BUG-018, BUG-023, BUG-028, BUG-007) y registro de las re-pruebas del humano del 19/11 como **"Tanda final — roleplay de grupo, copias y compartir"** (BUG-032 a BUG-040) en `analisis/BUGS.md`. No se toca código.

**Revisión:** los cambios son coherentes con lo documentado. Observaciones, sin bloquear: (1) `LlmChatModelHelper.cleanUp` ahora ejecuta `onDone` en un hilo propio cuando se llama desde el principal (antes era síncrono); los llamadores solo actualizan estado, pero conviene vigilarlo si aparece algún fallo de hilos; (2) el filtro de escenas no reconoce `Narrador:` (solo `Narrator`) → BUG-037, comprobado con una prueba en JVM del `ScenePromptBuilder`; (3) las pruebas con el motor LiteRT y la interfaz solo se pueden confirmar en el teléfono (ya verificadas por el humano en 2.4/2.4b/4.4b/5.6b). No pude compilar con Gradle desde la nube.

**Tanda final registrada:** Aleatorio sustituye en vez de añadir (BUG-032), el mensaje del usuario dispara respuesta de todos (BUG-033), enviar vacío con hablante elegido (BUG-034), persona opcional (BUG-035), solo nombre/descripción/personalidad (BUG-036), alias del Narrador (BUG-037), copia que fusiona y con selector (BUG-038), compartir como archivo `.json`/`.png` (BUG-039, reabre BUG-007) y botón de presets de rendimiento (BUG-040). Incluye el modelo objetivo del chat de escena y cómo lo resuelve SillyTavern (modo Manual + Swap).

**Archivos:**
- `analisis/BUGS.md` — nueva sección "Tanda final", notas en BUG-007 y BUG-023.

### 2026-11-19 — Re-pruebas en teléfono de la Tanda 3 (2.4, 2.4b, 4.4b, 5.6b, 4.1c y BUG-007)

**Qué y por qué:** se instaló el APK compilado tras el commit `6492a7f` (`Android/src/app/build/outputs/apk/debug/app-debug.apk`) en el Xiaomi 2311DRK48G (Android 16) mediante depuración inalámbrica (`adb pair` + `adb connect`, puerto de emparejamiento 33077) y se ejecutaron las re-pruebas pendientes. Resultados reales:

- **2.4 / 2.4b (escenas):** al editar "El Final" aparecen los chips `#ai`, `#anime`, `#ciencia ficción`, `#fantasía`, `#femenino`, `#magia`, `#robot`; al tocar `#ai` y guardar, la lista se refresca sola mostrando `#fantasía #ciencia ficción #ai` (y al quitarlo, desaparece). Escribiendo como **Tohru**, el único mensaje de usuario visible fue `Tohru: Hola` (sin burbuja con la instrucción oculta) y la IA respondió solo como **Narrador, KIP y Akiko Fujimoto**, sin hablar por Tohru. "🎲 Aleatorio" con el campo vacío generó únicamente un bloque `KIP:` y ninguna burbuja de usuario. Al tocar las flechas de regeneración no hubo crash. El turno tardó 95.8 s hasta terminar (1.er token 36.5 s, ~4.3 frag/s, contexto 43 %).
- **4.4b (presets):** se creó el motor guardado `PRUEBA` con 2 hilos, se cambió a 7 y al aplicar el preset volvió a 2; batch (64), ubatch (512), flash (Auto) y KV (f32) quedaron intactos. El perfil de prueba se borró y los hilos se restauraron a 0 (automático).
- **5.6b (copia):** "Restaurar copia" abrió el selector del sistema, se importó `box-roleplay-prueba.zip` y apareció el aviso "Se restauraron 4 personajes": los 4 originales pasaron a ser 8. Los avatares se recrearon con ids nuevos (3 PNG nuevos con los mismos tamaños) y `box_chat.db-wal` se actualizó. Los 4 duplicados de prueba se borraron después, dejando los personajes originales.
- **4.1c (HF):** en `google/gemma-4-E4B-it-qat-q4_0-gguf`, la etiqueta "✔ cabe bien" aparece en su **propia línea** bajo `4.80 GB · Q4_0`, sin pegarse a los metadatos ni al botón Descargar.
- **BUG-007 (compartir):** el menú "Compartir" de una ficha abre el `ACTION_SEND` con el JSON `chara_card_v2`, el botón "Copiar texto" y el destino "Guardar en...". Queda confirmado en dispositivo: no hace falta pasar a `FileProvider`.

**Archivos:** sin cambios de código. `analisis/CAMBIOS.md` — esta entrada; `analisis/BUGS.md` — estados ✅ con fecha de verificación; `analisis/PLAN_PRUEBAS.md` — casillas de re-prueba marcadas.

### 2026-11-19 — BUG-007: confirmado en código, sin cambios (queda re-prueba en dispositivo)

**Qué y por qué:** se ha vuelto a revisar `ui/roleplay/RoleplayScreens.kt` (~185-192 y ~226-233): "Compartir" ya lanza `ACTION_SEND` con `type = "application/json"`, `EXTRA_TEXT` con el JSON de la tarjeta y `EXTRA_SUBJECT` con `<nombre>.json`, a través de `Intent.createChooser`. No hay diálogo propio ni texto no guardable en el código actual, así que **no se toca código**: la única duda (si el destino elegido permite guardar el archivo) solo se puede resolver en el teléfono. Si la prueba 4.1c/5.6 confirma que no se puede guardar, se cambiará a exportar `.json` en caché + `FileProvider`, como hace la copia `.zip`.

**Archivos:** sin cambios de código. `analisis/CAMBIOS.md` — esta entrada; `analisis/BUGS.md` — nota de confirmación.

### 2026-11-19 — BUG-028: hueco estable para la etiqueta de holgura del navegador HF

**Qué y por qué:** la etiqueta ("✔ cabe bien" / "justo" / "demasiado grande") compartía fila con los metadatos y el botón Descargar, así que quedaba pegada al texto, lejos o recortada según la longitud de los metadatos. Ahora los metadatos se limitan a dos líneas con ellipsis y separación de 8 dp del botón, y la etiqueta va en su **propia línea** con 4 dp de separación superior y una sola línea; se conservan los colores de BUG-020 y no se tocan los umbrales de `HfApi.fit()`. Sin tests nuevos (cambio de UI); compila.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/HfBrowserScreen.kt` — etiqueta en línea propia y metadatos acotados.
- `analisis/BUGS.md` — BUG-028 ✅.
- `analisis/CAMBIOS.md` — esta entrada.

### 2026-11-19 — BUG-023: UI para restaurar una copia de personajes

**Qué y por qué:** la exportación .zip funcionaba pero no había forma de restaurarla desde la app, aunque el backend (`CharacterRepository.importAnyFromUri()`, que detecta .zip y empareja `.json` con `.avatar.png`) ya existía. Se añade la tarjeta "Restaurar copia" en Configuración con `OpenDocument` para `.zip`, `.json` y `.png`, y un método `RoleplayViewModel.importFromSettings()` que devuelve el resultado sin usar el canal de mensajes de la biblioteca. El importador crea ids nuevos: por defecto **duplica** en vez de sobrescribir (opción segura). El texto no promete chats ni escenas porque el .zip solo contiene personajes y avatares. Sin tests nuevos (cambio de UI); compila.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxSettingsScreen.kt` — tarjeta de restauración, launcher y estado propio.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayViewModel.kt` — `importFromSettings(uri)` con mensaje propio.
- `analisis/BUGS.md` — BUG-023 ✅.
- `analisis/CAMBIOS.md` — esta entrada.

### 2026-11-19 — BUG-018: los presets de motor guardan y restauran el rendimiento

**Qué y por qué:** los presets solo guardaban modelo, visión, persona y muestreo; al aplicarlos no se restauraban hilos, batch, flash attention, KV, etc. Se amplía `EnginePreset` con los diez campos de `EnginePerfSettings` como **anulables** (`null` = "no cambiar"), de modo que los presets antiguos siguen cargando sin sobrescribir los ajustes actuales. La codificación solo escribe los campos guardados. Se unifica la aplicación en `EngineApply.applyBasics()` (antes `BoxInferenceScreen` tenía su propia copia parcial) y se usa tanto al aplicar un preset general como uno de personaje. Nota de realidad: el inventario citaba `EnginePerfStore.kt` y `ui/modelmanager/EnginePerfDialog.kt`, pero los archivos reales son `EnginePerfSettings.kt` y `ui/roleplay/EnginePerfDialog.kt`; el diálogo no se tocó porque solo edita los ajustes vigentes. Tests de ida/vuelta JSON, presets antiguos y sobreescritura parcial (4 en `EnginePresetTest`, todos pasan).

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/EnginePreset.kt` — campos de rendimiento anulables + codificación/decodificación tolerante.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/EnginePerfSettings.kt` — `overriddenBy(preset)` (solo sobrescribe lo guardado y sanea).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/CharacterEngineStore.kt` — `EngineApply.applyBasics` aplica visión + rendimiento + muestreo.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/BoxInferenceScreen.kt` — guarda el rendimiento en el preset y aplica por la vía compartida.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/EnginePresetTest.kt` — nuevos tests.
- `analisis/BUGS.md` — BUG-018 ✅.
- `analisis/CAMBIOS.md` — esta entrada.

### 2026-11-19 — BUG-006: chips con las etiquetas ya usadas en escenas y personajes

**Qué y por qué:** los editores de escena y de personaje solo tenían un campo de texto libre para las etiquetas, así que no se veían las ya existentes. Se añade un componente compartido `TagChips` (lógica pura + `FlowRow` de `FilterChip`) que muestra las etiquetas usadas en escenas y personajes, sin duplicados (ignorando mayúsculas) y en orden alfabético; al tocar una se añade o quita del campo, que sigue admitiendo texto nuevo. `RoleplayViewModel` expone las escenas del store singleton para alimentar los chips del editor de personajes. Tests de la lógica (`TagChipsTest`, 2 pasan).

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/TagChips.kt` — nuevo componente compartido y funciones puras `collect`/`toggle`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenarioScreens.kt` — chips en el editor de escenas (etiquetas de escenas + personajes).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayScreens.kt` — chips en el editor de personajes.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/RoleplayViewModel.kt` — expone `scenarios` del store para los chips.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/ui/common/TagChipsTest.kt` — nuevo test de la lógica de etiquetas.
- `analisis/BUGS.md` — BUG-006 ✅.
- `analisis/CAMBIOS.md` — esta entrada.

### 2026-11-19 — BUG-003 + BUG-004: instrucción de turno oculta y un solo hablante en escenas

**Qué y por qué:** la instrucción `(Next message: write only as X.)` se creaba como un `ChatMessageText` de SIDE USER: se pintaba como burbuja y se guardaba en la base de datos (BUG-003). Además el system prompt solo pedía "Only write for the characters listed" y el modelo ignoraba la restricción, contestando como narrador + todos los personajes (BUG-004). Se arreglan juntos porque comparten el mismo flujo de envío. Ahora la instrucción viaja en `SendMessageTrigger.promptSuffix` y se concatena al `input` del motor **sin crear mensaje ni persistirlo**; el botón "🎲 Aleatorio" dispara un turno con mensaje vacío (solo el sufijo). Se añade una restricción fuerte de turno, un post-filtro de bloques `Nombre:` no permitidos aplicado durante el streaming (reemplazando el contenido, para que el texto pueda encoger) y se reutiliza la restricción al regenerar/swipe. `ScenarioTest` cubre el filtro con Narrator + KIP + Akiko, encabezados markdown, texto sin nombre y deducción del hablante desde una respuesta anterior.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenePromptBuilder.kt` — `TurnRestriction`, `restriction()`, `userTurnRestriction()`, `restrictionForReply()`, `filterReply()` e instrucción de turno reforzada.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatView.kt` — `SendMessageTrigger` con `promptSuffix` y `restriction`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/common/chat/ChatViewModel.kt` — `setLastTextMessageContent()` (reemplazo, no concatenación).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` — `generateResponse(promptSuffix, sceneRestriction)`, `engineInput` para prompt y motor, filtro en streaming, `runAgain`/`regenerateLast` con la misma restricción.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatScreen.kt` — Aleatorio sin mensaje visible y restricción según el hablante elegido.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/ScenarioTest.kt` — nuevos tests de restricción y filtro (8 pasan).
- `analisis/BUGS.md` — BUG-003 y BUG-004 ✅.
- `analisis/CAMBIOS.md` — esta entrada.

### 2026-11-19 — BUG-005: una sola fuente observable para las escenas (la lista se refresca al guardar)

**Qué y por qué:** guardar una escena en el editor no refrescaba la lista: son destinos de navegación distintos y cada uno recibía su propia instancia de `ScenariosViewModel`, con su propio `MutableStateFlow` cargado una sola vez. El guardado escribía bien `scenarios.json`, pero el `refresh()` ocurría en la instancia del editor. Ahora `ScenarioStore` es un **singleton de Hilt** y la **única fuente observable**: mantiene una caché en memoria y publica `scenarios: StateFlow<List<Scenario>>`, que se recarga tras cada `save`/`delete` (y en el arranque). `ScenariosViewModel` ya no tiene estado propio de escenas: expone el `StateFlow` del store. `ChatRepository.sceneMemberNames()` también recibe el store por inyección (antes creaba una instancia suelta).

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/ScenarioStore.kt` — `@Singleton @Inject`, caché + `StateFlow` `scenarios`, `reload()` tras cada escritura.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/scenarios/ScenariosViewModel.kt` — recibe `ScenarioStore` por inyección y expone su `StateFlow` (sin `_scenarios` propio).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/local/ChatRepository.kt` — `ScenarioStore` inyectado en el constructor.
- `analisis/BUGS.md` — BUG-005 ✅.
- `analisis/CAMBIOS.md` — esta entrada.

### 2026-11-19 — Revisión de cara a la Tanda 3: causas verificadas de BUG-005, 006, 023 y anclas de 003/004/007/018

**Qué y por qué:** antes de abrir el chat de la Tanda 3 se revisó el estado real (`150516b`, árbol limpio, local y GitHub sincronizados) y el código de los bugs que toca esa tanda. **No se tocó código de producción**: solo se afinan las entradas de `analisis/BUGS.md` con lo verificado, para que el siguiente chat no rediagnostique ni invente.

**Hallazgos de la revisión:**
- **BUG-005** (causa localizada): `ScenariosScreen` y `ScenarioEditorScreen` son destinos de navegación distintos y cada uno crea su propia instancia de `ScenariosViewModel`; el editor refresca su `_scenarios` y la lista nunca se entera, aunque `store.save()` y `refresh()` funcionan.
- **BUG-006**: el editor de **personajes tampoco** tiene chips de etiquetas (solo un campo de texto separado por comas), así que no hay patrón que copiar: hay que crear el componente de chips.
- **BUG-023**: el backend de restauración **ya existe** (`CharacterRepository.importAnyFromUri` detecta el .zip y empareja avatares; `RoleplayViewModel.import(uri)` lo expone). Falta **solo la UI**. Corregido además el alcance del .zip: contiene **personajes y avatares, no chats** (la entrada decía "+ chats").
- **BUG-003**: el mecanismo es `SendMessageTrigger` + `ChatMessageText` visible; no hay soporte de mensajes ocultos. Se documentan las dos vías (sufijo de prompt en el trigger o mensaje `hidden`).
- **BUG-004**: se confirma que el system solo pide "Only write for the characters listed" y que el post-filtrado por líneas `Nombre:` es viable.
- **BUG-007**: el código actual ya usa `ACTION_SEND` con JSON; queda confirmar en dispositivo si el destino permite guardarlo como archivo.
- **BUG-018**: se listan los campos exactos de `EnginePerfSettings` que faltan en el preset.

**Archivos:**
- `analisis/BUGS.md` — notas de verificación en BUG-003, BUG-004, BUG-005, BUG-006, BUG-007, BUG-018 y BUG-023.
- `analisis/CAMBIOS.md` — esta entrada.

### 2026-11-19 — BUG-031 y BUG-022 verificados en el teléfono; la línea de estado deja de decir "cargando modelo…" al generar

**Qué y por qué:** el humano confirma que BUG-031 ya funciona con normalidad en el teléfono (varias respuestas cortadas a mitad seguidas de respuestas correctas). Se marcan como verificados BUG-031 y BUG-022 en `analisis/BUGS.md`. Además, en la captura de las 10:51 se ve `⏳ cargando modelo…` **mientras el modelo está generando**: `generateResponse` escribe "⏳ cargando modelo…" antes del bucle de espera y no lo restaura al salir, así que la etiqueta se quedaba hasta el `done`. Se vuelve a poner "⏳ procesando…" justo después del bucle.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` — línea de estado tras la espera al modelo.
- `analisis/BUGS.md` — BUG-031 ✅ (verificado 19/11) y BUG-022 ✅ (verificado 19/11) con la evidencia.
- `analisis/CAMBIOS.md` — esta entrada.

### 2026-11-19 — BUG-022: nombres completos de motivo en `ApplicationExitInfo`

**Qué y por qué:** el reporte `box-log-20261119-093634.txt` ya trae la sección nueva y **detecta el force-stop** (`2026-11-19 09:02:03 · USER_REQUESTED (cierre forzado) · descripción: [FORCE STOP] stop com.box.gallery due to from process:com.miui.securitycenter`), pero dos entradas salían como `motivo 16`. Verificado con `javap` sobre `android-37.0/android.jar`: `16 = REASON_PACKAGE_UPDATED` (las instalaciones del APK a las 09:00:33 y 09:34:57). Se añaden también `REASON_DEPENDENCY_DIED` (12), `REASON_FREEZER` (14) y `REASON_PACKAGE_STATE_CHANGE` (15) para no dejarlos como número.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/LogExporter.kt` — `exitReasonName()`.
- `analisis/CAMBIOS.md` — esta entrada.

### 2026-11-19 — BUG-031 (segunda ronda): la conversación no se recreaba tras cancelar porque se creía "en sincronía"

**Qué y por qué:** la primera ronda (`6d7f304`) no arregló el bug en el teléfono. El log `box-log-20261119-093634.txt` (APK con `ea50de1`) lo explica sin ambigüedad:

- No aparece **ni una** línea `Resetting conversation with …` en todo el turno fallido: el chat **no** recreó la conversación.
- Las respuestas vacías tardan **503.0 ms** y **511.0 ms**; 500 ms son el `delay(500)` de `LlmChatViewModel.generateResponse`. El turno real dura ~3 ms: el motor termina al instante sin emitir un solo token.
- La captura lo confirma: `¡Hola! Estoy muy` cortado a los 6.9 s y después dos burbujas vacías.

Causa: `applySystemPromptIfNeeded` solo resetea si `needsReset`; con el historial creciendo de dos en dos, `inSync` seguía siendo `true` y se reutilizaba la misma `Conversation` de LiteRT, que **queda inservible al cancelarla** (LiteRT-LM 0.18.1). Por eso el fallo duraba hasta reiniciar la app.

**Cambios:**
1. `LlmChatModelHelper`: nueva marca por modelo `cancelledTurns`. `stopResponse()` la activa (es el botón de parar) y `consumeCancelled(model)` la consume una sola vez. Se limpia al recargar el motor completo.
2. `LlmChatViewModel.applySystemPromptIfNeeded`: si la marca está activa, `needsReset` pasa a `true` y se llama a `resetConversationWithHistory` (cancelar + esperar + cerrar + recrear con historial, ya bajo el candado de la primera ronda) antes del siguiente envío.
3. Detección de respuesta vacía **por caracteres**, no por callback: LiteRT puede llamar a `onMessage` con un mensaje vacío; eso creaba la burbuja vacía y además hacía que la comprobación anterior no saltara. Ahora, si no se entregó ningún carácter, se marca el modelo y se reporta error.
4. `runInference` comprueba `conversation.isAlive` antes de enviar (evita enviar sobre una conversación cerrada) y deja una traza por turno: `Turno LiteRT '<modelo>': N caracteres en X ms (…, stop=…)`.
5. `handleError` quita la burbuja de texto vacía si quedó una.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt` — `cancelledTurns`, `consumeCancelled`, `stopResponse`, comprobación de `isAlive`, detección por caracteres y trazas.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` — `consumeCancelled` en `needsReset` y limpieza de la burbuja vacía.
- `analisis/BUGS.md` — BUG-031 con la segunda ronda documentada.
- `analisis/CAMBIOS.md` — esta entrada.

**Pendiente:** re-prueba en el teléfono (enviar → cancelar a mitad → enviar). En el log deben verse `Cancelación manual de '…': se recreará la conversación al reenviar` y `Conversación de '…' cancelada: se recrea con el historial`.

### 2026-11-19 — BUG-022: `ApplicationExitInfo` incluye también el cierre forzado desde el sistema

**Qué y por qué:** el log `box-log-20261119-090208.txt` (force-stop de las 09:01, exportado a las 09:02) **no traía el apartado "Crash nativo (ApplicationExitInfo)"**. Dos causas: (1) el APK instalado es anterior al cambio `1dda4fd`; (2) aun con el cambio, el filtro solo aceptaba crashes (`CRASH_NATIVE`, `CRASH`, `ANR`, `SIGNALED`, `LOW_MEMORY`) y un cierre forzado del usuario llega como `REASON_USER_REQUESTED`, así que la sección se habría generado vacía y no se habría impreso. Se cambia el filtro: ahora se excluyen solo las salidas normales (`REASON_EXIT_SELF`, `REASON_UNKNOWN`) y se listan las últimas 8 con nombre legible del motivo, hora, estado, pid, **proceso** y descripción (más la traza en Android 12+). Se añade `exitReasonName()` para no repetir el `when` dentro del bucle.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/LogExporter.kt` — `nativeExitReasons()` sin filtro de crashes y con `processName`; `exitReasonName()` nuevo.
- `analisis/BUGS.md` — BUG-022: se documenta que el force-stop también aparece.
- `analisis/CAMBIOS.md` — esta entrada.

**Verificado en el log adjunto:** el proceso actual arranca a las 09:02:05 y el reporte se genera a las 09:02:08; **no queda ninguna línea de las 09:01** en "logcat (últimas líneas)" porque una app solo puede leer sus propios logs (el force-stop mató el proceso anterior). Tampoco hay ningún mensaje del motor LiteRT ni de "falla de escritura": los únicos crashes del buffer `crash` son del 16/11 (`libllama.so`) y del 17/11 (`liblitertlm_jni.so` 07:18, TTS 13:36/13:37, Scudo 15:23/15:27/15:30).

### 2026-11-19 — BUG-031 (refuerzo): liberar la petición si el envío falla en seco

**Qué y por qué:** `LlmChatModelHelper.runInference` registra una `CompletableFuture` por turno para poder esperarlo al resetear/limpiar. Si `conversation.sendMessageAsync` lanzaba una excepción síncrona, la petición quedaba registrada para siempre y el turno siguiente esperaba los 10 s de `AWAIT_GENERATION_MS` antes de continuar. Ahora el envío va en `try/catch` y llama a `finish(e)`, que libera la petición y reporta el error por el camino normal.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt` — `sendMessageAsync` protegido; `finish(e)` si falla.
- `analisis/CAMBIOS.md` — esta entrada.

### 2026-11-19 — I-6/BUG-031: candado del motor LiteRT, espera al turno cancelado y respuesta vacía como error

**Qué y por qué:** con un modelo `.litertlm`, tras enviar, cancelar a mitad y reenviar, todas las respuestas salían vacías en ~500 ms y el indicador se quedaba en "⏳ cargando modelo…". Causa verificada: `LlmChatModelHelper.resetConversation()`/`resetConversationWithHistory()` cerraban la conversación sin cancelar ni esperar la generación en curso (el chat LiteRT la recrea justo antes de cada envío), y el motor quedaba inservible. Cambios, todo Kotlin:
1. **Candado por modelo** en `LlmChatModelHelper` (equivalente al `nativeGate` de `LlamaCppEngine`): reset, envío y limpieza se serializan. Antes de cerrar se cancela, se espera el callback nativo (máx. 10 s) y solo entonces se recrea la conversación con el historial.
2. **`cleanUp`** toma el candado, evita dobles limpiezas (`cleaningUp`) y se ejecuta en un hilo propio si lo llaman desde el principal, para que `pending.get(5 s)` no bloquee la UI.
3. **Estados de la UI:** `stopResponse`, `errorListener`, `cleanUpListener` y el `catch` limpian `preparing` y la línea "⏳ cargando/procesando…" (antes quedaban pegados).
4. **Respuesta vacía = error:** si el turno termina sin ningún fragmento en menos de 750 ms y no fue una cancelación manual, se reporta como error para que `handleError` limpie y reinicie la sesión, en vez de dejar el chat mudo.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt` — candado por modelo, `awaitPreviousGeneration`, reset/envío/limpieza serializados, `cleanUp` fuera del hilo principal, detección de respuesta vacía.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` — limpieza de `preparing` y del "⏳ …" al cancelar/terminar/fallar.
- `analisis/BUGS.md` — BUG-031 nuevo (🟡 pendiente de re-prueba en teléfono).
- `analisis/CAMBIOS.md` — esta entrada.

**Pendiente:** re-prueba en el teléfono con `.litertlm` (enviar → cancelar → enviar). No probado en dispositivo.

### 2026-11-19 — BUG-022: el reporte de logs añade `ApplicationExitInfo` como fuente de crashes nativos

**Qué y por qué:** una app normal no puede leer `logcat -b crash` de forma fiable (`READ_LOGS` es privilegiado). `LogExporter.buildReport` incluye ahora un apartado **"Crash nativo (ApplicationExitInfo)"** con `ActivityManager.getHistoricalProcessExitReasons()`: últimas salidas anómalas (`REASON_CRASH_NATIVE`, `REASON_CRASH`, `REASON_ANR`, `REASON_SIGNALED`, `REASON_LOW_MEMORY`) con hora, motivo, estado, pid y descripción, más la traza (`getTraceInputStream`) en Android 12+. Comprobación de versión (`SDK_INT >= R` para la API y `>= S` para la traza) y `runCatching` en todo; no necesita el protobuf del tombstone. Se mantiene el buffer `logcat -b crash` como primera fuente. Antes de este cambio la rama se sincronizó con `origin/fase1-rendimiento` (`79eb6b4`, hallazgos I-1/I-2/I-3/I-4).

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/LogExporter.kt` — `nativeExitReasons()` y sección nueva en `buildReport`.
- `analisis/BUGS.md` — BUG-022 ampliado (traza pendiente de ver en el teléfono).
- `analisis/CAMBIOS.md` — esta entrada.

### 2026-11-18 — Revisión de código: puerta única al nativo y unloadModel espera la carga (I-1, I-3, BUG-030/BUG-021)

**Qué y por qué:** revisión de código (hallazgos I-1 e I-3, relacionados con BUG-030 y BUG-021). Ambos tocan el mismo archivo y se entregan en un solo commit.

- **I-3 — acceso al nativo serializado.** `LLMInference` no es seguro entre hilos y el motor lo llamaba desde varios (generación, `seedConversation`, `prepareForAuxTanda`, `setSampler`, `setThinking`, `setMaxResponse`, `benchModel`). Ahora hay una puerta única (`nativeGate`, `Semaphore(1)`): una generación nueva espera a que la anterior termine de verdad (cancelar no interrumpe el prefill nativo) y los métodos auxiliares esperan la puerta (`applySampler` y `benchModel` no esperan: si está ocupada, se saltan). `isGenerating` se marca dentro de `stateLock` al lanzar la generación (antes quedaba una ventana en la que `seedConversation` podía colarse) y un contador de época evita que una generación vieja ponga a `false` el estado de la nueva. Los callbacks `onComplete/onError/onCancelled` se ejecutan **después** de soltar la puerta.
- **I-1 — `unloadModel` espera la carga en curso.** Antes solo esperaba la generación, así que si llegaba a mitad de una carga cerraba la instancia vieja y la carga terminaba sobre una instancia sin dueño. Ahora espera a generación **y** carga (máx. 60 s); si no terminan, no cierra y lo deja en el log. `resetConversation` ahora registra su recarga como `loadJob`, de modo que un `unloadModel` posterior también la espera.

**Verificación:** compilado con kotlinc 2.0.21 contra un `SmolLM` simulado que detecta llamadas nativas solapadas y cierres con una llamada dentro. El motor anterior falla "stop + seed inmediato" y "dos generaciones seguidas" (solape); el nuevo pasa los 7 comprobantes (incluye unload durante carga y durante generación). La compilación detectó un `import kotlinx.coroutines.ensureActive` que faltaba y ya está añadido. **No probado en el teléfono ni compilado con Gradle** (la nube no puede).

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — `nativeGate`, `generationEpoch`, `whenNativeIdle`, `unloadModel`, `resetConversation`, `generateResponse` y métodos auxiliares.

### 2026-11-18 — Revisión de código: absorber respeta el orden cronológico de las notas (I-4, BUG-002)

**Qué y por qué:** revisión de código de la Tanda 1+2 (hallazgo I-4, BUG-002). `RawMemoryStore.forCharacter()` devuelve las notas de la **más nueva a la más vieja**, y el código anterior a la Tanda 1 le daba la vuelta (`notes.asReversed()`) antes de armar el prompt de absorción. Al repartir en tandas, `MemoryScreen.absorb` pasaba la lista **sin invertir** a `MemoryAbsorbPrompt.tandas`, que asume orden cronológico: dentro de cada tanda las notas salían al revés y, con más de 8 tandas, `takeLast` descartaba las más NUEVAS en vez de las más viejas. Los tests no lo veían porque alimentaban la función ya en orden cronológico.

Se añade `MemoryAbsorbPrompt.tandasFromNewestFirst()` (da la vuelta a la lista y delega en `tandas`) y `MemoryScreen` lo usa. Test nuevo con la lista en el orden real de la store (12 notas, 5 tandas máx.): se conservan las notas 8-12 y cada tanda va en orden cronológico.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RawMemory.kt` — `tandasFromNewestFirst()`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt` — `absorb()` usa `tandasFromNewestFirst`.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/RawMemoryTest.kt` — test del orden real de la store (10 tests pasan).
- `analisis/CAMBIOS.md` — esta entrada.

**Pendiente de re-prueba en teléfono:** Memoria → "Absorber clústeres" con notas de distintas fechas: el recuerdo debe seguir el orden de los hechos.

### 2026-11-18 — Revisión de código: SmolLM.close() atómico (I-2, BUG-030)

**Qué y por qué:** revisión de código de la Tanda 1+2 (hallazgo I-2). `SmolLM.close()` no era atómico: dos hilos podían leer `nativePtr != 0` a la vez y llamar dos veces al `close` nativo sobre el mismo `LLMInference`, lo que produce `Scudo ERROR: invalid chunk state` (BUG-030). Los dos candidatos a solaparse eran `LlamaCppEngine.unloadModel()` y `LlamaCppEngine.resetConversation()`, que capturan la misma instancia y la cierran en corrutinas distintas. Ahora `close()` es `@Synchronized` e idempotente, y pone `nativePtr = 0` **antes** de llamar al nativo (así cualquier otro método que llegue en ese instante falla limpio en `verifyHandle()` en vez de usar un puntero liberado). `nativePtr` pasa a `@Volatile`.

**Archivos:**
- `Android/src/smollm/src/main/java/com/jegly/offlineLLM/smollm/SmolLM.kt` — `close()` atómico e idempotente; `nativePtr` volátil.
- `analisis/CAMBIOS.md` — esta entrada.

**Pendiente de re-prueba en teléfono:** cambiar/descargar modelo GGUF varias veces seguidas (BUG-030 no debe reaparecer).

### 2026-11-17 — Evidencia de las capturas: causa probable de BUG-029 (`###` nativo) y BUG-028 acotado a la etiqueta de holgura

**Qué y por qué:** el humano reenvía los dos logs (15:26 y 15:30) junto con **5 capturas**; los logs son **idénticos por hash** a los ya analizados, así que lo nuevo es la evidencia visual. **No se tocó código de producción**: solo se documenta lo verificado en código con esa evidencia. Con las capturas se cierra el diagnóstico de BUG-029: la respuesta escrita con GGUF se corta a los **98 tok** (`gemma-4-E4B…PURE.gguf`, 3.5 t/s, 40.7 s, contexto 5 %) y **63 tok** (`gemma-4-E…_K_M.gguf`, 4.1 t/s, 47.9 s, contexto 8 %), en ambos casos **justo antes de la lista o sección prometida**. La causa probable está en el wrapper nativo (`Android/src/smollm`, trackeado en el repo, **no** es submódulo): `LLMInference.cpp:577-594` corta en silencio si el texto acumulado contiene uno de los stop strings, entre ellos **`###`**, y descarta la pieza que contiene el stop; como los Gemma 4 instruct abren cada sección con `### Título`, la respuesta termina justo antes del encabezado sin dejar rastro. El motivo no llega a la app porque `SmolLM.getResponseAsFlow` (`SmolLM.kt:256-263`) se traga el `[EOG]`. Descartados: `maxResponse` (global, `-1` por defecto, y dos modelos cortaron a 98 y 63), los stops de la app en `LlamaCppEngine.kt:377-382` (el token de la línea 380 está verificado a nivel de bytes y no es un doble salto de línea), `cleanModelOutput(isFinal=true)` (el chat se arma con deltas) y `ThinkingSplitter` (libera lo retenido en `finish()`). BUG-028 queda acotado a la **etiqueta de holgura** de 4.1: sin hueco propio, aparece pegada sin separación cuando los metadatos son largos ("Q5_K_Sdemasiado grande"), lejos cuando son cortos y **recortada contra el botón Descargar**; el humano pidió **solo documentar**, sin arreglo por ahora. La prueba rápida para confirmar BUG-029 es pedir en el chat "responde en texto plano, sin encabezados ni `###`".

**Archivos:**
- `analisis/BUGS.md` — BUG-029 reescrito con los datos de las capturas, la causa probable (`###` en `LLMInference.cpp`) y los descartes; BUG-028 afinado con la evidencia de las capturas (etiqueta pegada, desplazada y recortada contra el botón).
- `analisis/CAMBIOS.md` — esta entrada.

**Próximo paso (sin ejecutar sin confirmación):** el humano probará en el teléfono la petición "sin encabezados ni `###`" para confirmar la causa de BUG-029; sigue pendiente el toast o el `.wav` que falla en BUG-027 y la confirmación de si BUG-030 es uno de los dos crashes nativos que iba a subir. Nada de esto se arregla aún.

### 2026-11-17 — Triaje del feedback: importación `.wav`, espaciado de 4.1, corte de texto con GGUF y crashes de los reportes

**Qué y por qué:** el humano confirma que 3.1 (descarga HF) y 4.2 (cambio de GGUF/LiteRT) funcionan, y que 4.1 funciona aunque quiere mejorar el espaciado; aparecen tres síntomas nuevos y dos crashes en los reportes exportados. **No se tocó código de producción**: solo se documenta lo verificado en código y logs. Altas: BUG-027 (el humano escribió `.wab` por error: es `.wav`; el código sí acepta PCM/float estándar, así que hace falta el toast exacto o el archivo que falla), BUG-028 (la etiqueta de holgura de `HfBrowserScreen` es un `Text` hermano de los metadatos con `weight(1f)`, por eso aparece pegada o lejos según la longitud), BUG-029 (la respuesta **escrita** con GGUF se corta; vías verificadas: stop tokens de `LlamaCppEngine.generateResponse`, recorte `isFinal` descartado en el chat porque el helper usa deltas, `ThinkingSplitter` y tope `maxResponse`) y BUG-030 (`SIGABRT` de Scudo en `LLMInference::~LLMInference()` ← `SmolLM.close` ← `LlamaCppEngine.unloadModel` a las 15:23; presunto doble cierre con `resetConversation` o cierre con el hilo nativo vivo porque el `join` tiene timeout). Se añaden notas de verificación a BUG-013/016/020/022 y de reaparición a BUG-026 (callback JNI a las 15:27 y 15:30, con la build instalada aún por confirmar). Aclaraciones del humano tras el triaje: en 4.1 quiere **separación visual** (no orden alfabético) y con GGUF se corta el **texto** (no la voz). Siguen pendientes: el mensaje exacto al importar el `.wav`, un ejemplo de texto GGUF cortado con su modelo y si los 2 crashes nativos que iba a subir son estos u otros. Sobre BUG-028 el humano eligió **solo documentar**, sin tocar código. Las capturas adjuntas no son visibles para este agente.

**Archivos:**
- `analisis/BUGS.md` — BUG-027, BUG-028, BUG-029 y BUG-030 nuevos; notas de verificación/reaparición en BUG-013, BUG-016, BUG-020, BUG-022 y BUG-026.
- `analisis/CAMBIOS.md` — esta entrada.

**Próximo paso (sin ejecutar sin confirmación):** arreglar los bugs en tandas separadas con commit local por bug; no hacer push. Para BUG-027 hace falta el toast o una muestra `.wav`; para BUG-029 el humano va a pegar ejemplo y modelo. BUG-028 ya está acotado (separación visual, pero el humano quiere solo documentar) y BUG-030 tiene el stack completo.

### 2026-11-17 — 2.5 VERIFICADO en ambos motores (BUG-002 cerrado); BUG-026: crash del TTS por callback JNI

**Qué y por qué:** el humano verifica que "Absorber clústeres" ya funciona **sin crash ni timeout en GGUF y LiteRT** (BUG-002 cerrado tras 5 rondas; BUGS.md y PLAN_PRUEBAS.md actualizados). En los logs (15:20) quedan dos **SIGABRT nuevos (13:36:52 y 13:37:10)**, ambos del **TTS**, no de memoria: al generar voz, el JNI de sherpa-onnx busca con `GetMethodID` un `invoke` de **instancia** con firma `([F)Ljava/lang/Integer;` (retorn boxed), pero el callback se pasaba como lambda Kotlin `(FloatArray) -> Int`, que D8 desazaúca en una clase sintética con `invoke` **estático** → `NoSuchMethodError` pendiente → SIGABRT en el siguiente `NewFloatArray` (stack: `OfflineTts.generateWithConfigImpl` ← `SherpaPocketEngine.generate` ← `TtsManager.launchJob$lambda$2`). Fix (BUG-026): clase normal `ChunkCallback` que implementa `Function1<FloatArray, Int?>`; verificado con `javap` que emite `public java.lang.Integer invoke(float[])` — instancia y firma exacta. 177 tests en verde, `:app:assembleDebug` OK. Pendiente de re-prueba de voz en el dispositivo.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SherpaPocketEngine.kt` — callback de muestras como clase `ChunkCallback` en vez de lambda (BUG-026).
- `analisis/BUGS.md` — BUG-002 cerrado (verificado), BUG-026 nuevo con stack y causa raíz.
- `analisis/PLAN_PRUEBAS.md` — 2.5 marcado OK en GGUF y LiteRT.

### 2026-11-17 — BUG-002 (5.ª ronda): watchdog por tope global + atasco + enfriamiento; BUG-025: crash al limpiar GGUF vía AgentChat

**Qué y por qué:** re-prueba 2.5 con la 4.ª ronda: el límite fue **623 s** y se agotó. Los números encajan con **el tope de generación de la 4.ª ronda trabajando correctamente** (400 tok @ ~3 t/s ≈ 135 s) y un **prefill a ~2.4 t/s** (~1167 tokens ≈ 488 s): la térmica del SoC ralentiza el prefill a menos de la mitad en carga sostenida (por la mañana el mismo modelo iba a 5.8 t/s). Conclusión: estimar tiempos no sirve en este dispositivo (fallaron 180 s, 379 s y 623 s por la misma razón). Cambios en la absorción:
1. **Tope global por tanda de 20 min** (`MemoryAbsorber.TANDA_TIMEOUT_MS`): anti-cuelgue, no presupuesto.
2. **Detector de atasco** (`tandaAbortReason` + `STALL_TIMEOUT_MS` = 120 s): solo tras el primer token (los tokens llegan cada ~0.3 s; un silencio de 2 min es un cuelgue). En prefill no hay señal de progreso y manda el tope global. El progreso se lee de un `AtomicLong` (los partial llegan en el hilo del motor).
3. **Pausa de enfriamiento de 30 s** (`COOLDOWN_MS`) entre tandas, con log.
4. Tests: 6 en `MemoryAbsorberTest.kt` reescritos (prefill no dispara atasco, stall real, bordes). 177 tests en verde; `:app:assembleDebug` OK; dex verificado (cadenas nuevas dentro del APK).

Además, **BUG-025 (crash real hoy a las 12:44)**: `ClassCastException: LlamaCppEngine cannot be cast to LlmModelInstance` en `LlmChatModelHelper.cleanUp` vía `AgentChatTask.cleanUpModelFn` ← `cleanupModel` ← `setAppInForeground`. Causa: la limpieza de AgentChat estaba **fija a LiteRT** aunque el modelo cargado fuera GGUF; el cast duro explotaba al limpiar (mata la app en plena prueba; venía del 16/11, línea 359 del APK viejo). Fix: (1) `AgentChatTask.cleanUpModelFn` despacha vía `model.runtimeHelper.cleanUp`; (2) `LlmChatModelHelper.cleanUp` ya no hace cast duro (instancia no LiteRT: log, `instance = null`, `onDone`, sin crash).

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryAbsorber.kt` — vigilancia por fases reescrita (tope global + atasco + pausa de enfriamiento), constantes y tests de decisión.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/ui/memory/MemoryAbsorberTest.kt` — reescrito a `tandaAbortReason`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/customtasks/agentchat/AgentChatTaskModule.kt` — limpieza despachada por runtime (BUG-025).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt` — cast duro eliminado en `cleanUp` (BUG-025).
- `analisis/BUGS.md` — BUG-002 (5.ª ronda) y BUG-025 nuevos.

**Próxima prueba:** 2.5 GGUF. Esperado: tanda 1 ~6-9 min con térmica (prefill lento + resumen ≤400 tok), pausa 30 s, siguientes tandas ~4-6 min. Mensajes de error posibles ahora: atasco real (raro) o tope de 20 min (cuelgue). El log `MemoryAbsorber` muestra por tanda el tope y las pausas; `AGLlamaPerf` las velocidades reales.

### 2026-11-17 — BUG-020: etiquetas de holgura del navegador HF coloreadas por nivel

**Qué y por qué:** "cabe bien", "justo" y "demasiado grande" salían todas en el mismo gris (`onSurfaceVariant`), así que la estimación de RAM del navegador HF no se distinguía de un vistazo. La etiqueta se muestra ahora aparte con color: verde/terciario para GOOD, ámbar para TIGHT y `error` para TOO_BIG. No se tocan los umbrales de `HfApi.fit()` (45 % / 65 % de la RAM).

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/modelmanager/HfBrowserScreen.kt` — etiqueta de holgura separada y coloreada según `HfFit` (import de `Color`).
- `analisis/BUGS.md`, `analisis/CAMBIOS.md` — marca y registro.

**Próxima prueba:** 4.1b. En el navegador HF, comprobar que un modelo pequeño sale en verde, uno justo en ámbar y uno grande en rojo (los umbrales siguen siendo los mismos).

### 2026-11-17 — BUG-022: "Exportar logs" incluye los crashes nativos del buffer del sistema

**Qué y por qué:** el reporte solo traía los logs de la sesión reabierta porque `installCrashRecorder` captura excepciones Java, pero los crashes del proyecto son señales nativas (SIGSEGV en `libllama.so` / `liblitertlm_jni.so`) que matan el proceso sin pasar por ese handler. Sin tocar JNI, `buildReport` lee ahora `logcat -b crash -d`, filtra por el paquete `com.box.gallery` y adjunta las líneas vecinas (el backtrace de tombstone no repite el nombre del paquete). Ese buffer del sistema sobrevive al reinicio del proceso. `last_crash.txt` se mantiene para las excepciones Java.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/LogExporter.kt` — nuevo `nativeCrashLog(context)` y sección "Crash nativo (logcat -b crash)" en `buildReport`.
- `analisis/BUGS.md`, `analisis/CAMBIOS.md` — marca y registro.

**Próxima prueba:** 5.5b. Provocar un crash (p. ej. rotar mientras genera con BUG-021 sin arreglar), reabrir la app y "Exportar logs": el .txt debe incluir la tombstone con `>>> com.box.gallery <<<` y las líneas de `libllama.so`/`liblitertlm_jni.so`. Si el dispositivo no permite leer el buffer `crash`, el reporte indicará el motivo en lugar de fallar.

### 2026-11-17 — BUG-016: el primer mensaje espera al modelo recién seleccionado (sin "Session re-initialized")

**Qué y por qué:** al cambiar de modelo GGUF/LiteRT el envío podía llegar antes de que acabara la inicialización: `model.instance` seguía apuntando al motor anterior mientras se liberaba/cargaba el nuevo, y `runInference` (llama.cpp) fallaba en seco con "llama.cpp engine not initialized", lo que disparaba `handleError` → cleanup + initialize + aviso "Session re-initialized". Se arreglan las dos vías: (A) `LlmChatViewModel.generateResponse` deja el mensaje encolado con el indicador "⏳ cargando modelo…" y consulta `runtimeHelper.isModelReady(model)` (que en GGUF exige motor cargado **y** instancia actual) hasta 180 s antes de armar el prompt e inferir; (B) `LlamaCppModelHelper.runInference` reintenta con un sleep acotado de 60 s en vez de fallar al primer intento. Si se agota el tiempo se muestra un error específico que `handleError` **no** trata como fallo del motor (no reinicia la sesión). `runAgain` ya no espera solo a `model.instance`.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/LlmModelHelper.kt` — nuevo `isModelReady(model)` con implementación por defecto (`model.instance != null`).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/LlamaCppModelHelper.kt` — override `isModelReady` (motor del mapa cargado + instancia vigente) y espera acotada (60 s) al inicio de `runInference`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatViewModel.kt` — espera encolada con estado "cargando modelo…" y timeout (180 s), salida anticipada en `handleError` para ese caso, `runAgain` sin espera obsoleta.
- `analisis/BUGS.md`, `analisis/CAMBIOS.md` — marca y registro.

**Próxima prueba:** 4.2b. Cambiar varias veces entre GGUF y LiteRT y enviar el primer mensaje en cuanto se seleccione: debe responder sin "engine not initialized" ni "Session re-initialized"; el indicador "cargando modelo…" solo aparece durante la carga.

### 2026-11-17 — BUG-013: el diálogo de voz ve el árbol HF completo y usa un repo compatible con sherpa-onnx

**Qué y por qué:** "Descargar de Hugging Face" siempre decía "No encontré ninguna carpeta…" porque el diálogo de voz pasaba por `HfClient.files()` → `HfApi.parseFiles()`, que solo deja pasar `.gguf`/`.litertlm` (filtro del navegador LLM) y descartaba todos los `.onnx`/`.json` del TTS. Se añade `HfApi.parseTreeFiles()` (mismo parseo, sin filtro de extensión) y `HfClient.treeFiles()`, y el diálogo usa esta última; `parseFiles` queda intacto para el navegador. Además el repo por defecto pasa de `KevinAHM/pocket-tts-onnx` a `haex-space/pocket-tts-sherpa-onnx`: los bundles v2 de KevinAHM exigen insertar `bos_before_voice.npy` y sherpa-onnx 2.0.1 no lo hace (ruido o audio de 0,2 s). Se retira el aviso de licencia específico de KevinAHM y se añaden tests del parseo.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/HfApi.kt` — `parseTreeFiles()` y helper `parseTree()` compartido con `parseFiles()`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/HfClient.kt` — `treeFiles(repoId)` (árbol completo).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsModelDownloadDialog.kt` — usa `HfClient.treeFiles`, `DEFAULT_REPO = haex-space/pocket-tts-sherpa-onnx`, texto de licencia genérico.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/HfApiTest.kt` — test del árbol sin filtro y de que `parseFiles` sigue filtrando.
- `analisis/BUGS.md`, `analisis/CAMBIOS.md` — marca y registro.

**Próxima prueba:** 3.1 (listar carpetas de `haex-space/pocket-tts-sherpa-onnx`, descargar con reanudación) y la verificación del commit `2cec7db` con `TTSBard/kyutai-en-clone-onnx`: ahora debe listar "Principal" y bajar int8/normal ignorando q4.

### 2026-11-17 — BUG-002 (4.ª ronda): tope de generación por tanda (el 379 s lo consumió un resumen desbocado)

**Qué y por qué:** re-prueba 2.5 con la 3.ª ronda: el crash sigue ausente, pero la tanda 1 agotó su límite de **379 s**. Ese límite corresponde a la fórmula con las stats del turno previo (6.5 t/s prefill / 4.33 t/s gen) y encaja con: **~240 s de prefill real + ~140 s de generación sin tope**. El nativo corre la absorción con `_maxResponse = -1` (sin tope), así que un resumen desbocado (el modelo no emite EOS y sigue) puede consumir el watchdog entero solo en generación. Cambios:

1. **Tope de generación por tanda** (`MAX_RESPONSE_TOKENS = 400`): `MemoryAbsorber` envía `extraContext["max_response_tokens"]` **solo para llama.cpp** (comparación de identidad con `LlamaCppModelHelper`, para no arriesgar un kwarg desconocido en litertlm); `LlamaCppModelHelper.runInference` lo aplica vía `LlamaCppEngine.setMaxResponse` y lo **restaura** al tope del chat (`InferenceParams.maxResponse`, normalmente -1) en complete/cancel/error. El nativo corta limpio a los 400 tokens generados (`completionLoop` → EOG), y `MemoryAbsorbPrompt.clean` ya trunca el texto a 1200 car.
2. **Timeout recalibrado** (`tandaTimeoutMs`): ~3.0 car./token (antes 3.5), margen ×2 (antes ×1.5, el dispositivo se ralentiza por térmica en tandas largas), presupuesto de generación = 400 tokens (el tope real). Suelo **8 min**, techo 30 min. Con las stats del dispositivo: ~10 min por tanda.
3. Observación (no acción): tombstone viejo de las 07:18 en `liblitertlm_jni.so` (hilo `callback_thread`, null deref, 6 frames) en LiteRT — crash nativo del runtime de LiteRT, a diagnosticar aparte si reaparece.
4. Tests actualizados a la fórmula nueva (6 en verde). Suite completa: 176 tests, 0 fallos. `:app:assembleDebug` OK.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryAbsorber.kt` — `MAX_RESPONSE_TOKENS`, `extraContext` condicionado a llama.cpp, fórmula del timeout recalibrada, KDoc.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/LlamaCppModelHelper.kt` — lectura de `max_response_tokens` en `runInference`, aplicar tope y restaurarlo en los tres finales de la generación.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — `setMaxResponse` / `restoreMaxResponse`.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/ui/memory/MemoryAbsorberTest.kt` — tests de la fórmula nueva.

**Próxima prueba:** 2.5 GGUF. Esperado: tanda 1 ~4-5 min (prefill ~240 s + resumen ≤400 tok), tandas siguientes menos. Si alguna tanda se corta a 400 tokens, el resumen queda truncado pero útil (el texto se limpia a 1200 car.). Solo debería volver a salir "tardó demasiado" si hay un cuelgue real (o térmica extrema; el mensaje indica tanda y límite).

### 2026-11-17 — BUG-002 (3.ª ronda): timeout dinámico por tanda + reutilización de KV entre tandas (Gemma 4)

**Qué y por qué:** el crash de 2.5 GGUF desapareció con la 2.ª ronda, pero el watchdog fijo de **180 s** por tanda saltaba siempre: el log del dispositivo muestra prefill a **6.5 t/s** y una tanda de ~1400 tokens (preámbulo archivista + notas) necesita ~215 s **solo de prefill**, más la generación — "El modelo tardó demasiado" sin que hubiera colga real. Además, el `resetChat()` nativo entre tandas hacía `llama_memory_clear`: la KV se tiraba en cada tanda y el preámbulo archivista (idéntico en todas) se re-prefilleaba entero, multiplicando el tiempo. Cambios:

1. **Timeout dinámico por tanda** (`MemoryAbsorber.tandaTimeoutMs`, en el companion, con tests): estima el prefill con la velocidad real medida del dispositivo (`LastEnginePerf.stats`: tok/s de prompt y de generación de los últimos turnos, incluidas las tandas ya hechas) ×1.5 de margen + ~300 tokens de resumen a la velocidad de generación medida ×1.5. Sin estadísticas usa supuestos conservadores (5 t/s / 3 t/s). Suelo 4 min, techo 30 min. El mensaje de error ahora indica la tanda y el límite aplicado. Log `MemoryAbsorber` por tanda con el watchdog elegido.
2. **Límite ligero entre tandas** (solo Kotlin, sin tocar nativo): nueva vía `auxTandaBoundary` en `LlmModelHelper` (default = `prepareForAuxInference`, mismo comportamiento en LiteRT) y en `LlamaCppModelHelper` (delega en `LlamaCppEngine.prepareForAuxTanda`). En Gemma 4 (ruta de marcadores, donde `GgufChatTemplate` construye el prompt en Kotlin) ese reset **no tira la KV**: limpia `lastHistory`/`lastSystemPrompt` y resetea el sampler (`setSampler` recrea la cadena y olvida penalizaciones); el nativo ya reutiliza el prefijo común (`LLMInference::_prepareDecode` + `ctxwin::reusablePrefix`) y trunca los tokens generados con `seq_rm`. Resultado: el preámbulo se prefill UNA vez y cada tanda solo procesa sus notas. En modelos GGUF no Gemma 4 sigue `resetChat` completo (su prompt se forma con el historial nativo y debe seguir independiente). El reset a fondo (`prepareForAuxInference` → `seedConversation("")`) queda **solo antes de la primera tanda**.
3. Tests: 6 nuevos en `MemoryAbsorberTest` (conservadores sin stats, dispositivo lento >180 s, suelo 4 min, stats degeneradas NaN, techo 30 min). Suite completa: 176 tests en verde. `:app:assembleDebug` OK.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryAbsorber.kt` — timeout dinámico por tanda (`tandaTimeoutMs`), reset a fondo solo en la primera tanda + `auxTandaBoundary` entre tandas, logs y mensaje de error con tanda/límite.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/LlmModelHelper.kt` — nueva vía `auxTandaBoundary(model)` (default = `prepareForAuxInference`).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/LlamaCppModelHelper.kt` — override `auxTandaBoundary` → `LlamaCppEngine.prepareForAuxTanda`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — `prepareForAuxTanda`: reset ligero que conserva la KV en Gemma 4; `resetChat` completo en el resto.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/ui/memory/MemoryAbsorberTest.kt` (nuevo) — 6 tests de `tandaTimeoutMs`.

**Próxima prueba:** re-probar 2.5 "Absorber clústeres" en GGUF: ya no debe salir "El modelo tardó demasiado"; la primera tanda puede tardar ~4-5 min (prefill completo) y las siguientes menos (KV reutilizada). El log `AGLlamaPerf` debe mostrar `reusablePrefix` funcionando (tandas 2+ con prefill corto) y `MemoryAbsorber` el watchdog por tanda.

### 2026-11-17 — BUG-002 (2.ª ronda): sin close/reload por tanda + prompt archivista estilo Layla

**Qué y por qué:** 2.5 seguía crasheando en GGUF (`SIGSEGV` en `llama_vocab::impl::tokenize` ← `common_tokenize` ← `LLMInference::startCompletion`, ahora por el branch de marcadores y **sin** pasar por `_applyContextWindow`). Descartado el contenido como detonante (las notas automáticas ya van sin etiquetas por `AutoMemory.clean` y la tanda es más corta que un turno normal), la única pieza exclusiva del flujo de absorción era la secuencia **reset→inferencia por tanda**: `resetConversation` en GGUF cierra y reabre los pesos de forma **asíncrona** y el Absorber solo esperaba 300 ms; además `isModelLoaded` seguía a `true` durante el cierre/recarga, así que la tanda podía arrancar contra un motor a medio cerrar (ventana de use-after-free → el mismo tipo de SIGSEGV en el tokenizador que BUG-001). Cambios:

1. El reset por tanda ya no cierra ni recarga el modelo: nueva vía ligera `prepareForAuxInference()` en `LlmModelHelper` (por defecto delega en `resetConversation`, que es lo que ya hacía LiteRT); en llama.cpp hace `seedConversation("", vacío)` → `resetChat()` nativo (borra historial + KV sin tocar los pesos, síncrono).
2. Defensa en el motor: `resetConversation` apaga `isModelLoaded` mientras dura el close/reload (ningún `generateResponse` entra durante la recarga). `seedConversation` avisa en el log si se ignora por modelo ocupado.
3. Sanitizado de notas en el prompt (defensa por contenido: notas manuales pueden traer marcadores de turno pegados del chat).
4. Prompt archivista estilo Layla para la absorción: contexto del personaje por campos (`{{char}}`, `{{user}}`, persona, descripción, personalidad; máx. 600 caracteres por campo).
5. Logs de diagnóstico (`AGLlamaPerf`): tamaño del prompt, plantilla activa, system e historial justo antes de tokenizar, y tanda/modelo en el Absorber. Si volviera a crashear, el logcat dice el estado exacto.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/LlmModelHelper.kt` — nuevo método `prepareForAuxInference(model)` con implementación por defecto (`resetConversation`).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/LlamaCppModelHelper.kt` — override de `prepareForAuxInference`: `seedConversation("", emptyList())` sin close/reload.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryAbsorber.kt` — usa `prepareForAuxInference`; fuera el `delay(300)`; logs por tanda; comentario actualizado.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — `resetConversation` marca `isModelLoaded=false` durante el close/reload; `seedConversation` loggea si se ignora; `generateResponse` loggea estado del prompt (`AGLlamaPerf`).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RawMemory.kt` — `MemoryAbsorbPrompt.build` con contexto del personaje (persona/description/personality) y sanitizado de notas (`sanitize`, quita etiquetas `<...>`).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt` — `MemoryViewModel.absorb` pasa persona + descripción + personalidad del personaje al prompt.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/RawMemoryTest.kt` — 4 tests nuevos (contexto estilo Layla, campos vacíos omitidos, sanitizado de etiquetas).
- `analisis/BUGS.md`, `analisis/CAMBIOS.md` — marca y registro.

**Re-prueba:** 2.5 (Absorber con GGUF y varias notas). 2.4/2.1b/5.4b no deberían verse afectados (no se tocó la ruta de chat; el único cambio en la ruta normal es el log).

---

### 2026-11-17 — BUG-001 + BUG-015 (coordinados): plantilla de turnos de Gemma 4 en Kotlin y cierre del crash nativo GGUF

**Qué y por qué:** crash nativo (`SIGSEGV` en `llama_vocab::impl::tokenize` ← `common_tokenize` ← `LLMInference::_applyContextWindow()`) al deslizar la ventana en escena/chat largo y al absorber clústeres, y prompt GGUF sin plantilla de turnos (degradación de Gemma frente a Layla). Se arreglan juntos porque comparten zona y mecanismo: el prompt de Gemma 4 se construye ahora **en Kotlin** con la plantilla canónica y el nativo lo tokeniza tal cual (`startCompletion` detecta los marcadores y se salta el formateo nativo y `_applyContextWindow()` — la ruta exacta del crash). El recorte del historial lo sigue haciendo la app (ContextWindowPlanner) antes de sembrar el turno. Vía Kotlin, como pedía el plan; no se tocó el JNI ni el submódulo llama.cpp.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/GgufChatTemplate.kt` — **nuevo**: plantilla de Gemma 4 (`<|turn>…<turn|>`, turno de usuario vacío si el saludo abre el historial, `<|think|>` con thinking) y detección de familia por nombre.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — `useGemma4Template`/`thinkingEnabled`/`lastHistory`; `setGemma4Template()`; `setThinking` guarda el flag; `seedConversation` guarda el historial sin vacíos (BUG-001: no tokenizar cadenas vacías); `generateResponse` construye el prompt con `GgufChatTemplate.build` si la plantilla está activa; `resetConversation` limpia `lastHistory`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/runtime/LlamaCppModelHelper.kt` — `initialize` activa la plantilla si el modelo es Gemma 4; `runInference` rechaza mensaje vacío sin imágenes (BUG-001).
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/engine/GgufChatTemplateTest.kt` — **nuevo**: 7 tests del formato y la detección.
- `analisis/BUGS.md`, `analisis/CAMBIOS.md` — marcas y registro.

**Nota:** los GGUF que no son Gemma 4 siguen la ruta nativa de siempre (allí `_applyContextWindow` sigue activa; el planner de la app ya recorta antes de sembrar).

---

### 2026-11-17 — BUG-002: "Absorber clústeres" por tandas con watchdog por tanda

**Qué y por qué:** con GGUF el prompt de absorción desbordaba el contexto y deslizaba la ventana (crash, mismo stack que BUG-001); con LiteRT agotaba el watchdog ("El modelo tardó demasiado"). La absorción va ahora por tandas pequeñas y cada tanda genera su propio recuerdo.

**Archivos:**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/data/characters/RawMemory.kt` — `MemoryAbsorbPrompt.tandas()`: reparte notas cronológicas en tandas (máx. 3500 caracteres, máx. 8 tandas; se descartan las más viejas).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryAbsorber.kt` — `run()` acepta una lista de prompts: resetea la conversación por tanda, watchdog **por tanda** (180 s), progreso "Absorbiendo tanda X de Y…" y devuelve los textos por tanda.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/memory/MemoryScreen.kt` — `MemoryViewModel.absorb` usa tandas y guarda un recuerdo por tanda; solo borra las notas de las tandas con resumen útil; mensaje final con conteos.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/data/characters/RawMemoryTest.kt` — 3 tests nuevos de `tandas()`.
- `analisis/BUGS.md`, `analisis/CAMBIOS.md` — marca y registro.

---

### 2026-11-17 — BUG-021: rotación sin recarga del modelo y cierre seguro de los dos motores

**Qué y por qué:** la rotación destruía la Activity (manifiesto solo con `configChanges="uiMode"`), recargaba el modelo en ambos motores y, si estaba generando, acababa en `SIGSEGV` nativo. Ahora la rotación solo recompone la vista, y al liberar el motor se cancela la generación y se espera al hilo nativo antes de cerrarlo.

**Archivos:**
- `Android/src/app/src/main/AndroidManifest.xml` — `android:configChanges="uiMode|orientation|screenSize"` en `MainActivity`.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/engine/LlamaCppEngine.kt` — `unloadModel` y `resetConversation` cancelan la generación y **esperan al hilo** (unión acotada a 60 s, en un hilo aparte, sin bloquear al llamador; un prefill en marcha puede tardar más que un token) antes de `instance.close()`, sobre la instancia capturada.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/llmchat/LlmChatModelHelper.kt` — registro de generación pendiente por modelo (`pendingGenerations`); `cleanUp` cancela (`cancelProcess`), espera al callback de fin (máx. 5 s) y solo entonces cierra conversación y motor.
- `analisis/BUGS.md`, `analisis/CAMBIOS.md` — marca y registro.

**Nota:** el motor GGUF vive en el singleton `LlamaCppModelHelper` (proceso) y el de LiteRT en los `Model` del ViewModel de gestión, fuera del ciclo de la Activity — verificado, no hizo falta mover nada.

---

### 2026-11-17 — Subida del trabajo pendiente a `origin/fase1-rendimiento` (2 commits)

**Qué y por qué:** el usuario pidió subir a GitHub todo el trabajo sin commitear de las últimas sesiones para que Claude trabaje desde ahí. Se agrupó en 2 commits:
1. **Código:** "Benchmark: prueba rápida del motor GGUF en la app Benchmark con diagnóstico de estado" — `ui/apps/QuickBenchDialog.kt` (nuevo), `ui/apps/BenchmarkAppScreen.kt`, `ui/roleplay/EnginePerfDialog.kt` (sale el botón antiguo de prueba de velocidad), `runtime/LlamaCppModelHelper.kt` (`benchmarkLoaded()`), `ui/home/BoxSettingsScreen.kt` (retoque menor).
2. **Docs:** "Docs: README del fork, guía para agentes y análisis de bugs y pruebas" — `README.md` (reescritura del fork), `Android/README.md`, `model_allowlists/README.md`, `skills/README.md`, `AGENTS.md` (nuevo), `analisis/BUGS.md` (nuevo, 24 bugs), `analisis/CAMBIOS.md` (nuevo), `analisis/MEMORIA.md` (nuevo), `analisis/PLAN_PRUEBAS.md` (nuevo), `analisis/PRUEBAS.md` (actualización de la sesión del motor ya hecha, sin contenido nuevo de esta sesión), `.github/FUNDING.yml` (quita financiación del autor original).

**Nota:** tras estos commits, el árbol queda limpio. Punto de partida indicado para el chat de reparación de bugs (Tanda 1: BUG-001, BUG-002, BUG-021, BUG-015).

### 2026-11-17 — Sesión: Bloque 5 (robustez y regresión) probado + bugs BUG-021…BUG-024

**Qué y por qué:** el usuario ejecutó el Bloque 5 en el POCO duchamp. Segundo plano 10+ min y apps sin modelo pasan; la generación en segundo plano se pausa y reanuda (comportamiento normal de Android, mejora opcional → BUG-024). Aparecen 3 problemas reales: **rotar recarga el modelo y crashea si estaba generando** (crash nativo litertlm), los logs exportados no incluyen el crash, y la copia de seguridad no se puede importar. Con esto el plan de pruebas queda **ejecutado al completo** (solo queda 5.9 RAM, opcional).

**Verificación en código:**
- **BUG-021** (P1): el manifiesto solo declara `configChanges="uiMode"` (`AndroidManifest.xml` ~78) → la rotación recrea la Activity y re-inicializa el motor; generando, el hilo nativo de `liblitertlm_jni.so` acaba en SIGSEGV.
- **BUG-022** (P2): `installCrashRecorder` (`GalleryApplication.kt:35`) solo captura excepciones Java (`setDefaultUncaughtExceptionHandler`); los crashes del proyecto son nativos (SIGSEGV) → `last_crash.txt` nunca se escribe y el reporte solo trae la sesión reabierta.
- **BUG-023** (P2): exportación de copia en `BoxSettingsScreen.kt:83-103` (`backupZip()` + share); solo existe importación de personaje individual (`CharacterRepository.kt:42-135`), no de la copia completa .zip.
- **5.1:** `QuickBenchDialog.kt` está en el repo pero **sin compilar** (untracked) — por eso la app Benchmark del teléfono aún no trae la prueba rápida; el build actual la mantiene en Rendimiento (GGUF).

**Archivos:**
- `analisis/BUGS.md` — añadidos BUG-021 (P1), BUG-022 (P2), BUG-023 (P2), BUG-024 (mejora, P3); sección "Lo que ya funciona" con el Bloque 5. Inventario: 24 bugs.
- `analisis/PLAN_PRUEBAS.md` — resultados 5.1–5.8 registrados; el checklist del Bloque 5 pasa a re-pruebas (5.1b–5.6b); contador a 24 bugs.

### 2026-11-17 — Sesión: Bloque 4 (descargas y modelos) probado + bugs BUG-016…BUG-020

**Qué y por qué:** el usuario ejecutó el Bloque 4 completo en el Xiaomi (4.1–4.5). Casi todo pasa: navegador HF con errores limpios (401, "no tiene archivos .gguf ni .litertlm"), pegar enlace directo al selector, descarga y cambio de modelos GGUF/LiteRT, visión mmproj (funciona pero lenta), motor guardado por personaje con fallback correcto al borrar el modelo ligado, y benchmark en ambos motores. La prueba 4.5 cubre además el resto del Bloque 1 (LiteRT). Se registran 5 hallazgos nuevos.

**Verificación en código de los hallazgos:**
- **BUG-016** (P1, cambio de modelo): `runInference` falla en seco si el motor recién seleccionado aún no está cargado (`runtime/LlamaCppModelHelper.kt:200-203`) y `handleError` re-inicializa con el aviso "Session re-initialized" (`ui/llmchat/LlmChatViewModel.kt:923-935`). Es una carrera: arreglable (encolar/deshabilitar envío o esperar inicialización).
- **BUG-017** (P3, visión lenta): ~4 min con lado 256; el lado viene de `EnginePerfStore` y las imágenes entran por `queueImages`.
- **BUG-018** (P2, presets): `data/characters/EnginePreset.kt` solo serializa id/name/model/mmproj/personaId/samplerMode/samplerCustom — sin hilos/batch/flash/KV/imageMaxSide.
- **BUG-019** (P3, benchmark LiteRT): métrica propia no comparable con GGUF.
- **BUG-020** (P2 UX, navegador HF): labels de holgura siempre `onSurfaceVariant` (`ui/modelmanager/HfBrowserScreen.kt:142-150`); umbrales en `HfApi.fit()` (`data/characters/HfApi.kt:93-98`, GOOD ≤45 %, TIGHT ≤65 %).
- **BUG-015** recatalogado de P2 a P1 (es calidad de roleplay, no solo UX).

**Archivos:**
- `analisis/BUGS.md` — añadidos BUG-016, BUG-017, BUG-018, BUG-019, BUG-020; BUG-015 movido a P1; sección "Lo que ya funciona" ampliada con los resultados del Bloque 4. Inventario: 20 bugs.
- `analisis/PLAN_PRUEBAS.md` — resultados 4.1–4.5 registrados; el pendiente del Bloque 1 (LiteRT) queda cubierto por 4.5; la sección pendiente del Bloque 4 pasa a re-pruebas (4.1b–4.4b); contador de bugs a 20.

### 2026-11-16 — Análisis de diseño: memoria de Layla vs Box (`MEMORIA.md`)

**Qué y por qué:** el usuario aclaró la diferencia de filosofía de memoria — Layla mantiene un "remembers previously" siempre poblado (resumen continuo generado en tiempo real mientras se chatea) y Box solo inyecta recuerdos tras la absorción manual de notas. Se investigó la documentación oficial de Layla 7 (blog de Layla Network: procesador BART dedicado en tiempo real, grafo de conocimiento, recall por frecuencia+recencia con guardia anti-eco) y se verificó el pipeline completo de Box en código (`AutoMemory`, `MemorySummarizer`, `MemoryAbsorber`, `MemoryPromptBuilder`). Documento base para modificaciones futuras de la memoria.

**Archivos:**
- `analisis/MEMORIA.md` — **nuevo**: cómo funciona la memoria de Layla (con fuentes), cómo funciona la de Box hoy (piezas y archivos exactos), comparación directa y 6 modificaciones propuestas priorizadas (absorción automática, consolidación sin modelo, persistir el resumen de Fase 4, recall con anti-eco, borrado ligado, clústeres temporales).
- `analisis/CAMBIOS.md`, `AGENTS.md` — `MEMORIA.md` añadido a los documentos vivos.

---

### 2026-11-16 — Bug nuevo: BUG-015 (GGUF envía el prompt sin plantilla de turnos)

**Qué y por qué:** el usuario comparó Box vs Layla con el mismo modelo GGUF (gemma-4-E4B PURE), contexto 4096 y mismos parámetros: Layla escribe bien (usa el nombre de la persona, sigue el personaje) y Box degrada (pregunta el nombre pese a estar en el prompt). Los dumps de prompt muestran que Layla envuelve el contenido con los turnos del modelo (`<|turn>system/user/model`) y Box lo manda como texto crudo. Solo pasa en GGUF.

**Verificación en código:** `LlamaCppEngine.seedConversation()` (línea ~235) solo llama `addSystemPrompt()`/`addChatMessage()` del JNI SmolLM; no hay jinja ni `llama_chat_apply_template` en la app — el prompt llega sin estructura de turnos. Gemma es muy sensible a su chat template, de ahí la degradación.

**Archivos:**
- `analisis/BUGS.md` — añadido BUG-015 (P1) con evidencia, causa y fix propuesto (plantilla en Kotlin o `llama_chat_apply_template` en nativo; coordinar con el recorte de BUG-001).
- `analisis/PLAN_PRUEBAS.md` — añadida la re-prueba 2.1b (calidad GGUF ≈ Layla) al Bloque 2.

---

### 2026-11-16 — Verificación del fix de voz de Claude (`2cec7db`) y sincronización del repo

**Qué y por qué:** Claude subió a `fase1-rendimiento` el commit `2cec7db` ("Pocket TTS: acepta tokenizer.json (Unigram de HF) e ignora variantes q4") sin compilar ni probar en dispositivo. Se revisó el diff completo y se sincronizó el repo local (fast-forward; no toca ninguno de los 15 archivos pendientes de commit de esta sesión).

**Veredicto de la revisión:**
- ✅ Correcto lo que añade: `PocketHfSelect` acepta repos con `tokenizer.json` además de `tokenizer.model`; `SentencePieceModel.parseHfJson()` lee el vocabulario Unigram de HF; el diálogo convierte cualquiera de los dos formatos a `vocab.json`/`token_scores.json`; la selección prefiere int8 y no baja q4. Incluye tests unitarios (8, pasan).
- ❌ **No arregla el BUG-013:** el commit no toca `HfApi.parseFiles()` (el filtro que solo deja pasar `.gguf`/`.litertlm` del árbol del repo). En el teléfono la búsqueda de voz seguirá respondiendo "No encontré ninguna carpata…" con cualquier repo, incluido `TTSBard/kyutai-en-clone-onnx`. Los 8 tests de Claude prueban la lógica de selección/conversión directamente, sin pasar por la capa de red donde vive el filtro.
- ❌ BUG-014 (importar carpeta: solo nombres v1) sin cambios en este commit.
- El desbloqueo real del Bloque 3 sin compilar sigue siendo: importar los 7 archivos de la carpeta `es` de `haex-space/pocket-tts-sherpa-onnx`.
- Fix pendiente del BUG-013 (pequeño): parsear el árbol sin filtro de extensión para el TTS y apuntar `DEFAULT_REPO` a un repo compatible sherpa-onnx (la trampa BOS de KevinAHM sigue aplicando).

**Archivos (los del commit, ya en local):**
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/PocketHfSelect.kt` — `TOKENIZER_JSON`; `variants()` acepta repos con tokenizer.model o tokenizer.json.
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/tts/SentencePieceModel.kt` — `parseHfJson()` (Unigram de HF).
- `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/roleplay/TtsModelDownloadDialog.kt` — conversión con cualquiera de los dos tokenizadores; limpia tokenizer.json viejo al instalar.
- `Android/src/app/src/test/java/com/google/ai/edge/gallery/tts/PocketHfSelectTest.kt`, `SentencePieceModelTest.kt` — tests nuevos.
- `analisis/BUGS.md` — BUG-013 actualizado con el veredicto. `analisis/PLAN_PRUEBAS.md` — ítem de verificación de `2cec7db` añadido al Bloque 3.

---

### 2026-11-16 — Sesión: Bloque 3 (voz) suspendido + diagnóstico de la carga del modelo TTS

**Qué y por qué:** el usuario probó el Bloque 3 y la descarga desde Hugging Face y la importación de carpeta fallan, así que el bloque queda suspendido (nada de voz funciona sin modelo). Diagnóstico completo hecho en código:

1. **BUG-013:** `HfApi.parseFiles()` filtra solo `.gguf`/`.litertlm` (filtro del navegador LLM) y `HfClient.files()` lo usa tal cual → el diálogo de voz nunca ve los `.onnx` del repo → "No encontré ninguna carpata…" siempre.
2. **BUG-014:** `PocketModelFiles.isPart()/missing()` solo aceptan nombres v1 → la carpeta v2 bajada a mano (flow_lm_*, mimi_*, tokenizer.model) se descarta entera al importar.
3. **Trampa de repo:** los bundles v2 de KevinAHM/pocket-tts-onnx requieren insertar `bos_before_voice.npy`; sherpa-onnx 2.0.1 no lo hace (ruido). Repo compatible verificado: `haex-space/pocket-tts-sherpa-onnx` (nombres v1, BOS integrado, carpeta `es`).

**Desbloqueo para el usuario sin compilar:** importar los 7 archivos de la carpeta `es` de haex-space → pasa el filtro v1 del APK actual.

**Archivos:**
- `analisis/BUGS.md` — añadidos BUG-013 y BUG-014 (P1, bloquean el Bloque 3) con causa raíz, fix propuesto y trampa del repo.
- `analisis/PLAN_PRUEBAS.md` — Bloque 3 movido a resultados como SUSPENDIDO con el diagnóstico y el desbloqueo; sección pendiente convertida en re-pruebas.

---

### 2026-11-16 — Re-prueba 2.1 del Bloque 2: OK en GGUF y LiteRT

**Qué y por qué:** el usuario repitió 2.1 (chat 1 a 1) con el teléfono frío y funcionó bien en ambos motores: responde como el personaje, usa la persona activa ("Hola Héctor…") y no habla por ti. La lentitud de 7+ min de la primera tanda era **thermal throttling situacional**, no bug de código: BUG-012 baja de ❌ a ⚠️ vigilancia. Mejor cifra de generación registrada hasta ahora (4.8 t/s).

**Archivos:**
- `analisis/PLAN_PRUEBAS.md` — 2.1 marcado ✅ con métricas (gen 4.8 t/s · prompt 6 t/s · 98 tok · 40.3 s · contexto 321/4096); retirado de las re-pruebas pendientes.
- `analisis/BUGS.md` — BUG-012 a ⚠️ vigilancia con métricas de la re-prueba; 2.1 añadido a "Lo que ya funciona".

---

### 2026-11-16 — Sesión: resultados del Bloque 2 + inventario de bugs

**Qué y por qué:** se ejecutó el Bloque 2 (roleplay crítico) en POCO duchamp (HyperOS 3.0.9.0, Android 15). Salió el dato más importante hasta ahora: un **crash nativo SIGSEGV** en `llama_vocab::impl::tokenize` ← `common_tokenize` ← `LLMInference::_applyContextWindow()` ← `startCompletion` (libllama.so + libsmollm i8mm del APK) al deslizar la ventana de contexto en escenas/chats largos y al "Absorber clústeres" con GGUF; con LiteRT la absorción da timeout ("modelo tardó demasiado"). Se inventariaron 12 bugs con prioridad para repararlos por bloques en chats limpios.

**Archivos:**
- `analisis/BUGS.md` — **nuevo**: inventario de 12 bugs (P0: BUG-001 crash nativo tokenize al deslizar ventana, BUG-002 absorber clústeres crash/timeout; P1: BUG-003 instrucción de turno visible —en Layla va oculta—, BUG-004 la IA habla por todos los personajes, BUG-005 lista de escenas sin refrescar, BUG-006 sin chips de etiquetas en escenas; P2: BUG-007 compartir ficha inútil, BUG-008 recuerdos sin procesar no editables, BUG-009 hamburguesa no abre cajón, BUG-010 chats de personajes borrados, BUG-011 macros `{user}`/`{{char}}` sin sustituir en fichas/previews; P3: BUG-012 thermal throttling 7+ min al primer turno). Cada uno con síntoma, stack cuando hay, repro, fix propuesto y archivos exactos. Es la base de los chats de reparación.
- `analisis/PLAN_PRUEBAS.md` — resultados del Bloque 2 (2.1 suspendido, 2.2/2.3 OK, 2.4/2.5/2.6 con bugs) añadidos a "Resultados registrados" con referencias a BUGS.md; la sección pendiente del Bloque 2 convertida en **re-pruebas tras corregir**; añadido segundo dispositivo de prueba (POCO duchamp) a la cabecera y enlace a BUGS.md.

**Estado de trabajo:** 14 archivos pendientes de commit (docs + QuickBench). Siguiente paso: chats limpios por prioridad desde `BUGS.md` (empezar por P0).

---

### 2026-11-16 — Sesión: docs del fork + prueba rápida de benchmark

**Qué y por qué:** el repo traía el README de upstream Box 3.5.7 (no representaba el fork). Se reescribió toda la documentación, se vació FUNDING (apuntaba al autor upstream), se quitó la "Prueba de velocidad" de Rendimiento (siempre decía "no hay modelo cargado": con LiteRT era imposible, y con GGUF exigía carga en la misma sesión) y se reubicó como diálogo propio en la app "Benchmark de modelos".

**Archivos:**
- `README.md` — reescrito completo en español: qué es Box RolePlay, características roleplay, herencia de Box 1.0.1 (con aviso destacado de que la base es 1.0.1 y el README heredado era 3.5.7), roadmap, compilación, créditos.
- `Android/README.md` — sustituido el banner ASCII de 318 líneas por estructura + compilación + rutas clave.
- `model_allowlists/README.md` — explica las allowlists por versión.
- `skills/README.md` — referencias "AI Edge Gallery" → "Box RolePlay" (crédito upstream conservado en comunidad).
- `.github/FUNDING.yml` — vaciado (antes `github: jegly`, `buy_me_a_coffee: jegly`).
- `analisis/PLAN_PRUEBAS.md` — **nuevo**: plan priorizado con resultados reales (Xiaomi 2311DRK48G, Android 16; GGUF carga 11 s, primer token 6 s, KV q8 OK, crash al saturar RAM, contador gen 2.3 t/s · prompt 4 t/s).
- `analisis/PRUEBAS.md` — sección "Motor – prueba de velocidad" actualizada (botón eliminado; medir con contador del chat).
- `Android/.../ui/roleplay/EnginePerfDialog.kt` — **eliminada** la sección "Prueba de velocidad" (queda: ajustes + mmproj + último turno).
- `Android/.../ui/home/BoxSettingsScreen.kt` — subtítulo de "Rendimiento del motor" sin "prueba de velocidad".
- `Android/.../ui/apps/QuickBenchDialog.kt` — **nuevo**: prueba rápida GGUF con diagnóstico honesto (nombre del modelo cargado, guía si no hay, distingue generando/liberado).
- `Android/.../ui/apps/BenchmarkAppScreen.kt` — "Prueba rápida del motor GGUF" abre `QuickBenchDialog` (antes reutilizaba `EnginePerfDialog`).
- `Android/.../runtime/LlamaCppModelHelper.kt` — añadido `loadedGgufModelName(): String?` (nombre del primer GGUF con `isModelLoaded`).
- `AGENTS.md` — **nuevo** (raíz): instrucciones automáticas para agentes IA (OpenCode/Claude/otros): reglas del proyecto, documentos vivos, compilación y dispositivo de prueba. Es el mecanismo de continuidad de memoria junto con este archivo.

**Pendiente tras esto:** reconstruir y probar QuickBench (ver Bloque 5 de `PLAN_PRUEBAS.md`).

---

### Resumen histórico pre-log (contexto del git log)

Hitos del fork anteriores a este registro (ver `git log --oneline` para detalles):

| Etapa | Contenido (commits aproximados) |
|---|---|
| Origen | Merge de upstream jegly/main en rama de trabajo; parches "roleplay fase 2" (`f4df716`) |
| Roleplay fase 3–8 | personas (`625b7da`), contexto GGUF (`dc86d81`), LiteRT Gemma 4 (`b5175c9`), swipes (`f742d48`), muestreo (`59a67a7`), motor por modelo (`6be8d8a`), memoria/lorebook (`51f98b8`, `a21008c`), biblioteca (`5b91566`), tarjetas ST (`ede76f7`), visión+pensamiento (`0382a36`), voz base (`8417d62`), especulativa (`28a71ee`) |
| Fase 1 | Rendimiento GGUF: lotes, ubatch, flash attn, caché KV, repack, mmap, contexto, prefill por trozos, estadísticas (`d5d70f4`) |
| Fase 2 | Voz: Pocket TTS (sherpa-onnx), altavoz, lectura automática, voz por personaje (`a84f61d`); descarga de voces desde HF (`fd31e27`, `604fe84`) |
| Fase 3 | Visión GGUF con mmproj/mtmd (`c911490`) |
| Fase 4 | Memoria larga: resumen automático al salir de ventana, panel "Información del chat" (`a110993`) |
| Fase 5 | Liberar modelo tras 10 min en 2.º plano y recarga (`2b39745`) |
| Fase 6 | Nombre "Box RolePlay", presets de muestreo (`5d87fef`) |
| Extras | Contador de rendimiento y exportar logs (`09694da`), pulido TTS (`b31e278`), bench de motor (`44af314`), copia de seguridad .zip (`284fd2d`) |
| Fase A | Inicio/configuración/inferencia propios, icono (`51f48ad`) |
| Fase B | Ficha/resumen de personaje (`0a8fc5b`) |
| Fase C | Mini-apps independientes (`c35f68d`) |
| Fase D/D2 | Escenas multipersonaje (`0261e8d`), barra de escena (`1fb7263`) |
| Fase E/E2 | Cajón lateral (`8e41412`), memoria en dos niveles (`b2e4764`, `a804ebb`) |
| Extras 2 | Motores guardados (`7e6a8a3`), voz en vivo (`6a89340`), motor por personaje (`9b44008`), grupos (`04f7748`), descarga GGUF desde HF (`07fe275`), sherpa AAR (`3c859d8`) |
