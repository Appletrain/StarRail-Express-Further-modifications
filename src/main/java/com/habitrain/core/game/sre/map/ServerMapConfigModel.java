package com.habitrain.core.game.sre.map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.habitrain.core.config.JsonInputLimits;
import io.wifi.starrailexpress.api.AreasSettingUtils;
import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.cca.AreasWorldComponent;
import io.wifi.starrailexpress.game.MapInitialItems;
import io.wifi.starrailexpress.game.data.MapStatusBarType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Editable, round-trip model of an upstream StarRailExpress map configuration file
 * ({@code <world>/train_maps/<mapId>.json}).
 *
 * <p>Preserves unknown top-level JSON keys on merge while migrating and stripping the 22 legacy
 * top-level settings overrides read by {@code MapManager.loadMapData}, so edits written into
 * {@code settings} are never shadowed by stale legacy root properties on subsequent map loads.</p>
 */
public final class ServerMapConfigModel {
    private static final Gson GSON = new Gson();
    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern RESOURCE_ID_PATTERN = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");
    private static final Pattern FUNCTION_ID_PATTERN = Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9/._-]+");
    private static final double MAX_COORD = 30_000_000.0;
    private static final int MAX_LIST_ENTRIES = 256;
    private static final int MAX_ROOM_COUNT = 512;

    /** Legacy root keys that upstream {@code MapManager.loadMapData} applies after reading {@code settings}. */
    static final List<String> LEGACY_TOP_LEVEL_SETTINGS_KEYS = List.of(
            "noReset", "mustCopy", "haveOutsideSound", "sceneOutsideSound",
            "fallToDeathHeight", "canJump", "canSwim", "enableOxygenDrowning",
            "mapStatusBar", "snowEnabled", "sandEnabled", "fogEnabled", "fogEnd",
            "fogShape", "weather", "gravity", "effect", "time", "daylightCycle",
            "weatherCycle", "minigameQuestEnabled", "initialItems"
    );

    public static final class Vec3Data {
        public double x;
        public double y;
        public double z;

        public Vec3Data() {}

        public Vec3Data(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public Vec3Data copy() {
            return new Vec3Data(x, y, z);
        }

        public JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("x", x);
            o.addProperty("y", y);
            o.addProperty("z", z);
            return o;
        }

        public static Vec3Data fromJson(JsonObject o, double dx, double dy, double dz) {
            if (o == null) return new Vec3Data(dx, dy, dz);
            return new Vec3Data(
                    readDouble(o, "x", dx),
                    readDouble(o, "y", dy),
                    readDouble(o, "z", dz)
            );
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof Vec3Data other)) return false;
            return Double.compare(x, other.x) == 0
                    && Double.compare(y, other.y) == 0
                    && Double.compare(z, other.z) == 0;
        }

        @Override
        public int hashCode() {
            return Objects.hash(x, y, z);
        }
    }

    public static final class PosOrientData {
        public double x;
        public double y;
        public double z;
        public float yaw;
        public float pitch;

        public PosOrientData() {}

        public PosOrientData(double x, double y, double z, float yaw, float pitch) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }

        public PosOrientData copy() {
            return new PosOrientData(x, y, z, yaw, pitch);
        }

        public JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("x", x);
            o.addProperty("y", y);
            o.addProperty("z", z);
            o.addProperty("yaw", yaw);
            o.addProperty("pitch", pitch);
            return o;
        }

        public static PosOrientData fromJson(JsonObject o, double dx, double dy, double dz, float dyaw, float dpitch) {
            if (o == null) return new PosOrientData(dx, dy, dz, dyaw, dpitch);
            return new PosOrientData(
                    readDouble(o, "x", dx),
                    readDouble(o, "y", dy),
                    readDouble(o, "z", dz),
                    readFloat(o, "yaw", dyaw),
                    readFloat(o, "pitch", dpitch)
            );
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof PosOrientData other)) return false;
            return Double.compare(x, other.x) == 0
                    && Double.compare(y, other.y) == 0
                    && Double.compare(z, other.z) == 0
                    && Float.compare(yaw, other.yaw) == 0
                    && Float.compare(pitch, other.pitch) == 0;
        }

        @Override
        public int hashCode() {
            return Objects.hash(x, y, z, yaw, pitch);
        }
    }

    public static final class AabbData {
        public double minX;
        public double minY;
        public double minZ;
        public double maxX;
        public double maxY;
        public double maxZ;

        public AabbData() {}

        public AabbData(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
        }

        public AabbData copy() {
            return new AabbData(minX, minY, minZ, maxX, maxY, maxZ);
        }

        public AabbData normalized() {
            return new AabbData(
                    Math.min(minX, maxX), Math.min(minY, maxY), Math.min(minZ, maxZ),
                    Math.max(minX, maxX), Math.max(minY, maxY), Math.max(minZ, maxZ)
            );
        }

        public JsonObject toJson() {
            AabbData n = normalized();
            JsonObject o = new JsonObject();
            o.addProperty("minX", n.minX);
            o.addProperty("minY", n.minY);
            o.addProperty("minZ", n.minZ);
            o.addProperty("maxX", n.maxX);
            o.addProperty("maxY", n.maxY);
            o.addProperty("maxZ", n.maxZ);
            return o;
        }

        public static AabbData fromJson(JsonObject o, double minX, double minY, double minZ,
                                        double maxX, double maxY, double maxZ) {
            if (o == null) return new AabbData(minX, minY, minZ, maxX, maxY, maxZ);
            return new AabbData(
                    readDouble(o, "minX", minX),
                    readDouble(o, "minY", minY),
                    readDouble(o, "minZ", minZ),
                    readDouble(o, "maxX", maxX),
                    readDouble(o, "maxY", maxY),
                    readDouble(o, "maxZ", maxZ)
            );
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof AabbData other)) return false;
            return Double.compare(minX, other.minX) == 0
                    && Double.compare(minY, other.minY) == 0
                    && Double.compare(minZ, other.minZ) == 0
                    && Double.compare(maxX, other.maxX) == 0
                    && Double.compare(maxY, other.maxY) == 0
                    && Double.compare(maxZ, other.maxZ) == 0;
        }

        @Override
        public int hashCode() {
            return Objects.hash(minX, minY, minZ, maxX, maxY, maxZ);
        }
    }

    public static final class BlockedBlockEntry {
        public String blockId = "";
        public int deathTimeForInnocent = -1;
        public int deathTimeForKillers = -1;

        public BlockedBlockEntry() {}

        public BlockedBlockEntry(String blockId, int deathTimeForInnocent, int deathTimeForKillers) {
            this.blockId = blockId == null ? "" : blockId.trim();
            this.deathTimeForInnocent = deathTimeForInnocent;
            this.deathTimeForKillers = deathTimeForKillers;
        }

        public BlockedBlockEntry copy() {
            return new BlockedBlockEntry(blockId, deathTimeForInnocent, deathTimeForKillers);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof BlockedBlockEntry other)) return false;
            return deathTimeForInnocent == other.deathTimeForInnocent
                    && deathTimeForKillers == other.deathTimeForKillers
                    && Objects.equals(blockId, other.blockId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(blockId, deathTimeForInnocent, deathTimeForKillers);
        }
    }

    // ---- AreasSettings: map ----
    public boolean noReset = false;
    public boolean mustCopy = false;

    // ---- AreasSettings: action ----
    public boolean canJump = false;
    public boolean canInLava = true;
    public boolean canSwim = false;
    public int deadInDarknessTime = 0;
    public List<BlockedBlockEntry> bannedBlock = new ArrayList<>();
    public boolean canSimpleSwim = true;
    public boolean canUnderWater = true;
    public boolean allowInDeepWater = true;
    public boolean enableOxygenDrowning = false;
    public boolean killerNoDrowing = true;
    public List<String> mobEffects = new ArrayList<>();
    public boolean minigameQuestEnabled = false;
    public double gravityModifier = 0.0;
    public int fallToDeathHeight = 0;
    public MapStatusBarType mapStatusBar = MapStatusBarType.NONE;
    public List<String> initialItems = new ArrayList<>();

    // ---- AreasSettings: visual ----
    public boolean snowEnabled = false;
    public boolean sandEnabled = false;
    public boolean fogEnabled = true;
    public float fogEnd = 100.0f;
    public AreasSettings.FogShape fogShape = AreasSettings.FogShape.SPHERE;
    public AreasSettings.MinecraftWeather weather = AreasSettings.MinecraftWeather.clear;
    public long time = 18000L;
    public boolean daylightCycle = false;
    public boolean weatherCycle = false;

    // ---- AreasSettings: sound ----
    public boolean haveOutsideSound = false;
    public AreasSettings.BackgroundAmbienceSound sceneOutsideSound = AreasSettings.BackgroundAmbienceSound.train;

    // ---- AreasSettings: meeting ----
    public boolean meetingEnabled = false;
    public boolean meetingNoReporter = false;
    public boolean meetingVoteEnabled = false;
    public AreasSettings.VoteResultProcessor meetingVoteProcessor = AreasSettings.VoteResultProcessor.GLOWING;
    public int meetingVoteProcessorGlowingTime = 60;
    public String meetingVoteProcessorFunction = "sre:meeting_vote_result";
    public Vec3Data meetingPosition = new Vec3Data(0, 0, 0);
    public AabbData meetingChairScanBox = new AabbData(-12, -3, -12, 12, 3, 12);
    public int meetingDiscussSeconds = 60;
    public int meetingCooldownSeconds = 90;
    public int meetingStartCooldown = 30;
    public int meetingSpeakCooldownSeconds = 5;
    public boolean bellMeetingEnabled = false;
    public int bellMeetingStartCooldown = 120;
    public int bellMeetingCooldown = 120;

    // ---- Top-level lists ----
    public List<String> disabledTasks = new ArrayList<>();
    public List<String> disabledRoles = new ArrayList<>();
    public List<String> disabledModifiers = new ArrayList<>();
    public List<String> enableSceneTask = new ArrayList<>();
    public List<String> gameModes = new ArrayList<>();

    // ---- Top-level spatial & rooms ----
    public PosOrientData spawnPos = new PosOrientData(0, 0, 0, 0, 0);
    public PosOrientData spectatorSpawnPos = new PosOrientData(-68, 133, -535.5, -90, 15);
    public AabbData readyArea = new AabbData(0, 0, 0, 100, 10, 100);
    public Vec3Data playAreaOffset = new Vec3Data(0, 0, 0);
    public AabbData playArea = new AabbData(0, 0, 0, 100, 10, 100);
    public AabbData resetTemplateArea = new AabbData(0, 0, 0, 0, 0, 0);
    public AabbData resetPasteArea = new AabbData(0, 0, 0, 0, 0, 0);

    public String sceneId = "";
    public boolean sceneAreaConfigured = false;
    public AabbData sceneArea = new AabbData(0, 20, 0, 100, 30, 100);
    public AreasWorldComponent.ScrollAxis sceneScroll = AreasWorldComponent.ScrollAxis.NONE;
    public Vec3Data sceneDisplayOffset = new Vec3Data(0, 0, 0);

    public int roomCount = 1;
    public Map<Integer, Vec3Data> roomPositions = new LinkedHashMap<>();

    public ServerMapConfigModel() {
        roomPositions.put(1, new Vec3Data(0, 0, 0));
    }

    public ServerMapConfigModel copy() {
        return fromJsonString(toCanonicalJsonString());
    }

    public String toCanonicalJsonString() {
        return GSON.toJson(mergeIntoJson(null));
    }

    public String toPrettyMergedJson(JsonObject existingRoot) {
        return PRETTY_GSON.toJson(mergeIntoJson(existingRoot));
    }

    public static ServerMapConfigModel fromJsonString(String rawJson) {
        String checked = JsonInputLimits.check(rawJson == null || rawJson.isBlank() ? "{}" : rawJson);
        JsonElement parsed = JsonParser.parseString(checked);
        JsonInputLimits.check(parsed);
        if (!parsed.isJsonObject()) {
            throw new IllegalArgumentException("地图配置根节点必须是 JSON 对象");
        }
        return fromJsonObject(parsed.getAsJsonObject());
    }

    /**
     * Parses a {@code train_maps/<mapId>.json} root object using the exact precedence rules of
     * upstream {@code MapManager.loadMapData}.
     */
    public static ServerMapConfigModel fromJsonObject(JsonObject root) {
        ServerMapConfigModel model = new ServerMapConfigModel();
        if (root == null) return model;

        AreasSettings settings = new AreasSettings();
        if (root.has("settings") && root.get("settings").isJsonObject()) {
            try {
                AreasSettings parsed = GSON.fromJson(root.get("settings"), AreasSettings.class);
                if (parsed != null) settings = parsed;
            } catch (Exception ignored) {
                // Fall back to default settings and overlay readable fields below.
            }
        }
        model.applyFromAreasSettings(settings);
        model.applyLegacyRootOverrides(root);

        if (root.has("spawnPos") && root.get("spawnPos").isJsonObject()) {
            model.spawnPos = PosOrientData.fromJson(root.getAsJsonObject("spawnPos"), 0, 0, 0, 0, 0);
        }
        if (root.has("spectatorSpawnPos") && root.get("spectatorSpawnPos").isJsonObject()) {
            model.spectatorSpawnPos = PosOrientData.fromJson(
                    root.getAsJsonObject("spectatorSpawnPos"), -68, 133, -535.5, -90, 15);
        }
        if (root.has("readyArea") && root.get("readyArea").isJsonObject()) {
            model.readyArea = AabbData.fromJson(root.getAsJsonObject("readyArea"), 0, 0, 0, 100, 10, 100);
        }
        if (root.has("playAreaOffset") && root.get("playAreaOffset").isJsonObject()) {
            model.playAreaOffset = Vec3Data.fromJson(root.getAsJsonObject("playAreaOffset"), 0, 0, 0);
        }
        if (root.has("playArea") && root.get("playArea").isJsonObject()) {
            model.playArea = AabbData.fromJson(root.getAsJsonObject("playArea"), 0, 0, 0, 100, 10, 100);
        }
        if (root.has("resetTemplateArea") && root.get("resetTemplateArea").isJsonObject()) {
            model.resetTemplateArea = AabbData.fromJson(root.getAsJsonObject("resetTemplateArea"), 0, 0, 0, 0, 0, 0);
        }
        if (root.has("resetPasteArea") && root.get("resetPasteArea").isJsonObject()) {
            model.resetPasteArea = AabbData.fromJson(root.getAsJsonObject("resetPasteArea"), 0, 0, 0, 0, 0, 0);
        }

        if (root.has("scene") && root.get("scene").isJsonPrimitive()) {
            model.sceneId = safeTrim(root.get("scene").getAsString());
            model.sceneAreaConfigured = false;
        } else if (root.has("sceneArea") && root.get("sceneArea").isJsonObject()) {
            model.sceneId = "";
            model.sceneAreaConfigured = true;
            model.sceneArea = AabbData.fromJson(root.getAsJsonObject("sceneArea"), 0, 20, 0, 100, 30, 100);
            String scrollStr = root.has("sceneScroll") && root.get("sceneScroll").isJsonPrimitive()
                    ? root.get("sceneScroll").getAsString() : "";
            model.sceneScroll = parseEnum(
                    AreasWorldComponent.ScrollAxis.class, scrollStr, AreasWorldComponent.ScrollAxis.X);
            if (root.has("sceneDisplayOffset") && root.get("sceneDisplayOffset").isJsonObject()) {
                model.sceneDisplayOffset = Vec3Data.fromJson(root.getAsJsonObject("sceneDisplayOffset"), 0, 0, 0);
            }
        } else {
            model.sceneId = "";
            model.sceneAreaConfigured = false;
            model.sceneScroll = AreasWorldComponent.ScrollAxis.NONE;
            model.sceneDisplayOffset = new Vec3Data(0, 0, 0);
        }

        model.disabledTasks = readStringList(root, "disabledTasks");
        model.disabledRoles = readStringList(root, "disabledRoles");
        model.disabledModifiers = readStringList(root, "disabledModifiers");
        model.enableSceneTask = readStringList(root, "enableSceneTask");
        model.gameModes = readStringList(root, "gameModes");

        model.roomCount = Math.max(1, readInt(root, "roomCount", 1));
        model.roomPositions.clear();
        if (root.has("roomPositions") && root.get("roomPositions").isJsonObject()) {
            TreeMap<Integer, Vec3Data> sorted = new TreeMap<>();
            JsonObject roomsObj = root.getAsJsonObject("roomPositions");
            for (String key : roomsObj.keySet()) {
                try {
                    int id = Integer.parseInt(key);
                    JsonElement el = roomsObj.get(key);
                    if (el != null && el.isJsonObject()) {
                        sorted.put(id, Vec3Data.fromJson(el.getAsJsonObject(), 0, 0, 0));
                    }
                } catch (NumberFormatException ignored) {}
            }
            model.roomPositions.putAll(sorted);
        }
        return model;
    }

    private void applyFromAreasSettings(AreasSettings s) {
        if (s == null) return;
        this.noReset = s.noReset;
        this.mustCopy = s.mustCopy;
        this.canJump = s.canJump;
        this.canInLava = s.canInLava;
        this.canSwim = s.canSwim;
        this.deadInDarknessTime = s.deadInDarknessTime;
        this.bannedBlock = new ArrayList<>();
        if (s.bannedBlock != null) {
            for (AreasSettings.MapBlockedBlockSetting entry : s.bannedBlock) {
                if (entry != null) {
                    this.bannedBlock.add(new BlockedBlockEntry(
                            entry.blockId(), entry.deathTimeForInnocent(), entry.deathTimeForKillers()));
                }
            }
        }
        this.canSimpleSwim = s.canSimpleSwim;
        this.canUnderWater = s.canUnderWater;
        this.allowInDeepWater = s.allowInDeepWater;
        this.enableOxygenDrowning = s.enableOxygenDrowning;
        this.killerNoDrowing = s.killerNoDrowing;
        this.mobEffects = cleanStringList(s.mobEffects);
        this.minigameQuestEnabled = s.minigameQuestEnabled;
        this.gravityModifier = s.gravityModifier;
        this.fallToDeathHeight = s.fallToDeathHeight;
        this.mapStatusBar = s.mapStatusBar == null ? MapStatusBarType.NONE : s.mapStatusBar;
        this.initialItems = cleanStringList(s.initialItems);

        this.snowEnabled = s.snowEnabled;
        this.sandEnabled = s.sandEnabled;
        this.fogEnabled = s.fogEnabled;
        this.fogEnd = s.fogEnd;
        this.fogShape = s.fogShape == null ? AreasSettings.FogShape.SPHERE : s.fogShape;
        this.weather = s.weather == null ? AreasSettings.MinecraftWeather.clear : s.weather;
        this.time = s.time;
        this.daylightCycle = s.daylightCycle;
        this.weatherCycle = s.weatherCycle;

        this.haveOutsideSound = s.haveOutsideSound;
        this.sceneOutsideSound = s.sceneOutsideSound == null
                ? AreasSettings.BackgroundAmbienceSound.train : s.sceneOutsideSound;

        this.meetingEnabled = s.meetingEnabled;
        this.meetingNoReporter = s.meetingNoReporter;
        this.meetingVoteEnabled = s.meetingVoteEnabled;
        this.meetingVoteProcessor = s.meetingVoteProcessor == null
                ? AreasSettings.VoteResultProcessor.GLOWING : s.meetingVoteProcessor;
        this.meetingVoteProcessorGlowingTime = s.meetingVoteProcessorGlowingTime;
        this.meetingVoteProcessorFunction = s.meetingVoteProcessorFunction == null
                ? "sre:meeting_vote_result" : s.meetingVoteProcessorFunction;
        if (s.meetingPosition != null) {
            this.meetingPosition = new Vec3Data(s.meetingPosition.x, s.meetingPosition.y, s.meetingPosition.z);
        }
        if (s.meetingChairScanBox != null) {
            this.meetingChairScanBox = new AabbData(
                    s.meetingChairScanBox.minX, s.meetingChairScanBox.minY, s.meetingChairScanBox.minZ,
                    s.meetingChairScanBox.maxX, s.meetingChairScanBox.maxY, s.meetingChairScanBox.maxZ);
        }
        this.meetingDiscussSeconds = s.meetingDiscussSeconds;
        this.meetingCooldownSeconds = s.meetingCooldownSeconds;
        this.meetingStartCooldown = s.meetingStartCooldown;
        this.meetingSpeakCooldownSeconds = s.meetingSpeakCooldownSeconds;
        this.bellMeetingEnabled = s.bellMeetingEnabled;
        this.bellMeetingStartCooldown = s.bellMeetingStartCooldown;
        this.bellMeetingCooldown = s.bellMeetingCooldown;
    }

    private void applyLegacyRootOverrides(JsonObject root) {
        if (hasBool(root, "noReset")) this.noReset = root.get("noReset").getAsBoolean();
        if (hasBool(root, "mustCopy")) this.mustCopy = root.get("mustCopy").getAsBoolean();
        if (hasBool(root, "haveOutsideSound")) this.haveOutsideSound = root.get("haveOutsideSound").getAsBoolean();
        if (hasString(root, "sceneOutsideSound")) {
            this.sceneOutsideSound = parseEnum(
                    AreasSettings.BackgroundAmbienceSound.class,
                    root.get("sceneOutsideSound").getAsString(),
                    AreasSettings.BackgroundAmbienceSound.train);
        }
        if (hasNumber(root, "fallToDeathHeight")) this.fallToDeathHeight = root.get("fallToDeathHeight").getAsInt();
        if (hasBool(root, "canJump")) this.canJump = root.get("canJump").getAsBoolean();
        if (hasBool(root, "canSwim")) this.canSimpleSwim = root.get("canSwim").getAsBoolean();
        if (hasBool(root, "enableOxygenDrowning")) {
            this.enableOxygenDrowning = root.get("enableOxygenDrowning").getAsBoolean();
        }
        if (hasString(root, "mapStatusBar")) {
            this.mapStatusBar = MapStatusBarType.byName(root.get("mapStatusBar").getAsString());
        }
        if (hasBool(root, "snowEnabled")) this.snowEnabled = root.get("snowEnabled").getAsBoolean();
        if (hasBool(root, "sandEnabled")) this.sandEnabled = root.get("sandEnabled").getAsBoolean();
        if (hasBool(root, "fogEnabled")) this.fogEnabled = root.get("fogEnabled").getAsBoolean();
        if (hasNumber(root, "fogEnd")) this.fogEnd = root.get("fogEnd").getAsFloat();
        if (hasString(root, "fogShape")) {
            this.fogShape = parseEnum(
                    AreasSettings.FogShape.class,
                    root.get("fogShape").getAsString().toUpperCase(Locale.ROOT),
                    AreasSettings.FogShape.SPHERE);
        }
        if (hasString(root, "weather")) {
            this.weather = parseEnum(
                    AreasSettings.MinecraftWeather.class,
                    root.get("weather").getAsString(),
                    AreasSettings.MinecraftWeather.clear);
        }
        if (hasNumber(root, "gravity")) {
            this.gravityModifier = root.get("gravity").getAsDouble() - 0.08;
        }
        if (root.has("effect")) {
            List<String> effects = new ArrayList<>();
            JsonElement el = root.get("effect");
            if (el.isJsonArray()) {
                for (JsonElement item : el.getAsJsonArray()) {
                    if (item.isJsonPrimitive()) {
                        String val = safeTrim(item.getAsString());
                        if (!val.isEmpty()) effects.add(val);
                    }
                }
            } else if (el.isJsonPrimitive()) {
                String val = safeTrim(el.getAsString());
                if (!val.isEmpty()) effects.add(val);
            }
            this.mobEffects = effects;
        }
        if (hasNumber(root, "time")) this.time = root.get("time").getAsLong();
        if (hasBool(root, "daylightCycle")) this.daylightCycle = root.get("daylightCycle").getAsBoolean();
        if (hasBool(root, "weatherCycle")) this.weatherCycle = root.get("weatherCycle").getAsBoolean();
        if (hasBool(root, "minigameQuestEnabled")) {
            this.minigameQuestEnabled = root.get("minigameQuestEnabled").getAsBoolean();
        }
        if (root.has("initialItems") && root.get("initialItems").isJsonArray()) {
            this.initialItems = readStringList(root, "initialItems");
        }
    }

    public AreasSettings toAreasSettings() {
        AreasSettings s = new AreasSettings();
        s.noReset = noReset;
        s.mustCopy = mustCopy;
        s.canJump = canJump;
        s.canInLava = canInLava;
        s.canSwim = canSwim;
        s.deadInDarknessTime = deadInDarknessTime;
        s.bannedBlock = new ArrayList<>();
        if (bannedBlock != null) {
            for (BlockedBlockEntry entry : bannedBlock) {
                if (entry != null && entry.blockId != null && !entry.blockId.isBlank()) {
                    s.bannedBlock.add(new AreasSettings.MapBlockedBlockSetting(
                            entry.blockId.trim().toLowerCase(Locale.ROOT),
                            entry.deathTimeForInnocent,
                            entry.deathTimeForKillers));
                }
            }
        }
        s.canSimpleSwim = canSimpleSwim;
        s.canUnderWater = canUnderWater;
        s.allowInDeepWater = allowInDeepWater;
        s.enableOxygenDrowning = enableOxygenDrowning;
        s.killerNoDrowing = killerNoDrowing;
        s.mobEffects = new ArrayList<>(cleanStringList(mobEffects));
        s.minigameQuestEnabled = minigameQuestEnabled;
        s.gravityModifier = gravityModifier;
        s.fallToDeathHeight = fallToDeathHeight;
        s.mapStatusBar = mapStatusBar == null ? MapStatusBarType.NONE : mapStatusBar;
        s.initialItems = new ArrayList<>(cleanStringList(initialItems));

        s.snowEnabled = snowEnabled;
        s.sandEnabled = sandEnabled;
        s.fogEnabled = fogEnabled;
        s.fogEnd = fogEnd;
        s.fogShape = fogShape == null ? AreasSettings.FogShape.SPHERE : fogShape;
        s.weather = weather == null ? AreasSettings.MinecraftWeather.clear : weather;
        s.time = time;
        s.daylightCycle = daylightCycle;
        s.weatherCycle = weatherCycle;

        s.haveOutsideSound = haveOutsideSound;
        s.sceneOutsideSound = sceneOutsideSound == null
                ? AreasSettings.BackgroundAmbienceSound.train : sceneOutsideSound;

        s.meetingEnabled = meetingEnabled;
        s.meetingNoReporter = meetingNoReporter;
        s.meetingVoteEnabled = meetingVoteEnabled;
        s.meetingVoteProcessor = meetingVoteProcessor == null
                ? AreasSettings.VoteResultProcessor.GLOWING : meetingVoteProcessor;
        s.meetingVoteProcessorGlowingTime = meetingVoteProcessorGlowingTime;
        s.meetingVoteProcessorFunction = meetingVoteProcessorFunction == null
                ? "" : meetingVoteProcessorFunction.trim();
        Vec3Data mp = meetingPosition == null ? new Vec3Data(0, 0, 0) : meetingPosition;
        s.meetingPosition = new AreasSettingUtils.StoreableVec3(mp.x, mp.y, mp.z);
        AabbData scan = (meetingChairScanBox == null ? new AabbData(-12, -3, -12, 12, 3, 12) : meetingChairScanBox)
                .normalized();
        s.meetingChairScanBox = new AreasSettingUtils.StoreableAABB(
                scan.minX, scan.minY, scan.minZ, scan.maxX, scan.maxY, scan.maxZ);
        s.meetingDiscussSeconds = meetingDiscussSeconds;
        s.meetingCooldownSeconds = meetingCooldownSeconds;
        s.meetingStartCooldown = meetingStartCooldown;
        s.meetingSpeakCooldownSeconds = meetingSpeakCooldownSeconds;
        s.bellMeetingEnabled = bellMeetingEnabled;
        s.bellMeetingStartCooldown = bellMeetingStartCooldown;
        s.bellMeetingCooldown = bellMeetingCooldown;
        return s;
    }

    /**
     * Merges this model into a copy of {@code existingRoot}, preserving unknown keys (such as
     * {@code sceneAsset}) while removing legacy top-level keys that would shadow {@code settings}.
     */
    public JsonObject mergeIntoJson(JsonObject existingRoot) {
        JsonObject out = existingRoot == null ? new JsonObject() : existingRoot.deepCopy();
        for (String legacyKey : LEGACY_TOP_LEVEL_SETTINGS_KEYS) {
            out.remove(legacyKey);
        }

        out.add("settings", GSON.toJsonTree(toAreasSettings()));
        out.add("spawnPos", (spawnPos == null ? new PosOrientData() : spawnPos).toJson());
        out.add("spectatorSpawnPos", (spectatorSpawnPos == null
                ? new PosOrientData(-68, 133, -535.5, -90, 15) : spectatorSpawnPos).toJson());
        out.add("readyArea", (readyArea == null ? new AabbData(0, 0, 0, 100, 10, 100) : readyArea).toJson());
        out.add("playAreaOffset", (playAreaOffset == null ? new Vec3Data() : playAreaOffset).toJson());
        out.add("playArea", (playArea == null ? new AabbData(0, 0, 0, 100, 10, 100) : playArea).toJson());

        String trimmedSceneId = safeTrim(sceneId);
        if (!trimmedSceneId.isEmpty()) {
            out.addProperty("scene", trimmedSceneId);
            out.remove("sceneArea");
            out.remove("sceneScroll");
            out.remove("sceneDisplayOffset");
            out.remove("sceneAsset");
        } else if (sceneAreaConfigured) {
            out.remove("scene");
            out.add("sceneArea", (sceneArea == null ? new AabbData(0, 20, 0, 100, 30, 100) : sceneArea).toJson());
            AreasWorldComponent.ScrollAxis axis = sceneScroll == null
                    ? AreasWorldComponent.ScrollAxis.X : sceneScroll;
            out.addProperty("sceneScroll", axis.name());
            out.add("sceneDisplayOffset", (sceneDisplayOffset == null ? new Vec3Data() : sceneDisplayOffset).toJson());
        } else {
            out.remove("scene");
            out.remove("sceneArea");
            out.remove("sceneScroll");
            out.remove("sceneDisplayOffset");
            out.remove("sceneAsset");
        }

        out.add("resetPasteArea", (resetPasteArea == null ? new AabbData() : resetPasteArea).toJson());
        out.add("resetTemplateArea", (resetTemplateArea == null ? new AabbData() : resetTemplateArea).toJson());
        out.addProperty("roomCount", Math.max(1, roomCount));

        JsonObject roomsObj = new JsonObject();
        if (roomPositions != null) {
            TreeMap<Integer, Vec3Data> sorted = new TreeMap<>(roomPositions);
            for (var entry : sorted.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    roomsObj.add(String.valueOf(entry.getKey()), entry.getValue().toJson());
                }
            }
        }
        out.add("roomPositions", roomsObj);

        out.add("disabledTasks", toJsonArray(dedupStringList(disabledTasks)));
        out.add("disabledRoles", toJsonArray(dedupStringList(disabledRoles)));
        out.add("disabledModifiers", toJsonArray(dedupStringList(disabledModifiers)));
        out.add("enableSceneTask", toJsonArray(dedupStringList(enableSceneTask)));
        out.add("gameModes", toJsonArray(dedupStringList(gameModes)));
        return out;
    }

    /**
     * Validates all fields before persisting to disk. Returns {@code null} when valid,
     * otherwise a user-facing Chinese validation error message.
     */
    public String validate() {
        if (!Double.isFinite(gravityModifier) || Math.abs(gravityModifier) > 10.0) {
            return "额外重力参数必须在 -10 到 10 之间";
        }
        if (deadInDarknessTime < 0 || deadInDarknessTime > 72000) {
            return "黑暗中死亡时间必须在 0–72000 tick 之间";
        }
        if (fallToDeathHeight < 0 || fallToDeathHeight > 1024) {
            return "致死跌落高度必须在 0–1024 之间";
        }
        if (!Float.isFinite(fogEnd) || fogEnd < 0.0f || fogEnd > 4096.0f) {
            return "雾气可见距离必须在 0–4096 之间";
        }
        if (time < 0L || time > 24000000L) {
            return "时间 tick 必须为非负整数";
        }
        if (meetingDiscussSeconds < 0 || meetingDiscussSeconds > 3600) {
            return "会议讨论时长必须在 0–3600 秒之间";
        }
        if (meetingCooldownSeconds < 0 || meetingCooldownSeconds > 3600) {
            return "会议冷却时间必须在 0–3600 秒之间";
        }
        if (meetingStartCooldown < 0 || meetingStartCooldown > 3600) {
            return "会议开局冷却必须在 0–3600 秒之间";
        }
        if (meetingSpeakCooldownSeconds < 0 || meetingSpeakCooldownSeconds > 600) {
            return "举手发言冷却必须在 0–600 秒之间";
        }
        if (meetingVoteProcessorGlowingTime < 0 || meetingVoteProcessorGlowingTime > 3600) {
            return "会议发光时长必须在 0–3600 秒之间";
        }
        if (bellMeetingStartCooldown < 0 || bellMeetingStartCooldown > 3600) {
            return "摇铃会议开局冷却必须在 0–3600 秒之间";
        }
        if (bellMeetingCooldown < 0 || bellMeetingCooldown > 3600) {
            return "摇铃会议冷却必须在 0–3600 秒之间";
        }
        String fn = safeTrim(meetingVoteProcessorFunction);
        if (!fn.isEmpty() && !FUNCTION_ID_PATTERN.matcher(fn).matches()) {
            return "会议处理函数格式无效：" + fn;
        }
        if (meetingVoteProcessor == AreasSettings.VoteResultProcessor.FUNCTION && fn.isEmpty()) {
            return "处理方式为函数时必须填写会议处理函数 ID";
        }

        if (initialItems != null) {
            if (initialItems.size() > MAX_LIST_ENTRIES) return "初始物品条目数量过多（上限 " + MAX_LIST_ENTRIES + "）";
            for (String item : initialItems) {
                String trimmed = safeTrim(item);
                if (trimmed.isEmpty()) continue;
                if (!MapInitialItems.validEntry(trimmed)) {
                    return "初始物品格式无效（应为 物品ID;正整数数量）：" + trimmed;
                }
            }
        }
        if (mobEffects != null) {
            if (mobEffects.size() > MAX_LIST_ENTRIES) return "药水效果条目数量过多（上限 " + MAX_LIST_ENTRIES + "）";
            for (String effect : mobEffects) {
                String trimmed = safeTrim(effect);
                if (trimmed.isEmpty()) continue;
                String err = validateMobEffectEntry(trimmed);
                if (err != null) return err;
            }
        }
        if (bannedBlock != null) {
            if (bannedBlock.size() > MAX_LIST_ENTRIES) return "禁止踩踏方块数量过多（上限 " + MAX_LIST_ENTRIES + "）";
            for (BlockedBlockEntry entry : bannedBlock) {
                if (entry == null) continue;
                String id = safeTrim(entry.blockId).toLowerCase(Locale.ROOT);
                if (id.isEmpty() || !RESOURCE_ID_PATTERN.matcher(id).matches()) {
                    return "禁踩方块 ID 格式无效（需 namespace:path）：" + entry.blockId;
                }
                if (entry.deathTimeForInnocent < -1 || entry.deathTimeForInnocent > 72000
                        || entry.deathTimeForKillers < -1 || entry.deathTimeForKillers > 72000) {
                    return "禁踩方块死亡时间必须在 -1 到 72000 tick 之间：" + id;
                }
            }
        }

        String listErr = validateStringSet(disabledTasks, "禁用任务");
        if (listErr != null) return listErr;
        listErr = validateStringSet(disabledRoles, "禁用职业");
        if (listErr != null) return listErr;
        listErr = validateStringSet(disabledModifiers, "禁用修饰符");
        if (listErr != null) return listErr;
        listErr = validateStringSet(enableSceneTask, "启用场景任务");
        if (listErr != null) return listErr;
        listErr = validateStringSet(gameModes, "支持游戏模式");
        if (listErr != null) return listErr;

        String spatialErr = validatePosOrient(spawnPos, "玩家出生点");
        if (spatialErr != null) return spatialErr;
        spatialErr = validatePosOrient(spectatorSpawnPos, "旁观者出生点");
        if (spatialErr != null) return spatialErr;
        spatialErr = validateVec3(playAreaOffset, "游玩区偏移");
        if (spatialErr != null) return spatialErr;
        spatialErr = validateVec3(meetingPosition, "会议地点坐标");
        if (spatialErr != null) return spatialErr;
        spatialErr = validateVec3(sceneDisplayOffset, "场景显示偏移");
        if (spatialErr != null) return spatialErr;
        spatialErr = validateAabb(readyArea, "准备区域");
        if (spatialErr != null) return spatialErr;
        spatialErr = validateAabb(playArea, "游玩区域");
        if (spatialErr != null) return spatialErr;
        spatialErr = validateAabb(resetTemplateArea, "重置模板区域");
        if (spatialErr != null) return spatialErr;
        spatialErr = validateAabb(resetPasteArea, "重置粘贴区域");
        if (spatialErr != null) return spatialErr;
        spatialErr = validateAabb(meetingChairScanBox, "会议椅子扫描矩阵");
        if (spatialErr != null) return spatialErr;
        if (sceneAreaConfigured) {
            spatialErr = validateAabb(sceneArea, "场景区域");
            if (spatialErr != null) return spatialErr;
        }
        String trimmedScene = safeTrim(sceneId);
        if (trimmedScene.length() > 128 || trimmedScene.contains("..")) {
            return "场景 ID 格式无效：" + trimmedScene;
        }

        if (roomCount < 1 || roomCount > MAX_ROOM_COUNT) {
            return "房间数量必须在 1–" + MAX_ROOM_COUNT + " 之间";
        }
        if (roomPositions != null) {
            for (var entry : roomPositions.entrySet()) {
                Integer roomId = entry.getKey();
                if (roomId == null || roomId < 1 || roomId > roomCount) {
                    return "房间编号 " + roomId + " 超出房间数量范围（1–" + roomCount + "）";
                }
                spatialErr = validateVec3(entry.getValue(), "房间 " + roomId + " 坐标");
                if (spatialErr != null) return spatialErr;
            }
        }
        return null;
    }

    public static String validateMobEffectEntry(String entry) {
        String trimmed = safeTrim(entry);
        if (trimmed.isEmpty()) return "药水效果不能为空";
        String[] parts = trimmed.split(",", -1);
        if (parts.length > 2) return "药水效果格式无效（应为 药水ID,等级）：" + trimmed;
        String id = parts[0].trim().toLowerCase(Locale.ROOT);
        if (!RESOURCE_ID_PATTERN.matcher(id).matches()) {
            return "药水 ID 格式无效（需 namespace:path）：" + parts[0];
        }
        if (parts.length == 2) {
            try {
                int amp = Integer.parseInt(parts[1].trim());
                if (amp < 0 || amp > 255) {
                    return "药水等级必须在 0–255 之间：" + trimmed;
                }
            } catch (NumberFormatException e) {
                return "药水等级必须为整数：" + trimmed;
            }
        }
        return null;
    }

    private static String validateStringSet(List<String> list, String label) {
        if (list == null) return null;
        if (list.size() > MAX_LIST_ENTRIES) return label + "数量超出上限（" + MAX_LIST_ENTRIES + "）";
        for (String item : list) {
            if (item != null && item.length() > 128) return label + "包含过长条目";
        }
        return null;
    }

    private static String validatePosOrient(PosOrientData pos, String label) {
        if (pos == null) return label + "不能为空";
        if (!validCoord(pos.x) || !validCoord(pos.y) || !validCoord(pos.z)) {
            return label + "坐标包含无效或越界数值";
        }
        if (!Float.isFinite(pos.yaw) || !Float.isFinite(pos.pitch)) {
            return label + "朝向包含无效数值";
        }
        return null;
    }

    private static String validateVec3(Vec3Data vec, String label) {
        if (vec == null) return label + "不能为空";
        if (!validCoord(vec.x) || !validCoord(vec.y) || !validCoord(vec.z)) {
            return label + "包含无效或越界数值";
        }
        return null;
    }

    private static String validateAabb(AabbData box, String label) {
        if (box == null) return label + "不能为空";
        if (!validCoord(box.minX) || !validCoord(box.minY) || !validCoord(box.minZ)
                || !validCoord(box.maxX) || !validCoord(box.maxY) || !validCoord(box.maxZ)) {
            return label + "包含无效或越界坐标";
        }
        return null;
    }

    private static boolean validCoord(double value) {
        return Double.isFinite(value) && Math.abs(value) <= MAX_COORD;
    }

    private static List<String> readStringList(JsonObject root, String key) {
        List<String> out = new ArrayList<>();
        if (root == null || !root.has(key) || !root.get(key).isJsonArray()) return out;
        for (JsonElement el : root.getAsJsonArray(key)) {
            if (el != null && el.isJsonPrimitive()) {
                String v = safeTrim(el.getAsString());
                if (!v.isEmpty() && !out.contains(v)) out.add(v);
            }
        }
        return out;
    }

    private static List<String> cleanStringList(List<String> source) {
        List<String> out = new ArrayList<>();
        if (source == null) return out;
        for (String item : source) {
            String trimmed = safeTrim(item);
            if (!trimmed.isEmpty()) out.add(trimmed);
        }
        return out;
    }

    private static List<String> dedupStringList(List<String> source) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (source != null) {
            for (String item : source) {
                String trimmed = safeTrim(item);
                if (!trimmed.isEmpty()) set.add(trimmed);
            }
        }
        return new ArrayList<>(set);
    }

    private static JsonArray toJsonArray(List<String> list) {
        JsonArray arr = new JsonArray();
        for (String item : list) arr.add(item);
        return arr;
    }

    private static boolean hasBool(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() && obj.get(key).getAsJsonPrimitive().isBoolean();
    }

    private static boolean hasNumber(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() && obj.get(key).getAsJsonPrimitive().isNumber();
    }

    private static boolean hasString(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() && obj.get(key).getAsJsonPrimitive().isString();
    }

    private static double readDouble(JsonObject obj, String key, double fallback) {
        if (!hasNumber(obj, key)) return fallback;
        double v = obj.get(key).getAsDouble();
        return Double.isFinite(v) ? v : fallback;
    }

    private static float readFloat(JsonObject obj, String key, float fallback) {
        if (!hasNumber(obj, key)) return fallback;
        float v = obj.get(key).getAsFloat();
        return Float.isFinite(v) ? v : fallback;
    }

    private static int readInt(JsonObject obj, String key, int fallback) {
        if (!hasNumber(obj, key)) return fallback;
        try {
            return obj.get(key).getAsInt();
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String raw, E fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String trimmed = raw.trim();
        for (E constant : type.getEnumConstants()) {
            if (constant.name().equalsIgnoreCase(trimmed)) return constant;
        }
        return fallback;
    }

    private static String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }
}
