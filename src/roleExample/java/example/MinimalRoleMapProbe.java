package example;

import com.habitrain.core.api.role.v3.definition.RolePatch;
import io.wifi.starrailexpress.api.SRERole.SpecialMapRoleMap;

/** Compile-only consumer. Keep this usable with just the three published API jars. */
final class MinimalRoleMapProbe {
    static SpecialMapRoleMap readMap(RolePatch.SpecialMapPatch patch) {
        return patch.map();
    }

    static RolePatch.SpecialMapPatch flight() {
        return new RolePatch.SpecialMapPatch(SpecialMapRoleMap.FLY);
    }
}
