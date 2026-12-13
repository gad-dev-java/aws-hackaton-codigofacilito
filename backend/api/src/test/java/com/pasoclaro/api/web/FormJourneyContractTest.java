package com.pasoclaro.api.web;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = "pasoclaro.enforce-rate-limit=false")
@AutoConfigureMockMvc
@org.springframework.test.context.ContextConfiguration(initializers=com.pasoclaro.api.persistence.LocalTestDatabase.class)
class FormJourneyContractTest {
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @SuppressWarnings("unchecked")
    @Test void createConfirmEditExportAndPrivateDownload() throws Exception {
        var creation = mvc.perform(post("/api/v1/sessions").contentType("application/json")
                .content("{\"templateId\":\"taller-demo\",\"templateVersion\":\"v1\",\"inputMode\":\"EXAMPLE\"}"))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(jsonPath("$.accessToken").isString()).andReturn();
        Map<String,Object> created = json.readValue(creation.getResponse().getContentAsString(), Map.class);
        var session = (Map<String,Object>)created.get("session");
        String path = "/api/v1/sessions/" + session.get("sessionId"), token = "Bearer " + created.get("accessToken");
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenHash").doesNotExist()).andExpect(jsonPath("$.form.assetHashes").doesNotExist());
        String[][] values = {{"nombreCompleto","  Mari\u0301a Demo "},{"domicilio","Calle Ejemplo s/n"},
            {"distrito","centro"},{"taller","manualidades"},{"turno","manana"}};
        long revision = 0;
        String key = null, body = null;
        for (var field : values) {
            key = UUID.randomUUID().toString();
            body = json.writeValueAsString(Map.of("value",field[1],"confirmed",true,"expectedRevision",revision++));
            mvc.perform(patch(path + "/answers/" + field[0]).header("Authorization",token).header("Idempotency-Key",key)
                    .contentType("application/json").content(body)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.revision").value(revision));
        }
        mvc.perform(patch(path + "/answers/turno").header("Authorization",token).header("Idempotency-Key",key)
                .contentType("application/json").content(body)).andExpect(status().isOk())
                .andExpect(header().string("Idempotency-Replayed","true")).andExpect(jsonPath("$.revision").value(5));
        mvc.perform(patch(path + "/answers/distrito").header("Authorization",token).header("Idempotency-Key",UUID.randomUUID())
                .contentType("application/json").content("{\"value\":\"otro\",\"confirmed\":true,\"expectedRevision\":5}"))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(patch(path+"/answers/desconocido").header("Authorization",token).header("Idempotency-Key",UUID.randomUUID())
                .contentType("application/json").content("{\"value\":\"prueba\",\"confirmed\":true,\"expectedRevision\":5}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].fieldId").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.errors[0].code").value("UNKNOWN_FIELD"));
        var exported = mvc.perform(post(path + "/export").header("Authorization",token).header("Idempotency-Key",UUID.randomUUID())
                .contentType("application/json").content("{\"expectedRevision\":5,\"reviewConfirmed\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(5)).andReturn();
        Map<String,Object> resource = json.readValue(exported.getResponse().getContentAsString(),Map.class);
        byte[] pdf = mvc.perform(get("/api/v1"+resource.get("downloadPath")).header("Authorization",token))
                .andExpect(status().isOk()).andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Cache-Control","no-store")).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf,0,5,java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        mvc.perform(patch(path+"/answers/nombreCompleto").header("Authorization",token).header("Idempotency-Key",UUID.randomUUID())
                .contentType("application/json").content("{\"value\":\"François Demo\",\"confirmed\":true,\"expectedRevision\":5}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.export.status").value("OUTDATED"));
        mvc.perform(get("/api/v1"+resource.get("downloadPath")).header("Authorization",token))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EXPORT_OUTDATED"));
        mvc.perform(get("/api/v1"+resource.get("downloadPath"))
                .header("Authorization","Bearer "+new com.pasoclaro.api.security.SessionTokenService().issue().token()))
                .andExpect(status().isNotFound());
        mvc.perform(post(path+"/export").header("Authorization",token).header("Idempotency-Key",UUID.randomUUID())
                .contentType("application/json").content("{\"expectedRevision\":6,\"reviewConfirmed\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(6));
        mvc.perform(post("/api/v1/sessions").contentType("application/json").content("{\"inputMode\":\"UPLOAD\"}"))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(post("/api/v1/sessions").contentType("application/json")
                .content("{\"templateId\":\"taller-demo\",\"templateVersion\":\"v1\",\"inputMode\":\"EXAMPLE\",\"extra\":true}"))
                .andExpect(status().isBadRequest());
    }
}
