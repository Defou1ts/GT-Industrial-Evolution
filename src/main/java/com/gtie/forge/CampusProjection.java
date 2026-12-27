package com.gtie.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntPredicate;

import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFeed.Bill;
import com.gtie.forge.CampusFeed.Branch;
import com.gtie.forge.CampusFeed.Material;
import com.gtie.forge.CampusFeed.State;

/** Single-use, server-reviewed construction reference. No blueprint, inventory or placement data. */
final class CampusProjection {

    final List<Pos> path, spare;
    final Pos input;
    final Material material;
    final String name;
    final int missing, repairs;
    private final byte[] pieces;

    // Encoded as 0 for verified air, 1..64 for a compatible segment and its connection mask.
    static byte[] confirm(Bill before, Bill after) {
        if (before == null || after == null
            || before.state != State.CLEAR
            || after.state != State.CLEAR
            || before.pieces == null
            || before.installed >= before.pieces.length
            || !Arrays.equals(before.pieces, after.pieces)) return null;
        return after.pieces;
    }

    static CampusProjection read(CampusFeed feed, boolean second, PacketBuffer in) {
        Bill[] pair = feed.bills;
        if (feed.shaft == null || pair == null || pair.length != 2) return null;
        Branch branch = second ? feed.east : feed.west;
        Bill bill = pair[second ? 1 : 0];
        int size = branch.cells.size();
        if (bill.state != State.CLEAR || bill.installed >= size || in.readableBytes() != size) return null;
        byte[] pieces = new byte[size];
        in.readBytes(pieces);
        for (byte item : pieces) if (item < 0 || item > 64) return null;
        // Validate masks, direction, joints and both counts against the reviewed branch.
        int[] cursor = { 0 };
        Bill decoded = branch.review(p -> {
            int piece = cursor[0] < size ? pieces[cursor[0]++] : 0;
            return piece == 0 ? 0 : feed.material.base + piece - 1;
        });
        if (decoded.state != State.CLEAR || decoded.installed != bill.installed || decoded.repairs != bill.repairs)
            return null;
        return new CampusProjection(feed, second, branch, bill, pieces);
    }

    private CampusProjection(CampusFeed feed, boolean second, Branch branch, Bill bill, byte[] pieces) {
        path = new ArrayList<>(branch.cells);
        spare = new ArrayList<>(branch.spare);
        input = feed.service.position(feed.target);
        material = feed.material;
        name = (feed.shaft.east ? "F6" : "D6") + (second ? " B" : " A");
        missing = path.size() - bill.installed;
        repairs = bill.repairs;
        this.pieces = pieces;
    }

    int mask(int i) {
        return pieces[i] - 1;
    }

    int next(int start, IntPredicate nearby) {
        for (int i = 0; i < pieces.length; i++) {
            int index = (start + i) % pieces.length;
            if (pieces[index] == 0 && nearby.test(index)) return index;
        }
        return -1;
    }
}
