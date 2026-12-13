"""Materialize the reviewed v1 definition, without manufacturing asset hashes."""
import json
import shutil
from pathlib import Path

root = Path(__file__).resolve().parents[1]
source = json.loads((root / "contracts/examples/session-initial.json").read_text(encoding="utf-8"))
target = root / "templates/taller-demo/v1"
target.mkdir(parents=True, exist_ok=True)
schema = dict(source["form"])
schema["pdfFieldMap"] = {field["id"]: field["id"] for field in schema["fields"]}
schema["assetHashes"] = {}
guide = dict(source["guide"], templateVersion="v1")
for name, document in (("schema.json", schema), ("guide.json", guide)):
    path = target / name
    if path.exists():
        raise SystemExit(f"Refusing to overwrite versioned resource: {path}")
    path.write_text(json.dumps(document, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
(target / "text-rules.json").write_text(
    (root / "specs/001-formulario-guiado/contracts/text-rules.json").read_text(encoding="utf-8"),
    encoding="utf-8", newline="\n")
