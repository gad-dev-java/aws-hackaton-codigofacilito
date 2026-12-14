from pathlib import Path
import argparse,os,subprocess,uuid,zipfile,shutil
root=Path(__file__).resolve().parents[1]
java_home=os.environ.get("JAVA_HOME")
if java_home:
    java=Path(java_home)/"bin"/("java.exe" if os.name=="nt" else "java")
    javac=Path(java_home)/"bin"/("javac.exe" if os.name=="nt" else "javac")
else:
    compiler=shutil.which("javac")
    if not compiler:raise RuntimeError("Configura JDK21")
    javac=Path(compiler);java=javac.with_name("java.exe" if os.name=="nt" else "java")
version=subprocess.run([str(java),"-version"],capture_output=True,text=True,check=True)
if 'version "21.' not in version.stderr+version.stdout:raise RuntimeError("El probe requiere Java21")
parser=argparse.ArgumentParser();parser.add_argument("--zip",type=Path,default=root/"backend/worker/target/pasoclaro-worker-lambda.zip")
args=parser.parse_args()
runtime=root/".local/verification"/("worker-runtime-"+str(uuid.uuid4()))
runtime.mkdir(parents=True)
with zipfile.ZipFile(args.zip) as z:
    names=z.namelist()
    assert "com/pasoclaro/worker/WorkerApplication.class" in names
    assert "prompts/guia-formulario-v1.md" in names and "contracts/bedrock-guide.schema.json" in names
    assert any(n.startswith("lib/spring-cloud-function-adapter-aws-") for n in names)
    assert not any(any(x in n for x in ["tomcat-embed","spring-webmvc","spring-webflux","reactor-netty","spring-security","springdoc"]) for n in names)
    for entry in z.infolist():
        assert (runtime/entry.filename).resolve().is_relative_to(runtime.resolve()),entry.filename
    z.extractall(runtime)
classes=runtime/"probe";classes.mkdir()
cp=str(runtime)+os.pathsep+str(runtime/"lib/*")
subprocess.run([str(javac),"-encoding","UTF-8","-cp",cp,"-d",str(classes),str(root/"scripts/WorkerZipProbe.java")],check=True)
subprocess.run([str(java),"-cp",str(classes)+os.pathsep+cp,"WorkerZipProbe",
    str(root/"specs/002-captura-explicaciones/contracts/s3-event.example.json"),str(runtime)],check=True,timeout=60)
