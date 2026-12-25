# Nexo

**100% local AI roleplay on your Android.**

No accounts, no subscriptions, and none of your conversations are sent to any server.

Nexo is an Android app that lets you chat and roleplay with characters powered by AI models running directly on your phone. It is based on the open-source project **Box** (itself derived from **Google AI Edge Gallery**); the app is installed as **Nexo**.

[Versión en español](README.md)

## What can you do with Nexo?

### Characters and roleplay
- Create, edit, duplicate, share and import characters with an avatar, description, greetings and tags.
- Organise your characters into groups and filter them.
- Choose your own **persona** (your name and description) so the AI knows who it is talking to.
- Set up **scenes with several characters** and an optional narrator.
- Search and import characters from the **built-in store**, with an +18 content filter.

### Conversations with memory
- Chat with characters or in free chats, with history saved on your device.
- Copy, edit, regenerate or continue replies.
- **Long-term memory**: characters remember what matters from earlier conversations.
- Per-character **lorebook** to keep important facts always in mind.
- Back up characters, memories, scenes and settings to a `.zip` file.

### Voice
- Hear replies read aloud, with **a different voice for each character**.
- Built-in voices (Kokoro) and **voice cloning** with Pocket TTS from a short recording.
- **Voice Studio** to import audio, trim it, clean it up and try different styles.
- Download voice models from Hugging Face and pick voices by language.
- Local dictation with Whisper, Kroko or Parakeet to type by speaking.

### Models and intelligence
- **Model manager** to download, import and manage local models.
- Download GGUF models from **Hugging Face** with resume support and a warning if they fit in your phone's memory.
- **Vision**: analyse images with compatible models.
- **Image generation** with Stable Diffusion.
- **Benchmarks** to see which model works best on your device.
- Saved engines and settings, with the option to assign a model and voice to each character.

### Personalisation and privacy
- Interface in **Spanish and English**, or follow your system language.
- Light and dark themes, custom colour palettes and Material You mode when supported.
- Customisable home screen with pinned apps.
- Everything runs on the phone; models are only downloaded when you choose to.
- Encrypted history and optional biometric lock.

## Installation

The app requires **Android 13 or later** and a phone capable of running local AI models (6–8 GB of RAM is recommended; larger models need more memory and storage).

You can install a build of the app or compile it yourself from the source code.

## Build from source

```bash
git clone --recurse-submodules https://github.com/TempoSo/Box-RolePlay.git
cd Box-RolePlay/Android/src
./gradlew :app:assembleDebug
```

The first build takes a while because it prepares the native libraries. You can also open the `Android/src` folder in Android Studio and run it on a real phone.

## Credits

- **Box** by jegly — the base of this fork.
- **Google AI Edge Gallery** — the original project Box is based on.
- **llama.cpp**, **sherpa-onnx**, **LiteRT**, **whisper.cpp** and **stable-diffusion.cpp** — the AI engines that make on-device processing possible.
- **Hugging Face** — downloadable models and voices.

Nexo is an independent project and is not affiliated with or endorsed by Google LLC or the original author of Box.

## License

Apache License 2.0. See [LICENSE](LICENSE).
