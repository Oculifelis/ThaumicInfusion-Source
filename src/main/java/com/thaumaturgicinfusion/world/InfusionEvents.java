package com.thaumaturgicinfusion.world;

import com.leclowndu93150.thaumaturge.api.infusion.InfusionCraftedEvent;
import com.thaumaturgicinfusion.TIRegistry;
import com.thaumaturgicinfusion.effect.Behaviours;
import com.thaumaturgicinfusion.effect.BlockProps;
import com.thaumaturgicinfusion.effect.EffectBehaviour;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Replaces the original's InfusedBlock wrapper: the infused item carries an {@link Infusion} component, placing it
 * records the position in the chunk attachment and the index, and each behaviour hook is driven from a NeoForge event
 * (block properties go through the BlockState mixins instead).
 */
public final class InfusionEvents {
    private InfusionEvents() {
    }

    public static void register(IEventBus bus) {
        bus.addListener(InfusionEvents::onInfusionCrafted);
        bus.addListener(InfusionEvents::onPlace);
        bus.addListener(InfusionEvents::onDrops);
        bus.addListener(InfusionEvents::onFall);
        bus.addListener(InfusionEvents::onBreakSpeed);
        bus.addListener(InfusionEvents::onExplosion);
        bus.addListener(InfusionEvents::onLevelTick);
        bus.addListener(InfusionEvents::onEntityTick);
        bus.addListener(InfusionEvents::onPlayerTick);
        bus.addListener(InfusionEvents::onSpawnCheck);
        bus.addListener(InfusionEvents::onNeighborNotify);
        bus.addListener(InfusionEvents::onChunkLoad);
        bus.addListener(InfusionEvents::onChunkUnload);
        bus.addListener(InfusionEvents::onLevelUnload);
        bus.addListener(Interactions::onRightClick);
        bus.addListener(RegisterCommandsEvent.class, e -> TICommand.register(e.getDispatcher(), e.getBuildContext()));
    }

    /** The altar crafted a sigil: hand back the catalyst block with the sigil's effect added. */
    private static void onInfusionCrafted(InfusionCraftedEvent event) {
        ItemStack result = event.getResult();
        Infusion added = result.get(TIRegistry.INFUSION.get());
        if (!result.is(TIRegistry.INFUSION_SIGIL.get()) || added == null)
            return;
        ItemStack catalyst = event.getCatalyst();
        if (!(catalyst.getItem() instanceof BlockItem)) {
            event.setResult(catalyst.copy());
            return;
        }
        event.setResult(infuse(catalyst.copy(), added));
    }

    public static ItemStack infuse(ItemStack stack, Infusion added) {
        Infusion current = stack.getOrDefault(TIRegistry.INFUSION.get(), Infusion.EMPTY);
        stack.set(TIRegistry.INFUSION.get(), current.merge(added));
        return stack;
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        // Item placement is committed by CommonHooks after all cancellation listeners have run.
        if (!(event.getEntity() instanceof Player) && event.getLevel() instanceof ServerLevel level)
            InfusionWorld.remove(level, event.getPos());
    }

    public static void onItemPlaced(UseOnContext context, ItemStack used, BlockPos pos, BlockState before) {
        if (!(context.getLevel() instanceof ServerLevel level)) return;
        Block placed = level.getBlockState(pos).getBlock();
        Infusion infusion = used.get(TIRegistry.INFUSION.get());
        if (used.getItem() instanceof BlockItem item && item.getBlock() == placed && infusion != null && !infusion.isEmpty()) {
            InfusionWorld.place(level, pos, placed, infusion, context.getHorizontalDirection());
        } else if (!(used.getItem() instanceof BlockItem) && !level.getBlockState(pos).isAir()
                && InfusionWorld.carryOver(level, pos, before.getBlock(), placed)) {
            // Stripped, tilled, pathed, scraped or waxed: the infusion stays with the changed block.
        } else if (!(used.getItem() instanceof BlockItem item && item.getBlock() == placed && before.getBlock() == placed)) {
            // A plain slab added to an infused one of the same kind leaves the infusion alone.
            InfusionWorld.remove(level, pos);
        }
    }

