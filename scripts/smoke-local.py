"""Real TCP contract smoke. Uses only invented data and keeps credentials in memory."""
import json
import sys
import uuid
import urllib.request
import urllib.error
from pathlib import Path
from urllib.parse import urlparse
from urllib.request import url2pathname
import yaml
from jsonschema import Draft202012Validator, FormatChecker
from referencing import Registry, Resource
from referencing.jsonschema import DRAFT202012

root=Path(__file__).resolve().parents[1]
base=sys.argv[1] if len(sys.argv)>1 else "http://localhost:8080/api/v1"
if urlparse(base).hostname not in {"localhost","127.0.0.1"}:
    raise SystemExit("Use the publication smoke for cloud environments.")
feature=root/"specs/001-formulario-guiado/contracts/openapi.yaml"
document=yaml.safe_load(feature.read_text(encoding="utf-8"))
def load_file(uri):
    return yaml.safe_load(Path(url2pathname(urlparse(uri).path)).read_text(encoding="utf-8"))
registry=Registry(retrieve=lambda uri:Resource.from_contents(load_file(uri),default_specification=DRAFT202012))
registry=registry.with_resource(feature.as_uri(),Resource.from_contents(document,default_specification=DRAFT202012))
def validate(value,schema):
    from urllib.parse import urljoin
    Draft202012Validator({"$ref":urljoin(feature.as_uri(),schema)},registry=registry,format_checker=FormatChecker()).validate(value)
checks=[]
def request(method,path,payload=None,token=None,key=None,expected=200,binary=False):
    headers={"Content-Type":"application/json","Origin":"http://localhost:4200"}
    if token:headers["Authorization"]="Bearer "+token
    if key:headers["Idempotency-Key"]=key
    body=None if payload is None else json.dumps(payload,ensure_ascii=False).encode("utf-8")
    query=urllib.request.Request(base+path,data=body,headers=headers,method=method)
    try:response=urllib.request.urlopen(query,timeout=25)
    except urllib.error.HTTPError as error:response=error
    data=response.read()
    assert response.status==expected,(method,path,response.status,expected)
    assert response.headers.get("Cache-Control")=="no-store"
    assert response.headers.get("X-Request-Id")
    checks.append({"method":method,"status":response.status})
    return (data if binary else json.loads(data or b"null")),response.headers

created,_=request("POST","/sessions",{"templateId":"taller-demo","templateVersion":"v1","inputMode":"EXAMPLE"},expected=201)
validate(created,"#/components/schemas/SessionCreated001")
token=created["accessToken"];session_id=created["session"]["sessionId"];path="/sessions/"+session_id
assert len(token)==43
snapshot,_=request("GET",path,token=token)
validate(snapshot,"#/components/schemas/SessionSnapshot001")
request("GET",path,expected=401)
request("GET",path,token="A"*43,expected=404)
fields=[("nombreCompleto","  Mari\u0301a Demo "),("domicilio","Calle Ejemplo s/n"),("distrito","centro"),
        ("taller","manualidades"),("turno","manana"),("apoyoPreferido",None)]
for revision,(field,value) in enumerate(fields):
    key=str(uuid.uuid4());body={"value":value,"confirmed":True,"expectedRevision":revision}
    snapshot,_=request("PATCH",path+"/answers/"+field,body,token,key)
    validate(snapshot,"#/components/schemas/SessionSnapshot001")
    assert snapshot["revision"]==revision+1
replayed,headers=request("PATCH",path+"/answers/apoyoPreferido",body,token,key)
assert headers.get("Idempotency-Replayed")=="true" and replayed==snapshot
request("PATCH",path+"/answers/apoyoPreferido",dict(body,value="sin-apoyo"),token,key,expected=409)
resource,_=request("POST",path+"/export",{"expectedRevision":6,"reviewConfirmed":True},token,str(uuid.uuid4()))
validate(resource,"../../../contracts/openapi.yaml#/components/schemas/ExportResource")
pdf,headers=request("GET",resource["downloadPath"],token=token,binary=True)
assert pdf.startswith(b"%PDF-") and len(pdf)<=2097152 and headers.get_content_type()=="application/pdf"
out=root/".local/verification";out.mkdir(parents=True,exist_ok=True)
(out/"http-smoke.pdf").write_bytes(pdf)
(out/"http-local-001.json").write_text(json.dumps({"result":"PASS","requests":len(checks),"pdfBytes":len(pdf),
    "contractSchemas":["SessionCreated001","SessionSnapshot001","ExportResource"]},indent=2)+"\n",encoding="utf-8")
print(f"PASS: {len(checks)} solicitudes TCP, esquemas OpenAPI y PDF autenticado ({len(pdf)} bytes).")
