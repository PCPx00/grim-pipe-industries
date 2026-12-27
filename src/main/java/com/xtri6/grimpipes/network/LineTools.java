package com.xtri6.grimpipes.network;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.pipe.PipeKey;
import com.xtri6.grimpipes.pipe.PipeType;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/** Edits that cover a whole run of pipes: painting it, or swapping one strand for another type. */
public final class LineTools {
    /** Safety limit for one click. */
    public static final int MAX_PIPES = 4096;

    private LineTools() {
    }

    /**
     * Pipes joined to this one side by side, within loaded chunks: through one strand type, or through any strand
     * when {@code type} is null. With {@code samePaint}, only those painted like the first.
     */
    public static List<PipeBlockEntity> connected(PipeBlockEntity start, PipeType type, boolean samePaint) {
        Level level = start.getLevel();
        List<PipeBlockEntity> out = new ArrayList<>();
        LongOpenHashSet seen = new LongOpenHashSet();
        ArrayDeque<PipeBlockEntity> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start.getBlockPos().asLong());
        while (level != null && !queue.isEmpty() && out.size() < MAX_PIPES) {
            PipeBlockEntity be = queue.poll();
            out.add(be);
            PipeKey key = be.key();
            for (Direction d : Direction.values()) {
                boolean linked = false;
                for (PipeType t : PipeType.VALUES) {
                    linked |= (type == null || t == type) && key.arm(t.ordinal(), d) == PipeKey.ARM_LINK;
                }
                BlockPos np = be.getBlockPos().relative(d);
                if (linked && level.isLoaded(np) && level.getBlockEntity(np) instanceof PipeBlockEntity other
                        && (!samePaint || other.paint() == start.paint()) && seen.add(np.asLong())) {
                    queue.add(other);
                }
            }
        }
        return out;
    }

    /** Paints every connected pipe that has the same paint as this one (0 removes it). Returns how many. */
    public static int paint(PipeBlockEntity start, int paint) {
        List<PipeBlockEntity> line = connected(start, null, true);
        for (PipeBlockEntity be : line) {
            be.setPaint(paint);
        }
        return line.size();
    }
}
