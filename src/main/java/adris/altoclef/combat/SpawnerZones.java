package adris.altoclef.combat;

import adris.altoclef.AltoClef;
import adris.altoclef.botstate.BotState;
import adris.altoclef.multiversion.versionedfields.Blocks;
import net.minecraft.util.math.BlockPos;

import java.util.Optional;

/**
 * Where spawners keep making mobs (normal and trial spawners the block scanner knows).
 */
public final class SpawnerZones {

    private SpawnerZones() {
    }

    /** The spawner whose zone the player is in; empty if the bot is there to farm mobs or the setting is off. */
    public static Optional<BlockPos> current(AltoClef mod) {
        DefenseConfig config = DefenseConfig.get();
        if (!config.onlyDefendNearSpawners.get() || mod.getBotState().is(BotState.Flag.FARMING_MOBS)) return Optional.empty();
        return mod.getBlockScanner().getNearestWithinRange(mod.getPlayer().getPos(), config.spawnerRange.get(),
                        Blocks.SPAWNER, Blocks.TRIAL_SPAWNER)
                .filter(pos -> mod.getBlockScanner().isBlockAtPosition(pos, Blocks.SPAWNER, Blocks.TRIAL_SPAWNER));
    }
}
