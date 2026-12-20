# Plan de pruebas — Box RolePlay (rama `desarrollo`)

> **Documento vivo.** Arriba queda solo lo pendiente; las re-pruebas ya verificadas se archivan al final.
> Última actualización: 2026-12-20 (creación de voces con servidor: Pocket MediaPipe + Supertonic 3) · Checklist original: [`PRUEBAS.md`](PRUEBAS.md) · Registro: [`CAMBIOS.md`](CAMBIOS.md) · Abiertos/dudosos: [`BUGS.md`](BUGS.md) · Cerrados: [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md)

**Equipo de prueba:** Xiaomi 2311DRK48G · Android 16 (SDK 36) · arm64-v8a · app v1.1.0 (100)
**Bloque 2 probado además en:** POCO duchamp · HyperOS 3.0.9.0 · Android 15 (fingerprint del crash de BUG-001).
**Modelo principal:** gemma-4-E4B-it-qat-q4_0-heretic-Q4_0_PURE.gguf · mmproj BF16 · contexto 2048

---

## ✅ Probado en dispositivo — Motorola one fusion (Android 11, API 30), 2026-12-20

APK release arm64 `543.428.181 B` (MD5 `c4c75d029e2504938a953c570a4cd253`, sin `testOnly`) · Gemma-4-E2B-it LiteRT-LM · Supertonic 3 (voz 0, 5 pasos) · sin modelo ASR local instalado.

- [x] **Instalación y arranque**: instala en Android 11 con `minSdk 30`; el tema cae a la paleta estática sin `Resources$NotFoundException` (colores dinámicos solo desde API 31).
- [x] **Modo llamada arranca en Minimal**: orbe + estado + última frase, **sin** campo de texto; el altavoz activa/silencia la voz; en Texto aparece el campo «Escribe un mensaje…» y «Enviar mensaje».
- [x] **Minimal↔Texto**: botón superior, botón del dock, toque en el orbe y swipe abajo/arriba (umbral 64 dp) cambian de modo; la transcripción en burbujas aparece en Texto.
- [x] **Enviar desde Texto**: respuesta de Gemma E2B y locución completa con Supertonic (2 trozos, 59 car, 4,19 s de audio, 0 bucles, 0 descartes, sin `0 muestras`).
- [x] **Barge-in por texto**: con «Hablando…» visible, preescribir «Para» y enviar cancela la síntesis en curso (`Voz: lectura cancelada durante la síntesis`) y responde/locuta el turno nuevo sin solapes.
- [x] **Visualizador configurable**: chips Orbe/Barras/Onda/Anillo en «Modelos y voces» con vista previa y descripción; la preferencia persiste al cambiar de estilo y abrir la llamada con Anillo no crashea.
- [x] **Micrófono del sistema sin cortar el TTS**: sin ASR local, el micro se pausa mientras el personaje piensa/habla; el reconocedor de Google ya no pide foco de audio durante la locución ni provoca `onAudioFocusChange(-2)`.
- [ ] **Pendiente en Xiaomi**: barge-in oral real, filtro de eco y AEC con ASR local (Whisper/sherpa/Parakeet), voces por personaje y ajuste rápido de voz dentro de la llamada.
- **Nota de memoria**: con Gemma E2B LiteRT-LM + Supertonic en 3,7 GB de RAM el sistema queda muy justo (`MemFree ~110 MB`, `MemAvailable ~1,6 GB`); vigilar cierres por `lowMemory`.

---

## 🚧 Pendiente — Creación de voces con servidor (PocketTTS MediaPipe + Supertonic 3)

> Plan y contrato completos en [`PLAN_VOCES_CLONADAS.md`](PLAN_VOCES_CLONADAS.md). Código del backend en `servidor_voces/`.

- [ ] **Backend desplegado**: Space Docker (HF) arranca, `GET /health` responde con `pocket` y `supertonic` disponibles, y acepta `POST /v1/voices` con `X-API-Key`.
- [ ] **Pocket real (servidor)**: subir un WAV limpio en español → `done` → descargar `PKTV`; colocarlo en `voices/<id>.bin` junto a `pocket_tts_es_int8.litertlm` y sintetizar con `voiceId=<id>` en MediaPipe (sin tocar el `.litertlm`). Comparar voiceId lateral con `lola`.
- [ ] **Pocket importación integrada**: copiar una voz pública española preconvertida (p. ej. `anna`, `azelma`, `mary`) a `voices/<id>.bin` y que aparezca en la biblioteca de Nexo, se pueda «Probar» y asignar a un personaje.
- [ ] **Supertonic real (servidor)**: clonar una muestra en español con frase guía; medir tiempo con `--iters 60 --voice-quality 5`; descargar `voice.bin` (51.760 B) y comprobar dims `(1,50,256,1,8,16)`.
- [ ] **Supertonic en Nexo**: el estilo propio se carga con `sid=0` sin duplicar los ONNX; probar voz clonada en la mini app y en un personaje, cambiar entre preset y clonada.
- [ ] **Selector «Crear voz»**: Pocket Sherpa conserva el flujo actual (WAV local); Pocket MediaPipe y Supertonic muestran grabar/importar WAV/importar voz integrada, consentimiento y estados de progreso; nada de abrir navegador ni Colab.
- [ ] **Biblioteca y «Probar»**: la voz creada queda guardada con nombre editable, motor, duración; se puede reproducir una frase de prueba, borrar con confirmación y asignar como voz de personaje/predeterminada; funciona sin conexión tras descargarla.
- [ ] **Voces integradas sin servidor**: catálogo de voces públicas (Pocket `PKTV` españolas; Supertonic JSON/voice.bin) importable al instante.
- [ ] **Fallos y privacidad**: servidor dormido/cold start (mensaje y reintento), sin red, WAV inválido o >30 s, sin consentimiento (no se envía), job caducado (404), error del motor; el WAV no queda guardado en el servidor y el aviso de privacidad es visible antes de subir.
- [ ] **Motor Pocket MediaPipe estable**: llamada/lectura con `lola` y con una voz lateral clonada; medir RTF y memoria en Motorola (Android 11) y Xiaomi; comprobar crédito CC-BY-4.0 a Kyutai visible.

---

## 🚧 Pendiente — Contexto por modelo (APK 2026-12-08)

- [ ] **Recomendado por RAM**: en «Mis modelos → Editar» de un modelo descargado, el contexto inicial
      coincide con el recomendado para el móvil (8 GB → 4096) y lo indica bajo el campo.
- [ ] **Slider**: moverlo entre 1024 y 10240 con paso 256; el texto de al lado se actualiza.
- [ ] **Texto 512–32768**: escribir `0`, `1` o `300` → al guardar queda **512**; escribir `40000` o
      `999999` → queda **32768**. El slider se queda en su extremo y avisa.
- [ ] **Avisos**: con 1024 avisa de que olvidará rápido; con un valor por encima del recomendado
      avisa de posibles cierres por RAM; con 32768 avisa de lentitud.
- [ ] **Persistencia**: cambiar el contexto, cerrar y reabrir la app; el modelo conserva el valor y el
      chat muestra «Contexto: N tokens».
- [ ] **GGUF real**: con un GGUF, poner 2048 y comprobar en el diálogo de información que el máximo
      es 2048; subir a 4096, reabrir el chat y comprobar que la barra usa 4096 (el motor recarga).
- [ ] **LiteRT**: un modelo LiteRT muestra el mismo dato y la ventana deslizante respeta ese número
      (si el motor recorta, la app sigue funcionando sin reinicios en bucle).
- [ ] **Sin contexto en el chat**: el diálogo «Configurations» ya no muestra «Max tokens»; sí sigue
      mostrando Accelerator y Enable thinking.
- [ ] **Sin contexto en el import**: al importar un LiteRT ya no aparece «Default max tokens»; el
      modelo queda con 4096 y al terminar se aplica el recomendado por RAM/tamaño.
- [ ] **Sin contexto en Rendimiento**: «Rendimiento del motor» ya no tiene «Longitud del contexto»;
      un preset guardado antes con contexto no cambia el contexto del modelo al aplicarlo.

---

## 🚧 Pendiente — Parakeet TDT 0.6B v3 (fase 5, tanda C, APK 2026-12-03)

- [ ] **Descarga**: «Voz a texto» → Modelos → sección de dictado local → «Descargar modelo de
      dictado» → elegir «Parakeet TDT 0.6B v3 (25 idiomas)». Baja ~670 MB con progreso y se puede
      cortar y reanudar. Al terminar queda instalado y activo.
- [ ] **Independencia de Kroko**: con Kroko y Parakeet instalados, cada uno tiene su propio
      círculo de activo; activar uno no desactiva el otro (son familias distintas) y borrar uno no
      afecta al otro.
- [ ] **En vivo**: elegir Parakeet en el selector de motor, volver a «En vivo» y pulsar «Empezar a
      escuchar». El primer turno tarda más («Cargando Parakeet…»); al callar aparece el texto y
      vuelve a escuchar solo. Los turnos siguientes son más rápidos.
- [ ] **Español y otro idioma**: dictar una frase en español y otra en inglés sin cambiar nada; el
      modelo detecta el idioma. Comprobar que no se cuela texto en otro idioma.
- [ ] **Voz baja**: hablar muy bajo o con el móvil lejos y comprobar que acierta (se normaliza la
      ganancia antes de transcribir).
- [ ] **Archivo**: con Parakeet elegido, transcribir un audio de más de 40 s; la barra avanza por
      trozos y el texto no se corta a mitad de palabra en las pausas.
- [ ] **Chat manos libres**: con Parakeet elegido, usar el micrófono del chat; envía el turno al
      callar y no captura la respuesta del personaje (el modelo sigue cargado entre turnos).
- [ ] **Memoria**: con un GGUF grande cargado y Parakeet activo, dictar varios turnos sin cierres
      por memoria; al salir de «Voz a texto» los ~640 MiB se liberan (la app sigue fluida).
- [ ] **Sin modelo**: con Parakeet elegido pero sin descargar, «En vivo» avisa de que falta el
      modelo y el chat cae al sistema en vez de fallar.

---

## 🚧 Pendiente — Pulido de «Voz a texto» (fase 5, APK 2026-12-03)

