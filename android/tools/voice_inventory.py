"""Reproduce the shipped inventory from the checksum-pinned official Kokoro archive."""
import hashlib
import pathlib
import sys
import tarfile

archive = pathlib.Path(sys.argv[1])
expected = "60703707bc05ccd48d60e1eb723f38b07d6e474795a0b6a588d7220400e0f7a4"
with archive.open("rb") as source:
    assert hashlib.file_digest(source, "sha256").hexdigest() == expected
inventory = []
with tarfile.open(archive, "r|bz2") as bundle:
    for entry in bundle:
        if entry.isdir():
            continue
        assert entry.isfile()
        path = pathlib.PurePosixPath(entry.name)
        assert path.parts[0] == "kokoro-multi-lang-v1_0" and ".." not in path.parts
        with bundle.extractfile(entry) as source:
            digest = hashlib.file_digest(source, "sha256").hexdigest()
        inventory.append(f"{digest}\t{entry.size}\t{'/'.join(path.parts[1:])}\n")
destination = pathlib.Path(__file__).resolve().parents[1] / "app/src/main/assets/voices/kokoro-v1.0.tsv"
destination.parent.mkdir(parents=True, exist_ok=True)
destination.write_text("".join(sorted(inventory)), encoding="utf-8", newline="\n")
print(f"Verified {len(inventory)} files; wrote {destination}")
