"""Verify a CI release and optionally extract its own template, never the checkout's."""
import argparse
import hashlib
import io
import json
from pathlib import Path, PurePosixPath
import re
import zipfile

FILES_002 = {"source-revision.txt", "template.yaml", "pasoclaro-api-lambda.zip", "pasoclaro-worker-lambda.zip", "frontend.zip", "verification-tools.zip", "release-manifest.json"}
FILES = {"source-revision.txt", "template.yaml", "pasoclaro-api-lambda.zip", "frontend.zip"}
ASSETS = {"form.pdf", "guide.json", "text-rules.json", "fonts/NotoSans-Regular.ttf", "fonts/OFL.txt"}
RESOURCE_ROOT = "templates/taller-demo/v1/"
FORMAT = "content-addressed-v1"


def sha(data):
    return hashlib.sha256(data).hexdigest()


def members(archive):
    names = archive.namelist()
    if len(names) != len(set(names)):
        raise ValueError("ZIP contains duplicate members")
    for name in names:
        path = PurePosixPath(name)
        if "\\" in name or path.is_absolute() or ".." in path.parts or ":" in name:
            raise ValueError("Unsafe ZIP path")
        if archive.getinfo(name).external_attr >> 16 & 0o170000 == 0o120000:
            raise ValueError("ZIP symlink")
    return names


def strict_json(raw):
    def unique(pairs):
        output={}
        for key,value in pairs:
            if key in output:raise ValueError("Duplicate JSON key")
            output[key]=value
        return output
    return json.loads(raw,object_pairs_hook=unique)

