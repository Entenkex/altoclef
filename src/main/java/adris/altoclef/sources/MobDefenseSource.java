package adris.altoclef.sources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.botstate.BotState;
import adris.altoclef.combat.DefenseConfig;
import adris.altoclef.combat.DefenseStall;
import adris.altoclef.combat.LoneFight;
import adris.altoclef.combat.SpawnerZones;
import adris.altoclef.diagnostics.Diagnostics;
import adris.altoclef.multiversion.versionedfields.Entities;
import adris.altoclef.services.MobDefenseService;
import adris.altoclef.tasks.L2_Processes.construction.ProjectileProtectionWallTask;
import adris.altoclef.tasks.L1_Actions.entity.KillEntitiesTask;
import adris.altoclef.tasks.L0_Primitives.CustomBaritoneGoalTask;
import adris.altoclef.tasks.L1_Actions.movement.DodgeProjectilesTask;
import adris.altoclef.tasks.L1_Actions.movement.RunAwayFromCreepersTask;
import adris.altoclef.tasks.L1_Actions.movement.RunAwayFromHostilesTask;
import adris.altoclef.tasks.L1_Actions.movement.RunAwayFromPositionTask;
import adris.altoclef.tasks.L4_Plans.speedrun.DragonBreathTracker;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.tasksystem.scheduler.Emergency;
import adris.altoclef.tasksystem.scheduler.Proposal;
import adris.altoclef.tasksystem.scheduler.Tier;
import adris.altoclef.util.helpers.*;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.boss.WitherEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.*;
import net.minecraft.entity.projectile.*;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.item.SwordItem;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

import java.util.*;

// TODO: Optimise shielding against spiders and skeletons

public class MobDefenseSource extends SingleTaskSource {
    private static final double DANGER_KEEP_DISTANCE = 30;
    private static final double CREEPER_KEEP_DISTANCE = 10;
    /** From this share of the fuse on, a creeper counts as "about to explode". */
    private static final float CREEPER_EMERGENCY_FUSE = 0.5f;
    private static final double ARROW_KEEP_DISTANCE_HORIZONTAL = 2;
    private static final double ARROW_KEEP_DISTANCE_VERTICAL = 10;
    private static final double SAFE_KEEP_DISTANCE = 8;
    private static final List<Class<? extends Entity>> ignoredMobs = List.of(Entities.WARDEN, WitherEntity.class, EndermanEntity.class, BlazeEntity.class,
            WitherSkeletonEntity.class, HoglinEntity.class, ZoglinEntity.class, PiglinBruteEntity.class, VindicatorEntity.class, MagmaCubeEntity.class);

    private final MobDefenseService service = new MobDefenseService(() -> this.runAwayTask != null);
    private final DragonBreathTracker dragonBreathTracker = new DragonBreathTracker();
    private CustomBaritoneGoalTask runAwayTask;
    private float prevHealth = 20;
    private boolean needsChangeOnAttack = false;
    private boolean buildingWall = false;
    // 24 blocks, 30 s quiet, leave for at most 20 s, avoid for 2 min
    private final DefenseStall stall = new DefenseStall(() -> DefenseConfig.get().stallSeconds.get() * 20L, 24, 600, 400, 2400);
    private DefenseStall.State lastStallState = DefenseStall.State.NORMAL;
    private boolean wasOnlyDefending = false;
    private Entity lockedOnEntity = null;

    private Proposal lastProposal = Proposal.NONE;

    public MobDefenseSource(TaskRunner runner) {
        super(runner);
        runner.addService(service);
        BotState state = runner.getMod().getBotState();
        state.provide(BotState.Flag.SHIELDING, service::isShielding);
        state.provide(BotState.Flag.ACROBATICS, () -> service.isDoingAcrobatics() || buildingWall);
        state.provide(BotState.Flag.PUTTING_OUT_FIRE, service::isPuttingOutFire);
    }

    private static int getDangerousnessScore(List<LivingEntity> toDealWithList) {
        int numberOfProblematicEntities = toDealWithList.size();
        for (LivingEntity toDealWith : toDealWithList) {
            if (toDealWith instanceof EndermanEntity || toDealWith instanceof SlimeEntity || toDealWith instanceof BlazeEntity) {

                numberOfProblematicEntities += 1;
            } else if (toDealWith instanceof DrownedEntity && toDealWith.getEquippedItems() == Items.TRIDENT) {
                // Drowned with tridents are also REALLY dangerous, maybe we should increase this??
                numberOfProblematicEntities += 5;
            }
        }
        return numberOfProblematicEntities;
    }

