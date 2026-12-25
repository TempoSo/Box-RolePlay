<h1 align="center">🎭 Nexo</h1>

<p align="center"><b>On-device AI roleplay for Android. No cloud. No accounts. No limits.</b></p>

<p align="center"><a href="README.md">🇪🇸 Leer en español</a></p>

[![Fork](https://img.shields.io/badge/Fork%20of-Box%20(jegly)-6272A4.svg)](https://github.com/jegly/Box)
[![Android](https://img.shields.io/badge/Android-13%2B-50FA7B.svg?logo=android&logoColor=white)](https://developer.android.com)
[![Languages](https://img.shields.io/badge/Languages-Espa%C3%B1ol%20%2F%20English-FFB86C.svg)]()
[![Network](https://img.shields.io/badge/Fully%20local-No%20cloud-FF5555.svg)]()
[![License](https://img.shields.io/badge/License-Apache%202.0-8BE9FD.svg)](LICENSE)

---

## What is Nexo?

**Nexo** is an Android app that lets you chat and roleplay with AI characters **right on your phone**. Models, characters, memories and conversations all stay on the device: you don't need an account and nothing is sent to the cloud.

It started as a fork of [Box](https://github.com/jegly/Box) (itself derived from [Google AI Edge Gallery](https://github.com/google-ai-edge/gallery)), rebuilt around roleplay: characters, scenes, memory, voices and local models in a single app.

> Models run on the phone itself. You only download new models or voices when you choose to expand the app.

---

## ✨ Main features

### 👤 Characters
- A library with avatar, description, scenario, greetings and tags; organise them into groups and filter them.
- Create, edit, duplicate, share, delete and continue chats with your characters.
- **Active persona**: your own name and description so the AI knows who it is talking to.
- **Built-in store** to search characters, with an +18 filter, import from a link and a «Surprise me» button.
- Before importing a card you can preview its description, personality, scenario and greetings.

### 🎭 Multi-character scenes
- Create scenes with a name, context, tags and two or more characters; the AI voices all of them without speaking for you.
- Quick bar in chat: **Me**, **Narrator**, each character and **🎲 Random**, with an optional narrator.

### 🧠 Long-term memory
- A lightweight note is saved after every reply; **«Absorb clusters»** turns them into permanent memories.
- Important memories are retrieved automatically every turn, without echoing the current conversation.
- Per-character **lorebook** to keep essential facts always present.
- Per-character switches to use and collect memories, plus a screen to search, edit or delete them.

### 🗣 Voice and cloning
- Replies read aloud, **a different voice for each character** and live voice mode while the model is still writing.
- **Pocket TTS** to clone a voice from a short sample; the app cleans the recording and keeps the original.
- **Kokoro** with built-in voices and solid Spanish support.
- **Voice Studio** to import MP3/M4A/OGG/FLAC, trim, clean, apply effects and compare before saving.
- Download models and voices from Hugging Face, with a tagged library, language filter and previews.
- **Local dictation** with Whisper, Kroko or Parakeet to type by speaking.

### 💬 Chat
- **Copy, Edit, Speak/Stop, Regenerate and Continue** buttons on every message.
- History saved on the phone and a side drawer with conversations grouped by character.
- «Continue» extends a reply without leaving a visible message from you.

### ⚙️ Models and settings
- Unified **model manager**: installed models, recommended catalogue and Hugging Face search.
- Download models and voices with resume support, a memory-fit warning and vision support.
- Import your own GGUF models and **generate images** with Stable Diffusion.
- Built-in **benchmark** to compare model performance on your phone.
- **Saved engines**: store model, vision, persona and response settings; apply them with one tap or assign them to each character.
- Choose a different model and voice for each character without changing the global settings.

### 👁 Vision and other apps
- **Vision** to analyse images with compatible models.
- Separate apps for image generation, audio transcription, asking with voice, prompt lab and benchmarks.
- Customisable home screen with your favourite apps pinned.

### 🌍 Language, theme and accessibility
- Interface in **Spanish and English**, or follow your system language automatically.
- Light and dark themes plus several colour palettes; **Material You** when your phone supports it.
- «Nexo settings» brings appearance and language together in one place.

### 🔒 Privacy, backup and diagnostics
- Everything runs locally; your chats and memories never leave the device.
- Encrypted history and optional **biometric lock**.
- **Backup** as a `.zip` of characters, memories, personas, presets and scenes, with selective restore.
- Response speed counter and **log export** to report issues or check the last crash.
- The app frees memory after spending some time in the background so other apps keep running smoothly.

---

## 🧱 Based on Box (base 1.0.12)

Nexo is built on the open-source code of Box 1.0.12 and inherits its chat base, encrypted history, biometric lock, Stable Diffusion image generation, Whisper transcription and benchmarks, as well as support for local LiteRT and GGUF models.

Everything related to characters, scenes, memory, voice, store, downloads, saved engines and customisation is original to this project.

---

## 🔨 Build from source

```bash
git clone --recurse-submodules https://github.com/TempoSo/Nexo.git
cd Nexo/Android/src
./gradlew :app:assembleDebug
```

> Clone with `--recurse-submodules`: the project uses `llama.cpp`, `stable-diffusion.cpp` and `whisper.cpp`. The first build prepares native libraries and can take 15–25 minutes.
>
> If it fails because of sherpa-onnx, place the AAR in `Android/src/app/libs/sherpa-onnx.aar` (see `Android/src/app/libs/LEEME.txt`, in Spanish).

You can also open `Android/src/` in **Android Studio** and run on a physical phone (recommended: the emulator does not perform as well with local models).

### Requirements

- Android 13 or newer
- About 4 GB of free storage for a typical model
- 6–8 GB of RAM recommended (depending on the model)

---

## 📁 Repository layout

```
├── Android/            # App code (Kotlin + Jetpack Compose)
│   └── src/
│       ├── app/        #   main module
│       ├── llama.cpp/  #   submodule for GGUF models
│       └── ...         #   stable-diffusion.cpp, whisper.cpp and smollm
├── model_allowlists/   # Recommended model lists per version
└── .github/            # Automatic APK builds
```

---

## 🙏 Credits

- **[Box](https://github.com/jegly/Box)** by jegly — the base of this fork.
- **[Google AI Edge Gallery](https://github.com/google-ai-edge/gallery)** — the original project.
- **[llama.cpp](https://github.com/ggerganov/llama.cpp)** — GGUF model engine.
- **[sherpa-onnx (k2-fsa)](https://github.com/k2-fsa/sherpa-onnx)** — Pocket TTS and Kokoro voice engines.
- **[LiteRT](https://ai.google.dev/edge/litert)** — support for `.litertlm` models.
- **[whisper.cpp](https://github.com/ggerganov/whisper.cpp)** and **[stable-diffusion.cpp](https://github.com/leejet/stable-diffusion.cpp)** — local speech-to-text and image generation.
- **[Hugging Face](https://huggingface.co)** — downloadable models and voices.

> **Disclaimer:** Nexo is an independent project, not affiliated with or endorsed by Google LLC or the original author of Box.

---

## 📄 License

Apache License 2.0. See [LICENSE](LICENSE).
