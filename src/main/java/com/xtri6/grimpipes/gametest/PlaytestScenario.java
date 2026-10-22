package com.xtri6.grimpipes.gametest;

import java.util.ArrayList;
import java.util.List;

import com.xtri6.grimpipes.GrimPipes;
import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.EndConfig;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.item.TagFilterItem;
import com.xtri6.grimpipes.menu.EndMenu;
import com.xtri6.grimpipes.pipe.ConnectionMode;
import com.xtri6.grimpipes.pipe.FilterMode;
import com.xtri6.grimpipes.pipe.PipeKey;
import com.xtri6.grimpipes.pipe.PipeTier;
import com.xtri6.grimpipes.pipe.PipeType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * Dev only (never shipped): a scripted play session on a server with the big mods loaded. Everything is done
 * the way a player does it, through clicks and screens: place pipes from the item, flip the Input end with the
 * wrench, slot a speed card, build a sorting wall with tag filters, priority and a stock limit, copy settings
 * with the Imprint, and paint two side-by-side lines different colors. Then it checks where everything ended up.
 */
final class PlaytestScenario {
    private final ServerLevel level;
    private final BlockPos o;
    private final FakePlayer player;
    private final List<String> results = new ArrayList<>();
    private boolean pass = true;

    PlaytestScenario(ServerLevel level, BlockPos origin) {
        this.level = level;
        this.o = origin;
        this.player = new Tester(level);
    }

    /**
     * A fake player that really opens screens (NeoForge's own fake player ignores openMenu), so the test goes
     * through the same click -> screen -> button path a person does.
     */
    private static final class Tester extends FakePlayer {
        Tester(ServerLevel level) {
            super(level, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("7e57e57e-0000-4000-8000-000000000001"), "[GPI playtest]"));
        }

