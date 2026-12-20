# Backend de creación de voces de Nexo (Space Docker CPU)
# Sintaxis: docker build -t nexo-voces ./servidor_voces

# ---- Etapa 1: compilar el clonador Rust de Supertonic 3 ----
FROM rust:1.85-bookworm AS supertonic-build

RUN apt-get update \
 && apt-get install -y --no-install-recommends pkg-config libssl-dev ca-certificates \
 && rm -rf /var/lib/apt/lists/*

RUN cargo install supertonic3-tts --locked --root /opt/supertonic \
 && if [ ! -x /opt/supertonic/bin/supertonic3-tts ]; then \
      ln -s /opt/supertonic/bin/main /opt/supertonic/bin/supertonic3-tts; \
    fi

# ---- Etapa 2: imagen final (Python + binarios + modelos públicos) ----
FROM python:3.12-slim

RUN apt-get update \
 && apt-get install -y --no-install-recommends ca-certificates curl libgomp1 libssl3 \
 && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# Binario Rust oficial de PocketTTS (CPU, sin Python/PyTorch).
ARG POCKET_TTS_RELEASE=v4.0.1
ARG POCKET_TTS_VERSION=3.3.0
RUN curl -fsSL -o /tmp/pocket-tts.tar.gz \
      "https://github.com/kyutai-labs/pocket-tts/releases/download/${POCKET_TTS_RELEASE}/pocket-tts-${POCKET_TTS_VERSION}-x86_64-unknown-linux-gnu.tar.gz" \
 && tar -xzf /tmp/pocket-tts.tar.gz -C /opt \
 && BIN="$(find /opt -maxdepth 4 -type f -name pocket-tts | head -n 1)" \
 && test -n "$BIN" \
 && ln -sf "$BIN" /usr/local/bin/pocket-tts \
 && rm /tmp/pocket-tts.tar.gz

# Binario de Supertonic 3 y modelo público (ONNX + estilos + speaker encoder).
COPY --from=supertonic-build /opt/supertonic/bin/main /usr/local/bin/supertonic3-tts
RUN chmod +x /usr/local/bin/supertonic3-tts

COPY scripts/download_supertonic_model.sh /tmp/download_supertonic_model.sh
RUN sh /tmp/download_supertonic_model.sh /opt/supertonic3-model

COPY app.py ./
COPY engines ./engines
COPY converters ./converters

ENV SUPERTONIC_MODEL_DIR=/opt/supertonic3-model \
    SUPERTONIC_CLONE_ARGS="--iters 60 --voice-quality 5" \
    HF_HOME=/data/hf \
    PORT=7860

# HF Spaces usa el puerto 7860 por defecto.
EXPOSE 7860
CMD ["sh", "-c", "uvicorn app:app --host 0.0.0.0 --port ${PORT:-7860}"]
