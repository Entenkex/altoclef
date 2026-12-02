package adris.altoclef.tasks.L1_Actions.movement;

import adris.altoclef.tasks.L0_Primitives.CustomBaritoneGoalTask;
import adris.altoclef.AltoClef;
import adris.altoclef.multiversion.FoodComponentWrapper;
import adris.altoclef.multiversion.item.ItemVer;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.progresscheck.MovementProgressChecker;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import baritone.api.pathing.goals.Goal;
import baritone.api.utils.Rotation;
import baritone.api.utils.input.Input;
import baritone.pathing.movement.MovementHelper;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.*;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

@TaskLayer(Layer.L1)
public class EscapeFromLavaTask extends CustomBaritoneGoalTask {

    private final float strength;
    private static final int MAX_WATER_TICKS = 15;
    private static final int WATER_COOLDOWN_TICKS = 40;
    private static final Direction[] SUPPORTS = {Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP};

    private static final int STUCK_TICKS = 10;
    private static final int STUCK_TICKS_PATHING = 40;
    private static final int KEEP_YAW_TICKS = 15;

    private boolean holdingToEat = false;
    private Vec3d stuckAnchor = null;
    private int stuckTicks = 0;
    private boolean steppingAway = false;
    private float stepYaw = 0;
    private int keepYawTicks = 0;
    private int waterTicks = 0;
    private int waterCooldown = 0;
    private BlockPos lastAimed = null;
    private BlockPos waterPlacedPos = null;
    private final Predicate<BlockPos> avoidPlacingRiskyBlock;

    public EscapeFromLavaTask(AltoClef mod,float strength) {
        this.strength = strength;
        avoidPlacingRiskyBlock = (blockPos -> mod.getPlayer().getBoundingBox().intersects(new Box(blockPos))
                && (mod.getWorld().getBlockState(mod.getPlayer().getBlockPos().down()).getBlock() == Blocks.LAVA || mod.getPlayer().isInLava()));
    }


    public EscapeFromLavaTask(AltoClef mod) {
        this(mod, 100);
    }