def pipeline(directory,revision,allow_candidate=False):
    manifest=strict_json((directory/"release-manifest.json").read_text(encoding="utf-8"))
    if manifest.get("manifestVersion")!=2 or manifest.get("featureSet")!=["001","002"] or manifest.get("documentPipelineFormat")!="v1":
        raise ValueError("Unsupported002 manifest")
    if manifest.get("sourceRevision")!=revision or manifest.get("templateAssetsFormat")!=FORMAT:
        raise ValueError("Pipeline revision or asset format mismatch")
    if manifest.get("buildKind")!="CI":
        if not allow_candidate or manifest.get("buildKind")!="LOCAL_CANDIDATE":
            raise ValueError("Only a verified CI artifact can be published")
    expected=FILES_002-{"release-manifest.json"}
    if set(manifest.get("files",{}))!=expected:raise ValueError("Incomplete pipeline inventory")
    for name,digest in manifest["files"].items():
        if sha((directory/name).read_bytes())!=digest:raise ValueError("Pipeline checksum mismatch")
    collected={};commons=[]
    shared_paths={"promptSha256":"prompts/guia-formulario-v1.md","guideSchemaSha256":"contracts/bedrock-guide.schema.json","demoConfigSha256":"demo-config.yaml"}
    for kind in ("api","worker"):
        with zipfile.ZipFile(directory/("pasoclaro-"+kind+"-lambda.zip")) as archive:
            names=members(archive)
            if archive.read("source-revision.txt").decode("utf-8").strip()!=revision:raise ValueError("Executable revision mismatch")
            common=[name for name in names if re.fullmatch(r"lib/common-[^/]+\.jar",name)]
            if len(common)!=1:raise ValueError("Exactly one common JAR required")
            commons.append(archive.read(common[0]))
            for label,name in shared_paths.items():
                content=archive.read(name)
                if label in collected and collected[label]!=content:raise ValueError("API and worker resources differ")
                collected[label]=content
            if kind=="worker":
                if "com/pasoclaro/worker/WorkerApplication.class" not in names or not any("spring-cloud-function-adapter-aws-" in name for name in names):
                    raise ValueError("Missing typed worker runtime")
                if any(any(part in name for part in ("tomcat-embed","spring-webmvc","spring-webflux","springdoc","reactor-netty","spring-security")) for name in names):
                    raise ValueError("Worker contains a web stack")
            elif any(any(part in name for part in ("lib/worker-","lib/textract-","lib/bedrockruntime-","spring-cloud-function-adapter-aws-")) for name in names):
                raise ValueError("API includes worker-only runtime dependencies")
    if commons[0]!=commons[1]:raise ValueError("API and worker common JARs differ")
    hashes={label:sha(content) for label,content in collected.items()};hashes["commonJarSha256"]=sha(commons[0])
    with zipfile.ZipFile(io.BytesIO(commons[0])) as common:
        members(common);profile=common.read(RESOURCE_ROOT+"recognition-profile.json")
        hashes["recognitionProfileSha256"]=sha(profile)
        schema=strict_json(common.read(RESOURCE_ROOT+"schema.json"));ocr=strict_json(profile)
        if ocr.get("sourcePdfSha256")!=schema["assetHashes"]["form.pdf"] or [f["fieldId"] for f in ocr["fields"]]!=[f["id"] for f in schema["fields"]]:
            raise ValueError("OCR profile identity differs")
    if manifest.get("shared")!=hashes:raise ValueError("Shared resource hashes mismatch")
    with zipfile.ZipFile(directory/"frontend.zip") as web:
        members(web)
        if web.read("assets/source-revision.txt").decode("utf-8").strip()!=revision:raise ValueError("Frontend revision mismatch")
        if web.read("assets/"+RESOURCE_ROOT+"recognition-profile.json")!=profile:raise ValueError("Angular OCR profile differs")
    with zipfile.ZipFile(directory/"verification-tools.zip") as tools:
        names=members(tools)
        tool_manifest=strict_json(tools.read("verification-tools-manifest.json"))
        if tool_manifest.get("format")!="pasoclaro-verification-v1" or tool_manifest.get("sourceRevision")!=revision:
            raise ValueError("Verification tools revision mismatch")
        if tool_manifest.get("artifacts")!={name:digest for name,digest in manifest["files"].items() if name!="verification-tools.zip"}:
            raise ValueError("Verification tools reference another artifact")
        required={"scripts/verify-release-artifact.py","scripts/publish-demo-assets.ps1","scripts/init-demo-control.ps1",
            "classes/InspectPublicPdf.class","scripts/deploy-documents.mjs","scripts/document-deploy-ports.mjs","scripts/deployment-protocol.mjs",
            "scripts/drain-documents.mjs","scripts/extract-release-runtime.py","scripts/prepare-document-change-set.ps1",
            "scripts/publish-document-web.ps1","scripts/write-frontend-config.ps1","scripts/serve-artifact.mjs","classes/PrepareDemoGuide.class","scripts/PrepareDemoGuide.java","scripts/verify-document-services.ps1",
            "scripts/smoke-documents.mjs","scripts/document-toolkit.mjs","scripts/document-fault-probe.mjs",
            "scripts/performance-documents.mjs","scripts/performance-public.mjs","scripts/verify-document-security.ps1",
            "scripts/document-security.mjs","scripts/verify-document-infrastructure.ps1","scripts/document-deployment-audit.mjs",
            "scripts/verify-aws-deployment.ps1","scripts/publish-release.ps1","scripts/resolve-deployment-parameters.ps1",
            "frontend/e2e/capture-accessibility.spec.ts","frontend/e2e/helpers/capture-harness.ts",
            "frontend/playwright.release.config.ts","frontend/package.json","frontend/package-lock.json",
            "tests/fixtures/documents/manifest.json","tests/fixtures/documents/P05-foto-celular.jpg"}
        files={name for name in names if not name.endswith("/") and name!="verification-tools-manifest.json"}
        if not required.issubset(files) or set(tool_manifest.get("files",{}))!=files:raise ValueError("Incomplete verification tools")
        for name in files:
            if any(part in (".git",".aws",".local") or part.startswith(".env") for part in PurePosixPath(name).parts):
                raise ValueError("Private configuration in tools")
            if sha(tools.read(name))!=tool_manifest["files"][name]:raise ValueError("Verification tool checksum mismatch")
        if not tools.read("classes/PrepareDemoGuide.class").startswith(bytes.fromhex("cafebabe")):raise ValueError("Missing compiled Java21 CLI")
    return manifest,profile,hashes

