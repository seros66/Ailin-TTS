"""Package the Ailin NVDA add-on (New-Ailin/nvda-addon -> dist/ailin-<version>.nvda-addon)."""

import pathlib
import re
import zipfile


def main():
    root = pathlib.Path(__file__).resolve().parent
    manifest = (root / "manifest.ini").read_text(encoding="utf-8")
    m = re.search(r"^\s*version\s*=\s*([^\r\n]+)", manifest, re.MULTILINE)
    version = m.group(1).strip() if m else "1.2.0"

    dist_dir = root / "dist"
    dist_dir.mkdir(parents=True, exist_ok=True)
    out_zip = dist_dir / f"ailin-{version}.nvda-addon"

    with zipfile.ZipFile(out_zip, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for p in sorted(root.rglob("*")):
            if not p.is_file():
                continue
            rel = p.relative_to(root)
            if rel.parts[0] == "dist" or rel.name == "build_addon.py":
                continue
            if "__pycache__" in rel.parts or p.suffix == ".pyc":
                continue
            zf.write(p, rel.as_posix())

    print(f"Packaged: {out_zip} ({out_zip.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