    @Override
    protected void onStart() {
        AltoClef mod = AltoClef.getInstance();
        holdingToEat = false;
        stuckAnchor = null;
        stuckTicks = 0;
        steppingAway = false;
        waterTicks = 0;
        waterCooldown = 0;
        lastAimed = null;
        waterPlacedPos = null;

        mod.getBehaviour().push();
        mod.getClientBaritone().getExploreProcess().onLostControl();
        mod.getClientBaritone().getCustomGoalProcess().onLostControl();
        mod.getBehaviour().allowSwimThroughLava(true);
        // Encourage placing of all blocks!
        mod.getBehaviour().setBlockPlacePenalty(0);
        mod.getBehaviour().setBlockBreakAdditionalPenalty(0); // Normally 2
        // do NOT ever wander
        checker = new MovementProgressChecker((int) Float.POSITIVE_INFINITY);

        // avoid trying to place block right under us if there is lava
        mod.getExtraBaritoneSettings().avoidBlockPlace(avoidPlacingRiskyBlock);
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();

        if (tryPlaceWater(mod)) {
            setDebugState("putting water into the lava");
            return null;
        }

        // Only swim up when we are really in it: on the ground next to lava (isInLava() is already true if the edge of the
        // hitbox touches it) jumping on the spot lands in it again and again.
        Vec3d playerPos = mod.getPlayer().getPos();
        BlockPos feetBlock = new BlockPos(MathHelper.floor(playerPos.x), MathHelper.floor(playerPos.y + 0.2), MathHelper.floor(playerPos.z));
        if (isLavaBlock(mod, feetBlock) || isLavaBlock(mod, feetBlock.down())) {
            mod.getInputControls().hold(Input.JUMP);
        } else {
            mod.getInputControls().release(Input.JUMP);
        }
        mod.getInputControls().hold(Input.SPRINT);

        if (stepAwayIfStuck(mod)) {
            setDebugState("stepping away from lava");
            return null;
        }

        // Eating slows us down to 20 %, so only once we are out and still burning. The key must not stay down when
        // there is nothing to eat: it raises the shield, which slows us down just as much.
        Optional<Item> food = calculateFood(mod);
        if (!mod.getPlayer().isInLava() && food.isPresent() && mod.getPlayer().getHungerManager().getFoodLevel() < 20
                && !mod.getPlayer().isBlocking()) {
            mod.getSlotHandler().forceEquipItem(new Item[]{food.get()}, true);
            mod.getInputControls().hold(Input.CLICK_RIGHT);
            holdingToEat = true;
        } else {
            releaseEatKey(mod);
        }

        // Sprint through lava + jump, it's faster
        if (mod.getPlayer().isInLava() || mod.getWorld().getBlockState(mod.getPlayer().getBlockPos().down()).getBlock() == Blocks.LAVA) {

            setDebugState("run away from lava");

            BlockPos steppingPos = mod.getPlayer().getSteppingPos();
            if (!mod.getWorld().getBlockState(steppingPos.east()).getBlock().equals(Blocks.LAVA) ||
                    !mod.getWorld().getBlockState(steppingPos.west()).getBlock().equals(Blocks.LAVA) ||
                    !mod.getWorld().getBlockState(steppingPos.south()).getBlock().equals(Blocks.LAVA) ||
                    !mod.getWorld().getBlockState(steppingPos.north()).getBlock().equals(Blocks.LAVA) ||
                    !mod.getWorld().getBlockState(steppingPos.east().north()).getBlock().equals(Blocks.LAVA) ||
                    !mod.getWorld().getBlockState(steppingPos.east().south()).getBlock().equals(Blocks.LAVA) ||
                    !mod.getWorld().getBlockState(steppingPos.west().north()).getBlock().equals(Blocks.LAVA) ||
                    !mod.getWorld().getBlockState(steppingPos.west().south()).getBlock().equals(Blocks.LAVA)) {

                return super.onTick();
            }

            if (mod.getPlayer().isBlocking()) {
                mod.log("want to place block, trying to stop shielding...");
                mod.getInputControls().release(Input.CLICK_RIGHT);
            }

            for (float pitch = 25; pitch < 90; pitch += 1f) {
                for (float yaw = -180; yaw < 180; yaw += 1f) {
                    HitResult result = raycast(mod, 4, pitch, yaw);
                    if (result.getType() == HitResult.Type.BLOCK) {
                        BlockHitResult blockHitResult = (BlockHitResult) result;
                        BlockPos pos = blockHitResult.getBlockPos();

                        if (pos.getY() > mod.getPlayer().getSteppingPos().getY()) continue;

                        Direction facing = blockHitResult.getSide();

                        if (facing == Direction.UP) continue;
                        LookHelper.lookAt(new Rotation(yaw,pitch));

                        if (mod.getItemStorage().hasItem(Items.NETHERRACK)) {
                            mod.getSlotHandler().forceEquipItem(Items.NETHERRACK);
                        } else {
                            mod.getSlotHandler().forceEquipItem(mod.getClientBaritoneSettings().acceptableThrowawayItems.value.toArray(new Item[0]));
                        }
                        mod.log(pos+"");
                        mod.log(facing+"");


                        mod.getInputControls().tryPress(Input.CLICK_RIGHT);
                        return null;
                    }
                }
            }

        }

        return super.onTick();
    }

