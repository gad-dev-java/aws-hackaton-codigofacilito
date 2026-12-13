package com.pasoclaro.api.storage;

import com.pasoclaro.api.config.RuntimeSettings;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

class LocalPrivateObjectStoreTest {
    @TempDir Path root;
    @Test void versionsRemainReadableAndCleanupIsScoped() {
        Instant now = Instant.parse("2026-12-12T12:00:00Z");
        var store = new LocalPrivateObjectStore(
                new RuntimeSettings(null, null, null, root.toString(), null, true),
                Clock.fixed(now, ZoneOffset.UTC));
        String prefix = "exports/11111111-1111-4111-8111-111111111111/";
        String key = prefix + "test.pdf";
        var one = store.put(key, new byte[] {1, 2}, "application/pdf");
        var two = store.put(key, new byte[] {3, 4}, "application/pdf");
        assertThat(store.read(key, one.versionId())).containsExactly(1, 2);
        assertThat(store.read(key, two.versionId())).containsExactly(3, 4);
        assertThat(store.latest(key).orElseThrow()).isEqualTo(two);
        assertThat(store.deleteVersions(prefix, now.plusSeconds(2))).isTrue();
        assertThat(store.latest(key)).isEmpty();
        assertThatThrownBy(() -> store.put("../secret", new byte[0], "text/plain"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.deleteVersions("templates/", now.plusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
