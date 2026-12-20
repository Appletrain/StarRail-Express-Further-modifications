package com.habitrain.core.config;

import com.google.gson.JsonObject;

public final class MapVoteEntry {
    public static final int MAX_AUTHOR_LENGTH = 64;
    public boolean enabled = true;
    public String displayName = "";
    /** Optional opening ticket credit, independent of the world profile override. */
    public String author = "";
    /** Recommended minimum players for this map; 0 = no minimum (any count matches). */
    public int minPlayers = 0;
    /** Recommended maximum players for this map; 0 = unlimited. */
    public int maxPlayers = 0;
    /** Optional Mod Menu-owned information sheet; null keeps world maps.json authoritative. */
    public MapVoteProfileSettings profile;

    public static MapVoteEntry createDefault() {
        return new MapVoteEntry();
    }

    public static String normalizeAuthor(String value) {
        if (value == null || value.isBlank()) return "";
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < value.length();) {
            int cp = value.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isISOControl(cp) || cp == '§' || cp == 0x2028 || cp == 0x2029
                    || Character.getType(cp) == Character.SURROGATE) continue;
            if (result.length() + Character.charCount(cp) > MAX_AUTHOR_LENGTH) break;
            result.appendCodePoint(cp);
        }
        return result.toString().strip();
    }

    /** True when {@code playerCount} falls inside this map's recommended range (0 = open). */
    public boolean matchesPlayerCount(int playerCount) {
        if (minPlayers > 0 && playerCount < minPlayers) return false;
        if (maxPlayers > 0 && playerCount > maxPlayers) return false;
        return true;
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("enabled", enabled);
        o.addProperty("displayName", displayName != null ? displayName : "");
        String credit = normalizeAuthor(author);
        if (!credit.isEmpty()) o.addProperty("author", credit);
        o.addProperty("minPlayers", Math.max(0, minPlayers));
        o.addProperty("maxPlayers", Math.max(0, maxPlayers));
        if (profile != null) {
            o.add("profile", profile.toJson());
        }
        return o;
    }

    public static MapVoteEntry fromJson(JsonObject o) {
        MapVoteEntry e = new MapVoteEntry();
        if (o.has("enabled")) e.enabled = o.get("enabled").getAsBoolean();
        if (o.has("displayName")) e.displayName = o.get("displayName").getAsString();
        if (o.has("author") && o.get("author").isJsonPrimitive() && o.getAsJsonPrimitive("author").isString()) {
            e.author = normalizeAuthor(o.get("author").getAsString());
        }
        if (o.has("minPlayers")) e.minPlayers = Math.max(0, o.get("minPlayers").getAsInt());
        if (o.has("maxPlayers")) e.maxPlayers = Math.max(0, o.get("maxPlayers").getAsInt());
        if (o.has("profile") && o.get("profile").isJsonObject()) {
            e.profile = MapVoteProfileSettings.fromJson(o.getAsJsonObject("profile"));
        }
        return e;
    }
}