- [ ] **Archivo sin Whisper**: sin modelo instalado, «Elegir audio» aparece desactivado con el texto «Instala un modelo para elegir audio»; el botón de descarga sigue llevando a «Modelos».
- [ ] **Dictado continuo (streaming)**: en «En vivo» los turnos se encadenan sin cerrar el micrófono. Decir dos frases seguidas con una pausa corta y comprobar que no se pierde la primera palabra de la segunda.
- [ ] **Silencio no corta la sesión (Whisper)**: empezar a escuchar y no hablar durante ~8 s; aparece «No se oyó nada; sigo escuchando…» y el dictado **sigue activo**. Repetir con una tos corta.
- [ ] **Estado de carga**: el primer arranque del streaming muestra «Cargando voz local.»; el primer turno de Whisper avisa de que la primera vez tarda por cargar el modelo.
- [ ] **Texto editable**: en «En vivo» y en «Archivo» se puede corregir el texto antes de «Copiar»; «Vaciar» sigue limpiando todo.
- [ ] **Aclaración de modelos**: la cabecera de «Modelos» dice qué usa «En vivo», qué usa el chat, qué usa «Archivo» y que «Entender audio» necesita LiteRT-LM.
- [ ] **Chat sin cambios**: en el chat el micrófono se sigue cerrando al enviar (no debe capturar la respuesta del personaje).

## 🚧 Pendiente — App «Voz a texto» unificada (APK 2026-12-03)

- [ ] **Acceso**: en Inicio hay una sola app «Voz a texto»; ya no aparecen «Transcripción» ni «Preguntar con audio».
- [ ] **Pestañas**: abre con «En vivo», «Archivo» y «Modelos»; «Entender audio» solo aparece si hay un modelo con `llmSupportAudio` (Gemma 4) en la tarea de audio.
- [ ] **En vivo (streaming)**: pulsar «Empezar a escuchar», ver los parciales, callar y comprobar que el turno se añade y sigue escuchando para el siguiente; «Copiar» y «Vaciar» funcionan.
- [ ] **En vivo (Whisper)**: elegir «Whisper por turnos» en «Modelos», volver a «En vivo» y hablar y callar; tarda un poco y aparece el texto completo del turno. Antes decía «No hay modelo de dictado listo» aunque Whisper Small estuviera instalado; ahora debe arrancar sin marcar el modelo a mano.
- [ ] **Interruptor sin Kroko/Parakeet**: con Whisper instalado y sin modelos de sherpa, «Usar el dictado local en el chat» debe seguir activo y avisar de que se usará Whisper; con ningún modelo de ningún motor, se deshabilita.
- [ ] **Lista contextual de Whisper**: en «Modelos», con Kroko o Parakeet seleccionados no deben aparecer «Idioma de Whisper» ni la lista de Whisper; al elegir «Whisper por turnos» vuelven el idioma y los modelos con su tamaño.
- [ ] **Catálogo nuevo de Whisper**: en «Modelos» aparecen Whisper Small multilingüe, Small q5_1, Medium, Medium q5_0, Large v3 Turbo, Turbo q5_0 y Large v3, con su tamaño real. Descargar uno ligero (Turbo q5_0 o Medium q5_0) y comprobar que transcribe; el Large v3 solo en un móvil con RAM de sobra.
- [ ] **Manos libres del chat con Whisper**: con Whisper instalado y elegido, el micrófono del chat transcribe el turno y envía; no debe caer al sistema ni decir que falta el modelo.
- [ ] **Archivo**: elegir un `.wav/.mp3/.m4a` del teléfono; muestra progreso por ventanas de 30 s y el texto se puede copiar. Sin modelo, el botón lleva a «Modelos».
- [ ] **Descargas**: en «Modelos» se descarga un Whisper con progreso y reanudación; al terminar queda seleccionable y se puede usar en «Archivo» y en el dictado del chat.
- [ ] **Entender audio (sin modelos)**: con el catálogo de audio pero ningún modelo descargado, la
      pestaña muestra «No tienes ningún modelo con audio instalado», «Buscar modelos con audio» y la
      lista de compatibles con «Descargar»; ningún botón abre la pantalla antigua de descarga.
- [ ] **Entender audio (lista)**: cada modelo compatible muestra tamaño y estado; los instalados
      tienen «Abrir» y abren el chat de audio, los no instalados tienen «Descargar» y llevan a
      Modelos → Catálogo. Al volver tras descargar, la fila pasa a «Abrir» sin reiniciar.
- [ ] **Entender audio (instalado)**: con Gemma 4 instalado, «Abrir» lleva al chat de audio del
      modelo; sin ningún modelo de audio en el catálogo, la pestaña no existe.
- [ ] **Dictado del chat en streaming**: sigue igual que antes (parciales y auto-envío) y funciona sin conexión.
- [ ] **Dictado del chat con Whisper**: con «Whisper por turnos» elegido, el micrófono del chat graba el turno y envía al transcribirlo; sin Whisper instalado cae al streaming o al sistema.
- [ ] **Ajustes de voz**: «Texto a voz» ya no muestra la sección de dictado; los modelos de dictado solo están en «Voz a texto → Modelos».

---

## 🚧 Pendiente — Dictado local en streaming (APK 2026-12-03)

- [ ] **Descarga**: app «Voz a texto» → Modelos → sección de dictado local → «Descargar modelo de dictado (español)» baja Kroko ES (~149 MB) y Silero (~2 MB) con barra de progreso; cortar y reintentar reanuda.
- [ ] **Parciales**: con el interruptor activo, el micrófono del chat usa el dictado local y el texto aparece en el campo mientras hablas (no el del sistema).
- [ ] **Auto-envío**: al callar (~1 s) o cuando el decodificador marca endpoint, el turno se envía solo y el micrófono se cierra; vuelve a escuchar cuando el personaje termina y el TTS calla.
- [ ] **Sin conexión**: en modo avión, con el modelo ya descargado, dictar y enviar funciona igual.
- [ ] **Modelo caliente**: la segunda frase responde mucho antes que la primera (el encoder se carga una vez por chat).
- [ ] **Rendimiento**: el log `AGNexoAsr` muestra «Modelo ASR cargado en N ms» y la app aguanta con el GGUF cargado (sin cierres por memoria).
- [ ] **Respaldo**: sin modelo o con el interruptor apagado, cae al dictado del sistema y el chat sigue funcionando.
- [ ] **Borrar modelo**: al borrar el modelo en «Voz a texto → Modelos» desaparece de la lista y el chat vuelve al dictado del sistema.
- [ ] **Ruido corto**: una tos o un golpe no envían mensaje; una frase normal sí.
- [ ] **Whisper**: en la app de transcripción, grabar más de 30 s corta solo, transcribe y avisa; español e inglés sin tocar el idioma.

---

## 🚧 Pendiente — Roleplay: persona como hablante y guion (código 2026-12-07)

