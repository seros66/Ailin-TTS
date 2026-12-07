"""Package the Ailin 2 NVDA add-on archive cleanly from this directory."""

from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parent
OUT_FILE = ROOT.parent / "releases" / "ailin2-2.0.0.nvda-addon"
EXCLUDE_NAMES = {"__pycache__", ".git", "build_addon.py"}


def main() -> None:
    OUT_FILE.parent.mkdir(parents=True, exist_ok=True)
    count = 0
    with zipfile.ZipFile(OUT_FILE, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for path in sorted(ROOT.rglob("*")):
            if path.is_dir():
                continue
            rel = path.relative_to(ROOT)
            if any(part in EXCLUDE_NAMES or part.endswith(".pyc") for part in rel.parts):
                continue
            if rel.suffix.lower() == ".nvda-addon":
                continue
            zf.write(path, arcname=rel.as_posix())
            count += 1
    print(f"Packaged {count} files -> {OUT_FILE} ({OUT_FILE.stat().st_size:,} bytes)")


if __name__ == "__main__":
    main()