    @Override
    public Proposal propose() {
        lastProposal = proposeInner();
        prevHealth = AltoClef.getInstance().getPlayer().getHealth();
        return lastProposal;
    }

    private boolean escapeDragonBreath(AltoClef mod) {
        dragonBreathTracker.updateBreath(mod);
        for (BlockPos playerIn : WorldHelper.getBlocksTouchingPlayer()) {
            if (dragonBreathTracker.isTouchingDragonBreath(playerIn)) {
                return true;
            }
        }
        return false;
    }

    private Proposal proposeInner() {
        if (!AltoClef.inGame()) {
            return Proposal.NONE;
        }
        AltoClef mod = AltoClef.getInstance();
        buildingWall = false;
        DefenseStall.State stallState = updateStall(mod);

        if (service.phase() != MobDefenseService.Phase.OFF && needsChangeOnAttack
                && (mod.getPlayer().getHealth() < prevHealth || service.attackedLastTick())) {
            needsChangeOnAttack = false;
        }

        // The service ran this tick: it shields, hits and decides whether there is something more urgent than fighting.
        switch (service.phase()) {
            case OFF, SUPPRESSED -> {
                return Proposal.NONE;
            }
            case DANGEROUS_MOB -> {
                runAway(new RunAwayFromHostilesTask(DANGER_KEEP_DISTANCE, true));
                return Proposal.survival(0.70, "dangerous_mob").lingering();
            }
            case CREEPER -> {
                runAway(new RunAwayFromCreepersTask(CREEPER_KEEP_DISTANCE));
                float fuse = service.creeperFuse();
                if (fuse >= CREEPER_EMERGENCY_FUSE) return Proposal.emergency(Emergency.CREEPER);
                return Proposal.survival(0.5 + fuse * 0.5, "creeper").lingering();
            }
            case SHIELDING -> {
                return Proposal.survival(0.60, "shield");
            }
            case FREE -> {
            }
        }

        // Dodge projectiles
        if (mod.getPlayer().getHealth() <= 10 && !MobDefenseService.hasShield(mod)) {

            if (StorageHelper.getNumberOfThrowawayBlocks(mod) > 0 && !mod.getBotState().needsToEat()
                    && mod.getModSettings().isDodgeProjectiles() && service.isProjectileClose(mod)) {
                buildingWall = true;
                setTask(new ProjectileProtectionWallTask(mod));
                return Proposal.survival(0.65, "projectile_wall").lingering();
            }

            runAway(new DodgeProjectilesTask(ARROW_KEEP_DISTANCE_HORIZONTAL, ARROW_KEEP_DISTANCE_VERTICAL));
            return Proposal.survival(0.65, "dodge_projectiles").lingering();
        }
        // Dodge all mobs cause we boutta die son
        if (isInDanger(mod) && !escapeDragonBreath(mod) && !mod.getBotState().isEatingSuppressed()) {
            if (!mod.getBotState().hints().hasCombatTarget() || WorldHelper.isSurroundedByHostiles()) {
                runAway(new RunAwayFromHostilesTask(DANGER_KEEP_DISTANCE, true));
                return Proposal.survival(0.70, "in_danger").lingering();
            }
        }

        if (stallState == DefenseStall.State.LEAVE) {
            runAwayTask = null;
            needsChangeOnAttack = false;
            lockedOnEntity = null;
            BlockPos from = new BlockPos(MathHelper.floor(stall.anchorX()), mod.getPlayer().getBlockY(), MathHelper.floor(stall.anchorZ()));
            if (!(mainTask instanceof RunAwayFromPositionTask) || mainTask.isFinished()) {
                setTask(new RunAwayFromPositionTask(stall.leaveDistance() + 4, from));
            }
            return Proposal.survival(0.66, "leave_area").lingering();
        }

        boolean onlyDefend = stallState == DefenseStall.State.AVOID || SpawnerZones.current(mod).isPresent();
        if (onlyDefend != wasOnlyDefending) {
            wasOnlyDefending = onlyDefend;
            Diagnostics.note("defense", onlyDefend ? "Only defending here (spawner or stalled fight)" : "Fighting normally again",
                    Map.of("onlyDefend", onlyDefend, "stall", stallState.name()));
        }
        if (onlyDefend) {
            // The force field and the shield still work; chasing here never ends.
            needsChangeOnAttack = false;
            lockedOnEntity = null;
        }

        if (!onlyDefend && mod.getModSettings().shouldDealWithAnnoyingHostiles()) {
            // Deal with hostiles because they are annoying.
            List<LivingEntity> hostiles = mod.getEntityTracker().getHostiles();

            List<LivingEntity> toDealWithList = new ArrayList<>();

            synchronized (BaritoneHelper.MINECRAFT_LOCK) {
                for (LivingEntity hostile : hostiles) {
                    boolean isRangedOrPoisonous = (hostile instanceof SkeletonEntity
                            || hostile instanceof WitchEntity || hostile instanceof PillagerEntity
                            || hostile instanceof PiglinEntity || hostile instanceof StrayEntity
                            || hostile instanceof CaveSpiderEntity);
                    int annoyingRange = 10;

                    if (isRangedOrPoisonous) {
                        annoyingRange = 20;
                        if (!MobDefenseService.hasShield(mod)) {
                            annoyingRange = 35;
                        }
                    }

                    // Give each hostile a timer, if they're close for too long deal with them.
                    if (hostile.isInRange(mod.getPlayer(), annoyingRange) && LookHelper.seesPlayer(hostile, mod.getPlayer(), annoyingRange)) {

                        boolean isIgnored = false;
                        for (Class<? extends Entity> ignored : ignoredMobs) {
                            if (ignored.isInstance(hostile)) {
                                isIgnored = true;
                                break;
                            }
                        }

                        // do not go and "attack" these mobs, just hit them if on low HP, or they are close
                        if (isIgnored) {
                            if (mod.getPlayer().getHealth() <= 10) {
                                toDealWithList.add(hostile);
                            }
                        } else {
                            toDealWithList.add(hostile);
                        }
                    }
                }
            }

            // attack entities closest to the player first
            toDealWithList.sort(Comparator.comparingDouble((entity) -> mod.getPlayer().distanceTo(entity)));

            if (!toDealWithList.isEmpty()) {

                // Depending on our weapons/armor, we may choose to straight up kill hostiles if we're not dodging their arrows.
                SwordItem bestSword = getBestSword(mod);

                int armor = mod.getPlayer().getArmor();
                float damage = bestSword == null ? 0 : (bestSword.getMaterial().getAttackDamage()) + 1;

                int shield = MobDefenseService.hasShield(mod) && bestSword != null ? 3 : 0;

                int canDealWith = (int) Math.ceil((armor * 3.6 / 20.0) + (damage * 0.8) + (shield));

                if (canDealWith >= getDangerousnessScore(toDealWithList) || needsChangeOnAttack || isLoneFight(mod, toDealWithList)) {
                    // we just decided to attack, so we should either get it, or hit something before running away again
                    if (!(mainTask instanceof KillEntitiesTask)) {
                        needsChangeOnAttack = true;
                    }

                    // We can deal with it.
                    runAwayTask = null;
                    Entity toKill = toDealWithList.get(0);
                    lockedOnEntity = toKill;

                    setTask(killHostiles(mod, toKill));
                    return Proposal.survival(0.65, "kill").lingering();
                } else {
                    // We can't deal with it
                    runAway(new RunAwayFromHostilesTask(DANGER_KEEP_DISTANCE, true));
                    return Proposal.survival(0.80, "overwhelmed").lingering();
                }
            }
        }
        // By default, if we aren't "immediately" in danger but were running away, keep
        // running away until we're good.
        if (runAwayTask != null && !runAwayTask.isFinished()) {
            setTask(runAwayTask);
            // The creeper is no emergency any more once this point is reached.
            return lastProposal.wants() && lastProposal.priority().tier() == Tier.EMERGENCY
                    ? Proposal.survival(0.70, "keep_running").lingering() : lastProposal;
        } else {
            runAwayTask = null;
        }

        if (needsChangeOnAttack && lockedOnEntity != null && lockedOnEntity.isAlive()) {
            setTask(killHostiles(mod, lockedOnEntity));
            return Proposal.survival(0.65, "kill_locked_on").lingering();
        } else {
            needsChangeOnAttack = false;
            lockedOnEntity = null;
        }

        return Proposal.RELEASED;
    }

