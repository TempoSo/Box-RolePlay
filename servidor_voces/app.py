"""Backend de creación de voces para Nexo (PocketTTS MediaPipe + Supertonic 3).

API mínima con cola de trabajos para desplegar en un Hugging Face Space
(Docker, CPU) o en cualquier servidor pequeño. Ver README.md y
`analisis/PLAN_VOCES_CLONADAS.md` para el contrato completo.

Variables de entorno principales:
  NEXO_API_KEY          Si se define, exige cabecera X-API-Key en /v1/*.
  NEXO_FAKE_ENGINES     "1" para pruebas de API sin motores reales.
  POCKET_TTS_BIN        Binario de PocketTTS (por defecto `pocket-tts`).
  POCKET_TIMEOUT_S      Timeout del worker Pocket (600).
  SUPERTONIC_BIN        Binario de Supertonic 3 (por defecto `supertonic3-tts`).
  SUPERTONIC_MODEL_DIR  Carpeta del modelo Supertonic 3 (/opt/supertonic3-model).
  SUPERTONIC_CLONE_ARGS Argumentos extra para `clone` (--iters 60 --voice-quality 5).
  SUPERTONIC_TIMEOUT_S  Timeout del worker Supertonic (3600).
  VOICE_JOB_TTL_S       Caducidad de resultados en segundos (900).
  MAX_WAV_MB            Tamaño máximo del WAV subido (16).
"""

from __future__ import annotations

import io
import logging
import os
import queue
import struct
import tempfile
import threading
import time
import uuid
import wave
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from fastapi import FastAPI, File, Form, Header, HTTPException, Response, UploadFile
from fastapi.responses import JSONResponse

from engines import pocket, supertonic

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
log = logging.getLogger("nexo-voces")

MAX_WAV_BYTES = int(os.environ.get("MAX_WAV_MB", "16")) * 1024 * 1024
MIN_DURACION_S = 0.5
MAX_DURACION_S = 30.0
TTL_TRABAJO_S = int(os.environ.get("VOICE_JOB_TTL_S", "900"))

MOTORES = ("pocket", "supertonic")
IDIOMAS = {
    "pocket": set(pocket.IDIOMAS_SOPORTADOS),
    "supertonic": set(supertonic.IDIOMAS_SOPORTADOS),
}


@dataclass
class Trabajo:
    id: str
    engine: str
    lang: str
    nombre: str
    transcript: str
    status: str = "queued"
    progress: int = 0
    message: str = "En cola…"
    error: str | None = None
    voice_id: str = ""
    filename: str = ""
    formato: str = ""
    resultado: bytes | None = None
    metadatos: dict[str, Any] = field(default_factory=dict)
    wav_datos: bytes | None = None
    creado: float = field(default_factory=time.time)
    actualizado: float = field(default_factory=time.time)

    def publico(self) -> dict[str, Any]:
        return {
            "job_id": self.id,
            "engine": self.engine,
            "lang": self.lang,
            "name": self.nombre,
            "status": self.status,
            "progress": self.progress,
            "message": self.message,
            "error": self.error,
            "voice_id": self.voice_id,
            "filename": self.filename,
            "format": self.formato,
        }


_trabajos: dict[str, Trabajo] = {}
_lock = threading.RLock()
_cola: "queue.Queue[str]" = queue.Queue()


def _hora() -> float:
    return time.time()


def _actualizar(job_id: str, **cambios: Any) -> None:
    with _lock:
        t = _trabajos.get(job_id)
        if t is None:
            return
        for k, v in cambios.items():
            setattr(t, k, v)
        t.actualizado = _hora()


def _limpiar_caducados() -> None:
    limite = _hora() - TTL_TRABAJO_S
    with _lock:
        caducados = [
            jid for jid, t in _trabajos.items()
            if t.status in ("done", "error") and t.actualizado < limite
        ]
        for jid in caducados:
            log.info("Job caducado, se elimina: %s", jid)
            _trabajos.pop(jid, None)


def _fake_bytes(engine: str) -> tuple[bytes, dict]:
    if engine == "pocket":
        # PKTV válido mínimo de 1 frame (solo para pruebas de API; no es una voz real).
        datos = b"PKTV" + struct.pack("<I", 1) + b"\x00" * (24576)
        return datos, {"format": "pktv", "filename": "voz.bin", "fake": True}
    # voice.bin "vacío" de una voz (cabecera + ceros)
    datos = struct.pack("<6q", 1, 50, 256, 1, 8, 16) + b"\x00" * 51712
    return datos, {"format": "supertonic_voice_bin", "filename": "voz.bin", "fake": True}


