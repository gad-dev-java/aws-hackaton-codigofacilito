package com.pasoclaro.api.storage;
import com.pasoclaro.api.config.RuntimeSettings;
import java.nio.file.Path;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;
class DocumentObjectStoreTest {
    @TempDir Path root;
    @Test void exactVersionCopyIsReconciledAndBoundedAndSessionScoped(){
        var now=Instant.parse("2026-12-13T18:00:00Z");
        var store=new LocalPrivateObjectStore(new RuntimeSettings(null,null,null,root.toString(),null,false),Clock.fixed(now,ZoneOffset.UTC));
        String prefix="uploads/11111111-1111-4111-8111-111111111111/";
        String source=prefix+"22222222-2222-4222-8222-222222222222/original.pdf",dest=prefix+"33333333-3333-4333-8333-333333333333/original.pdf";
        var first=store.put(source,new byte[]{1,2},"application/pdf");
        store.put(source,new byte[]{3,4},"application/pdf");
        var copy=store.copyVersion(source,first.versionId(),dest,"a".repeat(64));
        assertThat(store.readBounded(dest,copy.versionId(),2)).containsExactly(1,2);
        assertThat(store.copyVersion(source,first.versionId(),dest,"a".repeat(64))).isEqualTo(copy);
        assertThat(store.headVersion(dest,copy.versionId()).metadata()).containsEntry("copy-fingerprint","a".repeat(64));
        assertThatThrownBy(()->store.readBounded(dest,copy.versionId(),1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->store.copyVersion(source,first.versionId(),dest,"b".repeat(64))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->store.copyVersion(source,first.versionId(),dest.replace("11111111","44444444"),"a".repeat(64))).isInstanceOf(IllegalArgumentException.class);
        assertThat(store.deleteVersions(prefix,now.plusSeconds(3))).isTrue();
        assertThat(store.latest(dest)).isEmpty();
    }
}
