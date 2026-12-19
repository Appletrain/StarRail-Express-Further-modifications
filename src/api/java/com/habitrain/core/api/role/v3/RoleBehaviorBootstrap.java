package com.habitrain.core.api.role.v3;

import io.wifi.starrailexpress.api.registry.RoleBootstrap;

/** Optional Core services for a data-backed SRE behavior, scoped to its Fabric provider. */
@FunctionalInterface
public interface RoleBehaviorBootstrap extends RoleBootstrap {
    void register(RoleBindings bindings);

    @Override default void register(RoleBootstrap.Context context) {
        register(context.service(RoleBindings.class));
    }
}
