package adris.altoclef.services;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L1_Actions.entity.AbstractKillEntityTask;
import adris.altoclef.tasksystem.TaskSource;
import adris.altoclef.tasksystem.BackgroundService;
import baritone.api.BaritoneAPI;
import baritone.api.pathing.calc.IPath;
import baritone.api.pathing.movement.IMovement;
import baritone.pathing.movement.Movement;
import baritone.utils.BlockStateInterface;

import java.util.Optional;

public class PreEquipItemService implements BackgroundService {


    @Override
    public void tick() {
        update(AltoClef.getInstance());
    }

    private void update(AltoClef mod) {
        if (mod.getBotState().isEating()) return;

        TaskSource currentSource = mod.getTaskRunner().getCurrentTaskSource();
        if (currentSource == null) return;

        // we will need to place or break some blocks, do not pre-equip anything...
        Optional<IPath> pathOptional = mod.getClientBaritone().getPathingBehavior().getPath();
        if (pathOptional.isEmpty()) return;

        IPath path = pathOptional.get();

        // should this really be created each tick?
        BlockStateInterface bsi = new BlockStateInterface(BaritoneAPI.getProvider().getPrimaryBaritone().getPlayerContext());
        for (IMovement iMovement : path.movements()) {
            Movement movement = (Movement) iMovement;
            if (movement.toBreak(bsi).stream().anyMatch(pos -> mod.getWorld().getBlockState(pos).getBlock().getHardness() > 0)
                    || !movement.toPlace(bsi).isEmpty()) return;
        }

        // we are *probably* trying to kill sth, might as well equip sword
        if (currentSource.getTasks().stream().anyMatch(task -> task instanceof AbstractKillEntityTask)) {
            AbstractKillEntityTask.equipWeapon(mod);
        }

    }

    @Override
    public String getName() {
        return "pre-equip item chain";
    }
}
