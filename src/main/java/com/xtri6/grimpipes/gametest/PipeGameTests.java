package com.xtri6.grimpipes.gametest;

import com.xtri6.grimpipes.GrimPipes;
import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.EndConfig;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.network.NetworkManager;
import com.xtri6.grimpipes.pipe.ConnectionMode;
import com.xtri6.grimpipes.pipe.FilterMode;
import com.xtri6.grimpipes.pipe.PipeGeometry;
import com.xtri6.grimpipes.pipe.PipeKey;
import com.xtri6.grimpipes.pipe.PipeTier;
import com.xtri6.grimpipes.pipe.PipeType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Test-only (never shipped). Run with: gradlew runGameTestServer */
@GameTestHolder(GrimPipes.MODID)
@PrefixGameTestTemplate(false)
public final class PipeGameTests {
    private PipeGameTests() {
    }

    private static PipeBlockEntity pipe(GameTestHelper h, int x, int y, int z, PipeType... types) {
        BlockPos rel = new BlockPos(x, y, z);
        if (!(h.getLevel().getBlockEntity(h.absolutePos(rel)) instanceof PipeBlockEntity)) {
            h.setBlock(rel, Registration.PIPE.get());
        }
        PipeBlockEntity be = h.getBlockEntity(rel);
        for (PipeType t : types) {
            be.addType(t);
        }
        return be;
    }

    private static void card(PipeBlockEntity be, PipeType type, Direction side, PipeTier tier) {
        be.swapCard(type.ordinal(), side, new ItemStack(Registration.UPGRADES.get(tier).get()));
    }

    private static void filter(PipeBlockEntity be, PipeType type, Direction side, FilterMode mode, Item... items) {
        EndConfig cfg = be.endConfig(type.ordinal(), side);
        cfg.setMode(mode);
        for (int i = 0; i < items.length; i++) {
            cfg.filter.setStackInSlot(i, new ItemStack(items[i]));
        }
    }