    /**
     * Baritone sometimes has nothing to do ("at goal") while we still touch lava with the edge of our hitbox
     * (2026-11-29: on soul sand beside a lava lake, burned to death in 16 s without moving). Then walk by hand.
     */
    private boolean stepAwayIfStuck(AltoClef mod) {
        Vec3d pos = mod.getPlayer().getPos();
        double dx = stuckAnchor == null ? 99 : pos.x - stuckAnchor.x;
        double dz = stuckAnchor == null ? 99 : pos.z - stuckAnchor.z;
        if (dx * dx + dz * dz > 0.7 * 0.7) {
            stuckAnchor = pos;
            stuckTicks = 0;
            if (steppingAway) {
                steppingAway = false;
                mod.getInputControls().release(Input.MOVE_FORWARD);
            }
            return false;
        }
        // Soul sand and lava are slow: give a running path more time than "nothing to do".
        int limit = mod.getClientBaritone().getPathingBehavior().isPathing() ? STUCK_TICKS_PATHING : STUCK_TICKS;
        stuckTicks++;
        if (!steppingAway && stuckTicks < limit) return false;

        // Keep a direction for a while, choosing anew every tick just wobbles.
        if (!steppingAway || --keepYawTicks <= 0 || walkCost(mod, pos, stepYaw) >= 10) {
            double bestCost = Double.POSITIVE_INFINITY;
            for (int i = 0; i < 16; i++) {
                float yaw = i * 22.5f - 180;
                double cost = walkCost(mod, pos, yaw);
                if (cost < bestCost) {
                    bestCost = cost;
                    stepYaw = yaw;
                }
            }
            keepYawTicks = KEEP_YAW_TICKS;
        }
        steppingAway = true;
        mod.getClientBaritone().getPathingBehavior().requestPause();
        releaseEatKey(mod);
        LookHelper.lookAt(new Rotation(stepYaw, 0));
        mod.getInputControls().hold(Input.MOVE_FORWARD);
        if (mod.getPlayer().horizontalCollision) mod.getInputControls().hold(Input.JUMP);
        return true;
    }

    /** How bad the next blocks in this direction are: lava, walls, holes. */
    private static double walkCost(AltoClef mod, Vec3d pos, float yaw) {
        Vec3d dir = LookHelper.toVec3d(new Rotation(yaw, 0)).multiply(1, 0, 1).normalize();
        int feetY = MathHelper.floor(pos.y + 0.2);
        double cost = 0;
        for (double d = 0.6; d < 2.5; d += 0.6) {
            Vec3d p = pos.add(dir.multiply(d));
            BlockPos feet = new BlockPos(MathHelper.floor(p.x), feetY, MathHelper.floor(p.z));
            if (isLavaBlock(mod, feet) || isLavaBlock(mod, feet.up())) cost += 10;
            if (isLavaBlock(mod, feet.down())) cost += 8;
            else if (!WorldHelper.isSolidBlock(feet.down()) && !WorldHelper.isSolidBlock(feet.down(2))) cost += 4;
            if (WorldHelper.isSolidBlock(feet.up())) cost += 12;
            else if (WorldHelper.isSolidBlock(feet)) cost += 2;
        }
        return cost;
    }

    private void releaseEatKey(AltoClef mod) {
        if (holdingToEat || mod.getPlayer().isBlocking()) {
            mod.getInputControls().release(Input.CLICK_RIGHT);
            holdingToEat = false;
        }
    }

    /** Where this task poured water on solid ground, so that the bucket can be filled again later. */
    public Optional<BlockPos> getWaterPlacedPos() {
        return Optional.ofNullable(waterPlacedPos);
    }

    /**
     * Replaces the lava we are in with water: faster than running, and it puts out the fire.
     *
     * @return true if this tick is used for aiming / pouring
     */
    private boolean tryPlaceWater(AltoClef mod) {
        if (!mod.getPlayer().isInLava() || !mod.getModSettings().shouldExtinguishSelfWithWater()
                || mod.getWorld().getDimension().ultrawarm() || !mod.getItemStorage().hasItem(Items.WATER_BUCKET)) {
            return false;
        }
        if (waterCooldown > 0) {
            waterCooldown--;
            return false;
        }
        Optional<WaterSpot> spot = findWaterSpot(mod);
        // Too deep or nothing to pour against (yet): keep swimming up and out.
        if (spot.isEmpty()) return false;
        if (++waterTicks > MAX_WATER_TICKS) {
            waterTicks = 0;
            waterCooldown = WATER_COOLDOWN_TICKS;
            return false;
        }

        mod.getClientBaritone().getPathingBehavior().requestPause();
        mod.getInputControls().release(Input.JUMP);
        mod.getInputControls().release(Input.SPRINT);
        // While the key is down for eating / blocking, a click does nothing.
        mod.getInputControls().release(Input.CLICK_RIGHT);
        holdingToEat = false;
        LookHelper.lookAt(spot.get().look());
        boolean equipped = mod.getSlotHandler().forceEquipItem(new Item[]{Items.WATER_BUCKET}, true);
        if (equipped && !mod.getPlayer().isUsingItem() && spot.get().cell().equals(lastAimed)) {
            mod.getInputControls().tryPress(Input.CLICK_RIGHT);
            boolean onGround = spot.get().side() == Direction.UP;
            waterPlacedPos = onGround ? spot.get().cell() : null;
        }
        lastAimed = spot.get().cell();
        return true;
    }