    /** Broken infused blocks drop their item with the infusion still on it, and spill any stored items. */
    private static void onDrops(BlockDropsEvent event) {
        ServerLevel level = event.getLevel();
        BlockPos pos = event.getPos();
        // The block is already gone when drops fire, so match the entry against the broken state.
        InfusionIndex index = InfusionIndex.peek(level);
        Resolved r = index == null ? null : index.get(pos, event.getState());
        if (r == null) {
            InfusionWorld.remove(level, pos);
            return;
        }
        Infusion infusion = r.entry().infusion();
        InfusionWorld.remove(level, pos);
        // The block's own item first; else the first block item it drops (stone drops cobblestone).
        ItemEntity target = null;
        for (ItemEntity drop : event.getDrops()) {
            if (drop.getItem().getItem() instanceof BlockItem bi) {
                if (bi.getBlock() == event.getState().getBlock()) {
                    target = drop;
                    break;
                }
                if (target == null)
                    target = drop;
            }
        }
        if (target == null)
            return;
        ItemStack stack = target.getItem();
        // One infusion was paid for, so one item carries it (a double slab drops two).
        if (stack.getCount() > 1) {
            ItemEntity rest = new ItemEntity(level, target.getX(), target.getY(), target.getZ(), stack.copyWithCount(stack.getCount() - 1));
            rest.setDefaultPickUpDelay();
            event.getDrops().add(rest);
        }
        target.setItem(infuse(stack.copyWithCount(1), infusion));
    }

    /** A falling block starts: its infusion rides on the entity until it lands or breaks. */
    public static void onStartFalling(Level level, BlockPos pos, BlockState state, FallingBlockEntity entity) {
        if (!(level instanceof ServerLevel) || entity == null)
            return;
        InfusedBlocks.Entry entry = InfusionWorld.lift(level, pos, state.getBlock());
        if (entry != null)
            entity.setData(TIRegistry.FALLING_INFUSION, InfusedBlocks.EMPTY.with(entry));
    }

    private static InfusedBlocks.Entry carried(FallingBlockEntity entity) {
        if (!entity.hasData(TIRegistry.FALLING_INFUSION))
            return null;
        var all = entity.getData(TIRegistry.FALLING_INFUSION).blocks().values();
        return all.isEmpty() ? null : all.iterator().next();
    }

    /** The falling block was set down at pos. */
    public static void onLanded(FallingBlockEntity entity, Level level, BlockPos pos, BlockState state) {
        InfusedBlocks.Entry entry = level instanceof ServerLevel ? carried(entity) : null;
        if (entry != null)
            InfusionWorld.land(level, pos, state.getBlock(), entry);
    }

    /** After the block's own landing step (concrete powder hardening in water): the infusion follows the change. */
    public static void afterLanding(FallingBlockEntity entity, Level level, BlockPos pos, BlockState landed) {
        if (!(level instanceof ServerLevel) || carried(entity) == null)
            return;
        entity.removeData(TIRegistry.FALLING_INFUSION);
        BlockState now = level.getBlockState(pos);
        if (!now.isAir())
            InfusionWorld.carryOver(level, pos, landed.getBlock(), now.getBlock());
    }

    /** The falling block broke into its item: the item carries the infusion, like a mined one. */
    public static ItemEntity onFallenDrop(FallingBlockEntity entity, ItemEntity drop) {
        InfusedBlocks.Entry entry = carried(entity);
        if (entry != null && drop != null) {
            entity.removeData(TIRegistry.FALLING_INFUSION);
            ItemStack stack = drop.getItem();
            if (stack.getCount() > 1) {
                ItemEntity rest = new ItemEntity(drop.level(), drop.getX(), drop.getY(), drop.getZ(), stack.copyWithCount(stack.getCount() - 1));
                rest.setDefaultPickUpDelay();
                drop.level().addFreshEntity(rest);
            }
            drop.setItem(infuse(stack.copyWithCount(1), entry.infusion()));
        }
        return drop;
    }

    /** Explosions hand their loot straight to the explosion, with no drops event: put the infusion on it here. */
    public static void onExploded(ServerLevel level, BlockPos pos, Resolved r, List<ItemStack> drops) {
        if (level.getBlockState(pos).getBlock() == r.block())
            return;
        InfusionWorld.remove(level, pos);
        int target = -1;
        for (int i = 0; i < drops.size(); i++) {
            if (drops.get(i).getItem() instanceof BlockItem bi) {
                if (bi.getBlock() == r.block()) {
                    target = i;
                    break;
                }
                if (target < 0)
                    target = i;
            }
        }
        if (target < 0)
            return;
        ItemStack stack = drops.get(target);
        if (stack.getCount() > 1)
            drops.add(stack.copyWithCount(stack.getCount() - 1));
        drops.set(target, infuse(stack.copyWithCount(1), r.entry().infusion()));
    }

    private static BlockProps propsAt(Level level, BlockPos pos) {
        Resolved r = InfusionWorld.get(level, pos);
        return r == null ? BlockProps.NONE : r.props();
    }

    private static void onFall(LivingFallEvent event) {
        LivingEntity entity = event.getEntity();
        float multiplier = propsAt(entity.level(), BlockPos.containing(entity.getX(), entity.getY() - 0.2, entity.getZ())).fallDamage;
        if (multiplier == 1f)
            multiplier = propsAt(entity.level(), entity.blockPosition()).fallDamage;
        if (multiplier != 1f)
            event.setDamageMultiplier(event.getDamageMultiplier() * multiplier);
    }

