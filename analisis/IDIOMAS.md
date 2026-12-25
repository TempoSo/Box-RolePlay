# 🌍 Catálogo de idiomas — Nexo

Guía operativa para mantener, revisar y ampliar los idiomas de la interfaz sin romper lógica ni
datos guardados. El idioma de la **interfaz** es independiente del idioma del **contenido de
roleplay** (escenas, prompts, personajes) y del **idioma de la voz** (TTS/STT).

## Estructura actual

| Ruta | Idioma | Notas |
|---|---|---|
| `Android/src/app/src/main/res/values/strings.xml` | Español (por defecto) | Fallback para cualquier idioma no traducido. 2483 `string` y 13 `plurals`. |
| `Android/src/app/src/main/res/values-en/strings.xml` | Inglés | Mismas 2483 `string` y 13 `plurals`, con los mismos placeholders. |
| `Android/src/app/src/main/res/xml/locales_config.xml` | — | Declara `es` y `en` para el selector de idioma por app de Android 13+. |
| `Android/src/app/src/main/AndroidManifest.xml` | — | `<application android:localeConfig="@xml/locales_config">`. |
| `Android/src/app/src/main/res/values-night/themes.xml` | — | Solo temas del splash; no contiene textos. |

Los nombres de clave no cambian entre idiomas. Las claves de marca (`app_name`,
`app_name_first_part`, `app_name_second_part`) llevan `translatable="false"`. Los identificadores
estables que se guardan en preferencias, base de datos o archivos (nombres de modelos, archivos
Whisper, claves de `ConfigKey`, ids de tareas, presets de voz, etiquetas de modelos ASR) **no** se
traducen: solo se traduce su texto visible mediante recursos o helpers.

## Selector de idioma

- **Preferencia:** `nexo_language` / `language`, con `""` = «Seguir sistema», `"es"` o `"en"`.
- **Lógica:** `com.google.ai.edge.gallery.i18n.NexoLocale` (`SUPPORTED`, `saved`, `set`,
  `effectiveCode`, `systemTag`, `systemLanguage`, `systemIsSupported`, `wrap`, `recreate`).
  - «Seguir sistema» no fuerza nada y deja que Android elija los recursos.
  - Un idioma fijo envuelve el contexto base con `createConfigurationContext` en
    `com.temposo.nexo.GalleryApplication.attachBaseContext` y
    `com.temposo.nexo.MainActivity.attachBaseContext`, de modo que funciona también en Android 11/12
    sin selector de idioma por app. Al cambiarlo se recrea la actividad con
    `NexoLocale.recreate(context)`; `showNexoSettings` en `NexoSettingsScreen.kt` usa
    `rememberSaveable` para seguir en «Configuración de Nexo» en lugar de volver a la raíz.
  - En Android 13+ se respeta el idioma por app del sistema (`LocaleManager.applicationLocales`).
  - Si el sistema está en un idioma sin traducción, se usa español y el selector lo avisa.
- **UI:** `Android/src/app/src/main/java/com/google/ai/edge/gallery/ui/home/NexoSettingsScreen.kt`
  → tarjeta «Configuración de Nexo» → `NexoOwnSettingsScreen`, que reúne Apariencia e Idioma de
  Nexo con la misma estética. La lista de opciones está en `languageOptions` de esa pantalla.
- **Por qué no se cachean textos:** las tareas integradas (`Task`) y algunos ViewModels Hilt viven
  todo el proceso con el contexto de arranque. Por eso hay textos que **no** deben guardarse ya
  traducidos en esos objetos: se resuelven al pintar con los helpers de abajo.

## Dónde se localiza cada texto o dato

