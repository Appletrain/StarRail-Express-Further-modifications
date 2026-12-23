package com.habitrain.core.sync;

import com.google.gson.*;
import com.habitrain.core.api.PlayerSyncProvider;
import com.habitrain.core.config.JsonInputLimits;
import com.habitrain.core.persist.AtomicJsonFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

record JsonPlayerFiles(String id, Path directory) implements PlayerSyncProvider {
    @Override public Map<UUID, Long> discover(Path world) throws IOException {
        var result = new HashMap<UUID, Long>();
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) return result;
        try (var files = Files.newDirectoryStream(directory, "*.json")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (name.length() != 41 || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                try {
                    UUID uuid = UUID.fromString(name.substring(0, 36));
                    if (name.equals(uuid + ".json")) result.put(uuid, Files.getLastModifiedTime(file).toMillis());
                } catch (IllegalArgumentException ignored) { }
            }
        }
        return result;
    }
    private Path file(UUID uuid) throws IOException {
        Path path = directory.resolve(uuid + ".json");
        if (Files.isSymbolicLink(directory) || Files.isSymbolicLink(path)) throw new IOException("Linked player file");
        return path;
    }
    private void validate(UUID uuid, String json) throws IOException {
        var root = JsonParser.parseString(JsonInputLimits.check(json)).getAsJsonObject();
        JsonInputLimits.check(root);
        if (id.equals("stats") && !(root.get("stats") instanceof JsonObject)
                || id.equals("sre") && (!root.has("uuid") || !uuid.toString().equals(root.get("uuid").getAsString()))
                || id.equals("advancements") && !root.has("DataVersion")) throw new IOException("Invalid " + id);
    }
    @Override public Snapshot read(Path world, UUID uuid) throws IOException {
        Path path = file(uuid);
        if (Files.notExists(path)) return null;
        if (Files.size(path) > SyncReplica.MAX_BYTES) throw new IOException("Oversize player file");
        String json = Files.readString(path);
        validate(uuid, json);
        return new Snapshot(Files.getLastModifiedTime(path).toMillis(), json);
    }
    @Override public void write(Path world, UUID uuid, String json) throws IOException {
        validate(uuid, json);
        if (!AtomicJsonFiles.writeString(file(uuid), json, StandardCharsets.UTF_8, true, true))
            throw new IOException("Cannot commit " + id);
    }
}
