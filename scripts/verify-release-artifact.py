"""Verify a CI release and optionally extract its own template, never the checkout's."""
import argparse
import hashlib
import io
import json
from pathlib import Path, PurePosixPath
import re
import zipfile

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
    return names


def inspect(directory, expected_revision=None, destination=None):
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
    if set(checksums) != FILES:
        raise ValueError("Incomplete or unexpected release files")
    for name, expected in checksums.items():
        if sha((directory / name).read_bytes()) != expected:
            raise ValueError("Release checksum mismatch: " + name)
    revision = (directory / "source-revision.txt").read_text(encoding="utf-8").strip()
    if not re.fullmatch(r"[0-9a-f]{40}", revision) or expected_revision and revision != expected_revision:
        raise ValueError("Release revision mismatch")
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
    return {"result": "PASS", "sourceRevision": revision, "format": raw_format,
            "bundleHash": bundle_hash, "prefix": prefix, "resources": len(resources),
            "formPdfSha256": schema["assetHashes"]["form.pdf"]}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", required=True)
    parser.add_argument("--expected-revision")
    parser.add_argument("--extract-assets")
    args = parser.parse_args()
    print(json.dumps(inspect(args.directory, args.expected_revision, args.extract_assets)))
