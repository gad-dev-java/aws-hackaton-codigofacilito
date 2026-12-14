"""Extract only a verified002 CI artifact into an isolated staging directory."""
import argparse,hashlib,importlib.util,json,shutil,zipfile
from pathlib import Path
def extract(artifact,stage,revision):
    script=Path(__file__).with_name("verify-release-artifact.py")
    spec=importlib.util.spec_from_file_location("verifier",script);module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
    artifact=Path(artifact).resolve();stage=Path(stage).resolve()
    result=module.inspect(artifact,revision,require_feature="002")
    fingerprint=hashlib.sha256((artifact/"release-manifest.json").read_bytes()).hexdigest()
    marker=stage/"verified-runtime.json"
    if stage.is_symlink():raise ValueError("Symlink staging root")
    if stage.exists() and any(stage.iterdir()):
        if not marker.is_file() or json.loads(marker.read_text()).get("manifestSha256")!=fingerprint:raise ValueError("Staging contains another artifact")
    stage.mkdir(parents=True,exist_ok=True)
    for name,relative in {"verification-tools.zip":"tools","pasoclaro-worker-lambda.zip":"worker-runtime","frontend.zip":"web"}.items():
        destination=stage/relative;destination.mkdir(exist_ok=True)
        if destination.is_symlink():raise ValueError("Symlink extraction target")
        with zipfile.ZipFile(artifact/name) as archive:
            module.members(archive)
            for member in archive.namelist():
                target=destination/member
                if not target.resolve().is_relative_to(destination.resolve()) or any(p.is_symlink() for p in [target,*target.parents] if p!=destination.parent):
                    raise ValueError("Unsafe staging member")
            archive.extractall(destination)
    for name,target in {"template.yaml":"infra/template.yaml","pasoclaro-api-lambda.zip":"backend/api/target/pasoclaro-api-lambda.zip",
        "pasoclaro-worker-lambda.zip":"backend/worker/target/pasoclaro-worker-lambda.zip"}.items():
        target=stage/target;target.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(artifact/name,target)
    module.inspect(artifact,revision,destination=stage/"assets",require_feature="002")
    marker.write_text(json.dumps({"sourceRevision":revision,"manifestSha256":fingerprint})+chr(10),encoding="utf-8")
    return result
if __name__=="__main__":
    parser=argparse.ArgumentParser();parser.add_argument("--artifact",required=True);parser.add_argument("--stage",required=True);parser.add_argument("--revision",required=True);args=parser.parse_args()
    print(json.dumps(extract(args.artifact,args.stage,args.revision)))
