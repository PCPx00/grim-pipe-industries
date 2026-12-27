package com.xtri6.grimpipes.item;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.pipe.PipeType;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.Rotation;

/**
 * Reaper Blueprint: click two corners to copy every pipe between them, settings included, then click to build the
 * copy from the pipes you carry. Use it in the air to turn the copy; sneak to forget it. Speed cards, Soul Links and
 * facades aren't copied, because they are real items.
 */
public class BlueprintItem extends Item {
    public static final int MAX_PIPES = 512;
    public static final int MAX_SIZE = 48;

    public BlueprintItem(Properties properties) {
        super(properties);
    }

    /** One copied pipe, already turned: where it goes, seen from the clicked block, and what it is. */
    public record Part(BlockPos offset, CompoundTag layout) {
        int types() {
            return layout.getInt("Types") & 31;
        }
    }

    /** Decoded parts, so the preview doesn't unpack them every frame. */
    private static final Map<CompoundTag, List<Part>> CACHE = new WeakHashMap<>();

    public static Rotation rotation(CompoundTag data) {
        return Rotation.values()[Math.floorMod(data.getInt("Turn"), 4)];
    }

    public static synchronized List<Part> parts(ItemStack stack) {
        CompoundTag data = stack.get(Registration.BLUEPRINT_DATA.get());
        if (data == null) {
            return List.of();
        }
        return CACHE.computeIfAbsent(data, d -> {
            List<Part> out = new ArrayList<>();
            Rotation turn = rotation(d);
            ListTag list = d.getList("Pipes", Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(list.size(), MAX_PIPES); i++) {
                CompoundTag t = list.getCompound(i);
                out.add(new Part(BlockPos.of(t.getLong("Pos")).rotate(turn), t));
            }
            return out;
        });
    }

    /** A copy never goes on top of pipes that are already there, only into free space. */
    public static boolean fits(Level level, BlockPos p) {
        return SpoolItem.fits(level, p) && !(level.getBlockEntity(p) instanceof PipeBlockEntity);
    }

    private static void tell(Player player, ChatFormatting color, String key, Object... args) {
        player.displayClientMessage(Component.translatable("message.grimpipes.blueprint." + key, args).withStyle(color), true);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        Level level = context.getLevel();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = context.getItemInHand();
        if (player.isShiftKeyDown()) {
            forget(stack, player);
        } else if (stack.has(Registration.BLUEPRINT_DATA.get())) {
            paste(stack, level, SpoolItem.aim(level, context.getClickedPos(), context.getClickedFace()), player);
        } else {
            corner(stack, level, context.getClickedPos(), player);
        }
        return InteractionResult.CONSUME;
    }