- [ ] **Formato del narrador**: una respuesta con `[El viento cruza la sala.]` debe verse en cursiva **conservando los corchetes** (también si la línea la escribes tú como `Narrador: […]`); un `[Héctor lanza arena.]` suelto también debe caer en narrador. Los personajes deben usar `*acción*`; si el modelo escribe `Rachel: [sonríe]`, debe verse como `*sonríe*` (cursiva) y guardarse así, sin corchetes.
- [ ] **Acciones y diálogo**: `*mira al suelo*` en cursiva y `"No debería estar aquí"` como texto normal dentro del bloque del personaje.
- [ ] **Salto de escena**: una línea `---` debe verse como separador, no como texto.
- [ ] **Narrador observador**: en un turno normal no debe decidir las acciones de la persona ni escribir su diálogo/pensamientos; con el chip Narrador + vacío describe; con Sugerir propone una acción puntual.
- [ ] **1 a 1 intacto**: un chat normal no debe interpretar `[...]`, `*...*` ni `---` como formato de escena; sigue con la tarjeta.
- [ ] **Configuración del chat**: en roleplay y 1 a 1, el diálogo de configuración ya no debe mostrar TopK, TopP ni Temperature; sí Max tokens (lectura), Accelerator y Enable thinking, además de System prompt. Cambiar el muestreo en «Muestreo» debe seguir aplicándose.
- [ ] **Configuración del chat (1 a 1)**: el mismo diálogo en un chat con personaje; no debe haber campos de muestreo duplicados.
- [ ] **Configuración del chat (libre)**: el chat libre usa `LLM_CHAT`, así que tampoco muestra TopK/TopP/Temperature; usa el muestreo predeterminado del modelo/servicio.
- [ ] **Max tokens pendiente**: sigue siendo de solo lectura; la decisión de moverlo a Modelos → Editar o a un ajuste global queda pendiente.
- [ ] **Barra de escena**: con narrador activo debe verse `Aleatorio · Narrador · Sugerir │ Persona · personajes`, con iconos solo en los tres controles y la línea de separación centrada a la altura de los chips; el silenciado usa el icono Material de altavoz tachado, no un emoji. La persona y los personajes van sin icono. El chat 1 a 1 no muestra la barra. La línea debe quedar centrada de verdad (los chips miden 48 dp de alto y la línea 18 dp): no debe empezar arriba ni terminar a la mitad del chip.
- [ ] **Chips de acción compactos**: `Aleatorio`, `Narrador` y `Sugerir` se ven solo como icono y dejan sitio a la persona y a los personajes. Al mantener pulsado cualquiera de los tres aparece un globo con su nombre y una frase de ayuda; al tocar sigue haciendo lo mismo que antes (azar, elegir narrador, sugerir). Con TalkBack, cada icono se anuncia con su nombre.
- [ ] **OOC**: en una escena, escribir `((haz que entre un ladrón))` debe guardarse tal cual, sin firma de hablante, y responder en texto normal (sin bloques `Nombre:` ni narración en cursiva) aunque «El modelo responde a mis mensajes» esté apagado. La respuesta OOC no debe trocearse como escena y no debe contar como turno de un personaje. En un chat 1 a 1, `((…))` sigue siendo texto normal.
- [ ] **Charlatanería**: en Editar roleplay → Participantes, poner a un personaje al 100 % y a otro al 10 %; pulsar 🎲 varias veces y comprobar que el del 100 habla mucho más, sin repetir hasta que hayan hablado todos los de peso > 0 desde tu último mensaje. Bajar uno al 0 %: el 🎲 no lo elige nunca, pero su chip + enviar vacío sí le hace hablar. Con todos al 0 % o silenciados, 🎲 avisa y no elige a nadie. Una escena antigua sin el ajuste se comporta como todos al 50 %.
- [ ] **Modelos agrupados**: en «Voz a texto → Modelos», debajo de «Modelos Whisper» hay dos botones a lo ancho, **Multilingüe** (por defecto) e **Inglés**. En Multilingüe se ve una fila por familia (Tiny/Base/Small/Medium/Turbo/Large) y su hoja con f16/q8_0/q5_1/q5_0; en Inglés, las familias Tiny/Base/Small/Medium con **English f16/q8_0/q5_1** (q5_0 en Medium). No debe quedar ningún filtro «Inglés» arriba. La tarjeta recomendada cambia según la pestaña y coincide con la RAM. Turbo y Large v3 avisan de que no tienen versión inglesa. Comparar q8_0 con q5_1/q5_0 y f16.
- [ ] **Idioma de Whisper plegado**: el bloque muestra un solo chip «Idioma: Automático»; al tocarlo aparece el buscador y la fila de idiomas curados, con el aviso de que faltan idiomas y hay que buscarlos. Buscar «finés» o «húngaro» y comprobar que aparecen; elegir uno, cerrar y reabrir la app: debe seguir elegido («Idioma: Finés»). Con un modelo `English` activo el selector desaparece y se avisa de que solo transcribe en inglés; al volver a un multilingüe reaparece con el idioma guardado.
- [ ] **TTS por frases (no por comas)**: con «hablar mientras se genera» activo (o en modo pro), el TTS debe empezar con la **primera cláusula entera** (espera a la coma hasta 10 palabras; si no hay, arranca a las 5), no al terminar el bloque. El primer trozo no debe partir una cláusula por la mitad («…un vínculo | profundo de afecto,»). A partir de ahí, **frase completa** hasta el punto: el ejemplo del amor debe oírse en 3 trozos (hasta «afecto,» / hasta «tiempo.» / hasta «obra.») y no en 6 por comas. Una frase de 200 caracteres sin punto se corta por la cláusula o el espacio más cercano. Nunca se corta una palabra a la mitad.
- [ ] **Slider de pasos (rangos de los autores)**: con Supertonic activo, «Ajustes de voz» muestra «Pasos de Supertonic: 6» por defecto con slider 5–12 y la nota de Supertone; con Pocket, «Pasos de Pocket: 1» con slider 1–10 y la nota de Kyutai/sherpa; con Kokoro no aparece. Mover el slider debe guardar al instante (reabrir y confirmar) y el log `AGLTts` debe mostrar `pasos=…` con el valor elegido.
- [ ] **Supertonic a 6 pasos y prioridad al precargar**: en frío y con Gemma escribiendo, abrir el modo pro y comprobar que el primer `AGLTts` de Supertonic muestra `pasos=6 hilos=2` y RTF ~0,75-0,85 (antes 1,14 con `pasos=8`); no debe haber huecos entre trozos de más de ~0,5 s. Si el slider se había quedado guardado en 8, bajarlo a 6 a mano.
- [ ] **Diagnóstico de cancelación de LiteRT**: enviar un mensaje, pulsar detener a mitad de respuesta y exportar logs: `[DIAG]` debe decir «parada: CANCELADA (el usuario o la app la cortó)» y no «terminó la respuesta».
- [ ] **Chat nuevo sin NPE**: abrir un chat libre sin personaje y enviar dos mensajes seguidos: no debe aparecer «Failed to prepare the conversation» ni un NPE en `applySystemPromptIfNeeded`, y el segundo turno no debe registrar `se recrea la conversación (motivo=FIRST_TURN, historial=2)`.
- [ ] **Hilos en automático**: en «Hilos TTS» el slider debe venir en Auto (0) y mostrar «Auto (2)» para los tres motores (Pocket, Supertonic y Kokoro), sin cambiar al alternar de modelo. En `AGLTts` los tres deben mostrar `hilos=2`. La nota debe decir que Kokoro gana con un par de núcleos más o con los mismos que el modelo de texto. Subir a 3 y comprobar `hilos=3` (y que persiste); volver a Auto y ver `hilos=2`.
- [ ] **Pocket sin cortar letras al inicio/fin**: en modo pro con Pocket (24l y el modelo rápido), las frases no deben perder las primeras consonantes ni la última sílaba. En `AGLTts` el audio por frase debe ser completo (en frases cortas ya no salen ~33 ms/car por debajo de lo normal). Los `¡` y `¿` se eliminan antes de sintetizar, y el texto se cierra con punto y `frames_after_eos` 5/6.
- [ ] **Pocket 12l/6l para tiempo real**: poner el modelo rápido y **Pasos de Pocket = 5** (sherpa recomienda 5; con 1 paso el modelo pequeño repite más). En `AGLTts` debe salir `pasos=5` y RTF ~0,7-0,9; comparar con 24l a 5-10 pasos para calidad. Si repite una frase, bajar a 3 pasos o cambiar de modelo; probar también sin `¡¿`.
- [ ] **Mini app lee marcas de Markdown**: en «Texto a voz», pegar «Gemma sigue enviando Markdown (**, ##, listas)» debe decir «doble asterisco, doble numeral, listas»; un `**negrita**`, `## Título` o `* elemento` real no deben leerse como «asterisco/numeral», solo su texto. En llamada/chat esas menciones siguen eliminándose.
- [ ] **Pocket con pre-buffer y guardia anti-loop**: en modo llamada con Pocket no deben salir zumbidos de 10-13 s. En `AGLTts` cada trozo debe mostrar `X ms/car` normal (40-100); si sale >125 ms/car debe verse «en bucle … se reintenta en 2 partes» y no reproducirse el original. El primer audio de Pocket debe esperar a tener ~1,2 s de cola (si la primera frase es corta) y no arrancar con un «¡Hola!» de 0,5 s seguido de silencio; no deben aparecer `restartIfDisabled` a mitad de frase.
- [ ] **Prompt de modo llamada**: en una llamada pro con Supertonic y Gemma 4 E2B, hacer una pregunta abierta: la respuesta debe ser de 1-2 frases cortas, español natural, sin listas/Markdown/paréntesis/emojis/símbolos, con números y unidades pronunciables y, cuando encaje, cerrar con una pregunta breve. En el diagnóstico/prompt debe verse el contrato de llamada; al salir de la llamada, el chat normal vuelve a su prompt de personaje/chat sin haberlo guardado.
- [ ] **Tope de respuesta en llamada**: si el modelo intenta alargarse, la respuesta debe cortarse en ~360 caracteres (o 96 tokens en GGUF) sin monólogo; la voz debe detenerse con el corte y el chat seguir mostrando la respuesta recortada.
- [ ] **Anti-bucle en llamada**: si el modelo repite una oración o una secuencia de 6 palabras, en logcat debe aparecer `voz: guardarraíl de llamada (bucle «…»); se corta respuesta y voz`, el audio debe callarse y quedar solo la primera aparición del texto.
- [ ] **Watchdog de llamada**: si el modelo se queda sin emitir texto (más de 60 s al inicio o 25 s entre tokens), debe verse `Voz: watchdog de llamada (... s sin texto)` en logcat y cortarse respuesta/voz; el micrófono debe volver a escuchar.
- [ ] **Ruido ASR ignorado**: decir «mm», «mm-hmm», «eh» o «ajá» en manos libres/llamada no debe enviar mensaje ni provocar respuesta (el micrófono sigue escuchando); decir «Sí» o «No» sí debe enviar.
- [ ] **Sanitizador de símbolos antes del TTS**: con «Temp 110 °C, 43 %, 100 μF, 220 Ω, 5 dB y 3 km; mide 42.195 km» el motor debe recibir «grados Celsius, por ciento, microfaradios, ohmios, decibelios, kilómetros» y mantener `42.195`; una URL y un guion largo como `escucho—sin` no deben leerse como símbolos.
- [ ] **Cancelación sin fantasmas**: al pulsar detener/atrás en mitad de una respuesta no debe aparecer `un trozo de N car devolvió 0 muestras; se reintenta` ni un `Resumen de voz` con trozos de 0 muestras; en su lugar, `Voz: lectura cancelada durante la síntesis`. El resumen debe cuadrar trozos/car/audio con lo reproducido.
- [ ] **Supertonic sin cortes secos**: con Supertonic, respuestas con «Estoy aquí para escucharte» no deben partir el conector («para» al final de un trozo) ni oír clics entre trozos; el fade-out de 5 ms está aplicado a todos los motores. Si sigue habiendo pausas largas, mirar `pausas por colchón bajo` y la longitud del trozo.
- [ ] **Listas numeradas sin «uno.»**: con una respuesta con `1. **Específica**` / `2. **Medible**`, en `Kokoro fonemas` y en el texto que recibe Pocket/Supertonic no debe aparecer el número de lista; los decimales `42.195 km` deben seguir intactos.
- [ ] **Pocket sin primer trozo minúsculo**: un saludo «¡Hola!» al inicio debe unirse a la frase siguiente (en 24l ya no debe verse un trozo de 6 car con 4,7 s de síntesis para 560 ms de audio). El primer trozo completo debe salir con el pre-roll de 1,2 s.
- [ ] **Pocket · bucle abortado antes**: si queda algún bucle en 12l, el aviso `en bucle` debe llegar antes que con la generación completa (corte al superar 125 ms/car) y el tiempo total de ese trozo debe bajar; `descartes` debe seguir en 0.
- [ ] **Voz sin solapes entre turnos**: con Pocket 24l/12l en una respuesta larga no deben oírse dos voces superpuestas; si se pulsa otro botón o llega un turno nuevo, `AGLTts` debe cerrar la lectura anterior y solo debe quedar una pista activa.
- [ ] **Decimales y Markdown en TTS**: con una respuesta tipo «metas» (`## ¿Qué son las Metas?`, `**…**`, listas `1.`, `42.195 km`) el motor debe recibir el texto sin `*`/`#` y nunca partir `42.195` en dos trozos; los números de lista no deben quedar como trozos sueltos (cubierto por tests de `SpeechPolishTest`).
- [ ] **Borrar registros guardados**: Configuración → «Borrar registros guardados» debe pedir confirmación y, tras borrar, «Exportar logs» debe mostrar una sesión nueva limpia (sin generaciones de diagnóstico antiguas ni sesiones anteriores; los crashes del sistema Android pueden seguir apareciendo en su historial). Los chats, modelos y ajustes deben conservarse.
- [ ] **Estándar de 5 pasos**: con una instalación sin valor guardado, Pocket y Supertonic deben arrancar en 5 pasos y verse `pasos=5` en `AGLTts`. Si había un valor guardado de antes, se respeta hasta mover el slider.
- [ ] **Pocket · reintento con pasos y resumen por turno**: en `AGLTts` el aviso de bucle debe decir «se reintenta en 2 partes con pasos=3» (o el valor que toque) y, si un trozo corto sigue fallando, «último intento con pasos=10»; no debe verse «se descarta» salvo caso extremo. Cada turno debe abrir con `Turno de voz: …` y cerrar con `Resumen de voz (…): N trozos, M car, … reintentos=…, bucles=…, descartes=…`. Debe reducirse `pausas por colchón bajo` y no deben aparecer `restartIfDisabled` en mitad de frase.
- [ ] **Supertonic · arranque y micro-pausas**: con Supertonic, si la respuesta empieza por «Sí.» o «¡Claro que sí!» no debe oírse un relleno de ~1,3 s ni un underrun antes de la frase siguiente; en `AGLTts` el primer trozo de Supertonic debe ser la frase unida y el pre-roll de 1,5 s debe esperar al segundo trozo solo si el primero dura menos (un primer trozo normal de ≥1,5 s no debe añadir espera). Revisar que cada turno abra con `Turno de voz: Supertonic TTS, pasos=5, hilos=2` (o 6 si se sube el slider) para confirmar que la síntesis la hace Supertonic y no Pocket tras cambiar de modelo.
- [ ] **Sin clipping de AudioTrack**: `audioTrackData maxAmplitude` ya no debe llegar a 2147483648; las muestras float se limitan a ±0,98 antes de escribir.
- [ ] **Banner de Whisper**: al abrir la llamada con Whisper precargado y hablar, debe verse «Transcribiendo…» mientras procesa y luego desaparecer (no quedarse «Cargando el modelo Whisper…» toda la llamada).
- [ ] **Piano fino de pasos (Pocket)**: con 1 paso el RTF es el más bajo (0,58 en el modelo rápido) pero el flujo va más suelto; con 5 el modelo pequeño se estabiliza y aún cabe en tiempo real. Confirmar en dispositivo qué pasos dan mejor relación fidelidad/velocidad en el modelo rápido y dejar 5-10 para el 24l de calidad.
- [ ] **Ventana de corte en vivo de Pocket**: revisar `AGLTts` con Pocket en vivo: los trozos deben ser frases completas (sin cortes por coma/espacio), como en el log del 16/12; el primer audio puede esperar a que llegue la primera frase pero no debe partirla.
- [ ] **Pocket con inicial en minúscula o tras ¿/¡**: los trozos reciben mayúscula inicial antes de sintetizar; `pocketFinalStop("¿qué tal?")` → «¿Qué tal?» y `"hola, mundo,"` → «Hola, mundo.».
- [ ] **Pocket sin saltos ni bucles**: con Pocket 24l, 10 pasos y Auto (2) en frío, una respuesta con trozos cortados en coma no debe comerse palabras ni repetir: los `AGLTts` deben quedar en ~50-70 ms de audio por carácter en todos los trozos. Si alguno sale a ~25 ms/car (texto comido) o ~250 ms/car (bucle), apuntar ese trozo.
- [ ] **Pocket con la configuración de Kyutai**: con Pocket 24l en frío (Gemma E2B a ~6 tok/s), los trozos deben sonar más estables y sin desvaríos de duración (antes casi siempre 50-65 ms/car); si un trozo tiene dos frases («Frase uno. Frase dos.») deben oírse con la misma entonación continua, no como dos generaciones independientes. El RTF debe seguir ~1,55-1,6 con el LLM escribiendo y ~0,5 con el LLM callado.
- [ ] **Ventana de trozo por motor**: con Pocket o Kokoro, los trozos del `AGLTts` deben medir ~30-80 caracteres (antes 100-200) y el `primer bloque` debe llegar en 3-6 s en vez de 10-14. Con Supertonic siguen los trozos de hasta 150. No deben aparecer más de los «caracteres retenidos» de antes.
- [ ] **Prioridad de audio**: en una respuesta larga con el LLM todavía escribiendo, no deben aparecer trozos de 1,2-3,6× ni huecos de más de 2 s. Si aparecen, apuntar el `primer bloque` y el `colchón` de ese trozo.
- [ ] **Lectura larga sin OOM**: dejar una respuesta larga sonando más de 5-10 min (o varias seguidas) con Supertonic. No debe aparecer «Voz: no se pudo reproducir» ni un `OutOfMemoryError` en `AGLTts`; la voz debe seguir hasta el final. El WAV exportable se corta a los 3 min (a propósito, para no reventar la RAM).
- [ ] **Frases mínimas a mitad de párrafo**: con textos que tengan frases de 2 palabras antes de una frase larga («…el núcleo interno sólido). La superficie…»), la voz no debe quedarse muda esperando: el trozo corto se une al arranque del siguiente. En `AGLTts` no deben aparecer «caracteres retenidos» durante más de unos segundos.
- [ ] **Referencia con DPDFNet por defecto**: en una instalación existente, abrir Voice Studio → el interruptor «Usar DPDFNet en la referencia» debe aparecer activado y el paso 4 decir que se guarda la variante Referencia con DPDFNet. En una toma con ruido de fondo normal, las notas deben mencionar DPDFNet y no RNNoise.
- [ ] **Toma ya limpia sin denoiser**: importar la Lola original (fondo a -80 dB): el paso 4 debe decir que se guarda sin denoiser por ser muy limpia (SNR ≈ 60-70 dB) y las notas del análisis deben traer el aviso «La toma ya es muy limpia…». La duración debe ser ~6,4 s y el tono igual o más brillante que con DPDFNet. Con una grabación con ruido (ventilador de fondo), debe volver a usar DPDFNet.
- [ ] **La puerta de Voice Studio no corta la voz**: importar la Lola original (9,55 s) en Voice Studio y aplicar la cadena. Las cuatro variantes (Referencia, Limpia, RNNoise, DPDFNet) deben durar ~6,4 s y conservar la frase entera (antes salían a 3,3 s cortadas a mitad). En las notas, «Puerta de ruido activa» debe rondar el 10 %, no el 100 %. Repetir con una grabación propia con silencio al final: no debe atenuarse la segunda mitad.
- [ ] **Cortes en puntuación**: con una respuesta larga, los trozos deben terminar en coma, punto o punto y coma, no a mitad de cláusula. Comprobar de oído: «…se difundió rápidamente,» (no en «conectando»), listas con «1.» sin corte tras el número, y los dos puntos («…en dos grupos:») seguidos de la lista sin caída de punto. Los paréntesis ya no meten pausas de coma.
- [ ] **Escena con solo diálogo y acciones**: con «Solo diálogo», tras `*acción*` la voz debe seguir con el diálogo siguiente (sin quedarse muda ni saltarse el resto).
- [ ] **Saltos de párrafo y markdown no cortan la voz**: en chat libre (sin personaje), pedir una respuesta con párrafos separados por línea en blanco, reglas `---`, encabezados `###` y listas `1. **…**`. La voz debe seguir tras cada salto; no debe quedarse muda hasta el final. Repetir con alcance «Solo diálogo» y narración: el diálogo posterior a una acción `*…*` también debe oírse. En `AGLTts` no debe aparecer «caracteres retenidos» durante más de un bloque.
- [ ] **Atrás corta la voz**: con una respuesta larga sonando (sobre todo con Pocket, que acumula cola), pulsar atrás/Parar: el audio debe callarse en el acto, no terminar de leer lo encolado. Comprobar en el log que el `AudioTrack` se para y no hay trozos nuevos.
- [ ] **La voz no se pierde en respuestas largas**: pedir una respuesta de 500+ palabras que haga pensar al modelo (o dejar que se pare a pensar). Aunque haya una pausa de minutos, al terminar la generación debe oírse el resto de la respuesta. En `AGLlamaPerf` debe verse «voz: el modelo piensa» / «voz: fin del pensamiento» y, si el lector se cerró, en `AGLTts` «el lector se cerró antes que el texto; se dicen N trozos al final».
- [ ] **La voz sigue al modelo por cláusulas**: en una respuesta larga la voz debe arrancar/continuar con cada coma, no esperar al punto. En `AGLTts` los trozos deben medir ~30-90 caracteres en vez de 120-200, y los huecos dentro de un turno no deben pasar de ~3-4 s.
- [ ] **Sin huecos entre frases**: leer una respuesta de 5-6 frases seguidas con Supertonic y luego con Kokoro; entre frase y frase no debe haber silencios de 1-2 s. En `AGLTts` la línea de cada trozo debe mostrar `(cola X ms, …)` con X creciendo mientras suena el anterior: eso es la síntesis por delante. Con Supertonic a velocidad 1,0 y con la velocidad por defecto.
- [ ] **«Sí.» no cuesta un segundo**: en una respuesta con frases cortas («Sí.» / «Claro que sí.» / «Vale.»), esas frases no deben generar cada una su propio trozo: se oyen seguidas. En `AGLTts` no debe aparecer un trozo de 2-6 caracteres con más de ~1 s de audio.
- [ ] **Trozo vacío reintentado**: si en `AGLTts` sale «un trozo de N car devolvió 0 muestras; se reintenta en 2 partes», el audio debe seguir enseguida (no quedarse 5-8 s en silencio como antes) y el mensaje no debe cortarse.
- [ ] **Whisper precargado**: con Whisper activo, abrir el chat: debe aparecer «Cargando Whisper…» y el modelo quedar caliente; el primer dictado debe empezar antes que antes. Cambiar a Tiny/Base q5_1 y comparar carga y precisión.
- [ ] **Precarga del dictado (Kroko/Parakeet)**: con Kroko o Parakeet activos, abrir el chat debe avisar «Cargando voz local…» / «Cargando Parakeet…» y dejar el motor caliente; el primer turno ya no debe esperar la carga (Parakeet son ~650 MB). Comprobar que cerrar el chat libera la RAM y que abrir y dictar muy rápido no crashea ni duplica la carga.
- [ ] **Precarga de la voz**: al abrir el modo pro (o activar el altavoz) debe cargarse el motor TTS antes del primer mensaje; en `AGLlamaPerf` debe verse «Motor de voz precargado en X ms» y el primer audio del turno debe salir antes que en la versión anterior. Con la llamada abierta el motor no debe descargarse a los 2 min; al cerrarla, sí.
- [ ] **Latencia del turno en el log**: con `adb logcat -s AGLlamaPerf`, cada turno de voz debe dejar «voz→envío X ms» y «voz→primer audio X ms». Sirven para comparar precargas y el futuro cierre a 650 ms; valores típicos: envío casi 0 en streaming, más alto con Whisper/Parakeet (transcriben al final).
- [ ] **Orbe con voz real**: en modo pro, hablar y ver que el orbe crece con la voz; al callar, respira suave; al cargar el motor se atenúa y muestra el estado. Con Whisper por turnos, el orbe debe moverse mientras graba y luego mostrar «Transcribiendo…».
- [ ] **Whisper sin crash al cambiar de modelo**: con Whisper Small activo, empezar una transcripción larga y cambiar a Base/Tiny; no debe crashear. La siguiente transcripción puede esperar a que termine la anterior; no debe entregar el texto de la anterior como si fuera la nueva. Repetir saliendo del chat mientras transcribe (no debe crashear al liberar).
- [ ] **Dictado básico**: en el chat, pulsar el micrófono una vez y hablar; el texto debe ir apareciendo en el campo, no enviarse. Al callar o pulsar otra vez, el texto queda en el campo para editar o enviar a mano. El micrófono debe estar **a la derecha**, junto a Enviar, no centrado. Sin modelo local debe avisar; con el modelo caliente, la segunda frase debe responder antes. El TTS se corta si estaba hablando al empezar a dictar.
- [ ] **Modo pro**: pulsar el icono de llamada junto al micrófono. Debe abrirse a pantalla completa con el orbe, el estado y la transcripción; al hablar, auto-envía y el personaje responde por voz sin tocar Enviar. «Minimal» oculta la transcripción; el altavoz silencia la voz; el teclado vuelve al chat. Al cerrar, los mensajes deben estar en el chat. En escenas debe mostrar el hablante actual y no reabrir el micrófono entre turnos de grupo. Pendiente: voces por bloque, escribir dentro del pro y barge-in.
- [ ] **Turnos de grupo**: en Editar roleplay, «Turnos de grupo tras mi mensaje» debe venir en **1**; probar 0, 1, 2 y 3. Con 1, tras tu mensaje responde el principal y **otro personaje** en un mensaje nuevo, aunque no lo nombres. Con 2/3, si un personaje pregunta a otro, se encadena hasta el máximo. Con 0, solo responde el principal. Tu personaje, los silenciados y la charlatanería 0 no entran. Probar también 🎲/chip + vacío: también deben llevar los turnos configurados. Sin botón «Avanzar» y sin auto-mode por inactividad.
- [ ] **Encadenado por dirección**: escribir como Raven «Fuka, despierta a Rebecca y pregúntale qué pasó ayer» (principal **Fuka**). Fuka responde y Rebecca responde sola en otro mensaje. Probar una orden sin pregunta: «Fuka: Rebecca, ven aquí» o «Rebecca ven aquí». Una mención de pasada («ayer vi a Rebecca») no debe encadenar.
- [ ] **Resumen de fichas**: abrir una escena con tarjetas grandes (Rory, Katya, Rebecca, Fuka). En «Consumo de contexto» el prompt fijo debe bajar mucho (del orden de 11.500 a ~5.000 caracteres), con más detalle que la versión anterior de 600 (personalidad, aspecto, rasgos y cita cuando caben), y la escena debe seguir describiendo a los personajes. No debe aparecer `Name:`, XML ni `[Character(` en el prompt.
- [ ] **Idioma de la escena**: con fichas en inglés y escena en «Español», pulsar 🎲 o enviar vacío: debe responder en español, no en inglés. Cambiar a English y repetir: inglés. En Automático, escribir en español y luego en inglés y comprobar que sigue el idioma del último mensaje.
- [ ] **Chips bloqueados**: mientras el modelo genera, Aleatorio, Narrador, Sugerir, la persona y los personajes deben verse grises y no responder a toques; al terminar vuelven. Antes el Narrador y los hablantes seguían activos.
- [ ] **Name: pegado**: abrir un mensaje viejo guardado con `Name: Rory: …` y comprobar que se pinta como Rory y sin el prefijo; si el modelo vuelve a escribirlo, el filtro debe dejar solo al hablante permitido.
- [ ] **Estilo de escena**: tus mensajes ya no deben verse con el color de 1 a 1; todos los bloques (tú y la IA) comparten la misma burbuja y color de texto, con el nombre de cada hablante en su color. Los avisos del sistema siguen centrados.
- [ ] **Sugerir sin meta**: pulsar Sugerir no debe dejar un bloque «El Narrador describe la escena y propone…». Debe verse la descripción de la escena y, si el modelo la mete en el mismo bloque meta, solo la acción propuesta.
- [ ] **Narrador: Fuka**: si el modelo responde `Narrador: Fuka Shikuzaki: …`, debe pintarse como un bloque de Fuka, sin `Narrador:` delante; repetir con un mensaje guardado antiguo.
- [ ] **Sin persona**: desactivar «Usar mi persona», elegir a Fuka en la barra y escribir como Fuka. El narrador debe referirse a **Fuka** (o al personaje que interpretas), nunca a «el jugador»/«the player» como alguien aparte. La IA no debe escribir bloques de Fuka. Repetir con Raven.
- [ ] **Muchos personajes (8)**: añadir 8 personajes; el prompt debe repartir el presupuesto (~5.500 caracteres) y seguir nombrando a todos. Una tarjeta W++ sin comillas (Lara) debe verse como texto limpio, sin `Appearance(...)` ni `+`.
- [ ] **Idioma forzado**: con escena en Español y fichas inglesas, escribir en español y comprobar que la respuesta sale en español aunque el modelo tienda al inglés; en Automático debe seguir el idioma de tu último mensaje.
- [ ] **Sugerir (un solo uso)**: pulsar Sugerir con el campo vacío debe generar un turno del narrador que describa la escena y proponga una acción para la persona (dentro de `[...]`), sin diálogo ni pensamientos suyos ni líneas de personajes. No debe quedar activado como un modo permanente; al volver a pulsar se genera otra sugerencia.
- [ ] **Narrador observador**: con Narrador seleccionado y el campo vacío, la IA describe sin decidir las acciones de la persona; escribiendo con Narrador seleccionado, el texto lo firmas tú como narrador.
- [ ] **Corchetes**: un bloque de narrador `[texto]` debe verse en cursiva sin los corchetes; un `[Héctor...]` suelto también debe caer en narrador.
- [ ] **Bloques por hablante**: en una respuesta con varios `Nombre:`, cada bloque debe mostrar su etiqueta, un color estable por personaje y un separador; el narrador en cursiva y la persona con el color primario. Repetir otro turno y comprobar que cada personaje conserva su color.
- [ ] **Usuario como personaje**: escribir como un personaje debe mostrar su etiqueta y su texto sin el `Nombre:` duplicado; copiar/editar sigue usando el mensaje completo.
- [ ] **1 a 1 intacto**: un chat normal no debe trocear por `Nombre:` ni cambiar sus burbujas.
- [ ] **Mute por personaje**: en el selector de participantes, silenciar a uno (🔇). En la barra de escena debe salir con 🔇; el prompt lo marca como silenciado; el aleatorio no lo elige y el filtro no deja que hable en un turno normal. Forzarlo con su chip + enviar vacío sí debe hacerle hablar.
- [ ] **Aleatorio pooled**: con 3 personajes, pulsar 🎲 varias veces; no debe repetir hasta que hayan hablado todos los no silenciados desde tu último mensaje. Al enviar un mensaje tuyo, el pool se reinicia.
- [ ] **Prompt con/sin persona**: comprobar que con Héctor dice `The player's persona: Héctor. ...` y sin persona `The player has no name set; refer to them as "the player".` (sin doble dos puntos).
- [ ] **Sin persona**: con «Usar mi persona» y ninguna persona activa, el editor muestra el interruptor deshabilitado y apagado con el aviso; al guardar queda `usePersona=false`. En el chat no aparece el chip «Yo» y el prompt no inventa un «player» aparte: trata como usuario al personaje que interpretas.
- [ ] **Escena vieja sin persona**: con una persona activa (Héctor), abrir una escena creada antes de tenerla debe reenlazarla, mostrar el chip «Héctor» y cambiar el prompt/ficha de «User» a «Héctor» (la primera apertura puede recargar el modelo).
- [ ] **Persona borrada**: si se borra la persona enlazada, el chip desaparece y el prompt cae a `the player`; no se adopta otra persona sola.
- [ ] **Crear/activar persona**: crear o activar una persona y reabrir la escena debe enlazarla y mostrar su nombre en el chip.
- [ ] **Chip de persona**: en una escena con «Usar mi persona» activo, la barra muestra el **nombre de la persona**, no «Yo».
- [ ] **Escribir como persona**: el mensaje se guarda con `Nombre: texto`; la IA responde como los personajes y no escribe por la persona.
- [ ] **IA como persona**: con la persona seleccionada y el campo vacío, el botón de enviar fuerza un turno de la IA como la persona; el mensaje sale a la izquierda y el filtro no deja colar a otros.
- [ ] **Guion**: en escena, todos los mensajes (usuario y agente) van a la izquierda, sin etiquetas «You»/modelo; los avisos del sistema se centran. Un chat 1 a 1 sigue con usuario a la derecha.
- [ ] **Escena antigua**: al abrir una escena creada antes de este cambio, el prompt se reconstruye una vez (puede recargar el modelo) y la persona aparece como hablante.
- [ ] **Narrador**: sigue activado por defecto; apagarlo en la escena quita su chip y el prompt no lo incluye.
- [ ] **Pendiente siguiente**: mute por personaje y aleatorio «pooled»; estilos por hablante (narrador en cursiva, color por personaje).

