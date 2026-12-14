import com.pasoclaro.worker.WorkerApplication;
import com.pasoclaro.worker.analysis.*;
import com.pasoclaro.worker.application.GuideGenerationService;
import com.pasoclaro.worker.config.WorkerProperties;
import com.pasoclaro.worker.persistence.*;
import com.pasoclaro.worker.storage.*;
import com.pasoclaro.common.form.*;
import com.pasoclaro.common.document.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.builder.SpringApplicationBuilder;
import tools.jackson.databind.json.JsonMapper;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.textract.TextractClient;
import software.amazon.awssdk.services.textract.model.DetectDocumentTextRequest;

/** Operator-only CLI. Loaded with the exact extracted worker ZIP, never with an API endpoint. */
public final class PrepareDemoGuide {
    static final JsonMapper JSON=JsonMapper.builder().build();
    @org.springframework.context.annotation.Configuration
    public static class OperatorCredentials {
        static String command;
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        public software.amazon.awssdk.auth.credentials.AwsCredentialsProvider operatorCredentials(){
            return software.amazon.awssdk.auth.credentials.ProcessCredentialsProvider.builder().command(command).build();
        }
    }
    static List<RecognizedSource> sources(GuideResources resources){
        return resources.template().fields().stream().map(f->new RecognizedSource(f.id(),f.instruction().id(),
            f.instruction().text(),1,List.of(),100)).toList();
    }
    static byte[] probePng(byte[] source) throws java.io.IOException{
        try(var pdf=org.apache.pdfbox.Loader.loadPDF(source);var output=new java.io.ByteArrayOutputStream()){
            if(pdf.getNumberOfPages()!=1)throw new IllegalArgumentException("La prueba requiere una página");
            var image=new org.apache.pdfbox.rendering.PDFRenderer(pdf).renderImageWithDPI(0,110);
            if(!javax.imageio.ImageIO.write(image,"png",output))throw new IllegalStateException("No se generó el PNG de prueba");
            return output.toByteArray();
        }
    }
    static Map<String,Object> metadata(GuideResources resources,WorkerProperties config){
        var result=new LinkedHashMap<String,Object>();
        try(var input=WorkerApplication.class.getResourceAsStream("/source-revision.txt")){
            result.put("sourceRevision",input==null?"UNSTAMPED_LOCAL_CANDIDATE":new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).strip());
        }catch(java.io.IOException failure){throw new IllegalStateException("No se pudo leer la revisión");}
        result.put("region",config.aws().region());result.put("modelId",config.ai().modelId());
        result.put("promptVersion",config.ai().promptVersion());result.put("contextHash",resources.contextHash());
        result.put("profileSha256",resources.profileHash());result.put("sourcePdfSha256",resources.assetHash());
        result.put("maxTokens",config.ai().maxOutputTokens());result.put("temperature",config.ai().temperature());
        return result;
    }
    public static void main(String[] args){
        try{run(args);}catch(Exception failure){
            // No raw service errors, request bodies, credentials, tokens or presigned URLs.
            System.err.println("BLOCKED: "+failure.getClass().getSimpleName());System.exit(1);
        }
    }
    static void run(String[] args) throws Exception{
        var flags=new LinkedHashMap<String,String>();
        for(int i=0;i<args.length;i+=2){
            if(i+1>=args.length || !Set.of("--mode","--table","--bucket","--output","--aws-executable","--expected-guide-sha").contains(args[i])
                    || flags.put(args[i],args[i+1])!=null)throw new IllegalArgumentException("Argumentos inválidos");
        }
        String mode=flags.get("--mode");
        if(!Set.of("describe","self-test","probe","prepare","verify").contains(mode))throw new IllegalArgumentException("Modo requerido");
        boolean cloud=mode.equals("probe") || mode.equals("prepare") || mode.equals("verify");
        var boot=new ArrayList<String>(List.of("--spring.main.banner-mode=off","--logging.level.root=OFF"));
        if(cloud){
            if(!"hackaton-aws-codigo-facilito".equals(System.getenv("AWS_PROFILE"))
                    || flags.get("--table")==null || !flags.get("--table").matches("[A-Za-z0-9_.-]{3,255}")
                    || flags.get("--bucket")==null || !flags.get("--bucket").matches("[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]"))
                throw new IllegalArgumentException("Perfil y recursos verificados requeridos");
            Path executable=Path.of(Objects.requireNonNull(flags.get("--aws-executable")));
            if(!executable.isAbsolute() || !Files.isRegularFile(executable) || executable.toString().indexOf(34)>=0
                    || executable.toString().chars().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("EjecutableAWS verificado requerido");
            OperatorCredentials.command=String.valueOf((char)34)+executable+(char)34+" configure export-credentials --profile hackaton-aws-codigo-facilito --region us-east-2 --format process --no-cli-pager";
            boot.add("--pasoclaro.table-name="+flags.get("--table"));boot.add("--pasoclaro.bucket-name="+flags.get("--bucket"));
        }
        var application=new SpringApplicationBuilder(WorkerApplication.class).profiles(cloud?"lambda":"local-test");
        if(cloud)application.sources(OperatorCredentials.class);
        try(var context=application.run(boot.toArray(String[]::new))){
            var resources=context.getBean(GuideResources.class);var config=context.getBean(WorkerProperties.class);
            var report=metadata(resources,config);
            if(cloud && !report.get("sourceRevision").toString().matches("[a-f0-9]{40}"))
                throw new IllegalStateException("El worker no identifica una revisión verificable");
            if(mode.equals("self-test"))report.putAll(selfTest(resources,config));
            if(mode.equals("probe")){
                byte[] pdf=Objects.requireNonNull(PrepareDemoGuide.class.getResourceAsStream("/templates/taller-demo/v1/form.pdf")).readAllBytes();
                var ocr=context.getBean(TextractClient.class).detectDocumentText(DetectDocumentTextRequest.builder()
                    .document(software.amazon.awssdk.services.textract.model.Document.builder().bytes(SdkBytes.fromByteArray(probePng(pdf))).build()).build());
                // This is a permission/service probe; full corpus recognition is a later release verification.
                if(ocr.blocks().isEmpty())throw new IllegalStateException("OCR sin texto");
                report.put("textractCalls",1);report.put("textractBlocks",ocr.blocks().size());
                var generated=context.getBean(BedrockGuideClient.class).invoke(Duration.ofSeconds(22),()->{});
                var diagnostic=Path.of(Objects.requireNonNull(flags.get("--output"))).toAbsolutePath().normalize();
                Files.createDirectories(diagnostic.getParent());
                Files.writeString(diagnostic.resolveSibling(diagnostic.getFileName()+".model-private.json"),
                    JSON.writeValueAsString(Map.of("contextHash",resources.contextHash(),"stopReason",generated.stopReason(),"text",generated.text(),"provenance","UNVERIFIED_GENERIC_MODEL_OUTPUT")));
                var guide=new GeneratedGuideCodec().decode(generated.text(),generated.stopReason(),resources.template().fields());
                report.put("bedrockCalls",1);report.put("usage",generated.usage());report.put("guide",guide);
                report.put("provenance","AWS_OPERATOR_PROBE");
            }
            if(mode.equals("verify")){
                String expected=flags.get("--expected-guide-sha");
                if(expected==null || !expected.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Hash revisado requerido");
                var entry=context.getBean(GuideCacheRepository.class).get(resources.identity()).orElseThrow();
                if(!"READY".equals(entry.status()) || entry.objectReference()==null || !expected.equals(entry.objectReference().sha256()))
                    throw new IllegalStateException("La caché no corresponde a la revisión");
                byte[] bytes=context.getBean(GenericGuideStore.class).read(resources.contextHash(),entry.objectReference());
                var guide=new GeneratedGuideCodec().decode(new String(bytes,java.nio.charset.StandardCharsets.UTF_8),"end_turn",resources.template().fields());
                report.put("guide",guide);report.put("objectReference",entry.objectReference());report.put("usage",entry.modelUsage());
                report.put("provenance","AWS_RELEASE_VERIFICATION");
            }
            if(mode.equals("prepare")){
                var result=context.getBean(GuideGenerationService.class).generate(sources(resources),Instant.now().plusSeconds(80),()->{});
                report.put("guide",result.guide());report.put("objectReference",result.object());
                report.put("cacheHit",result.cacheHit());report.put("usage",result.usage());
                report.put("provenance","AWS_RELEASE_PREPARATION");
            }
            report.put("result","PASS");
            Path output=Path.of(Objects.requireNonNull(flags.get("--output"))).toAbsolutePath().normalize();
            Files.createDirectories(output.getParent());Files.writeString(output,JSON.writeValueAsString(report));
            System.out.println("PASS: "+mode+" context="+resources.contextHash());
        }
    }
    /** Same service/codec/cache path with controlled ports, no AWS clients or external requests. */
    static Map<String,Object> selfTest(GuideResources resources,WorkerProperties config){
        try(var source=PrepareDemoGuide.class.getResourceAsStream("/templates/taller-demo/v1/form.pdf")){
            byte[] png=probePng(Objects.requireNonNull(source).readAllBytes());
            if(png.length<8 || png.length>5242880 || png[0]!=(byte)137 || png[1]!=80 || png[2]!=78 || png[3]!=71)
                throw new AssertionError("PNG de prueba inválido");
        }catch(java.io.IOException error){throw new IllegalStateException("No se pudo comprobar la imagen de prueba",error);}
        Clock clock=Clock.systemUTC();var calls=new AtomicInteger();var row=new GenericGuideCache[1];
        var bytes=new byte[1][];
        var cache=new GuideCacheRepository(null,"controlled-only",JSON,clock){
            public Optional<GenericGuideCache> get(Identity id){return Optional.ofNullable(row[0]);}
            public boolean acquire(Identity id,String owner,int seconds){
                if(row[0]!=null)return false;
                row[0]=new GenericGuideCache(id.contextHash(),"GENERATING",owner,clock.instant().plusSeconds(seconds).getEpochSecond(),
                    null,id.instructionIds(),id.modelId(),id.promptVersion(),null);return true;
            }
            public boolean publish(Identity id,String owner,ObjectReference ref,GenericGuideCache.ModelUsage usage){
                if(row[0]==null || !owner.equals(row[0].leaseOwner()))return false;
                row[0]=new GenericGuideCache(id.contextHash(),"READY",null,null,ref,id.instructionIds(),id.modelId(),id.promptVersion(),usage);return true;
            }
            public void release(Identity id,String owner){if(row[0]!=null && owner.equals(row[0].leaseOwner()))row[0]=null;}
        };
        var store=new GenericGuideStore(){
            public ObjectReference put(String hash,byte[] content){
                bytes[0]=content.clone();String sha=S3WorkerObjectStore.hash(content);
                return new ObjectReference("guides/"+hash+"/"+sha+".json","controlled-version",sha,content.length);
            }
            public byte[] read(String hash,ObjectReference ref){return bytes[0].clone();}
            public void delete(ObjectReference ref){bytes[0]=null;}
        };
        var consumption=new WorkerConsumptionRepository(null,"controlled-only",config){
            public void reserveBedrock(){if(calls.incrementAndGet()>20)throw new Unavailable();}
        };
        var client=new BedrockGuideClient(null,consumption,config,resources){
            public Result invoke(Duration budget,Runnable guard){
                guard.run();consumption.reserveBedrock();
                var guide=new GeneratedGuide("taller-demo","v1","es",resources.template().fields().stream()
                    .map(f->new GeneratedGuide.Item(f.id(),f.instruction().id(),f.instruction().text())).toList());
                return new Result(JSON.writeValueAsString(guide),"end_turn",new GenericGuideCache.ModelUsage(10,20,30));
            }
        };
        var service=new GuideGenerationService(cache,store,client,resources,config,clock,UUID::randomUUID);
        var first=service.generate(sources(resources),clock.instant().plusSeconds(30),()->{});
        var second=service.generate(sources(resources),clock.instant().plusSeconds(30),()->{});
        if(first.cacheHit() || !second.cacheHit() || calls.get()!=1 || first.guide().items().size()!=6)
            throw new AssertionError("Caché/consumo/guía no corresponden");
        boolean rejected=false;
        try{new GeneratedGuideCodec().decode("{","end_turn",resources.template().fields());}
        catch(GeneratedGuideValidator.Invalid expected){rejected=true;}
        if(!rejected)throw new AssertionError("No valida salida");
        return Map.of("provenance","CONTROLLED_PORTS_NO_AWS","modelCalls",calls.get(),"cacheHitOnSecond",second.cacheHit(),"validatedItems",6,"invalidRejected",true);
    }
}
