package com.xtri6.grimpipes.gametest;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.GrimPipes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Test-only (never shipped): blocks that store energy, fluids or chemicals, so the game tests can check those pipes
 * without depending on another mod. COPPER = 100k FE source, IRON = 1M FE sink, GOLD = 10 B water source,
 * LAPIS = 20 B sink, EMERALD = four gas tanks, MACHINE = takes energy and fluids.
 */
public final class TestCaps {
    public static final Map<BlockPos, EnergyStorage> ENERGY = new ConcurrentHashMap<>();
    public static final Map<BlockPos, FluidTank> FLUID = new ConcurrentHashMap<>();
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, GrimPipes.MODID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, GrimPipes.MODID);
    public static final RegistryObject<Block> COPPER = block("copper");
    public static final RegistryObject<Block> IRON = block("iron");
    public static final RegistryObject<Block> GOLD = block("gold");
    public static final RegistryObject<Block> LAPIS = block("lapis");
    public static final RegistryObject<Block> EMERALD = block("emerald");
    public static final RegistryObject<Block> MACHINE = block("machine");
    private static final RegistryObject<BlockEntityType<Store>> STORE = ENTITIES.register("test_store", () -> BlockEntityType.Builder.of(Store::new,
            COPPER.get(), IRON.get(), GOLD.get(), LAPIS.get(), EMERALD.get(), MACHINE.get()).build(null));

    private TestCaps() {
    }

    private static RegistryObject<Block> block(String id) {
        return BLOCKS.register("test_" + id, () -> new StoreBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK)));
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ENTITIES.register(modBus);
    }

    private static final class StoreBlock extends BaseEntityBlock {
        StoreBlock(Properties p) {
            super(p);
        }

        @Override
        public RenderShape getRenderShape(BlockState state) {
            return RenderShape.MODEL;
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Store(pos, state);
        }
    }

    public static final class Store extends BlockEntity {
        Store(BlockPos pos, BlockState state) {
            super(STORE.get(), pos, state);
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
            BlockPos at = worldPosition.immutable();
            BlockState s = getBlockState();
            if (cap == ForgeCapabilities.ENERGY && (s.is(COPPER.get()) || s.is(IRON.get()) || s.is(MACHINE.get()))) {
                return LazyOptional.of(() -> ENERGY.computeIfAbsent(at, p -> s.is(COPPER.get())
                        ? new EnergyStorage(1_000_000, 1_000_000, 1_000_000, 100_000) : new EnergyStorage(1_000_000, 1_000_000, 0, 0))).cast();
            }
            if (cap == ForgeCapabilities.FLUID_HANDLER && (s.is(GOLD.get()) || s.is(LAPIS.get()) || s.is(MACHINE.get()))) {
                return LazyOptional.of(() -> FLUID.computeIfAbsent(at, p -> {
                    FluidTank t = new FluidTank(20_000);
                    if (s.is(GOLD.get())) {
                        t.setFluid(new FluidStack(Fluids.WATER, 10_000));
                    }
                    return t;
                })).cast();
            }
            if (s.is(EMERALD.get()) && level != null && !level.isClientSide && net.minecraftforge.fml.ModList.get().isLoaded("mekanism")) {
                Object h = TestChemicals.at(cap, at);
                if (h != null) {
                    return LazyOptional.of(() -> h).cast();
                }
            }
            return super.getCapability(cap, side);
        }
    }
}
