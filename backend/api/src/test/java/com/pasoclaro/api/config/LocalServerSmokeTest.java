package com.pasoclaro.api.config;

import java.net.URI;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class LocalServerSmokeTest {
    @Value("${local.server.port}") int port;
    @Test void localProfileStartsActualHttpServer() throws Exception {
        var response=HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/actuator/health")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }
}
