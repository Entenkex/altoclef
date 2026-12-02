package adris.altoclef.commands;

import adris.altoclef.AltoClef;
import adris.altoclef.commandsystem.ArgParser;
import adris.altoclef.commandsystem.Command;
import adris.altoclef.planning.ResourceInfo;
import adris.altoclef.planning.ShoppingPlan;
import adris.altoclef.planning.ShoppingPlanner;
import adris.altoclef.util.ShoppingPlans;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Plans every catalogue entry from an empty inventory and lists those the planner can't work out
 * (report in altoclef/plan_check.txt). See docs/shopping-list.md.
 */
public class PlanCheckCommand extends Command {

    private static final Path REPORT = Paths.get("altoclef", "plan_check.txt");
    private static final int MAX_SHOWN = 12;

    public PlanCheckCommand() {
        super("plancheck", "Check the shopping list planner with every catalogue entry");
    }

    @Override
    protected void call(AltoClef mod, ArgParser parser) {
        if (!AltoClef.inGame()) {
            logUserError("Join a world first (needs its recipes)");
            finish();
            return;
        }
        long start = System.nanoTime();
        List<String> lines = new ArrayList<>();
        StringBuilder report = new StringBuilder("# Plan for 1 of each catalogue entry, empty inventory, nothing placed\n\n");
        int problems = 0;
        Map<ResourceInfo, ShoppingPlan> plans = ShoppingPlans.planEverything(mod);
        for (Map.Entry<ResourceInfo, ShoppingPlan> entry : plans.entrySet()) {
            ShoppingPlan plan = entry.getValue();
            report.append(plan.isComplete() ? "ok       " : "PROBLEM  ").append(entry.getKey().name())
                    .append(" (").append(entry.getKey().kind()).append(")\n    collect: ").append(plan.raw()).append('\n');
            for (ShoppingPlan.Step step : plan.steps()) report.append("    ").append(PlanCommand.describe(step, false)).append('\n');
            for (String problem : plan.problems()) report.append("    ! ").append(problem).append('\n');
            if (!plan.isComplete() && problems++ < MAX_SHOWN) {
                lines.add("§c  " + entry.getKey().name() + "§7: " + String.join("; ", plan.problems()));
            }
        }
        long planMs = (System.nanoTime() - start) / 1_000_000;
        long offersStart = System.nanoTime();
        Map<ResourceInfo, ShoppingPlanner.Priced> pricedPlans = ShoppingPlans.priceEverything(mod);
        long offersMs = (System.nanoTime() - offersStart) / 1_000_000;
        int worse = 0;
        report.append("\n# With offers: not complete although the plan without is, or another way\n\n");
        for (Map.Entry<ResourceInfo, ShoppingPlan> entry : plans.entrySet()) {
            ShoppingPlan priced = pricedPlans.get(entry.getKey()).plan();
            boolean isWorse = entry.getValue().isComplete() && !priced.isComplete();
            if (isWorse) worse++;
            if (isWorse || !priced.raw().equals(entry.getValue().raw())) {
                report.append(isWorse ? "PROBLEM  " : "other    ").append(entry.getKey().name()).append(": ").append(entry.getValue().raw())
                        .append(" -> ").append(priced.raw()).append(' ').append(String.join("; ", priced.problems())).append('\n');
            }
        }
        lines.add((worse == 0 ? "§7" : "§c") + "With offers: " + worse + " worse (" + offersMs + " ms)");
        if (problems > MAX_SHOWN) lines.add("§7  ... and " + (problems - MAX_SHOWN) + " more");
        try {
            Files.createDirectories(REPORT.getParent());
            Files.writeString(REPORT, report.toString(), StandardCharsets.UTF_8);
            lines.add("§7Details: " + REPORT.toAbsolutePath());
        } catch (IOException e) {
            logUserError("Could not write " + REPORT + ": " + e.getMessage());
        }
        logLines("§aPlanned " + plans.size() + " entries, " + (problems == 0 ? "" : "§c") + problems + " with problems§7 ("
                + planMs + " ms)", lines);
        finish();
    }
}
