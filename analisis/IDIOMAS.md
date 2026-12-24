# 🌍 Catálogo de idiomas — Nexo

Guía operativa para mantener y ampliar los idiomas de la app sin tocar lógica.

## Estructura actual

| Ruta | Idioma | Notas |
|---|---|---|
| `Android/src/app/src/main/res/values/strings.xml` | Español (por defecto) | Fallback para cualquier idioma no traducido. Contiene 315 `string` y 6 `plurals`. |
| `Android/src/app/src/main/res/values-en/strings.xml` | Inglés | Mismas 321 claves y placeholders que el archivo por defecto. |
| `Android/src/app/src/main/res/xml/locales_config.xml` | — | Declara `es` y `en` para el selector de idioma por app de Android 13+. |
| `Android/src/app/src/main/AndroidManifest.xml` | — | `<application android:localeConfig="@xml/locales_config">`. |

Los nombres de clave (`app_name`, `cancel`, `cd_close_icon`, ...) no cambian entre idiomas. Las claves de marca (`app_name`, `app_name_first_part`, `app_name_second_part`) llevan `translatable="false"`.

## Cómo añadir un idioma nuevo (p. ej. francés `fr`)

1. Copiar `Android/src/app/src/main/res/values/strings.xml` a `res/values-fr/strings.xml`.
2. Traducir solo el texto visible; **no** cambiar nombres de claves ni `%s`, `%1$s`, `%d`, `%1$d`, `%%`, escapes `\n`/`\'`, CDATA ni etiquetas HTML/Markdown.
3. Añadir `<locale android:name="fr"/>` en `res/xml/locales_config.xml` (para que aparezca en Ajustes > Apps > Nexo > Idioma en Android 13+).
4. Comprobar que las claves coinciden con el idioma base (mismo número de `<string>` y `<plurals>`).
5. Compilar y verificar que el recurso está empaquetado:

```bash
cd Android/src
./gradlew :app:assembleRelease --offline
/home/TempoSo/Android/Sdk/build-tools/37.0.0/aapt2 dump resources \
  app/build/intermediates/apk/release/app-release.apk | grep -A4 'string/drawer_settings_label'
```

Debe aparecer una entrada `(fr) "..."` junto a `()` (español) y `(en)` (inglés).

## Estado y pendientes

- **Recursos XML:** español e inglés completos (321 claves cada uno).
- **Textos embebidos en Kotlin:** las pantallas propias de Nexo (inicio, rol, ajustes, voz, visión, modelos, etc.) tienen sus textos en español directamente en el código. Para añadir más idiomas al 100 % habrá que extraerlos gradualmente a `strings.xml` y usar `stringResource(...)`; mientras tanto, en otro idioma del sistema seguirán apareciendo en español.
- **Contenido que no se traduce a propósito:** nombres propios de modelos, prompts internos que se envían al LLM, descripciones de herramientas para function calling, SKILL.md y datos de ejemplo de terceros.
