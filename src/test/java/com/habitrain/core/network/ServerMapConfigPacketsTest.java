package com.habitrain.core.network;

import com.habitrain.core.client.gui.menu.page.ServerMapConfigDraftBinder;
import com.habitrain.core.game.sre.map.ServerMapConfigModel;
import com.habitrain.core.network.ServerMapConfigPackets.*;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ServerMapConfigPacketsTest {

    @Test
    void allSixPayloadsRoundTripCleanly() {
        UUID reqId = UUID.randomUUID();

        assertRoundTrip(ListRequest.CODEC, new ListRequest(reqId));
        assertRoundTrip(ListSnapshot.CODEC, new ListSnapshot(
                reqId, Status.OK,
                List.of(new MapSummary("feiting", "飞艇图", true), new MapSummary("baluoke", "巴洛克", false)),
                "feiting", true, true, "ok"));
        assertRoundTrip(ReadRequest.CODEC, new ReadRequest(reqId, "feiting"));
        assertRoundTrip(ReadSnapshot.CODEC, new ReadSnapshot(
                reqId, Status.OK, "feiting", "a".repeat(64), "{\"settings\":{\"canJump\":true}}",
                true, false, true, ""));
        assertRoundTrip(SaveRequest.CODEC, new SaveRequest(
                reqId, "feiting", "b".repeat(64), "{\"settings\":{\"snowEnabled\":true}}"));
        assertRoundTrip(SaveResult.CODEC, new SaveResult(
                reqId, Status.SAVED_DEFERRED, "feiting", "c".repeat(64), false, true, "已保存"));
    }

    @Test
    void oversizedAndTruncatedPayloadsAreRejectedBeforeAllocation() {
        FriendlyByteBuf encodeBuf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            assertThrows(EncoderException.class, () -> SaveRequest.CODEC.encode(encodeBuf,
                    new SaveRequest(UUID.randomUUID(), "feiting", "", "中".repeat(ServerMapConfigPackets.MAX_JSON_LENGTH + 1))));
        } finally {
            encodeBuf.release();
        }

        FriendlyByteBuf truncated = new FriendlyByteBuf(Unpooled.buffer());
        try {
            truncated.writeUUID(UUID.randomUUID());
            truncated.writeUtf("feiting");
            truncated.writeUtf("");
            truncated.writeVarInt(65536); // Claims 64 KiB with zero body bytes remaining
            assertThrows(DecoderException.class, () -> SaveRequest.CODEC.decode(truncated));
        } finally {
            truncated.release();
        }

        FriendlyByteBuf hugeList = new FriendlyByteBuf(Unpooled.buffer());
        try {
            hugeList.writeUUID(UUID.randomUUID());
            hugeList.writeEnum(Status.OK);
            hugeList.writeVarInt(ServerMapConfigPackets.MAX_MAP_LIST + 1);
            assertThrows(DecoderException.class, () -> ListSnapshot.CODEC.decode(hugeList));
        } finally {
            hugeList.release();
        }
    }

    @Test
    void draftBinderFormattingParsingAndDirtyDetectionWork() {
        assertEquals("10", ServerMapConfigDraftBinder.formatNumber(10.0));
        assertEquals("-0.04", ServerMapConfigDraftBinder.formatNumber(-0.04));
        assertEquals(Integer.valueOf(-1), ServerMapConfigDraftBinder.tryParseInt("-1"));
        assertNull(ServerMapConfigDraftBinder.tryParseDouble("NaN"));
        assertNull(ServerMapConfigDraftBinder.tryParseFloat("Infinity"));

        ServerMapConfigModel a = new ServerMapConfigModel();
        ServerMapConfigModel b = a.copy();
        assertFalse(ServerMapConfigDraftBinder.isDirty(a, b));
        b.canJump = !b.canJump;
        assertTrue(ServerMapConfigDraftBinder.isDirty(a, b));
    }

    private static <T> void assertRoundTrip(net.minecraft.network.codec.StreamCodec<FriendlyByteBuf, T> codec, T value) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, value);
            T decoded = codec.decode(buf);
            assertEquals(value, decoded);
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }
}
