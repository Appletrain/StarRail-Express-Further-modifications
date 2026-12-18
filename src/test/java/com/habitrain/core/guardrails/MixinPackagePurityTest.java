package com.habitrain.core.guardrails;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

class MixinPackagePurityTest {
    @Test
    void managedPackagesOnlyContainDeclaredMixinsAndFailFast() throws Exception {
        Path root = Path.of(com.habitrain.core.HabiTrainCore.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path resources = Path.of("src/main/resources");
        var metadata = JsonParser.parseString(Files.readString(resources.resolve("fabric.mod.json"))).getAsJsonObject();
        Set<String> configs = new HashSet<>();
        for (JsonElement entry : metadata.getAsJsonArray("mixins")) {
            configs.add(entry.isJsonObject() ? entry.getAsJsonObject().get("config").getAsString() : entry.getAsString());
        }
        assertTrue(configs.containsAll(List.of("habitrain_core.mixins.json",
                "habitrain_core.rest_area.mixins.json",
                "habitrain_core.client.mixins.json")), configs::toString);

        // Several configurations may share a package, so collect their declarations together.
        Set<String> packages = new HashSet<>();
        Set<String> declared = new HashSet<>();
        for (String config : configs) {
            var json = JsonParser.parseString(Files.readString(resources.resolve(config))).getAsJsonObject();
            assertTrue(json.getAsJsonObject("injectors").get("defaultRequire").getAsInt() >= 1, config);
            String pkg = json.get("package").getAsString();
            packages.add(pkg);
            for (String section : List.of("mixins", "client", "server")) {
                if (!json.has(section)) continue;
                for (JsonElement entry : json.getAsJsonArray(section)) {
                    String name = pkg + "." + entry.getAsString();
                    assertTrue(Files.isRegularFile(root.resolve(name.replace('.', '/') + ".class")), name);
                    declared.add(name);
                    // A config may declare the nested mixins of a marker class individually.
                    int inner = name.indexOf('$');
                    if (inner > 0) declared.add(name.substring(0, inner));
                }
            }
        }
        for (String pkg : packages) {
            try (var files = Files.walk(root.resolve(pkg.replace('.', '/')))) {
                for (Path file : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                    String relative = root.relativize(file).toString().replace(File.separatorChar, '.');
                    String fqcn = relative.substring(0, relative.length() - ".class".length());
                    int inner = fqcn.indexOf('$');
                    assertTrue(declared.contains(fqcn) || inner > 0 && declared.contains(fqcn.substring(0, inner)), fqcn);
                }
            }
        }
    }
}
