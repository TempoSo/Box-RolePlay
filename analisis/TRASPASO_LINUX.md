# Traspaso a Linux

Guía para retomar **Nexo** en otra máquina (Linux) sin depender de la PC con Windows.
Última revisión: **2026-12-07**, rama `desarrollo`, commit `0297e54`.

## 1. Qué está guardado y dónde

| Qué | Dónde | ¿En git? |
|---|---|---|
| Código de Nexo | `github.com/TempoSo/Box-RolePlay`, rama `desarrollo` (`0297e54`) | Sí |
| Submódulos nativos (`llama.cpp`, `stable-diffusion.cpp`, `whisper.cpp`) | GitHub, fijados por SHA en el árbol | Sí (punteros) |
| `sherpa-onnx.aar` 1.12.30 (47,2 MB) | `Android/src/app/libs/sherpa-onnx.aar` | Sí |
| Documentación (`CAMBIOS.md`, `BUGS*.md`, `PLAN_PRUEBAS.md`, este archivo…) | `analisis/` | Sí |
| Proyecto DJ aislado | `github.com/TempoSo/NeuroMixNexo`, rama `main` | Sí |
| Patch de revisión del DJ (`TODO-EL-DJ.patch`, 353 KB) | `Neuromix+Nexo/revision-nexo/` dentro de `NeuroMixNexo` | Sí |
| APK release arm64 de la tanda C (Parakeet) | build local + enlace GoFile (ver §5) | No (artefacto de build) |
| Keystore de firma | `~/.android/debug.keystore` de esta PC | No (copia manual) |

No hace falta llevarse nada más. En concreto **no** hay que copiar `Pruebas/` (4,4 GB de
decompilados), `Protoype2` (APK antiguo 1.0.7), `Informativos/` (vacío) ni las carpetas
`build/`, `.gradle/`, `.cxx/` de ningún módulo.

## 2. Entorno con el que se compiló (Windows)

| Pieza | Versión usada |
|---|---|
| JDK | Temurin **21.0.9** (`JAVA_HOME` sin definir; `java` en el PATH) |
| Gradle | wrapper del repo, **9.9.0** (`Android/src/gradle/wrapper/gradle-wrapper.properties`) |
| AGP / Kotlin | **9.5.1** / **2.4.21** (`gradle/libs.versions.toml`) |
| Android SDK Platform | **37** (app: `compileSdk`/`targetSdk` 37, `minSdk` 35) y **36** (módulos nativos) |
| Build-Tools | **36.0.0** |
| NDK | **27.2.12479018** |
| CMake | **3.22.1** |

En Linux basta con JDK 21 (Temurin u OpenJDK) y el SDK de Android con esos paquetes.
El wrapper descarga Gradle 9.9.0 solo; no hay que instalar Gradle aparte.

## 3. Restaurar el proyecto en Linux

```bash
# 1) Dependencias del sistema (Debian/Ubuntu; en otras distros, equivalente)
sudo apt install -y git openjdk-21-jdk unzip

# 2) Clonar con submódulos (obligatorio: sin ellos no compila nada nativo)
git clone --recurse-submodules -b desarrollo https://github.com/TempoSo/Box-RolePlay.git
cd Box-RolePlay

# 3) Ruta del SDK (este archivo es local y no se versiona)
echo "sdk.dir=$HOME/Android/Sdk" > Android/src/local.properties

# 4) Permiso de ejecución del wrapper (en git ya está en modo 755 y con LF)
chmod +x Android/src/gradlew

# 5) Comprobación rápida: tests unitarios
cd Android/src
./gradlew :app:testDebugUnitTest
```

Si el SDK no está en `~/Android/Sdk`, ajústalo. Los paquetes necesarios se instalan con
`cmdline-tools`/`sdkmanager`. En Linux, la plataforma 37 se publica como **`android-37.0`** y
solo aparece en el canal 3; `platforms;android-37` no existe en el canal estable:

```bash
sdkmanager --channel=3 "platforms;android-37.0" "build-tools;37.0.0"
sdkmanager "platforms;android-36" "build-tools;36.0.0" "ndk;27.2.12479018" "cmake;3.22.1"
```

El NDK ocupa ~2 GB y su primera descarga puede fallar por TLS (`bad_record_mac`); si pasa, se
reintenta y termina. La app compila con `compileSdk=37` usando `platforms;android-37.0` y
`build-tools;37.0.0`.

El AAR de sherpa-onnx **ya viene en el clon** (`Android/src/app/libs/sherpa-onnx.aar`,
47,2 MB). Solo si alguien lo borra: se regenera con `-PsherpaVersion=<versión>` según
`Android/src/app/libs/LEEME.txt`.

## 4. Compilar el APK de release arm64 (para el móvil)

```bash
cd Android/src
./gradlew :app:assembleRelease \
  '-Pandroid.injected.build.abi=arm64-v8a' \
  '-Pandroid.injected.testOnly=false' \
  -x lintVitalRelease
# sale en app/build/intermediates/apk/release/app-release.apk
```

