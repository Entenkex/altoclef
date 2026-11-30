package adris.altoclef.commands;

import adris.altoclef.AltoClef;
import adris.altoclef.commandsystem.ArgParser;
import adris.altoclef.commandsystem.Command;
import adris.altoclef.tasks.L1_Actions.movement.TravelExploreTask;

/**
 * Runs {@link TravelExploreTask} on its own, to watch the heading choice (decision log: {@code explore}) without a
 * whole speedrun. Stop with {@code @stop}.
 */
public class ExploreCommand extends Command {
    public ExploreCommand() {
        super("explore", "Explores: keeps a heading, avoids water/lava/cliffs and visited land. Stop with @stop");
    }

    @Override
    protected void call(AltoClef mod, ArgParser parser) {
        mod.runUserTask(new TravelExploreTask("manual"), this::finish);
    }
}
