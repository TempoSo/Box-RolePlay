#!/usr/bin/env python3
"""Ojos para el movil por ADB: captura, OCR con cajas y tap por texto.

Copia aislada de Nexo (herramienta del agente, no de la app). Se puede modificar aqui sin tocar
las herramientas de otros proyectos.

Equivalente Linux de tools/ocr.ps1 + tools/colorhist.ps1 + tools/adbserial.ps1.
Solo stdlib. Tesseract vive en ~/.local/opt/tesseract (extraido del RPM, sin root) por defecto;
se puede cambiar con TESSERACT_HOME o usando un tesseract del PATH.

Uso:
  ./tools/eyes.py shot [ruta]              captura la pantalla
  ./tools/eyes.py ocr <png>                lista palabras con caja y confianza
  ./tools/eyes.py find <png> "ABRIR DECKS" caja de la frase (sin tildes/mayusculas)
  ./tools/eyes.py findall <png> "TEXTO"    todas las cajas que casan
  ./tools/eyes.py tap <png> "ABRIR DECKS"  toca el centro de la frase
  ./tools/eyes.py wait "BIBLIOTECA"        captura en bucle hasta que aparezca
  ./tools/eyes.py hist <png> [x y w h]     colores dominantes de una zona
  ./tools/eyes.py ui                       jerarquia uiautomator con cajas
  ./tools/eyes.py uitap "SALIDA MONO"      toca un nodo por texto o desc
  ./tools/eyes.py uiwait "AJUSTES"         espera a que el nodo exista
  ./tools/eyes.py devices

Variables: ANDROID_SERIAL fuerza el serial; ANDROID_HOME busca adb.
"""

import os
import re
import shutil
import subprocess
import sys
import time
import unicodedata

HOME = os.path.expanduser("~")
TESS_HOME = os.environ.get("TESSERACT_HOME", os.path.join(HOME, ".local/opt/tesseract"))
TESS = os.path.join(TESS_HOME, "usr/bin/tesseract")
TESSDATA = os.path.join(TESS_HOME, "usr/share/tesseract/tessdata")
TESSLIBS = os.path.join(TESS_HOME, "usr/lib64")
if not os.path.exists(TESS):
    found = shutil.which("tesseract")
    if found:
        TESS = found
        TESSDATA = os.environ.get("TESSDATA_PREFIX", "/usr/share/tesseract-ocr/5/tessdata")
        TESSLIBS = ""


def adb_path():
    for base in (os.environ.get("ANDROID_HOME"), os.path.join(HOME, "Android/Sdk")):
        if base and os.path.exists(os.path.join(base, "platform-tools/adb")):
            return os.path.join(base, "platform-tools/adb")
    return "adb"


def serial():
    forced = os.environ.get("ANDROID_SERIAL")
    if forced:
        return forced
    out = subprocess.run([adb_path(), "devices"], capture_output=True, text=True).stdout
    for line in out.splitlines()[1:]:
        parts = line.split()
        if len(parts) >= 2 and parts[1] == "device":
            return parts[0]
    sys.exit("sin dispositivo ADB (activa Depuracion inalambrica o enchufa el cable)")


def adb(*args, capture=False):
    cmd = [adb_path(), "-s", serial(), *args]
    if capture:
        return subprocess.run(cmd, capture_output=True).stdout
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL)


def shot(path=None):
    path = path or os.path.join("/tmp/opencode", "nmx-%s.png" % time.strftime("%H%M%S"))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    data = adb("exec-out", "screencap", "-p", capture=True)
    if not data.startswith(b"\x89PNG"):
        sys.exit("captura vacia o error de adb")
    with open(path, "wb") as fh:
        fh.write(data)
    print(path)
    return path


def norm(text):
    text = unicodedata.normalize("NFD", text)
    text = "".join(c for c in text if unicodedata.category(c) != "Mn")
    return re.sub(r"[^a-z0-9]+", " ", text.lower()).strip()


