"""Conversión de un estado de voz de Kyutai PocketTTS (.safetensors) a PKTV.

Formato verificado byte a byte contra el bundle oficial español de MediaPipe
(`pocket_tts_es_int8.litertlm`, secciones `lola` y `alba`):

    "PKTV"                 (4 bytes)
    T                      uint32 little-endian (nº de frames del prompt)
    T × frames             bfloat16 (redondeo al par) de las cachés KV de las
                           6 capas, concatenadas en orden de capa. Cada capa es
                           el tensor `transformer.layers.N.self_attn/cache`
                           de forma [2, 1, T, 16, 64] en float32, aplanado en
                           orden C (K, V, T, cabezas, dim).

Tamaño = 8 + T × 6 × 2 × 16 × 64 × 2 = 8 + T × 24.576 bytes.
"""

from __future__ import annotations

import json
import re
import struct
import sys
from pathlib import Path

import numpy as np

_CACHE_KEY = re.compile(r"^transformer\.layers\.(\d+)\.self_attn/cache$")


def _leer_safetensors(datos: bytes) -> tuple[dict, bytes, int]:
    if len(datos) < 8:
        raise ValueError("safetensors demasiado corto")
    header_len = struct.unpack_from("<Q", datos, 0)[0]
    if header_len > 64 * 1024 * 1024:
        raise ValueError("cabecera safetensors inválida")
    cabecera = json.loads(datos[8 : 8 + header_len].decode("utf-8"))
    return cabecera, datos, 8 + header_len


def _a_bf16_rne(f32: np.ndarray) -> bytes:
    """Convierte float32 a bfloat16 con redondeo al par y devuelve los bytes LE."""
    a = np.ascontiguousarray(f32, dtype="<f4").reshape(-1)
    bits = a.view("<u4").astype(np.uint64)
    # NaN / Inf se mantienen
    exp = bits & 0x7F800000
    mant = bits & 0x007FFFFF
    es_especial = (exp == 0x7F800000) & (mant != 0)
    redondeo = ((bits + 0x7FFF + ((bits >> 16) & 1)) >> 16) & 0xFFFF
    redondeo = redondeo | np.where(es_especial, 0x0040, 0).astype(np.uint64)
    return redondeo.astype("<u2").tobytes()


def safetensors_a_pktv(datos: bytes) -> bytes:
    """Devuelve los bytes PKTV a partir del contenido de un .safetensors de voz."""
    cabecera, todos, base = _leer_safetensors(datos)

    capas: list[tuple[int, dict]] = []
    for clave, info in cabecera.items():
        m = _CACHE_KEY.match(clave)
        if m:
            capas.append((int(m.group(1)), info))
    if not capas:
        raise ValueError("No se encontró transformer.layers.N.self_attn/cache en el safetensors")
    capas.sort(key=lambda x: x[0])

    indices = [i for i, _ in capas]
    if indices != list(range(len(capas))):
        raise ValueError(f"Capas no consecutivas: {indices}")

    t_frames: int | None = None
    salida = bytearray()
    for _, info in capas:
        if info.get("dtype") != "F32":
            raise ValueError(f"Se esperaba F32 en la caché, llega {info.get('dtype')}")
        forma = info.get("shape")
        if not isinstance(forma, list) or len(forma) != 5:
            raise ValueError(f"Forma inesperada de la caché: {forma}")
        k_v, lote, t, cabezas, dim = forma
        if k_v != 2 or lote != 1:
            raise ValueError(f"Forma inesperada de la caché: {forma} (se esperaba [2,1,T,H,D])")
        if t_frames is None:
            t_frames = int(t)
        elif int(t) != t_frames:
            raise ValueError("Las capas tienen distinto número de frames T")
        ini, fin = info["data_offsets"]
        esperado = int(np.prod(forma)) * 4
        if fin - ini != esperado:
            raise ValueError(f"Tamaño de datos inconsistente en la capa: {fin - ini} != {esperado}")
        arr = np.frombuffer(todos, dtype="<f4", count=int(np.prod(forma)), offset=base + ini)
        salida += _a_bf16_rne(arr.reshape(2, 1, t, cabezas, dim))

    assert t_frames is not None
    return b"PKTV" + struct.pack("<I", t_frames) + bytes(salida)


def convertir_archivo(entrada: Path, salida: Path) -> int:
    pktv = safetensors_a_pktv(entrada.read_bytes())
    salida.parent.mkdir(parents=True, exist_ok=True)
    salida.write_bytes(pktv)
    return len(pktv)


def main(argv: list[str]) -> int:
    if len(argv) != 3:
        print("Uso: safetensors_to_pktv.py <voz.safetensors> <salida.bin>", file=sys.stderr)
        return 2
    n = convertir_archivo(Path(argv[1]), Path(argv[2]))
    print(f"PKTV escrito: {argv[2]} ({n} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
