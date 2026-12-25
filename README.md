# Nexo

**Roleplay con IA 100 % local en tu Android.**

Sin cuentas, sin suscripciones y sin enviar tus conversaciones a ningún servidor.

Nexo es una app para Android que te permite conversar e interpretar personajes con modelos de inteligencia artificial ejecutándose directamente en el teléfono. Está basada en el proyecto de código abierto **Box** (que a su vez parte de **Google AI Edge Gallery**); la app se instala con el nombre **Nexo**.

[English version](README_EN.md)

## ¿Qué puedes hacer con Nexo?

### Personajes y roleplay
- Crear, editar, duplicar, compartir e importar personajes con avatar, descripción, saludos y etiquetas.
- Organizar tus personajes por grupos y filtrarlos.
- Elegir una **persona** propia (tu nombre y descripción) para que la IA sepa con quién habla.
- Montar **escenas con varios personajes** y un narrador opcional.
- Buscar e importar personajes desde la **tienda integrada**, con filtro para contenido +18.

### Conversaciones con memoria
- Chatear con personajes o en chats libres, con historial guardado en el dispositivo.
- Copiar, editar, regenerar o continuar respuestas.
- **Memoria a largo plazo**: los personajes recuerdan lo importante de conversaciones anteriores.
- **Lorebook** por personaje para mantener fijo lo que debe saber siempre.
- Copia de seguridad de personajes, recuerdos, escenas y ajustes en un archivo `.zip`.

### Voz
- Escuchar las respuestas en voz alta, con **una voz distinta para cada personaje**.
- Voces incluidas (Kokoro) y **clonación de voz** con Pocket TTS a partir de una grabación corta.
- **Estudio de voz** para importar audios, recortarlos, limpiarlos y probar distintos estilos.
- Descargar modelos de voz desde Hugging Face y elegir voces por idioma.
- Dictado local con Whisper, Kroko o Parakeet para escribir hablando.

### Modelos e inteligencia
- **Gestor de modelos** para descargar, importar y administrar modelos locales.
- Descarga de modelos GGUF desde **Hugging Face** con reanudación y aviso de si caben en la memoria del teléfono.
- **Visión**: analizar imágenes con modelos compatibles.
- **Generación de imágenes** con Stable Diffusion.
- Pruebas de rendimiento (**benchmark**) para saber qué modelo va mejor en tu dispositivo.
- Motores y ajustes guardados, con opción de asignar modelo y voz a cada personaje.

### Personalización y privacidad
- Interfaz en **español e inglés**, con opción de seguir el idioma del sistema.
- Temas claro y oscuro, paletas de color propias y Modo Material You cuando el sistema lo permite.
- Inicio personalizable con apps fijadas.
- Todo el procesamiento se hace en el teléfono; los modelos solo se descargan cuando tú lo decides.
- Historial cifrado y bloqueo biométrico opcional.

## Instalación

La app necesita **Android 13 o superior** y un teléfono compatible con modelos de IA locales (se recomienda 6–8 GB de RAM; cuanto más grande el modelo, más memoria y almacenamiento necesita).

Puedes instalar una compilación de la app o generarla tú mismo desde el código fuente.

## Compilar desde fuente

```bash
git clone --recurse-submodules https://github.com/TempoSo/Box-RolePlay.git
cd Box-RolePlay/Android/src
./gradlew :app:assembleDebug
```

La primera compilación tarda bastante porque prepara las librerías nativas. También puedes abrir la carpeta `Android/src` en Android Studio y ejecutar en un teléfono real.

## Créditos

- **Box** de jegly — base de este fork.
- **Google AI Edge Gallery** — proyecto original en el que se basa Box.
- **llama.cpp**, **sherpa-onnx**, **LiteRT**, **whisper.cpp** y **stable-diffusion.cpp** — motores de IA que hacen posible el funcionamiento local.
- **Hugging Face** — modelos y voces descargables.

Nexo es un proyecto independiente y no está afiliado ni respaldado por Google LLC ni por el autor original de Box.

## Licencia

Apache License 2.0. Consulta [LICENSE](LICENSE).
