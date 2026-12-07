# tools/eyes.py — ojos del agente para el móvil

Herramienta **de trabajo del agente**, no forma parte de la app. Vive aquí en copia aislada
(copiada del repo NeuroMix) para poder mejorarla sin tocar las herramientas de otros proyectos.
Solo usa la biblioteca estándar de Python 3.

## Requisitos

- **Tesseract 5.x**: por defecto en `~/.local/opt/tesseract` (extraído sin root) con
  `spa.traineddata` y `eng.traineddata`. Se puede cambiar con `TESSERACT_HOME=/ruta`; si no
  existe, usa el `tesseract` del `PATH`.
- **adb**: en `~/Android/Sdk/platform-tools/adb` o en el `PATH`. El teléfono debe estar
  emparejado por depuración inalámbrica (`adb pair`) o por USB.
- **ImageMagick** (`magick`): solo para el comando `hist` (histograma de una zona).

## Uso

```bash
tools/eyes.py devices                 # lista dispositivos ADB
tools/eyes.py shot [salida.png]       # captura la pantalla
tools/eyes.py ocr captura.png         # palabras con caja (x,y,w,h) y confianza
tools/eyes.py find captura.png "TEXTO"    # caja de una frase
tools/eyes.py findall captura.png "TEXTO" # todas las cajas que casan
tools/eyes.py tap captura.png "TEXTO"     # toca el centro de la frase
tools/eyes.py wait "TEXTO" [seg]      # captura en bucle hasta que aparezca
tools/eyes.py hist captura.png [x y w h]  # colores dominantes de una zona
tools/eyes.py ui                      # jerarquía uiautomator con cajas
tools/eyes.py uitap "TEXTO"           # toca un nodo por texto o content-desc
tools/eyes.py uiwait "TEXTO" [seg]    # espera a que exista el nodo
```

`ANDROID_SERIAL` fuerza un dispositivo concreto y `ANDROID_HOME` la ruta del SDK.

## Aviso

`tap`, `uitap` y los flujos con `wait` **actúan sobre el teléfono real**. Confirmar con el
usuario antes de tocar nada destructivo.
