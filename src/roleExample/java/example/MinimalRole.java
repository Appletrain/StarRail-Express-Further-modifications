package example;

import com.habitrain.core.api.role.v2.RoleExtensionEntrypoint;
import com.habitrain.core.api.role.v2.RoleExtensionRegistrar;
import com.habitrain.core.api.role.v2.RoleKey;
import com.habitrain.core.api.role.v2.behavior.RoleHookContext;
import com.habitrain.core.api.role.v2.behavior.RoleHooks;
import com.habitrain.core.api.role.v2.behavior.RoleLifecycleHooks;
import com.habitrain.core.api.role.v2.definition.RoleCompatibilityProfile;
import com.habitrain.core.api.role.v2.definition.RoleDefinition;
import com.habitrain.core.api.role.v2.definition.RoleFactionProfile;
import com.habitrain.core.api.role.v2.definition.RolePresentation;
import com.habitrain.core.api.role.v2.definition.RoleSpawnProfile;
import com.habitrain.core.api.role.v2.skill.RoleSkillSpec;
import com.habitrain.core.api.role.v2.state.ResetCause;
import com.habitrain.core.api.role.v2.state.RoleStateApi;
import com.habitrain.core.api.role.v2.state.RoleStateSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Test-only provider. One self-heal per assignment, spent only if injured. */
public final class MinimalRole implements RoleExtensionEntrypoint {
    @Override
    public void register(RoleExtensionRegistrar registrar) {
        var role = RoleKey.of("example", "medic");
        var ready = registrar.state(RoleStateSpec.of("example", "ready", Boolean.class)
                .role(role).defaultValue(() -> false).resetOn(ResetCause.ROLE_LOST, ResetCause.ROUND_END).build());
        registrar.hooks(role, RoleHooks.builder().lifecycle(new RoleLifecycleHooks() {
            @Override public void onAssigned(ServerPlayer player, RoleHookContext context) {
                RoleStateApi.instance().set(ready, player, true);
            }
        }).build());
        registrar.declare(RoleDefinition.builder(role)
                .presentation(RolePresentation.builder().build())
                .faction(RoleFactionProfile.builder().innocent().build())
                .spawn(RoleSpawnProfile.builder().build())
                .compatibility(RoleCompatibilityProfile.builder().build())
                .maxSprintTime(100)
                .skill(RoleSkillSpec.self(ResourceLocation.parse("example:heal"), "skill.example.heal", 10, false, player -> {
                    var states = RoleStateApi.instance();
                    if (!Boolean.TRUE.equals(states.get(ready, player)) || player.getHealth() >= player.getMaxHealth()) {
                        return false;
                    }
                    states.set(ready, player, false);
                    player.heal(4.0F);
                    return true;
                })).build());
    }
}
