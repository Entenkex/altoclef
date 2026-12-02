package adris.altoclef.tasksystem.layers;

/**
 * How abstract a task is (docs/task-architecture.md 2.5). A task only creates tasks of its own or a lower layer.
 */
public enum Layer {
    /** One input: click a slot, interact with a block, a raw Baritone goal. */
    L0,
    /** Basic actions: go somewhere, mine or place one block, attack, pick up, move items between slots. */
    L1,
    /** Processes with what is there: craft, smelt, store, loot, trade, place a small structure, search an area. */
    L2,
    /** Goals: obtain an item, get to a dimension, be equipped. */
    L3,
    /** Plans: shopping list, speedrun. */
    L4
}
