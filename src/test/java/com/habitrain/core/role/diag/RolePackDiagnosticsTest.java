package com.habitrain.core.role.diag;

import com.habitrain.core.api.role.v3.DiagnosticStatus;
import com.habitrain.core.api.role.v3.RoleKey;
import io.wifi.starrailexpress.api.registry.RoleDataPackReloadListener.Entry;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RolePackDiagnosticsTest {
    @Test void invalidDefinitionsRetainProvenanceWithoutExposingMutablePackData() {
        var bad = ResourceLocation.fromNamespaceAndPath("sample", "bad");
        var valid = ResourceLocation.fromNamespaceAndPath("sample", "ok");
        var rows = RoleDiagnosticsImpl.invalidPacks(List.of(
                new Entry(valid, "ACTIVE", List.of("original"), "provider", "", null, null),
                new Entry(bad, "INVALID", List.of("original", "override"), "provider",
                        "unknown skill handler", null, null)));
        assertEquals(1, rows.size());
        var row = rows.getFirst();
        assertEquals(DiagnosticStatus.INVALID, row.status());
        assertEquals(RoleKey.of(bad), row.target());
        assertEquals("provider", row.providerId());
        assertEquals("original -> override", row.enabledSource());
        assertEquals("unknown skill handler", row.message());
        assertThrows(UnsupportedOperationException.class, rows::clear);
        assertTrue(RoleDiagnosticsImpl.invalidPacks(List.of()).isEmpty());
    }
}