## 🚧 Pendiente — Apps: Generador de imágenes oculto (código 2026-12-07)

- [ ] **Apps**: en «Tus apps» no aparece «Generador de imágenes»; el resto de apps sigue igual.
- [ ] **Inferencia**: la pantalla de Configuración de inferencia ya no muestra la sección ni la tarjeta «Generador de imágenes».
- [ ] **Sin borrar nada**: los modelos de imagen siguen en el gestor de modelos si se consultan; solo se ha ocultado la app.

## 🚧 Pendiente — Voice Studio: DPDFNet y referencia por defecto (código 2026-12-07)

- [ ] **Comprobar audio**: analizar una toma y pulsar «Comprobar audio» sobre cada variante. Con una muestra con un silencio largo o clipping deben salir avisos con su tramo; al tocar uno se oye ese trozo. Una toma limpia debe decir «Sin avisos».
- [ ] **Vista por defecto**: grabar o importar una toma, analizar y comprobar que el chip
      seleccionado es **«Referencia»** (no RNNoise ni Limpia) y que el informe y la duración son
      los de la toma completa con pausas naturales.
- [ ] **Variante DPDFNet**: en «3 · Comparación» deben aparecer el chip «DPDFNet» y el botón
      «F · DPDFNet». Escuchar C Referencia, E RNNoise y F DPDFNet con auriculares: DPDFNet debe
      conservar más agudos y un suelo bajo, sin el oscurecimiento de RNNoise.
