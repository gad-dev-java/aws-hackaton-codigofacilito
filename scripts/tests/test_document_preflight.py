import json, os, subprocess, tempfile, unittest, zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
class DocumentPreflightTest(unittest.TestCase):
    def observations(self):
        return {"outputs":{"PrivateBucketName":"private-test","SessionTableName":"sessions-test"},
            "physical":{"StackResourceDetail":{"PhysicalResourceId":"private-test"}},
            "model":{"modelDetails":{"modelId":"amazon.nova-lite-v1:0","modelLifecycle":{"status":"ACTIVE"},"inferenceTypesSupported":["ON_DEMAND"]}},
            "quota":{"AccountLimit":{"ConcurrentExecutions":10}},"bedrockQuotas":{"Quotas":[]},
            "budget":{"Budget":{"BudgetLimit":{"Amount":"10","Unit":"USD"},"TimeUnit":"MONTHLY","CostFilters":{},"CalculatedSpend":{"ActualSpend":{"Amount":"0.50"}}}},
            "notices":{"Notifications":[{"Threshold":n} for n in [50,80,100]]},
            "control":{"Item":{"enabled":{"BOOL":True},"analysisAttempts":{"N":"12"},"bedrockInvocations":{"N":"3"}}}}
    def run_offline(self,data,*extra):
        with tempfile.TemporaryDirectory() as temp:
            source=Path(temp)/"observed.json";output=Path(temp)/"report.json"
            source.write_text(json.dumps(data),encoding="utf-8")
            command=["pwsh","-NoProfile","-File",str(ROOT/"scripts/verify-document-services.ps1"),"-ObservationsPath",str(source),"-OutputPath",str(output),*extra]
            result=subprocess.run(command,capture_output=True,text=True,timeout=30)
            return result,json.loads(output.read_text(encoding="utf-8")) if output.exists() else None
    def test_offline_observations_pass_without_claiming_service_access(self):
        result,report=self.run_offline(self.observations())
        self.assertEqual(result.returncode,0,result.stderr);self.assertEqual(report["provenance"],"OFFLINE_OBSERVATIONS")
        self.assertNotIn("serviceProbe",report);self.assertEqual(report["bedrockRemaining"],17)
    def test_account_budget_without_optional_cost_filters_is_valid(self):
        data=self.observations();data["budget"]["Budget"].pop("CostFilters")
        result,report=self.run_offline(data)
        self.assertEqual(result.returncode,0,result.stderr)
        self.assertTrue(report["checks"]["accountBudget"])

    def test_wrong_bucket_budget_region_and_exhaustion_block(self):
        for field in ["bucket","budget","capacity","model"]:
            with self.subTest(field=field):
                data=self.observations()
                if field=="bucket":data["physical"]["StackResourceDetail"]["PhysicalResourceId"]="other"
                if field=="budget":data["budget"]["Budget"]["CostFilters"]={"TagKeyValue":["Project$PasoClaro"]}
                if field=="capacity":data["control"]["Item"]["bedrockInvocations"]["N"]="19"
                if field=="model":data["model"]["modelDetails"]["modelId"]="us.amazon.nova-lite-v1:0"
                result,report=self.run_offline(data)
                self.assertNotEqual(result.returncode,0);self.assertEqual(report["result"],"BLOCKED")
    def test_offline_input_cannot_trigger_a_cloud_probe(self):
        result,report=self.run_offline(self.observations(),"-RunServiceProbe")
        self.assertNotEqual(result.returncode,0);self.assertIsNone(report)
    def test_security_storage_observations_reject_residual_versions(self):
        from datetime import datetime, timedelta, timezone
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);outputs=root/"outputs.json";observed=root/"observed.json";report=root/"report.json"
            outputs.write_text(json.dumps({"PublishedRevision":"a"*40}),encoding="utf-8")
            now=datetime.now(timezone.utc);revoked=now-timedelta(seconds=200);cutoff=revoked+timedelta(seconds=110)
            expiry=int((now+timedelta(days=1)).timestamp())
            data={"http":{"result":"HTTP_PASS_PENDING_STORAGE_AUDIT"},"logsRedacted":True,"genericPreserved":True,"monotonicCounters":True,
                "markers":[{"sessionId":str(i),"expectedExpiresAt":expiry,"dependentRows":0,"remainingVersions":0,
                    "item":{"PK":{"S":"SESSION#"+str(i)},"SK":{"S":"META"},"sessionId":{"S":str(i)},"tokenHash":{"S":"a"*64},
                        "accessState":{"S":"REVOKED"},"expiresAt":{"N":str(expiry)},"revokedAt":{"S":revoked.isoformat()},
                        "cleanupNotBefore":{"S":cutoff.isoformat()},"cleanupState":{"S":"COMPLETE"},"stateVersion":{"N":"3"}}} for i in range(4)]}
            command=["pwsh","-NoProfile","-File",str(ROOT/"scripts/verify-document-security.ps1"),
                "-OutputsPath",str(outputs),"-OutputPath",str(report),"-ObservationsPath",str(observed)]
            for residual in [0,1]:
                data["markers"][0]["remainingVersions"]=residual;observed.write_text(json.dumps(data),encoding="utf-8")
                result=subprocess.run(command,capture_output=True,text=True,timeout=30)
                self.assertEqual(result.returncode,0 if residual==0 else 1,result.stderr)
                self.assertEqual(json.loads(report.read_text())["provenance"],"OFFLINE_OBSERVATIONS")
    def test_cli_compiles_and_runs_shared_service_from_worker_zip_without_aws(self):
        archive=ROOT/"backend/worker/target/pasoclaro-worker-lambda.zip"
        if not archive.exists():self.skipTest("Worker ZIP is checked after Maven package in CI")
        home=os.environ.get("JAVA_HOME")
        self.assertTrue(home,"JAVA_HOME21 is required for the packaged CLI proof")
        binary=Path(home)/"bin";suffix=".exe" if os.name=="nt" else ""
        with tempfile.TemporaryDirectory() as temp:
            runtime=Path(temp)/"worker";runtime.mkdir()
            with zipfile.ZipFile(archive) as z:z.extractall(runtime)
            classes=Path(temp)/"classes";classes.mkdir();output=Path(temp)/"result.json"
            cp=str(runtime)+os.pathsep+str(runtime/"lib/*")
            subprocess.run([str(binary/("javac"+suffix)),"-encoding","UTF-8","-cp",cp,"-d",str(classes),str(ROOT/"scripts/PrepareDemoGuide.java")],check=True,capture_output=True,timeout=60)
            env=dict(os.environ,AWS_EC2_METADATA_DISABLED="true")
            subprocess.run([str(binary/("java"+suffix)),"-cp",str(classes)+os.pathsep+cp,"PrepareDemoGuide","--mode","self-test","--output",str(output)],check=True,capture_output=True,env=env,timeout=60)
            report=json.loads(output.read_text());self.assertEqual(report["provenance"],"CONTROLLED_PORTS_NO_AWS")
            self.assertEqual(report["modelCalls"],1);self.assertTrue(report["cacheHitOnSecond"])
            self.assertTrue(report["invalidRejected"]);self.assertEqual(report["validatedItems"],6)
if __name__=="__main__":unittest.main()