    /** Runs on both sides so the client's crack animation matches the server. */
    private static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        event.getPosition().ifPresent(pos -> {
            float multiplier = propsAt(event.getEntity().level(), pos).breakSpeed;
            if (multiplier != 1f)
                event.setNewSpeed(event.getNewSpeed() * multiplier);
        });
    }

    private static void onExplosion(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        if (!level.isClientSide())
            event.getAffectedBlocks().removeIf(pos -> propsAt(level, pos).explosionProof);
    }

    /** The original's per-block updateBlock/updateTick: runs each ticking behaviour on its interval. */
    private static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level))
            return;
        InfusionIndex index = InfusionIndex.peek(level);
        if (index == null || index.isEmpty())
            return;
        long time = level.getGameTime();
        for (Resolved r : index.all()) {
            if (!r.ticks())
                continue;
            BlockPos pos = r.pos();
            if (!level.shouldTickBlocksAt(pos) || level.getBlockState(pos).getBlock() != r.block())
                continue;
            long offset = time + (r.entry().pos() & 0xFFL);
            for (EffectBehaviour b : r.behaviours())
                if (b.tickInterval() > 0 && offset % b.tickInterval() == 0)
                    b.tick(level, pos, r, time);
        }
    }

    /** Entities standing in, on or just above an infused block (onEntityWalking/onEntityCollidedWithBlock). */
    private static void onEntityTick(EntityTickEvent.Post event) {
        Entity entity = event.getEntity();
        if (entity.isSpectator())
            return;
        Level level = entity.level();
        InfusionIndex index = InfusionIndex.peek(level);
        if (index == null || index.isEmpty())
            return;
        BlockPos feet = BlockPos.containing(entity.getX(), entity.getY() + 0.001, entity.getZ());
        for (int dy = 0; dy <= 3; dy++) {
            BlockPos pos = feet.below(dy);
            Resolved r = index.get(pos.asLong());
            if (r == null || level.getBlockState(pos).getBlock() != r.block())
                continue;
            for (EffectBehaviour b : r.behaviours())
                b.entityNear(level, pos, r, entity, dy);
        }
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide())
            Behaviours.FlightGrants.expire(player, player.level().getGameTime());
    }

    private static void onSpawnCheck(MobSpawnEvent.PositionCheck event) {
        if (event.getEntity().getType().getCategory() != MobCategory.MONSTER)
            return;
        BlockPos below = BlockPos.containing(event.getX(), event.getY(), event.getZ()).below();
        if (propsAt(event.getLevel().getLevel(), below).denyMonsterSpawns)
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
    }

    /** Machina: watch redstone around toggle blocks. */
    private static void onNeighborNotify(BlockEvent.NeighborNotifyEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level))
            return;
        InfusionIndex index = InfusionIndex.peek(level);
        if (index == null || index.isEmpty())
            return;
        for (Direction d : Direction.values()) {
            BlockPos pos = event.getPos().relative(d);
            Resolved r = InfusionWorld.get(level, pos);
            if (r == null || r.behaviours().stream().noneMatch(EffectBehaviour::isToggle))
                continue;
            boolean powered = level.hasNeighborSignal(pos);
            if (powered != r.entry().powered())
                InfusionWorld.update(level, pos, e -> e.withPowered(powered));
        }
    }

    private static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getChunk() instanceof LevelChunk chunk) || !(event.getLevel() instanceof Level level))
            return;
        InfusedBlocks data = chunk.getExistingData(TIRegistry.INFUSED_BLOCKS).orElse(null);
        if (data != null && !data.isEmpty())
            InfusionIndex.of(level).loadChunk(chunk.getPos(), data);
    }

    private static void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getChunk() instanceof LevelChunk chunk) || !(event.getLevel() instanceof Level level))
            return;
        InfusionIndex index = InfusionIndex.peek(level);
        if (index != null)
            index.unloadChunk(chunk.getPos());
        StorageEffects.unloadChunk(level, chunk);
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) {
            InfusionIndex.drop(level);
            StorageEffects.unloadLevel(level);
        }
    }

    /** Client attachment sync: mirror the chunk into the index and refresh light and looks where it changed. */
    public static InfusedBlocks onClientSync(LevelChunk chunk, InfusedBlocks data) {
        Level level = chunk.getLevel();
        Set<Long> changed = InfusionIndex.of(level).loadChunk(chunk.getPos(), data);
        for (long p : changed) {
            BlockPos pos = BlockPos.of(p);
            level.getLightEngine().checkBlock(pos);
            InfusionIndex.clientRedraw.accept(pos);
        }
        return data;
    }
}
