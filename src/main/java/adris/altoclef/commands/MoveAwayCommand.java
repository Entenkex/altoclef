package adris.altoclef.commands;

import adris.altoclef.AltoClef;
import adris.altoclef.commandsystem.ArgParser;
import adris.altoclef.commandsystem.Command;
import adris.altoclef.commandsystem.args.IntArg;
import adris.altoclef.commandsystem.exception.CommandException;
import adris.altoclef.tasks.L0_Primitives.MoveAwayTask;

/**
 * Runs {@link MoveAwayTask} on its own: walk to a dry spot at least {@code radius} blocks away.
 */
public class MoveAwayCommand extends Command {
    public MoveAwayCommand() {
        super("moveaway", "Moves to a dry land spot at least <radius> blocks away", new IntArg("radius"));
    }

    @Override
    protected void call(AltoClef mod, ArgParser parser) throws CommandException {
        mod.runUserTask(new MoveAwayTask(parser.get(Integer.class)), this::finish);
    }
}
