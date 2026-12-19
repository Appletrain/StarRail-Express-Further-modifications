package com.habitrain.core.api.role.v3;

import com.habitrain.core.api.role.v3.definition.RoleAlias;
import com.habitrain.core.api.role.v3.definition.RoleDefinition;
import com.habitrain.core.api.role.v3.definition.RolePatch;
import com.habitrain.core.api.role.v3.definition.RoleReplacement;
import com.habitrain.core.api.role.v3.action.RoleActionSpec;
import com.habitrain.core.api.role.v3.behavior.RoleHooks;
import com.habitrain.core.api.role.v3.behavior.RoleScope;
import com.habitrain.core.api.role.v3.capability.RoleChatPolicy;
import com.habitrain.core.api.role.v3.capability.RoleVoicePolicy;
import com.habitrain.core.api.role.v3.state.RoleStateKey;
import com.habitrain.core.api.role.v3.state.RoleStateSpec;
import io.wifi.starrailexpress.api.SRERole;

/** Stages callbacks for SRE pack entries. Only a matching pack can publish a role. */
public interface RoleBindings {
    SRERole bind(RoleDefinition behavior);

    default SRERole bind(SRERole behavior) {
        return bind(RoleDefinition.builderFromRole(behavior).build());
    }

    /**
     * Registers a reversible {@code MODIFY} patch on an existing role.
     *
     * <p>The target keeps its id and original object; the patch layers field
     * operations on top and is fully undone when disabled. Multiple providers may
     * patch the same target, ordered by {@link com.habitrain.core.api.role.v3.definition.PatchPriority}
     * then provider mod id then {@code entryKey}.
     *
     * @throws IllegalArgumentException on validation violations
     */
    void modify(RolePatch patch);

    /**
     * Registers a {@code REPLACE} operation that hides a target role and surfaces
     * a replacement. Only one replacement may own a given target.
     *
     * @throws IllegalArgumentException on validation violations
     */
    void replace(RoleReplacement replacement);

    /**
     * Registers an {@code ALIAS} redirecting an old / legacy id to a canonical id.
     *
     * @throws IllegalArgumentException on validation violations
     */
    void alias(RoleAlias alias);

    /**
     * Attaches managed behavior hooks to a role. Core registers one global
     * listener per event and dispatches to the hooks of the relevant role, so
     * providers never add permanent listeners to the global event bus.
     *
     * @throws IllegalArgumentException on validation violations
     */
    void hooks(RoleKey role, RoleHooks hooks);

    /**
     * Attaches managed behavior hooks to a role with an explicit {@link RoleScope}.
     * The scope gates broadcast events (any-death, any-buy, meeting, game start/end,
     * tick, win): {@code HOLDER}/{@code ANY_ACTIVE_HOLDER} only fire when someone
     * currently holds the role, {@code ROUND_PRESENT} when the role is in the
     * current round snapshot. {@code GLOBAL_WHILE_ENABLED} still requires
     * {@code presentInRound && allowGlobalHooks} at dispatch time; registration
     * does not reject the scope. The two-arg {@link #hooks(RoleKey, RoleHooks)}
     * convenience is {@link RoleScope#HOLDER}.
     *
     * @throws IllegalArgumentException on validation violations
     */
    void hooks(RoleKey role, RoleScope scope, RoleHooks hooks);

    /**
     * Registers a namespaced role-state schema. Providers declare the type,
     * scope, default, persistence and reset causes; core owns storage and
     * reset. Must be called during the registration phase.
     *
     * @return the typed handle used for later get/set
     * @throws IllegalArgumentException on duplicate id+role or missing fields
     */
    <T> RoleStateKey<T> state(RoleStateSpec<T> spec);

    /**
     * Registers a namespaced role action. Core multiplexes one C2S/S2C packet
     * pair and enforces size, rate, cooldown and current-role gates. Must be
     * called during the registration phase.
     *
     * @return the registered spec
     * @throws IllegalArgumentException on duplicate id or missing fields
     */
    RoleActionSpec action(RoleActionSpec spec);

    /**
     * Registers a voice-chat policy. Core stores the semantic; an optional
     * voicechat adapter applies it when that mod is present.
     */
    RoleVoicePolicy voice(RoleVoicePolicy policy);

    /** Registers a chat mute policy. */
    RoleChatPolicy chat(RoleChatPolicy policy);
}
