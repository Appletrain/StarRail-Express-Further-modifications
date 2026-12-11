package com.habitrain.core.api.role.v2.definition;

import io.wifi.starrailexpress.api.RoleComponent;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.SparseRoleSlotKey;
import org.ladysnake.cca.api.v3.component.ComponentKey;
import org.ladysnake.cca.api.v3.component.sync.AutoSyncedComponent;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Immutable compatibility / integration profile of a role.
 *
 * <p>Holds upstream flags and the optional role component key that are not yet
 * covered by a dedicated profile. As the v2 platform grows dedicated profiles,
 * fields here may move into them; the record shape is kept minimal for now.
 *
 * <p>Revolver pickup inherits the constructed upstream role unless
 * {@code canPickUpRevolverExplicit} is true. This preserves innocent defaults
 * and custom-factory exceptions without granting pickup to every new role.
 */
public record RoleCompatibilityProfile(
        @Nullable ComponentKey<? extends RoleComponent> componentKey,
        boolean canSeeCoin,
        boolean canPickUpRevolver,
        boolean canBeRandomed,
        boolean otherModeRole,
        SRERole.SpecialMapRoleMap specialMapRole,
        boolean hiddenForRotation,
        int occupiedRoleCount,
        boolean canPickUpRevolverExplicit,
        boolean canBeSelfSelected,
        @Nullable SparseRoleSlotKey<? extends AutoSyncedComponent> sparseSlotKey,
        int explicitFlags) {

    /** Internal SRERole flag synced by {@code ManagedSRERole} / overlay compilation. */
    public static final String SELF_SELECT_DISABLED_FLAG = "inner.role_self_select.disabled";

    private static final int EXPLICIT_CAN_SEE_COIN = 1 << 0;
    private static final int EXPLICIT_CAN_PICK_UP_REVOLVER = 1 << 1;
    private static final int EXPLICIT_CAN_BE_RANDOMED = 1 << 2;
    private static final int EXPLICIT_OTHER_MODE_ROLE = 1 << 3;
    private static final int EXPLICIT_HIDDEN_FOR_ROTATION = 1 << 4;
    private static final int EXPLICIT_CAN_BE_SELF_SELECTED = 1 << 5;
    private static final int EXPLICIT_ALL = EXPLICIT_CAN_SEE_COIN
            | EXPLICIT_CAN_PICK_UP_REVOLVER
            | EXPLICIT_CAN_BE_RANDOMED
            | EXPLICIT_OTHER_MODE_ROLE
            | EXPLICIT_HIDDEN_FOR_ROTATION
            | EXPLICIT_CAN_BE_SELF_SELECTED;

    /** Retains the original constructor; its supplied pickup value is explicit. */
    public RoleCompatibilityProfile(
            @Nullable ComponentKey<? extends RoleComponent> componentKey,
            boolean canSeeCoin, boolean canPickUpRevolver, boolean canBeRandomed,
            boolean otherModeRole, SRERole.SpecialMapRoleMap specialMapRole,
            boolean hiddenForRotation, int occupiedRoleCount) {
        this(componentKey, canSeeCoin, canPickUpRevolver, canBeRandomed,
                otherModeRole, specialMapRole, hiddenForRotation, occupiedRoleCount, true, true, null, EXPLICIT_ALL);
    }

    /** Retains the 9-arg constructor; defaults {@code canBeSelfSelected} to {@code true}. */
    public RoleCompatibilityProfile(
            @Nullable ComponentKey<? extends RoleComponent> componentKey,
            boolean canSeeCoin, boolean canPickUpRevolver, boolean canBeRandomed,
            boolean otherModeRole, SRERole.SpecialMapRoleMap specialMapRole,
            boolean hiddenForRotation, int occupiedRoleCount,
            boolean canPickUpRevolverExplicit) {
        this(componentKey, canSeeCoin, canPickUpRevolver, canBeRandomed,
                otherModeRole, specialMapRole, hiddenForRotation, occupiedRoleCount,
                canPickUpRevolverExplicit, true, null,
                canPickUpRevolverExplicit ? EXPLICIT_ALL : (EXPLICIT_ALL & ~EXPLICIT_CAN_PICK_UP_REVOLVER));
    }

    /** Retains the 10-arg constructor; defaults {@code sparseSlotKey} to {@code null}. */
    public RoleCompatibilityProfile(
            @Nullable ComponentKey<? extends RoleComponent> componentKey,
            boolean canSeeCoin, boolean canPickUpRevolver, boolean canBeRandomed,
            boolean otherModeRole, SRERole.SpecialMapRoleMap specialMapRole,
            boolean hiddenForRotation, int occupiedRoleCount,
            boolean canPickUpRevolverExplicit, boolean canBeSelfSelected) {
        this(componentKey, canSeeCoin, canPickUpRevolver, canBeRandomed,
                otherModeRole, specialMapRole, hiddenForRotation, occupiedRoleCount,
                canPickUpRevolverExplicit, canBeSelfSelected, null,
                canPickUpRevolverExplicit ? EXPLICIT_ALL : (EXPLICIT_ALL & ~EXPLICIT_CAN_PICK_UP_REVOLVER));
    }

    /** Retains the 11-arg constructor; marks all non-revolver flags explicit. */
    public RoleCompatibilityProfile(
            @Nullable ComponentKey<? extends RoleComponent> componentKey,
            boolean canSeeCoin, boolean canPickUpRevolver, boolean canBeRandomed,
            boolean otherModeRole, SRERole.SpecialMapRoleMap specialMapRole,
            boolean hiddenForRotation, int occupiedRoleCount,
            boolean canPickUpRevolverExplicit, boolean canBeSelfSelected,
            @Nullable SparseRoleSlotKey<? extends AutoSyncedComponent> sparseSlotKey) {
        this(componentKey, canSeeCoin, canPickUpRevolver, canBeRandomed,
                otherModeRole, specialMapRole, hiddenForRotation, occupiedRoleCount,
                canPickUpRevolverExplicit, canBeSelfSelected, sparseSlotKey,
                canPickUpRevolverExplicit ? EXPLICIT_ALL : (EXPLICIT_ALL & ~EXPLICIT_CAN_PICK_UP_REVOLVER));
    }

    public boolean canSeeCoinExplicit() { return (explicitFlags & EXPLICIT_CAN_SEE_COIN) != 0; }
    public boolean canBeRandomedExplicit() { return (explicitFlags & EXPLICIT_CAN_BE_RANDOMED) != 0; }
    public boolean otherModeRoleExplicit() { return (explicitFlags & EXPLICIT_OTHER_MODE_ROLE) != 0; }
    public boolean hiddenForRotationExplicit() { return (explicitFlags & EXPLICIT_HIDDEN_FOR_ROTATION) != 0; }
    public boolean canBeSelfSelectedExplicit() { return (explicitFlags & EXPLICIT_CAN_BE_SELF_SELECTED) != 0; }

    public RoleCompatibilityProfile {
        specialMapRole = specialMapRole == null ? SRERole.SpecialMapRoleMap.ALL : specialMapRole;
        // 审核 R-11/R-12：occupiedRoleCount < 1 会被静默钳到 1（旧实现未文档化）。
        // 语义：一个职业至少占用 1 个名额；传 0/负数视为 1。
        if (occupiedRoleCount < 1) {
            occupiedRoleCount = 1;
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private @Nullable ComponentKey<? extends RoleComponent> componentKey;
        private @Nullable SparseRoleSlotKey<? extends AutoSyncedComponent> sparseSlotKey;
        private boolean canSeeCoin = true;
        private boolean canPickUpRevolver;
        private boolean canPickUpRevolverExplicit;
        private boolean canBeRandomed = true;
        private boolean otherModeRole;
        private SRERole.SpecialMapRoleMap specialMapRole = SRERole.SpecialMapRoleMap.ALL;
        private boolean hiddenForRotation;
        private int occupiedRoleCount = 1;
        private boolean canBeSelfSelected = true;
        private int explicitFlags;

        public Builder componentKey(@Nullable ComponentKey<? extends RoleComponent> key) {
            this.componentKey = key;
            return this;
        }

        public Builder sparseSlotKey(@Nullable SparseRoleSlotKey<? extends AutoSyncedComponent> key) {
            this.sparseSlotKey = key;
            return this;
        }

        public Builder canSeeCoin() { return canSeeCoin(true); }
        public Builder canSeeCoin(boolean value) {
            this.canSeeCoin = value;
            this.explicitFlags |= EXPLICIT_CAN_SEE_COIN;
            return this;
        }

        /** Explicitly allows pickup; omitting this option inherits the upstream role. */
        public Builder canPickUpRevolver() { return canPickUpRevolver(true); }
        public Builder canPickUpRevolver(boolean value) {
            this.canPickUpRevolver = value;
            this.canPickUpRevolverExplicit = true;
            this.explicitFlags |= EXPLICIT_CAN_PICK_UP_REVOLVER;
            return this;
        }

        public Builder canBeRandomed() { return canBeRandomed(true); }
        public Builder canBeRandomed(boolean value) {
            this.canBeRandomed = value;
            this.explicitFlags |= EXPLICIT_CAN_BE_RANDOMED;
            return this;
        }

        public Builder otherModeRole() { return otherModeRole(true); }
        public Builder otherModeRole(boolean value) {
            this.otherModeRole = value;
            this.explicitFlags |= EXPLICIT_OTHER_MODE_ROLE;
            return this;
        }

        public Builder specialMapRole(SRERole.SpecialMapRoleMap map) {
            this.specialMapRole = Objects.requireNonNull(map, "specialMapRole");
            return this;
        }

        public Builder hiddenForRotation() { return hiddenForRotation(true); }
        public Builder hiddenForRotation(boolean value) {
            this.hiddenForRotation = value;
            this.explicitFlags |= EXPLICIT_HIDDEN_FOR_ROTATION;
            return this;
        }

        public Builder occupiedRoleCount(int count) {
            this.occupiedRoleCount = count;
            return this;
        }

        public Builder canBeSelfSelected() { return canBeSelfSelected(true); }
        public Builder canBeSelfSelected(boolean value) {
            this.canBeSelfSelected = value;
            this.explicitFlags |= EXPLICIT_CAN_BE_SELF_SELECTED;
            return this;
        }

        public RoleCompatibilityProfile build() {
            return new RoleCompatibilityProfile(componentKey, canSeeCoin,
                    canPickUpRevolver, canBeRandomed, otherModeRole, specialMapRole,
                    hiddenForRotation, occupiedRoleCount, canPickUpRevolverExplicit,
                    canBeSelfSelected, sparseSlotKey, explicitFlags);
        }
    }
}
