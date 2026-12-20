"""Worker de PocketTTS: WAV de referencia -> PKTV (voices/<id>.bin para MediaPipe).

Usa el binario oficial `pocket-tts` (Rust, CPU) o el comando configurado en
`POCKET_TTS_BIN`. El modelo (gated de Kyutai) se descarga con `HF_TOKEN`.
"""

from __future__ import annotations

import os
import shutil
import subprocess
from pathlib import Path

from converters.safetensors_to_pktv import convertir_archivo

# Idioma de la app -> nombre de modelo de PocketTTS.
MODELOS_POR_IDIOMA = {
    "es": "spanish",
    "en": "english_2026-10",
    "fr": "french",
    "de": "german",
    "pt": "portuguese",
    "it": "italian",
    "nl": "dutch",
}

IDIOMAS_SOPORTADOS = tuple(MODELOS_POR_IDIOMA.keys())
_TIMEOUT_S = int(os.environ.get("POCKET_TIMEOUT_S", "600"))


def binario() -> str:
    return os.environ.get("POCKET_TTS_BIN", "pocket-tts")


def disponible() -> bool:
    return shutil.which(binario()) is not None


def clonar(
    wav: Path,
    lang: str,
    dir_trabajo: Path,
    progreso,
) -> tuple[bytes, dict]:
    """Convierte el WAV en PKTV. Devuelve (bytes_pktv, metadatos)."""
    modelo_idioma = MODELOS_POR_IDIOMA.get(lang)
    if modelo_idioma is None:
        raise ValueError(f"Idioma no soportado por PocketTTS: {lang}")

    exe = binario()
    if shutil.which(exe) is None:
        raise RuntimeError(f"No se encontró el binario de PocketTTS: {exe}")

    safetensors = dir_trabajo / "voz.safetensors"
    salida = dir_trabajo / "voz.bin"

    progreso(15, "Encodificando la muestra con PocketTTS…")
    cmd = [
        exe,
        "export-voice",
        "--language",
        modelo_idioma,
        "--quiet",
        str(wav),
        str(safetensors),
    ]
    entorno = os.environ.copy()
    res = subprocess.run(
        cmd,
        env=entorno,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        timeout=_TIMEOUT_S,
        check=False,
    )
    if res.returncode != 0:
        detalle = (res.stderr or res.stdout or "").strip().splitlines()
        ultimo = detalle[-1] if detalle else f"código {res.returncode}"
        raise RuntimeError(f"pocket-tts export-voice falló: {ultimo[:300]}")
    if not safetensors.is_file() or safetensors.stat().st_size == 0:
        raise RuntimeError("pocket-tts no generó el safetensors de voz")

    progreso(75, "Convirtiendo la voz a PKTV…")
    convertir_archivo(safetensors, salida)
    datos = salida.read_bytes()
    return datos, {
        "format": "pktv",
        "filename": "voz.bin",
        "engine_model": modelo_idioma,
    }