    private DefenseStall.State updateStall(AltoClef mod) {
        if (mod.getBotState().is(BotState.Flag.FARMING_MOBS)) {
            stall.reset();
            return DefenseStall.State.NORMAL;
        }
        boolean inControl = mod.getTaskRunner().getCurrentTaskSource() == this;
        DefenseStall.State state = stall.update(mod.getPlayer().getX(), mod.getPlayer().getZ(), inControl, mod.getBotState().tick());
        if (state == DefenseStall.State.LEAVE && lastStallState != DefenseStall.State.LEAVE) {
            Debug.logMessage("Fighting here for too long, leaving.");
            Diagnostics.note("defense_stalled", "Mob defense in control for too long around one place, leaving",
                    Map.of("x", stall.anchorX(), "z", stall.anchorZ()));
        }
        lastStallState = state;
        return state;
    }

    /** Only those that are hostile right now: by class alone it also went for calm endermen. */
    private static KillEntitiesTask killHostiles(AltoClef mod, Entity like) {
        return new KillEntitiesTask(entity -> EntityHelper.isProbablyHostileToPlayer(mod, entity), like.getClass());
    }

    /**
     * Runs the escape task and remembers the instance that actually runs: {@code setTask} keeps the running task when
     * the new one is equal, and "keep running until we're good" must check that one (it knows what it fled from),
     * not the fresh copy.
     */
    private void runAway(CustomBaritoneGoalTask task) {
        setTask(task);
        runAwayTask = mainTask instanceof CustomBaritoneGoalTask running && running.equals(task) ? running : task;
    }

