package com.xtri6.grimpipes.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.NativeImage;
import com.xtri6.grimpipes.GrimPipes;
import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.PipeBlock;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.client.ClientHooks;
import com.xtri6.grimpipes.client.GuiStyle;
import com.xtri6.grimpipes.client.GuideScreen;
import com.xtri6.grimpipes.item.TagFilterItem;
import com.xtri6.grimpipes.pipe.ConnectionMode;
import com.xtri6.grimpipes.pipe.PipeTier;
import com.xtri6.grimpipes.pipe.PipeType;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.common.MinecraftForge;

/**
 * Dev only (never shipped). Walks a real client through every screen in every language (and every style in
 * English), saving a screenshot of each, and measures every string against the space the screens give it.
 * Enabled with -Dgrimpipes.guiaudit=true. Results are logged with the [audit] prefix.
 */
public final class ClientGuiAudit {
    private record Step(int frames, Consumer<MinecraftServer> server, Runnable client, String shot) {
    }

    private static final String[] LANGS = {"en_us", "es_es", "pt_br", "fr_fr", "de_de", "ru_ru", "zh_cn"};
    private static final List<Step> STEPS = new ArrayList<>();
    private static final BlockPos O = new BlockPos(0, -60, 40);
    private static int step = -1;
    private static int wait;
    private static int ready;
    private static String lang = "en_us";
    private static int problems;
    private static java.util.concurrent.CompletableFuture<Void> reloading;

    private ClientGuiAudit() {
    }

    public static void register(IEventBus modBus) {
        MinecraftForge.EVENT_BUS.addListener(ClientGuiAudit::tick);
        STEPS.add(new Step(40, ClientGuiAudit::build, () -> { }, null));
        // A file named "quick" in the game folder skips the languages and styles.
        boolean quick = java.nio.file.Files.exists(java.nio.file.Path.of("quick"));
        for (String l : quick ? new String[0] : LANGS) {
            STEPS.add(new Step(20, s -> { }, () -> setLanguage(l), null));
            STEPS.add(new Step(5, s -> { }, ClientGuiAudit::measure, null));
            addScreens(l, true);
        }
        // Styles, in English.
        STEPS.add(new Step(20, s -> { }, () -> setLanguage("en_us"), null));
        for (GuiStyle.Theme theme : quick ? new GuiStyle.Theme[0] : GuiStyle.Theme.values()) {
            STEPS.add(new Step(5, s -> { }, () -> GuiStyle.apply(theme), null));
            addScreens("theme_" + theme.name().toLowerCase(), false);
        }
        STEPS.add(new Step(5, s -> { }, () -> GuiStyle.apply(GuiStyle.Theme.REAPER), null));
        addWorldShots();
    }

