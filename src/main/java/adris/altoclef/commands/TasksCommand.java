package adris.altoclef.commands;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.commandsystem.ArgParser;
import adris.altoclef.commandsystem.Command;
import adris.altoclef.tasksystem.TaskSource;
import adris.altoclef.tasksystem.scheduler.Scheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The scheduler's last decision: what every task source wants and who controls the player.
 */
public class TasksCommand extends Command {

    public TasksCommand() {
        super("tasks", "Shows what every task source wants right now and which one is in control");
    }

    @Override
    protected void call(AltoClef mod, ArgParser parser) {
        Optional<Scheduler.Decision<TaskSource>> last = mod.getTaskRunner().getLastDecision();
        if (last.isEmpty() || !mod.getTaskRunner().isActive()) {
            mod.log("The bot is not running.");
        } else {
            Scheduler.Decision<TaskSource> decision = last.get();
            List<String> lines = new ArrayList<>();
            for (Scheduler.Candidate<TaskSource> c : decision.candidates()) {
                String mark = c.key() == decision.chosen() ? "> " : "  ";
                lines.add(mark + c.key().getName() + ": " + c.proposal());
            }
            Debug.logLines("Task sources (" + decision.reason() + "):", lines);
        }
        finish();
    }
}
