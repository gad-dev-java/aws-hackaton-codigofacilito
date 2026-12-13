import json,sys,uuid,urllib.request
from pathlib import Path
root=Path(__file__).resolve().parents[1]
path=root/".local/verification/restart-access.json"
base="http://127.0.0.1:8080/api/v1"
def call(method,route,body=None,access=None):
    headers={"Content-Type":"application/json"}
    if access:headers["Authorization"]="Bearer "+access["token"]
    if method=="PATCH":headers["Idempotency-Key"]=str(uuid.uuid4())
    response=urllib.request.urlopen(urllib.request.Request(base+route,
        data=None if body is None else json.dumps(body).encode(),headers=headers,method=method),timeout=25)
    return json.loads(response.read() or b"null")
if sys.argv[1]=="prepare":
    created=call("POST","/sessions",{"templateId":"taller-demo","templateVersion":"v1","inputMode":"EXAMPLE"})
    access={"sessionId":created["session"]["sessionId"],"token":created["accessToken"],"expiresAt":created["session"]["expiresAt"]}
    for revision,(field,value) in enumerate([("nombreCompleto","Ana Demo"),("domicilio","Calle Demo 123"),("distrito","sur")]):
        call("PATCH","/sessions/"+access["sessionId"]+"/answers/"+field,{"value":value,"confirmed":True,"expectedRevision":revision},access)
    path.parent.mkdir(parents=True,exist_ok=True);path.write_text(json.dumps(access),encoding="utf-8")
    print("Prepared: tres campos confirmados. Credencial privada guardada sin imprimir.")
elif sys.argv[1]=="verify":
    access=json.loads(path.read_text(encoding="utf-8"))
    snapshot=call("GET","/sessions/"+access["sessionId"],access=access)
    assert snapshot["revision"]==3 and snapshot["progress"]["confirmedCount"]==3
    assert snapshot["progress"]["currentFieldId"]=="taller" and snapshot["answers"]["nombreCompleto"]["value"]=="Ana Demo"
    (path.parent/"restart-result.json").write_text(json.dumps({"result":"PASS","confirmedCount":3,"nextField":"taller"})+"\n",encoding="utf-8")
    print("PASS: recuperados tres campos tras reiniciar el proceso API.")
else:raise SystemExit("Use prepare or verify.")
