package com.pasoclaro.api.storage;

import com.pasoclaro.api.config.RuntimeSettings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component @Profile("local")
public class LocalPrivateObjectStore implements PrivateObjectStore {
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_./-]+");
    private final Path root;
    private final Clock clock;
    public LocalPrivateObjectStore(RuntimeSettings settings, Clock clock) {
        this.clock = clock;
        root = settings.objectRoot() == null || settings.objectRoot().isBlank()
                ? workspaceRoot().resolve(".local/objects") : Path.of(settings.objectRoot()).toAbsolutePath().normalize();
        try { Files.createDirectories(root); }
        catch (IOException e) { throw unavailable(e); }
    }
    private static Path workspaceRoot() {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            if (Files.isDirectory(current.resolve(".specify"))) return current;
            current = current.getParent();
        }
        throw new IllegalStateException("No se encontró la raíz local de PasoClaro");
    }
    private Path path(String key) {
        if (key == null || !KEY.matcher(key).matches() || key.startsWith("/")
                || key.contains("..") || key.contains("//")) throw new IllegalArgumentException("Clave privada inválida");
        Path result = root.resolve(key).normalize();
        if (!result.startsWith(root) || result.equals(root)) throw new IllegalArgumentException("Clave fuera del almacén");
        return result;
    }
    @Override public StoredObject put(String key, byte[] bytes, String mediaType) {
        return putWithMetadata(key,bytes,mediaType,java.util.Map.of());
    }
    private StoredObject putWithMetadata(String key,byte[] bytes,String mediaType,java.util.Map<String,String> extra) {
        Path folder = path(key);
        String version = UUID.randomUUID().toString();
        try {
            Files.createDirectories(folder);
            Path staging = folder.resolve(version + ".tmp");
            Files.write(staging, bytes);
            Files.move(staging, folder.resolve(version + ".bin"), StandardCopyOption.ATOMIC_MOVE);
            var metadata=new java.util.Properties();
            metadata.putAll(extra);
            metadata.setProperty("content-type",mediaType);
            metadata.setProperty("sha256",ObjectHashes.sha256(bytes));
            try(var out=Files.newOutputStream(folder.resolve(version+".meta"))){metadata.store(out,null);}
            Path headStaging = folder.resolve(version + ".head.tmp");
            Files.writeString(headStaging, version);
            Files.move(headStaging, folder.resolve("head"), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            return new StoredObject(key, version, ObjectHashes.sha256(bytes), bytes.length);
        } catch (IOException e) { throw unavailable(e); }
    }
    @Override public byte[] read(String key, String versionId) {
        UUID version = UUID.fromString(versionId);
        try { return Files.readAllBytes(path(key).resolve(version + ".bin")); }
        catch (IOException e) { throw unavailable(e); }
    }
    @Override public Optional<StoredObject> latest(String key) {
        Path folder = path(key);
        if (!Files.isRegularFile(folder.resolve("head"))) return Optional.empty();
        try {
            String version = UUID.fromString(Files.readString(folder.resolve("head"))).toString();
            byte[] bytes = read(key, version);
            return Optional.of(new StoredObject(key, version, ObjectHashes.sha256(bytes), bytes.length));
        } catch (IOException e) { throw unavailable(e); }
    }
    @Override public byte[] readBounded(String key,String versionId,int maximum) {
        if(maximum<1)throw new IllegalArgumentException("Límite inválido");
        var file=path(key).resolve(UUID.fromString(versionId)+".bin");
        try(var in=Files.newInputStream(file)) {
            if(Files.size(file)>maximum)throw new IllegalArgumentException("Objeto demasiado grande");
            byte[] result=in.readNBytes(maximum+1);
            if(result.length>maximum)throw new IllegalArgumentException("Objeto demasiado grande");
            return result;
        }catch(IOException e){throw unavailable(e);}
    }
    @Override public ObjectInfo headVersion(String key,String versionId) {
        var file=path(key).resolve(UUID.fromString(versionId)+".bin");
        try {
            var metadata=new java.util.Properties();
            var meta=path(key).resolve(versionId+".meta");
            if(Files.isRegularFile(meta))try(var in=Files.newInputStream(meta)){metadata.load(in);}
            var values=new java.util.LinkedHashMap<String,String>();
            for(String name:metadata.stringPropertyNames())values.put(name,metadata.getProperty(name));
            return new ObjectInfo(new StoredObject(key,versionId,values.get("sha256"),Files.size(file)),
                    values.getOrDefault("content-type","application/octet-stream"),values);
        }catch(IOException e){throw unavailable(e);}
    }
    @Override public StoredObject copyVersion(String sourceKey,String versionId,String destinationKey,String fingerprint) {
        if(!sourceKey.matches("uploads/[0-9a-f-]{36}/[0-9a-f-]{36}/original\\.(pdf|jpg|png)")
                || !destinationKey.matches("uploads/[0-9a-f-]{36}/[0-9a-f-]{36}/original\\.(pdf|jpg|png)")
                || !sourceKey.split("/")[1].equals(destinationKey.split("/")[1])
                || fingerprint==null || !fingerprint.matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("Copia documental inválida");
        var prior=latest(destinationKey);
        if(prior.isPresent()) {
            var info=headVersion(destinationKey,prior.get().versionId());
            if(fingerprint.equals(info.metadata().get("copy-fingerprint"))
                    && versionId.equals(info.metadata().get("source-version")))return info.object();
            throw new IllegalStateException("Destino de copia incompatible");
        }
        var source=headVersion(sourceKey,versionId);
        var metadata=new java.util.LinkedHashMap<>(source.metadata());
        metadata.put("copy-fingerprint",fingerprint);metadata.put("source-version",versionId);
        return putWithMetadata(destinationKey,readBounded(sourceKey,versionId,5242880),source.mediaType(),metadata);
    }
    @Override public boolean versionsEmpty(String prefix,com.pasoclaro.api.persistence.CleanupBudget budget){
        if(!prefix.matches("(exports|uploads|analyses)/[0-9a-fA-F-]{36}/"))throw new IllegalArgumentException("Prefijo inválido");
        budget.remaining();Path folder=path(prefix);
        if(!Files.exists(folder))return true;
        try(var files=Files.walk(folder)){return files.noneMatch(Files::isRegularFile);}
        catch(IOException error){return false;}
    }
    @Override public boolean deleteVersions(String prefix, Instant deadline) {
        if (!prefix.matches("(exports|uploads|analyses)/[0-9a-fA-F-]{36}/")) throw new IllegalArgumentException("Prefijo de sesión inválido");
        Path folder = path(prefix);
        if (!Files.exists(folder)) return true;
        try (var files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                if (!clock.instant().isBefore(deadline)) return false;
                Files.deleteIfExists(file);
            }
            return true;
        } catch (IOException e) { return false; }
    }
    private static IllegalStateException unavailable(IOException error) {
        return new IllegalStateException("Almacén privado local no disponible", error);
    }
}
