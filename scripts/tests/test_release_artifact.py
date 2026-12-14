import hashlib
import importlib.util
import io
import json
import os
from pathlib import Path
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("release_artifact", ROOT / "scripts/verify-release-artifact.py")
release = importlib.util.module_from_spec(spec)
spec.loader.exec_module(release)


class ReleaseArtifactTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.directory = Path(self.temporary.name) / "artifact"
        self.directory.mkdir()
        self.assets = {name: (ROOT / "templates/taller-demo/v1" / name).read_bytes()
                       for name in release.ASSETS | {"schema.json"}}
        (self.directory / "source-revision.txt").write_text("a" * 40 + "\n", encoding="utf-8")
        (self.directory / "template.yaml").write_text("Resources: {}\n", encoding="utf-8")
        self.pack()

    def pack(self, legacy=False, duplicate=False, mismatch=False):
        jar = io.BytesIO()
        with zipfile.ZipFile(jar, "w") as archive:
            for name, data in self.assets.items():
                archive.writestr(release.RESOURCE_ROOT + name, data)
        with zipfile.ZipFile(self.directory / "pasoclaro-api-lambda.zip", "w") as archive:
            archive.writestr("com/pasoclaro/api/config/StreamLambdaHandler.class", b"fixture")
            archive.writestr("lib/common-test.jar", jar.getvalue())
            if duplicate:
                archive.writestr("lib/common-stale.jar", jar.getvalue())
            if not legacy:
                archive.writestr("template-assets-format.txt", release.FORMAT + "\n")
        with zipfile.ZipFile(self.directory / "frontend.zip", "w") as archive:
            for name, data in self.assets.items():
                archive.writestr("assets/" + release.RESOURCE_ROOT + name, b"different" if mismatch and name == "form.pdf" else data)
        self.checksums()

    def checksums(self):
        (self.directory / "SHA256SUMS").write_text("".join(
            hashlib.sha256((self.directory / name).read_bytes()).hexdigest() + "  " + name + "\n"
            for name in sorted(release.FILES)), encoding="utf-8")

    def test_extracts_artifact_resources_from_an_unrelated_checkout(self):
        unrelated = Path(self.temporary.name) / "other-checkout/templates/taller-demo/v1"
        unrelated.mkdir(parents=True)
        (unrelated / "schema.json").write_text('{"different":true}', encoding="utf-8")
        previous = Path.cwd()
        try:
            os.chdir(unrelated.parents[2])
            output = Path(self.temporary.name) / "extracted"
            result = release.inspect(self.directory, "a" * 40, output)
        finally:
            os.chdir(previous)
        self.assertEqual(result["resources"], 6)
        self.assertIn("/bundles/", result["prefix"])
        for name, data in self.assets.items():
            self.assertEqual((output / name).read_bytes(), data)

    def test_rejects_different_frontend_even_with_valid_outer_checksums(self):
        self.pack(mismatch=True)
        with self.assertRaisesRegex(ValueError, "Java and Angular templates differ"):
            release.inspect(self.directory)

    def test_rejects_duplicate_common_jar(self):
        self.pack(duplicate=True)
        with self.assertRaisesRegex(ValueError, "exactly one common JAR"):
            release.inspect(self.directory)

    def test_checksum_failure_writes_nothing(self):
        output = Path(self.temporary.name) / "extracted"
        (self.directory / "frontend.zip").write_bytes(b"tampered")
        with self.assertRaisesRegex(ValueError, "Release checksum mismatch"):
            release.inspect(self.directory, destination=output)
        self.assertFalse(output.exists())

    def test_legacy_artifact_keeps_its_original_prefix(self):
        self.pack(legacy=True)
        self.assertEqual(release.inspect(self.directory)["prefix"], release.RESOURCE_ROOT)

    def test_wrong_tag_is_rejected_before_extracting(self):
        with self.assertRaisesRegex(ValueError, "revision mismatch"):
            release.inspect(self.directory, "b" * 40)


