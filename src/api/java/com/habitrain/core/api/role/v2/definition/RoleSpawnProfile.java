package com.habitrain.core.api.role.v2.definition;

/**
 * Immutable spawn / assignment profile of a role.
 *
 * <p>These map onto the upstream {@code SRERole} / {@code SpawnInfoConfig} spawn fields for v2 ADD
 * and MODIFY:
 * <ul>
 *   <li>{@code defaultMaxCount}: per-round maximum count (default {@code 1}).</li>
 *   <li>{@code defaultEnableChance}: upstream basis points ({@code 0..10000}, where {@code 10000}
 *       = 100%), or {@code -1} (default) for no per-round chance gate (allowing upstream defaults
 *       such as 7500 for killer-sided neutrals).</li>
 *   <li>{@code defaultEnableNeedPlayerCount}: minimum player count, or {@code -1} (default) for no
 *       lower bound.</li>
 *   <li>{@code defaultEnableMaxPlayerCount}: maximum player count, or {@code -1} (default) for no
 *       upper bound ({@code 0} blocks every non-empty match in upstream
 *       {@code SRERole.getRoundMaxCount}).</li>
 * </ul>
 */
public record RoleSpawnProfile(int defaultMaxCount, int defaultEnableChance,
                               int defaultEnableNeedPlayerCount,
                               int defaultEnableMaxPlayerCount) {

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private int defaultMaxCount = 1;
        private int defaultEnableChance = -1;
        private int defaultEnableNeedPlayerCount = -1;
        private int defaultEnableMaxPlayerCount = -1;

        public Builder defaultMax(int count) { this.defaultMaxCount = count; return this; }
        /** Basis points ({@code 0..10000}), or {@code -1} for no per-round chance gate. */
        public Builder enableChance(int chance) { this.defaultEnableChance = chance; return this; }
        /** Minimum player count, or {@code -1} for no lower bound. */
        public Builder needPlayerCount(int count) { this.defaultEnableNeedPlayerCount = count; return this; }
        /** Maximum player count, or {@code -1} for no upper bound. */
        public Builder maxPlayerCount(int count) { this.defaultEnableMaxPlayerCount = count; return this; }

        public RoleSpawnProfile build() {
            return new RoleSpawnProfile(defaultMaxCount, defaultEnableChance,
                    defaultEnableNeedPlayerCount, defaultEnableMaxPlayerCount);
        }
    }
}
