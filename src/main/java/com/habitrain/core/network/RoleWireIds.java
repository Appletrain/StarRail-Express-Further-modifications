package com.habitrain.core.network;

import org.slf4j.LoggerFactory;

/** Existing transition and replay codecs reserve 128 characters. A prefix is not an identity. */
public final class RoleWireIds {
    private RoleWireIds() {}

    public static String display(String id) {
        if (id == null) return "";
        if (id.length() <= 128) return id;
        LoggerFactory.getLogger(RoleWireIds.class).warn(
                "Omitted role ID from display payload ({} characters, protocol limit 128)", id.length());
        return "";
    }
}
