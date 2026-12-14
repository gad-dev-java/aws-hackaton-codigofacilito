"""Package only already-built outputs and verification code from this revision."""
import argparse,hashlib,importlib.util,io,json,os,re,shutil,subprocess,tempfile,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
def sha(data):return hashlib.sha256(data).hexdigest()
def put_zip(target,files):
    with zipfile.ZipFile(target,"w",zipfile.ZIP_DEFLATED,compresslevel=9) as archive:
        for name,data in sorted(files.items()):
            info=zipfile.ZipInfo(name,(2026,12,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;info.external_attr=0o100644<<16
            archive.writestr(info,data)
def load_verifier():
    spec=importlib.util.spec_from_file_location("release",ROOT/"scripts/verify-release-artifact.py")
    module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module);return module
def build(directory,revision,kind):
    if not re.fullmatch(r"[a-f0-9]{40}",revision):raise ValueError("Expected a Git revision")
    if kind=="CI":
        if os.environ.get("GITHUB_ACTIONS")!="true" or os.environ.get("GITHUB_SHA")!=revision:raise ValueError("CI identity required")
        if subprocess.check_output(["git","rev-parse","HEAD"],cwd=ROOT,text=True).strip()!=revision:raise ValueError("Wrong checkout")
        if subprocess.check_output(["git","status","--porcelain","--untracked-files=normal"],cwd=ROOT,text=True).strip():
            raise ValueError("CI checkout contains unstamped source changes")
    directory=Path(directory).resolve();directory.mkdir(parents=True,exist_ok=True)
    if any(directory.iterdir()):raise ValueError("Artifact destination must be empty")
    for name,source in {"pasoclaro-api-lambda.zip":ROOT/"backend/api/target/pasoclaro-api-lambda.zip",
        "pasoclaro-worker-lambda.zip":ROOT/"backend/worker/target/pasoclaro-worker-lambda.zip","template.yaml":ROOT/"infra/template.yaml"}.items():
        shutil.copyfile(source,directory/name)
    (directory/"source-revision.txt").write_bytes((revision+chr(10)).encode())
    web=ROOT/"frontend/dist/pasoclaro/browser"
    put_zip(directory/"frontend.zip",{p.relative_to(web).as_posix():p.read_bytes() for p in web.rglob("*") if p.is_file()})
    artifact_hashes={p.name:sha(p.read_bytes()) for p in directory.iterdir()}
    local=ROOT/".local";local.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="verification-tools-",dir=local) as temporary:
        temporary=Path(temporary).resolve()
        if not temporary.is_relative_to(local.resolve()):raise ValueError("Unsafe temporary tools directory")
        runtime=temporary/"worker";runtime.mkdir()
        with zipfile.ZipFile(directory/"pasoclaro-worker-lambda.zip") as archive:
            load_verifier().members(archive);archive.extractall(runtime)
        classes=temporary/"classes";classes.mkdir()
        home=os.environ.get("JAVA_HOME")
        if not home:raise ValueError("JAVA_HOME21 required")
        binary=Path(home)/"bin";suffix=".exe" if os.name=="nt" else ""
        cp=str(runtime)+os.pathsep+str(runtime/"lib/*")
        subprocess.run([str(binary/("javac"+suffix)),"-encoding","UTF-8","-cp",cp,"-d",str(classes),
            str(ROOT/"scripts/PrepareDemoGuide.java"),str(ROOT/"scripts/InspectPublicPdf.java")],check=True)
        proof=temporary/"cli-self-test.json"
        subprocess.run([str(binary/("java"+suffix)),"-cp",str(classes)+os.pathsep+cp,"PrepareDemoGuide","--mode","self-test","--output",str(proof)],check=True,timeout=60)
        result=json.loads(proof.read_text())
        if result["sourceRevision"]!=revision or result["modelCalls"]!=1:raise ValueError("Packaged CLI revision/service mismatch")
        patterns=["scripts/*.ps1","scripts/*.py","scripts/*.mjs","scripts/*.cjs","scripts/*.java","scripts/requirements*.txt",
            "scripts/tests/*.py","scripts/tests/*.mjs","contracts/*.json","contracts/examples/*.json","prompts/*.md","infra/*.guard",
            "infra/demo-config.yaml","tests/fixtures/documents/*","tests/fixtures/documents/extra/*","tests/fixtures/model/*.json",
            "frontend/e2e/*.ts","frontend/e2e/helpers/*.ts","frontend/package.json","frontend/package-lock.json",
            "frontend/playwright.release.config.ts","frontend/.nvmrc","frontend/src/app/core/api/api.models.ts"]
        files={}
        for pattern in patterns:
            for source in ROOT.glob(pattern):
                if source.is_file():files[source.relative_to(ROOT).as_posix()]=source.read_bytes()
        for compiled in classes.glob("*.class"):files["classes/"+compiled.name]=compiled.read_bytes()
        for name,data in files.items():
            if any(part in (".local",".git",".aws") or part.startswith(".env") for part in Path(name).parts):raise ValueError("Private file in inventory")
        tool_manifest={"format":"pasoclaro-verification-v1","sourceRevision":revision,"artifacts":artifact_hashes,
            "files":{name:sha(content) for name,content in sorted(files.items())}}
        files["verification-tools-manifest.json"]=json.dumps(tool_manifest,sort_keys=True,indent=2).encode()
        put_zip(directory/"verification-tools.zip",files)
    shared={}
    for kind_name in ("api","worker"):
        with zipfile.ZipFile(directory/("pasoclaro-"+kind_name+"-lambda.zip")) as archive:
            for label,name in {"promptSha256":"prompts/guia-formulario-v1.md","guideSchemaSha256":"contracts/bedrock-guide.schema.json","demoConfigSha256":"demo-config.yaml"}.items():
                digest=sha(archive.read(name))
                if label in shared and shared[label]!=digest:raise ValueError("Executable resources differ")
                shared[label]=digest
            common=[name for name in archive.namelist() if re.fullmatch(r"lib/common-[^/]+\.jar",name)]
            if len(common)!=1:raise ValueError("Expected exactly one shared common JAR")
            raw=archive.read(common[0]);shared["commonJarSha256"]=sha(raw)
            with zipfile.ZipFile(io.BytesIO(raw)) as jar:shared["recognitionProfileSha256"]=sha(jar.read("templates/taller-demo/v1/recognition-profile.json"))
    artifact_hashes["verification-tools.zip"]=sha((directory/"verification-tools.zip").read_bytes())
    manifest={"manifestVersion":2,"sourceRevision":revision,"buildKind":kind,"featureSet":["001","002"],
        "documentPipelineFormat":"v1","templateAssetsFormat":"content-addressed-v1","files":artifact_hashes,"shared":shared}
    (directory/"release-manifest.json").write_text(json.dumps(manifest,sort_keys=True,indent=2)+chr(10),encoding="utf-8")
    (directory/"SHA256SUMS").write_text("".join(sha(p.read_bytes())+"  "+p.name+chr(10) for p in sorted(directory.iterdir()) if p.name!="SHA256SUMS"),encoding="utf-8")
    return load_verifier().inspect(directory,revision,require_feature="002",allow_candidate=kind=="LOCAL_CANDIDATE")
if __name__=="__main__":
    parser=argparse.ArgumentParser();parser.add_argument("--directory",required=True);parser.add_argument("--revision",required=True)
    parser.add_argument("--build-kind",choices=["CI","LOCAL_CANDIDATE"],required=True);args=parser.parse_args()
    print(json.dumps(build(args.directory,args.revision,args.build_kind)))
