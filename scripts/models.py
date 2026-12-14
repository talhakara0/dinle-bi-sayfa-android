"""Fetch the original Supertonic 3 assets for offline Android builds."""
import hashlib
import pathlib
import shutil
import urllib.request

root = pathlib.Path(__file__).resolve().parents[1]
assets = root / "app/src/main/assets/s3"
revision = "3cadd1ee6394adea1bd021217a0e650ede09a323"
base = f"https://huggingface.co/Supertone/supertonic-3/resolve/{revision}/"


def digest(path):
    with path.open("rb") as stream:
        checksum = hashlib.sha256()
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            checksum.update(chunk)
        return checksum.hexdigest()


for line in (root / "scripts/supertonic.sha256").read_text().splitlines():
    expected, name = line.split()
    target = assets / name
    if target.exists() and digest(target) == expected:
        continue
    target.parent.mkdir(parents=True, exist_ok=True)
    temp = target.with_suffix(".part")
    print(name, flush=True)
    with urllib.request.urlopen(base + name, timeout=120) as src, temp.open("wb") as dst:
        shutil.copyfileobj(src, dst)
    if digest(temp) != expected:
        raise ValueError(f"SHA-256 mismatch for {name}")
    temp.replace(target)
