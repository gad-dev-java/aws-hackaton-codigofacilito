import copy,importlib.util,unittest
from pathlib import Path
import yaml
ROOT=Path(__file__).resolve().parents[2]
spec=importlib.util.spec_from_file_location("document_contracts",ROOT/"scripts/verify-contracts.py")
module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
class DocumentContractsTest(unittest.TestCase):
    def setUp(self):
        self.root=yaml.safe_load((ROOT/"contracts/openapi.yaml").read_text(encoding="utf-8"))
        self.feature=yaml.safe_load((ROOT/"specs/002-captura-explicaciones/contracts/openapi.yaml").read_text(encoding="utf-8"))
    def test_supported_projection(self):module.validate_document_projection(self.root,self.feature)
    def test_missing_operation_rejected(self):
        del self.feature["paths"]["/sessions/{sessionId}/upload"]
        with self.assertRaises(ValueError):module.validate_document_projection(self.root,self.feature)
    def test_relaxed_guide_constraint_rejected(self):
        self.feature["components"]["schemas"]["GuideItem"]["properties"]["explanation"]["maxLength"]=99999
        with self.assertRaises(ValueError):module.validate_document_projection(self.root,self.feature)
