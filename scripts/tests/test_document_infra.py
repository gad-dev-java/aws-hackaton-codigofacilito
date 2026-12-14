import copy,json,os,shutil,subprocess,tempfile,unittest
from pathlib import Path
import yaml
ROOT=Path(__file__).resolve().parents[2]
class Loader(yaml.SafeLoader):pass
def tag(loader,tag,node):
    value=loader.construct_scalar(node) if isinstance(node,yaml.ScalarNode) else loader.construct_sequence(node) if isinstance(node,yaml.SequenceNode) else loader.construct_mapping(node)
    return {tag:value}
Loader.add_multi_constructor("!",tag)
class DocumentInfrastructureTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):cls.template=yaml.load((ROOT/"infra/template.yaml").read_text(encoding="utf-8"),Loader=Loader)
    def test_private_stateful_identity_and_exact_notifications(self):
        r=self.template["Resources"];bucket=r["PrivateBucket"]
        self.assertNotIn("BucketName",bucket["Properties"])
        for name in ("PrivateBucket","SessionTable"):
            self.assertEqual(r[name]["DeletionPolicy"],"Retain");self.assertEqual(r[name]["UpdateReplacePolicy"],"Retain")
        self.assertEqual(bucket["DependsOn"],"DocumentInvokePermission")
        self.assertEqual(set(bucket["Properties"]["PublicAccessBlockConfiguration"].values()),{True})
        conditional=bucket["Properties"]["NotificationConfiguration"]["LambdaConfigurations"]["If"]
        self.assertEqual(conditional[0],"DocumentEventsEnabled");self.assertEqual(conditional[2],[])
        self.assertEqual(self.template["Parameters"]["EnableDocumentEvents"]["Default"],"false")
        notify=conditional[1]
        self.assertEqual(len(notify),1);self.assertEqual(notify[0]["Event"],"s3:ObjectCreated:*")
        self.assertEqual(notify[0]["Filter"]["S3Key"]["Rules"],[{"Name":"prefix","Value":"uploads/"}])
        permission=r["DocumentInvokePermission"]["Properties"]
        self.assertEqual(permission["SourceAccount"],{"Ref":"AWS::AccountId"})
        self.assertIn("ExistingPrivateBucketName",permission["SourceArn"]["Sub"])
        self.assertNotIn("PrivateBucket.Arn",json.dumps(permission))
        self.assertNotIn('"Ref": "PrivateBucket"',json.dumps(r["DocumentRole"]["Properties"]))
        self.assertNotIn('"GetAtt": "PrivateBucket.Arn"',json.dumps(r["DocumentRole"]["Properties"]))
        self.assertNotIn(chr(36)+"{PrivateBucket",json.dumps(r["DocumentRole"]["Properties"]))
        self.assertNotIn('"Ref": "PrivateBucket"',json.dumps(r["DocumentFunction"]["Properties"]))
        # Table, encryption and original lifecycle have not been replaced or widened to generic assets.
        rules=bucket["Properties"]["LifecycleConfiguration"]["Rules"]
        self.assertEqual({rule["Prefix"] for rule in rules},{"uploads/","analyses/","exports/"})
    def test_worker_limited_roles_budget_and_upload_browser_boundary(self):
        r=self.template["Resources"];worker=r["DocumentFunction"]["Properties"]
        self.assertEqual(worker["Timeout"],90);self.assertNotIn("ReservedConcurrentExecutions",worker)
        self.assertNotIn("Events",worker)
        self.assertEqual(worker["EventInvokeConfig"],{"MaximumRetryAttempts":0,"MaximumEventAgeInSeconds":120})
        role=json.dumps(r["DocumentRole"]["Properties"])
        self.assertNotIn("exports/",role);self.assertNotIn("transcribe",role);self.assertNotIn("polly",role)
        self.assertIn("amazon.nova-lite-v1:0",role)
        api=json.dumps(r["ApiRole"]["Properties"])
        self.assertNotIn("bedrock:",api);self.assertNotIn("textract:",api)
        cors=r["PrivateBucket"]["Properties"]["CorsConfiguration"]["CorsRules"][0]
        self.assertEqual(cors["AllowedMethods"],["POST"]);self.assertEqual(cors["AllowedHeaders"],["Content-Type"])
        self.assertNotIn("*",json.dumps(cors))
        headers=r["WebApp"]["Properties"]["CustomHeaders"]["Sub"]
        self.assertIn("ExistingPrivateBucketName",headers);self.assertNotIn("s3.*",headers)
        self.assertEqual(r["ProjectBudget"]["Properties"]["Budget"]["BudgetLimit"],{"Amount":10,"Unit":"USD"})
    def run_resolver(self,root,bucket="fixture-private-bucket"):
        inputs={"AwsProfile":"fixture","Region":"us-east-2","BudgetEmail":"fictional@example.invalid","UseReservedConcurrency":"false"}
        stacks={"Stacks":[{"StackName":"pasoclaro-demo","Outputs":[{"OutputKey":"PrivateBucketName","OutputValue":"fixture-private-bucket"}]}]}
        resource={"StackResourceDetail":{"StackName":"pasoclaro-demo","LogicalResourceId":"PrivateBucket","ResourceType":"AWS::S3::Bucket","PhysicalResourceId":bucket}}
        for name,value in (("inputs",inputs),("stacks",stacks),("bucket",resource)):
            (root/(name+".json")).write_text(json.dumps(value),encoding="utf-8")
        command=[shutil.which("pwsh"),"-NoProfile","-File",str(ROOT/"scripts/resolve-deployment-parameters.ps1"),
            "-InputPath",str(root/"inputs.json"),"-OutputPath",str(root/"parameters.json"),"-SourceRevision","a"*40,
            "-StackDescriptionPath",str(root/"stacks.json"),"-BucketResourcePath",str(root/"bucket.json")]
        return subprocess.run(command,capture_output=True,text=True)
    @unittest.skipUnless(shutil.which("pwsh"),"PowerShell unavailable; parameter CLI not executed")
    def test_resolver_accepts_only_matching_output_and_physical_bucket_without_aws_calls(self):
        with tempfile.TemporaryDirectory(prefix="pasoclaro-infra-") as directory:
            root=Path(directory);result=self.run_resolver(root)
            self.assertEqual(result.returncode,0,result.stderr)
            parameters=json.loads((root/"parameters.json").read_text(encoding="utf-8"))
            self.assertEqual(next(p["ParameterValue"] for p in parameters if p["ParameterKey"]=="ExistingPrivateBucketName"),"fixture-private-bucket")
            self.assertNotIn("fictional@example.invalid",result.stdout)
            (root/"parameters.json").unlink()
            rejected=self.run_resolver(root,"different-private-bucket")
            self.assertNotEqual(rejected.returncode,0);self.assertFalse((root/"parameters.json").exists())
