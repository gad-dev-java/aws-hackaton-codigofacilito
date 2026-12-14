package com.pasoclaro.worker.analysis;

import com.pasoclaro.common.document.*;
import com.pasoclaro.worker.storage.WorkerObjectStore;
import com.pasoclaro.worker.storage.S3WorkerObjectStore;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;

/** Performs no OCR, image rasterization, script execution, link resolution or answer import. */
public final class DocumentPreflight {
    public static final int MAX_BYTES=5*1024*1024;
    private final WorkerObjectStore objects;
    public DocumentPreflight(WorkerObjectStore objects){this.objects=objects;}
    public record Verified(ObjectReference original,int pageCount){
        @Override public String toString(){return "Verified[pageCount="+pageCount+"]";}
    }
    private DocumentRejectedException reject(String code){return new DocumentRejectedException(code);}
    public Verified verify(InputDocument document){
        var ref=Objects.requireNonNull(document.original(),"Falta la versión vinculada");
        if(!document.uploadKey().equals(ref.key()))throw reject("UNSUPPORTED_FILE_TYPE");
        var head=objects.head(ref);
        if(!ref.versionId().equals(head.versionId()))throw new IllegalStateException("Versión privada no coincide");
        long size=head.sizeBytes();
        if(size==0)throw reject("EMPTY_FILE");
        if(size>MAX_BYTES)throw reject("FILE_TOO_LARGE");
        if(size!=document.declaredSizeBytes() || size!=ref.sizeBytes())throw reject("FILE_SIZE_MISMATCH");
        if(!document.contentType().equals(head.contentType()))throw reject("UNSUPPORTED_FILE_TYPE");
        byte[] bytes=objects.readBounded(ref,MAX_BYTES);
        if(bytes.length==0)throw reject("EMPTY_FILE");
        if(bytes.length!=size)throw reject("FILE_SIZE_MISMATCH");
        switch(document.contentType()){
            case "application/pdf" -> pdf(bytes);
            case "image/jpeg","image/png" -> image(bytes,document.contentType());
            default -> throw reject("UNSUPPORTED_FILE_TYPE");
        }
        return new Verified(new ObjectReference(ref.key(),ref.versionId(),S3WorkerObjectStore.hash(bytes),bytes.length),1);
    }
    private void pdf(byte[] bytes){
        if(bytes.length<8 || bytes[0]!='%' || bytes[1]!='P' || bytes[2]!='D' || bytes[3]!='F' || bytes[4]!='-')
            throw reject("UNSUPPORTED_FILE_TYPE");
        Path temporary=null;
        try{
            temporary=Files.createTempFile("pasoclaro-preflight-",".pdf");
            Files.write(temporary,bytes);
            try(var pdf=Loader.loadPDF(temporary.toFile())){
                if(pdf.isEncrypted())throw reject("ENCRYPTED_PDF");
                COSBase acro=pdf.getDocumentCatalog().getCOSObject().getDictionaryObject(COSName.ACRO_FORM);
                if(acro instanceof COSDictionary form && form.getDictionaryObject(COSName.XFA)!=null)throw reject("UNSUPPORTED_FILE_TYPE");
                if(pdf.getNumberOfPages()!=1)throw reject("MULTIPLE_PAGES");
                var page=pdf.getPage(0);var media=page.getMediaBox();
                double w=media.getWidth()*page.getUserUnit(),h=media.getHeight()*page.getUserUnit();
                if(!Double.isFinite(w) || !Double.isFinite(h) || w<=0 || h<=0 || w>2880 || h>2880 || w>9000 || h>9000)
                    throw reject("UNREADABLE_DOCUMENT");
            }
        }catch(InvalidPasswordException encrypted){throw reject("ENCRYPTED_PDF");}
        catch(IOException | IllegalArgumentException malformed){throw reject("UNSUPPORTED_FILE_TYPE");}
        finally{
            if(temporary!=null)try{Files.deleteIfExists(temporary);}catch(IOException cleanup){throw new IllegalStateException("No se pudo borrar el temporal privado");}
        }
    }
    private void image(byte[] bytes,String contentType){
        boolean png=bytes.length>=24 && Arrays.equals(Arrays.copyOf(bytes,8),new byte[]{(byte)137,80,78,71,13,10,26,10});
        boolean jpg=bytes.length>=4 && (bytes[0]&255)==255 && (bytes[1]&255)==216 && (bytes[2]&255)==255;
        if(("image/png".equals(contentType)&&!png) || ("image/jpeg".equals(contentType)&&!jpg))throw reject("UNSUPPORTED_FILE_TYPE");
        if(png)pngChunks(bytes);
        if(jpg && ((bytes[bytes.length-2]&255)!=255 || (bytes[bytes.length-1]&255)!=217))throw reject("UNSUPPORTED_FILE_TYPE");
        try(var input=new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))){
            var readers=ImageIO.getImageReaders(input);
            if(!readers.hasNext())throw reject("UNSUPPORTED_FILE_TYPE");
            var reader=readers.next();
            try{
                reader.setInput(input,true,true);
                String format=reader.getFormatName();
                if(("image/png".equals(contentType)&&!"png".equalsIgnoreCase(format))
                        || ("image/jpeg".equals(contentType)&&!"jpeg".equalsIgnoreCase(format)))throw reject("UNSUPPORTED_FILE_TYPE");
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if(w<=0 || h<=0 || w>10000 || h>10000)throw reject("UNREADABLE_DOCUMENT");
            }finally{reader.dispose();}
        }catch(IOException | IllegalArgumentException malformed){throw reject("UNSUPPORTED_FILE_TYPE");}
    }
    private void pngChunks(byte[] bytes){
        int offset=8;boolean data=false;
        while(offset+12<=bytes.length){
            long length=Integer.toUnsignedLong(java.nio.ByteBuffer.wrap(bytes,offset,4).getInt());
            if(length>bytes.length-offset-12)throw reject("UNSUPPORTED_FILE_TYPE");
            int n=(int)length;var crc=new java.util.zip.CRC32();crc.update(bytes,offset+4,n+4);
            long expected=Integer.toUnsignedLong(java.nio.ByteBuffer.wrap(bytes,offset+8+n,4).getInt());
            if(crc.getValue()!=expected)throw reject("UNSUPPORTED_FILE_TYPE");
            String type=new String(bytes,offset+4,4,java.nio.charset.StandardCharsets.US_ASCII);
            if("IDAT".equals(type))data=true;
            offset+=n+12;
            if("IEND".equals(type)){
                if(n!=0 || !data || offset!=bytes.length)throw reject("UNSUPPORTED_FILE_TYPE");
                return;
            }
        }
        throw reject("UNSUPPORTED_FILE_TYPE");
    }

}