    /** The outlines a Reaper Spool draws, the advancements page, and (with -Pemi) EMI next to an end screen. */
    private static void addWorldShots() {
        STEPS.add(new Step(30, s -> {
            ServerPlayer p = s.getPlayerList().getPlayers().get(0);
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            ItemStack spool = new ItemStack(Registration.SPOOL.get());
            Registration.SPOOL_START.set(spool, net.minecraft.core.GlobalPos.of(p.level().dimension(), O.offset(5, 0, 1)));
            p.setItemInHand(InteractionHand.MAIN_HAND, spool);
            p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Registration.pipeItem(PipeType.ITEM), 64));
            p.teleportTo(s.overworld(), O.getX() + 7.5, O.getY(), O.getZ() + 9.5, 160, 40);
        }, () -> { }, "world_00_spool"));
        STEPS.add(new Step(30, s -> {
            ServerPlayer p = s.getPlayerList().getPlayers().get(0);
            ItemStack print = new ItemStack(Registration.BLUEPRINT.get());
            com.xtri6.grimpipes.item.BlueprintItem.copy(print, s.overworld(), O.offset(0, 0, 0), O.offset(3, 0, 6), p);
            p.setItemInHand(InteractionHand.MAIN_HAND, print);
            p.teleportTo(s.overworld(), O.getX() + 9.5, O.getY(), O.getZ() - 2.5, 0, 35);
        }, () -> { }, "world_00_blueprint"));
        STEPS.add(new Step(20, s -> {
            var p = s.getPlayerList().getPlayers().get(0);
            for (var a : s.getAdvancements().getAllAdvancements()) {
                if (a.getId().getNamespace().equals(GrimPipes.MODID)) {
                    var progress = p.getAdvancements().getOrStartProgress(a);
                    for (String c : progress.getRemainingCriteria()) {
                        p.getAdvancements().award(a, c);
                    }
                }
            }
        }, () -> { }, null));
        STEPS.add(new Step(30, s -> { }, () -> {
            Minecraft mc = Minecraft.getInstance();
            mc.getToasts().clear();
            mc.setScreen(new net.minecraft.client.gui.screens.advancements.AdvancementsScreen(mc.player.connection.getAdvancements()));
            mc.player.connection.getAdvancements().setSelectedTab(mc.player.connection.getAdvancements().getAdvancements().get(
                    new net.minecraft.resources.ResourceLocation(GrimPipes.MODID, "root")), true);
        }, "world_01_advancements"));
        // The network screen with things moving, and with a line that is stuck.
        STEPS.add(new Step(20, s -> s.getPlayerList().getPlayers().get(0).teleportTo(s.overworld(), O.getX() + 1.5, O.getY() + 1,
                O.getZ() + 5.5, 0, 60), () -> Minecraft.getInstance().setScreen(null), null));
        STEPS.add(new Step(44, s -> fill(s, O.offset(0, 0, 2), Items.IRON_INGOT), () -> ClientHooks.openLine(O.offset(1, 0, 2), PipeType.OMNI), "world_03_network_moving"));
        STEPS.add(new Step(44, s -> {
            fill(s, O.offset(3, 0, 0), Items.DIRT);
            fill(s, O, Items.DIAMOND);
        }, () -> ClientHooks.openLine(O.offset(1, 0, 0), PipeType.ITEM), "world_04_network_stuck"));
        // Saved filters: text pasted from the clipboard, then one of them loaded with a real click.
        STEPS.add(new Step(25, s -> open(s, 1, 0, PipeType.ITEM, Direction.WEST), () -> Minecraft.getInstance().setScreen(null), null));
        STEPS.add(new Step(5, s -> { }, () -> ClientHooks.openFilterLibrary((com.xtri6.grimpipes.client.EndScreen) Minecraft.getInstance().screen), null));
        for (String text : new String[]{
                "grimfilter{exact:0b,items:[\"rules:#forge:ingots\",\"minecraft:diamond\",\"minecraft:emerald\"],mode:\"whitelist\",name:\"Ingots and gems\"}",
                "grimfilter{exact:1b,items:[\"minecraft:oak_log\",\"minecraft:birch_log\",\"minecraft:stone\",\"minecraft:dirt\",\"minecraft:sand\",\"minecraft:gravel\",\"minecraft:clay\",\"minecraft:ice\",\"minecraft:tnt\"],mode:\"blacklist\",name:\"Building blocks for the big castle\"}",
                "grimfilter{exact:0b,items:[\"minecraft:rotten_flesh\"],mode:\"void\",name:\"Trash\"}"}) {
            STEPS.add(new Step(5, s -> { }, () -> {
                Minecraft.getInstance().keyboardHandler.setClipboard(text);
                pressPaste();
            }, null));
        }
        STEPS.add(new Step(5, s -> { }, () -> { }, "world_05_filters"));
        STEPS.add(new Step(15, s -> { }, () -> {
            var screen = Minecraft.getInstance().screen;
            screen.mouseClicked(screen.width / 2.0 - 100, screen.height / 2.0 - 102 + 54 + 8, 0);
        }, "world_06_filter_loaded"));
        // Typing a number: click the Keep readout, type 4321, press Enter; the server must have it.
        STEPS.add(new Step(3, s -> { }, () -> {
            var end = (com.xtri6.grimpipes.client.EndScreen) Minecraft.getInstance().screen;
            double x = end.getGuiLeft() + 157, y = end.getGuiTop() + 35 + 24;
            end.mouseClicked(x, y, 0);
            end.keyPressed(69, 0, 0); // the inventory key must not close the screen
            for (char c : "4321".toCharArray()) {
                end.charTyped(c, 0);
            }
        }, "world_06b_typing"));
        STEPS.add(new Step(10, s -> { }, () -> Minecraft.getInstance().screen.keyPressed(257, 0, 0), null));
        STEPS.add(new Step(3, s -> {
            int keep = at(s, 1, 0).endConfig(PipeType.ITEM.ordinal(), Direction.WEST).reserve();
            if (keep != 4321) {
                report("typed number is " + keep);
            }
        }, () -> { }, null));
        // Dragging an item in from EMI with real mouse input.
        STEPS.add(new Step(3, s -> { }, () -> mouse(653, 57, -1), null));
        STEPS.add(new Step(3, s -> { }, () -> mouse(653, 57, 1), null));
        STEPS.add(new Step(3, s -> { }, () -> mouse(600, 80, -1), null));
        STEPS.add(new Step(3, s -> { }, () -> mouse(517, 159, -1), "world_07_emi_dragging"));
        STEPS.add(new Step(10, s -> { }, () -> mouse(517, 159, 0), "world_08_emi_dropped"));
        STEPS.add(new Step(3, s -> {
            var cfg = at(s, 1, 0).endConfig(PipeType.ITEM.ordinal(), Direction.WEST);
            GrimPipes.LOGGER.info("[audit] filter on the server now: {} {}", cfg.mode(),
                    java.util.stream.IntStream.range(0, 9).mapToObj(i -> cfg.filter.getStackInSlot(i).toString()).toList());
        }, () -> {
            if (net.minecraftforge.fml.ModList.get().isLoaded("emi")) {
                for (String id : new String[]{"pipe", "upgrade", "wrench", "spool", "blueprint", "watcher", "tag_filter", "imprint", "soul_link", "abyssal", "field_guide"}) {
                    if (dev.emi.emi.api.EmiApi.getRecipeManager().getRecipe(new net.minecraft.resources.ResourceLocation(
                            GrimPipes.MODID, "/info/" + id)) == null) {
                        report("EMI has no info page for " + id);
                    }
                }
                dev.emi.emi.api.EmiApi.displayRecipes(dev.emi.emi.api.stack.EmiStack.of(Registration.SPOOL.get()));
            }
        }, null));
        STEPS.add(new Step(10, s -> { }, () -> { }, "world_09_emi_page"));
    }

    private static void fill(MinecraftServer s, BlockPos pos, Item item) {
        Container c = (Container) s.overworld().getBlockEntity(pos);
        for (int i = 0; i < c.getContainerSize(); i++) {
            c.setItem(i, new ItemStack(item, 64));
        }
    }

    /** Presses the Paste button of the filter library. */
    private static void pressPaste() {
        var screen = Minecraft.getInstance().screen;
        screen.mouseClicked(screen.width / 2.0 - 118 + 40, screen.height / 2.0 - 102 + 204 - 17, 0);
    }

    /** Real mouse input in window pixels: -1 only moves, 1 presses, 0 releases. */
    private static void mouse(double x, double y, int press) {
        Minecraft mc = Minecraft.getInstance();
        try {
            var move = net.minecraft.client.MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class);
            move.setAccessible(true);
            move.invoke(mc.mouseHandler, mc.getWindow().getWindow(), x, y);
            if (press >= 0) {
                var click = net.minecraft.client.MouseHandler.class.getDeclaredMethod("onPress", long.class, int.class, int.class, int.class);
                click.setAccessible(true);
                click.invoke(mc.mouseHandler, mc.getWindow().getWindow(), 0, press, 0);
            }
        } catch (ReflectiveOperationException e) {
            report("mouse input failed: " + e);
        }
    }

    private static void setLanguage(String code) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(null);
        lang = code;
        mc.options.languageCode = code;
        mc.getLanguageManager().setSelected(code);
        reloading = mc.reloadResourcePacks();
    }

    private static PipeBlockEntity at(MinecraftServer s, int x, int z) {
        return (PipeBlockEntity) s.overworld().getBlockEntity(O.offset(x, 0, z));
    }

    private static void open(MinecraftServer s, int x, int z, PipeType type, Direction side) {
        ServerPlayer p = s.getPlayerList().getPlayers().get(0);
        p.closeContainer();
        PipeBlock.openEnd(p, at(s, x, z), type, side);
    }

    private static void addScreens(String prefix, boolean guide) {
        STEPS.add(new Step(25, s -> open(s, 1, 0, PipeType.ITEM, Direction.WEST), () -> { }, prefix + "_01_input_item"));
        STEPS.add(new Step(25, s -> open(s, 1, 2, PipeType.OMNI, Direction.WEST), () -> { }, prefix + "_02_input_omni"));
        STEPS.add(new Step(25, s -> open(s, 2, 0, PipeType.ITEM, Direction.EAST), () -> { }, prefix + "_03_output_item"));
        STEPS.add(new Step(25, s -> open(s, 1, 4, PipeType.ENERGY, Direction.WEST), () -> { }, prefix + "_04_input_energy"));
        STEPS.add(new Step(25, s -> open(s, 2, 6, PipeType.FLUID, Direction.EAST), () -> { }, prefix + "_05_output_fluid"));
        STEPS.add(new Step(25, s -> open(s, 1, 4, PipeType.ENERGY, Direction.EAST), () -> { }, prefix + "_05b_output_energy"));
        STEPS.add(new Step(10, s -> s.getPlayerList().getPlayers().get(0).closeContainer(), () -> { }, null));
        STEPS.add(new Step(25, s -> { }, () -> ClientHooks.openOverview(O.offset(1, 0, 8)), prefix + "_06_overview_bundle"));
        STEPS.add(new Step(45, s -> { }, () -> ClientHooks.openLine(O.offset(1, 0, 0), PipeType.ITEM), prefix + "_06b_network"));
        for (boolean low : new boolean[]{false, true}) {
            STEPS.add(new Step(10, s -> { }, () -> Minecraft.getInstance().setScreen(null), null));
            STEPS.add(new Step(25, s -> {
                BlockPos wp = O.offset(1, 1, 0);
                if (!s.overworld().getBlockState(wp).is(Registration.WATCHER.get())) {
                    s.overworld().setBlockAndUpdate(wp, Registration.WATCHER.get().defaultBlockState());
                }
                var w = (com.xtri6.grimpipes.block.WatcherBlockEntity) s.overworld().getBlockEntity(wp);
                w.apply(new com.xtri6.grimpipes.block.WatcherSettings(low ? "Coal" : "", -1, low, 1000, new ItemStack(Items.COAL), true));
                w.open(s.getPlayerList().getPlayers().get(0));
            }, () -> { }, prefix + (low ? "_06e_watcher_low" : "_06d_watcher")));
        }
        STEPS.add(new Step(20, s -> open(s, 1, 0, PipeType.ITEM, Direction.WEST), () -> { }, null));
        STEPS.add(new Step(10, s -> { }, () -> {
            var mc = Minecraft.getInstance();
            if (mc.screen instanceof com.xtri6.grimpipes.client.EndScreen end) {
                ClientHooks.openFilterLibrary(end);
            } else {
                report("the end screen did not open for the filter library");
            }
        }, prefix + "_06c_filters"));
        STEPS.add(new Step(10, s -> s.getPlayerList().getPlayers().get(0).closeContainer(), () -> Minecraft.getInstance().setScreen(null), null));
        STEPS.add(new Step(25, s -> {
            ServerPlayer p = s.getPlayerList().getPlayers().get(0);
            ItemStack f = new ItemStack(Registration.TAG_FILTER.get());
            TagFilterItem.setPatterns(f, "#forge:ingots @mekanism *_log");
            p.setItemInHand(InteractionHand.MAIN_HAND, f);
        }, () -> { }, null));
        STEPS.add(new Step(25, s -> { }, () -> ClientHooks.openTagFilter(InteractionHand.MAIN_HAND), prefix + "_07_tag_filter"));
        if (guide) {
            for (int page = 0; page < 19; page++) {
                int pg = page;
                STEPS.add(new Step(6, s -> { }, () -> {
                    GuideScreen.openOnPage(pg);
                    ClientHooks.openGuide();
                }, prefix + String.format("_08_guide_%02d", page)));
            }
            STEPS.add(new Step(3, s -> { }, () -> GuideScreen.openOnPage(0), null));
        }
        STEPS.add(new Step(5, s -> { }, () -> Minecraft.getInstance().setScreen(null), null));
    }

    private static PipeBlockEntity pipe(ServerLevel level, BlockPos pos, PipeType type) {
        if (!level.getBlockState(pos).is(Registration.PIPE.get())) {
            level.setBlockAndUpdate(pos, Registration.PIPE.get().defaultBlockState());
        }
        PipeBlockEntity be = (PipeBlockEntity) level.getBlockEntity(pos);
        be.addType(type);
        return be;
    }

    /** Separate little setups, each two blocks deep, spaced 2 apart along z. */
    private static void build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        for (int x = -1; x <= 5; x++) {
            for (int z = -1; z <= 10; z++) {
                for (int y = 0; y <= 2; y++) {
                    level.setBlockAndUpdate(O.offset(x, y, z), Blocks.STONE.defaultBlockState());
                    level.setBlockAndUpdate(O.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        // z=0: chest | item pipe (input, Soulforged, whitelist) | item pipe | chest (output, priority -5, stock 64)
        level.setBlockAndUpdate(O, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(O.offset(3, 0, 0), Blocks.CHEST.defaultBlockState());
        PipeBlockEntity in = pipe(level, O.offset(1, 0, 0), PipeType.ITEM);
        PipeBlockEntity out = pipe(level, O.offset(2, 0, 0), PipeType.ITEM);
        in.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        in.swapCard(PipeType.ITEM.ordinal(), Direction.WEST, new ItemStack(Registration.UPGRADES.get(PipeTier.SOULFORGED).get()));
        var cfg = in.endConfig(PipeType.ITEM.ordinal(), Direction.WEST);
        cfg.filter.setStackInSlot(0, new ItemStack(Items.DIAMOND));
        cfg.filter.setStackInSlot(1, new ItemStack(Items.EMERALD));
        cfg.setMode(com.xtri6.grimpipes.pipe.FilterMode.WHITELIST);
        cfg.setReserve(256);
        var oc = out.endConfig(PipeType.ITEM.ordinal(), Direction.EAST);
        oc.setPriority(-5);
        oc.setStock(64);
        // z=2: chest | omni input (Wraithbound) | chest
        level.setBlockAndUpdate(O.offset(0, 0, 2), Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(O.offset(2, 0, 2), Blocks.CHEST.defaultBlockState());
        PipeBlockEntity omni = pipe(level, O.offset(1, 0, 2), PipeType.OMNI);
        omni.setMode(PipeType.OMNI.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        omni.swapCard(PipeType.OMNI.ordinal(), Direction.WEST, new ItemStack(Registration.UPGRADES.get(PipeTier.WRAITHBOUND).get()));
        // z=4: copper (energy source) | energy input | iron (sink)
        level.setBlockAndUpdate(O.offset(0, 0, 4), TestCaps.COPPER.get().defaultBlockState());
        level.setBlockAndUpdate(O.offset(2, 0, 4), TestCaps.IRON.get().defaultBlockState());
        PipeBlockEntity en = pipe(level, O.offset(1, 0, 4), PipeType.ENERGY);
        en.setMode(PipeType.ENERGY.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        // z=6: gold (water) | fluid input | fluid pipe | lapis (output, stock 8)
        level.setBlockAndUpdate(O.offset(0, 0, 6), TestCaps.GOLD.get().defaultBlockState());
        level.setBlockAndUpdate(O.offset(3, 0, 6), TestCaps.LAPIS.get().defaultBlockState());
        PipeBlockEntity fin = pipe(level, O.offset(1, 0, 6), PipeType.FLUID);
        PipeBlockEntity fout = pipe(level, O.offset(2, 0, 6), PipeType.FLUID);
        fin.setMode(PipeType.FLUID.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        fout.endConfig(PipeType.FLUID.ordinal(), Direction.EAST).setStock(8);
        // z=8: a five-strand bundle between two chests, painted, with a soul link to the item input above
        level.setBlockAndUpdate(O.offset(0, 0, 8), Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(O.offset(2, 0, 8), Blocks.CHEST.defaultBlockState());
        for (PipeType t : PipeType.values()) {
            pipe(level, O.offset(1, 0, 8), t);
        }
        PipeBlockEntity bundle = at(server, 1, 8);
        bundle.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        bundle.setMode(PipeType.FLUID.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        bundle.setPaint(5);
        bundle.setSoulLink(O.offset(1, 0, 0));
        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
        p.teleportTo(level, O.getX() + 1.5, O.getY() + 1, O.getZ() + 5.5, 0, 60);
    }

    private static void report(String what) {
        problems++;
        GrimPipes.LOGGER.warn("[audit] {} {}", lang, what);
    }

    private static void fits(Font font, String key, int max, Object... args) {
        int w = font.width(Component.translatable(key, args));
        if (w > max) {
            report(key + " is " + w + "px, has " + max + "px: \"" + Component.translatable(key, args).getString() + "\"");
        }
    }

    /** For labels drawn with GuiStyle.fit*: they shrink to fit, so only flag them when they would shrink below 80%. */
    private static void fitsScaled(Font font, String key, int max, Object... args) {
        fits(font, key, (int) (max * 1.25), args);
    }

    /** Measures every string against the room its screen gives it (numbers come from the screen layouts). */
    private static void measure() {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int screenW = 427; // the narrowest scaled width Minecraft picks on its own (854x480 at GUI scale 2)
        // End screen
        for (PipeType t : PipeType.values()) {
            fitsScaled(font, "item.grimpipes." + t.id() + "_pipe", 148);
            fitsScaled(font, "gui.grimpipes.type." + t.id(), 74);
        }
        for (Direction d : Direction.values()) {
            fitsScaled(font, "gui.grimpipes.end.subtitle", 160, Component.translatable("side.grimpipes." + d.getName()));
            fitsScaled(font, "gui.grimpipes.end.subtitle_out", 160, Component.translatable("side.grimpipes." + d.getName()));
            fitsScaled(font, "gui.grimpipes.side_short." + d.getName(), 19);
        }
        for (PipeTier tier : PipeTier.values()) {
            if (font.width(tier.displayName()) > 64) {
                report("tier " + tier + " too wide");
            }
        }
        fitsScaled(font, "gui.grimpipes.card", 60);
        fits(font, "gui.grimpipes.filter", 70);
        fitsScaled(font, "gui.grimpipes.priority", 80);
        fitsScaled(font, "gui.grimpipes.priority.hint1", 82);
        fitsScaled(font, "gui.grimpipes.priority.hint2", 82);
        fitsScaled(font, "gui.grimpipes.stock", 160);
        fits(font, "gui.grimpipes.stock.off", 40);
        for (String m : new String[]{"whitelist", "blacklist", "void"}) {
            fitsScaled(font, "gui.grimpipes.mode." + m, 52);
        }
        for (String r : new String[]{"always", "high", "low"}) {
            fitsScaled(font, "gui.grimpipes.redstone." + r, 74);
        }
        for (String r : new String[]{"round_robin", "nearest", "random"}) {
            fitsScaled(font, "gui.grimpipes.distribution." + r, 74);
        }
        fitsScaled(font, "gui.grimpipes.redstone.title", 78);
        fitsScaled(font, "gui.grimpipes.distribution.title", 78);
        for (String key : new String[]{"gui.grimpipes.stock.hint", "gui.grimpipes.stock.hint_fluid"}) {
            int lines = font.split(Component.translatable(key), 80).size();
            if (lines > 2) {
                report(key + " wraps to " + lines + " lines (2 fit)");
            }
        }
        fitsScaled(font, "gui.grimpipes.rate.items", 82, "5120");
        fitsScaled(font, "gui.grimpipes.rate.fluid", 82, "25.6k");
        fitsScaled(font, "gui.grimpipes.rate.energy", 82, "4.1M");
        fitsScaled(font, "gui.grimpipes.rate.chemical", 82, "51.2k");
        fits(font, "container.inventory", 160);
        // Overview (panel 246 wide)
        fitsScaled(font, "gui.grimpipes.overview", 220);
        fitsScaled(font, "gui.grimpipes.overview.subtitle", 230, "-30000", "-64", "-30000");
        // Network screen (panel 270 wide)
        for (var st : com.xtri6.grimpipes.network.LineReport.Status.values()) {
            fitsScaled(font, st.key(), 114);
        }
        fitsScaled(font, "gui.grimpipes.line.status.outputs_full", 114);
        for (String key : new String[]{"nothing", "no_input", "cut_off", "all_good"}) {
            fitsScaled(font, "gui.grimpipes.line." + key, 252);
        }
        fitsScaled(font, "gui.grimpipes.line.stuck", 252, "200");
        fitsScaled(font, "gui.grimpipes.line.size", 230, "4096", "200");
        fitsScaled(font, "gui.grimpipes.line.hint", 184);
        fitsScaled(font, "gui.grimpipes.line.unknown", 98);
        fitsScaled(font, "gui.back", 54);
        // Watcher (panel 220 wide)
        for (String key : new String[]{"name", "strand", "when", "amount", "message"}) {
            fitsScaled(font, "gui.grimpipes.watcher." + key, 74);
        }
        for (String key : new String[]{"strand.any", "when.stuck", "when.low"}) {
            fitsScaled(font, "gui.grimpipes.watcher." + key, 116);
        }
        for (String key : new String[]{"corner", "too_big", "no_pipes", "too_many", "copied", "pasted", "cleared", "turned"}) {
            fits(font, "message.grimpipes.blueprint." + key, screenW - 20, "512", "512");
        }
        fits(font, "message.grimpipes.blueprint.need_more", screenW - 20, "512", Component.translatable("item.grimpipes.chemical_pipe"));
        fits(font, "message.grimpipes.spool.undone", screenW - 20, "128");
        // Saved filters (panel 236 wide) and the reserve column
        for (String key : new String[]{"need_name", "full", "bad_text"}) {
            fitsScaled(font, "gui.grimpipes.filters." + key, 218);
        }
        for (String key : new String[]{"saved", "deleted", "confirm_delete", "copied"}) {
            fitsScaled(font, "gui.grimpipes.filters." + key, 218, "Ores and ingots");
        }
        fitsScaled(font, "gui.grimpipes.filters.save", 74);
        fitsScaled(font, "gui.grimpipes.filters.paste", 128);
        fits(font, "gui.grimpipes.filters.name", 128);
        fitsScaled(font, "gui.grimpipes.reserve", 27);
        fitsScaled(font, "gui.grimpipes.filter", 40);
        for (String key : new String[]{"no_pipes", "start", "too_long", "blocked", "need_more", "done", "same", "has_both", "swapped", "cleared"}) {
            fits(font, "message.grimpipes.spool." + key, screenW - 20, "128", Component.translatable("item.grimpipes.chemical_pipe"), "-30000");
        }
        fits(font, "message.grimpipes.spool.start", screenW - 20, Component.translatable("item.grimpipes.chemical_pipe"));
        fits(font, "message.grimpipes.spool.has_both", screenW - 20, Component.translatable("item.grimpipes.chemical_pipe"));
        fits(font, "message.grimpipes.spool.same", screenW - 20, Component.translatable("item.grimpipes.chemical_pipe"));
        fits(font, "message.grimpipes.abyssal.disabled", screenW - 20);
        fits(font, "message.grimpipes.paint.line", screenW - 20, "4096", Component.translatable("color.minecraft.light_gray"));
        // Tag filter (panel 220 wide)
        fitsScaled(font, "gui.grimpipes.tag_filter", 190);
        fitsScaled(font, "gui.grimpipes.tag_filter.sub", 200);
        for (int i = 1; i <= 4; i++) {
            fits(font, "gui.grimpipes.tag_filter.help" + i, 74);
            fitsScaled(font, "gui.grimpipes.tag_filter.help" + i + ".desc", 124);
        }
        fitsScaled(font, "gui.grimpipes.tag_filter.count", 200, "999");
        fitsScaled(font, "gui.grimpipes.save", 56);
        fitsScaled(font, "gui.cancel", 56);
        // Guide: 14 lines of 210px under the title
        for (int page = 0; page < 19; page++) {
            fitsScaled(font, "guide.grimpipes." + page + ".title", 180);
            int lines = font.split(Component.translatable("guide.grimpipes." + page + ".text"), 210).size();
            if (lines > 14) {
                report("guide page " + page + " has " + lines + " lines (14 fit)");
            }
        }
        // Action-bar messages: must fit the narrowest screen
        for (String key : new String[]{"message.grimpipes.upgrade.input_only", "message.grimpipes.upgrade.done",
                "message.grimpipes.upgrade.already", "message.grimpipes.imprint.aim", "message.grimpipes.imprint.empty",
                "message.grimpipes.imprint.cleared", "message.grimpipes.soul_link.same", "message.grimpipes.soul_link.gone",
                "message.grimpipes.soul_link.none", "message.grimpipes.soul_link.broken", "message.grimpipes.soul_link.cleared",
                "message.grimpipes.paint.cleared"}) {
            fits(font, key, screenW - 20, "Soulforged");
        }
        fits(font, "message.grimpipes.paint.set", screenW - 20, Component.translatable("color.minecraft.light_gray"));
        fits(font, "message.grimpipes.soul_link.bound", screenW - 20, "-30000", "-64", "-30000");
        fits(font, "message.grimpipes.soul_link.range", screenW - 20, "100000");
        fits(font, "message.grimpipes.imprint.copied", screenW - 20, Component.translatable("item.grimpipes.chemical_pipe"));
        fits(font, "message.grimpipes.wrench.input", screenW - 20, Component.translatable("item.grimpipes.chemical_pipe"),
                Component.translatable("block.minecraft.chest"));
        fits(font, "message.grimpipes.wrench.nothing", screenW - 20, Component.translatable("item.grimpipes.chemical_pipe"),
                Component.translatable("side.grimpipes.south"));
        // Item tooltips: every line must fit on the narrowest screen next to the cursor
        Item[] items = {Registration.pipeItem(PipeType.ITEM), Registration.pipeItem(PipeType.OMNI), Registration.pipeItem(PipeType.CHEMICAL),
                Registration.WRENCH.get(), Registration.UPGRADES.get(PipeTier.SOULFORGED).get(), Registration.TAG_FILTER.get(),
                Registration.IMPRINT.get(), Registration.SOUL_LINK.get(), Registration.FIELD_GUIDE.get(),
                Registration.SPOOL.get(), Registration.ABYSSAL_LINK.get(), Registration.BLUEPRINT.get()};
        for (Item item : items) {
            List<Component> lines = new ItemStack(item).getTooltipLines(
                    mc.player, TooltipFlag.Default.NORMAL);
            for (Component line : lines) {
                int w = font.width(line);
                if (w > 260) {
                    report("tooltip of " + item + " has a " + w + "px line: \"" + line.getString() + "\"");
                }
            }
        }
        GrimPipes.LOGGER.info("[audit] {} measured", lang);
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (mc.player == null || server == null || server.getPlayerList().getPlayers().isEmpty()) {
            return;
        }
        if (ready < 100) {
            ready++;
            return;
        }
        if (reloading != null && !reloading.isDone()) {
            return; // the new language is still loading
        }
        if (wait > 0) {
            wait--;
            if (wait == 0 && STEPS.get(step).shot() != null) {
                String name = STEPS.get(step).shot();
                try (NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    java.nio.file.Files.createDirectories(mc.gameDirectory.toPath().resolve("audit"));
                    img.writeToFile(mc.gameDirectory.toPath().resolve("audit").resolve(name + ".png"));
                } catch (Exception e) {
                    GrimPipes.LOGGER.error("[audit] screenshot failed", e);
                }
                if (mc.screen == null && !name.contains("_00_")) {
                    report(name + ": no screen was open");
                }
            }
            return;
        }
        step++;
        if (step >= STEPS.size()) {
            GrimPipes.LOGGER.info("[audit] RESULT {} problems", problems);
            mc.stop();
            return;
        }
        Step s = STEPS.get(step);
        server.execute(() -> s.server().accept(server));
        s.client().run();
        wait = s.frames();
    }
}
