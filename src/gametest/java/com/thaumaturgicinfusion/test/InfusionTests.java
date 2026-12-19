package com.thaumaturgicinfusion.test;

import com.mojang.serialization.JsonOps;
import com.google.gson.JsonParser;
import com.thaumaturgicinfusion.TIRegistry;
import com.thaumaturgicinfusion.ThaumaturgicInfusion;
import com.thaumaturgicinfusion.effect.Behaviours;
import com.thaumaturgicinfusion.world.Infusion;
import com.thaumaturgicinfusion.world.InfusionWorld;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.CommonHooks;

/** Storage, drops and saved data of infused blocks. */
public final class InfusionTests {
    static Infusion infusion(String... effects) {
        return new Infusion(Arrays.stream(effects).map(ThaumaturgicInfusion::id).toList());
    }

    static BlockPos infused(GameTestHelper helper, Block block, String... effects) {
        BlockPos pos = helper.absolutePos(new BlockPos(0, 2, 0));
        helper.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
        InfusionWorld.place(helper.getLevel(), pos, block, infusion(effects), Direction.NORTH);
        return pos;
    }

    static List<ItemStack> drops(ServerLevel level, BlockPos pos, Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3)).stream()
                .map(ItemEntity::getItem).filter(s -> s.is(item)).toList();
    }

    static int count(List<ItemStack> stacks) {
        return stacks.stream().mapToInt(ItemStack::getCount).sum();
    }

    static void eq(GameTestHelper helper, int expected, int actual, String what) {
        helper.assertTrue(expected == actual, what + ": expected " + expected + ", got " + actual);
    }

    static void use(GameTestHelper helper, BlockPos pos, ItemStack stack, Direction face) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(helper.getLevel(), player, InteractionHand.MAIN_HAND, stack,
                new BlockHitResult(pos.getCenter(), face, pos, false)));
    }

    @GameTest(template = "empty")
    public static void poweredStorageSpills(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = infused(helper, Blocks.OAK_PLANKS, "vacuos", "machina");
        Port.insert(level, pos, new ItemStack(Items.DIAMOND, 5));
        InfusionWorld.update(level, pos, e -> e.withPowered(true));
        level.destroyBlock(pos, true);
        eq(helper, 5, count(drops(level, pos, Items.DIAMOND)), "stored diamonds");
        List<ItemStack> planks = drops(level, pos, Items.OAK_PLANKS);
        eq(helper, 1, count(planks), "planks");
        helper.assertTrue(infusion("vacuos", "machina").equals(planks.get(0).get(TIRegistry.INFUSION.get())), "infusion kept on the drop");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void strippingKeepsInfusion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = infused(helper, Blocks.OAK_LOG, "vacuos");
        Port.insert(level, pos, new ItemStack(Items.DIAMOND, 5));
        use(helper, pos, new ItemStack(Items.IRON_AXE), Direction.NORTH);
        helper.assertTrue(level.getBlockState(pos).is(Blocks.STRIPPED_OAK_LOG), "log was stripped");
        eq(helper, 0, count(drops(level, pos, Items.DIAMOND)), "spilled diamonds");
        var kept = InfusionWorld.get(level, pos);
        helper.assertTrue(kept != null && infusion("vacuos").equals(kept.entry().infusion()), "infusion kept on the stripped log");
        eq(helper, 5, count(level.getChunkAt(pos).getData(TIRegistry.STORED_ITEMS).slots().get(pos.asLong())), "stored diamonds");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void tillingKeepsInfusion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = infused(helper, Blocks.DIRT, "tutamen");
        use(helper, pos, new ItemStack(Items.IRON_HOE), Direction.UP);
        helper.assertTrue(level.getBlockState(pos).is(Blocks.FARMLAND), "dirt was tilled");
        var kept = InfusionWorld.get(level, pos);
        helper.assertTrue(kept != null && infusion("tutamen").equals(kept.entry().infusion()), "infusion kept on the farmland");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void fallingSandKeepsInfusion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        BlockPos top = floor.above(4);
        level.setBlockAndUpdate(top, Blocks.SAND.defaultBlockState());
        InfusionWorld.place(level, top, Blocks.SAND, infusion("tutamen"), Direction.NORTH);
        BlockPos landed = floor.above();
        helper.succeedWhen(() -> {
            helper.assertTrue(level.getBlockState(landed).is(Blocks.SAND), "sand landed");
            var r = InfusionWorld.get(level, landed);
            helper.assertTrue(r != null && infusion("tutamen").equals(r.entry().infusion()), "infusion landed with the sand");
        });
    }

    @GameTest(template = "empty")
    public static void vinculumHoldsThreeUp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = infused(helper, Blocks.STONE, "vinculum");
        var trap = new Behaviours.Trap(3);
        for (int dy = 1; dy <= 3; dy++) {
            Zombie zombie = (Zombie) helper.spawn(EntityType.ZOMBIE, pos.above(dy).subtract(helper.absolutePos(BlockPos.ZERO)));
            zombie.setDeltaMovement(0.4, 0.3, 0.4);
            trap.entityNear(level, pos, InfusionWorld.get(level, pos), zombie, dy);
            helper.assertTrue(zombie.getDeltaMovement().horizontalDistanceSqr() == 0 && zombie.getDeltaMovement().y <= 0, "held at " + dy + " up");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void explosionKeepsInfusionAndSpills(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = infused(helper, Blocks.OAK_PLANKS, "vacuos");
        Port.insert(level, pos, new ItemStack(Items.DIAMOND, 5));
        level.explode(null, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5, 2f, Level.ExplosionInteraction.TNT);
        helper.assertTrue(level.getBlockState(pos).isAir(), "planks were blown up");
        eq(helper, 5, count(drops(level, pos, Items.DIAMOND)), "stored diamonds");
        List<ItemStack> planks = drops(level, pos, Items.OAK_PLANKS);
        eq(helper, 1, count(planks), "planks");
        helper.assertTrue(infusion("vacuos").equals(planks.get(0).get(TIRegistry.INFUSION.get())), "infusion kept on the drop");
        helper.assertTrue(InfusionWorld.get(level, pos) == null, "entry cleared");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void emptySpawnerDoesNothing(GameTestHelper helper) {
        BlockPos pos = infused(helper, Blocks.STONE, "mortuus");
        for (boolean dark : new boolean[]{true, false})
            new Behaviours.Spawner(List.of(), 1, 1f, dark, 6).tick(helper.getLevel(), pos, InfusionWorld.get(helper.getLevel(), pos), 0);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void smallerStorageKeepsOldRows(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = infused(helper, Blocks.OAK_PLANKS, "vacuos");
        List<ItemStack> six = new ArrayList<>();
        for (int i = 0; i < 54; i++)
            six.add(i == 50 ? new ItemStack(Items.EMERALD, 7) : ItemStack.EMPTY);
        var chunk = level.getChunkAt(pos);
        chunk.setData(TIRegistry.STORED_ITEMS, chunk.getData(TIRegistry.STORED_ITEMS).with(pos.asLong(), six));
        Port.insert(level, pos, new ItemStack(Items.DIAMOND, 5));
        level.destroyBlock(pos, true);
        eq(helper, 7, count(drops(level, pos, Items.EMERALD)), "emeralds from the removed row");
        eq(helper, 5, count(drops(level, pos, Items.DIAMOND)), "diamonds from the new edit");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void oldEffectIdsLoad(GameTestHelper helper) {
        Infusion read = Infusion.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("[\"thaumicinfusion:lux\",\"thaumaturgicinfusion:lux\",\"other:lux\"]")).getOrThrow();
        helper.assertTrue(read.effects().size() == 2 && read.has(ThaumaturgicInfusion.id("lux")), "old ids read as " + read);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void doubleSlabDropsOneInfusion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = infused(helper, Blocks.OAK_SLAB, "lux");
        use(helper, pos, new ItemStack(Items.OAK_SLAB), Direction.UP);
        helper.assertTrue(level.getBlockState(pos).getValue(SlabBlock.TYPE) == SlabType.DOUBLE, "slabs joined");
        helper.assertTrue(InfusionWorld.get(level, pos) != null, "a plain slab leaves the infusion in place");
        level.destroyBlock(pos, true);
        List<ItemStack> slabs = drops(level, pos, Items.OAK_SLAB);
        eq(helper, 2, count(slabs), "slabs");
        eq(helper, 1, count(slabs.stream().filter(s -> s.has(TIRegistry.INFUSION.get())).toList()), "infused slabs");
        helper.succeed();
    }

    private static void wand(GameTestHelper helper, BlockPos pos, ItemStack wand) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, pos, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
    }

    private static ItemStack newWand() {
        return new ItemStack(BuiltInRegistries.ITEM.getTagOrEmpty(TIRegistry.LINKING_TOOLS).iterator().next());
    }

    private static BlockPos infusedAt(GameTestHelper helper, BlockPos pos, Block block, String... effects) {
        helper.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
        InfusionWorld.place(helper.getLevel(), pos, block, infusion(effects), Direction.NORTH);
        return pos;
    }

    @GameTest(template = "empty")
    public static void relinkedPortalFreesOldPartner(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos a = infused(helper, Blocks.STONE, "iter");
        BlockPos b = infusedAt(helper, a.east(2), Blocks.STONE, "iter");
        BlockPos c = infusedAt(helper, a.south(2), Blocks.STONE, "iter");
        ItemStack wand = newWand();
        wand(helper, a, wand);
        wand(helper, b, wand);
        helper.assertTrue(InfusionWorld.get(level, a).entry().link().equals(Optional.of(b)), "first pair linked");
        wand(helper, c, wand);
        wand(helper, b, wand);
        helper.assertTrue(InfusionWorld.get(level, b).entry().link().equals(Optional.of(c)), "second pair linked");
        helper.assertTrue(InfusionWorld.get(level, c).entry().link().equals(Optional.of(b)), "second pair linked back");
        helper.assertTrue(InfusionWorld.get(level, a).entry().link().isEmpty(), "old partner unlinked");
        // A world saved with a one-way link: no travel either.
        InfusionWorld.update(level, a, e -> e.withLink(Optional.of(b)));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(a.getX() + 0.5, a.getY() + 1, a.getZ() + 0.5);
        new Behaviours.Portal(0).entityNear(level, a, InfusionWorld.get(level, a), player, 1);
        helper.assertTrue(player.getX() == a.getX() + 0.5, "one-way portal does not travel");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void linkFollowsTheInventory(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos link = infused(helper, Blocks.STONE, "permutatio");
        BlockPos store = infusedAt(helper, link.east(2), Blocks.STONE, "vacuos");
        ItemStack wand = newWand();
        wand(helper, store, wand);
        helper.assertTrue(wand.has(TIRegistry.LINK_TARGET.get()), "wand remembers a Vacuos block without a block entity");
        wand(helper, link, wand);
        var cache = BlockCapabilityCache.create(Capabilities.Item.BLOCK, level, link, null);
        helper.assertTrue(cache.getCapability() != null, "linked inventory answers");
        level.setBlockAndUpdate(store, Blocks.AIR.defaultBlockState());
        InfusionWorld.remove(level, store);
        helper.assertTrue(cache.getCapability() == null, "cached link dropped with the inventory");
        level.setBlockAndUpdate(store, Blocks.CHEST.defaultBlockState());
        helper.assertTrue(cache.getCapability() != null, "new chest found through the same cache");
        // Two blocks linked to each other must not loop.
        infusedAt(helper, store, Blocks.STONE, "permutatio");
        InfusionWorld.update(level, store, e -> e.withLink(Optional.of(link)));
        cache.getCapability();
        InfusionWorld.remove(level, store);
        InfusionWorld.remove(level, link);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void bestiaStopsOwnSpawner(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = infused(helper, Blocks.STONE, "bestia");
        AABB above = new AABB(pos.above()).inflate(1);
        for (boolean dark : new boolean[]{true, false})
            new Behaviours.Spawner(List.of(EntityType.ZOMBIE), 1, 1f, dark, 6).tick(level, pos, InfusionWorld.get(level, pos), 0);
        helper.assertTrue(level.getEntitiesOfClass(Zombie.class, above).isEmpty(), "no zombie on a Bestia block");
        infused(helper, Blocks.STONE, "lux");
        for (boolean dark : new boolean[]{true, false})
            new Behaviours.Spawner(List.of(EntityType.ZOMBIE), 1, 1f, dark, 6).tick(level, pos, InfusionWorld.get(level, pos), 0);
        helper.assertTrue(level.getEntitiesOfClass(Zombie.class, above).size() == 1, "zombie without Bestia");
        level.getEntitiesOfClass(Zombie.class, above).forEach(Zombie::discard);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void teleportFloorIsSafe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(0, 2, 0));
        for (Block bad : List.of(Blocks.MAGMA_BLOCK, Blocks.LAVA, Blocks.OAK_PRESSURE_PLATE)) {
            level.setBlock(pos, bad.defaultBlockState(), 2);
            helper.assertTrue(!Behaviours.RandomTeleport.safeFloor(level, pos), bad + " is not a landing spot");
        }
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        helper.assertTrue(Behaviours.RandomTeleport.safeFloor(level, pos), "stone is a landing spot");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void waterSourceTakesNothing(GameTestHelper helper) {
        BlockPos pos = infused(helper, Blocks.STONE, "aqua");
        eq(helper, 0, Port.fillWater(helper.getLevel(), pos, 1000), "water accepted");
        eq(helper, 1000, Port.drainWater(helper.getLevel(), pos, 1000), "water given");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void clearGlowingBlockKeepsItsLight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = infused(helper, TIRegistry.ESSENTIA_BLOCK.get(), "vitreus");
        helper.runAfterDelay(40, () -> {
            eq(helper, 15, level.getBrightness(LightLayer.BLOCK, pos), "block light");
            helper.succeed();
        });
    }
}
