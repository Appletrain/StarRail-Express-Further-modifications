package com.habitrain.core.api.role.v3;

import com.habitrain.core.api.role.v3.client.RoleClientBindings;
import io.wifi.starrailexpress.api.registry.RoleClientBootstrap;

@FunctionalInterface
public interface RoleClientBehaviorBootstrap extends RoleClientBootstrap {
    void register(RoleClientBindings bindings);

    @Override default void register(RoleClientBootstrap.Context context) {
        register(context.service(RoleClientBindings.class));
    }
}
