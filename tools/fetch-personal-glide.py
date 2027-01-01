#!/usr/bin/env python3
"""Fetch the private debug build's optional glide decoder."""
import hashlib
from pathlib import Path
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1] / "app/src/debug"
BASE = "https://raw.githubusercontent.com/erkserkserks/openboard/master/app/src/main/jniLibs"
# Decoder source recommended by HeliBoard's Advanced wiki; hashes from JniUtils.java.
FILES = [
    ("jniLibs/arm64-v8a/libjni_latinimegoogle.so", BASE + "/arm64-v8a/libjni_latinimegoogle.so", "b1049983e6ac5cfc6d1c66e38959751044fad213dff0637a6cf1d2a2703e754f"),
]
for rel, url, expected in FILES:
    path = ROOT / rel
    if path.exists() and hashlib.sha256(path.read_bytes()).hexdigest() == expected:
        print(f"Verified {rel}")
        continue
    with urlopen(url, timeout=60) as response:
        content = response.read()
    if hashlib.sha256(content).hexdigest() != expected:
        raise SystemExit(f"Checksum mismatch: {rel}")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(content)
    print(f"Verified {rel}")