        @Override
        public java.util.OptionalInt openMenu(net.minecraft.world.MenuProvider provider,
                                              java.util.function.Consumer<net.minecraft.network.RegistryFriendlyByteBuf> extra) {
            net.minecraft.world.inventory.AbstractContainerMenu menu = provider.createMenu(1, getInventory(), this);
            if (menu == null) {
                return java.util.OptionalInt.empty();
            }
            this.containerMenu = menu;
            return java.util.OptionalInt.of(1);
        }
    }

    private void hold(ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
    }

    /** Right-click a block face with what is in hand: the block first, then the item (like vanilla). */
    private void click(BlockPos pos, double px, double py, double pz, Direction face, boolean sneak) {
        player.setShiftKeyDown(sneak);
        Vec3 hit = new Vec3(pos.getX() + px / 16.0, pos.getY() + py / 16.0, pos.getZ() + pz / 16.0);
        BlockHitResult result = new BlockHitResult(hit, face, pos, false);
        ItemStack held = player.getMainHandItem();
        boolean blockFirst = !player.isSecondaryUseActive() || held.isEmpty() || held.doesSneakBypassUse(level, pos, player);
        var r = blockFirst ? level.getBlockState(pos).useItemOn(held, level, player, InteractionHand.MAIN_HAND, result) : null;
        if (r == null || !r.consumesAction()) {
            if (held.isEmpty()) {
                level.getBlockState(pos).useWithoutItem(level, player, result);
            } else {
                held.useOn(new UseOnContext(level, player, InteractionHand.MAIN_HAND, held, result));
            }
        }
        player.setShiftKeyDown(false);
    }

    /** Places a pipe item against a face of the block at {@code against}. */
    private void placePipe(PipeType type, BlockPos against, Direction face) {
        hold(new ItemStack(Registration.pipeItem(type), 1));
        double px = 8 + face.getStepX() * 8, py = 8 + face.getStepY() * 8, pz = 8 + face.getStepZ() * 8;
        click(against, px, py, pz, face, true);
    }

    /** Pixel position of the end tip of a pipe on one side. */
    private static double[] tip(Direction side) {
        return new double[]{8 + side.getStepX() * 7, 8 + side.getStepY() * 7, 8 + side.getStepZ() * 7};
    }

    private PipeBlockEntity pipe(BlockPos pos) {
        return level.getBlockEntity(pos) instanceof PipeBlockEntity p ? p : null;
    }

    private EndMenu openEnd(BlockPos pos, Direction side) {
        hold(ItemStack.EMPTY);
        double[] t = tip(side);
        click(pos, t[0], t[1], t[2], side, false);
        return player.containerMenu instanceof EndMenu m ? m : null;
    }

    private static ItemStack tagFilter(String rules) {
        ItemStack f = new ItemStack(Registration.TAG_FILTER.get());
        TagFilterItem.setPatterns(f, rules);
        return f;
    }

    private void setFilter(EndMenu menu, int index, ItemStack entry) {
        menu.setCarried(entry);
        menu.clicked(menu.filterStart() + index, 0, ClickType.PICKUP, player);
        menu.setCarried(ItemStack.EMPTY);
    }

    private static int count(Container c, Item item) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (c.getItem(i).is(item)) {
                n += c.getItem(i).getCount();
            }
        }
        return n;
    }

    private void check(boolean ok, String what) {
        results.add((ok ? "OK   " : "FAIL ") + what);
        pass &= ok;
    }

    /*
     * Layout (x east, z south), all at o.y:
     *   z=0:  S  p1 p2 p3 p4 p5 p6          main line, painted blue; S = mixed source chest
     *   z=-1:    .  D1 D2 D3 D4 D5          destination chests north of p2..p6
     *   z=1:  S2 q1 q2 q3 q4                second line, painted red, right next to the main line;
 *                         T (under q4)  its target barrel sits below the last red pipe
     */
    void build() {
        for (int x = -2; x <= 10; x++) {
            for (int z = -3; z <= 3; z++) {
                for (int y = -1; y <= 3; y++) {
                    level.setBlockAndUpdate(o.offset(x, y, z), y == -1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }
        player.moveTo(o.getX() + 3.5, o.getY() + 2, o.getZ() + 3.5);

        level.setBlockAndUpdate(o, Blocks.CHEST.defaultBlockState());
        Container s = (Container) level.getBlockEntity(o);
        s.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        s.setItem(1, new ItemStack(Items.GOLD_INGOT, 64));
        s.setItem(2, new ItemStack(Items.OAK_LOG, 64));
        s.setItem(3, new ItemStack(Items.BIRCH_LOG, 32));
        s.setItem(4, new ItemStack(Items.DIAMOND, 32));
        s.setItem(5, new ItemStack(Items.COBBLESTONE, 64));
        for (int x = 2; x <= 6; x++) {
            level.setBlockAndUpdate(o.offset(x, 0, -1), Blocks.CHEST.defaultBlockState());
        }

        // Main line: placed from the item, each against the previous block.
        placePipe(PipeType.ITEM, o, Direction.EAST);
        for (int x = 1; x <= 5; x++) {
            placePipe(PipeType.ITEM, o.offset(x, 0, 0), Direction.EAST);
        }
        check(pipe(o.offset(6, 0, 0)) != null, "six pipes placed from the item");

        // Wrench: flip the end touching S to Input, then a Soulforged card into it.
        hold(new ItemStack(Registration.WRENCH.get()));
        double[] w = tip(Direction.WEST);
        click(o.offset(1, 0, 0), w[0], w[1], w[2], Direction.WEST, false);
        PipeBlockEntity p1 = pipe(o.offset(1, 0, 0));
        check(p1 != null && p1.mode(PipeType.ITEM.ordinal(), Direction.WEST) == ConnectionMode.INPUT, "wrench made the source end an Input");
        hold(new ItemStack(Registration.UPGRADES.get(PipeTier.SOULFORGED).get()));
        click(o.offset(1, 0, 0), w[0], w[1], w[2], Direction.WEST, false);
        check(p1 != null && p1.endTier(PipeType.ITEM.ordinal(), Direction.WEST) == PipeTier.SOULFORGED, "Soulforged card went into the Input end");

        // D1 (x=2): ingots by tag, priority 1. Set up on its screen.
        EndMenu m = openEnd(o.offset(2, 0, 0), Direction.NORTH);
        check(m != null, "empty-hand click opened the Output end screen");
        if (m != null) {
            setFilter(m, 0, tagFilter("#c:ingots"));
            m.clickMenuButton(player, EndMenu.BTN_MODE); // Blacklist -> Whitelist
            m.clickMenuButton(player, EndMenu.BTN_PRIORITY_UP);
            player.closeContainer();
        }
        EndConfig d1 = pipe(o.offset(2, 0, 0)).endConfig(PipeType.ITEM.ordinal(), Direction.NORTH);
        check(d1.mode() == FilterMode.WHITELIST && d1.priority() == 1, "D1 screen: whitelist + priority 1");

        // D2 (x=3): copy D1 with the Imprint, then change its filter to logs.
        hold(new ItemStack(Registration.IMPRINT.get()));
        double[] n = tip(Direction.NORTH);
        click(o.offset(2, 0, 0), n[0], n[1], n[2], Direction.NORTH, true);  // copy
        click(o.offset(3, 0, 0), n[0], n[1], n[2], Direction.NORTH, false); // paste
        EndConfig d2 = pipe(o.offset(3, 0, 0)).endConfig(PipeType.ITEM.ordinal(), Direction.NORTH);
        check(d2.mode() == FilterMode.WHITELIST && d2.priority() == 1, "Imprint pasted D1's settings onto D2");
        m = openEnd(o.offset(3, 0, 0), Direction.NORTH);
        if (m != null) {
            setFilter(m, 0, tagFilter("*_log"));
            player.closeContainer();
        }

        // D3 (x=4): diamonds only, priority 1, stock limit 10 (set with the screen's + button, Shift = +16 first).
        m = openEnd(o.offset(4, 0, 0), Direction.NORTH);
        if (m != null) {
            setFilter(m, 0, new ItemStack(Items.DIAMOND));
            m.clickMenuButton(player, EndMenu.BTN_MODE);
            m.clickMenuButton(player, EndMenu.BTN_PRIORITY_UP);
            m.clickMenuButton(player, EndMenu.BTN_STOCK_UP_16);
            for (int i = 0; i < 6; i++) {
                m.clickMenuButton(player, EndMenu.BTN_STOCK_DOWN);
            }
            player.closeContainer();
        }
        EndConfig d3 = pipe(o.offset(4, 0, 0)).endConfig(PipeType.ITEM.ordinal(), Direction.NORTH);
        check(d3.stock() == 10, "D3 stock limit set to 10 from the screen (got " + d3.stock() + ")");
        // D4 (x=5) and D5 (x=6) stay plain: they catch everything else.

        // Second line right next to the main one, painted red; the main line painted blue.
        level.setBlockAndUpdate(o.offset(0, 0, 1), Blocks.BARREL.defaultBlockState());
        ((Container) level.getBlockEntity(o.offset(0, 0, 1))).setItem(0, new ItemStack(Items.STICK, 48));
        level.setBlockAndUpdate(o.offset(4, -1, 1), Blocks.BARREL.defaultBlockState());
        placePipe(PipeType.ITEM, o.offset(0, 0, 1), Direction.EAST);
        for (int x = 1; x <= 3; x++) {
            placePipe(PipeType.ITEM, o.offset(x, 0, 1), Direction.EAST);
        }
        for (int x = 1; x <= 6; x++) {
            hold(new ItemStack(DyeItem.byColor(DyeColor.BLUE)));
            click(o.offset(x, 0, 0), 8, 16, 8, Direction.UP, false);
        }
        for (int x = 1; x <= 4; x++) {
            hold(new ItemStack(DyeItem.byColor(DyeColor.RED)));
            click(o.offset(x, 0, 1), 8, 16, 8, Direction.UP, false);
        }
        hold(new ItemStack(Registration.WRENCH.get()));
        click(o.offset(1, 0, 1), w[0], w[1], w[2], Direction.WEST, false);
        hold(ItemStack.EMPTY);
        PipeBlockEntity q1 = pipe(o.offset(1, 0, 1));
        check(q1 != null && q1.key().arm(PipeType.ITEM.ordinal(), Direction.NORTH) == PipeKey.ARM_NONE,
                "red and blue lines next to each other did not join");
    }

    /** Called once things have had time to move. Returns the report. */
    List<String> verify() {
        Container s = (Container) level.getBlockEntity(o);
        Container d1 = (Container) level.getBlockEntity(o.offset(2, 0, -1));
        Container d2 = (Container) level.getBlockEntity(o.offset(3, 0, -1));
        Container d3 = (Container) level.getBlockEntity(o.offset(4, 0, -1));
        Container d4 = (Container) level.getBlockEntity(o.offset(5, 0, -1));
        Container d5 = (Container) level.getBlockEntity(o.offset(6, 0, -1));
        Container t = (Container) level.getBlockEntity(o.offset(4, -1, 1));
        int rest = count(d4, Items.DIAMOND) + count(d5, Items.DIAMOND);
        int cobble = count(d4, Items.COBBLESTONE) + count(d5, Items.COBBLESTONE);
        check(count(d1, Items.IRON_INGOT) == 64 && count(d1, Items.GOLD_INGOT) == 64, "D1 got all ingots (#c:ingots)");
        check(count(d2, Items.OAK_LOG) == 64 && count(d2, Items.BIRCH_LOG) == 32, "D2 got all logs (*_log)");
        check(count(d3, Items.DIAMOND) == 10, "D3 holds exactly 10 diamonds (stock limit), has " + count(d3, Items.DIAMOND));
        check(rest == 22, "the other 22 diamonds overflowed to the catch-all chests (" + rest + ")");
        check(cobble == 64, "cobblestone went to the catch-all chests (" + cobble + ")");
        check(count(d1, Items.COBBLESTONE) + count(d2, Items.COBBLESTONE) + count(d3, Items.COBBLESTONE) == 0, "filtered chests got nothing else");
        boolean empty = true;
        for (int i = 0; i < s.getContainerSize(); i++) {
            empty &= s.getItem(i).isEmpty();
        }
        check(empty, "source chest emptied");
        check(count(t, Items.STICK) == 48, "red line delivered its 48 sticks (" + count(t, Items.STICK) + ")");
        int stray = 0;
        for (Container c : new Container[]{d1, d2, d3, d4, d5}) {
            stray += count(c, Items.STICK);
        }
        check(stray == 0, "no sticks leaked from the red line into the blue one");
        results.add(pass ? "RESULT PASS" : "RESULT FAIL");
        for (String line : results) {
            GrimPipes.LOGGER.info("[playtest] {}", line);
        }
        return results;
    }
}
