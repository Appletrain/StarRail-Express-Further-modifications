package com.habitrain.core.role.extension;

import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.action.RoleActionSpec;
import com.habitrain.core.api.role.v3.behavior.RoleHooks;
import com.habitrain.core.api.role.v3.behavior.RoleScope;
import com.habitrain.core.api.role.v3.capability.RoleChatPolicy;
import com.habitrain.core.api.role.v3.capability.RoleVoicePolicy;
import com.habitrain.core.api.role.v3.definition.PatchPriority;
import com.habitrain.core.api.role.v3.definition.RoleAlias;
import com.habitrain.core.api.role.v3.definition.RolePatch;
import com.habitrain.core.api.role.v3.definition.RoleReplacement;
import com.habitrain.core.api.role.v3.state.RoleStateKey;
import com.habitrain.core.api.role.v3.state.RoleStateSpec;
import com.habitrain.core.role.action.RoleActionServiceImpl;
import com.habitrain.core.role.behavior.RoleHookRegistry;
import com.habitrain.core.role.capability.RoleCapabilityServiceImpl;
import com.habitrain.core.role.state.RoleStateServiceImpl;
import io.wifi.starrailexpress.api.registry.RoleBootstrap;

import java.lang.reflect.Proxy;

/** Seeds isolated unit tests without publishing test roles into the process-wide SRE catalog. */
public final class RoleTestBindings {
    private RoleTestBindings() {}

    public static ProviderRegistrationTransaction begin(String provider) {
        return RoleExtensionRegistry.INSTANCE.begin(provider);
    }

    public static ProviderRegistrationTransaction owner(String provider) {
        return new ProviderRegistrationTransaction(provider, RoleExtensionRegistry.INSTANCE);
    }

    public static void commit(ProviderRegistrationTransaction tx) {
        commit(tx, ignored -> {});
    }

    static void commit(ProviderRegistrationTransaction tx,
                       java.util.function.Consumer<io.wifi.starrailexpress.api.SRERole> onBind) {
        tx.commit(context(onBind));
    }

    static RoleBootstrap.Context context(java.util.function.Consumer<io.wifi.starrailexpress.api.SRERole> onBind) {
        return (RoleBootstrap.Context) Proxy.newProxyInstance(RoleBootstrap.class.getClassLoader(),
                new Class<?>[]{RoleBootstrap.Context.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("bindBehavior")) throw new AssertionError(method);
                    onBind.accept((io.wifi.starrailexpress.api.SRERole) args[0]);
                    return null;
                });
    }

    public static void modify(String provider, RolePatch patch) {
        RoleExtensionRegistry.INSTANCE.modify(provider, patch);
    }

    public static void replace(String provider, RoleReplacement replacement) {
        RoleExtensionRegistry.INSTANCE.replace(provider, replacement);
    }

    public static void alias(String provider, RoleAlias alias) {
        RoleExtensionRegistry.INSTANCE.alias(provider, alias);
    }

    public static void hook(RoleKey role, RoleHooks hooks) {
        hook(role, RoleScope.HOLDER, "habitrain_core", "hooks@" + role, PatchPriority.NORMAL, hooks);
    }

    public static void hook(RoleKey role, RoleScope scope, String provider, String entry, PatchPriority priority,
                            RoleHooks hooks) {
        RoleHookRegistry.INSTANCE.register(role, scope, owner(provider), entry, priority, hooks);
    }

    public static <T> RoleStateKey<T> register(RoleStateServiceImpl service, RoleStateSpec<T> spec) {
        return service.registerManaged(owner(spec.id().getNamespace()), spec.id().toString(), spec);
    }

    public static RoleActionSpec register(RoleActionServiceImpl service, RoleActionSpec spec) {
        return service.registerManaged(owner(spec.id().getNamespace()), spec.id().toString(), spec);
    }

    public static RoleVoicePolicy register(RoleCapabilityServiceImpl service, RoleVoicePolicy policy) {
        return service.registerVoice(owner(policy.id().getNamespace()), policy.id().toString(), policy);
    }

    public static RoleChatPolicy register(RoleCapabilityServiceImpl service, RoleChatPolicy policy) {
        return service.registerChat(owner(policy.id().getNamespace()), policy.id().toString(), policy);
    }
}