def _procesar(job_id: str) -> None:
    with _lock:
        t = _trabajos.get(job_id)
        if t is None:
            return
        engine, lang, transcript, nombre = t.engine, t.lang, t.transcript, t.nombre
        wav_datos = t.wav_datos
        t.wav_datos = None
    _actualizar(job_id, status="processing", progress=5, message="Preparando la muestra…")

    def progreso(pct: int, msg: str) -> None:
        _actualizar(job_id, progress=max(0, min(99, int(pct))), message=msg)

    try:
        with tempfile.TemporaryDirectory(prefix="nexo_voz_") as tmp:
            dir_trabajo = Path(tmp)
            wav = dir_trabajo / "muestra.wav"
            # El WAV original se escribe en el temporal y se borra al salir del bloque.
            wav.write_bytes(wav_datos or b"")

            if os.environ.get("NEXO_FAKE_ENGINES") == "1":
                time.sleep(0.05)
                datos, meta = _fake_bytes(engine)
            elif engine == "pocket":
                datos, meta = pocket.clonar(wav, lang, dir_trabajo, progreso)
            else:
                datos, meta = supertonic.clonar(wav, lang, transcript, dir_trabajo, progreso)

        voice_id = f"voz_{job_id[:8]}"
        _actualizar(
            job_id,
            status="done",
            progress=100,
            message="Voz lista",
            voice_id=voice_id,
            filename=meta.get("filename", "voz.bin"),
            formato=meta.get("format", ""),
            resultado=datos,
            metadatos=meta,
        )
        log.info("Job %s listo (%s, %d bytes)", job_id, engine, len(datos))
    except Exception as e:  # noqa: BLE001
        log.exception("Fallo en el job %s", job_id)
        _actualizar(job_id, status="error", progress=0, message="No se pudo crear la voz", error=str(e)[:500])


def _hilo_worker() -> None:
    log.info("Worker de voces iniciado")
    while True:
        try:
            job_id = _cola.get(timeout=5)
        except queue.Empty:
            _limpiar_caducados()
            continue
        try:
            _procesar(job_id)
        finally:
            _cola.task_done()


_worker_iniciado = False
_worker_lock = threading.Lock()


def _asegurar_worker() -> None:
    global _worker_iniciado
    with _worker_lock:
        if not _worker_iniciado:
            threading.Thread(target=_hilo_worker, name="worker-voces", daemon=True).start()
            _worker_iniciado = True


app = FastAPI(title="Nexo · Creación de voces", version="0.1.0")


def _comprobar_api_key(x_api_key: str | None) -> None:
    esperada = os.environ.get("NEXO_API_KEY", "")
    if esperada and x_api_key != esperada:
        raise HTTPException(status_code=401, detail="API key incorrecta o ausente")


def _validar_wav(datos: bytes) -> tuple[float, int, int]:
    if len(datos) > MAX_WAV_BYTES:
        raise HTTPException(status_code=413, detail="El WAV supera el tamaño máximo permitido")
    if len(datos) < 44 or datos[:4] != b"RIFF" or datos[8:12] != b"WAVE":
        raise HTTPException(status_code=400, detail="El archivo no es un WAV válido")
    try:
        with wave.open(io.BytesIO(datos), "rb") as w:
            canales = w.getnchannels()
            ancho = w.getsampwidth()
            sr = w.getframerate()
            frames = w.getnframes()
    except Exception as e:  # noqa: BLE001
        raise HTTPException(status_code=400, detail=f"WAV ilegible: {e}") from e
    if canales not in (1, 2):
        raise HTTPException(status_code=400, detail="Solo se admite WAV mono o estéreo")
    if ancho != 2:
        raise HTTPException(status_code=400, detail="Solo se admite WAV PCM de 16 bits")
    if not (8000 <= sr <= 48000):
        raise HTTPException(status_code=400, detail="Frecuencia de muestreo no soportada (8–48 kHz)")
    duracion = frames / float(sr)
    if duracion < MIN_DURACION_S:
        raise HTTPException(status_code=400, detail="La muestra es demasiado corta (mínimo 0,5 s)")
    if duracion > MAX_DURACION_S:
        raise HTTPException(status_code=400, detail=f"La muestra es demasiado larga (máximo {int(MAX_DURACION_S)} s)")
    return duracion, sr, canales


