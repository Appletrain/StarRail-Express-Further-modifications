package com.habitrain.core.client.gui.menu.page;

import com.habitrain.core.api.GameMode;
import com.habitrain.core.api.GameModeRegistry;
import com.habitrain.core.game.sre.map.ServerMapConfigModel;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.TMMRoles;
import io.wifi.starrailexpress.cca.SREPlayerTaskComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.agmas.harpymodloader.modifiers.HMLModifiers;
import org.agmas.harpymodloader.modifiers.SREModifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure parsing, formatting, dirty-check, and game-catalog discovery helpers for the
 * server map configuration editor tab.
 */
public final class ServerMapConfigDraftBinder {
    public record CatalogOption(String id, String label) {}

    public record PlayerPoseSnapshot(double x, double y, double z, int blockX, int blockY, int blockZ,
                                     float yaw, float pitch) {}

    private ServerMapConfigDraftBinder() {}

    public static String formatNumber(double value) {
        if (!Double.isFinite(value)) return "0";
        if (Math.abs(value - Math.rint(value)) < 1e-6 && Math.abs(value) < 1e12) {
            return String.valueOf((long) Math.rint(value));
        }
        String formatted = String.format(Locale.ROOT, "%.3f", value);
        while (formatted.contains(".") && (formatted.endsWith("0") || formatted.endsWith("."))) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        return formatted;
    }

    public static String formatFloat(float value) {
        return formatNumber(value);
    }

    public static Integer tryParseInt(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static Long tryParseLong(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static Double tryParseDouble(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            double v = Double.parseDouble(raw.trim());
            return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static Float tryParseFloat(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            float v = Float.parseFloat(raw.trim());
            return Float.isFinite(v) ? v : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static boolean isDirty(ServerMapConfigModel baseline, ServerMapConfigModel draft) {
        if (baseline == null || draft == null) return false;
        return !baseline.toCanonicalJsonString().equals(draft.toCanonicalJsonString());
    }

    public static PlayerPoseSnapshot currentPlayerPose() {
        try {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc == null ? null : mc.player;
            if (player == null) return null;
            return new PlayerPoseSnapshot(
                    round2(player.getX()),
                    round2(player.getY()),
                    round2(player.getZ()),
                    player.blockPosition().getX(),
                    player.blockPosition().getY(),
                    player.blockPosition().getZ(),
                    round1(player.getYRot()),
                    round1(player.getXRot())
            );
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static List<CatalogOption> discoverStandardTasks() {
        List<CatalogOption> out = new ArrayList<>();
        try {
            for (SREPlayerTaskComponent.Task task : SREPlayerTaskComponent.Task.getAvailableTasksList()) {
                out.add(new CatalogOption(task.name(), taskDisplayName(task.name())));
            }
            if (out.stream().noneMatch(o -> o.id().equals("OUTSIDE"))) {
                out.add(new CatalogOption("OUTSIDE", taskDisplayName("OUTSIDE")));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static List<CatalogOption> discoverSceneTasks() {
        List<CatalogOption> out = new ArrayList<>();
        try {
            for (SREPlayerTaskComponent.Task task : SREPlayerTaskComponent.Task.getSceneTasksList()) {
                out.add(new CatalogOption(task.name(), taskDisplayName(task.name())));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static List<CatalogOption> discoverRoles() {
        Map<String, CatalogOption> map = new LinkedHashMap<>();
        try {
            for (var entry : TMMRoles.ROLES.entrySet()) {
                SRERole role = entry.getValue();
                if (role == null || role.identifier() == null) continue;
                String id = role.identifier().toString();
                String label = id;
                try {
                    Component name = role.getName();
                    if (name != null && !name.getString().isBlank()) label = name.getString();
                } catch (Throwable ignored) {}
                map.putIfAbsent(id, new CatalogOption(id, label));
            }
        } catch (Throwable ignored) {}
        List<CatalogOption> list = new ArrayList<>(map.values());
        list.sort((a, b) -> a.label().compareToIgnoreCase(b.label()));
        return list;
    }

    public static List<CatalogOption> discoverModifiers() {
        Map<String, CatalogOption> map = new LinkedHashMap<>();
        try {
            for (SREModifier modifier : HMLModifiers.MODIFIERS) {
                if (modifier == null || modifier.identifier() == null) continue;
                String id = modifier.identifier().toString();
                String label = id;
                try {
                    Component name = modifier.getName();
                    if (name != null && !name.getString().isBlank()) label = name.getString();
                } catch (Throwable ignored) {}
                map.putIfAbsent(id, new CatalogOption(id, label));
            }
        } catch (Throwable ignored) {}
        List<CatalogOption> list = new ArrayList<>(map.values());
        list.sort((a, b) -> a.label().compareToIgnoreCase(b.label()));
        return list;
    }

    public static List<CatalogOption> discoverGameModes() {
        Map<String, CatalogOption> map = new LinkedHashMap<>();
        try {
            for (String id : GameModeRegistry.getAllIds()) {
                if (id == null || id.isBlank()) continue;
                String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
                String label = path;
                GameMode mode = GameModeRegistry.get(id);
                if (mode != null && mode.getDisplayName() != null && !mode.getDisplayName().isBlank()) {
                    label = mode.getDisplayName();
                }
                map.putIfAbsent(path, new CatalogOption(path, label));
            }
        } catch (Throwable ignored) {}
        return new ArrayList<>(map.values());
    }

    public static String taskDisplayName(String taskEnumName) {
        if (taskEnumName == null) return "";
        String lower = taskEnumName.toLowerCase(Locale.ROOT);
        String key = "task." + lower;
        try {
            String translated = Component.translatableWithFallback(key, "").getString();
            if (!translated.isBlank()) return translated;
        } catch (Throwable ignored) {}
        return switch (taskEnumName) {
            case "SLEEP" -> "睡觉";
            case "OUTSIDE" -> "室外透气";
            case "RAED_BOOK" -> "阅读书籍";
            case "EAT" -> "进食";
            case "DRINK" -> "饮水";
            case "EXERCISE" -> "锻炼";
            case "MEDITATE" -> "冥想";
            case "BATHE" -> "沐浴";
            case "TOILET" -> "如厕";
            case "CHAIR" -> "坐椅子";
            case "NOTE_BLOCK" -> "音符盒";
            case "BE_ALONE" -> "独处";
            case "BREATHE" -> "呼吸新鲜空气";
            case "LIGHT_STOVE" -> "生火";
            case "CLEAN_DUST" -> "清扫灰尘";
            case "TRANSPORT" -> "搬运货物";
            case "PRAY" -> "祈祷";
            case "PRUNE_BUSH" -> "修剪灌木";
            case "HARVEST_CROP" -> "收割作物";
            default -> taskEnumName;
        };
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static float round1(float v) {
        return Math.round(v * 10.0f) / 10.0f;
    }
}
