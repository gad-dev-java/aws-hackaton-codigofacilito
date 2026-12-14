package com.pasoclaro.api.web.dto;
import java.util.Locale;
import java.util.UUID;
import jakarta.validation.constraints.*;
import java.lang.annotation.*;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import com.fasterxml.jackson.annotation.JsonProperty;
public final class DocumentRequests {
    private DocumentRequests(){}
    @ValidUpload
    public record Upload(@NotBlank String fileName,
            @NotBlank @Pattern(regexp="application/pdf|image/jpeg|image/png") String contentType,
            @NotNull @Min(1) @Max(5242880) Long fileSizeBytes,
            @JsonProperty(required=true) UUID expectedDocumentId) {
        @Override public String toString(){return "Upload[bytes="+fileSizeBytes+"]";}
    }
    @Target(ElementType.TYPE) @Retention(RetentionPolicy.RUNTIME)
    @Constraint(validatedBy=UploadValidator.class)
    public @interface ValidUpload {
        String message() default "Usa un nombre base y extensión que coincida con PDF, JPG/JPEG o PNG.";
        Class<?>[] groups() default {};
        Class<? extends Payload>[] payload() default {};
    }
    public static class UploadValidator implements ConstraintValidator<ValidUpload,Upload> {
        @Override public boolean isValid(Upload value,ConstraintValidatorContext context){
            if(value==null || valid(value))return true;
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("fileName").addConstraintViolation();
            return false;
        }
        private boolean valid(Upload value) {
            if(value.fileName()==null || value.contentType()==null || value.fileName().codePointCount(0,value.fileName().length())>120
                    || value.fileName().indexOf('/')>=0 || value.fileName().indexOf('\\')>=0
                    || value.fileName().codePoints().anyMatch(Character::isISOControl))return false;
            int dot=value.fileName().lastIndexOf('.');
            if(dot<1)return false;
            String extension=value.fileName().substring(dot+1).toLowerCase(Locale.ROOT);
            return switch(value.contentType()){
                case "application/pdf" -> extension.equals("pdf");
                case "image/jpeg" -> extension.equals("jpg") || extension.equals("jpeg");
                case "image/png" -> extension.equals("png");
                default -> false;
            };
        }
    }
    public record Retry(@NotNull UUID expectedDocumentId){}
    public record Example(@JsonProperty(required=true) UUID expectedDocumentId){}
}
