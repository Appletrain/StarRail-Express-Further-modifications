package com.habitrain.core.network;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RoleWireIdsTest {
    @Test void neverTransmitsAnotherRolesPrefix() {
        String registered = "a:" + "x".repeat(126);
        assertEquals(registered, RoleWireIds.display(registered));
        assertEquals("", RoleWireIds.display(registered + "a"));
        assertEquals("", RoleWireIds.display(null));
        assertEquals("beta:watch", RoleWireIds.display("beta:watch"));
    }
}
