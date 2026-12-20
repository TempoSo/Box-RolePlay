# servidor_voces — Backend de creación de voces para Nexo

Servicio HTTP para convertir una muestra de voz (WAV) en una voz utilizable por Nexo:

- **PocketTTS (MediaPipe)**: `WAV → .safetensors → PKTV .bin` (para `voices/<id>.bin`).
- **Supertonic 3**: `WAV → estilo JSON → voice.bin` de una sola voz (para sherpa-onnx).

Está pensado para desplegarse gratis en un **Hugging Face Space (Docker, CPU)**; también corre en local o en cualquier VM pequeña. El plan completo y el contrato están en [`../analisis/PLAN_VOCES_CLONADAS.md`](../analisis/PLAN_VOCES_CLONADAS.md).

## Estructura

```
servidor_voces/
├── app.py                              # FastAPI + cola de trabajos + TTL + validación WAV
├── engines/
│   ├── pocket.py                       # pocket-tts export-voice -> PKTV
│   └── supertonic.py                   # supertonic3-tts clone -> JSON -> voice.bin
├── converters/
│   ├── safetensors_to_pktv.py          # .safetensors (Kyutai) -> PKTV bf16
│   └── supertonic_style_to_voice_bin.py# estilo JSON Supertonic 3 -> voice.bin
├── scripts/download_supertonic_model.sh
├── Dockerfile
└── requirements.txt
```

## API

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/health` | Estado del servicio y disponibilidad de motores (sin API key). |
| `POST` | `/v1/voices` | Multipart: `engine=pocket\|supertonic`, `lang=es`, `wav`, `consent=true`; opcionales `name`, `transcript`. Devuelve `202` con `job_id`. |
| `GET` | `/v1/voices/{job_id}` | Estado: `queued`, `processing`, `done`, `error`, con `progress` y `message`. |
| `GET` | `/v1/voices/{job_id}/result` | Binario de la voz (cabeceras `X-Nexo-Voice-Id`, `X-Nexo-Engine`, `X-Nexo-Format`, `X-Nexo-Filename`). |

Límites: WAV PCM16, mono/estéreo, 8–48 kHz, 0,5–30 s, máx. 16 MB. Los resultados caducan a los 15 min (configurable) y el WAV se borra al terminar el trabajo. Si se define `NEXO_API_KEY`, las rutas `/v1/*` exigen la cabecera `X-API-Key`.

### Ejemplo con `curl`

```bash
curl -X POST "$BASE/v1/voices" \
  -H "X-API-Key: $NEXO_API_KEY" \
  -F engine=pocket -F lang=es -F consent=true -F name=Lola \
  -F wav=@muestra.wav

curl -H "X-API-Key: $NEXO_API_KEY" "$BASE/v1/voices/$JOB_ID"
curl -H "X-API-Key: $NEXO_API_KEY" -o voz.bin "$BASE/v1/voices/$JOB_ID/result"
```

## Variables de entorno

| Variable | Defecto | Uso |
|---|---|---|
| `HF_TOKEN` | — | **Secreto del Space**: token de Hugging Face con acceso aceptado a `kyutai/pocket-tts` (modelo gated del encoder). |
| `NEXO_API_KEY` | — | Si se define, protege `/v1/*` con `X-API-Key`. |
| `NEXO_FAKE_ENGINES` | — | `1` para probar la API sin motores reales (pruebas locales). |
| `POCKET_TTS_BIN` | `pocket-tts` | Ruta al binario Rust de PocketTTS. |
| `POCKET_TIMEOUT_S` | `600` | Timeout de `export-voice`. |
| `SUPERTONIC_BIN` | `supertonic3-tts` | Binario Rust de Supertonic 3. |
| `SUPERTONIC_MODEL_DIR` | `/opt/supertonic3-model` | Carpeta del modelo Supertonic 3. |
| `SUPERTONIC_CLONE_ARGS` | `--iters 60 --voice-quality 5` | Iteraciones/calidad del clonador (en CPU subir iters tarda más). |
| `SUPERTONIC_TIMEOUT_S` | `3600` | Timeout del clonado Supertonic. |
| `VOICE_JOB_TTL_S` | `900` | Caducidad de trabajos terminados. |
| `MAX_WAV_MB` | `16` | Tamaño máximo del WAV. |

## Despliegue en Hugging Face Spaces (gratis)

1. Crear un Space **Docker** (CPU Basic, público o privado).
2. Subir el contenido de `servidor_voces/` a la raíz del Space (o enlazar este repo si se publica).
3. En *Settings → Variables and secrets*:
   - `HF_TOKEN`: token con los términos de `kyutai/pocket-tts` aceptados (para que `pocket-tts` descargue el modelo).
   - `NEXO_API_KEY`: una clave larga aleatoria que se incrustará en Nexo.
4. Esperar el build (compila `supertonic3-tts` y descarga el modelo público de Supertonic 3).
5. Probar `GET /health` y un `POST /v1/voices`. El primer trabajo tras inactividad puede tardar más: el Space se está despertando.

> **Nota**: el primer `export-voice` descarga el modelo español gated de PocketTTS (~200 MB) en la caché de HF del contenedor; en Spaces gratuitos el almacenamiento es efímero, así que tras un reinicio puede volver a descargarse. Para producción estable, montar almacenamiento persistente o migrar el mismo contenedor a una VM gratuita.

## Desarrollo local

```bash
cd servidor_voces
python3 -m venv .venv && . .venv/bin/activate
pip install -r requirements.txt
NEXO_FAKE_ENGINES=1 uvicorn app:app --port 7860
# o con motores reales: instalar binarios y exportar HF_TOKEN
```

Pruebas de los convertidores (sin motores):

```bash
python -m pytest tests/test_converters.py -q
```

## Licencias y consentimiento

- PocketTTS: modelo y voces de Kyutai bajo **CC-BY-4.0**; el encoder gated se usa desde el Space con los términos aceptados por su propietario. Crédito visible en Nexo.
- Supertonic 3: código de inferencia MIT; pesos **OpenRAIL-M** (uso lícito, sin suplantación). `supertonic3-tts` MIT; `speaker_encoder.onnx` 3D-Speaker Apache-2.0.
- Solo se admiten muestras de voz con **consentimiento explícito** (`consent=true`). El WAV se elimina al terminar y nunca se guarda en disco fuera del trabajo temporal.
