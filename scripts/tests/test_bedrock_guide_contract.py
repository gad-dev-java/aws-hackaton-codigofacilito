import json,unittest
from pathlib import Path
from jsonschema import Draft202012Validator
ROOT=Path(__file__).resolve().parents[2]
def unique(pairs):
    result={}
    for key,value in pairs:
        if key in result:raise ValueError("duplicate property")
        result[key]=value
    return result
class BedrockGuideContractTest(unittest.TestCase):
    def test_example_and_adversarial_contract(self):
        schema=json.loads((ROOT/"contracts/bedrock-guide.schema.json").read_text(encoding="utf-8"))
        Draft202012Validator.check_schema(schema)
        validator=Draft202012Validator(schema)
        validator.validate(json.loads((ROOT/"contracts/bedrock-guide.example.json").read_text(encoding="utf-8")))
        cases=json.loads((ROOT/"tests/fixtures/model/guide-faults.json").read_text(encoding="utf-8"))["cases"]
        for case in cases:
            if case["kind"]!="MODEL_RESPONSE":continue
            with self.subTest(case=case["id"]):
                try: valid=validator.is_valid(json.loads(case["body"],object_pairs_hook=unique))
                except (ValueError,TypeError):valid=False
                self.assertEqual(case["jsonSchemaValid"],valid)
                self.assertFalse(case["applicationAccept"])
        # Schema validity does not establish semantic validity or a nontruncated stop reason.
        self.assertTrue(any(c.get("jsonSchemaValid") and not c["applicationAccept"] for c in cases))