    private static void corner(ItemStack stack, Level level, BlockPos pos, Player player) {
        BlockPos first = SpoolItem.start(stack, level);
        if (first == null) {
            stack.set(Registration.SPOOL_START.get(), GlobalPos.of(level.dimension(), pos.immutable()));
            level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.9f);
            tell(player, ChatFormatting.LIGHT_PURPLE, "corner");
            return;
        }
        copy(stack, level, first, pos, player);
    }

    /** Stores every pipe in the box. The lowest corner nearest the first pipe is what later goes on the clicked block. */
    public static int copy(ItemStack stack, Level level, BlockPos a, BlockPos b, Player player) {
        BlockPos size = b.subtract(a);
        if (Math.max(Math.abs(size.getX()), Math.max(Math.abs(size.getY()), Math.abs(size.getZ()))) >= MAX_SIZE) {
            tell(player, ChatFormatting.RED, "too_big", MAX_SIZE);
            return 0;
        }
        List<PipeBlockEntity> pipes = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(a, b)) {
            if (level.isLoaded(p) && level.getBlockEntity(p) instanceof PipeBlockEntity be) {
                pipes.add(be);
            }
        }
        if (pipes.isEmpty()) {
            tell(player, ChatFormatting.RED, "no_pipes");
            stack.remove(Registration.SPOOL_START.get());
            return 0;
        }
        if (pipes.size() > MAX_PIPES) {
            tell(player, ChatFormatting.RED, "too_many", pipes.size(), MAX_PIPES);
            return 0;
        }
        // The first pipe (lowest, then north-west) lands exactly on the block you point at.
        BlockPos anchor = pipes.stream().map(PipeBlockEntity::getBlockPos).min((p, q) -> {
            int c = Integer.compare(p.getY(), q.getY());
            c = c != 0 ? c : Integer.compare(p.getZ(), q.getZ());
            return c != 0 ? c : Integer.compare(p.getX(), q.getX());
        }).orElseThrow();
        ListTag list = new ListTag();
        for (PipeBlockEntity be : pipes) {
            CompoundTag t = be.copyLayout();
            t.putLong("Pos", be.getBlockPos().subtract(anchor).asLong());
            list.add(t);
        }
        CompoundTag data = new CompoundTag();
        data.put("Pipes", list);
        stack.set(Registration.BLUEPRINT_DATA.get(), data);
        stack.remove(Registration.SPOOL_START.get());
        level.playSound(null, player.blockPosition(), SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.PLAYERS, 1f, 1f);
        tell(player, ChatFormatting.GOLD, "copied", pipes.size());
        return pipes.size();
    }

    /** Builds the copy, all or nothing. Returns how many pipe blocks it placed. */
    public static int paste(ItemStack stack, Level level, BlockPos at, Player player) {
        List<Part> parts = parts(stack);
        int[] needed = new int[PipeType.COUNT];
        for (Part part : parts) {
            BlockPos p = at.offset(part.offset());
            if (!fits(level, p) || !player.mayInteract(level, p) || !player.mayBuild()) {
                tell(player, ChatFormatting.RED, "blocked", p.getX(), p.getY(), p.getZ());
                return 0;
            }
            for (PipeType t : PipeType.VALUES) {
                needed[t.ordinal()] += t.isIn(part.types()) ? 1 : 0;
            }
        }
        for (PipeType t : PipeType.VALUES) {
            int missing = needed[t.ordinal()] - SpoolItem.carried(player, t);
            if (missing > 0 && !player.getAbilities().instabuild) {
                tell(player, ChatFormatting.RED, "need_more", missing, Component.translatable("item.grimpipes." + t.id() + "_pipe"));
                return 0;
            }
        }
        Rotation turn = rotation(stack.get(Registration.BLUEPRINT_DATA.get()));
        PipePlacer.Job job = new PipePlacer.Job(level, player);
        int placed = 0;
        for (Part part : parts) {
            BlockPos p = at.offset(part.offset());
            PipeBlockEntity be = PipePlacer.place(level, player, p);
            if (be == null) {
                tell(player, ChatFormatting.RED, "blocked", p.getX(), p.getY(), p.getZ());
                break;
            }
            be.pasteLayout(part.layout(), turn);
            for (PipeType t : PipeType.VALUES) {
                if (t.isIn(part.types())) {
                    SpoolItem.take(player, t, 1);
                }
            }
            job.added(p, part.types());
            placed++;
        }
        job.finish();
        if (placed == parts.size() && placed > 0) {
            level.playSound(null, at, SoundEvents.COPPER_PLACE, SoundSource.PLAYERS, 1f, 0.8f);
            tell(player, ChatFormatting.GOLD, "pasted", placed);
        }
        return placed;
    }

    private static void forget(ItemStack stack, Player player) {
        stack.remove(Registration.BLUEPRINT_DATA.get());
        stack.remove(Registration.SPOOL_START.get());
        tell(player, ChatFormatting.GRAY, "cleared");
    }

    /** In the air: turn the copy, or sneaking, forget it. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            CompoundTag data = stack.get(Registration.BLUEPRINT_DATA.get());
            if (player.isShiftKeyDown()) {
                forget(stack, player);
            } else if (data != null) {
                CompoundTag turned = data.copy();
                turned.putInt("Turn", Math.floorMod(data.getInt("Turn") + 1, 4));
                stack.set(Registration.BLUEPRINT_DATA.get(), turned);
                level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.7f, 1.3f);
                tell(player, ChatFormatting.LIGHT_PURPLE, "turned", turned.getInt("Turn") * 90);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public boolean doesSneakBypassUse(ItemStack stack, LevelReader level, BlockPos pos, Player player) {
        return false;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return stack.has(Registration.BLUEPRINT_DATA.get());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        List<Part> parts = parts(stack);
        if (!parts.isEmpty()) {
            for (PipeType t : PipeType.VALUES) {
                long n = parts.stream().filter(p -> t.isIn(p.types())).count();
                if (n > 0) {
                    TooltipText.add(tooltip, Component.literal(n + " \u00d7 ").append(Component.translatable("item.grimpipes." + t.id() + "_pipe"))
                            .withStyle(ChatFormatting.LIGHT_PURPLE));
                }
            }
        }
        for (int i = 1; i <= 3; i++) {
            TooltipText.add(tooltip, Component.translatable("tooltip.grimpipes.blueprint." + i).withStyle(ChatFormatting.GRAY));
        }
        TooltipText.add(tooltip, Component.translatable("tooltip.grimpipes.blueprint.4").withStyle(ChatFormatting.DARK_GRAY));
    }
}
