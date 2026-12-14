package com.pasoclaro.worker.persistence;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

public final class WorkerValues {
    private WorkerValues() {}
    public static AttributeValue value(Object value) {
        if (value == null) return AttributeValue.builder().nul(true).build();
        if (value instanceof String s) return AttributeValue.builder().s(s).build();
        if (value instanceof Boolean b) return AttributeValue.builder().bool(b).build();
        if (value instanceof Number n) return AttributeValue.builder().n(n.toString()).build();
        if (value instanceof Map<?, ?> map) {
            Map<String, AttributeValue> result = new LinkedHashMap<>();
            map.forEach((key, item) -> result.put(key.toString(), value(item)));
            return AttributeValue.builder().m(result).build();
        }
        if (value instanceof List<?> list) {
            return AttributeValue.builder().l(list.stream().map(WorkerValues::value).toList()).build();
        }
        throw new IllegalArgumentException("Tipo no persistible");
    }
    public static Object plain(AttributeValue value) {
        if (Boolean.TRUE.equals(value.nul())) return null;
        if (value.s() != null) return value.s();
        if (value.n() != null) return value.n().matches("-?\\d+")
                ? Long.valueOf(value.n()) : new BigDecimal(value.n());
        if (value.bool() != null) return value.bool();
        if (value.hasM()) return plainMap(value.m());
        if (value.hasL()) return value.l().stream().map(WorkerValues::plain).toList();
        throw new IllegalArgumentException("Atributo no admitido");
    }
    public static Map<String, Object> plainMap(Map<String, AttributeValue> map) {
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((key, value) -> result.put(key, plain(value)));
        return result;
    }
    public static Map<String, AttributeValue> attributeMap(Map<String, ?> map) {
        Map<String, AttributeValue> result = new LinkedHashMap<>();
        map.forEach((key, item) -> result.put(key, value(item)));
        return result;
    }
}
