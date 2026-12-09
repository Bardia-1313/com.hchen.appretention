package com.hchen.appretention.hook.system.opt;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class OomLevelsOptTest {
    private static final int PAGE = 4096;
    private static final int[] ADJ = {0, 100, 200, 300, 900, 906};

    /** The exact packet ProcessList#updateOomLevels builds: LMK_TARGET + (minfree_pages, oom_adj) per level. */
    private static ByteBuffer targetPacket(int[] minFreeKb, int[] adj) {
        ByteBuffer buf = ByteBuffer.allocate(4 * (2 * adj.length + 1));
        buf.putInt(0);
        for (int i = 0; i < adj.length; i++) {
            buf.putInt(minFreeKb[i] * 1024 / PAGE);
            buf.putInt(adj[i]);
        }
        return buf;
    }

    @Test
    public void discountDividesOnceAndKeepsZeros() {
        assertArrayEquals(new int[]{0, 1, 3, 33}, OomLevelsOpt.applyDiscount(new int[]{0, 3, 9, 100}));
    }

    @Test
    public void ownOutputIsRecognisedButFreshValuesAreNot() {
        int[] source = {18432, 23040, 27648, 32256, 36864, 46080};
        int[] discounted = OomLevelsOpt.applyDiscount(source);
        assertTrue(OomLevelsOpt.isAlreadyDiscounted(discounted.clone(), source, discounted.clone()));
        assertFalse(OomLevelsOpt.isAlreadyDiscounted(source.clone(), source, discounted));
        assertFalse(OomLevelsOpt.isAlreadyDiscounted(source, null, null));
    }

    @Test
    public void repeatedPassesDoNotCompoundTheDiscount() {
        OomLevelsOpt.Discounter state = new OomLevelsOpt.Discounter();
        int[] source = {18432, 23040, 27648, 32256, 36864, 46080};
        int[] installed = state.discountIfFresh(source);
        assertArrayEquals(OomLevelsOpt.applyDiscount(source), installed);
        // The hook fires from three code paths; the field now holds our output.
        assertNull(state.discountIfFresh(installed));
        assertNull(state.discountIfFresh(installed));
        assertArrayEquals(installed, state.lastDiscounted());
    }

    @Test
    public void aFrameworkRewriteInPlaceIsDiscountedAgain() {
        OomLevelsOpt.Discounter state = new OomLevelsOpt.Discounter();
        int[] field = state.discountIfFresh(new int[]{18432, 23040, 27648, 32256, 36864, 46080});
        // updateOomLevels() on a display change rewrites the SAME array in place.
        int[] fresh = {12288, 15360, 18432, 21504, 24576, 30720};
        System.arraycopy(fresh, 0, field, 0, fresh.length);
        int[] replacement = state.discountIfFresh(field);
        assertArrayEquals(OomLevelsOpt.applyDiscount(fresh), replacement);
    }

    @Test
    public void sameSourceValuesAfterAReloadAreDiscountedAgain() {
        OomLevelsOpt.Discounter state = new OomLevelsOpt.Discounter();
        int[] source = {18432, 23040, 27648, 32256, 36864, 46080};
        int[] field = state.discountIfFresh(source);
        System.arraycopy(source, 0, field, 0, source.length);
        assertArrayEquals(OomLevelsOpt.applyDiscount(source), state.discountIfFresh(field));
    }

    @Test
    public void rewritesTheMinfreeSlotsOfAnExactSizePacket() {
        int[] source = {18432, 23040, 27648, 32256, 36864, 46080};
        int[] discounted = OomLevelsOpt.applyDiscount(source);
        ByteBuffer packet = targetPacket(source, ADJ);
        int position = packet.position();
        int limit = packet.limit();

        assertTrue(OomLevelsOpt.rewriteMinFreePacket(packet, discounted, ADJ, PAGE));

        assertEquals(0, packet.getInt(0));
        for (int i = 0; i < ADJ.length; i++) {
            assertEquals(discounted[i] * 1024 / PAGE, packet.getInt(4 + i * 8));
            assertEquals(ADJ[i], packet.getInt(8 + i * 8));
        }
        assertEquals(position, packet.position());
        assertEquals(limit, packet.limit());
    }

    @Test
    public void respectsTheBufferByteOrder() {
        int[] source = {1024, 2048, 3072, 4096, 5120, 6144};
        ByteBuffer packet = ByteBuffer.allocate(4 * (2 * ADJ.length + 1)).order(ByteOrder.LITTLE_ENDIAN);
        packet.putInt(0);
        for (int adj : ADJ) {
            packet.putInt(0).putInt(adj);
        }
        assertTrue(OomLevelsOpt.rewriteMinFreePacket(packet, source, ADJ, PAGE));
        assertEquals(1024 * 1024 / PAGE, packet.getInt(4));
        assertEquals(ByteOrder.LITTLE_ENDIAN, packet.order());
    }

    @Test
    public void leavesUnexpectedPacketsAlone() {
        int[] kb = {1, 2, 3, 4, 5, 6};
        ByteBuffer tooLong = ByteBuffer.allocate(4 * (2 * ADJ.length + 1) + 8);
        assertFalse(OomLevelsOpt.rewriteMinFreePacket(tooLong, kb, ADJ, PAGE));
        ByteBuffer tooShort = ByteBuffer.allocate(4 * (2 * ADJ.length + 1) - 8);
        assertFalse(OomLevelsOpt.rewriteMinFreePacket(tooShort, kb, ADJ, PAGE));
        ByteBuffer exact = ByteBuffer.allocate(4 * (2 * ADJ.length + 1));
        assertFalse(OomLevelsOpt.rewriteMinFreePacket(exact, new int[]{1, 2, 3}, ADJ, PAGE));
        assertFalse(OomLevelsOpt.rewriteMinFreePacket(exact, kb, ADJ, 0));
        assertFalse(OomLevelsOpt.rewriteMinFreePacket(exact.asReadOnlyBuffer(), kb, ADJ, PAGE));
        assertFalse(OomLevelsOpt.rewriteMinFreePacket(null, kb, ADJ, PAGE));
        assertFalse(OomLevelsOpt.rewriteMinFreePacket(exact, null, ADJ, PAGE));
        assertFalse(OomLevelsOpt.rewriteMinFreePacket(exact, kb, null, PAGE));
        assertEquals(0, exact.getInt(4));
    }
}