`android.injected.testOnly=false` es **obligatorio**: al filtrar ABI con una propiedad
`android.injected.*`, AGP marca el APK con `android:testOnly="true"` y no instala.
Verificación:

```bash
$ANDROID_HOME/build-tools/36.0.0/aapt2 dump xmltree \
  app/build/intermediates/apk/release/app-release.apk --file AndroidManifest.xml | grep -i testOnly
```

La compilación tarda ~5 min y Gradle puede devolver código de salida 1 aunque termine con
`BUILD SUCCESSFUL` (ruido conocido de esta configuración).

## 5. Artefactos que no están en git

| Artefacto | Ruta / enlace | Tamaño | MD5 |
|---|---|---|---|
| APK release actual (fix crash de modelo importado duplicado) | `Android/src/app/build/intermediates/apk/release/app-release.apk` · https://gofile.io/d/tvH1mGmm | 577.787.097 B | `47dec7a84d8dba7df7fd4f37274af86f` |
| APK release tanda C (Parakeet) | `Android/src/app/build/intermediates/apk/release/app-release.apk` · https://gofile.io/d/FHgoPsxt | 533.108.708 B | `442FE6420FC404F0D408714641B597CA` |
| APK release tanda A (anterior bueno) | https://gofile.io/d/gYC11job | — | — |

El enlace `https://gofile.io/d/xAj2Eybc` es antiguo e incluía la app del DJ: **obsoleto**.

Datos del APK de la tanda C: `com.temposo.nexo`, versión `1.1.0` (`versionCode` 100),
arm64-v8a, sin `testOnly`, sin restos del DJ, sin permiso `READ_MEDIA_AUDIO`.

## 6. Firma: copiar el keystore para no perder la actualización

El release se firma con la configuración **debug** (`app/build.gradle.kts`), es decir con el
keystore de depuración de la máquina. Para poder actualizar la app instalada sin desinstalar
(y sin perder conversaciones ni modelos descargados), copia el mismo keystore a Linux:

```text
Windows: C:\Users\tempo\.android\debug.keystore
Linux:   ~/.android/debug.keystore
```

Huella del certificado que firma el APK actual:

```text
SHA-256: 3DEA0CBF83CD43C818EB009B41129B4675C062734383506A8FB1CD393C26B645
SHA-1:   80EA7836916C88D363B2ADB824A9EFDDCC8055DE
MD5:     0363B4F0FA3A7FFDC04DFC780A0F1245
```

Si no se copia, el APK nuevo tendrá otra firma y Android exigirá desinstalar primero.

## 7. Verificación tras el clonado

| Comprobación | Valor esperado |
|---|---|
| `git log -1 --oneline` | `0297e54 Docs: avisar de clonar en Linux en vez de copiar la carpeta (CRLF en gradlew)` |
| `git submodule status` | 3 submódulos con `408225bb…`, `c97702e1…`, `fc674574…` |
| `git ls-files Android/src/app/libs` | `LEEME.txt` y `sherpa-onnx.aar` |
| `:app:testDebugUnitTest` | **66 suites, 420 pruebas, 0 fallos** |
| `grep -r neuromix` en `app/src` | sin resultados (el DJ no vive aquí) |

## 8. El proyecto del DJ vive aparte

- Repositorio: `github.com/TempoSo/NeuroMixNexo` (rama `main`), con el árbol completo de
  Nexo + `Android/src/engine` y el patch `Neuromix+Nexo/revision-nexo/TODO-EL-DJ.patch`.
- Regla del proyecto: **no** reintroducir ese trabajo en `Box-RolePlay`; si se quiere
  revisar, se aplica el patch en un clon limpio de Nexo y se prueba allí.

## 9. Diferencias Windows → Linux a tener en cuenta

- **Clonar, no copiar la carpeta.** El árbol de trabajo de Windows tiene finales de línea
  CRLF (`core.autocrlf=true`) y `gradlew` quedaría con CRLF, que en Linux rompe el script
  («bad interpreter»). Además arrastraría `build/`, `.gradle/`, `.cxx/` y ~900 MB de `.git`
  con paquetes huérfanos. El clon trae `gradlew` en LF y modo 755.
- Si por algún motivo se copia la carpeta igualmente:
  `sed -i 's/\r$//' Android/src/gradlew && chmod +x Android/src/gradlew`.
- Rutas con `\` en scripts de PowerShell (`probar-*.ps1`, `respaldo.ps1`): no se usan para
  compilar; los comandos reales son los de §3 y §4.
- `local.properties` y los directorios `build/`, `.gradle/`, `.cxx/` se regeneran solos.
- La instalación por ADB en el Xiaomi está bloqueada por MIUI
  (`INSTALL_FAILED_USER_RESTRICTED`): el APK se copia al teléfono y se instala a mano desde
  el explorador de archivos.
- Los modelos (Kokoro, Whisper, Kroko, Parakeet, GGUF) se descargan dentro de la app en el
  teléfono; no viajan con el repositorio.
