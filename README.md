<h1 align="center">🎭 Nexo</h1>

<p align="center"><b>Roleplay con IA 100 % local en tu Android. Sin nube. Sin cuentas. Sin límites.</b></p>

<p align="center"><a href="README_EN.md">🇬🇧 Read this in English</a></p>

[![Fork](https://img.shields.io/badge/Fork%20de-Box%20(jegly)-6272A4.svg)](https://github.com/jegly/Box)
[![Android](https://img.shields.io/badge/Android-13%2B-50FA7B.svg?logo=android&logoColor=white)](https://developer.android.com)
[![Idiomas](https://img.shields.io/badge/Idiomas-Espa%C3%B1ol%20%2F%20English-FFB86C.svg)]()
[![Red](https://img.shields.io/badge/Todo%20local-Sin%20nube-FF5555.svg)]()
[![License](https://img.shields.io/badge/Licencia-Apache%202.0-8BE9FD.svg)](LICENSE)

---

## ¿Qué es Nexo?

**Nexo** es una app para Android que te deja conversar e interpretar personajes con inteligencia artificial **directamente en tu teléfono**. Los modelos, tus personajes, tus recuerdos y tus conversaciones se quedan en el dispositivo: no necesitas crear una cuenta ni enviar nada a la nube.

Nace como fork de [Box](https://github.com/jegly/Box) (que a su vez parte de [Google AI Edge Gallery](https://github.com/google-ai-edge/gallery)), pero está orientada por completo al roleplay: personajes, escenas, memoria, voces y modelos locales en una sola app.

> Los modelos se ejecutan en el propio teléfono. Solo se descarga lo que tú elijas cuando quieras ampliar la app con nuevos modelos o voces.

---

## ✨ Características principales

### 👤 Personajes
- Biblioteca con avatar, descripción, escenario, saludos y etiquetas; puedes organizarlos en grupos y filtrarlos.
- Crear, editar, duplicar, compartir, borrar y continuar chats con tus personajes.
- **Tu persona activa**: un perfil con tu nombre y descripción para que la IA sepa quién eres.
- **Tienda integrada** para buscar personajes, con filtro +18, importación desde enlace y botón «Sorpréndeme».
- Antes de importar una tarjeta puedes ver su descripción, personalidad, escenario y saludos.

### 🎭 Escenas multipersonaje
- Crea escenas con nombre, contexto, etiquetas y dos o más personajes; la IA les da voz a todos sin hablar por ti.
- Barra rápida en el chat: **Yo**, **Narrador**, cada personaje y **🎲 Aleatorio**, con narrador opcional.

### 🧠 Memoria a largo plazo
- Tras cada respuesta se guarda una nota ligera; con **«Absorber clústeres»** el modelo las convierte en recuerdos permanentes.
- Los recuerdos importantes se recuperan solos en cada turno, sin repetir la conversación actual.
- **Lorebook** por personaje para mantener siempre presente lo que debe saber.
- Interruptores por personaje para usar y recopilar memoria, además de una pantalla para buscar, editar o borrar recuerdos.

### 🗣 Voz y clonación
- Lectura en voz alta de las respuestas, **voz distinta por personaje** y modo de voz en vivo mientras el modelo escribe.
- **Pocket TTS** para clonar una voz a partir de una muestra corta; la app limpia la grabación y conserva el original.
- **Kokoro** con voces incluidas, con buen soporte de español.
- **Estudio de voz** para importar MP3/M4A/OGG/FLAC, recortar, limpiar, aplicar efectos y comparar antes de guardar.
- Descarga de modelos y voces desde Hugging Face, biblioteca con etiquetas, filtro por idioma y escucha previa.
- **Dictado local** con Whisper, Kroko o Parakeet para escribir hablando.

### 💬 Chat
- Botones de **Copiar, Editar, Hablar/Parar, Regenerar y Continuar** en cada mensaje.
- Historial guardado en el teléfono y cajón lateral con conversaciones agrupadas por personaje.
- «Continuar» alarga una respuesta sin dejar un mensaje tuyo visible.

### ⚙️ Modelos y ajustes
- **Gestor de modelos** unificado: modelos instalados, catálogo de recomendados y buscador de Hugging Face.
- Descarga de modelos y voces con reanudación, aviso de si caben en la memoria y soporte de visión.
- Importación de tus propios modelos GGUF y **generación de imágenes** con Stable Diffusion.
- **Benchmark** integrado para comparar el rendimiento de los modelos en tu teléfono.
- **Motores guardados**: guarda modelo, visión, persona y forma de responder; aplícalos con un toque o asígnalos a cada personaje.
- Puedes elegir un modelo y una voz distintos para cada personaje sin cambiar los ajustes globales.

### 👁 Visión y otras apps
- **Visión** para analizar imágenes con modelos compatibles.
- Aplicaciones separadas para generar imágenes, transcribir audio, preguntar con voz, laboratorio de prompts y pruebas de rendimiento.
- Inicio personalizable con tus apps favoritas fijadas.

### 🌍 Idioma, tema y accesibilidad
- Interfaz en **español e inglés**, con opción de seguir automáticamente el idioma del sistema.
- Tema claro, oscuro y varias paletas de color; **Material You** cuando el teléfono lo permite.
- «Configuración de Nexo» reúne apariencia e idioma en un mismo lugar.

### 🔒 Privacidad, respaldo y diagnóstico
- Todo el procesamiento es local; tus chats y recuerdos no salen del dispositivo.
- Historial cifrado y **bloqueo biométrico** opcional.
- **Copia de seguridad** en `.zip` de personajes, recuerdos, personas, presets y escenas, con restauración selectiva.
- Contador de velocidad de respuesta y opción de **exportar logs** para reportar problemas o revisar el último cierre.
- La app libera memoria al pasar un tiempo en segundo plano para no molestar a otras apps.

---

## 🧱 Basada en Box (base 1.0.12)

Nexo parte del código abierto de Box 1.0.12 y hereda su base de chat, historial cifrado, bloqueo biométrico, generación de imágenes con Stable Diffusion, transcripción con Whisper y pruebas de rendimiento, además del soporte para modelos locales LiteRT y GGUF.

Todo lo relacionado con personajes, escenas, memoria, voz, tienda, descargas, motores guardados y personalización es propio de este proyecto.

---

## 🔨 Compilar desde fuente

```bash
git clone --recurse-submodules https://github.com/TempoSo/Nexo.git
cd Nexo/Android/src
./gradlew :app:assembleDebug
```

> Debes clonar con `--recurse-submodules`: el proyecto usa `llama.cpp`, `stable-diffusion.cpp` y `whisper.cpp`. La primera compilación prepara librerías nativas y puede tardar entre 15 y 25 minutos.
>
> Si falla por sherpa-onnx, coloca el AAR en `Android/src/app/libs/sherpa-onnx.aar` (consulta `Android/src/app/libs/LEEME.txt`).

También puedes abrir `Android/src/` en **Android Studio** y ejecutar en un teléfono físico (recomendado: el emulador no rinde igual con modelos locales).

### Requisitos

- Android 13 o superior
- Unos 4 GB de almacenamiento libre para un modelo típico
- 6–8 GB de RAM recomendados (según el modelo que uses)

---

## 📁 Estructura del repositorio

```
├── Android/            # Código de la app (Kotlin + Jetpack Compose)
│   └── src/
│       ├── app/        #   módulo principal
│       ├── llama.cpp/  #   submódulo para modelos GGUF
│       └── ...         #   stable-diffusion.cpp, whisper.cpp y smollm
├── model_allowlists/   # Listas de modelos recomendados por versión
└── .github/            # Compilación automática del APK
```

---

## 🙏 Créditos

- **[Box](https://github.com/jegly/Box)** de jegly — la base de este fork.
- **[Google AI Edge Gallery](https://github.com/google-ai-edge/gallery)** — el proyecto original.
- **[llama.cpp](https://github.com/ggerganov/llama.cpp)** — motor de modelos GGUF.
- **[sherpa-onnx (k2-fsa)](https://github.com/k2-fsa/sherpa-onnx)** — motores de voz Pocket TTS y Kokoro.
- **[LiteRT](https://ai.google.dev/edge/litert)** — soporte para modelos `.litertlm`.
- **[whisper.cpp](https://github.com/ggerganov/whisper.cpp)** y **[stable-diffusion.cpp](https://github.com/leejet/stable-diffusion.cpp)** — voz a texto y generación de imágenes local.
- **[Hugging Face](https://huggingface.co)** — modelos y voces descargables.

> **Aviso:** Nexo es un proyecto independiente y no está afiliado ni respaldado por Google LLC ni por el autor original de Box.

---

## 📄 Licencia

Apache License 2.0. Consulta [LICENSE](LICENSE).
