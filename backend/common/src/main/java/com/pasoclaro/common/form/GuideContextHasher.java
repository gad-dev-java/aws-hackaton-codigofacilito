package com.pasoclaro.common.form;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
/** Length-prefixed resource bytes and sorted parameter names form an unambiguous context. */
public final class GuideContextHasher {
    private GuideContextHasher(){}
    public static Map<String,String> parameters(String region,String model,String mode,String prompt,int maxTokens,double temperature,
            int maxInput,int maxCharacters,int maxWords,int maxAttempts){
        var result=new TreeMap<String,String>();
        result.put("region",region);result.put("modelId",model);result.put("inferenceMode",mode);result.put("promptVersion",prompt);
        result.put("language","es");result.put("maxTokens",String.valueOf(maxTokens));result.put("temperature",String.valueOf(temperature));
        result.put("maxInputCharacters",String.valueOf(maxInput));result.put("explanationMaxCharacters",String.valueOf(maxCharacters));
        result.put("explanationMaxWords",String.valueOf(maxWords));result.put("maxGenerationAttempts",String.valueOf(maxAttempts));
        return Collections.unmodifiableMap(result);
    }
    public static String hash(List<byte[]> resources,Map<String,String> parameters){
        try{
            var buffer=new ByteArrayOutputStream();var out=new DataOutputStream(buffer);
            out.writeUTF("pasoclaro-guide-context-v1");out.writeInt(resources.size());
            for(byte[] resource:resources){out.writeInt(resource.length);out.write(resource);}
            var ordered=new TreeMap<>(parameters);out.writeInt(ordered.size());
            for(var entry:ordered.entrySet()){
                for(String value:List.of(entry.getKey(),entry.getValue())){
                    byte[] bytes=value.getBytes(StandardCharsets.UTF_8);out.writeInt(bytes.length);out.write(bytes);
                }
            }
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(buffer.toByteArray()));
        }catch(IOException | NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
}
