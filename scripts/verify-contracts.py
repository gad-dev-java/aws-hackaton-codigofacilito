import hashlib,json
from pathlib import Path
import yaml
from openapi_spec_validator import OpenAPIV31SpecValidator

ROOT=Path(__file__).resolve().parents[1]
METHODS={"get","post","patch","delete","put","options","head","trace"}

def validate_document_projection(root, document):
    operations=[(path,method,op) for path,item in document["paths"].items()
                for method,op in item.items() if method in METHODS]
    if len(operations)!=9 or sum(str(op.get("x-feature"))=="002" for _,_,op in operations)!=3:
        raise ValueError("002 debe contener seis operaciones001 y tres002")
    if any("speech" in path or "transcription" in path for path,_,_ in operations):
        raise ValueError("La voz no pertenece a002")
    for name,schema in document["components"]["schemas"].items():
        if schema!=root["components"]["schemas"].get(name):
            raise ValueError("Esquema divergente: "+name)

def verify(root=ROOT):
    documents={}
    for relative in ["contracts/openapi.yaml","specs/001-formulario-guiado/contracts/openapi.yaml", "specs/002-captura-explicaciones/contracts/openapi.yaml"]:
        path=root/relative
        document=yaml.safe_load(path.read_text(encoding="utf-8"))
        OpenAPIV31SpecValidator(document,base_uri=path.as_uri()).validate()
        documents[relative]=document
    feature=documents["specs/001-formulario-guiado/contracts/openapi.yaml"]
    assert sum(m in METHODS for item in feature["paths"].values() for m in item)==6
    validate_document_projection(documents["contracts/openapi.yaml"],documents["specs/002-captura-explicaciones/contracts/openapi.yaml"])
    base=root/"templates/taller-demo/v1"
    schema=json.loads((base/"schema.json").read_text(encoding="utf-8"))
    assert [f["id"] for f in schema["fields"]]==["nombreCompleto","domicilio","distrito","taller","turno","apoyoPreferido"]
    assert sum(f["required"] for f in schema["fields"])==5
    for name,digest in schema["assetHashes"].items():
        assert hashlib.sha256((base/name).read_bytes()).hexdigest()==digest,name
    assert (base/"text-rules.json").read_bytes()==(root/"specs/001-formulario-guiado/contracts/text-rules.json").read_bytes()
    assert "schema.json" not in schema["assetHashes"]
    print("PASS: OpenAPI raiz/001/002, seis/nueve operaciones y recursos inmutables.")

if __name__=="__main__":verify()
