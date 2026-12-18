package com.habitrain.core.guardrails;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class HeadlessClinitPurityTest {
    @Test
    void allUiAndApiClassesInitializeWithoutBootstrap() throws Exception {
        Class<?> anchor = com.habitrain.core.HabiTrainCore.class;
        List<String> failures = new ArrayList<>();
        for (String name : List.of("api",
                "client/gui")) {
            Class<?> owner = name.equals("api") ? com.habitrain.core.api.CoreApi.class : anchor;
            Path root = Path.of(owner.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path path = root.resolve("com/habitrain/core/" + name);
            assertTrue(Files.exists(path), path::toString);
            try (var files = Files.walk(path)) {
                for (Path file : files.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                    String relative = root.relativize(file).toString().replace(File.separatorChar, '.');
                    String fqcn = relative.substring(0, relative.length() - ".class".length());
                    try {
                        Class.forName(fqcn, true, anchor.getClassLoader());
                    } catch (Throwable failure) {
                        failures.add(fqcn + " -> " + (failure.getCause() == null ? failure : failure.getCause()));
                        failure.printStackTrace();
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
    }
}
