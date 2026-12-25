package com.habitrain.core.network;

import com.habitrain.core.client.gui.menu.ConfigMenuScreen;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuGatePacketsTest {

    @Test
    void menuGatePayloadRoundTripsAllFiveFlags() {
        MenuGatePayload input = new MenuGatePayload(true, false, true, true, true);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        MenuGatePayload.CODEC.encode(buf, input);
        MenuGatePayload decoded = MenuGatePayload.CODEC.decode(buf);

        assertTrue(decoded.isEnabled());
        assertFalse(decoded.youAreAllowed());
        assertTrue(decoded.isDedicatedServer());
        assertTrue(decoded.isMapGateEnabled());
        assertTrue(decoded.youAreMapAllowed());
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void menuGatePayloadDecodesLegacyThreeBytePacketGracefully() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeBoolean(true);
        buf.writeBoolean(false);
        buf.writeBoolean(true);

        MenuGatePayload decoded = MenuGatePayload.CODEC.decode(buf);
        assertTrue(decoded.isEnabled());
        assertFalse(decoded.youAreAllowed());
        assertTrue(decoded.isDedicatedServer());
        assertTrue(decoded.isMapGateEnabled(), "旧 3 字节包应回退使用 enabled");
        assertFalse(decoded.youAreMapAllowed(), "旧 3 字节包应回退使用 youAreAllowed");
    }

    @Test
    void menuGateAdminActionRequestRoundTripsAndRejectsOversizedUtf() {
        UUID reqId = UUID.randomUUID();
        MenuGateAdminPackets.ActionRequest req = new MenuGateAdminPackets.ActionRequest(
                reqId, MenuGateAdminPackets.Action.ADD_MAP_ALLOWED, false, "MapBuilder01");
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        MenuGateAdminPackets.ActionRequest.CODEC.encode(buf, req);
        MenuGateAdminPackets.ActionRequest decoded = MenuGateAdminPackets.ActionRequest.CODEC.decode(buf);

        assertEquals(reqId, decoded.requestId());
        assertEquals(MenuGateAdminPackets.Action.ADD_MAP_ALLOWED, decoded.action());
        assertFalse(decoded.boolValue());
        assertEquals("MapBuilder01", decoded.target());

        // Malformed oversized UTF length rejected before allocation
        FriendlyByteBuf bad = new FriendlyByteBuf(Unpooled.buffer());
        bad.writeUUID(reqId);
        bad.writeEnum(MenuGateAdminPackets.Action.ADD_ALLOWED);
        bad.writeBoolean(false);
        bad.writeVarInt(999_999);
        assertThrows(DecoderException.class, () -> MenuGateAdminPackets.ActionRequest.CODEC.decode(bad));
    }

    @Test
    void menuGateAdminSnapshotRoundTripsAndRejectsForgedListCount() {
        UUID reqId = UUID.randomUUID();
        MenuGateAdminPackets.Snapshot snap = new MenuGateAdminPackets.Snapshot(
                reqId,
                MenuGateAdminPackets.Status.OK,
                true,
                true,
                true,
                List.of(new MenuGateAdminPackets.PlayerEntry("Admin", "00000000-0000-0000-0000-000000000001", true)),
                List.of(new MenuGateAdminPackets.PlayerEntry("Mapper", "00000000-0000-0000-0000-000000000002", false)),
                List.of(new MenuGateAdminPackets.OnlinePlayerEntry("Mapper", "00000000-0000-0000-0000-000000000002", 2)),
                "ok"
        );
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        MenuGateAdminPackets.Snapshot.CODEC.encode(buf, snap);
        MenuGateAdminPackets.Snapshot decoded = MenuGateAdminPackets.Snapshot.CODEC.decode(buf);

        assertEquals(reqId, decoded.requestId());
        assertEquals(MenuGateAdminPackets.Status.OK, decoded.status());
        assertTrue(decoded.dedicatedServer());
        assertTrue(decoded.enabled());
        assertTrue(decoded.mapGateEnabled());
        assertEquals(1, decoded.allowed().size());
        assertEquals("Admin", decoded.allowed().get(0).name());
        assertEquals(1, decoded.mapAllowed().size());
        assertEquals("Mapper", decoded.mapAllowed().get(0).name());
        assertEquals(1, decoded.onlinePlayers().size());
        assertEquals(2, decoded.onlinePlayers().get(0).opLevel());
        assertEquals("ok", decoded.message());

        // Malformed huge list count rejected before list allocation
        FriendlyByteBuf bad = new FriendlyByteBuf(Unpooled.buffer());
        bad.writeUUID(reqId);
        bad.writeEnum(MenuGateAdminPackets.Status.OK);
        bad.writeBoolean(true);
        bad.writeBoolean(true);
        bad.writeBoolean(true);
        bad.writeVarInt(1_000_000);
        assertThrows(DecoderException.class, () -> MenuGateAdminPackets.Snapshot.CODEC.decode(bad));
    }

    @Test
    void fiveItemSidebarFitsWithoutOverlappingFooterAtCompactHeight() {
        ConfigMenuScreen.WorkspaceLayout layout =
                ConfigMenuScreen.WorkspaceLayout.compute(427, 240, false, false, 5);
        int bottomOfFifthItem = layout.navTop() + 5 * layout.navItemH() + 4 * layout.navGap();
        int footerTop = 240 - (layout.compact() ? 24 : 27);
        assertTrue(bottomOfFifthItem < footerTop,
                "5 个侧栏导航项底部 (" + bottomOfFifthItem + ") 不得压住底部状态栏 (" + footerTop + ")");
    }
}
