"""Verify the offline AI engine without bundled model weights."""
from pathlib import Path
import sys
from zipfile import ZipFile

ENGINE = "lib/arm64-v8a/libdroiddeck_offline_ai.so"


def check(apk):
    with ZipFile(apk) as archive:
        names = archive.namelist()
        if names.count(ENGINE) != 1 or not archive.getinfo(ENGINE).file_size:
            raise ValueError("Missing, empty or duplicate AI engine")
        if any(name.lower().endswith(".gguf") for name in names):
            raise ValueError("Unexpected bundled model: the active model must be downloaded separately")
        with archive.open(ENGINE) as engine:
            header = engine.read(20)
            if header[:6] != b"\x7fELF\x02\x01" or header[16:20] != b"\x03\x00\xb7\x00":
                raise ValueError("Expected an ARM64 shared library")


if __name__ == "__main__":
    check(Path(sys.argv[1]))
    print("Verified ARM64 AI engine and absence of bundled GGUF weights")
