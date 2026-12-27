package com.xtri6.grimpipes.item;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.Config;
import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.network.Deeds;
import com.xtri6.grimpipes.network.LineTools;
import com.xtri6.grimpipes.pipe.PipeGeometry;
import com.xtri6.grimpipes.pipe.PipeType;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/**
 * Reaper Spool: click where a line starts, then where it ends, and it lays the pipes in between, taking them from
 * your inventory. Sneak-click a pipe to swap its whole line to the type of pipe you carry. The pipe it uses is the
 * one in your other hand, or else the first one in your inventory.
 */
public class SpoolItem extends Item {
    public SpoolItem(Properties properties) {
        super(properties);
    }

    // ---- What it lays ----

    /** The pipe type the spool would use right now, or null without any pipes. */
    @Nullable
    public static PipeType loaded(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (player.getItemInHand(hand).getItem() instanceof PipeItem pipe) {
                return pipe.type();
            }
        }
        for (ItemStack s : player.getInventory().items) {
            if (s.getItem() instanceof PipeItem pipe) {
                return pipe.type();
            }
        }
        return null;
    }

    public static int carried(Player player, PipeType type) {
        return player.getInventory().countItem(Registration.pipeItem(type));
    }

    private static void take(Player player, PipeType type, int count) {
        if (count > 0 && !player.getAbilities().instabuild) {
            Item item = Registration.pipeItem(type);
            player.getInventory().clearOrCountMatchingItems(s -> s.is(item), count, player.inventoryMenu.getCraftSlots());
        }
    }

    // ---- The line ----

    @Nullable
    public static BlockPos start(ItemStack stack, Level level) {
        GlobalPos pos = stack.get(Registration.SPOOL_START.get());
        return pos != null && pos.dimension() == level.dimension() ? pos.pos() : null;
    }

    /** Where a click lands: the pipe or replaceable block itself, otherwise the space in front of the clicked face. */
    public static BlockPos aim(Level level, BlockPos clicked, Direction face) {
        if (level.getBlockEntity(clicked) instanceof PipeBlockEntity || level.getBlockState(clicked).canBeReplaced()) {
            return clicked;
        }
        return clicked.relative(face);
    }

    /** Every block from start to end: along the longest axis first, then the others. Both ends included. */
    public static List<BlockPos> path(BlockPos from, BlockPos to) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos delta = to.subtract(from);
        List<Direction.Axis> axes = new ArrayList<>(List.of(Direction.Axis.X, Direction.Axis.Y, Direction.Axis.Z));
        axes.sort((a, b) -> Integer.compare(Math.abs(delta.get(b)), Math.abs(delta.get(a))));
        BlockPos.MutableBlockPos p = from.mutable();
        out.add(p.immutable());
        for (Direction.Axis axis : axes) {
            int n = delta.get(axis);
            Direction step = Direction.fromAxisAndDirection(axis, n > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
            for (int i = 0; i < Math.abs(n) && out.size() <= 1024; i++) {
                out.add(p.move(step).immutable());
            }
        }
        return out;
    }

    /** Whether a strand of this type can go here: free space, or a pipe (which gets it as an extra strand). */
    public static boolean fits(Level level, BlockPos pos) {
        return level.isLoaded(pos) && !level.isOutsideBuildHeight(pos)
                && (level.getBlockEntity(pos) instanceof PipeBlockEntity be ? be.facade() == null : level.getBlockState(pos).canBeReplaced());
    }

    /** New pipes a path needs (blocks that already hold the strand are skipped). */
    public static int needed(Level level, List<BlockPos> path, PipeType type) {
        int n = 0;
        for (BlockPos p : path) {
            if (!(level.getBlockEntity(p) instanceof PipeBlockEntity be && be.has(type))) {
                n++;
            }
        }
        return n;
    }

    private static void tell(Player player, ChatFormatting color, String key, Object... args) {
        player.displayClientMessage(Component.translatable("message.grimpipes.spool." + key, args).withStyle(color), true);
    }

    private static MutableComponent name(PipeType type) {
        return Component.translatable("item.grimpipes." + type.id() + "_pipe");
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (!context.getLevel().isClientSide) {
            click(context.getItemInHand(), context.getLevel(), aim(context.getLevel(), context.getClickedPos(), context.getClickedFace()), player);
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    /** Clicking a pipe: sneaking swaps its line, otherwise it is one end of a new line. */
    public static void useOnPipe(ItemStack stack, PipeBlockEntity be, @Nullable PipeGeometry.Hit part, Player player) {
        if (player.isShiftKeyDown()) {
            swap(be, part, player);
        } else {
            click(stack, be.getLevel(), be.getBlockPos(), player);
        }
    }

    private static void click(ItemStack stack, Level level, BlockPos pos, Player player) {
        PipeType type = loaded(player);
        if (type == null) {
            tell(player, ChatFormatting.RED, "no_pipes");
            return;
        }
        BlockPos from = start(stack, level);
        if (from == null) {
            stack.set(Registration.SPOOL_START.get(), GlobalPos.of(level.dimension(), pos.immutable()));
            level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.7f, 1.4f);
            tell(player, ChatFormatting.LIGHT_PURPLE, "start", name(type));
            return;
        }
        int laid = lay(level, player, path(from, pos), type);
        if (laid >= 0) {
            stack.remove(Registration.SPOOL_START.get());
        }
    }

    /** Lays the path, all or nothing. Returns how many pipes were placed, or -1 if it can't be done. */
    public static int lay(Level level, Player player, List<BlockPos> path, PipeType type) {
        int max = Config.SPOOL_LENGTH.get();
        if (path.size() > max) {
            tell(player, ChatFormatting.RED, "too_long", path.size(), max);
            return -1;
        }
        for (BlockPos p : path) {
            if (!fits(level, p) || !player.mayInteract(level, p) || !player.mayBuild()) {
                tell(player, ChatFormatting.RED, "blocked", p.getX(), p.getY(), p.getZ());
                return -1;
            }
        }
        int needed = needed(level, path, type);
        if (!player.getAbilities().instabuild && carried(player, type) < needed) {
            tell(player, ChatFormatting.RED, "need_more", needed - carried(player, type), name(type));
            return -1;
        }
        int placed = 0;
        for (BlockPos p : path) {
            if (level.getBlockEntity(p) instanceof PipeBlockEntity be) {
                if (be.addType(type)) {
                    placed++;
                }
                continue;
            }
            // The same checks a hand-placed block goes through, so claims and protected areas still apply.
            BlockSnapshot before = BlockSnapshot.create(level.dimension(), level, p);
            boolean water = level.getFluidState(p).getType() == Fluids.WATER;
            BlockState state = Registration.PIPE.get().defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, water);
            level.setBlockAndUpdate(p, state);
            if (EventHooks.onBlockPlace(player, before, Direction.UP)) {
                before.restore(net.minecraft.world.level.block.Block.UPDATE_ALL);
                tell(player, ChatFormatting.RED, "blocked", p.getX(), p.getY(), p.getZ());
                break;
            }
            if (level.getBlockEntity(p) instanceof PipeBlockEntity be) {
                be.setOwner(player.getUUID());
                be.addType(type);
                placed++;
            }
        }
        take(player, type, placed);
        if (placed > 0) {
            level.playSound(null, player.blockPosition(), SoundEvents.COPPER_PLACE, SoundSource.PLAYERS, 1f, 0.9f);
            Deeds.done(player, Deeds.PLACE + "_" + type.id(), 1);
            Deeds.done(player, Deeds.PLACE, 1);
            Deeds.done(player, Deeds.SPOOL, placed);
        }
        if (placed == needed) {
            tell(player, ChatFormatting.GOLD, "done", placed, name(type));
        }
        return placed;
    }

    /** Swaps the clicked strand's whole line to the pipe type the player carries. */
    public static int swap(PipeBlockEntity be, @Nullable PipeGeometry.Hit part, Player player) {
        PipeType to = loaded(player);
        if (to == null) {
            tell(player, ChatFormatting.RED, "no_pipes");
            return 0;
        }
        PipeType from = part != null ? PipeType.byIndex(part.type()) : be.types().isEmpty() ? null : be.types().get(0);
        if (from == null) {
            return 0;
        }
        if (from == to) {
            tell(player, ChatFormatting.GRAY, "same", name(to));
            return 0;
        }
        List<PipeBlockEntity> line = LineTools.connected(be, from, false);
        for (PipeBlockEntity p : line) {
            if (p.has(to)) {
                tell(player, ChatFormatting.RED, "has_both", name(to));
                return 0;
            }
            if (!player.mayInteract(p.getLevel(), p.getBlockPos())) {
                tell(player, ChatFormatting.RED, "blocked", p.getBlockPos().getX(), p.getBlockPos().getY(), p.getBlockPos().getZ());
                return 0;
            }
        }
        if (!player.getAbilities().instabuild && carried(player, to) < line.size()) {
            tell(player, ChatFormatting.RED, "need_more", line.size() - carried(player, to), name(to));
            return 0;
        }
        int swapped = 0;
        for (PipeBlockEntity p : line) {
            if (p.swapType(from, to)) {
                swapped++;
            }
        }
        take(player, to, swapped);
        if (!player.getAbilities().instabuild) {
            for (int left = swapped; left > 0; left -= 64) {
                ItemStack back = new ItemStack(Registration.pipeItem(from), Math.min(64, left));
                if (!player.getInventory().add(back)) {
                    player.drop(back, false);
                }
            }
        }
        player.level().playSound(null, be.getBlockPos(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 0.8f, 1.2f);
        tell(player, ChatFormatting.GOLD, "swapped", swapped, name(to));
        return swapped;
    }

    /** Sneak-use in the air forgets the start. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown() && stack.has(Registration.SPOOL_START.get())) {
            if (!level.isClientSide) {
                stack.remove(Registration.SPOOL_START.get());
                tell(player, ChatFormatting.GRAY, "cleared");
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public boolean doesSneakBypassUse(ItemStack stack, LevelReader level, BlockPos pos, Player player) {
        return level.getBlockState(pos).is(Registration.PIPE.get());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return stack.has(Registration.SPOOL_START.get());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        for (int i = 1; i <= 3; i++) {
            TooltipText.add(tooltip, Component.translatable("tooltip.grimpipes.spool." + i).withStyle(ChatFormatting.GRAY));
        }
        TooltipText.add(tooltip, Component.translatable("tooltip.grimpipes.spool.4").withStyle(ChatFormatting.DARK_GRAY));
    }
}