| Texto / dato | Dónde se localiza | Cómo se muestra |
|---|---|---|
| Pantallas, diálogos, avisos, accesibilidad y catálogos propios | `values/strings.xml` y `values-en/strings.xml` | `stringResource(R.string.…)` en Compose o `context.getString(...)` con el contexto actual. |
| Tareas integradas (`Task.label`, `description`, `shortDescription`) | Recursos `common_llm_chat_*`, `common_ask_image_*`, `common_ask_audio_*`, `ct_agent_task_*`, `misc1_task_*`, `misc2_whisper_task_*`, `misc2_imagegen_task_*`, `tiny_garden_task_*`, `mobile_actions_task_*` | `com.google.ai.edge.gallery.data.TaskText` (`label`, `description`, `shortDescription`, con `Context` o `@Composable`). Si la tarea no es integrada, usa los campos originales. |
| Apariencia: fondos y expresiones | `appearance_wallpaper_*`, `appearance_expression_*` | `CharacterAppearanceStore.labelsFor(context, id)` y `expressionLabel(context, value)`; el id guardado (`nebula`, `Feliz`…) no cambia. |
| Paletas de tema | `NexoPaletteMode.labelRes` / `label(context)` | La `label` del enum queda como fallback; la UI usa `stringResource(mode.labelRes)` o `mode.label(context)`. |
| Errores y avisos de excepción (tarjetas, tienda, HF, descargas, ASR, TTS, benchmark, motor ocupado, AICore y fallbacks de carga/inferencia GGUF) | `card_err_*`, `store_err_*`, `store_http_*`, `hf_err_*`, `asr_*`, `ttsx_err_*`, `ttsx_pktv_*`, `bench_*`, `rp_err_*`, `aicore_*`, `sys_offline_blocked_network` | Helper `com.google.ai.edge.gallery.i18n.nexoText(context, @StringRes, fallback, args)` y overloads con `Context? = null` en parsers/helpers puros; con contexto resuelven recurso y sin contexto conservan el texto español para pruebas. `AICoreModelHelper` guarda `appContext` para `runInference` y `LlamaCppModelHelper` resuelve sus fallbacks `rp_err_model_load_failed`/`rp_err_inference_failed`. |
| Importación/exportación de copia de seguridad | `backup_section_*` | `BackupSection.labelRes` y `RestoreBackupDialog`; el `id` de la sección es estable. |
| Importación/exportación de chats | `chat_export_*` | `ChatHistoryViewModel` arma el encabezado y las etiquetas con `context.getString`. |
| Compartir logs | `logs_share_title`, `logs_share_subject` | `LogExporter.share(context)` usa `context.getString`; el contenido técnico del reporte no se traduce. |
| Notificaciones y canal de descargas | `sys_download_channel`, `sys_download_channel_desc`, `sys_downloading_model`, `sys_downloading_named`, `sys_downloading_progress`, `sys_model_generic` | `DownloadWorker` y `DownloadLinkWorker` resuelven título/progreso/etiqueta con `applicationContext.getString`; el progreso de la lista enlazada usa `DownloadLinkFormat.progress(link, stringResource(R.string.common_of))`. |
| Frases de muestra TTS y importación de voz | `ttsx_pktv_*`, `ttsx_err_sp_*`, `ttsx_err_onnx_*`, `ttsx_err_npy_*`, `ttsx_err_proto_*` | `TtsSamples.forLanguage/forVoice` elige la frase según el idioma de la voz (no el de la interfaz); los parsers `PocketPktv`, `PocketBosPatch`, `SentencePieceModel`, `KokoroVoiceMix` reciben `Context?` opcional. |
| Prompts de plantilla y habilidades | `prompt_template_label_*`, `skill_*` | `PromptTemplateConfigs` usa `@StringRes`; `SkillManagerViewModel` resuelve errores con contexto. |
| Benchmark | `bench_status_*`, `bench_err_*` | `BenchRunner` usa recursos con el contexto de la app. |
| Categorías del inicio | `Category.labelStringRes` (`category_*`) | `stringResource`/`getString` en Inicio. |
| Grupos del cajón lateral (Chat libre, Escenas, Sin personaje) y fallback «Usuario» | `home_drawer_free_chat`, `home_drawer_scenes`, `home_drawer_no_character`, `home_drawer_user` | `DrawerGroup.nameRes` y `personaName` vacío se resuelven en `NexoDrawer.kt` con el `Context` actual; el nombre real de personajes/persona no se traduce. |
| Nombres y descripciones de Whisper | `stt2_whisper_*_name` / `_info` en `WhisperCatalog` | `WhisperCatalog.displayName/displayInfo`; en el gestor de modelos, `ModelText.displayName/displayInfo`. |
| Descripciones de modelos recomendados LiteRT-LM del allowlist | `assets/model_allowlist.json` conserva el texto original; la UI usa `model_info_*` por archivo | `com.google.ai.edge.gallery.data.ModelText` (fallback a `Model.info` si no hay recurso). También localiza el nombre visible de Whisper. |
| Modelos, proyectores y variantes de la tienda/catálogo | `ct_catalog_*` | `DownloadLinkCatalog` resuelve etiquetas y notas con `resolveString` usando el contexto de la app (`attach`). |
| Claves de configuración de modelos | `ConfigKeys.LABEL_RES_BY_ID` (`data_config_*`) | `ConfigKey.displayLabel(context)` / `ConfigKeys.label(context, key)`; `ConfigKey.label` sigue siendo la clave estable guardada. |
| Modelos de voz a texto sherpa (Kroko/Parakeet) | `AsrPresets` (`stt2_asr_kroko_*`, `stt2_asr_parakeet_*`) | `AsrPresets.label(context, storedLabel)` / `labelResOf`. |
| Idiomas disponibles de Whisper/STT | Códigos ISO en `SttModels.LANGUAGES` | Nombre visible con `SttModels.displayLanguage(code, locale)` según el idioma de la app; `searchLanguages` busca por nombre traducido. |
| Idiomas y etiquetas de voces/modelos TTS | `TtsModels.languagesOf`, `Voice.language`, `VoiceLibrary.languageName` | Etiqueta persistente por voz/modelo (`es`, `en`, `pt`…); las voces sin etiqueta solo aparecen en «Todos los idiomas». `VoiceFx.presetLabel` traduce presets sin cambiar su clave guardada. |
| Nombres de modelos/variantes Kokoro, Supertonic, MediaPipe y Pocket | Recursos `ttsx_*`, `tts_*` y helpers de `KokoroModelFiles`, `SupertonicModelFiles`, `MediaPipePocketModelFiles`, `PocketHfSelect` | Se resuelven con `Context`/`stringResource`; los archivos y etiquetas guardadas no se tocan. |
| Idioma de escenas | `SceneLanguage.labelRes` (`data_scene_language_*`) | Se muestra con `stringResource`; el código guardado (`auto`, `es`, `en`…) es estable. |
| Estilos de visualizador, calidad de voz, audits y biometría | `VoiceVisualizerStyle`, `VoiceQuality`, `VoiceQualityAudit`, recursos `vs_*`/`ttsx_*`/seguridad | Recursos con `@StringRes` y fallback en Kotlin. |
| Apps propias (rejilla de Apps y apps fijadas) | `NexoAppRegistry` (`app_apps_*_name` / `_desc`) | `stringResource(app.nameRes)` y búsqueda con `context.getString`. |
| Guion de ejemplo de Tomas (Estudio de voz) | `VoiceScript.DEFAULT` (es) y `VoiceScript.DEFAULT_EN` (en) | `VoiceScript.defaultFor(context)` elige según `NexoLocale.effectiveCode`; `VoiceLabSettings.load` migra el valor guardado si era el guion español por defecto en inglés. El campo guarda el texto editable; el botón «Restaurar guion de ejemplo» usa `vs_script_restore_default`. |
| Textos del sistema Android (selector de idioma, permisos…) | Android / `LocaleManager` | Los aporta el sistema; no se duplican en recursos. |

