package adris.altoclef.chains;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.multiversion.versionedfields.Entities;
import adris.altoclef.services.MobDefenseService;
import adris.altoclef.tasks.construction.ProjectileProtectionWallTask;
import adris.altoclef.tasks.entity.KillEntitiesTask;
import adris.altoclef.tasks.movement.CustomBaritoneGoalTask;
import adris.altoclef.tasks.movement.DodgeProjectilesTask;
import adris.altoclef.tasks.movement.RunAwayFromCreepersTask;
import adris.altoclef.tasks.movement.RunAwayFromHostilesTask;
import adris.altoclef.tasks.speedrun.DragonBreathTracker;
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

import java.util.*;

// TODO: Optimise shielding against spiders and skeletons

public class MobDefenseChain extends SingleTaskChain {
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
    private Entity targetEntity;
    private CustomBaritoneGoalTask runAwayTask;
    private float prevHealth = 20;
    private boolean needsChangeOnAttack = false;
    private boolean buildingWall = false;
    private Entity lockedOnEntity = null;

    private Proposal lastProposal = Proposal.NONE;

    public MobDefenseChain(TaskRunner runner) {
        super(runner);
        runner.addService(service);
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

            if (StorageHelper.getNumberOfThrowawayBlocks(mod) > 0 && !mod.getFoodChain().needsToEat()
                    && mod.getModSettings().isDodgeProjectiles() && service.isProjectileClose(mod)) {
                buildingWall = true;
                setTask(new ProjectileProtectionWallTask(mod));
                return Proposal.survival(0.65, "projectile_wall").lingering();
            }

            runAway(new DodgeProjectilesTask(ARROW_KEEP_DISTANCE_HORIZONTAL, ARROW_KEEP_DISTANCE_VERTICAL));
            return Proposal.survival(0.65, "dodge_projectiles").lingering();
        }
        // Dodge all mobs cause we boutta die son
        if (isInDanger(mod) && !escapeDragonBreath(mod) && !mod.getFoodChain().isShouldStop()) {
            if (targetEntity == null || WorldHelper.isSurroundedByHostiles()) {
                runAway(new RunAwayFromHostilesTask(DANGER_KEEP_DISTANCE, true));
                return Proposal.survival(0.70, "in_danger").lingering();
            }
        }

        if (mod.getModSettings().shouldDealWithAnnoyingHostiles()) {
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

                if (canDealWith >= getDangerousnessScore(toDealWithList) || needsChangeOnAttack) {
                    // we just decided to attack, so we should either get it, or hit something before running away again
                    if (!(mainTask instanceof KillEntitiesTask)) {
                        needsChangeOnAttack = true;
                    }

                    // We can deal with it.
                    runAwayTask = null;
                    Entity toKill = toDealWithList.get(0);
                    lockedOnEntity = toKill;

                    setTask(new KillEntitiesTask(toKill.getClass()));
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
            setTask(new KillEntitiesTask(lockedOnEntity.getClass()));
            return Proposal.survival(0.65, "kill_locked_on").lingering();
        } else {
            needsChangeOnAttack = false;
            lockedOnEntity = null;
        }

        return Proposal.RELEASED;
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

                synchronized (BaritoneHelper.MINECRAFT_LOCK) {
                    for (Entity entity : hostiles) {
                        if (entity.isInRange(player, SAFE_KEEP_DISTANCE)
                                && !mod.getBehaviour().shouldExcludeFromForcefield(entity)
                                && EntityHelper.isAngryAtPlayer(mod, entity)) {
                            return true;
                        }
                    }
                }
            } catch (Exception e) {
                Debug.logWarning("Weird multithread exception. Will fix later. " + e.getMessage());
            }
        }
        return false;
    }

    public void setTargetEntity(Entity entity) {
        targetEntity = entity;
    }

    public void resetTargetEntity() {
        targetEntity = null;
    }

    public boolean isShielding() {
        return service.isShielding();
    }

    public void setForceFieldRange(double range) {
        service.setForceFieldRange(range);
    }

    public void resetForceField() {
        service.setForceFieldRange(Double.POSITIVE_INFINITY);
    }

    public boolean isDoingAcrobatics() {
        return service.isDoingAcrobatics() || buildingWall;
    }

    public boolean isPuttingOutFire() {
        return service.isPuttingOutFire();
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