package com.pasoclaro.worker.analysis;
import com.pasoclaro.common.document.*;
import com.pasoclaro.worker.storage.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.encryption.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentPreflightTest {
    byte[] pdf(int pages,boolean encrypted,boolean xfa) throws Exception{
        try(var doc=new PDDocument();var out=new ByteArrayOutputStream()){
            for(int i=0;i<pages;i++)doc.addPage(new PDPage());
            if(xfa){var form=new COSDictionary();form.setItem(COSName.XFA,new COSString("not executed"));doc.getDocumentCatalog().getCOSObject().setItem(COSName.ACRO_FORM,form);}
            if(encrypted)doc.protect(new StandardProtectionPolicy("owner","secret",new AccessPermission()));
            doc.save(out);return out.toByteArray();
        }
    }
    byte[] image(String type,int width) throws Exception{
        var out=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(width,2,BufferedImage.TYPE_INT_RGB),type,out);return out.toByteArray();
    }
    InputDocument document(byte[] bytes,String type){
        UUID session=UUID.randomUUID(),id=UUID.randomUUID();String key="uploads/"+session+"/"+id+"/original."+("application/pdf".equals(type)?"pdf":"image/png".equals(type)?"png":"jpg");
        return InputDocument.builder().sessionId(session).documentId(id).uploadKey(key).contentType(type).declaredSizeBytes(bytes.length)
            .original(new ObjectReference(key,"exact-version",null,bytes.length)).build();
    }
    WorkerObjectStore store(InputDocument d,byte[] bytes){
        var port=mock(WorkerObjectStore.class);
        when(port.head(d.original())).thenReturn(new WorkerObjectStore.Head("exact-version",bytes.length,d.contentType(),Map.of()));
        when(port.readBounded(d.original(),DocumentPreflight.MAX_BYTES)).thenReturn(bytes);return port;
    }
    void rejected(byte[] bytes,String type,String code){
        var doc=document(bytes,type);var port=store(doc,bytes);
        assertThatThrownBy(()->new DocumentPreflight(port).verify(doc))
            .isInstanceOfSatisfying(DocumentRejectedException.class,e->assertThat(e.code()).isEqualTo(code));
        verify(port,never()).writeAnalysis(any(),any(),any());
    }
    @Test void acceptsReviewedPdfAndSupportedImagesWithHashOfExactVersion() throws Exception{
        var documents=List.of(Map.entry(Files.readAllBytes(Path.of("../../templates/taller-demo/v1/form.pdf")),"application/pdf"),
            Map.entry(image("png",20),"image/png"),Map.entry(image("jpeg",20),"image/jpeg"));
        for(var item:documents){
            var doc=document(item.getKey(),item.getValue());var port=store(doc,item.getKey());
            var result=new DocumentPreflight(port).verify(doc);
            assertThat(result.pageCount()).isEqualTo(1);
            assertThat(result.original().key()).isEqualTo(doc.original().key());
            assertThat(result.original().versionId()).isEqualTo("exact-version");
            assertThat(result.original().sha256()).isEqualTo(S3WorkerObjectStore.hash(item.getKey()));
            assertThat(doc.original().sha256()).isNull();
        }
    }
    @Test void rejectsProtectionXfaMultiplePagesCorruptionAndOversizeDimensions() throws Exception{
        rejected(pdf(1,true,false),"application/pdf","ENCRYPTED_PDF");
        rejected(pdf(1,false,true),"application/pdf","UNSUPPORTED_FILE_TYPE");
        rejected(pdf(2,false,false),"application/pdf","MULTIPLE_PAGES");
        rejected("%PDF-broken".getBytes(),"application/pdf","UNSUPPORTED_FILE_TYPE");
        rejected(image("png",20),"image/jpeg","UNSUPPORTED_FILE_TYPE");
        rejected(image("png",10001),"image/png","UNREADABLE_DOCUMENT");
        rejected(new byte[0],"application/pdf","EMPTY_FILE");
    }
    @Test void metadataSizeOrMimeMismatchRejectsBeforeDownloading() {
        var bytes="%PDF-fixture".getBytes();var doc=document(bytes,"application/pdf");
        for(var item:List.of(Map.entry(new WorkerObjectStore.Head("exact-version",5242881,"application/pdf",Map.of()),"FILE_TOO_LARGE"),
                Map.entry(new WorkerObjectStore.Head("exact-version",1,"application/pdf",Map.of()),"FILE_SIZE_MISMATCH"),
                Map.entry(new WorkerObjectStore.Head("exact-version",bytes.length,"image/png",Map.of()),"UNSUPPORTED_FILE_TYPE"))){
            var port=mock(WorkerObjectStore.class);when(port.head(doc.original())).thenReturn(item.getKey());
            assertThatThrownBy(()->new DocumentPreflight(port).verify(doc))
                .isInstanceOfSatisfying(DocumentRejectedException.class,e->assertThat(e.code()).isEqualTo(item.getValue()));
            verify(port,never()).readBounded(any(),anyInt());
        }
    }
}
