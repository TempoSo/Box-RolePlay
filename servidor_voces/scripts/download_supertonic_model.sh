#!/usr/bin/env sh
# Descarga el modelo Supertonic 3 (ONNX + estilos, ~401 MB), su LICENSE y el
# speaker_encoder.onnx (3D-Speaker Apache-2.0, ~26 MB) para el clonado.
# Basado en scripts/download-model.sh de DavidValin/supertonic3-tts.
set -eu

DEST="${1:-/opt/supertonic3-model}"
BASE="https://huggingface.co/Supertone/supertonic-3/resolve/main"

FILES="
LICENSE
onnx/duration_predictor.onnx
onnx/text_encoder.onnx
onnx/tts.json
onnx/unicode_indexer.json
onnx/vector_estimator.onnx
onnx/vocoder.onnx
voice_styles/F1.json
voice_styles/F2.json
voice_styles/F3.json
voice_styles/F4.json
voice_styles/F5.json
voice_styles/M1.json
voice_styles/M2.json
voice_styles/M3.json
voice_styles/M4.json
voice_styles/M5.json
"

mkdir -p "$DEST/onnx" "$DEST/voice_styles"
for f in $FILES; do
  if [ -s "$DEST/$f" ]; then
    echo "existe   $f"
    continue
  fi
  echo "descarga $f"
  curl -fsSL --retry 5 -o "$DEST/$f" "$BASE/$f"
done

SPEAKER_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_eres2net_sv_en_voxceleb_16k.onnx"
if [ ! -s "$DEST/speaker_encoder.onnx" ]; then
  echo "descarga speaker_encoder.onnx"
  curl -fsSL --retry 5 -o "$DEST/speaker_encoder.onnx" "$SPEAKER_URL"
fi

echo "Modelo Supertonic 3 listo en $DEST"
