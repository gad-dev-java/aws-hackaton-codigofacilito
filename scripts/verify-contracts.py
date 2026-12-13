import hashlib,json
from pathlib import Path
import yaml
from openapi_spec_validator import OpenAPIV31SpecValidator
root=Path(__file__).resolve().parents[1]
for relative in ["contracts/openapi.yaml","specs/001-formulario-guiado/contracts/openapi.yaml"]:
    path=root/relative
    document=yaml.safe_load(path.read_text(encoding="utf-8"))
    OpenAPIV31SpecValidator(document,base_uri=path.as_uri()).validate()
feature=yaml.safe_load((root/"specs/001-formulario-guiado/contracts/openapi.yaml").read_text(encoding="utf-8"))
operations=[(path,method) for path,item in feature["paths"].items()
    for method in item if method in {"get","post","patch","delete","put","options"}]
assert len(operations)==6
base=root/"templates/taller-demo/v1"
schema=json.loads((base/"schema.json").read_text(encoding="utf-8"))
assert [f["id"] for f in schema["fields"]]==["nombreCompleto","domicilio","distrito","taller","turno","apoyoPreferido"]
assert sum(f["required"] for f in schema["fields"])==5
for name,digest in schema["assetHashes"].items():
    assert hashlib.sha256((base/name).read_bytes()).hexdigest()==digest,name
assert (base/"text-rules.json").read_bytes()==(root/"specs/001-formulario-guiado/contracts/text-rules.json").read_bytes()
assert "schema.json" not in schema["assetHashes"]
print("PASS: OpenAPI completo/001, seis operaciones, definición y cinco hashes.")
