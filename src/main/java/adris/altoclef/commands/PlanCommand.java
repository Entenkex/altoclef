package adris.altoclef.commands;

import adris.altoclef.AltoClef;
import adris.altoclef.commandsystem.ArgParser;
import adris.altoclef.commandsystem.Command;
import adris.altoclef.commandsystem.args.ItemTargetArg;
import adris.altoclef.commandsystem.args.ListArg;
import adris.altoclef.commandsystem.exception.CommandException;
import adris.altoclef.diagnostics.Diagnostics;
import adris.altoclef.planning.Offer;
import adris.altoclef.planning.ResourceInfo;
import adris.altoclef.planning.ShoppingPlan;
import adris.altoclef.planning.ShoppingPlanner;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.ShoppingPlans;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Shows the shopping list for some items, without doing anything (docs/shopping-list.md).
 */
public class PlanCommand extends Command {

    private static final String[] PICKAXES = {"", "wooden", "stone", "iron", "diamond"};

    public PlanCommand() throws CommandException {
        super("plan", "Show what is needed for items, without getting them",
                new ListArg<>(new ItemTargetArg("stack"), "items"));
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void call(AltoClef mod, ArgParser parser) throws CommandException {
        List<ItemTarget> items = parser.get(List.class);
        if (!AltoClef.inGame()) {
            logUserError("Join a world first (needs the inventory)");
        } else if (items == null || items.isEmpty()) {
            logUserError("You must specify at least one item!");
        } else {
            show(ShoppingPlans.plan(mod, items));
            showOffers(ShoppingPlans.planWithOffers(mod, items), ShoppingPlans.plan(mod, items));
        }
        finish();
    }

    private void show(ShoppingPlan plan) {
        if (plan.steps().isEmpty()) {
            logLines("§aPlan: nothing to do, everything is in the inventory", List.of());
            return;
        }
        List<String> lines = new ArrayList<>();
        lines.add("§7  To collect: §f" + counts(plan.raw()));
        int number = 1;
        for (ShoppingPlan.Step step : plan.steps()) lines.add("§7  " + number++ + ". " + describe(step, true));
        for (String problem : plan.problems()) lines.add("§c  " + problem);
        logLines("§aPlan: " + plan.steps().size() + " steps" + (plan.isComplete() ? "" : "§c (incomplete)"), lines);
    }

    /** Where there is more than one way, and the plan that takes the cheapest ones (not carried out yet). */
    private void showOffers(ShoppingPlanner.Priced priced, ShoppingPlan plan) {
        if (priced.offers().isEmpty()) return;
        List<String> lines = new ArrayList<>();
        Map<String, Object> fields = new java.util.LinkedHashMap<>();
        priced.offers().forEach((name, offers) -> {
            List<String> parts = new ArrayList<>();
            for (Offer offer : offers) parts.add((parts.isEmpty() ? "§a" : "§7") + describe(offer));
            lines.add("§7  §f" + offers.get(0).count() + " " + name + "§7: " + String.join("§7, ", parts));
            fields.put(name, offers.stream().map(PlanCommand::describe).toList());
        });
        if (!priced.plan().steps().equals(plan.steps())) {
            lines.add("§7  Cheapest, to collect: §f" + counts(priced.plan().raw()));
            int number = 1;
            for (ShoppingPlan.Step step : priced.plan().steps()) lines.add("§7  " + number++ + ". " + describe(step, true));
        }
        for (String problem : priced.plan().problems()) lines.add("§c  " + problem);
        logLines("§aWays (ticks):", lines);
        Diagnostics.note("plan_offers", "Plan with offers", Map.of("offers", fields, "toCollect", priced.plan().raw()));
    }

    private static String describe(Offer offer) {
        String cost = offer.isPossible() ? String.valueOf(Math.round(offer.cost())) : "not possible";
        String from = offer.recipe() == null ? "" : " " + shortName(offer.recipe());
        return offer.way().kind().name().toLowerCase(java.util.Locale.ROOT) + from + " " + cost + (offer.known() || !offer.isPossible() ? "" : " (search)");
    }

    /** @param colors with chat colours */
    static String describe(ShoppingPlan.Step step, boolean colors) {
        StringBuilder line = new StringBuilder("§b").append(step.kind().name().toLowerCase(java.util.Locale.ROOT))
                .append(" §f").append(step.count()).append(' ').append(step.name()).append("§7");
        if (!step.uses().isEmpty()) line.append(" from ").append(counts(step.uses()));
        if (step.station() != null) line.append(step.places() ? ", places " : " at ").append(shortName(step.station()));
        if (step.tier() > 0) line.append(", ").append(PICKAXES[step.tier()]).append(" pickaxe");
        for (String tool : step.tools()) line.append(", with ").append(shortName(tool));
        if (step.dimension() != null && step.kind() != ResourceInfo.Kind.SMITH && !step.dimension().equals("OVERWORLD")) {
            line.append(", §e").append(step.dimension());
        }
        return colors ? line.toString() : line.toString().replaceAll("§.", "");
    }

    private static String counts(Map<String, Integer> counts) {
        if (counts.isEmpty()) return "nothing";
        List<String> parts = new ArrayList<>();
        counts.forEach((key, n) -> parts.add(n + " " + shortName(key)));
        return String.join(", ", parts);
    }

    private static String shortName(String key) {
        return key.startsWith("@") ? key.substring(1) : key.startsWith("minecraft:") ? key.substring("minecraft:".length()) : key;
    }
}
