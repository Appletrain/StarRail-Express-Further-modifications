package com.habitrain.core.api.role.v3.client;

/** Read-only view of client behavior committed by the V3 bootstrap. */
public interface RoleClientExtensionApi {

    static RoleClientExtensionApi instance() {
        return com.habitrain.core.api.spi.RoleSpi.clientExtension();
    }

    /**
     * The provider mod ids whose client-extension registration committed
     * (audit P1-4). Reported in the handshake so the server can fail closed
     * when a required provider's client extensions are missing or failed to
     * load.
     */
    default java.util.Set<String> loadedProviderIds() {
        return java.util.Set.of();
    }

    java.util.Collection<RoleHudSpec> huds();

    java.util.List<RoleHudSpec> hudsFor(com.habitrain.core.api.role.v3.RoleKey role);

    java.util.Collection<RoleInstinctRule> instincts();

    java.util.List<RoleInstinctRule> instinctsFor(com.habitrain.core.api.role.v3.RoleKey viewerRole);

    java.util.Collection<RoleSkinSpec> skins();

    java.util.List<RoleSkinSpec> skinsFor(com.habitrain.core.api.role.v3.RoleKey role);

    java.util.Collection<RoleNameRenderRule> nameRenders();

    java.util.List<RoleNameRenderRule> nameRendersFor(com.habitrain.core.api.role.v3.RoleKey role);

    java.util.Collection<RoleHudWidget> hudWidgetsFor(com.habitrain.core.api.role.v3.RoleKey role);

    java.util.Collection<RoleScreenSpec> screens();

    java.util.List<RoleScreenSpec> screensFor(com.habitrain.core.api.role.v3.RoleKey role);

    boolean isFrozen();
}