- [ ] **Referencia con DPDFNet**: activar «Usar DPDFNet en la referencia» en la mesa de efectos,
      volver a analizar y guardar la voz. El paso 4 debe decir que se guarda con DPDFNet.
- [ ] **Extremo a extremo**: con esa voz, generar el mismo texto en «Texto a voz» y comparar el
      WAV exportado con el demo web (`pocket-tts-web.wav`) y con la referencia guardada; anotar
      pico, RMS, suelo y bandas 4,8–7,5 kHz.
- [ ] **Sin librería**: si el AAR no trae DPDFNet, el interruptor aparece deshabilitado con el
      aviso y RNNoise sigue funcionando; el análisis no debe romperse.
- [ ] **Rendimiento**: DPDFNet no debe añadir más que unos segundos al análisis ni disparar la
      memoria con un GGUF grande cargado.

## 🚧 Pendiente — App Modelos unificada (rama `modelos-unificados`, APK 2026-12-01)

- [ ] **Pestañas**: «Tus apps → Modelos» abre en «Mis modelos»; la pestaña «Catálogo» muestra los bloques de recomendados con las pastillas de RAM en color.
- [ ] **Solo instalados**: «Mis modelos» no muestra modelos por descargar; al completar una descarga o borrar un archivo, la lista y el contador `(N)` se actualizan solos.
- [ ] **Botón flotante de importar**: solo aparece en «Mis modelos»; importa un `.gguf` y el modelo sale en la lista.
- [ ] **Probar**: el botón «Probar» de un modelo instalado abre un **chat nuevo** con ese modelo (`autoResume=false`); el modelo predeterminado de las apps **no cambia**.
- [ ] **Editar**: cambiar imagen/audio/thinking/Mobile Actions y motor; se aplica al momento y **sobrevive a reiniciar la app** (los ajustes se reaplican al recrear los modelos). Borrar el modelo también borra sus ajustes.
- [ ] **Editar se desplaza**: el diálogo se puede deslizar hasta abajo, el aviso «falla o el modelo se cae al adjuntar una imagen» se lee entero y «Motor de imagen (visión)» se ve y se puede seleccionar.
- [ ] **Catálogo «Instalado»**: una tarjeta descargada muestra el chip «Instalado» y **solo** el botón «Abrir en Mis modelos» (ya no hay «Usar» ni «Borrar archivo»); el botón cambia a la pestaña «Mis modelos».
- [ ] **Desinstalar**: el diálogo dice qué se borra, cuántos GB libera y que chats/personajes/ajustes se conservan; tras confirmar, el modelo desaparece y su tarjeta del catálogo vuelve a «sin descargar» sin reiniciar.
- [ ] **Descartar parciales**: pausar una descarga muestra «Quedaron X parciales» y «Descartar parciales (X)»; al descartar, la tarjeta queda «sin descargar» y el espacio se libera. Lo mismo con el proyector de visión.
- [ ] **Limpiar residuos**: si quedan `.part` cancelados, un modelo en `__imports` sin registro o un `mmproj` sin modelo, «Mis modelos» muestra «Archivos sin usar»; el diálogo desglosa el espacio y al limpiar la tarjeta desaparece. Una descarga en curso/en pausa **no** se ofrece para borrar.
- [ ] **Visión tras desinstalar**: al desinstalar un modelo que usaba un `mmproj`, el proyector deja de usarse y aparece como residuo (no se borra solo).
- [ ] **Benchmark fuera del área de modelos**: ya no hay botón de benchmark en «Mis modelos» ni ruta `benchmark/{modelo}`; la app Benchmark sigue midiendo con acelerador y sliders de Prefill/Decode/pasadas.
- [ ] **Título de las tarjetas del catálogo**: el modelo GGUF (y cualquier familia con cuantización elegida) se titula «Gemma 4 E4B · GGUF · Q4_K_M», nunca `DownloadLink(id=…, label=…, url=…)`.
- [ ] **Motor por defecto CPU**: un modelo descargado (`.litertlm`, `.task` o `.gguf`) arranca en **CPU**; en «Editar» aparece CPU seleccionado y GPU sigue disponible para cambiarlo a mano.
- [ ] **LiteRT oficiales en CPU**: Gemma 4 E2B/E4B, Gemma 3 1B, Qwen2.5 1.5B y DeepSeek-R1 1.5B (los de la allowlist) también abren en CPU sin tocar nada; en su chat el contador de rendimiento debe decir «On CPU».
- [ ] **Comparar motores en Benchmark**: marcar un LiteRT y activar «Comparar motores» mide ese modelo en CPU y en GPU en la misma tanda; la tarjeta de resultados lista ambos con su velocidad y marca el mejor con ★.
- [ ] **Motor de visión**: en un modelo con imágenes (LiteRT), «Editar» muestra «Motor de imagen (visión)» con **CPU seleccionado por defecto** y GPU disponible; cambiarlo y reabrir el chat (o Visión) recarga el modelo y la descripción de una foto sigue funcionando.
- [ ] **Títulos y tamaños**: ninguna tarjeta muestra `DownloadLink(id=…, label=…)`; el mismo `.gguf` se ve con el mismo tamaño en «Mis modelos», Catálogo y Benchmark.
- [ ] **Hugging Face**: desde el catálogo, «Buscar y enlazar» → elegir un archivo → «Añadir a Descargas» deja al usuario en la pestaña Catálogo con la tarjeta nueva en «Tus enlaces».
- [ ] **Descarga en segundo plano**: iniciar una descarga, cambiar a «Mis modelos» y volver; el progreso sigue y no se reinicia.
- [ ] **Borrar en «Mis modelos»**: al desinstalar, la tarjeta del Catálogo deja de estar en «Instalado» al volver a la pestaña.
- [ ] **Inicio sin duplicados**: no hay tarjeta «Descargas» ni app «Descargas»; solo queda el acceso por «Tus apps».
- [ ] **Volver atrás**: desde el chat abierto con «Probar» en «Mis modelos», atrás devuelve a «Mis modelos» (no al inicio ni a Inferencia).
- [ ] **Tarjetas tras desinstalar**: con varios modelos descargados, desinstalar uno deja las tarjetas siguientes **completas** (icono de descargado, papelera, «Probar»/«Editar»); ninguna queda a medio pintar ni con el panel de descarga vacío. No hace falta salir y volver a entrar.
- [ ] **Fondo sin cortes**: con 0 o 1 modelo en «Mis modelos», el fondo de la lista llega hasta el borde inferior y no se ve el verde de la app cortado a media pantalla; con muchos modelos se ve igual que antes.
- [ ] **Cuantizaciones instaladas**: descargar q2, cambiar el chip a q4 y volver a q2 → la tarjeta sigue en «Instalado», con «Abrir en Mis modelos»; el chip de q2 lleva un check y el `.gguf` de q2 **no** se ha borrado del almacenamiento.

