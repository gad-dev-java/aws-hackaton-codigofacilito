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


if __name__ == "__main__":
    unittest.main()
