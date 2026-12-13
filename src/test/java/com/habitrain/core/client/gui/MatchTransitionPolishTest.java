package com.habitrain.core.client.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MatchTransitionPolishTest {
    @Test
    void pileExcludesHeroIvoryPalette() {
        for (TicketArt.Palette palette : TicketArt.PILE) {
            assertNotSame(TicketArt.IVORY, palette, "Hero IVORY palette must remain exclusive to the center boarding ticket");
        }
        assertTrue(TicketArt.PILE.length >= 4);
    }

    @Test
    void springStampPunchReboundAndComplementaryTearBehaveSmoothly() {
        assertEquals(1.42f, TicketArt.stampSpringScale(0.0f, 1.42f), 1.0e-5f);
        assertEquals(0.96f, TicketArt.stampSpringScale(0.58f, 1.42f), 1.0e-4f);
        assertEquals(1.0f, TicketArt.stampSpringScale(1.0f, 1.42f), 1.0e-5f);

        assertEquals(0.0f, TicketArt.punchRebound(0.0f), 1.0e-5f);
        assertTrue(TicketArt.punchRebound(0.48f) > 1.05f, "Punch rebound should overshoot slightly on impact");
        assertTrue(TicketArt.punchRebound(0.82f) < 0.99f, "Punch rebound should recoil before settling");
        assertEquals(1.0f, TicketArt.punchRebound(1.0f), 1.0e-5f);

        assertEquals(0.0f, TicketArt.tearToothOffset(6.0f, 6.0f, 160.0f), 1.0e-5f);
        assertEquals(0.0f, TicketArt.tearToothOffset(154.0f, 6.0f, 160.0f), 1.0e-5f);
        float midOffset = TicketArt.tearToothOffset(80.0f, 6.0f, 160.0f);
        assertTrue(Math.abs(midOffset) <= 2.2f);
    }

    @Test
    void humanizesRawModeIdsAndResolvesLocalizedModeKeys() throws Exception {
        assertEquals("Classic", OptionVoteTexts.humanizeId("classic"));
        assertEquals("Repair Escape", OptionVoteTexts.humanizeId("canyuesama:repair_escape"));
        assertEquals("Loose Ends", OptionVoteTexts.humanizeId("wathe:loose_ends"));

        for (String lang : new String[]{"zh_cn", "en_us"}) {
            JsonObject dict = loadLang(lang);
            for (String key : new String[]{
                    "vote.habitrain_core.option.classic",
                    "vote.habitrain_core.option.sre.murder",
                    "vote.habitrain_core.option.sre.repair",
                    "vote.habitrain_core.option.canyuesama.repair_escape",
                    "vote.habitrain_core.option.wathe.loose_ends",
                    "vote.habitrain_core.transition.gate.sub",
                    "vote.habitrain_core.transition.class.sub",
                    "vote.habitrain_core.transition.assigning_roles",
                    "vote.habitrain_core.transition.assigning_roles_elapsed",
                    "gameend.habitrain_core.ticket.souvenir.sub",
                    "gameend.habitrain_core.ticket.honor_seal",
                    "gameend.habitrain_core.stub.role_killer",
                    "gameend.habitrain_core.stub.role_sheriff",
                    "gameend.habitrain_core.stub.role_neutral",
                    "gameend.habitrain_core.stub.role_civilian"
            }) {
                assertTrue(dict.has(key), lang + " missing key: " + key);
                assertFalse(dict.get(key).getAsString().isBlank(), lang + " blank key: " + key);
            }
        }
    }

    @Test
    void delaysSettlementBackdropFadeUntilLateBurnAndDifferentiatesFactionStampFx() {
        float fullCover = GameEndTransitionScreen.computeBackdropCover(1.0f, true, 0.0f);
        assertEquals(1.0f, fullCover, 1.0e-4f);

        float midBurnCover = GameEndTransitionScreen.computeBackdropCover(1.0f, true, 0.50f);
        assertTrue(midBurnCover * 0.94f >= 0.56f, "Mid-burn veil must remain dark enough to prevent peach-pink sky washout");

        float kneeCover = GameEndTransitionScreen.computeBackdropCover(1.0f, true, 0.62f);
        assertEquals(0.52f, kneeCover * 0.94f, 0.01f);

        assertEquals(0.0f, GameEndTransitionScreen.computeBackdropCover(1.0f, true, 1.0f), 1.0e-4f);

        assertTrue(GameEndTransitionScreen.usesBloodDrips("KILLERS", "", 0));
        assertTrue(GameEndTransitionScreen.usesBloodDrips("LOOSE_END", "", 0));
        assertTrue(GameEndTransitionScreen.usesBloodDrips("NIAN_SHOU", "", 0));
        assertTrue(GameEndTransitionScreen.usesBloodDrips("CUSTOM", "shadow_assassin", 0));
        assertTrue(GameEndTransitionScreen.usesBloodDrips("CUSTOM", "custom_faction", 0xFFD82028));

        assertFalse(GameEndTransitionScreen.usesBloodDrips("PASSENGERS", "", 0));
        assertFalse(GameEndTransitionScreen.usesBloodDrips("TIME", "", 0));
        assertFalse(GameEndTransitionScreen.usesBloodDrips("LOVERS", "", 0));
        assertFalse(GameEndTransitionScreen.usesBloodDrips("GAMBLER", "", 0));
        assertFalse(GameEndTransitionScreen.usesBloodDrips("RECORDER", "", 0));
        assertFalse(GameEndTransitionScreen.usesBloodDrips("CUSTOM", "recorder", 0xFFFFE1A0));
    }

    @Test
    void paperSheetMacroCrumpleRemainsSmoothWithoutVertexSpikes() {
        PaperSheet sheet = new PaperSheet();
        PaperSheet.Pose crumpled = PaperSheet.Pose.rest(320.0f, 180.0f).withCrumple(0.0045f);
        sheet.layout(640.0f, 360.0f, 48.0f, 28.0f, 544.0f, 304.0f, crumpled, null, 393003);

        // 相邻采样点屏幕投影间距应平滑连续，绝不出现白噪声尖刺突变
        float prevX = sheet.projectX(0.0f, 0.5f);
        for (int step = 1; step <= 48; step++) {
            float u = step / 48.0f;
            float curX = sheet.projectX(u, 0.5f);
            float dx = curX - prevX;
            assertTrue(dx > 9.5f && dx < 13.2f, "Unexpected horizontal projection spike dx=" + dx + " at step " + step);
            prevX = curX;
        }
    }

    private static JsonObject loadLang(String lang) throws Exception {
        String path = "/assets/habitrain_core/lang/" + lang + ".json";
        try (var stream = MatchTransitionPolishTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
