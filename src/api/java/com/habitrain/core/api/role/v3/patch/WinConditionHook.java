package com.habitrain.core.api.role.v3.patch;

import com.habitrain.core.api.WinResult;
import com.habitrain.core.api.role.v3.behavior.RoleWinCheckContext;
import org.jetbrains.annotations.Nullable;

@FunctionalInterface
public interface WinConditionHook {
    @Nullable WinResult check(RoleWinCheckContext ctx);
}
