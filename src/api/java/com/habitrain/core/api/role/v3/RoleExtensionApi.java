package com.habitrain.core.api.role.v3;

/** Query the installed Core role services. SRE owns provider discovery. */
public interface RoleExtensionApi {

    /** The process-wide platform instance (cached lazily inside {@code RoleSpi}). */
    static RoleExtensionApi instance() {
        return com.habitrain.core.api.spi.RoleSpi.extension();
    }

    String apiVersion();

    /**
     * Whether an optional capability adapter is bound this process
     * (design §18.4). Missing voicechat stays {@code false}.
     */
    default boolean supports(com.habitrain.core.api.role.v3.capability.RoleCapabilityKey key) {
        return com.habitrain.core.api.role.v3.capability.RoleCapabilityApi.instance().supports(key);
    }
}
