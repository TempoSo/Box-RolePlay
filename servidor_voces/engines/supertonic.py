"""Worker de Supertonic 3: WAV de referencia -> voice.bin de una sola voz.

Usa el clonador Rust `supertonic3-tts` (MIT), que corre en CPU y guarda un
estilo JSON (style_ttl + style_dp); después se convierte a `voice.bin` para
sherpa-onnx. En CPU es lento (minutos): los argumentos se pueden ajustar con
`SUPERTONIC_CLONE_ARGS`.
"""

from __future__ import annotations

import os
import shlex
import shutil
import subprocess
from pathlib import Path

from converters.supertonic_style_to_voice_bin import estilo_json_a_voice_bin

_DIR_MODELO_DEFECTO = "/opt/supertonic3-model"
_TIMEOUT_S = int(os.environ.get("SUPERTONIC_TIMEOUT_S", "3600"))

# Códigos de idioma de la app que entiende Supertonic 3 ("na" = automático).
IDIOMAS_SOPORTADOS = (
    "es", "en", "fr", "de", "it", "pt", "nl", "ru", "uk", "pl", "cs", "ro", "hu",
    "bg", "el", "tr", "ar", "he", "hi", "ta", "te", "kn", "ml", "mr", "gu", "pa",
    "bn", "ur", "ko", "ja", "zh",
)


def binario() -> str:
    return os.environ.get("SUPERTONIC_BIN", "supertonic3-tts")


def dir_modelo() -> str:
    return os.environ.get("SUPERTONIC_MODEL_DIR", _DIR_MODELO_DEFECTO)


def args_extra() -> list[str]:
    # En CPU, 200 iteraciones ~25 min en 2 núcleos. 60 + calidad 5 reduce el tiempo.
    return shlex.split(os.environ.get("SUPERTONIC_CLONE_ARGS", "--iters 60 --voice-quality 5"))


def disponible() -> bool:
    if shutil.which(binario()) is None:
        return False
    raiz = Path(dir_modelo())
    return (raiz / "onnx" / "text_encoder.onnx").is_file()


def clonar(
    wav: Path,
    lang: str,
    transcript: str,
    dir_trabajo: Path,
    progreso,
) -> tuple[bytes, dict]:
    """Clona la muestra y devuelve (bytes_voice_bin, metadatos)."""
    if lang not in IDIOMAS_SOPORTADOS:
        raise ValueError(f"Idioma no soportado por Supertonic 3: {lang}")
    exe = binario()
    if shutil.which(exe) is None:
        raise RuntimeError(f"No se encontró el binario de Supertonic: {exe}")
    raiz = Path(dir_modelo())
    if not (raiz / "onnx" / "text_encoder.onnx").is_file():
        raise RuntimeError(f"Falta el modelo de Supertonic 3 en {raiz}")

    salida_json = dir_trabajo / "estilo.json"
    progreso(10, "Clonando la voz con Supertonic 3 (puede tardar varios minutos)…")
    cmd = [
        exe,
        "clone",
        "--root-models-path",
        str(raiz),
        "--device",
        "cpu",
        "--reference",
        str(wav),
        "--output",
        str(salida_json),
        "--language",
        lang,
        *args_extra(),
    ]
    texto = transcript.strip()
    if texto:
        cmd += ["--ref-text", texto]

    res = subprocess.run(
        cmd,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        timeout=_TIMEOUT_S,
        check=False,
    )
    if res.returncode != 0:
        detalle = (res.stderr or res.stdout or "").strip().splitlines()
        ultimo = detalle[-1] if detalle else f"código {res.returncode}"
        raise RuntimeError(f"supertonic3-tts clone falló: {ultimo[:300]}")
    if not salida_json.is_file() or salida_json.stat().st_size == 0:
        raise RuntimeError("supertonic3-tts no generó el JSON de estilo")

    progreso(90, "Convirtiendo el estilo a voice.bin…")
    datos = estilo_json_a_voice_bin(salida_json.read_bytes())
    return datos, {
        "format": "supertonic_voice_bin",
        "filename": "voz.bin",
        "engine_model": "supertonic3",
        "transcript": bool(texto),
    }