---

## ✅ Resultados registrados

### Bloque 0 — Compilación e instalación
- [x] **Compila e instala** sin errores.
- [x] **Abre en el inicio nuevo** (mascota + "Toca para chatear"), apps fijadas correctas (Personajes, Roleplay, Texto a voz, Visión), tarjetas Historial/Configuración visibles.

### Bloque 1 — Núcleo de inferencia (GGUF)
- [x] **Carga del modelo: 11 s** · **primer token: 6 s** (segundos desde enviar el mensaje).
- [x] **Caché KV q8 funcionando.**
- [x] **Crash al saturar RAM:** modificando y activando varios ajustes a la vez el sistema se saturó y la app murió. Con cambios menores (uno por vez) funciona con normalidad.
- [x] Contador de rendimiento en el chat operativo: se registraron **gen 2.3 t/s · prompt 4 t/s (19 tok) · 101 tok · 49.1 s** en una respuesta real con contexto al 9 % (~179/2048). "Model on CPU" confirmado en la burbuja.
- [x] Velocidades variables según ajustes: queda en **ensayo y error** por combinación (hilos/batch/flash attention/KV).
- [x] Visión mmproj: el diálogo Rendimiento muestra el mmproj seleccionado (gemma-4-E4B BF16) y el lado máximo de imagen (512). Falta probar la descripción real de imágenes (ver Bloque 4).

### Registro del crash
- El reporte exportado (`box-log-20261116-145203.txt`) se tomó **tras un reinicio limpio**: no contiene el stack del crash ni líneas `AGLlamaPerf` (solo ruido de arranque MIUI).
- **Lección:** exportar logs **inmediatamente después** de reabrir la app tras el crash, sin navegar antes, para que el reporte incluya el error.

### Decisión de diseño
- ❌ **"Prueba de velocidad" quitada** de Configuración → Rendimiento del motor: habrá una **app aparte dedicada al benchmark**.
- El motor conserva las funciones `benchModel()` (llama.cpp) y `LlamaCppModelHelper.benchmarkLoaded()` para reaprovecharlas allí. La comparación de hilos/batch/flash attention se hace ahora midiendo con el **contador del chat** tras cada cambio.

### Diagnóstico del bug de la "Prueba de velocidad"
El botón siempre respondía "No hay un modelo GGUF cargado (o está generando)". Causas reales:
1. **Con LiteRT era imposible que funcionara**: LiteRT usa otro motor y nunca registra un motor GGUF — el mensaje era literalmente cierto pero confuso.
2. **Con GGUF**: al reiniciar la app el modelo se libera; hay que abrir un chat y esperar la carga antes de medir. En la captura del fallo, la sección "Último turno" también estaba vacía — señal de que en esa sesión no se había cargado ningún GGUF todavía.
3. El mensaje no distinguía los estados (sin motor / generando / modelo liberado) ni decía qué modelo buscaba.

**Arreglo aplicado:** la prueba rápida vive ahora en la app **Benchmark de modelos → "Prueba rápida del motor GGUF"** (`QuickBenchDialog.kt`), que muestra el nombre del GGUF cargado, explica qué hacer si no lo hay y diferencia el estado "generando/liberado". Rendimiento del motor queda solo con ajustes (hilos, batch, flash attention, KV, mmproj).

### Bloque 2 — Roleplay crítico (2026-11-16 · POCO duchamp, HyperOS 3.0.9.0, Android 15)

