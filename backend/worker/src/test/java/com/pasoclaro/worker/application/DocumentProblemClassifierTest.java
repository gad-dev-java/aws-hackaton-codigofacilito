package com.pasoclaro.worker.application;
import com.pasoclaro.common.document.*;
import com.pasoclaro.worker.analysis.DocumentRejectedException;
import com.pasoclaro.worker.persistence.WorkerConsumptionRepository;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.textract.model.*;
import static org.assertj.core.api.Assertions.*;
class DocumentProblemClassifierTest {
    DocumentProblemClassifier classifier=new DocumentProblemClassifier();
    InputDocument retained=InputDocument.builder().original(new ObjectReference("uploads/fixture/source.pdf","version",null,100)).build();
    @Test void rejectsInvalidInputsWithoutRetryOrExceptionText(){
        for(String code:new String[]{"EMPTY_FILE","MULTIPLE_PAGES","ENCRYPTED_PDF","UNREADABLE_DOCUMENT","UNRECOGNIZED_FORM","INCONSISTENT_FORM"}){
            var failure=classifier.classify(new DocumentRejectedException(code),retained);
            assertThat(failure.status()).isEqualTo(DocumentStatus.REJECTED);
            assertThat(failure.problem().code()).isEqualTo(code);
            assertThat(failure.problem().retryable()).isFalse();
            assertThat(failure.problem().actions()).containsExactly("CHOOSE_FILE","USE_EXAMPLE");
        }
        assertThat(classifier.classify(BadDocumentException.builder().message("PRIVATE OCR BODY").build(),retained).problem().message()).doesNotContain("PRIVATE OCR BODY");
    }
    @Test void transientRetryNeedsRetainedSourceAndDeniedOrInvalidOutputDoesNotOfferRetry(){
        var network=SdkClientException.create("PRIVATE ENDPOINT");
        assertThat(classifier.classify(network,retained).problem().actions()).contains("RETRY_ANALYSIS");
        assertThat(classifier.classify(network,InputDocument.builder().build()).problem().retryable()).isFalse();
        for(Throwable error:new Throwable[]{AccessDeniedException.builder().statusCode(400).message("PRIVATE IAM DETAIL").build(),
                new GuideGenerationService.Failed(false),new WorkerConsumptionRepository.Unavailable(),new IllegalStateException("PRIVATE BODY")}){
            var problem=classifier.classify(error,retained).problem();
            assertThat(problem.retryable()).isFalse();assertThat(problem.actions()).doesNotContain("RETRY_ANALYSIS");
            assertThat(problem.message()).doesNotContain("PRIVATE");
        }
        assertThat(classifier.classify(TextractException.builder().statusCode(503).message("PRIVATE").build(),retained).problem().retryable()).isTrue();
    }
}