@app.get("/")
def raiz() -> dict[str, Any]:
    return {
        "servicio": "Nexo · creación de voces",
        "version": "0.1.0",
        "endpoints": ["POST /v1/voices", "GET /v1/voices/{job_id}", "GET /v1/voices/{job_id}/result", "GET /health"],
    }


@app.get("/health")
def health() -> dict[str, Any]:
    return {
        "ok": True,
        "engines": {
            "pocket": {
                "disponible": pocket.disponible(),
                "idiomas": list(pocket.IDIOMAS_SOPORTADOS),
            },
            "supertonic": {
                "disponible": supertonic.disponible(),
                "idiomas": list(supertonic.IDIOMAS_SOPORTADOS),
            },
            "fake": os.environ.get("NEXO_FAKE_ENGINES") == "1",
        },
    }


@app.post("/v1/voices", status_code=202)
async def crear_voz(
    engine: str = Form(...),
    lang: str = Form("es"),
    name: str = Form(""),
    transcript: str = Form(""),
    consent: bool = Form(False),
    wav: UploadFile = File(...),
    x_api_key: str | None = Header(default=None),
) -> JSONResponse:
    _comprobar_api_key(x_api_key)
    _asegurar_worker()
    engine = engine.strip().lower()
    lang = lang.strip().lower() or "es"
    if engine not in MOTORES:
        raise HTTPException(status_code=400, detail=f"Motor desconocido: {engine}")
    if lang not in IDIOMAS[engine]:
        raise HTTPException(status_code=400, detail=f"Idioma no soportado por {engine}: {lang}")
    if not consent:
        raise HTTPException(status_code=400, detail="Se requiere consentimiento explícito (consent=true)")
    if not os.environ.get("NEXO_FAKE_ENGINES") == "1":
        if engine == "pocket" and not pocket.disponible():
            raise HTTPException(status_code=503, detail="PocketTTS no está disponible en el servidor")
        if engine == "supertonic" and not supertonic.disponible():
            raise HTTPException(status_code=503, detail="Supertonic no está disponible en el servidor")

    datos = await wav.read(MAX_WAV_BYTES + 1)
    if not datos:
        raise HTTPException(status_code=400, detail="Falta el archivo WAV")
    _validar_wav(datos)
    if engine == "supertonic" and len(transcript) > 500:
        raise HTTPException(status_code=400, detail="La transcripción es demasiado larga (máx. 500 caracteres)")
    if len(name) > 80:
        raise HTTPException(status_code=400, detail="El nombre es demasiado largo (máx. 80 caracteres)")

    job_id = uuid.uuid4().hex[:16]
    trabajo = Trabajo(
        id=job_id,
        engine=engine,
        lang=lang,
        nombre=name.strip(),
        transcript=transcript.strip(),
        wav_datos=datos,
    )
    with _lock:
        _trabajos[job_id] = trabajo
    _cola.put(job_id)
    log.info("Job %s encolado: engine=%s lang=%s", job_id, engine, lang)
    return JSONResponse(status_code=202, content=trabajo.publico())


@app.get("/v1/voices/{job_id}")
def estado_voz(job_id: str, x_api_key: str | None = Header(default=None)) -> dict[str, Any]:
    _comprobar_api_key(x_api_key)
    with _lock:
        t = _trabajos.get(job_id)
        if t is None:
            raise HTTPException(status_code=404, detail="Trabajo no encontrado o caducado")
        return t.publico()


@app.get("/v1/voices/{job_id}/result")
def resultado_voz(job_id: str, x_api_key: str | None = Header(default=None)) -> Response:
    _comprobar_api_key(x_api_key)
    with _lock:
        t = _trabajos.get(job_id)
        if t is None:
            raise HTTPException(status_code=404, detail="Trabajo no encontrado o caducado")
        if t.status != "done" or t.resultado is None:
            if t.status == "error":
                raise HTTPException(status_code=409, detail=t.error or "El trabajo falló")
            raise HTTPException(status_code=409, detail="El resultado aún no está listo")
        datos = t.resultado
        cabeceras = {
            "X-Nexo-Voice-Id": t.voice_id,
            "X-Nexo-Engine": t.engine,
            "X-Nexo-Format": t.formato,
            "X-Nexo-Filename": t.filename,
        }
    return Response(content=datos, media_type="application/octet-stream", headers=cabeceras)


@app.on_event("startup")
def _arranque() -> None:
    _asegurar_worker()
