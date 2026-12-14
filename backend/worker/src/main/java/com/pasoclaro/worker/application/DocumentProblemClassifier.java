package com.pasoclaro.worker.application;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.KnownFormRecognizer;
import com.pasoclaro.worker.analysis.DocumentRejectedException;
import com.pasoclaro.worker.persistence.WorkerConsumptionRepository;
import java.util.*;
import software.amazon.awssdk.core.exception.*;
import software.amazon.awssdk.services.textract.model.*;
/** Classifies a safe code/action tuple; exception messages and bodies never become UI text. */
public final class DocumentProblemClassifier {
    public record Failure(DocumentStatus status,DocumentProblem problem){}
    private static final Set<String> REJECTED=Set.of("EMPTY_FILE","FILE_TOO_LARGE","FILE_SIZE_MISMATCH","ENCRYPTED_PDF",
        "MULTIPLE_PAGES","UNREADABLE_DOCUMENT","UNRECOGNIZED_FORM","INCONSISTENT_FORM","UNSUPPORTED_FILE_TYPE");
    public Failure classify(Throwable failure,InputDocument document){
        String code=failure instanceof DocumentRejectedException rejected?rejected.code():
            failure instanceof KnownFormRecognizer.Rejected rejected?rejected.code():
            failure instanceof BadDocumentException?"UNREADABLE_DOCUMENT":
            failure instanceof UnsupportedDocumentException?"UNSUPPORTED_FILE_TYPE":
            failure instanceof DocumentTooLargeException?"FILE_TOO_LARGE":null;
        if(code!=null && REJECTED.contains(code))return failure(DocumentStatus.REJECTED,code,false);
        boolean retained=document!=null && (document.original()!=null || document.retainedSource()!=null);
        boolean retryable=!(failure instanceof WorkerConsumptionRepository.Unavailable) &&
            (failure instanceof GuideGenerationService.Failed generated?generated.retryable():
             failure instanceof SdkServiceException sdk?sdk.isThrottlingException() || sdk.statusCode()>=500:
             failure instanceof SdkClientException);
        return failure(DocumentStatus.FAILED,"ANALYSIS_FAILED",retained && retryable);
    }
    private Failure failure(DocumentStatus status,String code,boolean retryable){
        return new Failure(status,new DocumentProblem(code,message(code),retryable,
            retryable?List.of("RETRY_ANALYSIS","CHOOSE_FILE","USE_EXAMPLE"):List.of("CHOOSE_FILE","USE_EXAMPLE")));
    }
    private String message(String code){
        return switch(code){
            case "EMPTY_FILE"->"El archivo está vacío. Elige otro archivo.";
            case "FILE_TOO_LARGE"->"El archivo supera los 5 MiB. Elige uno más pequeño.";
            case "FILE_SIZE_MISMATCH"->"El tamaño recibido no coincide. Vuelve a elegir el archivo.";
            case "ENCRYPTED_PDF"->"El PDF tiene contraseña. Usa una copia sin protección.";
            case "MULTIPLE_PAGES"->"El formulario debe tener una sola página.";
            case "UNREADABLE_DOCUMENT"->"No podemos leer todo el formulario. Usa una captura completa y más nítida.";
            case "UNRECOGNIZED_FORM"->"Este archivo no corresponde al formulario de demostración admitido.";
            case "INCONSISTENT_FORM"->"Las instrucciones son distintas de la versión admitida. Usa la plantilla de demostración.";
            case "UNSUPPORTED_FILE_TYPE"->"No podemos abrir este archivo. Usa JPG, PNG o PDF de una página.";
            default->"No pudimos preparar la guía. Tu avance confirmado se conserva.";
        };
    }
}
