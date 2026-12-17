"""Refresh or verify the shared wiki's CSS and JavaScript cache keys."""

import argparse
import hashlib
from pathlib import Path
import re


WIKI = Path(__file__).resolve().parents[1] / "docs" / "wiki"
ASSETS = ("wiki.css", "wiki.js", "specimens.js", "pointer-trail.js")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Fail on stale links without editing files")
    options = parser.parse_args()
    for name in ("index.html", "zh-cn.html"):
        page = WIKI / name
        html = updated = page.read_text(encoding="utf-8")
        for asset in ASSETS:
            # Match the LF bytes served by Pages even on a CRLF checkout.
            content = (WIKI / asset).read_text(encoding="utf-8").encode("utf-8")
            version = hashlib.sha256(content).hexdigest()[:12]
            pattern = rf'(?<="){re.escape(asset)}(?:\?v=[a-f0-9]+)?(?=")'
            updated, count = re.subn(pattern, f"{asset}?v={version}", updated)
            if count != 1:
                raise SystemExit(f"{name}: expected one reference to {asset}")
        if updated != html:
            if options.check:
                raise SystemExit(f"{name}: stale cache keys, run python gradle/wiki_assets.py")
            page.write_text(updated, encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
