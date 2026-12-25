# AGENTS.md — Instrucciones para agentes IA (OpenCode, Claude, otros)

Proyecto: **Nexo** (antes Box RolePlay) — fork de [Box](https://github.com/jegly/Box) (base **1.0.12**, commit `8d6503a8`) reorientado a roleplay con IA 100 % local en Android. La app se instala como **Nexo** (paquete `com.temposo.nexo`); el repositorio conserva su nombre histórico. Rama principal: `main` (tienda, chat, memoria por turno y Kokoro es integrados). **Única rama de trabajo/pruebas: `desarrollo`**; ahí va todo lo que aún está por pulir y solo se fusiona en `main` lo validado. No crear ramas nuevas por fase.

## Reglas obligatorias

1. **Registro de cambios:** tras cualquier cambio de código o documentación, añade una entrada **arriba** en [`analisis/CAMBIOS.md`](analisis/CAMBIOS.md) con: fecha, qué se cambió, **rutas exactas de los archivos** y motivo. No borres entradas antiguas.
2. **Idioma:** commits, comentarios nuevos y documentación en **español**.
3. **No tocar sin preguntar:** `analisis/PRUEBAS.md` (checklist del humano) y los submódulos (`Android/src/llama.cpp`, `stable-diffusion.cpp`, `whisper.cpp`).
4. **Realidad primero:** antes de documentar una función, verifica que existe en el código. La base es Box 1.0.12 (`8d6503a8`) — las funciones de Box 3.x (Box Assist, Nano Hub, upscale, MCP, etc.) **no están aquí** aunque aparezcan en históricos upstream.

## Documentos vivos (leer al empezar una sesión)

| Archivo | Contenido |
|---|---|
| [`analisis/CAMBIOS.md`](analisis/CAMBIOS.md) | Registro de cambios + mapa de código + contexto del proyecto |
| [`analisis/PLAN_PRUEBAS.md`](analisis/PLAN_PRUEBAS.md) | Plan de pruebas priorizado con resultados reales en dispositivo |
| [`analisis/BUGS.md`](analisis/BUGS.md) | Inventario vivo: **solo bugs abiertos y dudosos** (P0–P3), con stacks, repros y archivos afectados |
| [`analisis/BUGS_CERRADOS.md`](analisis/BUGS_CERRADOS.md) | Histórico de los bugs cerrados con su texto íntegro y el commit/verificación que los cerró; se consulta solo si se quiere auditar |
| [`analisis/MEMORIA.md`](analisis/MEMORIA.md) | Análisis de diseño: memoria de Layla vs Box y modificaciones propuestas |
| [`analisis/IDIOMAS.md`](analisis/IDIOMAS.md) | Catálogo de idiomas: estructura, helpers de localización, selector y cómo añadir un idioma |
| [`analisis/PRUEBAS.md`](analisis/PRUEBAS.md) | Checklist original completa por fase |
| [`analisis/TRASPASO_LINUX.md`](analisis/TRASPASO_LINUX.md) | Entorno, comandos y datos para restaurar/compilar el proyecto en otra máquina |

## Compilación

```bash
git clone --recurse-submodules -b desarrollo https://github.com/TempoSo/Box-RolePlay.git
cd Box-RolePlay/Android/src && ./gradlew :app:assembleDebug
```

Si falla por sherpa-onnx: el AAR va en `Android/src/app/libs/sherpa-onnx.aar` (ver `Android/src/app/libs/LEEME.txt`).

**APK de release arm64 (para probar en el teléfono):**

```bash
cd Android/src
./gradlew :app:assembleRelease '-Pandroid.injected.build.abi=arm64-v8a' '-Pandroid.injected.testOnly=false' -x lintVitalRelease
# sale en app/build/intermediates/apk/release/app-release.apk
```

`android.injected.testOnly=false` es obligatorio: filtrar ABI con una propiedad `android.injected.*` hace que AGP trate el build como «inyectado» y marque el APK `android:testOnly="true"` (no instala). Ojo: `android.injected.build.testOnly` **no existe**, es una errata que no hace nada. Verificar con `aapt2 dump xmltree APK --file AndroidManifest.xml`.

## Dispositivo de prueba

Xiaomi 2311DRK48G · Android 16 (SDK 36) · arm64. Logs de la app: Ajustes de Roleplay → "Exportar logs"; logcat filtrado por `AGLlamaPerf`. Exportar logs **inmediatamente** tras reabrir la app si hubo crash.
