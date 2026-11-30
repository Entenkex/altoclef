package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.RegistryCrafting;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import net.minecraft.block.Block;

@TaskLayer(Layer.L3)
public class CollectBedTask extends CraftVariantTask {

    public static final Block[] BEDS = ItemHelper.itemsToBlocks(ItemHelper.BED);

    /**
     * Beds closer than this are mined instead of crafted.
     */
    private static final double NEARBY_BED_RANGE = 32;

    public CollectBedTask(int count) {
        super(ItemHelper.BED, count);
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        // Break beds from the world if that is faster: only nearby ones, or any if we can't craft one ourselves
        // (before: any bed the scanner had ever seen, so the bot walked ~150 blocks with 3 wool in its pocket).
        boolean bedNearby = mod.getBlockScanner().getNearestWithinRange(mod.getPlayer().getPos(), NEARBY_BED_RANGE, BEDS).isPresent();
        if (bedNearby || (!hasWoolForABed(mod) && mod.getBlockScanner().anyFound(BEDS))) {
            // Failure + blacklisting is encapsulated within THIS task
            return new MineAndCollectTask(new ItemTarget(ItemHelper.BED, 1), BEDS, MiningRequirement.HAND);
        }
        return super.onResourceTick(mod);
    }

    /** 3 wool of one colour. */
    private boolean hasWoolForABed(AltoClef mod) {
        return family(mod).map(family -> family.hasMaterialForOne(RegistryCrafting.inventoryAndGrid(mod))).orElse(false);
    }
}
