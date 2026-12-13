import json,zipfile,sys,hashlib
from pathlib import Path
path=Path(sys.argv[1] if len(sys.argv)>1 else "backend/api/target/pasoclaro-api-lambda.zip")
with zipfile.ZipFile(path) as archive:
    names=archive.namelist()
    forbidden=[name for name in names if "BOOT-INF/" in name or any(part in name for part in
        ["tomcat-embed-","lombok-","apache5-client-","netty-nio-client-"])]
    assert not forbidden,forbidden
    assert "com/pasoclaro/api/config/StreamLambdaHandler.class" in names
    assert not any("HttpApiV2SmokeTest" in name or "application-smoke.yml" in name for name in names)
    assert sum(item.file_size for item in archive.infolist())<250*1024*1024
print(json.dumps({"zip":path.name,"sha256":hashlib.sha256(path.read_bytes()).hexdigest(),"result":"PASS"}))