- [x] **2.1 Chat 1 a 1 — ✅ OK (re-prueba con teléfono frío):** funciona bien en GGUF y LiteRT. Responde como el personaje, usa la persona activa ("Hola Héctor. Soy Psicólogo Digital…") y no habla por ti. Métricas GGUF: **gen 4.8 t/s · prompt 6 t/s (118 tok) · 98 tok · 40.3 s** · contexto 321/4096 (8 %). Los 7+ min iniciales no reprodujeron: era thermal throttling situacional → **BUG-012** queda en vigilancia.
- [x] **2.2 Ficha de personaje — OK salvo Compartir:** resumen (no chat directo), saludo elegido y "Continuar chat" bien. "Compartir" genera un diálogo de texto inguardable → **BUG-007**.
- [x] **2.3 Grupos — OK:** chips, filtrado combinado con búsqueda/etiquetas, persistencia tras matar la app y borrado sin perder personajes.
- [x] **2.4 Escenas — funciona pero con 4 bugs:** crear/guardar/chatear con varios personajes y narrador OK. Pero: (1) la lista no se refresca al guardar, hay que salir y volver (**BUG-005**); (2) faltan chips de etiquetas existentes en el editor (**BUG-006**); (3) la instrucción de turno `(Next message: write only as X.)` se envía como burbuja visible del usuario — en Layla va oculta (**BUG-003**); (4) la IA habló por los 3 personajes pese a la instrucción (**BUG-004**). Durante la escena salió un crash nativo con reinicio de sesión (**BUG-001**). ✅ La barra de escena NO aparece en chats 1 a 1 (correcto).
- [x] **2.5 Memoria — funciona pero con 2 bugs:** interruptores, guardado de notas automáticas sin pausa, borrado uno a uno OK. Los recuerdos sin procesar NO se pueden editar (**BUG-008**). "Absorber clústeres": **crash con GGUF** (mismo stack de BUG-001) y **timeout con LiteRT** ("modelo tardó demasiado") → **BUG-002**. Re-prueba 17/11 con la 2.ª ronda: **ya no crashea en GGUF**, pero sigue "error de demora" (el watchdog fijo de 180 s < prefill real de la tanda, ~215 s a 6.5 t/s) → **3.ª ronda**: timeout dinámico + KV reutilizada entre tandas.
- [x] **2.6 Cajón — 1 bug:** abre deslizando desde el borde izquierdo con chats agrupados por personaje; pero la hamburguesa del inicio NO lo abre (**BUG-009**).

📋 **Estado actual (25/11):** 43 cerrados · 0 abiertos + 2 herramientas (043, 044) en [`BUGS.md`](BUGS.md); el histórico está en [`BUGS_CERRADOS.md`](BUGS_CERRADOS.md). 017, 029 y 045 cerrados el 25/11.

### Bloque 3 — Voz (2026-11-16): SUSPENDIDO — la carga del modelo de voz está bloqueada
- [x] **3.1 Descarga HF — FALLIDA (BUG-013):** cualquier repo responde "No encontré ninguna carpata con un modelo Pocket TTS completo". Causa raíz localizada: `parseFiles()` filtra solo `.gguf`/`.litertlm` y no deja ver los `.onnx`.
- [x] **Importar carpeta — FALLIDA (BUG-014):** la carpeta bajada a mano (nombres v2 `flow_lm_*`, `mimi_*`, `tokenizer.model`) se descarta entera; sigue "Faltan: lm_flow.onnx…". Dato clave: los bundles v2 de KevinAHM además **no sirven** para sherpa-onnx 2.0.1 sin el fix BOS (ruido/corta a 0,2 s).
- [x] **3.2 → 3.8 — SUSPENDIDOS:** dependen de conseguir el modelo de voz cargado.
- 🔓 **Desbloqueo sin compilar:** descargar los **7 archivos de la carpeta `es`** de `haex-space/pocket-tts-sherpa-onnx` (nombres v1: `lm_flow.int8.onnx`, `lm_main.int8.onnx`, `encoder.onnx`, `decoder.int8.onnx`, `text_conditioner.onnx`, `vocab.json`, `token_scores.json` — pasan el filtro actual) en una carpeta del móvil → Ajustes de voz → **"Importar carpeta del modelo"**. ~200 MB en total.

### Bloque 4 — Descargas y modelos (2026-11-17 · Xiaomi 2311DRK48G)

- [x] **4.1 Navegador HF — OK salvo colores:** búsqueda y listado funcionan; errores limpios ("Hugging Face respondió 401" en repo privado, "Este repositorio no tiene archivos .gguf ni .litertlm"); pegar un enlace directo lleva al selector de archivos. Faltan colores en las etiquetas de holgura ("cabe bien"/"justo"/"demasiado grande", todas en gris) y el umbral "justo" es conservador → **BUG-020**.
- [x] **4.2 Cambio de modelo GGUF/LiteRT — OK con 1 bug:** la carga funciona bien, pero al cambiar de modelo el primer mensaje a veces falla "llama.cpp engine not initialized for…" + "Session re-initialized"; al reenviar la pregunta carga bien → **BUG-016** (carrera: el envío llega antes de terminar la inicialización). **Arreglable.**
- [x] **4.3 Visión mmproj — funciona, muy lenta:** describe la imagen pero tarda ~4 min con lado 256; con 512 peor → **BUG-017**.
- [x] **4.4 Motor guardado por personaje — OK salvo presets:** guardar/aplicar motor (GGUF/LiteRT), visión, persona y muestreo OK; al borrar el modelo ligado cae inmediatamente al motor general de roleplay sin romper nada. Los presets NO restauran hilos/batch/flash/KV → **BUG-018**.
- [x] **4.5 Benchmark GGUF/LiteRT — OK con nota:** mide en ambos motores; el de LiteRT usa una métrica propia no comparable con GGUF → **BUG-019** (menor, arreglar después). ✅ **Cubre el resto del Bloque 1 (LiteRT): descarga, carga y chateo verificados.**

### Bloque 5 — Robustez y regresión (2026-11-17 · POCO duchamp)

- [x] **5.1 Prueba rápida GGUF — parcial:** la app Benchmark **aún no** trae la prueba rápida en el APK instalado: ese cambio (`QuickBenchDialog.kt`) está **sin compilar** (pendiente de commit). En el build actual la prueba vive en Rendimiento (GGUF) → "Probar velocidad del modelo cargado". Datos del turno GGUF: **carga 3.5 s · prompt 105 tok @ 7.9 t/s · gen 210 tok @ 5.06 t/s**. LiteRT: solo medible por el contador del chat (**8.6 frag/s · 1er token 3.1 s**) — métrica propia no comparable (BUG-019).
- [x] **5.2 Segundo plano 10+ min — ✅ OK:** GGUF y LiteRT aguantan otra app y pantalla apagada; al volver siguen ahí y LiteRT termina de escribir.
- [x] **5.3 Generación en segundo plano — ✅ aceptable (mejora opcional → BUG-024):** en GGUF se **pausa** al apagar pantalla/cambiar de app y reanuda al volver sin perder nada; en LiteRT los cortos terminan y los largos se pausan. Es el congelado de apps en caché de Android, no un defecto; para generar de verdad en segundo plano haría falta un foreground service.
- [x] **5.4 Rotación — ❌ BUG-021 (P1):** rotar **recarga el modelo** en GGUF y LiteRT (el manifiesto solo tiene `configChanges="uiMode"` → la Activity se recrea). Y si rota **mientras genera**, crash nativo: SIGSEGV en `liblitertlm_jni.so` (stack completo en BUGS.md).
- [x] **5.5 Exportar logs tras crash — ❌ BUG-022 (P2):** el reporte solo trae la sesión reabierta. Causa: el capturador Java (`installCrashRecorder`) no puede capturar crashes **nativos** (SIGSEGV), que son los que hay.
- [x] **5.6 Copia de seguridad — ⚠️ BUG-023 (P2):** exportar ✅; **no hay UI para importar/restaurar** la copia (solo existe importación de personaje individual).
- [x] **5.7 Presets de muestreo — ✅ OK:** guardar con nombre, cargar y borrar con ✕. Falta un pequeño ajuste gráfico (a definir por el usuario).
- [x] **5.8 Apps sin modelo — ✅ OK:** "Texto a voz" abre su UI sin cargar modelo (no lee hasta instalar la voz); Visión/Imágenes/Transcripción/Benchmark abren sin crash.
- [ ] 5.9 RAM antes/después + micro-regresión final — sin datos aún (opcional).

---

## ⏳ Pendiente de probar

_(El resto del Bloque 1 — LiteRT — quedó cubierto por la prueba 4.5 del Bloque 4, ver resultados arriba.)_

### Bloque 2 — Re-pruebas tras corregir bugs (ver [`BUGS.md`](BUGS.md))
- [x] **2.41 Biblioteca de voces — ✅ OK (21/11, BUG-041):** «todo funciona» (subir/grabar, nombre, etiquetas, buscador, probar y borrar). Queda pulir opcionalmente la grabación como archivo, los nombres migrados y exportar/importar con la copia.
- [x] **2.42 Copia inteligente — ✅ OK (21/11, BUG-042):** un personaje idéntico no se duplica; si cambia (p. ej. `{{char}}` al inicio de la descripción) se conserva el original y se crea una copia nueva. Verificado en el móvil con el caso Akiko; 14/14 tests JVM en verde.
- [ ] Narración `[]`: comprobar que el narrador escribe `Narrador: [texto]` y que las acciones de personajes y persona usan `*acción*` (cursiva), no corchetes; `[]` es solo del narrador.

### Bloque 3 — Voz: re-pruebas tras cargar un modelo (desbloqueo: importar carpeta `es` de haex-space, ver arriba)
- [ ] 3.2 "Texto a voz" sin LLM: ¿suena?, segundos hasta la 1.ª frase, botón parar.
- [ ] 3.3 Voz predeterminada + calidad del español ("Probar voz").
- [ ] 3.4 Altavoz por mensaje: suena, segundos hasta la 1.ª frase, 2.º toque corta.
- [ ] 3.5 Lectura automática: habla tras cada respuesta; mensaje nuevo corta la voz.
- [ ] 3.6 Voz en vivo: 1.ª frase mientras genera; comparar gen t/s con voz ON/OFF.
- [ ] 3.7 Voz por personaje: voz propia / predeterminada en otros / "Quitar" vuelve a la predeterminada.
- [ ] 3.8 Audio focus: con música o llamada → ¿baja volumen o se corta?
- [ ] 3.9 **Kokoro español (fix de fonemas, 27/11):** elegir voz `ef_dora` (sid 28) y «Probar voz» → debe oírse «Hola, esta es mi voz. ¿Qué te parece cómo suena?». Revisar logcat `AGLTts`: debe aparecer `Kokoro fonemas:` con IPA y >0 muestras. Probar también un mensaje con nombres propios (OVV) y cifras.
- [ ] 3.1 (tras BUG-013) Descarga HF: listar carpetas, descargar con reanudación `.part`.
- [ ] **Verificación del commit `2cec7db` (fix de Claude, tokenizer.json + q4):** buscar `TTSBard/kyutai-en-clone-onnx` → debe listar **"Principal"** (~130 MB, todo en raíz), bajar las piezas int8/normal **ignorando las q4**, y convertir solo el `tokenizer.json` a `vocab.json`/`token_scores.json`. El filtro de `parseFiles` ya está corregido y verificado en BUG-013 (17/11); este ítem comprueba además el commit `2cec7db`.

