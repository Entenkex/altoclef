package adris.altoclef.sources;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L1_Actions.DoToClosestBlockTask;
import adris.altoclef.tasks.L0_Primitives.InteractWithBlockTask;
import adris.altoclef.tasks.L1_Actions.construction.PutOutFireTask;
import adris.altoclef.tasks.L1_Actions.movement.EscapeFromLavaTask;
import adris.altoclef.tasks.L1_Actions.movement.GetToBlockTask;
import adris.altoclef.tasks.L0_Primitives.SafeRandomShimmyTask;
import adris.altoclef.services.WorldSurvivalService;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.tasksystem.scheduler.Emergency;
import adris.altoclef.tasksystem.scheduler.Proposal;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.time.TimerGame;
import baritone.api.utils.Rotation;
import baritone.api.utils.input.Input;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.Optional;

public class WorldSurvivalSource extends SingleTaskSource {

    private final TimerGame wasInLavaTimer = new TimerGame(1);
    private final WorldSurvivalService service = new WorldSurvivalService();

    /** Water we poured and want back; waits while lava still touches it. */
    private BlockPos _extinguishWaterPosition;
    private final TimerGame waterPickupTimeout = new TimerGame(15);

    public WorldSurvivalSource(TaskRunner runner) {
        super(runner);
        runner.addService(service);
    }

    @Override
    protected void onTaskFinish(AltoClef mod) {

    }

    @Override
    public Proposal propose() {
        if (!AltoClef.inGame()) return Proposal.NONE;

        AltoClef mod = AltoClef.getInstance();

        // Lava Escape
        if (isInLavaOhShit(mod) && mod.getBehaviour().shouldEscapeLava()) {
            setTask(new EscapeFromLavaTask(mod));
            if (mainTask instanceof EscapeFromLavaTask escape) {
                escape.getWaterPlacedPos().ifPresent(this::rememberWater);
            }
            return Proposal.emergency(Emergency.LAVA);
        }

        // Fire escape
        if (isInFire(mod)) {
            setTask(new DoToClosestBlockTask(PutOutFireTask::new, Blocks.FIRE, Blocks.SOUL_FIRE));
            return Proposal.emergency(Emergency.FIRE);
        }

        // Extinguish with water
        if (mod.getModSettings().shouldExtinguishSelfWithWater()) {
            if (!(mainTask instanceof EscapeFromLavaTask && isCurrentlyRunning(mod)) && mod.getPlayer().isOnFire() && !mod.getPlayer().hasStatusEffect(StatusEffects.FIRE_RESISTANCE) && !mod.getWorld().getDimension().ultrawarm()) {
                // Extinguish ourselves
                if (mod.getItemStorage().hasItem(Items.WATER_BUCKET)) {
                    BlockPos targetWaterPos = mod.getPlayer().getBlockPos();
                    if (WorldHelper.isSolidBlock(targetWaterPos.down()) && WorldHelper.canPlace(targetWaterPos)) {
                        Optional<Rotation> reach = LookHelper.getReach(targetWaterPos.down(), Direction.UP);
                        if (reach.isPresent()) {
                            mod.getClientBaritone().getLookBehavior().updateTarget(reach.get(), true);
                            if (mod.getClientBaritone().getPlayerContext().isLookingAt(targetWaterPos.down())) {
                                if (mod.getSlotHandler().forceEquipItem(Items.WATER_BUCKET)) {
                                    rememberWater(targetWaterPos);
                                    mod.getInputControls().tryPress(Input.CLICK_RIGHT);
                                    setTask(null);
                                    return Proposal.survival(0.90, "extinguish");
                                }
                            }
                        }
                    }
                }
                setTask(new DoToClosestBlockTask(GetToBlockTask::new, Blocks.WATER));
                return Proposal.survival(0.90, "extinguish");
            } else if (_extinguishWaterPosition != null) {
                if (shouldForgetWater(mod)) {
                    _extinguishWaterPosition = null;
                } else if (mod.getItemStorage().hasItem(Items.BUCKET) && !isLavaTouching(mod, _extinguishWaterPosition)) {
                    // Pick up the water
                    setTask(new InteractWithBlockTask(new ItemTarget(Items.BUCKET, 1), Direction.UP, _extinguishWaterPosition.down(), true));
                    return Proposal.survival(0.58, "pick_up_water");
                }
            }
        }

        if (service.isStuckInPortal()) {
            // We're stuck inside a portal, so get out.
            // Don't allow breaking while we're inside the portal.
            // The shimmy ends after a few seconds; still in the portal, so start over (in another direction).
            if (mainTask instanceof SafeRandomShimmyTask && mainTask.isFinished()) setTask(null);
            setTask(new SafeRandomShimmyTask(1));
            return Proposal.survival(0.59, "stuck_in_portal");
        }

        return Proposal.NONE;
    }

    private void rememberWater(BlockPos pos) {
        if (pos.equals(_extinguishWaterPosition)) return;
        _extinguishWaterPosition = pos;
        waterPickupTimeout.reset();
    }

    private boolean shouldForgetWater(AltoClef mod) {
        return waterPickupTimeout.elapsed()
                || mod.getWorld().getBlockState(_extinguishWaterPosition).getBlock() != Blocks.WATER
                || !_extinguishWaterPosition.isWithinDistance(mod.getPlayer().getPos(), 12);
    }

    /**
     * Scooping up the water would let this lava flow back in. Lava next to the water turns to obsidian a moment after
     * pouring, so this is a reason to wait, not to give up the bucket; lava further away is too slow to matter.
     */
    private static boolean isLavaTouching(AltoClef mod, BlockPos center) {
        for (BlockPos pos : BlockPos.iterate(center.add(-1, 0, -1), center.add(1, 1, 1))) {
            if (mod.getWorld().getBlockState(pos).getBlock() == Blocks.LAVA) return true;
        }
        return false;
    }

    private boolean isInLavaOhShit(AltoClef mod) {
        if (mod.getPlayer().isInLava() && !mod.getPlayer().hasStatusEffect(StatusEffects.FIRE_RESISTANCE)) {
            wasInLavaTimer.reset();
            return true;
        }
        return mod.getPlayer().isOnFire() && !wasInLavaTimer.elapsed();
    }

    private boolean isInFire(AltoClef mod) {
        if (mod.getPlayer().isOnFire() && !mod.getPlayer().hasStatusEffect(StatusEffects.FIRE_RESISTANCE)) {
            for (BlockPos pos : WorldHelper.getBlocksTouchingPlayer()) {
                Block b = mod.getWorld().getBlockState(pos).getBlock();
                if (b instanceof AbstractFireBlock) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public String getName() {
        return "Misc World Survival Chain";
    }

    @Override
    public boolean isActive() {
        // Always check for survival.
        return true;
    }

    @Override
    protected void onStop() {
        super.onStop();
    }
}
