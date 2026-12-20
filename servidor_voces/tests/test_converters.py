import json
import struct

import numpy as np
import pytest

from converters.safetensors_to_pktv import safetensors_a_pktv
from converters.supertonic_style_to_voice_bin import estilo_json_a_voice_bin


def _safetensors_sintetico(t_frames=2, cabezas=2, dim=3, capas=6):
    """Construye un .safetensors mínimo con capas [2,1,T,H,D] F32."""
    datos = bytearray()
    header = {}
    for capa in range(capas):
        arr = (np.arange(2 * t_frames * cabezas * dim, dtype="<f4") + capa * 100.0)
        raw = arr.tobytes()
        header[f"transformer.layers.{capa}.self_attn/cache"] = {
            "dtype": "F32",
            "shape": [2, 1, t_frames, cabezas, dim],
            "data_offsets": [len(datos), len(datos) + len(raw)],
        }
        datos += raw
    cab = json.dumps(header).encode("utf-8")
    return struct.pack("<Q", len(cab)) + cab + bytes(datos)


def test_pktv_cabecera_y_longitud():
    st = _safetensors_sintetico(t_frames=2, cabezas=2, dim=3, capas=6)
    pktv = safetensors_a_pktv(st)
    assert pktv[:4] == b"PKTV"
    assert struct.unpack_from("<I", pktv, 4)[0] == 2
    # 6 capas * [2,1,2,2,3] valores * 2 bytes por bf16
    assert len(pktv) == 8 + 6 * 2 * 1 * 2 * 2 * 3 * 2


def test_pktv_bf16_redondeo_al_par():
    # Un valor conocido: 1.0 en f32 -> 0x3f80 en bf16.
    datos = bytearray()
    header = {}
    for capa in range(6):
        arr = np.array([1.0, -2.0] * 6, dtype="<f4")  # 2*1*1*2*3 = 12
        raw = arr.tobytes()
        header[f"transformer.layers.{capa}.self_attn/cache"] = {
            "dtype": "F32",
            "shape": [2, 1, 1, 2, 3],
            "data_offsets": [len(datos), len(datos) + len(raw)],
        }
        datos += raw
    cab = json.dumps(header).encode("utf-8")
    st = struct.pack("<Q", len(cab)) + cab + bytes(datos)
    pktv = safetensors_a_pktv(st)
    bf16 = pktv[8:]
    assert len(bf16) == 6 * 12 * 2
    # 1.0 -> 0x3f80, -2.0 -> 0xc000 en little endian
    assert bf16[0:2] == b"\x80\x3f"
    assert bf16[2:4] == b"\x00\xc0"


def test_pktv_sin_capas_falla():
    cab = json.dumps({"otra": {"dtype": "F32", "shape": [1], "data_offsets": [0, 4]}}).encode()
    st = struct.pack("<Q", len(cab)) + cab + b"\0" * 4
    with pytest.raises(ValueError):
        safetensors_a_pktv(st)


def test_supertonic_json_a_voice_bin():
    ttl = [1.0, -2.5, 3.25, 0.0, 0.5, 4.0, -1.0, 2.0]  # 1x2x4
    dp = [0.25, -0.75, 1.5, 2.5, -3.0, 0.0, 1.0, -1.5]  # 1x2x4
    estilo = {
        "style_ttl": {"data": [[ttl[0:4], ttl[4:8]]], "dims": [1, 2, 4], "type": "float32"},
        "style_dp": {"data": [[dp[0:4], dp[4:8]]], "dims": [1, 2, 4], "type": "float32"},
    }
    binario = estilo_json_a_voice_bin(json.dumps(estilo))
    assert len(binario) == 48 + 8 * 4 + 8 * 4
    dims = struct.unpack_from("<6q", binario, 0)
    assert dims == (1, 2, 4, 1, 2, 4)
    vals_ttl = np.frombuffer(binario, dtype="<f4", count=8, offset=48)
    vals_dp = np.frombuffer(binario, dtype="<f4", count=8, offset=48 + 32)
    assert np.allclose(vals_ttl, ttl)
    assert np.allclose(vals_dp, dp)


def test_supertonic_json_invalido():
    estilo = {"style_ttl": {"data": [1.0], "dims": [1, 2, 4]}, "style_dp": {"data": [0.0] * 8, "dims": [1, 2, 4]}}
    with pytest.raises(ValueError):
        estilo_json_a_voice_bin(json.dumps(estilo))
