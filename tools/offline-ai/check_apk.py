"""Verify bundled offline inference assets in the signed Android package."""
from hashlib import sha256
from pathlib import Path
import sys
from zipfile import ZIP_STORED, ZipFile

MODEL = "assets/offline-ai/qwen2.5-0.5b-instruct-q4_k_m.gguf"
ENGINE = "lib/arm64-v8a/libdroiddeck_offline_ai.so"
SIZE = 491400032
DIGEST = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db"


def check(apk):
    with ZipFile(apk) as archive:
        names = archive.namelist()
        notices = ["assets/offline-ai/" + name for name in ("NOTICE.txt", "Qwen-LICENSE.txt", "llama-LICENSE.txt")]
        for name in [MODEL, ENGINE, *notices]:
            if names.count(name) != 1 or not archive.getinfo(name).file_size:
                raise ValueError(f"Missing, empty or duplicate APK entry: {name}")
        info = archive.getinfo(MODEL)
        if info.compress_type != ZIP_STORED or info.file_size != SIZE:
            raise ValueError("Bundled model size or storage method is incorrect")
        digest = sha256()
        with archive.open(info) as model:
            while chunk := model.read(1024 * 1024):
                digest.update(chunk)
        if digest.hexdigest() != DIGEST:
            raise ValueError("Bundled model checksum mismatch")
        with archive.open(ENGINE) as engine:
            header = engine.read(20)
            if header[:6] != b"\x7fELF\x02\x01" or header[16:20] != b"\x03\x00\xb7\x00":
                raise ValueError("Expected an ARM64 shared library")


if __name__ == "__main__":
    check(Path(sys.argv[1]))
    print("Verified offline AI weights, engine header and notices")