### Bloque 4 — Re-pruebas tras corregir bugs
- [ ] 4.3b Visión: tiempo con lado 256 y 512 tras las optimizaciones (BUG-017).
- [ ] **4.3c App Visión — ajustes propios (nuevo, pendiente de build):**
  - [x] **Primera prueba (22/11 22:03, APK con ajustes):** el tope de 256 funciona (`parada: max_tokens`) y el prompt del sistema se aplica. Con **2 imágenes a 512** el turno tardó **8,7 min** (prompt 596 tok a 1,3 t/s + 255 tok de generación): el cuello es el prefill de imagen. Repetir con **1 imagen** y con un modelo de visión pequeño o LiteRT.
  - [ ] Enviar **solo una imagen** (sin escribir texto): debe usar la instrucción configurada, mostrar tu mensaje y responder.
  - [ ] «Ajustes de visión» → tope 256 (por defecto): la descripción debe cortarse alrededor de 256 tok y el turno debe durar bastante menos. Probar presets 512/1024/2048 y «-1 = sin tope».
  - [ ] Cambiar el prompt del sistema y la instrucción de imagen: se aplican solo en Visión; abrir Personajes/Roleplay y confirmar que su prompt no cambia.
  - [ ] LiteRT con visión integrada: la app sigue funcionando (su motor controla la visión); el tope de tokens de Visión no lo rompe.
  - [ ] Con GGUF + mmproj y una imagen que ya cabe en `imageMaxSide`: medir el tiempo del turno (BUG-017). Si sigue lento, anotar encode vs prefill.
- [ ] **2.1c BUG-029 — solo si vuelve a cortar:** (1) reproducir el corte con el GGUF con el que aparezca (ya no es exclusivo de `gemma-4-E4B-it-qat-q4_0-heretic-Q4_0_PURE.gguf`: el 22/11 también cortó el Q4_K_M); (2) exportar logs **inmediatamente** tras el turno que se corta, sin navegar antes; (3) con el modo diagnóstico encendido, mirar «MOTIVO DE PARADA» de esa generación. **Lo que falta:** que el nativo diga si cerró un token EOG del modelo o un stop string propio (`###` es el sospechoso). **No aplicar parche a ciegas.**

### Bloque 5 — Re-pruebas tras corregir bugs (la base ya está probada, ver resultados arriba)
- [ ] 5.1b Benchmark de modelos → "Prueba rápida del motor GGUF" (requiere compilar el cambio pendiente): nombre del modelo y PP/TG; sin cargar → explica cómo proceder.
- [ ] 5.9 RAM antes/después + micro-regresión (pendiente de la pasada anterior).

---

## Qué registrar siempre

- Segundos de **carga** del modelo y hasta el **primer token**.
- **tok/s** de generación y prompt (contador del chat o `AGLlamaPerf` en logcat).
- **Retardo de la voz** hasta la primera frase.
- **RAM** antes/después de sesiones largas.
- Cualquier crash: **exportar logs inmediatamente** tras reabrir (el reporte adjunta el último error).

## 🗄️ Re-pruebas verificadas (archivo; no leer por defecto)

> Movidas aquí en el triaje del 2026-11-19. Conservan su texto original; el inventario vivo está en [`BUGS.md`](BUGS.md).

### Bloque 2 — Re-pruebas tras corregir bugs (ver [`BUGS.md`](BUGS.md))

- [x] ~~2.1 Chat 1 a 1~~ ✅ **OK ya** (re-prueba): usa tu persona, no habla por ti, GGUF y LiteRT.
- [x] **2.4 Escenas — ✅ OK (19/11, en teléfono):** instrucción de turno oculta (BUG-003: solo se ve `Tohru: Hola`; "Aleatorio" no crea burbuja de usuario), la IA habla SOLO por los personajes permitidos (BUG-004: como Tohru respondió Narrador/KIP/Akiko; con Aleatorio solo KIP; regenerar sin crash), lista se refresca al guardar (BUG-005: `#ai` apareció al instante), chips de etiquetas en el editor (BUG-006: `#ai`, `#anime`, `#ciencia ficción`, `#fantasía`, `#femenino`, `#magia`, `#robot`), sin crash al deslizar ventana (BUG-001). Turno: 95.8 s totales, 1.er token 36.5 s, ~4.3 frag/s, contexto 43 %.
- [x] **2.5 Memoria — ✅ OK (17/11, tras la 5.ª ronda):** "Absorber clústeres" funciona **sin crash ni timeout en GGUF y LiteRT** (verificado por el humano). Ruta final: tandas de 3500 car., reset a fondo solo antes de la primera, límite ligero entre tandas (Gemma 4 conserva la KV), tope de generación 400 tok, tope global de 20 min por tanda, atasco = 120 s sin tokens nuevos, pausa de enfriamiento de 30 s entre tandas. Pendiente en esta pantalla: editar recuerdos sin procesar (**BUG-008**); chat nuevo usa solo recuerdos procesados.
- [x] **2.2 Compartir ficha — ✅ OK (19/11, en teléfono, BUG-007):** "Más acciones → Compartir" abre el chooser con el JSON `chara_card_v2`, botón "Copiar texto" y destino "Guardar en...". No hace falta `FileProvider`.

### Bloque 4 — Re-pruebas tras corregir bugs

- [x] **4.1b/4.1c Etiquetas de holgura — ✅ OK (19/11, en teléfono, BUG-020/028):** en `google/gemma-4-E4B-it-qat-q4_0-gguf` la etiqueta "✔ cabe bien" aparece en su propia línea bajo `4.80 GB · Q4_0`, sin pegarse a metadatos ni al botón Descargar; maquetación y código de colores intactos, umbrales sin tocar. Matiz: el tono concreto (verde/ámbar/rojo) no se pudo confirmar con volcado de UI; requiere captura visual humana para cerrarlo del todo.
- [x] **4.4b Presets — ✅ OK (19/11, en teléfono, BUG-018):** motor `PRUEBA` guardado con 2 hilos → cambiados a 7 → al aplicar el preset volvió a 2; batch 64, ubatch 512, Flash Attention Auto y KV f32 conservados. Perfil borrado y hilos restaurados a 0 (automático).

### Bloque 5 — Re-pruebas tras corregir bugs (la base ya está probada, ver resultados arriba)

- [x] **5.5b Exportar logs tras crash — ✅ OK (19/11, 09:36, BUG-022):** el reporte incluyó el stack nativo; casilla actualizada en el triaje del 19/11.
- [x] **5.6b Restaurar copia — ✅ OK (19/11, en teléfono, BUG-023):** "Restaurar copia" abrió DocumentsUI; al importar `box-roleplay-prueba.zip` apareció "Se restauraron 4 personajes" (biblioteca 4 → 8), con avatares recreados con ids nuevos y `box_chat.db-wal` actualizado. Los 4 duplicados de prueba se borraron después, quedando los originales.

### Escalón 0 — bugs pequeños (19/11)

- [x] **2.1b Calidad GGUF ≈ Layla — ✅ OK (19/11, BUG-015):** con la plantilla de turnos, el modelo usa el nombre de la persona y sigue al personaje en GGUF y LiteRT. El recorte de respuestas largas es otro bug (**BUG-029**, Escalón 3).
- [x] **5.4b Rotar con modelo cargado — ✅ OK (19/11, BUG-021):** sin recarga y sin crash, con y sin generación, en GGUF y LiteRT.
- [x] **Limpiar GGUF desde AgentChat — ✅ OK (19/11, BUG-025):** el log 22:02:37 trae `Cleaning up model 'gemma-4-E4B-it-Q4_K_M.gguf'` + `BoxLlamaCppModelHelper: Clean up done`, sin `ClassCastException`.
- [x] **Voz con Pocket (sherpa-onnx) — ✅ OK (19/11, BUG-026):** genera voz; sin `SIGABRT` ni `NoSuchMethodError` en el log de la sesión.
- [x] **Cerrar GGUF (Scudo) — ✅ OK (19/11, BUG-030):** sin crash nativo nuevo tras el cierre atómico y las esperas acotadas.
- [x] **0.11 Tarjeta de personaje — ✅ OK (20/11, BUG-011):** `{{user}}` muestra la persona activa en la ficha y la biblioteca; `{user}` con llaves simples se conserva literal a propósito.
- [x] **0.16 Cambio de modelo (4.2c) — ✅ OK (20/11, BUG-016):** GGUF→GGUF y LiteRT→GGUF sin «El modelo sigue cargando»; el log no trae `Timeout esperando a que cargue` ni `no está listo tras … s`.
- [x] **0.37 Filtro de escenas — ✅ CORREGIDO (21/11, BUG-037):** el humano confirmó que el caso pendiente del filtro ya funciona. Alias `Narrador`/`Narradora` reconocidos en `ScenePromptBuilder.headerSpeaker`; 9/9 tests de `ScenarioTest` en verde.

### Escalón 2 — escenas, compartir y copia (21/11)

- [x] **2.32 Aleatorio acumula — ✅ OK (21/11, BUG-032):** varias pulsaciones de 🎲 dejan burbujas nuevas y el historial se mantiene al reabrir.
- [x] **2.33 Enviar es contexto — ✅ OK (21/11, BUG-033):** escribir no genera respuesta; Aleatorio usa lo escrito; el interruptor por escena recupera el comportamiento antiguo.
- [x] **2.34 Enviar vacío — ✅ OK (21/11, BUG-034):** con KIP/Narrador elegido responde ese hablante; con «Yo» el botón sigue deshabilitado.
- [x] **2.35 Persona opcional — ✅ OK (21/11, BUG-035):** sin «Usar mi persona» no aparece «Yo» y la barra respeta «Incluir narrador».
- [x] **2.36 Ficha completa / `[...]` — ✅ DESCARTADO (21/11, BUG-036):** la captura era de Layla, no de Box; no había bug. Se retiró el test que fijaba ese supuesto comportamiento. `[...]` se usará para narración/acciones.
- [x] **2.7/2.39 Compartir ficha — ✅ OK (21/11, BUG-007/039):** se genera `Nombre.json` con `FileProvider`, se puede guardar/importar y «Copiar texto» sigue disponible (acción del menú de Android, no un botón de Box).
- [x] **2.38 Copia de seguridad — ✅ OK (21/11, BUG-038 + BUG-042):** selector con conteos, fusión por id, restauración de elementos borrados y `.zip` v1 por nombre. BUG-042 (idéntico vs. editado) verificado en el móvil con el caso Akiko.
- [x] **2.6 Hamburguesa del inicio — ✅ OK (20/11, BUG-009).**
