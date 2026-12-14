package com.pasoclaro.worker.analysis;
import com.pasoclaro.common.form.*;
import java.util.List;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
/** Strict transport parser; the shared validator remains independent of Jackson and AWS. */
public final class GeneratedGuideCodec {
    private final JsonMapper json=JsonMapper.builder(JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    public GeneratedGuide decode(String body,String stopReason,List<FormField> fields){
        if(body==null || body.length()>12000)throw new GeneratedGuideValidator.Invalid();
        try{return new GeneratedGuideValidator().validate(json.readValue(body,Object.class),fields,stopReason);}
        catch(GeneratedGuideValidator.Invalid invalid){throw invalid;}
        catch(RuntimeException invalid){throw new GeneratedGuideValidator.Invalid();}
    }
    public byte[] encode(GeneratedGuide guide){return json.writeValueAsBytes(guide);}
}