def tsv(path):
    env = dict(os.environ, TESSDATA_PREFIX=TESSDATA, LD_LIBRARY_PATH=TESSLIBS)
    out = subprocess.run(
        [TESS, path, "stdout", "-l", "spa+eng", "--psm", "11", "-c", "tessedit_create_tsv=1"],
        capture_output=True, text=True, env=env,
    )
    words = []
    for line in out.stdout.splitlines()[1:]:
        f = line.split("\t")
        if len(f) < 12 or f[0] != "5":
            continue
        text = f[11].strip()
        if not text:
            continue
        try:
            conf = float(f[10])
        except ValueError:
            conf = -1.0
        if conf < 30:
            continue
        words.append({
            "text": text,
            "x": int(f[6]), "y": int(f[7]),
            "w": int(f[8]), "h": int(f[9]),
            "conf": conf,
        })
    words.sort(key=lambda w: (w["y"] // 24, w["x"]))
    return words


def find(words, phrase, y0=None, y1=None):
    """Devuelve la caja de la secuencia de palabras que mejor casa con phrase."""
    matches = find_all(words, phrase, y0, y1)
    return matches[0] if matches else None


def find_all(words, phrase, miny=None, maxy=None):
    target = norm(phrase).split()
    if not target:
        return []
    found = []
    for i in range(len(words)):
        j = 0
        k = i
        while k < len(words) and j < len(target):
            got = norm(words[k]["text"])
            if got == target[j] or (len(got) > 2 and got.startswith(target[j])):
                j += 1
            k += 1
        if j < len(target):
            continue
        chunk = words[i:k]
        # no mezclar palabras de lineas muy distintas
        if max(w["y"] for w in chunk) - min(w["y"] for w in chunk) > 64:
            continue
        bx = min(w["x"] for w in chunk)
        by = min(w["y"] for w in chunk)
        bw = max(w["x"] + w["w"] for w in chunk) - bx
        bh = max(w["y"] + w["h"] for w in chunk) - by
        cy = by + bh // 2
        if miny is not None and not (miny <= cy <= maxy):
            continue
        matched = [norm(w["text"]) for w in chunk]
        exact = sum(1 for a, b in zip(matched, target) if a == b)
        score = (exact, j, -abs(len(chunk) - len(target)),
                 sum(w["conf"] for w in chunk))
        found.append((score, {"x": bx, "y": by, "w": bw, "h": bh,
                              "text": " ".join(w["text"] for w in chunk)}))
    found.sort(key=lambda m: m[0], reverse=True)
    return [box for _, box in found]


def ocr(path):
    words = tsv(path)
    for w in words:
        print("%4d,%4d %4dx%3d %3.0f | %s" % (w["x"], w["y"], w["w"], w["h"], w["conf"], w["text"]))
    return words


def hist(path, box=None):
    args = ["magick", path]
    if box:
        x, y, w, h = box
        args += ["-crop", "%dx%d+%d+%d" % (w, h, x, y), "+repage"]
    args += ["-colors", "8", "-format", "%c", "histogram:info:-"]
    out = subprocess.run(args, capture_output=True, text=True)
    if out.returncode != 0:
        sys.exit("hace falta ImageMagick (magick)")
    for line in out.stdout.splitlines():
        m = re.search(r"(\d+):.*#([0-9A-Fa-f]{6})", line)
        if m:
            print("#%s %s px" % (m.group(2).upper(), m.group(1)))


def wait(phrase, timeout=20, interval=1.5):
    end = time.time() + timeout
    while time.time() < end:
        words = tsv(shot())
        box = find(words, phrase)
        if box:
            print(box["text"])
            return box
        time.sleep(interval)
    sys.exit("no aparecio %r en %ss" % (phrase, timeout))


def uia():
    """Vuelca la jerarquia de vistas y devuelve nodos con texto/desc y centro."""
    adb("shell", "uiautomator", "dump", "--compressed", "/sdcard/ui.xml")
    xml = adb("pull", "/sdcard/ui.xml", "/tmp/opencode/ui.xml", capture=True)
    import xml.etree.ElementTree as ET
    root = ET.parse("/tmp/opencode/ui.xml").getroot()
    nodes = []
    for node in root.iter("node"):
        text = (node.get("text") or "").strip()
        desc = (node.get("content-desc") or "").strip()
        if not text and not desc:
            continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds") or "")
        if not m:
            continue
        x0, y0, x1, y1 = (int(v) for v in m.groups())
        nodes.append({
            "text": text, "desc": desc,
            "class": (node.get("class") or "").split(".")[-1],
            "click": node.get("clickable") == "true",
            "x": (x0 + x1) // 2, "y": (y0 + y1) // 2,
            "bounds": (x0, y0, x1, y1),
        })
    return nodes


def ui_match(nodes, phrase):
    target = norm(phrase)
    hits = [n for n in nodes if target in norm(n["text"]) or target in norm(n["desc"])]
    hits.sort(key=lambda n: (not n["click"], len(n["text"] or n["desc"])))
    return hits


def ui_list():
    for n in uia():
        label = n["text"] or n["desc"]
        print("%4d,%4d %-12s %-4s | %s" % (n["x"], n["y"], n["class"],
                                           "TAP" if n["click"] else "-", label))


def ui_tap(phrase, nth=0):
    hits = ui_match(uia(), phrase)
    if len(hits) <= nth:
        sys.exit("no encontrado en la jerarquia: %r" % phrase)
    n = hits[nth]
    adb("shell", "input", "tap", str(n["x"]), str(n["y"]))
    print("tap %d %d | %s" % (n["x"], n["y"], n["text"] or n["desc"]))


def ui_wait(phrase, timeout=20):
    end = time.time() + timeout
    while time.time() < end:
        hits = ui_match(uia(), phrase)
        if hits:
            print(hits[0]["text"] or hits[0]["desc"])
            return hits[0]
        time.sleep(1.5)
    sys.exit("no aparecio en la jerarquia: %r" % phrase)


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    cmd = sys.argv[1]
    if cmd == "devices":
        print(subprocess.run([adb_path(), "devices", "-l"], capture_output=True, text=True).stdout)
    elif cmd == "shot":
        shot(sys.argv[2] if len(sys.argv) > 2 else None)
    elif cmd == "ocr":
        ocr(sys.argv[2])
    elif cmd == "find":
        rng = [int(v) for v in sys.argv[4:6]] if len(sys.argv) >= 6 else (None, None)
        box = find(tsv(sys.argv[2]), sys.argv[3], *rng)
        print("%d %d %d %d | %s" % (box["x"], box["y"], box["w"], box["h"], box["text"]) if box else "no encontrado")
        sys.exit(0 if box else 1)
    elif cmd == "findall":
        rng = [int(v) for v in sys.argv[4:6]] if len(sys.argv) >= 6 else (None, None)
        for b in find_all(tsv(sys.argv[2]), sys.argv[3], *rng):
            print("%4d,%4d %4dx%3d | %s" % (b["x"], b["y"], b["w"], b["h"], b["text"]))
    elif cmd == "tap":
        rng = [int(v) for v in sys.argv[4:6]] if len(sys.argv) >= 6 else (None, None)
        box = find(tsv(sys.argv[2]), sys.argv[3], *rng)
        if not box:
            sys.exit("no encontrado: %r" % sys.argv[3])
        x, y = box["x"] + box["w"] // 2, box["y"] + box["h"] // 2
        adb("shell", "input", "tap", str(x), str(y))
        print("tap %d %d | %s" % (x, y, box["text"]))
    elif cmd == "wait":
        wait(sys.argv[2], float(sys.argv[3]) if len(sys.argv) > 3 else 20)
    elif cmd == "hist":
        box = [int(v) for v in sys.argv[3:7]] if len(sys.argv) >= 7 else None
        hist(sys.argv[2], box)
    elif cmd == "ui":
        ui_list()
    elif cmd == "uitap":
        ui_tap(sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 0)
    elif cmd == "uiwait":
        ui_wait(sys.argv[2], float(sys.argv[3]) if len(sys.argv) > 3 else 20)
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main()