    private record WaterSpot(BlockPos cell, Direction side, Rotation look) {
    }

    /**
     * A lava block we touch at the surface (lava above it would flow down and turn the water into stone around our
     * head), with a solid block to pour against.
     */
    private Optional<WaterSpot> findWaterSpot(AltoClef mod) {
        BlockPos feet = mod.getPlayer().getBlockPos();
        Set<BlockPos> cells = new LinkedHashSet<>(List.of(feet.up(), feet));
        for (BlockPos touching : WorldHelper.getBlocksTouchingPlayer()) cells.add(touching.toImmutable());
        for (BlockPos cell : cells) {
            if (!isLavaBlock(mod, cell) || isLavaBlock(mod, cell.up())) continue;
            for (Direction toSupport : SUPPORTS) {
                BlockPos support = cell.offset(toSupport);
                if (!WorldHelper.isSolidBlock(support) || WorldHelper.isInteractableBlock(support)) continue;
                Direction side = toSupport.getOpposite();
                Optional<Rotation> look = LookHelper.getReach(support, side);
                if (look.isEmpty()) continue;
                // The bucket pours onto the side we hit, so it has to be this one.
                HitResult hit = raycast(mod, 4.5, look.get().getPitch(), look.get().getYaw());
                if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                        && block.getBlockPos().equals(support) && block.getSide() == side) {
                    return Optional.of(new WaterSpot(cell, side, look.get()));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean isLavaBlock(AltoClef mod, BlockPos pos) {
        return mod.getWorld().getBlockState(pos).getBlock() == Blocks.LAVA;
    }

    // similar to FoodSource
    // TODO add config for this
    private Optional<Item> calculateFood(AltoClef mod) {
        Item bestFood = null;
        double bestFoodScore = Double.NEGATIVE_INFINITY;
        ClientPlayerEntity player = mod.getPlayer();

        float hunger = player != null ? player.getHungerManager().getFoodLevel() : 20;
        float saturation = player != null ? player.getHungerManager().getSaturationLevel() : 20;
        // Get best food item + calculate food total
        for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            if (ItemVer.isFood(stack)) {
                //screw that, we are in lava, eat whatever we can
                // Ignore protected items
               // if (!ItemHelper.canThrowAwayStack(mod, stack)) continue;

                // Ignore spider eyes
                if (stack.getItem() == Items.SPIDER_EYE) {
                    continue;
                }

                float score = getScore(stack, hunger, saturation);
                if (score > bestFoodScore) {
                    bestFoodScore = score;
                    bestFood = stack.getItem();
                }
            }
        }

        return Optional.ofNullable(bestFood);
    }

    private static float getScore(ItemStack stack, float hunger, float saturation) {
        FoodComponentWrapper food = ItemVer.getFoodComponent(stack.getItem());

        assert food != null;
        float hungerIfEaten = Math.min(hunger + food.getHunger(), 20);
        float saturationIfEaten = Math.min(hungerIfEaten, saturation + food.getSaturationModifier());
        float gainedSaturation = (saturationIfEaten - saturation);

        float hungerNotFilled = 20 - hungerIfEaten;
        float saturationGoodScore = gainedSaturation * 10;
        float hungerNotFilledPenalty = hungerNotFilled * 2;

        float score = saturationGoodScore - hungerNotFilledPenalty;

        if (stack.getItem() == Items.ROTTEN_FLESH) {
            score = 0;
        }
        return score;
    }


    public HitResult raycast(AltoClef mod,double maxDistance, float pitch, float yaw) {
        Vec3d cameraPos = mod.getPlayer().getCameraPosVec(MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(true));
        Vec3d rotationVector = getRotationVector(pitch,yaw);

        Vec3d vec3d3 = cameraPos.add(rotationVector.x * maxDistance, rotationVector.y * maxDistance, rotationVector.z * maxDistance);
        return mod.getPlayer().getWorld()
                .raycast(
                        new RaycastContext(
                                cameraPos, vec3d3, RaycastContext.ShapeType.OUTLINE,
                                false ? RaycastContext.FluidHandling.ANY : RaycastContext.FluidHandling.NONE, mod.getPlayer()
                        )
                );
    }
    protected final Vec3d getRotationVector(float pitch, float yaw) {
        float f = pitch * (float) (Math.PI / 180.0);
        float g = -yaw * (float) (Math.PI / 180.0);
        float h = MathHelper.cos(g);
        float i = MathHelper.sin(g);
        float j = MathHelper.cos(f);
        float k = MathHelper.sin(f);
        return new Vec3d((double)(i * j), (double)(-k), (double)(h * j));
    }


    @Override
    protected void onStop(Task interruptTask) {
        AltoClef mod = AltoClef.getInstance();

        mod.getBehaviour().pop();
        mod.getInputControls().release(Input.JUMP);
        mod.getInputControls().release(Input.SPRINT);
        mod.getInputControls().release(Input.MOVE_FORWARD);
        mod.getInputControls().release(Input.CLICK_RIGHT);

        // remove our custom place avoider
        synchronized (mod.getExtraBaritoneSettings().getPlaceMutex()) {
            mod.getExtraBaritoneSettings().getPlaceAvoiders().remove(avoidPlacingRiskyBlock);
        }
    }

    @Override
    protected Goal newGoal(AltoClef mod) {
        return new EscapeFromLavaGoal();
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof EscapeFromLavaTask;
    }

    @Override
    public boolean isFinished() {
        ClientPlayerEntity player = AltoClef.getInstance().getPlayer();

        return !player.isInLava() && !player.isOnFire();
    }

    @Override
    protected String toDebugString() {
        return "Escaping lava";
    }

    private class EscapeFromLavaGoal implements Goal {

        private static boolean isLava(int x, int y, int z) {
            if (MinecraftClient.getInstance().world == null) return false;
            return MovementHelper.isLava(MinecraftClient.getInstance().world.getBlockState(new BlockPos(x, y, z)));
        }

        private static boolean isLavaAdjacent(int x, int y, int z) {
            return isLava(x + 1, y, z) || isLava(x - 1, y, z) || isLava(x, y, z + 1) || isLava(x, y, z - 1)
                    || isLava(x + 1, y, z - 1) || isLava(x + 1, y, z + 1) || isLava(x - 1, y, z - 1)
                    || isLava(x - 1, y, z + 1);
        }

        private static boolean isWater(int x, int y, int z) {
            if (MinecraftClient.getInstance().world == null) return false;
            return MovementHelper.isWater(MinecraftClient.getInstance().world.getBlockState(new BlockPos(x, y, z)));
        }

        @Override
        public boolean isInGoal(int x, int y, int z) {
            // Also one block lower: on a block that is not full height (soul sand) the hitbox reaches into the lava beside it.
            return !isLava(x, y, z) && !isLavaAdjacent(x, y, z) && !isLava(x, y - 1, z) && !isLavaAdjacent(x, y - 1, z);
        }

        @Override
        public double heuristic(int x, int y, int z) {
            if (isLava(x, y, z)) {
                return strength;
            } else if (isLavaAdjacent(x, y, z) || isLava(x, y - 1, z) || isLavaAdjacent(x, y - 1, z)) {
                return strength * 0.5f;
            }
            if (isWater(x, y, z)) {
                return -100;
            }
            return 0;
        }
    }
}
