"""Verify one extracted Actions artifact without additional dependencies."""
from pathlib import Path
import hashlib
import re
import sys


def verify(folder):
    manifest, = folder.glob("SeekOS-*-SHA256SUMS.txt")
    expected = set()
    for line in manifest.read_text(encoding="ascii").splitlines():
        checksum, name = line.split("  ", 1)
        if not re.fullmatch(r"SeekOS-[A-Za-z0-9_.-]+", name) or name in expected:
            raise ValueError("Unexpected or duplicate filename")
        expected.add(name)
        sha = hashlib.sha256()
        path = folder / name
        if path.is_symlink() or path.stat().st_size == 0:
            raise ValueError("Unexpected link or empty file")
        with path.open("rb") as f:
            for data in iter(lambda: f.read(1024 * 1024), b""):
                sha.update(data)
        if checksum != sha.hexdigest():
            raise ValueError("Checksum mismatch for " + name)
        print("OK", name)
    if not expected or expected != {f.name for f in folder.iterdir() if f != manifest}:
        raise ValueError("Release inventory mismatch")


if __name__ == "__main__":
    verify(Path(sys.argv[1]))