### Contenido que no se traduce a propósito

- **Mensajes, personajes, escenarios, lorebooks y memoria**: son contenido del usuario o del autor;
  se guardan tal cual. Los prompts internos del rol y las herramientas de function calling se
  envían al modelo en su idioma de trabajo.
- **Identificadores, URLs, nombres de archivo y claves persistidas**: nombres de modelos
  (`Gemma-4-E2B-it`, `Qwen2.5-1.5B-Instruct`…), `BuiltInTaskId`, `ConfigKey.id`, claves de prefs,
  nombres de archivo `.litertlm`/`.gguf`/`.bin`, etiquetas estables de ASR/TTS y valores de presets.
- **Nombres propios de marcas/modelos**: «Whisper», «Gemma», «Qwen», «DeepSeek», «Tiny Garden»,
  «Mobile Actions», «Kokoro», «Pocket TTS», «Supertonic», etc.
- **Normalización interna de voz** (`SpeechText`): los símbolos se convierten en palabras para que
  los motores TTS los pronuncien; es lógica del motor, no texto de interfaz.
- **Idiomas/nombres nativos de voces** (`VoiceLibrary.LANGUAGE_NAMES`) y nombres de idioma del
  sistema: se muestran en su propio idioma o los resuelve `Locale` con el idioma de la app.

