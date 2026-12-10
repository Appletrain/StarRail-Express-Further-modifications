package com.habitrain.core.scene.client.replay;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

class ReplayVideoTicketModeTest {

    @Test
    void murderModeIdsUseDedicatedVideoTicketTranslationKey() {
        Component fallback = Component.literal("经典列车谋杀案");
        for (String id : new String[]{
                "sre:murder",
                "habitrain_core:sre:murder",
                "habitrain_core:sre/murder",
                "sre/murder",
                "murder",
                "  SRE:MURDER  "
        }) {
            Component mode = ReplayVideoOverlay.ticketMode(id, fallback);
            TranslatableContents contents = assertInstanceOf(TranslatableContents.class, mode.getContents());
            assertEquals("habitrain_core.replay_video.ticket.mode.murder", contents.getKey(), "modeId=" + id);
        }
    }

    @Test
    void nonMurderAndBlankModesPreserveFallbackBehavior() {
        Component repair = Component.literal("修复逃脱模式");
        Component rotation = Component.literal("职业轮选模式");
        assertSame(repair, ReplayVideoOverlay.ticketMode("sre:repair", repair));
        assertSame(rotation, ReplayVideoOverlay.ticketMode("sre:role_rotation", rotation));
        assertEquals("-", ReplayVideoOverlay.ticketMode(null, Component.empty()).getString());
        assertEquals("-", ReplayVideoOverlay.ticketMode("sre:repair", Component.literal("   ")).getString());
    }

    @Test
    void languageFilesOverrideTicketMurderLabelAndProvideAllRestoredModeVoteOptions() throws Exception {
        JsonObject zh = JsonParser.parseString(Files.readString(
                Path.of("src", "main", "resources", "assets", "habitrain_core", "lang", "zh_cn.json"),
                StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject en = JsonParser.parseString(Files.readString(
                Path.of("src", "main", "resources", "assets", "habitrain_core", "lang", "en_us.json"),
                StandardCharsets.UTF_8)).getAsJsonObject();

        assertEquals("苹果列车谋杀案", zh.get("habitrain_core.replay_video.ticket.mode.murder").getAsString());
        assertEquals("经典列车谋杀案", zh.get("vote.habitrain_core.option.habitrain_core.sre.murder").getAsString());
        assertEquals("职业轮选模式", zh.get("vote.habitrain_core.option.habitrain_core.sre.role_rotation").getAsString());
        assertEquals("烫手的山芋模式", zh.get("vote.habitrain_core.option.habitrain_core.sre.tnt_tag").getAsString());
        assertEquals("邪恶战争", zh.get("vote.habitrain_core.option.habitrain_core.sre.evil_war").getAsString());
        assertEquals("超级亡命徒模式", zh.get("vote.habitrain_core.option.habitrain_core.sre.super_loose_end").getAsString());
        assertEquals("赌徒模式", zh.get("vote.habitrain_core.option.habitrain_core.sre.gambler").getAsString());
        assertEquals("阳光自选模式", zh.get("vote.habitrain_core.option.habitrain_core.sre.role_pick").getAsString());
        assertEquals("Apple Train Murder", en.get("habitrain_core.replay_video.ticket.mode.murder").getAsString());
        assertEquals("Classic Train Murder", en.get("vote.habitrain_core.option.habitrain_core.sre.murder").getAsString());
        assertEquals("Role Rotation", en.get("vote.habitrain_core.option.habitrain_core.sre.role_rotation").getAsString());
        assertEquals("Hot Potato", en.get("vote.habitrain_core.option.habitrain_core.sre.tnt_tag").getAsString());
        assertEquals("Evil War", en.get("vote.habitrain_core.option.habitrain_core.sre.evil_war").getAsString());
        assertEquals("Super Loose End", en.get("vote.habitrain_core.option.habitrain_core.sre.super_loose_end").getAsString());
        assertEquals("Gambler Mode", en.get("vote.habitrain_core.option.habitrain_core.sre.gambler").getAsString());
        assertEquals("Sunny Role Pick", en.get("vote.habitrain_core.option.habitrain_core.sre.role_pick").getAsString());
    }
}
