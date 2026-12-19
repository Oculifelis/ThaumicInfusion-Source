package com.thaumaturgicinfusion.world;

import com.thaumaturgicinfusion.TIRegistry;
import com.thaumaturgicinfusion.effect.Behaviours;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.ICapabilityInvalidationListener;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/**
 * The capability effects: Vacuos (disguised inventory), Permutatio (extension of a linked inventory) and Aqua
 * (infinite water). Capabilities are registered for every block and answer only at infused positions.
 */
public final class StorageEffects {
    private static final MenuType<?>[] MENUS = {MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3,
            MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6};
    private static final Map<Level, Map<Long, Inventory>> OPEN = new ConcurrentHashMap<>();
    private static final Map<Level, Map<Long, LinkWatch>> WATCHES = new ConcurrentHashMap<>();
    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private StorageEffects() {
    }

    /** A live inventory over the stored items; every change is written back to the chunk attachment. */
    static final class Inventory extends SimpleContainer {
        private final ServerLevel level;
        private final BlockPos pos;
        /** Saved stacks past the last row, kept when a pack lowers the row count. */
        private final List<ItemStack> overflow;
        private boolean loading;
        private boolean gone;

        Inventory(ServerLevel level, BlockPos pos, int rows) {
            super(rows * 9);
            this.level = level;
            this.pos = pos;
            loading = true;
            List<ItemStack> saved = level.getChunkAt(pos).getData(TIRegistry.STORED_ITEMS).slots().get(pos.asLong());
            if (saved != null)
                for (int i = 0; i < Math.min(saved.size(), getContainerSize()); i++)
                    setItem(i, saved.get(i).copy());
            overflow = saved == null || saved.size() <= getContainerSize() ? List.of()
                    : saved.subList(getContainerSize(), saved.size()).stream().map(ItemStack::copy).toList();
            loading = false;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            if (loading || gone)
                return;
            List<ItemStack> all = new ArrayList<>(getItems());
            all.addAll(overflow);
            LevelChunk chunk = level.getChunkAt(pos);
            chunk.setData(TIRegistry.STORED_ITEMS, chunk.getData(TIRegistry.STORED_ITEMS).with(pos.asLong(), all));
        }

        @Override
        public boolean stillValid(Player player) {
            Resolved r = InfusionWorld.get(level, pos);
            return r != null && r.find(Behaviours.Storage.class) != null && player.distanceToSqr(pos.getCenter()) < 64;
        }
    }

    private static Inventory inventory(ServerLevel level, BlockPos pos, int rows) {
        Map<Long, Inventory> open = OPEN.computeIfAbsent(level, l -> new ConcurrentHashMap<>());
        Inventory inv = open.get(pos.asLong());
        if (inv == null || inv.getContainerSize() != rows * 9) {
            inv = new Inventory(level, pos, rows);
            open.put(pos.asLong(), inv);
        }
        return inv;
    }

    public static void open(ServerLevel level, BlockPos pos, int rows, Player player) {
        Inventory inv = inventory(level, pos, rows);
        Component title = level.getBlockState(pos).getBlock().getName();
        player.openMenu(new SimpleMenuProvider((id, playerInv, p) -> new ChestMenu(MENUS[rows - 1], id, playerInv, inv, rows), title));
    }