## Cómo añadir un idioma nuevo (p. ej. francés `fr`)

1. Copiar `Android/src/app/src/main/res/values/strings.xml` a `res/values-fr/strings.xml`.
2. Traducir solo el texto visible; **no** cambiar nombres de claves ni `%s`, `%1$s`, `%d`, `%1$d`,
   `%2$d`, `%%`, escapes `\n`/`\'`, CDATA, etiquetas HTML/Markdown ni enlaces.
3. Añadir `<locale android:name="fr"/>` en `res/xml/locales_config.xml`.
4. Añadir `"fr"` a `NexoLocale.SUPPORTED` y la opción correspondiente en `languageOptions` /
   `nativeName` de `NexoSettingsScreen.kt` (incluido el fallback en español si el sistema usa un
   idioma no soportado).
5. Revisar que los recursos con `@StringRes`/fallback (`TaskText`, `ModelText`, `WhisperCatalog`,
   `AsrPresets`, `ConfigKeys`, `SceneLanguage`, `NexoAppRegistry`, `DownloadLinkCatalog`) tengan su
   texto en el nuevo catálogo. No hace falta tocar la lógica de cada pantalla.
6. Comprobar que las claves, `plurals` y placeholders coinciden con `values/strings.xml`.
7. Compilar y verificar que el recurso está empaquetado:

```bash
cd Android/src
./gradlew :app:assembleRelease --offline
/home/TempoSo/Android/Sdk/build-tools/37.0.0/aapt2 dump resources \
  app/build/intermediates/apk/release/app-release.apk | grep -A6 'string/rpmain_settings_title'
```

Debe aparecer una entrada `(fr) "..."` junto a la española y la inglesa.

## Cómo añadir una cadena o un texto localizable nuevo

- **Pantalla nueva:** añade la clave en `values/strings.xml` y `values-en/strings.xml` y usa
  `stringResource`/`context.getString`; evita guardar el texto traducido en un `ViewModel` o
  `Task` de vida de proceso.
- **Tarea integrada nueva:** añade sus tres claves (`*_label`, `*_description`,
  `*_short_description`) y registra su `BuiltInTaskId` en `TaskText` (label, description,
  shortDescription).
- **Modelo del allowlist o Whisper nuevo:** añade nombre/descripción en ambos catálogos y su
  archivo en `ModelText` (o en `WhisperCatalog` si es Whisper).
- **Etiqueta de configuración nueva:** añade la clave `data_config_*` y el id en
  `ConfigKeys.LABEL_RES_BY_ID`; conserva `ConfigKey.label` como identificador estable.
- **Preset/estilo/enum nuevo:** guarda un id estable en inglés/código y resuelve su etiqueta visible
  con `@StringRes` o un helper `label(context, …)`.

## Verificación rápida antes de publicar

```bash
# 1. Mismas claves en ambos catálogos y todas las referencias R.string.* existen
python3 - <<'PY'
import re, pathlib
root = pathlib.Path('Android/src/app/src/main')
es = set(re.findall(r'<string name="([^"]+)"', (root/'res/values/strings.xml').read_text()))
en = set(re.findall(r'<string name="([^"]+)"', (root/'res/values-en/strings.xml').read_text()))
assert es == en, (es ^ en)
refs = {m for p in root.rglob('*.kt') for m in re.findall(r'R\.string\.([A-Za-z0-9_]+)', p.read_text(errors='ignore'))}
assert refs <= es, refs - es
print(len(es), 'claves OK')
PY

# 2. Pruebas unitarias y APK
./gradlew :app:testDebugUnitTest --offline
./gradlew :app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a' '-Pandroid.injected.testOnly=false' -x lintVitalRelease --offline
```

En dispositivo, comprobar en español e inglés: cambio de idioma en vivo y persistencia tras
reabrir; Configuración → Configuración de Nexo; Inicio y modal de tareas; gestor de modelos
(descripciones Whisper/LiteRT-LM); cajón lateral (Chat libre/Escenas/Sin personaje/Usuario); Estudio
de voz → Tomas (guion y botón de restaurar); y que el contenido de roleplay y la voz conservan su
propio idioma.
