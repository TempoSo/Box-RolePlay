"""Convierte un estilo JSON de Supertonic 3 en un `voice.bin` de una sola voz.

Formato `voice.bin` de sherpa-onnx (verificado con el voice.bin oficial de
Supertonic 3, 517.168 B = 10 voces):

    6 × int64 little-endian: dims de style_ttl (3) + dims de style_dp (3)
    float32 little-endian:   style_ttl aplanado en orden C
    float32 little-endian:   style_dp aplanado en orden C

Los presets traen dims (10,50,256,10,8,16). Un JSON de una voz clonada trae
style_ttl [1,50,256] y style_dp [1,8,16], por lo que el resultado es
(1,50,256,1,8,16) + 51.200 B + 512 B = 51.760 B.
"""

from __future__ import annotations

import json
import math
import struct
import sys
from pathlib import Path
from typing import Any

import numpy as np


def _aplanar(dato: Any) -> list[float]:
    """Aplana listas anidadas (o una lista plana) a float."""
    if isinstance(dato, (int, float)):
        return [float(dato)]
    if isinstance(dato, list):
        salida: list[float] = []
        for x in dato:
            salida.extend(_aplanar(x))
        return salida
    raise ValueError(f"Tipo inesperado en data: {type(dato).__name__}")


def _validar_bloque(estilo: dict, nombre: str) -> tuple[list[int], list[float]]:
    bloque = estilo.get(nombre)
    if not isinstance(bloque, dict):
        raise ValueError(f"Falta el bloque '{nombre}'")
    dims = bloque.get("dims")
    if not isinstance(dims, list) or len(dims) != 3 or not all(isinstance(d, int) and d > 0 for d in dims):
        raise ValueError(f"dims inválidos en '{nombre}': {dims!r}")
    tipo = bloque.get("type")
    if tipo not in (None, "float32"):
        raise ValueError(f"Tipo no soportado en '{nombre}': {tipo!r}")
    datos = _aplanar(bloque.get("data"))
    esperado = math.prod(dims)
    if len(datos) != esperado:
        raise ValueError(f"'{nombre}': {len(datos)} valores != dims {dims} ({esperado})")
    if not all(math.isfinite(v) for v in datos):
        raise ValueError(f"'{nombre}' contiene valores no finitos")
    return dims, datos


def estilo_json_a_voice_bin(datos_json: bytes | str) -> bytes:
    """Devuelve un voice.bin de una sola voz a partir del JSON de estilo."""
    if isinstance(datos_json, bytes):
        datos_json = datos_json.decode("utf-8")
    estilo = json.loads(datos_json)
    if not isinstance(estilo, dict):
        raise ValueError("El JSON de estilo debe ser un objeto")
    dims_ttl, vals_ttl = _validar_bloque(estilo, "style_ttl")
    dims_dp, vals_dp = _validar_bloque(estilo, "style_dp")

    cabecera = struct.pack("<6q", *dims_ttl, *dims_dp)
    ttl = np.asarray(vals_ttl, dtype="<f4").tobytes()
    dp = np.asarray(vals_dp, dtype="<f4").tobytes()
    return cabecera + ttl + dp


def convertir_archivo(entrada: Path, salida: Path) -> int:
    voice_bin = estilo_json_a_voice_bin(entrada.read_bytes())
    salida.parent.mkdir(parents=True, exist_ok=True)
    salida.write_bytes(voice_bin)
    return len(voice_bin)


def main(argv: list[str]) -> int:
    if len(argv) != 3:
        print("Uso: supertonic_style_to_voice_bin.py <estilo.json> <salida.bin>", file=sys.stderr)
        return 2
    n = convertir_archivo(Path(argv[1]), Path(argv[2]))
    print(f"voice.bin escrito: {argv[2]} ({n} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