    private static SwordItem getBestSword(AltoClef mod) {
        Item[] SWORDS = new Item[]{Items.NETHERITE_SWORD, Items.DIAMOND_SWORD, Items.IRON_SWORD, Items.GOLDEN_SWORD,
                Items.STONE_SWORD, Items.WOODEN_SWORD};

        SwordItem bestSword = null;
        for (Item item : SWORDS) {
            if (mod.getItemStorage().hasItem(item)) {
                bestSword = (SwordItem) item;
                break;
            }
        }
        return bestSword;
    }

    /** A grown up zombie and the like: slow, melee only, no trident. */
    private static boolean isEasy(LivingEntity mob) {
        return mob instanceof ZombieEntity && !(mob instanceof ZombifiedPiglinEntity) && !mob.isBaby()
                && mob.getMainHandStack().isEmpty() && !mob.hasVehicle();
    }

    private boolean isLoneFight(AltoClef mod, List<LivingEntity> mobs) {
        int easy = (int) mobs.stream().filter(MobDefenseSource::isEasy).count();
        return LoneFight.fight(mobs.size(), easy, mod.getPlayer().getHealth(), mainTask instanceof KillEntitiesTask,
                DefenseConfig.get().loneFightHealth.get());
    }

    private boolean isInDanger(AltoClef mod) {
        boolean witchNearby = mod.getEntityTracker().entityFound(WitchEntity.class);

        float health = mod.getPlayer().getHealth();
        if (health <= 10 && !witchNearby) {
            return true;
        }
        if (mod.getPlayer().hasStatusEffect(StatusEffects.WITHER) ||
                (mod.getPlayer().hasStatusEffect(StatusEffects.POISON) && !witchNearby)) {
            return true;
        }
        if (WorldHelper.isVulnerable()) {
            // If hostile mobs are nearby...
            try {
                ClientPlayerEntity player = mod.getPlayer();
                List<LivingEntity> hostiles = mod.getEntityTracker().getHostiles();

                List<LivingEntity> close = new ArrayList<>();
                synchronized (BaritoneHelper.MINECRAFT_LOCK) {
                    for (LivingEntity entity : hostiles) {
                        if (entity.isInRange(player, SAFE_KEEP_DISTANCE)
                                && !mod.getBehaviour().shouldExcludeFromForcefield(entity)
                                && EntityHelper.isAngryAtPlayer(mod, entity)) {
                            close.add(entity);
                        }
                    }
                }
                return !close.isEmpty() && !isLoneFight(mod, close);
            } catch (Exception e) {
                Debug.logWarning("Weird multithread exception. Will fix later. " + e.getMessage());
            }
        }
        return false;
    }

    @Override
    protected void onStop() {
        super.onStop();
        service.stop();
    }

    @Override
    public boolean isActive() {
        // We're always checking for mobs
        return true;
    }

    @Override
    protected void onTaskFinish(AltoClef mod) {
        // Task is done, so I guess we move on?
    }

    @Override
    public String getName() {
        return "Mob Defense";
    }
}