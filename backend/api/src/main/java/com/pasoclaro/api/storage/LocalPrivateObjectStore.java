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
        Path folder = path(key);
        String version = UUID.randomUUID().toString();
        try {
            Files.createDirectories(folder);
            Path staging = folder.resolve(version + ".tmp");
            Files.write(staging, bytes);
            Files.move(staging, folder.resolve(version + ".bin"), StandardCopyOption.ATOMIC_MOVE);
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
    @Override public boolean deleteVersions(String prefix, Instant deadline) {
        if (!prefix.matches("exports/[0-9a-fA-F-]{36}/")) throw new IllegalArgumentException("Prefijo de sesión inválido");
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