class PipelineArtifactTest(unittest.TestCase):
    def setUp(self):
        self.temporary=tempfile.TemporaryDirectory();self.addCleanup(self.temporary.cleanup)
        self.directory=Path(self.temporary.name)/"pipeline";self.directory.mkdir();self.revision="a"*40
        self.assets={name:(ROOT/"templates/taller-demo/v1"/name).read_bytes() for name in release.ASSETS|{"schema.json","recognition-profile.json"}}
        self.pack()
    def zip(self,files):
        data=io.BytesIO()
        with zipfile.ZipFile(data,"w",zipfile.ZIP_DEFLATED) as z:
            for name,content in files.items():z.writestr(name,content)
        return data.getvalue()
    def pack(self,kind="CI",wrong_revision=False,changed_common=False,changed_prompt=False,missing_tool=False):
        common=self.zip({release.RESOURCE_ROOT+name:data for name,data in self.assets.items()})
        shared_paths={"promptSha256":("prompts/guia-formulario-v1.md",(ROOT/"prompts/guia-formulario-v1.md").read_bytes()),
            "guideSchemaSha256":("contracts/bedrock-guide.schema.json",(ROOT/"contracts/bedrock-guide.schema.json").read_bytes()),
            "demoConfigSha256":("demo-config.yaml",(ROOT/"infra/demo-config.yaml").read_bytes())}
        base={name:data for name,data in shared_paths.values()}
        api={**base,"source-revision.txt":self.revision.encode(),"lib/common-test.jar":common,
            "template-assets-format.txt":release.FORMAT.encode(),"com/pasoclaro/api/config/StreamLambdaHandler.class":b"fixture"}
        worker={**base,"source-revision.txt":("b"*40 if wrong_revision else self.revision).encode(),
            "lib/common-test.jar":common+(b"other-build" if changed_common else b""),
            "lib/spring-cloud-function-adapter-aws-test.jar":b"fixture","com/pasoclaro/worker/WorkerApplication.class":b"fixture"}
        if changed_prompt:worker["prompts/guia-formulario-v1.md"]=b"different prompt"
        for name,content in {"pasoclaro-api-lambda.zip":self.zip(api),"pasoclaro-worker-lambda.zip":self.zip(worker),
            "source-revision.txt":self.revision.encode(),"template.yaml":b"Resources: {}"}.items():(self.directory/name).write_bytes(content)
        web={"assets/"+release.RESOURCE_ROOT+name:data for name,data in self.assets.items()};web["assets/source-revision.txt"]=self.revision.encode()
        (self.directory/"frontend.zip").write_bytes(self.zip(web))
        hashes={name:release.sha((self.directory/name).read_bytes()) for name in release.FILES_002-{"release-manifest.json","verification-tools.zip"}}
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
        tools={name:b"CONTROLLED_ARTIFACT_FIXTURE" for name in required}
        tools["classes/PrepareDemoGuide.class"]=bytes.fromhex("cafebabe")+b"CONTROLLED_CLASS_FIXTURE"
        tools["classes/InspectPublicPdf.class"]=bytes.fromhex("cafebabe")+b"CONTROLLED_PDF_TOOL_FIXTURE"
        if missing_tool:tools.pop("scripts/document-fault-probe.mjs")
        tools["verification-tools-manifest.json"]=json.dumps({"format":"pasoclaro-verification-v1","sourceRevision":self.revision,
            "artifacts":dict(hashes),"files":{name:release.sha(data) for name,data in tools.items()}}).encode()
        (self.directory/"verification-tools.zip").write_bytes(self.zip(tools));hashes["verification-tools.zip"]=release.sha((self.directory/"verification-tools.zip").read_bytes())
        manifest={"manifestVersion":2,"sourceRevision":self.revision,"featureSet":["001","002"],"documentPipelineFormat":"v1",
            "templateAssetsFormat":release.FORMAT,"buildKind":kind,"files":hashes,
            "shared":{**{label:release.sha(data) for label,(_,data) in shared_paths.items()},
                "commonJarSha256":release.sha(common),"recognitionProfileSha256":release.sha(self.assets["recognition-profile.json"])}}
        (self.directory/"release-manifest.json").write_text(json.dumps(manifest),encoding="utf-8");self.checksums()
    def checksums(self):
        (self.directory/"SHA256SUMS").write_text("".join(release.sha((self.directory/name).read_bytes())+"  "+name+"\n" for name in sorted(release.FILES_002)),encoding="utf-8")
    def test_complete_same_revision_pipeline_extracts_its_seven_resources(self):
        result=release.inspect(self.directory,self.revision,require_feature="002",destination=Path(self.temporary.name)/"assets")
        self.assertEqual(result["featureSet"],["001","002"]);self.assertEqual(result["resources"],7);self.assertEqual(result["result"],"PASS")
    def test_local_candidate_never_qualifies_as_published_ci(self):
        self.pack(kind="LOCAL_CANDIDATE")
        with self.assertRaisesRegex(ValueError,"CI artifact"):release.inspect(self.directory,require_feature="002")
        self.assertEqual(release.inspect(self.directory,allow_candidate=True)["result"],"CANDIDATE_PASS")
    def test_mixed_revision_common_prompt_or_incomplete_tools_fail_before_writes(self):
        for option in ("wrong_revision","changed_common","changed_prompt","missing_tool"):
            with self.subTest(option=option):
                self.pack(**{option:True});destination=Path(self.temporary.name)/"never-created"
                with self.assertRaises(ValueError):release.inspect(self.directory,self.revision,destination,require_feature="002")
                self.assertFalse(destination.exists())
    def test_missing_worker_cannot_be_renamed_as_a_complete_release(self):
        (self.directory/"pasoclaro-worker-lambda.zip").unlink()
        with self.assertRaises((ValueError,FileNotFoundError)):release.inspect(self.directory,require_feature="002")
    def test_runtime_extraction_is_repeatable_and_rejects_another_artifact(self):
        spec=importlib.util.spec_from_file_location("runtime_extract",ROOT/"scripts/extract-release-runtime.py")
        extractor=importlib.util.module_from_spec(spec);spec.loader.exec_module(extractor)
        stage=Path(self.temporary.name)/"stage"
        self.assertEqual(extractor.extract(self.directory,stage,self.revision)["result"],"PASS")
        for relative in ["tools/classes/PrepareDemoGuide.class","worker-runtime/source-revision.txt","web/assets/source-revision.txt","assets/recognition-profile.json","infra/template.yaml"]:
            self.assertTrue((stage/relative).is_file(),relative)
        self.assertEqual(extractor.extract(self.directory,stage,self.revision)["result"],"PASS")
        (stage/"verified-runtime.json").write_text('{"manifestSha256":"different"}')
        with self.assertRaisesRegex(ValueError,"another artifact"):
            extractor.extract(self.directory,stage,self.revision)

    def test_duplicate_manifest_keys_are_rejected(self):
        file=self.directory/"release-manifest.json";raw=file.read_text();file.write_text(raw[:-1]+',"featureSet":["001","002"]}')
        self.checksums()
        with self.assertRaisesRegex(ValueError,"Duplicate JSON"):release.inspect(self.directory,require_feature="002")



if __name__ == "__main__":
    unittest.main()
