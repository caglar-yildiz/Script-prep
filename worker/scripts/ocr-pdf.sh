#!/usr/bin/env bash
# Reads a scanned PDF with Tesseract (Turkish and English) into pages.json for compare-tidy.mjs:
# one list of rows per page. The phones read with Apple's Vision or Google's ML Kit instead, so the
# misreadings differ a little, but the tidying faces the same kind of text.
#   scripts/ocr-pdf.sh play.pdf pages.json
set -euo pipefail
pdf="$1"
out="$2"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
pdftoppm -r 300 -gray -png "$pdf" "$work/page"
for image in "$work"/page-*.png; do
  tesseract "$image" "${image%.png}" -l tur+eng --psm 4 >/dev/null 2>&1
done
python3 - "$work" "$out" <<'PY'
import glob, json, sys
work, out = sys.argv[1], sys.argv[2]
pages = []
for path in sorted(glob.glob(work + "/page-*.txt"), key=lambda p: int(p.rsplit("-", 1)[1].split(".")[0])):
    with open(path, encoding="utf-8") as f:
        pages.append([row.strip() for row in f.read().splitlines() if row.strip()])
with open(out, "w", encoding="utf-8") as f:
    json.dump(pages, f, ensure_ascii=False)
print(f"{len(pages)} pages")
PY