def inspect(directory, expected_revision=None, destination=None, require_feature=None, allow_candidate=False):
    directory = Path(directory)
    checksums = {}
    for line in (directory / "SHA256SUMS").read_text(encoding="utf-8").splitlines():
        match = re.fullmatch(r"([0-9a-f]{64})\s+(.+)", line)
        if not match:
            raise ValueError("Invalid checksum manifest")
        name = PurePosixPath(match[2]).name
        if name in checksums:
            raise ValueError("Duplicate checksum")
        checksums[name] = match[1]
    has_pipeline=(directory/"release-manifest.json").is_file()
    if set(checksums) != (FILES_002 if has_pipeline else FILES):
        raise ValueError("Incomplete or unexpected release files")
    for name, expected in checksums.items():
        if sha((directory / name).read_bytes()) != expected:
            raise ValueError("Release checksum mismatch: " + name)
    revision = (directory / "source-revision.txt").read_text(encoding="utf-8").strip()
    if not re.fullmatch(r"[0-9a-f]{40}", revision) or expected_revision and revision != expected_revision:
        raise ValueError("Release revision mismatch")
    if require_feature=="002" and not has_pipeline:raise ValueError("Artifact001 cannot qualify as002")
    pipeline_manifest=profile=pipeline_shared=None
    if has_pipeline:pipeline_manifest,profile,pipeline_shared=pipeline(directory,revision,allow_candidate)
    with zipfile.ZipFile(directory / "pasoclaro-api-lambda.zip") as api:
        names = members(api)
        if "com/pasoclaro/api/config/StreamLambdaHandler.class" not in names:
            raise ValueError("Missing Lambda handler")
        common = [n for n in names if re.fullmatch(r"lib/common-[^/]+\.jar", n)]
        if len(common) != 1:
            raise ValueError("Expected exactly one common JAR")
        raw_format = api.read("template-assets-format.txt").decode("utf-8").strip() if "template-assets-format.txt" in names else "legacy-v1"
        if raw_format not in (FORMAT, "legacy-v1"):
            raise ValueError("Unsupported template publication format")
        with zipfile.ZipFile(io.BytesIO(api.read(common[0]))) as shared:
            members(shared)
            resources = {name: shared.read(RESOURCE_ROOT + name) for name in ASSETS | {"schema.json"}}
    schema = json.loads(resources["schema.json"])
    if schema.get("templateId") != "taller-demo" or schema.get("templateVersion") != "v1" or set(schema.get("assetHashes", {})) != ASSETS:
        raise ValueError("Invalid template identity or manifest")
    for name in ASSETS:
        if sha(resources[name]) != schema["assetHashes"][name]:
            raise ValueError("Template checksum mismatch: " + name)
    rules = json.loads(resources["text-rules.json"])
    if rules["font"]["sha256"] != schema["assetHashes"]["fonts/NotoSans-Regular.ttf"]:
        raise ValueError("Font and text repertoire differ")
    with zipfile.ZipFile(directory / "frontend.zip") as frontend:
        members(frontend)
        for name, content in resources.items():
            if frontend.read("assets/" + RESOURCE_ROOT + name) != content:
                raise ValueError("Java and Angular templates differ: " + name)
    if profile is not None:resources["recognition-profile.json"]=profile
    bundle_hash = sha(resources["schema.json"])
    prefix = RESOURCE_ROOT + ("bundles/" + bundle_hash + "/" if raw_format == FORMAT else "")
    # Write only after every checksum and both packages have been verified.
    if destination is not None:
        destination = Path(destination).resolve()
        if destination.is_symlink():
            raise ValueError("Symlink extraction destination")
        for name, content in resources.items():
            target = destination / name
            if target.is_symlink() or target.parent.is_symlink():
                raise ValueError("Symlink extraction path")
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(content)
    return {"result": "CANDIDATE_PASS" if pipeline_manifest and pipeline_manifest.get("buildKind")=="LOCAL_CANDIDATE" else "PASS",
            "featureSet": ["001","002"] if has_pipeline else ["001"],"documentPipelineFormat":"v1" if has_pipeline else None,
            "shared":pipeline_shared,"sourceRevision": revision, "format": raw_format,
            "bundleHash": bundle_hash, "prefix": prefix, "resources": len(resources),
            "formPdfSha256": schema["assetHashes"]["form.pdf"]}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", required=True)
    parser.add_argument("--expected-revision")
    parser.add_argument("--extract-assets")
    parser.add_argument("--require-feature",choices=["001","002"])
    parser.add_argument("--allow-local-candidate",action="store_true")
    args = parser.parse_args()
    print(json.dumps(inspect(args.directory, args.expected_revision, args.extract_assets,args.require_feature,args.allow_local_candidate)))