    private static Container chest(GameTestHelper h, int x, int y, int z) {
        h.setBlock(new BlockPos(x, y, z), Blocks.CHEST);
        return h.getBlockEntity(new BlockPos(x, y, z));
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

    /** Chest -> two item pipes -> chest, pulling with the wrench-set Input end. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void itemsFlowChestToChest(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 3, 1, 0);
        a.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        a.setItem(5, new ItemStack(Items.COBBLESTONE, 64));
        PipeBlockEntity p1 = pipe(h, 1, 1, 0, PipeType.ITEM);
        pipe(h, 2, 1, 0, PipeType.ITEM);
        p1.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        h.succeedWhen(() -> {
            h.assertTrue(count(b, Items.COBBLESTONE) == 128, "B has " + count(b, Items.COBBLESTONE));
            h.assertTrue(count(a, Items.COBBLESTONE) == 0, "A still has items");
        });
    }

    /**
     * Two different pipes on the SAME side of one chest: the Omni strand fills chest A from chest C while the
     * Item strand in the same block pulls chest A out into chest B.
     */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void twoPipesShareOneChestSide(GameTestHelper h) {
        Container a = chest(h, 2, 1, 0);
        Container b = chest(h, 4, 1, 1);
        Container c = chest(h, 0, 1, 1);
        c.setItem(3, new ItemStack(Items.DIAMOND, 32));

        PipeBlockEntity bundle = pipe(h, 2, 1, 1, PipeType.ITEM, PipeType.OMNI);
        pipe(h, 3, 1, 1, PipeType.ITEM);
        PipeBlockEntity omniIn = pipe(h, 1, 1, 1, PipeType.OMNI);
        bundle.setMode(PipeType.ITEM.ordinal(), Direction.NORTH, ConnectionMode.INPUT);
        omniIn.setMode(PipeType.OMNI.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(bundle, PipeType.ITEM, Direction.NORTH, PipeTier.RESTLESS);
        card(omniIn, PipeType.OMNI, Direction.WEST, PipeTier.RESTLESS);

        h.succeedWhen(() -> {
            PipeKey key = bundle.key();
            h.assertTrue(key.arm(PipeType.ITEM.ordinal(), Direction.NORTH) == PipeKey.ARM_INPUT, "item strand not Input on chest");
            h.assertTrue(key.arm(PipeType.OMNI.ordinal(), Direction.NORTH) == PipeKey.ARM_OUTPUT, "omni strand not Output on chest");
            h.assertTrue(count(b, Items.DIAMOND) == 32, "B has " + count(b, Items.DIAMOND) + " diamonds");
            h.assertTrue(count(a, Items.DIAMOND) == 0 && count(c, Items.DIAMOND) == 0, "diamonds left behind");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void energyFlows(GameTestHelper h) {
        h.setBlock(0, 1, 0, Blocks.COPPER_BLOCK);
        h.setBlock(3, 1, 0, Blocks.IRON_BLOCK);
        PipeBlockEntity p1 = pipe(h, 1, 1, 0, PipeType.ENERGY);
        pipe(h, 2, 1, 0, PipeType.ENERGY);
        p1.setMode(PipeType.ENERGY.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        BlockPos sink = h.absolutePos(new BlockPos(3, 1, 0));
        h.succeedWhen(() -> {
            int stored = TestCaps.ENERGY.containsKey(sink) ? TestCaps.ENERGY.get(sink).getEnergyStored() : 0;
            h.assertTrue(stored == 100_000, "sink has " + stored + " FE");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void fluidsFlow(GameTestHelper h) {
        h.setBlock(0, 1, 0, Blocks.GOLD_BLOCK);
        h.setBlock(3, 1, 0, Blocks.LAPIS_BLOCK);
        PipeBlockEntity p1 = pipe(h, 1, 1, 0, PipeType.FLUID);
        pipe(h, 2, 1, 0, PipeType.FLUID);
        p1.setMode(PipeType.FLUID.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        BlockPos sink = h.absolutePos(new BlockPos(3, 1, 0));
        h.succeedWhen(() -> {
            int stored = TestCaps.FLUID.containsKey(sink) ? TestCaps.FLUID.get(sink).getFluidAmount() : 0;
            h.assertTrue(stored == 10_000, "sink has " + stored + " mB");
        });
    }

    /** A hopper pushing into a pipe side set to Input gets routed onward with no extraction needed. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void hopperPushesIntoInputSide(GameTestHelper h) {
        Container b = chest(h, 2, 1, 0);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        h.setBlock(1, 2, 0, Blocks.HOPPER);
        Container hopper = h.getBlockEntity(new BlockPos(1, 2, 0));
        hopper.setItem(0, new ItemStack(Items.IRON_INGOT, 10));
        p.setMode(PipeType.ITEM.ordinal(), Direction.UP, ConnectionMode.INPUT);
        h.succeedWhen(() -> h.assertTrue(count(b, Items.IRON_INGOT) == 10, "chest has " + count(b, Items.IRON_INGOT)));
    }

    /**
     * A Soulforged card in ONLY the Input end moves a whole chest in a couple of seconds, through a line of
     * plain pipes with no cards at all.
     */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void cardOnlyNeededOnInputEnd(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 5, 1, 0);
        for (int i = 0; i < 27; i++) {
            a.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        for (int x = 2; x <= 4; x++) {
            pipe(h, x, 1, 0, PipeType.ITEM);
        }
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(p, PipeType.ITEM, Direction.WEST, PipeTier.SOULFORGED);
        h.succeedWhen(() -> h.assertTrue(count(b, Items.COBBLESTONE) == 27 * 64, "moved " + count(b, Items.COBBLESTONE)));
    }

    /** Hollow is the slowest tier: 4 items every 10 ticks. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void hollowIsRateLimited(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        a.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        h.runAfterDelay(41, () -> {
            int moved = count(b, Items.COBBLESTONE);
            h.assertTrue(moved > 0 && moved <= 20, "Hollow moved " + moved + " in 2 seconds");
            h.succeed();
        });
    }

    private static Container[] filterSetup(GameTestHelper h, FilterMode mode, Item... filtered) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        a.setItem(0, new ItemStack(Items.COBBLESTONE, 16));
        a.setItem(1, new ItemStack(Items.DIRT, 16));
        a.setItem(2, new ItemStack(Items.SAND, 16));
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(p, PipeType.ITEM, Direction.WEST, PipeTier.WRAITHBOUND);
        filter(p, PipeType.ITEM, Direction.WEST, mode, filtered);
        return new Container[]{a, b};
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void whitelistPullsOnlyListed(GameTestHelper h) {
        Container[] c = filterSetup(h, FilterMode.WHITELIST, Items.COBBLESTONE);
        h.runAfterDelay(60, () -> {
            h.assertTrue(count(c[1], Items.COBBLESTONE) == 16, "cobble not pulled");
            h.assertTrue(count(c[1], Items.DIRT) == 0 && count(c[1], Items.SAND) == 0, "whitelist leaked");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void blacklistSkipsListed(GameTestHelper h) {
        Container[] c = filterSetup(h, FilterMode.BLACKLIST, Items.DIRT);
        h.runAfterDelay(60, () -> {
            h.assertTrue(count(c[1], Items.COBBLESTONE) == 16 && count(c[1], Items.SAND) == 16, "allowed items not pulled");
            h.assertTrue(count(c[0], Items.DIRT) == 16, "blacklisted dirt was pulled");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void voidDeletesListed(GameTestHelper h) {
        Container[] c = filterSetup(h, FilterMode.VOID, Items.DIRT);
        h.runAfterDelay(60, () -> {
            h.assertTrue(count(c[1], Items.COBBLESTONE) == 16 && count(c[1], Items.SAND) == 16, "other items not sent on");
            h.assertTrue(count(c[0], Items.DIRT) == 0 && count(c[1], Items.DIRT) == 0, "dirt was not voided");
            h.succeed();
        });
    }

    /** Tanks that only move a bucket each time they are asked must not hold the line back. */
    @GameTest(template = "empty", timeoutTicks = 30)
    public static void fluidReachesItsRateWithSlowTanks(GameTestHelper h) {
        class Slow extends net.neoforged.neoforge.fluids.capability.templates.FluidTank {
            Slow() {
                super(200_000);
            }

            @Override
            public int fill(net.neoforged.neoforge.fluids.FluidStack s, FluidAction a) {
                return super.fill(s.copyWithAmount(Math.min(1000, s.getAmount())), a);
            }

            @Override
            public net.neoforged.neoforge.fluids.FluidStack drain(int n, FluidAction a) {
                return super.drain(Math.min(1000, n), a);
            }
        }
        Slow from = new Slow();
        Slow to = new Slow();
        from.setFluid(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 200_000));
        TestCaps.FLUID.put(h.absolutePos(new BlockPos(0, 1, 0)), from);
        TestCaps.FLUID.put(h.absolutePos(new BlockPos(2, 1, 0)), to);
        h.setBlock(0, 1, 0, Blocks.GOLD_BLOCK);
        h.setBlock(2, 1, 0, Blocks.LAPIS_BLOCK);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.FLUID);
        p.setMode(PipeType.FLUID.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(p, PipeType.FLUID, Direction.WEST, PipeTier.SOULFORGED);
        h.succeedWhen(() -> h.assertTrue(to.getFluidAmount() == 200_000, "moved " + to.getFluidAmount() + " mB"));
    }

    /** Same for power: 10k FE at a time on both sides. */
    @GameTest(template = "empty", timeoutTicks = 30)
    public static void energyReachesItsRateWithSlowMachines(GameTestHelper h) {
        var from = new net.neoforged.neoforge.energy.EnergyStorage(20_000_000, 10_000, 10_000, 20_000_000);
        var to = new net.neoforged.neoforge.energy.EnergyStorage(20_000_000, 10_000, 0, 0);
        TestCaps.ENERGY.put(h.absolutePos(new BlockPos(0, 1, 0)), from);
        TestCaps.ENERGY.put(h.absolutePos(new BlockPos(2, 1, 0)), to);
        h.setBlock(0, 1, 0, Blocks.COPPER_BLOCK);
        h.setBlock(2, 1, 0, Blocks.IRON_BLOCK);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.OMNI);
        p.setMode(PipeType.OMNI.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(p, PipeType.OMNI, Direction.WEST, PipeTier.SOULFORGED);
        h.succeedWhen(() -> h.assertTrue(to.getEnergyStored() == 20_000_000, "moved " + to.getEnergyStored() + " FE"));
    }

    /** A machine that agrees to everything and then takes less (a reactor injector) must not make power disappear. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void energyIsNeverLost(GameTestHelper h) {
        var from = new net.neoforged.neoforge.energy.EnergyStorage(1_000_000, 0, 1_000_000, 1_000_000);
        var to = new net.neoforged.neoforge.energy.EnergyStorage(1_000_000, 1_000_000, 0, 0) {
            long lastTick = -1;

            @Override
            public int receiveEnergy(int n, boolean simulate) {
                if (simulate) {
                    return n;
                }
                if (lastTick == h.getLevel().getGameTime()) {
                    return 0;
                }
                lastTick = h.getLevel().getGameTime();
                return super.receiveEnergy(Math.min(n, 30_000), false);
            }
        };
        TestCaps.ENERGY.put(h.absolutePos(new BlockPos(0, 1, 0)), from);
        TestCaps.ENERGY.put(h.absolutePos(new BlockPos(2, 1, 0)), to);
        h.setBlock(0, 1, 0, Blocks.COPPER_BLOCK);
        h.setBlock(2, 1, 0, Blocks.IRON_BLOCK);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ENERGY);
        p.setMode(PipeType.ENERGY.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(p, PipeType.ENERGY, Direction.WEST, PipeTier.SOULFORGED);
        h.succeedWhen(() -> {
            int total = from.getEnergyStored() + to.getEnergyStored() + p.heldEnergy(PipeType.ENERGY.ordinal(), Direction.WEST);
            if (total != 1_000_000) {
                h.fail("power went missing: " + (1_000_000 - total) + " FE");
            }
            h.assertTrue(to.getEnergyStored() == 1_000_000, "delivered " + to.getEnergyStored() + " FE");
        });
    }

    /** Flux Points ask first and then push that much. Small bites must not slow them down, and nothing may go missing. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void pushedEnergyReachesItsRate(GameTestHelper h) {
        int[] given = {0};
        long[] tick = {-1, 0};
        boolean[] limited = {false};
        var to = new net.neoforged.neoforge.energy.EnergyStorage(8_000_000, 10_000, 0, 0) {
            @Override
            public int receiveEnergy(int n, boolean simulate) {
                // Second half of the test: a machine that only takes 200k per tick in all, whatever it says.
                if (limited[0] && !simulate) {
                    if (tick[0] != h.getLevel().getGameTime()) {
                        tick[0] = h.getLevel().getGameTime();
                        tick[1] = 0;
                    }
                    n = (int) Math.min(n, 200_000 - tick[1]);
                    int m = super.receiveEnergy(n, false);
                    tick[1] += m;
                    return m;
                }
                return super.receiveEnergy(n, simulate);
            }
        };
        TestCaps.ENERGY.put(h.absolutePos(new BlockPos(2, 1, 0)), to);
        h.setBlock(2, 1, 0, Blocks.IRON_BLOCK);
        h.setBlock(0, 1, 0, Blocks.COPPER_BLOCK);
        TestCaps.ENERGY.put(h.absolutePos(new BlockPos(0, 1, 0)), new net.neoforged.neoforge.energy.EnergyStorage(1, 0, 0, 0));
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ENERGY);
        p.setMode(PipeType.ENERGY.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(p, PipeType.ENERGY, Direction.WEST, PipeTier.SOULFORGED);
        int[] best = {0};
        h.onEachTick(() -> {
            var in = h.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,
                    h.absolutePos(new BlockPos(1, 1, 0)), Direction.WEST);
            if (in == null || given[0] >= 7_000_000) {
                return;
            }
            limited[0] = given[0] >= 2_000_000;
            // The trusting kind: takes the first answer as done.
            int ok = in.receiveEnergy(7_000_000 - given[0], true);
            in.receiveEnergy(ok, false);
            best[0] = Math.max(best[0], ok);
            given[0] += ok;
        });
        h.succeedWhen(() -> {
            int held = p.heldEnergy(PipeType.ENERGY.ordinal(), Direction.WEST);
            if (to.getEnergyStored() + held != given[0]) {
                h.fail("power went missing: gave " + given[0] + ", arrived " + to.getEnergyStored() + ", held " + held);
            }
            h.assertTrue(to.getEnergyStored() == 7_000_000, "arrived " + to.getEnergyStored());
            h.assertTrue(best[0] >= 2_000_000, "best push was only " + best[0]);
        });
    }

    private record OddLine(com.xtri6.grimpipes.pipe.ResourceKind kind, PipeTier tier, PipeBlockEntity pipe, PipeType type,
                           OddMachine from, OddMachine to, double expect, double most, long[] start) {
        long held() {
            var h = pipe.held(type.ordinal(), Direction.WEST);
            if (h == null) {
                return 0;
            }
            return switch (kind) {
                case ENERGY -> h.energy;
                case FLUID -> h.fluids.stream().mapToLong(f -> f.getAmount()).sum();
                case CHEMICAL -> TestChemicals.amount(h.chemicals);
                default -> h.items.stream().mapToLong(ItemStack::getCount).sum();
            };
        }
    }

    private static long pick(java.util.Random r, long... of) {
        return of[r.nextInt(of.length)];
    }

    /** One random pair of machines with a pipe between them, and how fast that should run per tick. */
    private static OddLine oddLine(GameTestHelper h, BlockPos at, long seed) {
        var r = new java.util.Random(seed);
        var kinds = com.xtri6.grimpipes.pipe.ResourceKind.values();
        var kind = kinds[r.nextInt(net.neoforged.fml.ModList.get().isLoaded("mekanism") ? 4 : 3)]; // items, fluids, energy, chemicals
        PipeTier tier = PipeTier.VALUES[r.nextInt(PipeTier.VALUES.length)];
        double rate = switch (kind) {
            case ITEM -> tier.itemsPerOperation() / (double) tier.itemInterval();
            case FLUID -> tier.fluidPerTick();
            case CHEMICAL -> tier.chemicalPerTick();
            default -> tier.energyPerTick();
        };
        long big = switch (kind) {
            case ITEM -> tier.itemsPerOperation();
            case FLUID -> Math.max(1000, tier.fluidPerTick());
            case CHEMICAL -> tier.chemicalPerTick();
            default -> tier.energyPerTick();
        };
        OddMachine a = new OddMachine(kind, true, seed * 31 + 1);
        OddMachine b = new OddMachine(kind, false, seed * 31 + 2);
        for (OddMachine m : new OddMachine[]{a, b}) {
            m.flow = Math.max(1, (long) (rate * pick(r, 1, 5, 10, 20, 40) / 10.0));
            m.cap = Math.max(big * 2, m.flow * 2) * pick(r, 1, 1, 10);
            if (r.nextInt(2) == 0) {
                m.perCall = Math.max(1, big / pick(r, 1, 3, 10, 40));
            }
            if (r.nextInt(4) == 0) {
                m.perTick = Math.max(1, (long) (big / (double) pick(r, 1, 2, 5)));
            }
            m.lies = r.nextInt(5) == 0;
            m.nonsense = r.nextInt(6) == 0;
            m.throwsEvery = r.nextInt(8) == 0 ? 50 : 0;
            if (kind == com.xtri6.grimpipes.pipe.ResourceKind.FLUID && r.nextInt(4) == 0) {
                m.unit = 1000;
                m.perCall = Math.max(1000, m.perCall);
                m.perTick = Math.max(1000, m.perTick);
                m.cap = Math.max(4000, m.cap);
            }
            m.have = m.source ? m.cap : 0;
        }
        if (b.unit > 1) {
            a.perCall = Math.max(1000, a.perCall); // a tank that gives less than a bucket can never fill a bucket-only one
            a.perTick = Math.max(1000, a.perTick);
            a.cap = Math.max(4000, a.cap);
        }
        for (OddMachine m : new OddMachine[]{a, b}) {
            if (m.unit > 1 && m.perTick < Long.MAX_VALUE) {
                m.perTick -= m.perTick % m.unit; // whole buckets only, so that's all it can do in a tick
            }
        }
        a.refunds = r.nextInt(2) == 0;
        a.bluntDrain = r.nextInt(5) == 0;
        if (r.nextInt(3) == 0) {
            a.pushes = kind == com.xtri6.grimpipes.pipe.ResourceKind.ITEM ? 1 : 1 + r.nextInt(2);
            a.both = r.nextInt(3) == 0;
        }
        OddMachine.AT.put(at, a);
        OddMachine.AT.put(at.east(2), b);
        var level = h.getLevel();
        level.setBlockAndUpdate(at, Blocks.PURPUR_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(at.east(2), Blocks.PURPUR_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(at.east(), Registration.PIPE.get().defaultBlockState());
        PipeType type = r.nextInt(3) == 0 ? PipeType.OMNI : switch (kind) {
            case ITEM -> PipeType.ITEM;
            case FLUID -> PipeType.FLUID;
            case CHEMICAL -> PipeType.CHEMICAL;
            default -> PipeType.ENERGY;
        };
        PipeBlockEntity p = (PipeBlockEntity) level.getBlockEntity(at.east());
        p.addType(type);
        p.setMode(type.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        if (tier != PipeTier.HOLLOW) {
            card(p, type, Direction.WEST, tier);
        }
        double expect = Math.min(rate, Math.min(Math.min(a.flow, a.perTick), Math.min(b.flow, b.perTick)));
        if (kind == com.xtri6.grimpipes.pipe.ResourceKind.ITEM) {
            // The limits above are per tick, but an end only works every few ticks.
            int t = tier.itemInterval();
            expect = Math.min(rate, Math.min(Math.min(a.flow, a.perTick / (double) t), Math.min(b.flow, b.perTick / (double) t)));
            expect = Math.min(expect, Math.min(a.cap, b.cap) / (double) t);
        }
        if (a.throwsEvery > 0 || b.throwsEvery > 0) {
            expect = 0; // skipped for ten seconds at a time; it only has to survive
        }
        if (a.pushes > 0 && a.unit > 1) {
            expect *= 0.6; // can only push a whole bucket at a time, so it waits now and then
        }
        if (a.nonsense || b.nonsense) {
            expect /= 5; // every fourth answer is garbage, so some ticks are wasted whatever the pipe does
        }
        return new OddLine(kind, tier, p, type, a, b, expect, a.both ? rate * 2 : rate, new long[1]);
    }

    private static void push(GameTestHelper h, OddLine l, BlockPos pipe) {
        OddMachine a = l.from();
        var level = h.getLevel();
        long give = Math.min(a.have, a.perTick);
        give -= give % a.unit;
        if (give <= 0) {
            return;
        }
        int n = (int) Math.min(Integer.MAX_VALUE, give);
        long gone = 0;
        switch (l.kind()) {
            case ENERGY -> {
                var in = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, pipe, Direction.WEST);
                if (in != null) {
                    int ok = in.receiveEnergy(n, true);
                    int took = ok <= 0 ? 0 : in.receiveEnergy(ok, false);
                    gone = a.pushes == 2 ? ok : took;
                }
            }
            case FLUID -> {
                var in = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, pipe, Direction.WEST);
                if (in != null) {
                    var water = new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, n);
                    var exec = net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
                    int ok = in.fill(water, net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE);
                    ok -= (int) (ok % a.unit);
                    int took = ok <= 0 ? 0 : in.fill(water.copyWithAmount(ok), exec);
                    gone = a.pushes == 2 ? ok : took;
                }
            }
            case CHEMICAL -> {
                long[] done = TestChemicals.push(level, pipe, n);
                gone = a.pushes == 2 ? done[0] : done[1];
            }
            default -> {
                var in = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, pipe, Direction.WEST);
                while (in != null && gone < n) {
                    int c = (int) Math.min(64, n - gone);
                    int took = c - in.insertItem(0, new ItemStack(Items.COBBLESTONE, c), false).getCount();
                    gone += took;
                    if (took < c) {
                        break;
                    }
                }
            }
        }
        a.have -= gone;
        a.total += gone;
    }

    private static void oddMachines(GameTestHelper h, int batch) {
        // ODD_SEED=12345 ./gradlew runGameTestServer tries a fresh set of machines
        long seed = Long.parseLong(System.getenv().getOrDefault("ODD_SEED", "0"));
        java.util.List<OddLine> lines = new java.util.ArrayList<>();
        BlockPos base = h.absolutePos(BlockPos.ZERO).above(60 + batch * 30);
        for (int i = 0; i < 60; i++) {
            lines.add(oddLine(h, base.offset(0, (i / 4) * 2, (i % 4) * 2), batch * 1000L + i + seed));
        }
        h.onEachTick(() -> {
            for (OddLine l : lines) {
                l.from().tick(h.getTick());
                l.to().tick(h.getTick());
                if (l.from().pushes > 0) {
                    push(h, l, l.pipe().getBlockPos());
                }
            }
        });
        int warm = 60;
        int measure = 400;
        h.runAfterDelay(warm, () -> lines.forEach(l -> l.start()[0] = l.to().total));
        h.runAfterDelay(warm + measure, () -> {
            StringBuilder bad = new StringBuilder();
            int n = 0;
            for (OddLine l : lines) {
                long missing = l.from().total - l.to().total - l.held();
                double speed = (l.to().total - l.start()[0]) / (double) measure;
                boolean slow = speed < l.expect() * 0.9 - 0.01;
                boolean fast = speed > l.most() * 1.1 + 5;
                if (missing != 0 || slow || fast) {
                    n++;
                    bad.append("\n  ").append(missing != 0 ? "MISSING " + missing : fast ? "FAST" : "SLOW").append(' ').append(l.kind()).append(' ').append(l.tier())
                            .append(" got ").append(String.format("%.1f", speed)).append(" of ").append(String.format("%.1f", l.expect()))
                            .append(" held ").append(l.held()).append("  ").append(l.from()).append("  ").append(l.to());
                }
                h.getLevel().setBlockAndUpdate(l.pipe().getBlockPos(), Blocks.AIR.defaultBlockState());
            }
            GrimPipes.LOGGER.info("[odd] batch {}: {} of {} lines wrong{}", batch, n, lines.size(), bad);
            h.assertTrue(n == 0, n + " odd machines went wrong, see log");
            h.succeed();
        });
    }

    /** Sixty random pairs of machines with bad habits each: nothing may go missing and nothing may be needlessly slow. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "odd1")
    public static void oddMachines1(GameTestHelper h) {
        oddMachines(h, 1);
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "odd2")
    public static void oddMachines2(GameTestHelper h) {
        oddMachines(h, 2);
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "odd3")
    public static void oddMachines3(GameTestHelper h) {
        oddMachines(h, 3);
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "odd4")
    public static void oddMachines4(GameTestHelper h) {
        oddMachines(h, 4);
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "odd5")
    public static void oddMachines5(GameTestHelper h) {
        oddMachines(h, 5);
    }

    /** Two lines feeding each other through blocks that pass power on at once must not go round forever. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void pipesInACircleDontCrash(GameTestHelper h) {
        PipeBlockEntity one = pipe(h, 1, 1, 0, PipeType.ENERGY);
        h.setBlock(2, 1, 0, Blocks.TARGET);
        PipeBlockEntity two = pipe(h, 3, 1, 0, PipeType.ENERGY);
        pipe(h, 3, 1, 1, PipeType.ENERGY);
        pipe(h, 3, 1, 2, PipeType.ENERGY);
        pipe(h, 2, 1, 2, PipeType.ENERGY);
        h.setBlock(1, 1, 2, Blocks.TARGET);
        pipe(h, 0, 1, 2, PipeType.ENERGY);
        pipe(h, 0, 1, 1, PipeType.ENERGY);
        pipe(h, 0, 1, 0, PipeType.ENERGY);
        two.setMode(PipeType.ENERGY.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        ((PipeBlockEntity) h.getBlockEntity(new BlockPos(0, 1, 2))).setMode(PipeType.ENERGY.ordinal(), Direction.EAST, ConnectionMode.INPUT);
        h.setBlock(1, 2, 0, Blocks.COPPER_BLOCK);
        one.setMode(PipeType.ENERGY.ordinal(), Direction.UP, ConnectionMode.INPUT);
        h.runAfterDelay(40, () -> {
            int left = TestCaps.ENERGY.get(h.absolutePos(new BlockPos(1, 2, 0))).getEnergyStored();
            h.assertTrue(left == 100_000, "power vanished into the circle: " + left);
            h.succeed();
        });
    }

    /** What an end is holding survives a save and comes back as drops. */
    @GameTest(template = "empty")
    public static void heldThingsAreSaved(GameTestHelper h) {
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.OMNI);
        int t = PipeType.OMNI.ordinal();
        var held = p.holdAt(t, Direction.WEST);
        held.energy = 123_456;
        held.add(new ItemStack(Items.DIAMOND, 150));
        held.add(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 7_500));
        var tag = p.saveWithFullMetadata(h.getLevel().registryAccess());
        p.loadWithComponents(tag, h.getLevel().registryAccess());
        var back = p.held(t, Direction.WEST);
        h.assertTrue(back != null && back != held, "nothing was loaded");
        h.assertTrue(back.energy == 123_456, "energy " + back.energy);
        h.assertTrue(back.items.stream().mapToInt(ItemStack::getCount).sum() == 150, "items " + back.items);
        h.assertTrue(back.fluids.size() == 1 && back.fluids.get(0).getAmount() == 7_500, "fluids " + back.fluids);
        int drops = p.contentsAsItems().stream().filter(s -> s.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum();
        h.assertTrue(drops == 150, "dropped " + drops);
        h.succeed();
    }

    /** One big slot that gives a stack at a time (a drawer or bin) still feeds a Soulforged end at full speed. */
    @GameTest(template = "empty", timeoutTicks = 30)
    public static void itemsReachTheirRateFromOneSlot(GameTestHelper h) {
        int[] left = {1280};
        TestCaps.ITEMS.put(h.absolutePos(new BlockPos(0, 1, 0)), new net.neoforged.neoforge.items.IItemHandler() {
            @Override public int getSlots() { return 1; }
            @Override public ItemStack getStackInSlot(int s) { return left[0] <= 0 ? ItemStack.EMPTY : new ItemStack(Items.COBBLESTONE, left[0]); }
            @Override public ItemStack insertItem(int s, ItemStack in, boolean sim) { return in; }
            @Override public int getSlotLimit(int s) { return 100_000; }
            @Override public boolean isItemValid(int s, ItemStack in) { return false; }
            @Override public ItemStack extractItem(int s, int n, boolean sim) {
                int m = Math.min(Math.min(64, n), left[0]);
                if (!sim) {
                    left[0] -= m;
                }
                return m <= 0 ? ItemStack.EMPTY : new ItemStack(Items.COBBLESTONE, m);
            }
        });
        h.setBlock(0, 1, 0, Blocks.QUARTZ_BLOCK);
        Container b = chest(h, 2, 1, 0);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(p, PipeType.ITEM, Direction.WEST, PipeTier.SOULFORGED);
        long[] first = {-1, -1};
        h.onEachTick(() -> {
            if (first[0] < 0 && left[0] < 1280) {
                first[0] = h.getTick();
            }
            if (first[1] < 0 && left[0] == 0) {
                first[1] = h.getTick();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(count(b, Items.COBBLESTONE) == 1280, "moved " + count(b, Items.COBBLESTONE));
            h.assertTrue(first[1] >= 0 && first[1] - first[0] <= 5, "took " + (first[1] - first[0]) + " ticks for 1280 items");
        });
    }

    /** A fluid filter uses buckets: a water bucket in a whitelist lets only water through. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void fluidWhitelistBlocksOtherFluids(GameTestHelper h) {
        h.setBlock(0, 1, 0, Blocks.GOLD_BLOCK); // holds water
        h.setBlock(2, 1, 0, Blocks.LAPIS_BLOCK);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.FLUID);
        p.setMode(PipeType.FLUID.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        filter(p, PipeType.FLUID, Direction.WEST, FilterMode.WHITELIST, Items.LAVA_BUCKET);
        BlockPos sink = h.absolutePos(new BlockPos(2, 1, 0));
        h.runAfterDelay(40, () -> {
            int stored = TestCaps.FLUID.containsKey(sink) ? TestCaps.FLUID.get(sink).getFluidAmount() : 0;
            h.assertTrue(stored == 0, "water passed a lava-only whitelist: " + stored);
            filter(p, PipeType.FLUID, Direction.WEST, FilterMode.WHITELIST, Items.WATER_BUCKET);
            h.succeedWhen(() -> h.assertTrue(TestCaps.FLUID.get(sink).getFluidAmount() == 10_000, "water not moved"));
        });
    }

    /** Drives the Input-end screen's server side like a player would. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void endMenuWorks(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        a.setItem(0, new ItemStack(Items.DIRT, 8));
        a.setItem(1, new ItemStack(Items.COBBLESTONE, 8));
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);

        net.minecraft.world.entity.player.Player player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.moveTo(h.absolutePos(new BlockPos(1, 2, 1)).getCenter());
        player.getInventory().setItem(0, new ItemStack(Registration.UPGRADES.get(PipeTier.SOULFORGED).get()));
        player.getInventory().setItem(1, new ItemStack(Items.DIRT, 5));
        com.xtri6.grimpipes.menu.EndMenu menu = new com.xtri6.grimpipes.menu.EndMenu(0, player.getInventory(), p, PipeType.ITEM, Direction.WEST);
        int hotbar0 = menu.slots.size() - 9;

        menu.quickMoveStack(player, hotbar0);            // shift-click the card in
        h.assertTrue(p.endTier(PipeType.ITEM.ordinal(), Direction.WEST) == PipeTier.SOULFORGED, "card not installed");
        h.assertTrue(player.getInventory().getItem(0).isEmpty(), "card still in inventory");

        menu.quickMoveStack(player, hotbar0 + 1);        // shift-click dirt into the filter (copy only)
        h.assertTrue(player.getInventory().getItem(1).getCount() == 5, "filter ate the real item");
        h.assertTrue(menu.slots.get(1).getItem().is(Items.DIRT), "dirt not in filter");

        menu.clickMenuButton(player, com.xtri6.grimpipes.menu.EndMenu.BTN_MODE);  // Blacklist -> Void
        h.assertTrue(menu.mode() == FilterMode.VOID, "mode is " + menu.mode());
        h.assertTrue(menu.stillValid(player), "menu closed");

        h.succeedWhen(() -> {
            h.assertTrue(count(b, Items.COBBLESTONE) == 8, "cobble not delivered");
            h.assertTrue(count(a, Items.DIRT) == 0 && count(b, Items.DIRT) == 0, "dirt not voided");
            // Switching the end to Output closes the screen.
            p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.OUTPUT);
            h.assertTrue(!menu.stillValid(player), "menu should close when the end is no longer Input");
        });
    }

    // ---------------- 1.3.0: redstone, output priority, output filters ----------------

    private static Container[] splitSetup(GameTestHelper h) {
        Container a = chest(h, 0, 1, 2);
        Container low = chest(h, 2, 1, 3);   // south of the splitter
        Container high = chest(h, 2, 1, 1);  // north of the splitter
        PipeBlockEntity in = pipe(h, 1, 1, 2, PipeType.ITEM);
        pipe(h, 2, 1, 2, PipeType.ITEM);
        in.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(in, PipeType.ITEM, Direction.WEST, PipeTier.WRAITHBOUND);
        return new Container[]{a, low, high};
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void redstoneNeedsSignal(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        a.setItem(0, new ItemStack(Items.STICK, 16));
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        p.endConfig(PipeType.ITEM.ordinal(), Direction.WEST).setRedstone(com.xtri6.grimpipes.pipe.RedstoneMode.HIGH);
        h.runAfterDelay(40, () -> {
            h.assertTrue(count(b, Items.STICK) == 0, "moved without a redstone signal");
            h.setBlock(1, 2, 0, Blocks.REDSTONE_BLOCK);
            h.succeedWhen(() -> h.assertTrue(count(b, Items.STICK) == 16, "signal on, moved " + count(b, Items.STICK)));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void redstoneStopsWithSignal(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        a.setItem(0, new ItemStack(Items.STICK, 16));
        h.setBlock(1, 2, 0, Blocks.REDSTONE_BLOCK);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        p.endConfig(PipeType.ITEM.ordinal(), Direction.WEST).setRedstone(com.xtri6.grimpipes.pipe.RedstoneMode.LOW);
        h.runAfterDelay(40, () -> {
            h.assertTrue(count(b, Items.STICK) == 0, "moved while powered");
            h.setBlock(1, 2, 0, Blocks.AIR);
            h.succeedWhen(() -> h.assertTrue(count(b, Items.STICK) == 16, "signal off, moved " + count(b, Items.STICK)));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void outputPriorityFillsHigherFirst(GameTestHelper h) {
        Container[] c = splitSetup(h);
        c[0].setItem(0, new ItemStack(Items.STICK, 32));
        PipeBlockEntity splitter = h.getBlockEntity(new BlockPos(2, 1, 2));
        splitter.endConfig(PipeType.ITEM.ordinal(), Direction.NORTH).setPriority(5);
        h.succeedWhen(() -> {
            h.assertTrue(count(c[2], Items.STICK) == 32, "high-priority chest has " + count(c[2], Items.STICK));
            h.assertTrue(count(c[1], Items.STICK) == 0, "low-priority chest got " + count(c[1], Items.STICK));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void outputFiltersRouteByItem(GameTestHelper h) {
        Container[] c = splitSetup(h);
        c[0].setItem(0, new ItemStack(Items.COBBLESTONE, 16));
        c[0].setItem(1, new ItemStack(Items.DIRT, 16));
        PipeBlockEntity splitter = h.getBlockEntity(new BlockPos(2, 1, 2));
        filter(splitter, PipeType.ITEM, Direction.NORTH, FilterMode.WHITELIST, Items.COBBLESTONE);
        filter(splitter, PipeType.ITEM, Direction.SOUTH, FilterMode.BLACKLIST, Items.COBBLESTONE);
        h.succeedWhen(() -> {
            h.assertTrue(count(c[2], Items.COBBLESTONE) == 16 && count(c[2], Items.DIRT) == 0, "whitelist chest wrong");
            h.assertTrue(count(c[1], Items.DIRT) == 16 && count(c[1], Items.COBBLESTONE) == 0, "blacklist chest wrong");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void energyPriority(GameTestHelper h) {
        h.setBlock(0, 1, 2, Blocks.COPPER_BLOCK);
        h.setBlock(2, 1, 3, Blocks.IRON_BLOCK);
        h.setBlock(2, 1, 1, Blocks.IRON_BLOCK);
        PipeBlockEntity in = pipe(h, 1, 1, 2, PipeType.ENERGY);
        PipeBlockEntity splitter = pipe(h, 2, 1, 2, PipeType.ENERGY);
        in.setMode(PipeType.ENERGY.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        splitter.endConfig(PipeType.ENERGY.ordinal(), Direction.NORTH).setPriority(1);
        BlockPos high = h.absolutePos(new BlockPos(2, 1, 1));
        BlockPos low = h.absolutePos(new BlockPos(2, 1, 3));
        h.succeedWhen(() -> {
            int hi = TestCaps.ENERGY.containsKey(high) ? TestCaps.ENERGY.get(high).getEnergyStored() : 0;
            int lo = TestCaps.ENERGY.containsKey(low) ? TestCaps.ENERGY.get(low).getEnergyStored() : 0;
            h.assertTrue(hi == 100_000 && lo == 0, "high " + hi + " FE, low " + lo + " FE");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void outputEndMenuWorks(GameTestHelper h) {
        chest(h, 0, 1, 0);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        net.minecraft.world.entity.player.Player player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.moveTo(h.absolutePos(new BlockPos(1, 2, 1)).getCenter());
        com.xtri6.grimpipes.menu.EndMenu menu = new com.xtri6.grimpipes.menu.EndMenu(0, player.getInventory(), p, PipeType.ITEM, Direction.WEST);
        h.assertTrue(!menu.isInput(), "should be an Output end");
        h.assertTrue(menu.filterStart() == 0, "Output ends must not have a card slot");
        for (int i = 0; i < 3; i++) {
            menu.clickMenuButton(player, com.xtri6.grimpipes.menu.EndMenu.BTN_PRIORITY_UP);
        }
        menu.clickMenuButton(player, com.xtri6.grimpipes.menu.EndMenu.BTN_PRIORITY_DOWN_10);
        h.assertTrue(p.endConfig(PipeType.ITEM.ordinal(), Direction.WEST).priority() == -7, "priority is "
                + p.endConfig(PipeType.ITEM.ordinal(), Direction.WEST).priority());
        menu.clickMenuButton(player, com.xtri6.grimpipes.menu.EndMenu.BTN_MODE); // Blacklist -> (skip Void) -> Whitelist
        h.assertTrue(menu.mode() == FilterMode.WHITELIST, "Output mode went to " + menu.mode());
        h.assertTrue(!menu.clickMenuButton(player, com.xtri6.grimpipes.menu.EndMenu.BTN_REDSTONE), "Output ends have no redstone mode");
        h.succeed();
    }

    /**
     * Clicks a pipe the way a real player does. Mirrors Minecraft's own rule in ServerPlayerGameMode#useItemOn:
     * while sneaking with an item in hand, the block only gets the click if the item opts in with
     * doesSneakBypassUse (which is exactly what was broken before 1.3.1).
     */
    private static void playerClick(GameTestHelper h, net.minecraft.world.entity.player.Player player, BlockPos rel,
                                    double px, double py, double pz, Direction face, boolean sneak) {
        BlockPos abs = h.absolutePos(rel);
        player.setShiftKeyDown(sneak);
        ItemStack held = player.getMainHandItem();
        boolean blockGetsClick = !player.isSecondaryUseActive() || held.isEmpty()
                || held.doesSneakBypassUse(h.getLevel(), abs, player);
        if (blockGetsClick) {
            Vec3 hitVec = new Vec3(abs.getX() + px / 16.0, abs.getY() + py / 16.0, abs.getZ() + pz / 16.0);
            h.getLevel().getBlockState(abs).useItemOn(held, h.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(hitVec, face, abs, false));
        }
        player.setShiftKeyDown(false);
    }

    private static net.minecraft.world.entity.player.Player wrenchPlayer(GameTestHelper h) {
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Registration.WRENCH.get()));
        return player;
    }

    /** Sneak-clicking a pipe end with the wrench disconnects it from that block, and stays disconnected. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void sneakWrenchDisconnectsFromBlock(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        a.setItem(0, new ItemStack(Items.COBBLESTONE, 32));
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        var player = wrenchPlayer(h);

        // Top of the west end plate (x 0-2 px, plate reaches y=12 px).
        playerClick(h, player, new BlockPos(1, 1, 0), 1, 12, 8, Direction.UP, true);
        h.assertTrue(p.mode(PipeType.ITEM.ordinal(), Direction.WEST) == ConnectionMode.DISABLED, "end not disconnected");
        h.assertTrue(p.key().arm(PipeType.ITEM.ordinal(), Direction.WEST) == PipeKey.ARM_NONE, "arm still drawn to the chest");
        int before = count(b, Items.COBBLESTONE);
        h.runAfterDelay(60, () -> {
            h.assertTrue(count(b, Items.COBBLESTONE) == before, "items still pulled from a disconnected block");
            // Plain click on the core facing west reconnects it.
            playerClick(h, player, new BlockPos(1, 1, 0), 5, 8, 8, Direction.WEST, false);
            h.assertTrue(p.mode(PipeType.ITEM.ordinal(), Direction.WEST) == ConnectionMode.OUTPUT, "not reconnected");
            h.assertTrue(p.key().arm(PipeType.ITEM.ordinal(), Direction.WEST) == PipeKey.ARM_OUTPUT, "arm not back");
            h.succeed();
        });
    }

    /** A normal (non-sneak) wrench click on an end still flips Output / Input. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void wrenchClickTogglesEnd(GameTestHelper h) {
        chest(h, 0, 1, 0);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        var player = wrenchPlayer(h);
        playerClick(h, player, new BlockPos(1, 1, 0), 1, 12, 8, Direction.UP, false);
        h.assertTrue(p.mode(PipeType.ITEM.ordinal(), Direction.WEST) == ConnectionMode.INPUT, "end not set to Input");
        playerClick(h, player, new BlockPos(1, 1, 0), 1, 12, 8, Direction.UP, false);
        h.assertTrue(p.mode(PipeType.ITEM.ordinal(), Direction.WEST) == ConnectionMode.OUTPUT, "end not back to Output");
        h.succeed();
    }

    /** Sneak-clicking a strand's band on the core takes just that strand out and gives it back. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void sneakWrenchRemovesOneStrand(GameTestHelper h) {
        PipeBlockEntity p = pipe(h, 1, 1, 1, PipeType.ITEM, PipeType.FLUID);
        var player = wrenchPlayer(h);
        // Core top face is split along x: item band 5-8 px, fluid band 8-11 px.
        playerClick(h, player, new BlockPos(1, 1, 1), 6.5, 11, 8, Direction.UP, true);
        h.assertTrue(!p.has(PipeType.ITEM) && p.has(PipeType.FLUID), "wrong strand removed");
        h.assertTrue(player.getInventory().countItem(Registration.pipeItem(PipeType.ITEM)) == 1, "item pipe not given back");
        // Sneaking with the wrench must still reach the pipe (the bug this guards against).
        h.assertTrue(new ItemStack(Registration.WRENCH.get()).doesSneakBypassUse(h.getLevel(), h.absolutePos(new BlockPos(1, 1, 1)), player),
                "wrench does not pass sneak-clicks to pipes");
        h.assertTrue(!new ItemStack(Registration.WRENCH.get()).doesSneakBypassUse(h.getLevel(), h.absolutePos(new BlockPos(3, 1, 3)), player),
                "wrench should only bypass sneak on pipes");
        h.succeed();
    }

    /** Disconnecting the link between two pipes stops flow; reconnecting resumes it. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void wrenchDisconnectAndReconnect(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 3, 1, 0);
        a.setItem(0, new ItemStack(Items.STICK, 16));
        PipeBlockEntity p1 = pipe(h, 1, 1, 0, PipeType.ITEM);
        PipeBlockEntity p2 = pipe(h, 2, 1, 0, PipeType.ITEM);
        p1.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        p1.setMode(PipeType.ITEM.ordinal(), Direction.EAST, ConnectionMode.DISABLED);
        p2.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.DISABLED);
        h.runAfterDelay(60, () -> {
            h.assertTrue(count(b, Items.STICK) == 0, "items crossed a disconnected link");
            h.assertTrue(p1.key().arm(PipeType.ITEM.ordinal(), Direction.EAST) == PipeKey.ARM_NONE, "arm still drawn");
            p1.setMode(PipeType.ITEM.ordinal(), Direction.EAST, ConnectionMode.OUTPUT);
            p2.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.OUTPUT);
            h.succeedWhen(() -> h.assertTrue(count(b, Items.STICK) == 16, "after reconnect B has " + count(b, Items.STICK)));
        });
    }

    /** The wrench targets the exact strand band under the crosshair, on every face of every part of a 5-strand bundle. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void wrenchPicksTheRightStrand(GameTestHelper h) {
        PipeKey.Builder kb = new PipeKey.Builder().types(31);
        for (PipeType t : PipeType.VALUES) {
            kb.arm(t.ordinal(), Direction.NORTH, t.ordinal() % 2 == 0 ? PipeKey.ARM_INPUT : PipeKey.ARM_OUTPUT);
            kb.arm(t.ordinal(), Direction.EAST, PipeKey.ARM_LINK);
        }
        PipeKey key = kb.build();
        int checked = 0;
        for (PipeGeometry.Part part : PipeGeometry.layout(key).parts()) {
            for (Direction face : Direction.values()) {
                if (part.dir() != null && face.getAxis() == part.dir().getAxis()) {
                    continue; // part ends are not clickable surfaces
                }
                if (part.kind() == PipeGeometry.PartKind.CORE && (face == Direction.NORTH || face == Direction.EAST)) {
                    continue; // covered by arms
                }
                for (int i = 0; i < part.bands(); i++) {
                    float[][] b = part.band(face, i);
                    double[] c = {(b[0][0] + b[1][0]) / 2, (b[0][1] + b[1][1]) / 2, (b[0][2] + b[1][2]) / 2};
                    int a = face.getAxis().ordinal();
                    c[a] = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? b[1][a] : b[0][a];
                    PipeGeometry.Hit hit = PipeGeometry.pick(key, new Vec3(c[0], c[1], c[2]));
                    h.assertTrue(hit != null && hit.type() == part.types()[i] && hit.kind() == part.kind(),
                            "wrong pick on " + part.kind() + " " + part.dir() + " face " + face + " band " + i + ": " + hit);
                    checked++;
                }
            }
        }
        h.assertTrue(checked > 50, "only checked " + checked);
        h.succeed();
    }

    /** A lone pipe and a 5-strand bundle use exactly the same casing, so they line up at the block face. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void bundlesMatchSinglePipes(GameTestHelper h) {
        PipeKey single = new PipeKey.Builder().types(PipeType.ITEM.bit()).arm(PipeType.ITEM.ordinal(), Direction.EAST, PipeKey.ARM_LINK).build();
        PipeKey.Builder kb = new PipeKey.Builder().types(31);
        kb.arm(PipeType.ITEM.ordinal(), Direction.WEST, PipeKey.ARM_LINK);
        for (PipeType t : PipeType.VALUES) {
            kb.arm(t.ordinal(), Direction.NORTH, PipeKey.ARM_OUTPUT);
        }
        PipeKey bundle = kb.build();
        float[][] a = armBox(single, Direction.EAST);
        float[][] b = armBox(bundle, Direction.WEST);
        for (int i = 1; i < 3; i++) { // compare the cross-section (y, z)
            h.assertTrue(a[0][i] == b[0][i] && a[1][i] == b[1][i], "arm sizes differ on axis " + i);
        }
        h.succeed();
    }

    private static float[][] armBox(PipeKey key, Direction dir) {
        for (PipeGeometry.Part p : PipeGeometry.layout(key).parts()) {
            if (p.kind() == PipeGeometry.PartKind.ARM && p.dir() == dir) {
                return new float[][]{p.min(), p.max()};
            }
        }
        throw new IllegalStateException("no arm " + dir);
    }

    /**
     * Stress: a 32x32 grid of 1024 pipes forming one network, 16 source chests and 16 sink chests.
     * Fails if pipe logic averages more than 1 ms per tick.
     */
    @GameTest(template = "big", timeoutTicks = 1200, batch = "perf")
    public static void bigNetworkStaysCheap(GameTestHelper h) {
        Container[] sinks = new Container[16];
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 32; z++) {
                pipe(h, x + 1, 1, z + 1, PipeType.ITEM);
            }
        }
        for (int i = 0; i < 16; i++) {
            Container src = chest(h, 1 + i * 2, 2, 1);
            src.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
            PipeBlockEntity under = h.getBlockEntity(new BlockPos(1 + i * 2, 1, 1));
            under.setMode(PipeType.ITEM.ordinal(), Direction.UP, ConnectionMode.INPUT);
            sinks[i] = chest(h, 1 + i * 2, 2, 32);
        }
        NetworkManager manager = NetworkManager.get(h.getLevel());
        h.runAfterDelay(5, manager::resetProfile);
        h.succeedWhen(() -> {
            int total = 0;
            for (Container s : sinks) {
                total += count(s, Items.COBBLESTONE);
            }
            h.assertTrue(total == 16 * 64, "delivered " + total);
            long avg = manager.averageTickNanos();
            GrimPipes.LOGGER.info("[perf] 1024-pipe network, 32 ends: average {} us per tick (all networks in level)", avg / 1000.0);
            h.assertTrue(avg < 1_000_000, "pipe logic too slow: " + avg / 1000 + " us/tick");
        });
    }

    // ---- 1.4.0 ----

    /** Input pipe at (1,1,1) pulling chest (0,1,1); a pipe line to x=5; a near chest at (2,1,2) and a far one at (5,1,2). */
    private static Container[] nearFarSetup(GameTestHelper h, com.xtri6.grimpipes.pipe.Distribution dist, int sticks) {
        Container a = chest(h, 0, 1, 1);
        Container near = chest(h, 2, 1, 2);
        Container far = chest(h, 5, 1, 2);
        a.setItem(0, new ItemStack(Items.STICK, sticks));
        PipeBlockEntity in = pipe(h, 1, 1, 1, PipeType.ITEM);
        for (int x = 2; x <= 5; x++) {
            pipe(h, x, 1, 1, PipeType.ITEM);
        }
        in.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        in.endConfig(PipeType.ITEM.ordinal(), Direction.WEST).setDistribution(dist);
        return new Container[]{a, near, far};
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void nearestFirstFillsClosest(GameTestHelper h) {
        Container[] c = nearFarSetup(h, com.xtri6.grimpipes.pipe.Distribution.NEAREST, 32);
        h.succeedWhen(() -> {
            h.assertTrue(count(c[1], Items.STICK) == 32, "near chest has " + count(c[1], Items.STICK));
            h.assertTrue(count(c[2], Items.STICK) == 0, "far chest got " + count(c[2], Items.STICK));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void randomReachesEveryOutput(GameTestHelper h) {
        Container[] c = nearFarSetup(h, com.xtri6.grimpipes.pipe.Distribution.RANDOM, 64);
        h.succeedWhen(() -> {
            int near = count(c[1], Items.STICK);
            int far = count(c[2], Items.STICK);
            h.assertTrue(near + far == 64, "moved " + (near + far));
            h.assertTrue(near > 0 && far > 0, "random never picked one side: " + near + " / " + far);
        });
    }

    private static ItemStack tagFilter(String rules) {
        ItemStack f = new ItemStack(Registration.TAG_FILTER.get());
        com.xtri6.grimpipes.item.TagFilterItem.setPatterns(f, rules);
        return f;
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void tagFilterPullsByTag(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        a.setItem(0, new ItemStack(Items.IRON_INGOT, 16));
        a.setItem(1, new ItemStack(Items.COBBLESTONE, 16));
        a.setItem(2, new ItemStack(Items.GOLD_INGOT, 8));
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        EndConfig cfg = p.endConfig(PipeType.ITEM.ordinal(), Direction.WEST);
        cfg.setMode(FilterMode.WHITELIST);
        cfg.filter.setStackInSlot(0, tagFilter("#c:ingots"));
        h.succeedWhen(() -> {
            h.assertTrue(count(b, Items.IRON_INGOT) == 16 && count(b, Items.GOLD_INGOT) == 8, "ingots not all moved");
            h.assertTrue(count(b, Items.COBBLESTONE) == 0, "cobblestone got through a #c:ingots whitelist");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void tagFilterGlobAndMod(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        a.setItem(0, new ItemStack(Items.OAK_LOG, 8));
        a.setItem(1, new ItemStack(Items.BIRCH_LOG, 8));
        a.setItem(2, new ItemStack(Items.STICK, 8));
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        EndConfig cfg = p.endConfig(PipeType.ITEM.ordinal(), Direction.WEST);
        cfg.setMode(FilterMode.BLACKLIST);
        cfg.filter.setStackInSlot(0, tagFilter("*_log"));
        // Rule parsing on its own: a mod rule and a fluid tag.
        h.assertTrue(com.xtri6.grimpipes.item.TagFilterItem.matches(tagFilter("@minecraft"), new ItemStack(Items.DIRT)), "@minecraft");
        h.assertTrue(!com.xtri6.grimpipes.item.TagFilterItem.matches(tagFilter("@mekanism"), new ItemStack(Items.DIRT)), "@mekanism");
        h.assertTrue(com.xtri6.grimpipes.item.TagFilterItem.matches(tagFilter("#minecraft:water"),
                new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 100)), "#minecraft:water fluid");
        h.succeedWhen(() -> {
            h.assertTrue(count(b, Items.STICK) == 8, "sticks not moved");
            h.assertTrue(count(b, Items.OAK_LOG) == 0 && count(b, Items.BIRCH_LOG) == 0, "logs got past a *_log blacklist");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void exactMatchChecksComponents(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        ItemStack worn = new ItemStack(Items.DIAMOND_SWORD);
        worn.setDamageValue(100);
        a.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        a.setItem(1, worn);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        EndConfig cfg = p.endConfig(PipeType.ITEM.ordinal(), Direction.WEST);
        cfg.setMode(FilterMode.WHITELIST);
        cfg.filter.setStackInSlot(0, new ItemStack(Items.DIAMOND_SWORD));
        cfg.setMatchComponents(true);
        h.runAfterDelay(60, () -> {
            h.assertTrue(count(b, Items.DIAMOND_SWORD) == 1, "B has " + count(b, Items.DIAMOND_SWORD) + " swords");
            h.assertTrue(!b.getItem(0).isDamaged(), "the worn sword moved");
            cfg.setMatchComponents(false);
            h.succeedWhen(() -> h.assertTrue(count(b, Items.DIAMOND_SWORD) == 2, "worn sword not moved with exact match off"));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void imprintCopiesAndPastes(GameTestHelper h) {
        chest(h, 0, 1, 0);
        chest(h, 0, 1, 2);
        PipeBlockEntity from = pipe(h, 1, 1, 0, PipeType.ITEM);
        PipeBlockEntity to = pipe(h, 1, 1, 2, PipeType.ITEM);
        int t = PipeType.ITEM.ordinal();
        from.setMode(t, Direction.WEST, ConnectionMode.INPUT);
        card(from, PipeType.ITEM, Direction.WEST, PipeTier.RESTLESS);
        filter(from, PipeType.ITEM, Direction.WEST, FilterMode.WHITELIST, Items.STICK, Items.DIAMOND);
        from.endConfig(t, Direction.WEST).setRedstone(com.xtri6.grimpipes.pipe.RedstoneMode.HIGH);
        from.endConfig(t, Direction.WEST).setDistribution(com.xtri6.grimpipes.pipe.Distribution.NEAREST);

        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        ItemStack imprint = new ItemStack(Registration.IMPRINT.get());
        player.setShiftKeyDown(true);
        com.xtri6.grimpipes.item.ImprintItem.use(imprint, from,
                new PipeGeometry.Hit(PipeGeometry.PartKind.TIP, Direction.WEST, t, PipeKey.ARM_INPUT), player);
        player.setShiftKeyDown(false);
        com.xtri6.grimpipes.item.ImprintItem.use(imprint, to,
                new PipeGeometry.Hit(PipeGeometry.PartKind.TIP, Direction.WEST, t, PipeKey.ARM_OUTPUT), player);

        EndConfig pasted = to.endConfig(t, Direction.WEST);
        h.assertTrue(to.mode(t, Direction.WEST) == ConnectionMode.INPUT, "mode not pasted");
        h.assertTrue(pasted.mode() == FilterMode.WHITELIST, "filter mode not pasted");
        h.assertTrue(pasted.filter.getStackInSlot(1).is(Items.DIAMOND), "filter not pasted");
        h.assertTrue(pasted.redstone() == com.xtri6.grimpipes.pipe.RedstoneMode.HIGH, "redstone not pasted");
        h.assertTrue(pasted.distribution() == com.xtri6.grimpipes.pipe.Distribution.NEAREST, "distribution not pasted");
        h.assertTrue(pasted.tier() == PipeTier.HOLLOW, "speed card was copied");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void soulLinkJoinsNetworks(GameTestHelper h) {
        Container a = chest(h, 0, 1, 1);
        Container b = chest(h, 6, 1, 1);
        a.setItem(0, new ItemStack(Items.STICK, 32));
        PipeBlockEntity left = pipe(h, 1, 1, 1, PipeType.ITEM);
        PipeBlockEntity right = pipe(h, 5, 1, 1, PipeType.ITEM);
        left.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(left, PipeType.ITEM, Direction.WEST, PipeTier.RESTLESS);

        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        ItemStack link = new ItemStack(Registration.SOUL_LINK.get());
        h.runAfterDelay(20, () -> {
            h.assertTrue(count(b, Items.STICK) == 0, "moved before linking");
            com.xtri6.grimpipes.item.SoulLinkItem.use(link, left, player);
            com.xtri6.grimpipes.item.SoulLinkItem.use(link, right, player);
            h.assertTrue(h.absolutePos(new BlockPos(5, 1, 1)).equals(left.soulLink()), "left not linked");
            h.succeedWhen(() -> h.assertTrue(count(b, Items.STICK) == 32, "B has " + count(b, Items.STICK)));
        });
    }

    /** A click through Minecraft's real rules, including the RightClickBlock event and the sneak rule. */
    private static void realClick(GameTestHelper h, net.minecraft.world.entity.player.Player player, BlockPos rel, Direction face, boolean sneak) {
        BlockPos abs = h.absolutePos(rel);
        player.setShiftKeyDown(sneak);
        var hit = new net.minecraft.world.phys.BlockHitResult(abs.getCenter().relative(face, 0.5), face, abs, false);
        var event = net.neoforged.neoforge.common.CommonHooks.onRightClickBlock(player, net.minecraft.world.InteractionHand.MAIN_HAND, abs, hit);
        ItemStack held = player.getMainHandItem();
        boolean skip = player.isSecondaryUseActive() && !held.isEmpty() && !held.doesSneakBypassUse(h.getLevel(), abs, player);
        if (!event.isCanceled() && (event.getUseBlock().isTrue() || (event.getUseBlock().isDefault() && !skip))) {
            h.getLevel().getBlockState(abs).useItemOn(held, h.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        }
        player.setShiftKeyDown(false);
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void facadeHidesPipeAndKeepsWorking(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 3, 1, 0);
        a.setItem(0, new ItemStack(Items.STICK, 16));
        PipeBlockEntity p1 = pipe(h, 1, 1, 0, PipeType.ITEM);
        PipeBlockEntity p2 = pipe(h, 2, 1, 0, PipeType.ITEM);
        p1.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);

        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.STONE_BRICKS, 3));
        realClick(h, player, new BlockPos(2, 1, 0), Direction.UP, true);
        h.assertTrue(p2.facade() != null && p2.facade().is(Blocks.STONE_BRICKS), "facade not applied");
        h.assertTrue(player.getMainHandItem().getCount() == 2, "facade block not used up");
        h.assertTrue(PipeGeometry.shape(p2.key()) == net.minecraft.world.phys.shapes.Shapes.block(), "hidden pipe is not a full block");
        // A normal click with a block still places blocks as usual (not a facade).
        realClick(h, player, new BlockPos(1, 1, 0), Direction.UP, false);
        h.assertTrue(p1.facade() == null, "a plain click turned a pipe into a facade");

        h.succeedWhen(() -> {
            h.assertTrue(count(b, Items.STICK) == 16, "items stopped flowing through the hidden pipe");
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Registration.WRENCH.get()));
            realClick(h, player, new BlockPos(2, 1, 0), Direction.UP, false);
            h.assertTrue(p2.facade() == null, "wrench did not remove the facade");
            h.assertTrue(player.getInventory().countItem(Items.STONE_BRICKS) >= 1, "facade block not given back");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void flowAnimationFollowsActivity(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        chest(h, 3, 1, 0);
        a.setItem(0, new ItemStack(Items.STICK, 64));
        PipeBlockEntity p1 = pipe(h, 1, 1, 0, PipeType.ITEM);
        PipeBlockEntity p2 = pipe(h, 2, 1, 0, PipeType.ITEM);
        p1.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        int t = PipeType.ITEM.ordinal();
        h.runAfterDelay(30, () -> {
            h.assertTrue(p1.key().flowing(t) && p2.key().flowing(t), "no flow while moving");
            // Stop it: the source is emptied, so the line goes idle and the animation must switch off.
            a.clearContent();
            h.succeedWhen(() -> h.assertTrue(!p1.key().flowing(t) && !p2.key().flowing(t), "still flowing while idle"));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void overviewToggleSwitchesEnd(GameTestHelper h) {
        chest(h, 0, 1, 0);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM, PipeType.FLUID);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        com.xtri6.grimpipes.block.PipeBlock.toggleEnd(p, player, PipeType.ITEM.ordinal(), Direction.WEST);
        h.assertTrue(p.mode(PipeType.ITEM.ordinal(), Direction.WEST) == ConnectionMode.INPUT, "not switched to Input");
        h.assertTrue(p.mode(PipeType.FLUID.ordinal(), Direction.WEST) == ConnectionMode.OUTPUT, "the other strand changed");
        // Links and empty sides are left alone.
        com.xtri6.grimpipes.block.PipeBlock.toggleEnd(p, player, PipeType.ITEM.ordinal(), Direction.UP);
        h.assertTrue(p.mode(PipeType.ITEM.ordinal(), Direction.UP) == ConnectionMode.OUTPUT, "an empty side was changed");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void syncedRatesOverrideLocalConfig(GameTestHelper h) {
        int[] rates = com.xtri6.grimpipes.pipe.SyncedRates.fromConfig();
        int before = PipeTier.HOLLOW.itemsPerOperation();
        rates[0] = before + 3;
        com.xtri6.grimpipes.pipe.SyncedRates.apply(rates);
        int synced = PipeTier.HOLLOW.itemsPerOperation();
        com.xtri6.grimpipes.pipe.SyncedRates.clear();
        h.assertTrue(synced == before + 3, "synced speed not used: " + synced);
        h.assertTrue(PipeTier.HOLLOW.itemsPerOperation() == before, "config not restored");
        h.succeed();
    }

    // ---- 1.5.0 ----

    private static void paint(GameTestHelper h, int x, int y, int z, net.minecraft.world.item.DyeColor color) {
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                new ItemStack(net.minecraft.world.item.DyeItem.byColor(color)));
        playerClick(h, player, new BlockPos(x, y, z), 8, 16, 8, Direction.UP, false);
    }

    /** A red pipe next to a blue pipe: they don't join, so nothing reaches the far chest. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void differentPaintsStayApart(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 4, 1, 0);
        a.setItem(0, new ItemStack(Items.STICK, 16));
        PipeBlockEntity p1 = pipe(h, 1, 1, 0, PipeType.ITEM);
        PipeBlockEntity p2 = pipe(h, 2, 1, 0, PipeType.ITEM);
        pipe(h, 3, 1, 0, PipeType.ITEM);
        p1.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        paint(h, 1, 1, 0, net.minecraft.world.item.DyeColor.RED);
        paint(h, 2, 1, 0, net.minecraft.world.item.DyeColor.BLUE);
        h.runAfterDelay(60, () -> {
            h.assertTrue(p1.paint() == net.minecraft.world.item.DyeColor.RED.getId() + 1, "red paint not applied");
            h.assertTrue(p1.key().arm(PipeType.ITEM.ordinal(), Direction.EAST) == PipeKey.ARM_NONE, "red joined blue");
            h.assertTrue(p2.key().arm(PipeType.ITEM.ordinal(), Direction.WEST) == PipeKey.ARM_NONE, "blue joined red");
            h.assertTrue(count(b, Items.STICK) == 0, "items crossed colors: " + count(b, Items.STICK));
            h.assertTrue(count(a, Items.STICK) == 16, "items left the source with nowhere to go");
            h.succeed();
        });
    }

    /** Red joins unpainted joins red; clicking with the same dye again removes the paint. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void samePaintAndUnpaintedJoin(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 4, 1, 0);
        a.setItem(0, new ItemStack(Items.STICK, 16));
        PipeBlockEntity p1 = pipe(h, 1, 1, 0, PipeType.ITEM);
        pipe(h, 2, 1, 0, PipeType.ITEM);
        PipeBlockEntity p3 = pipe(h, 3, 1, 0, PipeType.ITEM);
        p1.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        paint(h, 1, 1, 0, net.minecraft.world.item.DyeColor.RED);
        paint(h, 3, 1, 0, net.minecraft.world.item.DyeColor.RED);
        paint(h, 3, 1, 0, net.minecraft.world.item.DyeColor.LIME);
        paint(h, 3, 1, 0, net.minecraft.world.item.DyeColor.LIME); // same dye again: unpainted
        h.succeedWhen(() -> {
            h.assertTrue(p3.paint() == 0, "second click with the same dye should clear the paint");
            h.assertTrue(count(b, Items.STICK) == 16, "B has " + count(b, Items.STICK));
        });
    }

    /** An Output end with a stock limit of 10 keeps exactly 10 in its chest and leaves the rest. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void stockLimitKeepsCount(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 3, 1, 0);
        a.setItem(0, new ItemStack(Items.STICK, 64));
        a.setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        PipeBlockEntity p1 = pipe(h, 1, 1, 0, PipeType.ITEM);
        PipeBlockEntity p2 = pipe(h, 2, 1, 0, PipeType.ITEM);
        p1.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(p1, PipeType.ITEM, Direction.WEST, PipeTier.SOULFORGED);
        p2.endConfig(PipeType.ITEM.ordinal(), Direction.EAST).setStock(10);
        h.runAfterDelay(100, () -> {
            h.assertTrue(count(b, Items.STICK) == 10, "B has " + count(b, Items.STICK) + " sticks");
            h.assertTrue(count(b, Items.COBBLESTONE) == 10, "B has " + count(b, Items.COBBLESTONE) + " cobblestone");
            h.assertTrue(count(a, Items.STICK) == 54, "A has " + count(a, Items.STICK) + " sticks");
            h.succeed();
        });
    }

    /** Overflow: a stocked chest with priority takes 10, everything else goes on to the next chest. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void stockLimitOverflowsToNext(GameTestHelper h) {
        Container a = chest(h, 0, 1, 1);
        Container stocked = chest(h, 2, 1, 0);
        Container rest = chest(h, 3, 1, 1);
        a.setItem(0, new ItemStack(Items.STICK, 40));
        PipeBlockEntity p1 = pipe(h, 1, 1, 1, PipeType.ITEM);
        PipeBlockEntity p2 = pipe(h, 2, 1, 1, PipeType.ITEM);
        p1.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        EndConfig keep = p2.endConfig(PipeType.ITEM.ordinal(), Direction.NORTH);
        keep.setStock(10);
        keep.setPriority(5);
        h.succeedWhen(() -> {
            h.assertTrue(count(stocked, Items.STICK) == 10, "stocked chest has " + count(stocked, Items.STICK));
            h.assertTrue(count(rest, Items.STICK) == 30, "overflow chest has " + count(rest, Items.STICK));
        });
    }

    /** Fluids: a stock limit of 2 keeps 2 buckets in the tank. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void fluidStockLimit(GameTestHelper h) {
        h.setBlock(0, 1, 0, Blocks.GOLD_BLOCK);
        h.setBlock(3, 1, 0, Blocks.LAPIS_BLOCK);
        PipeBlockEntity p1 = pipe(h, 1, 1, 0, PipeType.FLUID);
        PipeBlockEntity p2 = pipe(h, 2, 1, 0, PipeType.FLUID);
        p1.setMode(PipeType.FLUID.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        p2.endConfig(PipeType.FLUID.ordinal(), Direction.EAST).setStock(2);
        BlockPos sink = h.absolutePos(new BlockPos(3, 1, 0));
        h.runAfterDelay(120, () -> {
            int stored = TestCaps.FLUID.containsKey(sink) ? TestCaps.FLUID.get(sink).getFluidAmount() : 0;
            h.assertTrue(stored == 2000, "sink has " + stored + " mB");
            h.succeed();
        });
    }

    /** Paint survives a save and reload, and the imprint copies the stock limit. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void paintAndStockAreSaved(GameTestHelper h) {
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setPaint(5);
        h.setBlock(0, 1, 0, Blocks.CHEST);
        p.refreshConnections();
        p.endConfig(PipeType.ITEM.ordinal(), Direction.WEST).setStock(42);
        var tag = p.saveWithFullMetadata(h.getLevel().registryAccess());
        PipeBlockEntity copy = pipe(h, 3, 1, 0, PipeType.ITEM);
        copy.loadWithComponents(tag, h.getLevel().registryAccess());
        h.assertTrue(copy.paint() == 5, "paint lost: " + copy.paint());
        h.assertTrue(copy.endConfig(PipeType.ITEM.ordinal(), Direction.WEST).stock() == 42, "stock lost");
        h.succeed();
    }

    /** Breaking one end of a Soul Link clears the other end too. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void breakingLinkedPipeClearsPartner(GameTestHelper h) {
        PipeBlockEntity a = pipe(h, 1, 1, 0, PipeType.ITEM);
        PipeBlockEntity b = pipe(h, 5, 1, 0, PipeType.ITEM);
        a.setSoulLink(b.getBlockPos());
        b.setSoulLink(a.getBlockPos());
        h.setBlock(5, 1, 0, Blocks.AIR);
        h.assertTrue(a.soulLink() == null, "the surviving pipe still points at the broken one");
        h.succeed();
    }

    /** Energy and chemical Output ends have no stock limit (it only counts items and fluids). */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void stockButtonsOnlyForItemsAndFluids(GameTestHelper h) {
        h.setBlock(0, 1, 0, Blocks.IRON_BLOCK);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ENERGY);
        p.refreshConnections();
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var menu = new com.xtri6.grimpipes.menu.EndMenu(1, player.getInventory(), p, PipeType.ENERGY, Direction.WEST);
        h.assertFalse(menu.clickMenuButton(player, com.xtri6.grimpipes.menu.EndMenu.BTN_STOCK_UP), "energy output took a stock limit");
        h.succeed();
    }

    // ---- 1.6.0 ----

    private static com.xtri6.grimpipes.network.LineReport.Status status(PipeBlockEntity be, PipeType type, Direction side) {
        var net = NetworkManager.get((net.minecraft.server.level.ServerLevel) be.getLevel()).networkAt(be.getBlockPos(), type.ordinal());
        if (net == null) {
            return null;
        }
        for (var e : com.xtri6.grimpipes.network.LineReport.of(net)) {
            if (e.end().pipe() == be && e.end().side() == side) {
                return e.status();
            }
        }
        return null;
    }

    private static void expect(GameTestHelper h, PipeBlockEntity be, Direction side, com.xtri6.grimpipes.network.LineReport.Status want) {
        var got = status(be, PipeType.ITEM, side);
        h.assertTrue(got == want, "status is " + got + ", expected " + want);
    }

    /** Leaves exactly the reserve, counted over several stacks, and only for each item on its own. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void reserveStaysInSource(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        a.setItem(0, new ItemStack(Items.COAL, 30));
        a.setItem(3, new ItemStack(Items.COAL, 30));
        a.setItem(4, new ItemStack(Items.STICK, 10));
        a.setItem(5, new ItemStack(Items.DIRT, 64));
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(p, PipeType.ITEM, Direction.WEST, PipeTier.SOULFORGED);
        p.endConfig(PipeType.ITEM.ordinal(), Direction.WEST).setReserve(16);
        h.runAfterDelay(100, () -> {
            h.assertTrue(count(a, Items.COAL) == 16, "coal left " + count(a, Items.COAL));
            h.assertTrue(count(b, Items.COAL) == 44, "coal moved " + count(b, Items.COAL));
            h.assertTrue(count(a, Items.STICK) == 10, "sticks were below the reserve but moved");
            h.assertTrue(count(a, Items.DIRT) == 16 && count(b, Items.DIRT) == 48, "dirt split wrong");
            expect(h, p, Direction.WEST, com.xtri6.grimpipes.network.LineReport.Status.RESERVED);
            var tag = p.saveWithoutMetadata(h.getLevel().registryAccess());
            PipeBlockEntity copy = new PipeBlockEntity(p.getBlockPos(), p.getBlockState());
            copy.loadWithComponents(tag, h.getLevel().registryAccess());
            h.assertTrue(copy.endConfig(PipeType.ITEM.ordinal(), Direction.WEST).reserve() == 16, "reserve not saved");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void lineReportExplainsWhy(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        int t = PipeType.ITEM.ordinal();
        p.setMode(t, Direction.WEST, ConnectionMode.INPUT);
        EndConfig in = p.endConfig(t, Direction.WEST);
        EndConfig out = p.endConfig(t, Direction.EAST);
        h.runAfterDelay(5, () -> {
            expect(h, p, Direction.WEST, com.xtri6.grimpipes.network.LineReport.Status.EMPTY);
            expect(h, p, Direction.EAST, com.xtri6.grimpipes.network.LineReport.Status.IDLE);
            in.setRedstone(com.xtri6.grimpipes.pipe.RedstoneMode.HIGH);
            expect(h, p, Direction.WEST, com.xtri6.grimpipes.network.LineReport.Status.REDSTONE);
            a.setItem(0, new ItemStack(Items.STICK, 64)); // held by redstone, so nothing races the checks below
            in.setRedstone(com.xtri6.grimpipes.pipe.RedstoneMode.ALWAYS);
            expect(h, p, Direction.WEST, com.xtri6.grimpipes.network.LineReport.Status.READY);
            filter(p, PipeType.ITEM, Direction.WEST, FilterMode.BLACKLIST, Items.STICK);
            expect(h, p, Direction.WEST, com.xtri6.grimpipes.network.LineReport.Status.FILTERED);
            in.filter.setStackInSlot(0, ItemStack.EMPTY);
            filter(p, PipeType.ITEM, Direction.EAST, FilterMode.WHITELIST, Items.DIAMOND);
            expect(h, p, Direction.WEST, com.xtri6.grimpipes.network.LineReport.Status.REFUSED);
            out.setMode(FilterMode.BLACKLIST);
            b.setItem(0, new ItemStack(Items.STICK, 8));
            out.setStock(8);
            expect(h, p, Direction.WEST, com.xtri6.grimpipes.network.LineReport.Status.STOCKED);
            expect(h, p, Direction.EAST, com.xtri6.grimpipes.network.LineReport.Status.STOCKED);
            out.setStock(0);
            for (int i = 0; i < b.getContainerSize(); i++) {
                b.setItem(i, new ItemStack(Items.DIRT, 64));
            }
            expect(h, p, Direction.WEST, com.xtri6.grimpipes.network.LineReport.Status.FULL);
            expect(h, p, Direction.EAST, com.xtri6.grimpipes.network.LineReport.Status.FULL);
            h.assertTrue(count(a, Items.STICK) == 64, "looking at the line moved something");
            b.clearContent();
        });
        h.runAfterDelay(50, () -> {
            expect(h, p, Direction.WEST, com.xtri6.grimpipes.network.LineReport.Status.MOVING);
            var info = com.xtri6.grimpipes.packet.Packets.lineInfo(p, t);
            h.assertTrue(info.pipes() == 1 && info.totalEnds() == 2 && !info.cutOff(), "wrong totals: " + info);
            h.assertTrue(info.ends().get(0).input() && info.ends().get(0).rates()[0] == 8, "rate " + info.ends().get(0).rates()[0]);
            h.assertTrue(info.ends().get(1).rates()[0] == 8, "output rate " + info.ends().get(1).rates()[0]);
            var buf = io.netty.buffer.Unpooled.buffer();
            com.xtri6.grimpipes.packet.Packets.LineInfo.CODEC.encode(buf, info);
            var back = com.xtri6.grimpipes.packet.Packets.LineInfo.CODEC.decode(buf);
            h.assertTrue(back.ends().size() == 2 && back.ends().get(1).rates()[0] == 8 && buf.readableBytes() == 0, "packet mangled");
            h.succeed();
        });
    }

    private static final BlockPos NETHER = new BlockPos(4008, 200, 4008);

    /** Overworld chest -> Abyssal Soul Link -> Nether chest at different coordinates, then breaking it frees both ends. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void abyssalLinkCrossesDimensions(GameTestHelper h) {
        var nether = h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        h.assertTrue(nether != null, "no nether");
        nether.setChunkForced(NETHER.getX() >> 4, NETHER.getZ() >> 4, true);
        nether.getChunk(NETHER);
        Container a = chest(h, 0, 1, 0);
        a.setItem(0, new ItemStack(Items.QUARTZ, 48));
        PipeBlockEntity here = pipe(h, 1, 1, 0, PipeType.ITEM);
        here.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        nether.setBlockAndUpdate(NETHER, Registration.PIPE.get().defaultBlockState());
        nether.setBlockAndUpdate(NETHER.east(), Blocks.CHEST.defaultBlockState());
        PipeBlockEntity there = (PipeBlockEntity) nether.getBlockEntity(NETHER);
        there.addType(PipeType.ITEM);
        Container far = (Container) nether.getBlockEntity(NETHER.east());
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        ItemStack plain = new ItemStack(Registration.SOUL_LINK.get());
        com.xtri6.grimpipes.item.SoulLinkItem.use(plain, here, player);
        com.xtri6.grimpipes.item.SoulLinkItem.use(plain, there, player);
        h.assertTrue(here.link() == null, "a normal Soul Link crossed dimensions");
        ItemStack link = new ItemStack(Registration.ABYSSAL_LINK.get());
        com.xtri6.grimpipes.item.SoulLinkItem.use(link, here, player);
        com.xtri6.grimpipes.item.SoulLinkItem.use(link, there, player);
        h.assertTrue(here.link() != null && here.link().pos().equals(NETHER) && here.soulLink() == null, "not linked");
        var tag = here.saveWithoutMetadata(h.getLevel().registryAccess());
        h.assertTrue(tag.getString("SoulLinkDim").equals("minecraft:the_nether"), "dimension not saved");
        h.runAfterDelay(150, () -> {
            h.assertTrue(count(far, Items.QUARTZ) == 48, "nether chest has " + count(far, Items.QUARTZ));
            var info = com.xtri6.grimpipes.packet.Packets.lineInfo(here, PipeType.ITEM.ordinal());
            h.assertTrue(info.pipes() == 2 && info.ends().size() == 2 && !info.cutOff(), "line info misses the other side: " + info);
            // A rebuild on the far side is picked up by itself.
            nether.setBlockAndUpdate(NETHER.above(), Blocks.CHEST.defaultBlockState());
            there.refreshConnections();
            there.endConfig(PipeType.ITEM.ordinal(), Direction.UP).setPriority(5);
            a.setItem(0, new ItemStack(Items.BLAZE_ROD, 8));
        });
        h.runAfterDelay(300, () -> {
            h.assertTrue(count((Container) nether.getBlockEntity(NETHER.above()), Items.BLAZE_ROD) == 8, "priority change across the link ignored");
            nether.removeBlock(NETHER, false);
            h.assertTrue(here.link() == null, "breaking the far pipe left the link");
            a.setItem(0, new ItemStack(Items.BLAZE_ROD, 8));
        });
        h.runAfterDelay(360, () -> {
            h.assertTrue(count(a, Items.BLAZE_ROD) == 8, "items left through a broken link");
            nether.removeBlock(NETHER.east(), false);
            nether.removeBlock(NETHER.above(), false);
            nether.setChunkForced(NETHER.getX() >> 4, NETHER.getZ() >> 4, false);
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void spoolLaysPipesFromInventory(GameTestHelper h) {
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.getInventory().add(new ItemStack(Registration.pipeItem(PipeType.FLUID), 10));
        var path = com.xtri6.grimpipes.item.SpoolItem.path(h.absolutePos(new BlockPos(0, 1, 0)), h.absolutePos(new BlockPos(5, 1, 2)));
        h.assertTrue(path.size() == 8, "path has " + path.size());
        h.setBlock(new BlockPos(3, 1, 0), Blocks.STONE);
        boolean overStone = path.contains(h.absolutePos(new BlockPos(3, 1, 0)));
        int blocked = com.xtri6.grimpipes.item.SpoolItem.lay(h.getLevel(), player, path, PipeType.FLUID);
        h.assertTrue(!overStone || blocked == -1, "laid pipes through stone");
        h.setBlock(new BlockPos(3, 1, 0), Blocks.AIR);
        int laid = overStone ? com.xtri6.grimpipes.item.SpoolItem.lay(h.getLevel(), player, path, PipeType.FLUID) : blocked;
        h.assertTrue(laid == 8, "laid " + laid);
        h.assertTrue(com.xtri6.grimpipes.item.SpoolItem.carried(player, PipeType.FLUID) == 2, "wrong number of pipes used");
        h.assertTrue(com.xtri6.grimpipes.item.SpoolItem.lay(h.getLevel(), player, path, PipeType.ITEM) == -1, "laid pipes the player doesn't have");
        h.runAfterDelay(5, () -> {
            PipeBlockEntity be = (PipeBlockEntity) h.getLevel().getBlockEntity(path.get(0));
            var net = NetworkManager.get(h.getLevel()).networkAt(path.get(0), PipeType.FLUID.ordinal());
            h.assertTrue(net != null && net.members().size() == 8, "line isn't one network");
            h.assertTrue(player.getUUID().equals(be.owner()), "owner not set");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void spoolSwapKeepsSettings(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 4, 1, 0);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        pipe(h, 2, 1, 0, PipeType.ITEM, PipeType.FLUID);
        pipe(h, 3, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(p, PipeType.ITEM, Direction.WEST, PipeTier.WRAITHBOUND);
        filter(p, PipeType.ITEM, Direction.WEST, FilterMode.WHITELIST, Items.APPLE);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.getInventory().add(new ItemStack(Registration.pipeItem(PipeType.OMNI), 2));
        h.assertTrue(com.xtri6.grimpipes.item.SpoolItem.swap(p, new PipeGeometry.Hit(PipeGeometry.PartKind.CORE, null, PipeType.ITEM.ordinal(), 0), player) == 0,
                "swapped without enough pipes");
        player.getInventory().add(new ItemStack(Registration.pipeItem(PipeType.OMNI), 2));
        int n = com.xtri6.grimpipes.item.SpoolItem.swap(p, new PipeGeometry.Hit(PipeGeometry.PartKind.CORE, null, PipeType.ITEM.ordinal(), 0), player);
        h.assertTrue(n == 3, "swapped " + n);
        int o = PipeType.OMNI.ordinal();
        h.assertTrue(p.has(PipeType.OMNI) && !p.has(PipeType.ITEM) && p.mode(o, Direction.WEST) == ConnectionMode.INPUT, "mode lost");
        h.assertTrue(p.endTier(o, Direction.WEST) == PipeTier.WRAITHBOUND, "card lost");
        h.assertTrue(p.endConfig(o, Direction.WEST).mode() == FilterMode.WHITELIST, "filter lost");
        h.assertTrue(com.xtri6.grimpipes.item.SpoolItem.carried(player, PipeType.OMNI) == 1
                && com.xtri6.grimpipes.item.SpoolItem.carried(player, PipeType.ITEM) == 3, "pipes not traded one for one");
        a.setItem(0, new ItemStack(Items.APPLE, 20));
        a.setItem(1, new ItemStack(Items.DIRT, 20));
        h.succeedWhen(() -> h.assertTrue(count(b, Items.APPLE) == 20 && count(b, Items.DIRT) == 0, "swapped line doesn't work"));
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void sneakDyePaintsWholeLine(GameTestHelper h) {
        for (int x = 0; x < 5; x++) {
            pipe(h, x, 1, 0, PipeType.ITEM);
        }
        pipe(h, 5, 1, 0, PipeType.ITEM).setPaint(3); // already another color: joined to the unpainted ones, but not part of the line
        PipeBlockEntity apart = pipe(h, 0, 1, 3, PipeType.ITEM);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.RED_DYE));
        realClick(h, player, new BlockPos(2, 1, 0), Direction.UP, true);
        int red = net.minecraft.world.item.DyeColor.RED.getId() + 1;
        for (int x = 0; x < 5; x++) {
            PipeBlockEntity be = h.getBlockEntity(new BlockPos(x, 1, 0));
            h.assertTrue(be.paint() == red, "pipe " + x + " has paint " + be.paint());
        }
        h.assertTrue(((PipeBlockEntity) h.getBlockEntity(new BlockPos(5, 1, 0))).paint() == 3, "repainted a pipe of another color");
        h.assertTrue(apart.paint() == 0, "painted a separate line");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void savedFiltersSurviveSharing(GameTestHelper h) {
        var reg = h.getLevel().registryAccess();
        ItemStack worn = new ItemStack(Items.DIAMOND_SWORD);
        worn.setDamageValue(7);
        ItemStack named = new ItemStack(Items.STICK);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("a } \"quote\""));
        var f = new com.xtri6.grimpipes.block.SavedFilter("My \"ores\" } 矿", FilterMode.VOID, true,
                java.util.List.of(new ItemStack(Items.DIAMOND), tagFilter("#c:ingots @mekanism"), worn, named));
        String text = f.toText(reg);
        var back = com.xtri6.grimpipes.block.SavedFilter.fromText("look at this: ```" + text + "``` nice", reg);
        h.assertTrue(back != null && back.name().equals(f.name()) && back.mode() == FilterMode.VOID && back.exact(), "lost settings: " + text);
        h.assertTrue(back.items().size() == 4, "lost items: " + text);
        for (int i = 0; i < 4; i++) {
            h.assertTrue(ItemStack.isSameItemSameComponents(back.items().get(i), f.items().get(i)), "item " + i + " changed: " + text);
        }
        for (String bad : new String[]{"", "hello", "grimfilter{", "grimfilter{}", "grimfilter{mode:\"nope\",items:[]}", "grimfilter{{{}}}"}) {
            h.assertTrue(com.xtri6.grimpipes.block.SavedFilter.fromText(bad, reg) == null, "accepted " + bad);
        }
        // Loading it into an Output end: everything but Void, which only works on Inputs.
        chest(h, 2, 1, 0);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var menu = new com.xtri6.grimpipes.menu.EndMenu(1, player.getInventory(), p, PipeType.ITEM, Direction.EAST);
        menu.applyFilter(back);
        EndConfig cfg = p.endConfig(PipeType.ITEM.ordinal(), Direction.EAST);
        h.assertTrue(cfg.mode() == FilterMode.BLACKLIST && cfg.matchComponents(), "mode on output is " + cfg.mode());
        h.assertTrue(cfg.filter.getStackInSlot(1).is(Registration.TAG_FILTER.get()) && cfg.filter.getStackInSlot(4).isEmpty(), "items not loaded");
        menu.setFilterEntry(8, new ItemStack(Items.EGG, 16));
        menu.setFilterEntry(9, new ItemStack(Items.EGG));
        menu.setFilterEntry(-1, new ItemStack(Items.EGG));
        h.assertTrue(cfg.filter.getStackInSlot(8).getCount() == 1, "dragged item not stored as a marker");
        h.assertTrue(p.contentsAsItems().size() == 1, "filter markers would drop as real items");
        h.succeed();
    }

    /** Every advancement loads, only one is a challenge, and deeds complete the right ones. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void advancementsRewardDeeds(GameTestHelper h) {
        var server = h.getLevel().getServer();
        int total = 0;
        int challenges = 0;
        for (var a : server.getAdvancements().getAllAdvancements()) {
            if (a.id().getNamespace().equals(GrimPipes.MODID) && a.value().display().isPresent()) {
                total++;
                challenges += a.value().display().get().getType() == net.minecraft.advancements.AdvancementType.CHALLENGE ? 1 : 0;
            }
        }
        h.assertTrue(total == 19 && challenges == 1, total + " advancements, " + challenges + " challenges");
        var player = new net.minecraft.server.level.ServerPlayer(server, h.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "deedtest"), net.minecraft.server.level.ClientInformation.createDefault());
        java.util.function.Predicate<String> has = id -> player.getAdvancements().getOrStartProgress(server.getAdvancements().get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(GrimPipes.MODID, id))).isDone();
        com.xtri6.grimpipes.network.Deeds.done(player, com.xtri6.grimpipes.network.Deeds.CARD, PipeTier.WRAITHBOUND.ordinal());
        h.assertTrue(has.test("wraithbound") && !has.test("soulforged"), "card deed");
        com.xtri6.grimpipes.network.Deeds.done(player, com.xtri6.grimpipes.network.Deeds.ITEMS_MOVED, 1_000_000);
        h.assertTrue(has.test("million_souls") && !has.test("endless_harvest"), "items deed");
        com.xtri6.grimpipes.network.Deeds.done(player, com.xtri6.grimpipes.network.Deeds.BUNDLE, 4);
        h.assertTrue(!has.test("every_flow"), "four strands were enough");
        var recipes = server.getRecipeManager();
        for (String r : new String[]{"reaper_spool", "abyssal_soul_link", "reaper_watcher", "reaper_blueprint"}) {
            h.assertTrue(recipes.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(GrimPipes.MODID, r)).isPresent(), r + " has no recipe");
        }
        h.succeed();
    }

    /** Items are credited to whoever placed the pipe that pulled them. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void movedItemsCreditTheOwner(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        chest(h, 2, 1, 0);
        a.setItem(0, new ItemStack(Items.STICK, 40));
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        java.util.UUID who = java.util.UUID.randomUUID();
        p.setOwner(who);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        h.succeedWhen(() -> h.assertTrue(com.xtri6.grimpipes.network.PipeStats.total(h.getLevel().getServer(), who) == 40, "not credited yet"));
    }

    // ---- 1.7.0 ----

    private static TestChemicals chemicals(GameTestHelper h, int x, int y, int z) {
        BlockPos rel = new BlockPos(x, y, z);
        TestChemicals t = new TestChemicals();
        TestChemicals.AT.put(h.absolutePos(rel), t);
        h.setBlock(rel, Blocks.EMERALD_BLOCK);
        return t;
    }

    /** Input whitelist, Output filter, stock limit and Keep all work for chemicals. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void chemicalFilters(GameTestHelper h) {
        TestChemicals src = chemicals(h, 0, 1, 0);
        src.setChemicalInTank(0, TestChemicals.of("oxygen", 20_000));
        src.setChemicalInTank(1, TestChemicals.of("hydrogen", 20_000));
        src.setChemicalInTank(2, TestChemicals.of("chlorine", 20_000));
        TestChemicals oxygenOnly = chemicals(h, 1, 1, 1);
        TestChemicals rest = chemicals(h, 2, 1, 0);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.CHEMICAL);
        int c = PipeType.CHEMICAL.ordinal();
        p.setMode(c, Direction.WEST, ConnectionMode.INPUT);
        card(p, PipeType.CHEMICAL, Direction.WEST, PipeTier.SOULFORGED);
        EndConfig in = p.endConfig(c, Direction.WEST);
        in.setMode(FilterMode.WHITELIST);
        in.filter.setStackInSlot(0, tagFilter("mekanism:oxygen"));
        in.filter.setStackInSlot(1, tagFilter("mekanism:hydro*"));
        in.setReserve(2);
        EndConfig out = p.endConfig(c, Direction.SOUTH);
        out.setMode(FilterMode.WHITELIST);
        out.filter.setStackInSlot(0, tagFilter("mekanism:oxygen"));
        EndConfig other = p.endConfig(c, Direction.EAST);
        other.setMode(FilterMode.BLACKLIST);
        other.filter.setStackInSlot(0, tagFilter("mekanism:oxygen"));
        other.setStock(5);
        h.runAfterDelay(100, () -> {
            h.assertTrue(src.count("chlorine") == 20_000, "chlorine got past the whitelist");
            h.assertTrue(src.count("oxygen") == 2_000 && oxygenOnly.count("oxygen") == 18_000, "oxygen " + src.count("oxygen") + "/" + oxygenOnly.count("oxygen"));
            h.assertTrue(rest.count("hydrogen") == 5_000 && rest.count("oxygen") == 0, "hydrogen " + rest.count("hydrogen"));
            h.assertTrue(oxygenOnly.count("hydrogen") == 0, "hydrogen in the oxygen store");
            h.assertTrue(status(p, PipeType.CHEMICAL, Direction.WEST) == com.xtri6.grimpipes.network.LineReport.Status.STOCKED,
                    "status " + status(p, PipeType.CHEMICAL, Direction.WEST));
            h.succeed();
        });
    }

    /** An Omni pipe filtered for items keeps moving chemicals as before, until a chemical is in the filter. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void omniItemFilterLeavesChemicalsAlone(GameTestHelper h) {
        TestChemicals src = chemicals(h, 0, 1, 0);
        TestChemicals dst = chemicals(h, 2, 1, 0);
        src.setChemicalInTank(0, TestChemicals.of("oxygen", 4_000));
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.OMNI);
        p.setMode(PipeType.OMNI.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        card(p, PipeType.OMNI, Direction.WEST, PipeTier.SOULFORGED);
        filter(p, PipeType.OMNI, Direction.WEST, FilterMode.WHITELIST, Items.DIAMOND);
        h.runAfterDelay(60, () -> {
            h.assertTrue(dst.count("oxygen") == 4_000, "an item filter stopped chemicals");
            p.endConfig(PipeType.OMNI.ordinal(), Direction.WEST).filter.setStackInSlot(1, tagFilter("mekanism:hydrogen"));
            src.setChemicalInTank(0, TestChemicals.of("oxygen", 4_000));
        });
        h.runAfterDelay(120, () -> {
            h.assertTrue(src.count("oxygen") == 4_000, "a chemical filter was ignored on the omni pipe");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void typedNumbersStayInRange(GameTestHelper h) {
        chest(h, 0, 1, 0);
        chest(h, 2, 1, 0);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        int t = PipeType.ITEM.ordinal();
        p.setMode(t, Direction.WEST, ConnectionMode.INPUT);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var in = new com.xtri6.grimpipes.menu.EndMenu(1, player.getInventory(), p, PipeType.ITEM, Direction.WEST);
        var out = new com.xtri6.grimpipes.menu.EndMenu(2, player.getInventory(), p, PipeType.ITEM, Direction.EAST);
        in.setNumber(1, 1234);
        in.setNumber(0, 50);
        out.setNumber(1, 99_999);
        out.setNumber(0, -500);
        h.assertTrue(p.endConfig(t, Direction.WEST).reserve() == 1234 && p.endConfig(t, Direction.WEST).priority() == 0, "input numbers");
        h.assertTrue(p.endConfig(t, Direction.EAST).stock() == EndConfig.MAX_STOCK && p.endConfig(t, Direction.EAST).priority() == EndConfig.MIN_PRIORITY, "output numbers");
        out.setNumber(1, -5);
        h.assertTrue(p.endConfig(t, Direction.EAST).stock() == 0, "negative stock");
        h.succeed();
    }

    /** Undo gives back exactly what was laid, keeps strands that were there before, and only works once. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void spoolUndo(GameTestHelper h) {
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.getInventory().add(new ItemStack(Registration.pipeItem(PipeType.ITEM), 20));
        PipeBlockEntity old = pipe(h, 2, 1, 0, PipeType.ENERGY);
        var path = com.xtri6.grimpipes.item.SpoolItem.path(h.absolutePos(new BlockPos(0, 1, 0)), h.absolutePos(new BlockPos(4, 1, 0)));
        h.assertTrue(com.xtri6.grimpipes.item.SpoolItem.lay(h.getLevel(), player, path, PipeType.ITEM) == 5, "not laid");
        chest(h, 0, 1, 1);
        PipeBlockEntity first = h.getBlockEntity(new BlockPos(0, 1, 0));
        first.setMode(PipeType.ITEM.ordinal(), Direction.SOUTH, ConnectionMode.INPUT);
        card(first, PipeType.ITEM, Direction.SOUTH, PipeTier.RESTLESS);
        h.assertTrue(com.xtri6.grimpipes.item.PipePlacer.undo(player) == 5, "undo count");
        h.assertTrue(com.xtri6.grimpipes.item.SpoolItem.carried(player, PipeType.ITEM) == 20, "pipes not returned");
        h.assertTrue(player.getInventory().countItem(Registration.UPGRADES.get(PipeTier.RESTLESS).get()) == 1, "card lost");
        h.assertTrue(h.getLevel().getBlockState(path.get(0)).isAir() && old.has(PipeType.ENERGY) && !old.has(PipeType.ITEM), "wrong pipes removed");
        h.assertTrue(com.xtri6.grimpipes.item.PipePlacer.undo(player) == 0, "undone twice");
        h.succeed();
    }

    /** Copies a working two-pipe setup, turns it, and the copy works on its own. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void blueprintCopiesSettings(GameTestHelper h) {
        chest(h, 0, 1, 0);
        chest(h, 3, 1, 0);
        PipeBlockEntity a = pipe(h, 1, 1, 0, PipeType.ITEM, PipeType.FLUID);
        PipeBlockEntity b = pipe(h, 2, 1, 0, PipeType.ITEM);
        int t = PipeType.ITEM.ordinal();
        a.setMode(t, Direction.WEST, ConnectionMode.INPUT);
        card(a, PipeType.ITEM, Direction.WEST, PipeTier.RESTLESS);
        filter(a, PipeType.ITEM, Direction.WEST, FilterMode.WHITELIST, Items.APPLE);
        a.setPaint(4);
        b.setPaint(4);
        b.endConfig(t, Direction.EAST).setPriority(7);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        ItemStack print = new ItemStack(Registration.BLUEPRINT.get());
        h.assertTrue(com.xtri6.grimpipes.item.BlueprintItem.copy(print, h.getLevel(), h.absolutePos(new BlockPos(0, 1, 0)), h.absolutePos(new BlockPos(3, 2, 0)), player) == 2, "copy");
        // A quarter turn: west becomes north, so the copy runs along z.
        var data = print.get(Registration.BLUEPRINT_DATA.get()).copy();
        data.putInt("Turn", 1);
        print.set(Registration.BLUEPRINT_DATA.get(), data);
        BlockPos at = h.absolutePos(new BlockPos(5, 1, 3));
        h.assertTrue(com.xtri6.grimpipes.item.BlueprintItem.paste(print, h.getLevel(), at, player) == 0, "built without pipes");
        player.getInventory().add(new ItemStack(Registration.pipeItem(PipeType.ITEM), 3));
        player.getInventory().add(new ItemStack(Registration.pipeItem(PipeType.FLUID), 1));
        Container from = chest(h, 5, 1, 2);
        Container to = chest(h, 5, 1, 5);
        from.setItem(0, new ItemStack(Items.APPLE, 12));
        from.setItem(1, new ItemStack(Items.DIRT, 12));
        h.assertTrue(com.xtri6.grimpipes.item.BlueprintItem.paste(print, h.getLevel(), at, player) == 2, "paste");
        h.assertTrue(com.xtri6.grimpipes.item.SpoolItem.carried(player, PipeType.ITEM) == 1 && com.xtri6.grimpipes.item.SpoolItem.carried(player, PipeType.FLUID) == 0, "cost");
        PipeBlockEntity a2 = (PipeBlockEntity) h.getLevel().getBlockEntity(at);
        PipeBlockEntity b2 = (PipeBlockEntity) h.getLevel().getBlockEntity(at.south());
        h.assertTrue(a2.mode(t, Direction.NORTH) == ConnectionMode.INPUT && a2.mode(t, Direction.WEST) == ConnectionMode.OUTPUT, "sides not turned");
        h.assertTrue(a2.paint() == 4 && a2.has(PipeType.FLUID) && a2.endTier(t, Direction.NORTH) == PipeTier.HOLLOW, "paint, strands or a copied card");
        h.assertTrue(b2.endConfig(t, Direction.SOUTH).priority() == 7, "priority");
        h.succeedWhen(() -> h.assertTrue(count(to, Items.APPLE) == 12 && count(from, Items.DIRT) == 12, "the copy doesn't work"));
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void watcherWarnsAndClears(GameTestHelper h) {
        Container a = chest(h, 0, 1, 0);
        Container b = chest(h, 2, 1, 0);
        PipeBlockEntity p = pipe(h, 1, 1, 0, PipeType.ITEM);
        p.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        h.setBlock(1, 2, 0, Registration.WATCHER.get());
        h.setBlock(2, 2, 0, Blocks.REDSTONE_LAMP);
        com.xtri6.grimpipes.block.WatcherBlockEntity w = h.getBlockEntity(new BlockPos(1, 2, 0));
        for (int i = 0; i < b.getContainerSize(); i++) {
            b.setItem(i, new ItemStack(Items.DIRT, 64));
        }
        a.setItem(0, new ItemStack(Items.STICK, 32));
        h.runAfterDelay(140, () -> {
            h.assertTrue(w.alert(), "stuck line not noticed");
            h.assertBlockProperty(new BlockPos(2, 2, 0), net.minecraft.world.level.block.RedstoneLampBlock.LIT, true);
            b.clearContent();
        });
        h.runAfterDelay(300, () -> {
            h.assertTrue(!w.alert() && count(b, Items.STICK) == 32, "alarm not cleared");
            w.apply(new com.xtri6.grimpipes.block.WatcherSettings("coal", 99, true, 20, new ItemStack(Items.COAL, 5), true));
            h.assertTrue(w.settings().strand() == -1 && w.settings().item().getCount() == 1, "bad settings accepted");
        });
        h.runAfterDelay(400, () -> {
            h.assertTrue(w.alert(), "low stock not noticed");
            a.setItem(3, new ItemStack(Items.COAL, 10));
            b.setItem(3, new ItemStack(Items.COAL, 10));
        });
        h.runAfterDelay(560, () -> {
            h.assertTrue(!w.alert(), "low stock not cleared");
            var tag = w.saveWithoutMetadata(h.getLevel().registryAccess());
            var copy = new com.xtri6.grimpipes.block.WatcherBlockEntity(w.getBlockPos(), w.getBlockState());
            copy.loadWithComponents(tag, h.getLevel().registryAccess());
            h.assertTrue(copy.settings().name().equals("coal") && copy.settings().low() && copy.settings().item().is(Items.COAL), "settings not saved");
            h.succeed();
        });
    }

    /** Rows of the network screen keep their order, whatever order the server found the ends in. */
    @GameTest(template = "empty")
    public static void network_screen_rows_keep_their_order(GameTestHelper h) {
        java.util.List<com.xtri6.grimpipes.packet.Packets.LineEnd> ends = new java.util.ArrayList<>();
        for (int i = 0; i < 12; i++) {
            ends.add(new com.xtri6.grimpipes.packet.Packets.LineEnd(net.minecraft.core.GlobalPos.of(h.getLevel().dimension(),
                    new BlockPos(i / 4, i % 2, i / 2 % 2)), i % 6, i == 5,
                    0, i == 7 ? com.xtri6.grimpipes.network.LineReport.Status.FULL.ordinal() : 0, new long[0]));
        }
        ends.sort(com.xtri6.grimpipes.packet.Packets.LineEnd.ORDER);
        var want = java.util.List.copyOf(ends);
        h.assertTrue(want.get(0).input() && want.get(1).status() != 0, "inputs first, then stuck outputs");
        for (int seed = 0; seed < 20; seed++) {
            java.util.Collections.shuffle(ends, new java.util.Random(seed));
            ends.sort(com.xtri6.grimpipes.packet.Packets.LineEnd.ORDER);
            h.assertTrue(ends.equals(want), "rows changed places");
        }
        h.succeed();
    }
}
