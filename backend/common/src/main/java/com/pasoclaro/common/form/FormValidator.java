package com.pasoclaro.common.form;

public interface FormValidator {
    Result validate(FormTemplateVersion template, String fieldId, String rawValue);
    record Result(boolean valid, String value, String displayValue, String code, String message) {
        public static Result accepted(String value, String displayValue) {
            return new Result(true, value, displayValue, null, null);
        }
        public static Result rejected(String code, String message) {
            return new Result(false, null, null, code, message);
        }
    }
}