    /** The infusion at pos is gone: close the live inventory and spill every stored item, whatever state the block was in. */
    static void forget(Level level, BlockPos pos) {
        Map<Long, Inventory> open = OPEN.get(level);
        Inventory live = open == null ? null : open.remove(pos.asLong());
        if (live != null) {
            // A menu or pipe may still hold it: empty it so nothing can be taken twice.
            live.gone = true;
            live.clearContent();
        }
        if (level.isClientSide())
            return;
        LevelChunk chunk = level.getChunkAt(pos);
        StoredItems stored = chunk.getExistingData(TIRegistry.STORED_ITEMS).orElse(null);
        List<ItemStack> items = stored == null ? null : stored.slots().get(pos.asLong());
        if (items == null)
            return;
        chunk.setData(TIRegistry.STORED_ITEMS, stored.without(pos.asLong()));
        for (ItemStack stack : items)
            if (!stack.isEmpty())
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack.copy());
    }

    static void unloadLevel(Level level) {
        OPEN.remove(level);
        WATCHES.remove(level);
    }

    static void unloadChunk(Level level, LevelChunk chunk) {
        Map<Long, Inventory> open = OPEN.get(level);
        if (open != null)
            open.keySet().removeIf(p -> chunk.getPos().equals(new net.minecraft.world.level.ChunkPos(BlockPos.of(p))));
    }

    /** Drops what pipes cached at a Permutatio block when the inventory it links to changes, unloads or loads. */
    private static final class LinkWatch implements ICapabilityInvalidationListener {
        /** Links being invalidated right now, so two blocks linked to each other cannot loop. */
        private static final Set<BlockPos> ACTIVE = new HashSet<>();
        private final ServerLevel level;
        private final BlockPos pos;
        private final BlockPos link;

        LinkWatch(ServerLevel level, BlockPos pos, BlockPos link) {
            this.level = level;
            this.pos = pos;
            this.link = link;
        }

        @Override
        public boolean onInvalidate() {
            Map<Long, LinkWatch> watches = WATCHES.get(level);
            if (watches == null || !watches.remove(pos.asLong(), this))
                return false;
            boolean outer = ACTIVE.add(link);
            try {
                if (!ACTIVE.contains(pos))
                    level.invalidateCapabilities(pos);
            } finally {
                if (outer)
                    ACTIVE.remove(link);
            }
            return false;
        }
    }

    /** The level holds its listeners weakly, so WATCHES keeps the one for each block. */
    private static void watch(ServerLevel level, BlockPos pos, BlockPos link) {
        Map<Long, LinkWatch> watches = WATCHES.computeIfAbsent(level, l -> new ConcurrentHashMap<>());
        LinkWatch now = watches.get(pos.asLong());
        if (now != null && now.link.equals(link))
            return;
        LinkWatch fresh = new LinkWatch(level, pos.immutable(), link);
        watches.put(pos.asLong(), fresh);
        level.registerCapabilityListener(link, fresh);
    }

    // ---- capabilities -----------------------------------------------------------------------------------------------

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        Block[] all = BuiltInRegistries.BLOCK.stream().toArray(Block[]::new);
        event.registerBlock(Capabilities.ItemHandler.BLOCK, StorageEffects::itemHandler, all);
        event.registerBlock(Capabilities.FluidHandler.BLOCK, StorageEffects::fluidHandler, all);
    }

    private static IItemHandler itemHandler(Level level, BlockPos pos, BlockState state, BlockEntity be, Direction side) {
        if (!(level instanceof ServerLevel sl))
            return null;
        InfusionIndex index = InfusionIndex.peek(level);
        Resolved r = index == null ? null : index.get(pos, state);
        if (r == null)
            return null;
        Behaviours.Storage storage = r.find(Behaviours.Storage.class);
        if (storage != null)
            return new InvWrapper(inventory(sl, pos, storage.rows()));
        if (r.find(Behaviours.InventoryLink.class) != null && r.entry().link().isPresent() && DEPTH.get() < 4) {
            BlockPos link = r.entry().link().get();
            watch(sl, pos, link);
            if (!level.isLoaded(link))
                return null;
            DEPTH.set(DEPTH.get() + 1);
            try {
                return level.getCapability(Capabilities.ItemHandler.BLOCK, link, side);
            } finally {
                DEPTH.set(DEPTH.get() - 1);
            }
        }
        return null;
    }

    private static IFluidHandler fluidHandler(Level level, BlockPos pos, BlockState state, BlockEntity be, Direction side) {
        InfusionIndex index = InfusionIndex.peek(level);
        Resolved r = index == null ? null : index.get(pos, state);
        Behaviours.FluidSource source = r == null ? null : r.find(Behaviours.FluidSource.class);
        return source == null ? null : new InfiniteSource(source.fluid());
    }

    /** Endless source of one fluid: drains any amount, accepts nothing. */
    private record InfiniteSource(Fluid fluid) implements IFluidHandler {
        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return new FluidStack(fluid, Integer.MAX_VALUE);
        }

        @Override
        public int getTankCapacity(int tank) {
            return Integer.MAX_VALUE;
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return false;
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            return 0;
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            return resource.getFluid() == fluid ? resource.copy() : FluidStack.EMPTY;
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            return maxDrain <= 0 ? FluidStack.EMPTY : new FluidStack(fluid, maxDrain);
        }
    }
}
