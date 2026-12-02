package adris.altoclef;

import adris.altoclef.tasks.L3_Goals.resources.ObtainTask;
import adris.altoclef.tasks.L3_Goals.resources.CarveThenCollectTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectBedTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectBlazeRodsTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectBucketLiquidTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectCocoaBeansTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectCropTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectEggsTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectFlintTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectFlowerTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectGoldIngotTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectGoldNuggetsTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectHoneycombTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectIronIngotTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectMagmaCreamTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectMilkTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectObsidianTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectSaplingsTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectStrippedLogTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectWoolTask;
import adris.altoclef.tasks.L3_Goals.resources.CraftVariantTask;
import adris.altoclef.tasks.L3_Goals.resources.GetSmithingTemplateTask;
import adris.altoclef.tasks.L3_Goals.resources.KillAndLootTask;
import adris.altoclef.tasks.L3_Goals.resources.KillEndermanTask;
import adris.altoclef.tasks.L3_Goals.resources.MineAndCollectTask;
import adris.altoclef.tasks.L3_Goals.resources.ShearAndCollectBlockTask;
import adris.altoclef.planning.ResourceInfo;
import adris.altoclef.planning.ResourceInfo.Kind;
import adris.altoclef.multiversion.versionedfields.Blocks;
import adris.altoclef.multiversion.versionedfields.Entities;
import adris.altoclef.multiversion.versionedfields.Items;
import adris.altoclef.tasks.L3_Goals.resources.CraftInInventoryTask;
import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.tasks.L3_Goals.resources.CraftInTableTask;
import adris.altoclef.tasks.L2_Processes.smelting.SmeltInFurnaceTask;
import adris.altoclef.tasks.L2_Processes.crafting.UpgradeInSmithingTableTask;
import adris.altoclef.tasks.L3_Goals.squashed.CataloguedResourceTask;
import adris.altoclef.util.*;
import adris.altoclef.util.helpers.ItemHelper;
import net.minecraft.block.Block;
import net.minecraft.block.CropBlock;
import net.minecraft.block.MapColor;
import net.minecraft.entity.mob.*;
import net.minecraft.entity.passive.*;
import net.minecraft.item.Item;
import net.minecraft.util.DyeColor;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Contains a hardcoded list of ALL obtainable resources.
 * <p>
 * Most resources correspond to a single item, but some resources (like "log" or "door") include a range of items.
 * <p>
 * Call `TaskCatalogue.getItemTask` to return a task given a resource key.
 * Call `TaskCatalogue.getSquashedItemTask` to return a task that gets multiple resources, combining their steps.
 */
@SuppressWarnings({"rawtypes"})
public class TaskCatalogue {

    private static final HashMap<String, Item[]> nameToItemMatches = new HashMap<>();
    private static final HashMap<String, CataloguedResource> nameToResourceTask = new HashMap<>();
    private static final HashMap<String, String> nameToOriginal = new HashMap<>();
    private static final HashMap<Item, CataloguedResource> itemToResourceTask = new HashMap<>();
    private static final HashSet<Item> resourcesObtainable = new HashSet<>();
    private static final Map<String, Item> craftedEntries = new TreeMap<>();
    private static final Map<String, Item> smeltedEntries = new TreeMap<>();

    public static void init() {
        nameToItemMatches.keySet();
    }

    static {
        /// DEFINE RESOURCE TASKS HERE
        {

            /// RAW RESOURCES
            mine("log", MiningRequirement.HAND, ItemHelper.LOG, ItemHelper.LOG).anyDimension();
            // #logs_that_burn: without it charcoal asked for one wood type (acacia, the alphabetically first).
            mine("overworld_log", MiningRequirement.HAND, ItemHelper.OVERWORLD_LOG, ItemHelper.OVERWORLD_LOG);
            woodTasks("log", wood -> wood.log, (wood, count) -> new MineAndCollectTask(wood.log, count, new Block[]{Block.getBlockFromItem(wood.log)}, MiningRequirement.HAND), true, Kind.MINE);
            mine("dirt", MiningRequirement.HAND, new Block[]{Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.DIRT_PATH}, Items.DIRT);
            mine("cobblestone", MiningRequirement.WOOD, new Block[]{Blocks.STONE, Blocks.COBBLESTONE}, Items.COBBLESTONE);
            mine("cobbled_deepslate", MiningRequirement.WOOD, new Block[]{Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE}, Items.COBBLED_DEEPSLATE);
            // Any stone for stone tools / furnaces (#stone_tool_materials, #stone_crafting_materials): mine whatever
            // is closest, like "log". Without it the recipe picked blackstone and sent the bot to the nether.
            mine("stone_tool_materials", MiningRequirement.WOOD,
                    new Block[]{Blocks.STONE, Blocks.COBBLESTONE, Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE, Blocks.BLACKSTONE},
                    Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.BLACKSTONE).anyDimension();
            mine("andesite", MiningRequirement.WOOD, Blocks.ANDESITE, Items.ANDESITE);
            mine("granite", MiningRequirement.WOOD, Blocks.GRANITE, Items.GRANITE);
            mine("diorite", MiningRequirement.WOOD, Blocks.DIORITE, Items.DIORITE);
            mine("calcite", MiningRequirement.WOOD, Blocks.CALCITE, Items.CALCITE);
            mine("tuff", MiningRequirement.WOOD, Blocks.TUFF, Items.TUFF);
            mine("netherrack", MiningRequirement.WOOD, Blocks.NETHERRACK, Items.NETHERRACK).forceDimension(Dimension.NETHER);
            mine("magma_block", MiningRequirement.WOOD, Blocks.MAGMA_BLOCK, Items.MAGMA_BLOCK).forceDimension(Dimension.NETHER);
            mine("blackstone", MiningRequirement.WOOD, Blocks.BLACKSTONE, Items.BLACKSTONE).forceDimension(Dimension.NETHER);
            mine("basalt", MiningRequirement.WOOD, Blocks.BASALT, Items.BASALT).forceDimension(Dimension.NETHER);
            mine("soul_sand", Items.SOUL_SAND).forceDimension(Dimension.NETHER);
            mine("soul_soil", Items.SOUL_SOIL).forceDimension(Dimension.NETHER);
            mine("glowstone_dust", Blocks.GLOWSTONE, Items.GLOWSTONE_DUST).forceDimension(Dimension.NETHER);
            mine("coal", MiningRequirement.WOOD, new Block[]{Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE}, Items.COAL);
            mine("raw_iron", MiningRequirement.STONE, new Block[]{Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE}, Items.RAW_IRON);
            mine("raw_gold", MiningRequirement.IRON, new Block[]{Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE}, Items.RAW_GOLD);
            mine("raw_copper", MiningRequirement.STONE, new Block[]{Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE}, Items.RAW_COPPER);
            mine("diamond", MiningRequirement.IRON, new Block[]{Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE}, Items.DIAMOND);
            mine("emerald", MiningRequirement.IRON, new Block[]{Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE}, Items.EMERALD);
            mine("redstone", MiningRequirement.IRON, new Block[]{Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE}, Items.REDSTONE);
            mine("lapis_lazuli", MiningRequirement.STONE, new Block[]{Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE}, Items.LAPIS_LAZULI);
            alias("lapis", "lapis_lazuli");
            mine("amethyst_shard", MiningRequirement.WOOD, Blocks.AMETHYST_CLUSTER, Items.AMETHYST_SHARD);
            mine("pointed_dripstone", MiningRequirement.WOOD, Blocks.POINTED_DRIPSTONE, Items.POINTED_DRIPSTONE);
            mine("sand", Blocks.SAND, Items.SAND);
            mine("red_sand", Blocks.RED_SAND, Items.RED_SAND);
            mine("gravel", Blocks.GRAVEL, Items.GRAVEL);
            mine("clay_ball", Blocks.CLAY, Items.CLAY_BALL);
            mine("ancient_debris", MiningRequirement.DIAMOND, Blocks.ANCIENT_DEBRIS, Items.ANCIENT_DEBRIS).forceDimension(Dimension.NETHER);
            mine("gilded_blackstone", MiningRequirement.STONE, Blocks.GILDED_BLACKSTONE, Items.GILDED_BLACKSTONE).forceDimension(Dimension.NETHER);
            mine("oak_sapling", Blocks.OAK_LEAVES, Items.OAK_SAPLING);
            mine("spruce_sapling", Blocks.SPRUCE_LEAVES, Items.SPRUCE_SAPLING);
            mine("birch_sapling", Blocks.BIRCH_LEAVES, Items.BIRCH_SAPLING);
            mine("jungle_sapling", Blocks.JUNGLE_LEAVES, Items.JUNGLE_SAPLING);
            mine("acacia_sapling", Blocks.ACACIA_LEAVES, Items.ACACIA_SAPLING);
            mine("dark_oak_sapling", Blocks.DARK_OAK_LEAVES, Items.DARK_OAK_SAPLING);
            mine("mangrove_propagule", Blocks.MANGROVE_PROPAGULE, Items.MANGROVE_PROPAGULE);
            mine("cherry_sapling", Blocks.CHERRY_LEAVES, Items.CHERRY_SAPLING);
            simple("sapling", ItemHelper.SAPLINGS, CollectSaplingsTask::new);
            obtained("sandstone", Items.SANDSTONE).plannedAs(Kind.CRAFT).dontMineIfPresent().alsoMined(MiningRequirement.WOOD, Blocks.SANDSTONE);
            obtained("red_sandstone", Items.RED_SANDSTONE).plannedAs(Kind.CRAFT).dontMineIfPresent().alsoMined(MiningRequirement.WOOD, Blocks.RED_SANDSTONE);
            obtained("coarse_dirt", Items.COARSE_DIRT).plannedAs(Kind.CRAFT).dontMineIfPresent().alsoMined(MiningRequirement.HAND, Blocks.COARSE_DIRT);
            obtained("amethyst_block", Items.AMETHYST_BLOCK).plannedAs(Kind.CRAFT).dontMineIfPresent().alsoMined(MiningRequirement.WOOD, Blocks.AMETHYST_BLOCK);
            obtained("dripstone_block", Items.DRIPSTONE_BLOCK).plannedAs(Kind.CRAFT).dontMineIfPresent().alsoMined(MiningRequirement.WOOD, Blocks.DRIPSTONE_BLOCK);
            simple("flint", Items.FLINT, CollectFlintTask::new);
            simple("obsidian", Items.OBSIDIAN, CollectObsidianTask::new).planned(Kind.MINE, MiningRequirement.DIAMOND).dontMineIfPresent();
            simple("wool", ItemHelper.WOOL, CollectWoolTask::new);
            simple("egg", Items.EGG, CollectEggsTask::new);
            mob("bone", Items.BONE, SkeletonEntity.class, 1);
            mob("gunpowder", Items.GUNPOWDER, CreeperEntity.class, 1);
            simple("ender_pearl", Items.ENDER_PEARL, KillEndermanTask::new).plannedAs(Kind.MOB);
            mob("spider_eye", Items.SPIDER_EYE, SpiderEntity.class, 1 / 3.0);
            mob("leather", Items.LEATHER, CowEntity.class, 1);
            mob("feather", Items.FEATHER, ChickenEntity.class, 1);
            mob("rotten_flesh", Items.ROTTEN_FLESH, ZombieEntity.class, 1);
            mob("rabbit_foot", Items.RABBIT_FOOT, RabbitEntity.class, 0.1).searched(6000);
            mob("rabbit_hide", Items.RABBIT_HIDE, RabbitEntity.class, 0.5).searched(6000);
            mob("slime_ball", Items.SLIME_BALL, SlimeEntity.class, 1);
            mob("wither_skeleton_skull", Items.WITHER_SKELETON_SKULL, WitherSkeletonEntity.class, 0.025).forceDimension(Dimension.NETHER);
            mob("ink_sac", Items.INK_SAC, SquidEntity.class, 2); // Warning, this probably won't work.
            mob("glow_ink_sac", Items.GLOW_INK_SAC, Entities.GLOW_SQUID, 2); // Warning, this probably won't work.
            mob("string", Items.STRING, SpiderEntity.class, 1); // Warning, this probably won't work.
            mine("sugar_cane", Items.SUGAR_CANE);
            mine("brown_mushroom", MiningRequirement.HAND, new Block[]{Blocks.BROWN_MUSHROOM, Blocks.BROWN_MUSHROOM_BLOCK}, Items.BROWN_MUSHROOM);
            mine("red_mushroom", MiningRequirement.HAND, new Block[]{Blocks.RED_MUSHROOM, Blocks.RED_MUSHROOM_BLOCK}, Items.RED_MUSHROOM);
            mine("mushroom", MiningRequirement.HAND, new Block[]{Blocks.BROWN_MUSHROOM, Blocks.BROWN_MUSHROOM_BLOCK, Blocks.RED_MUSHROOM, Blocks.RED_MUSHROOM_BLOCK}, Items.BROWN_MUSHROOM, Items.RED_MUSHROOM);
            mine("melon_slice", MiningRequirement.HAND, Blocks.MELON, Items.MELON_SLICE).searched(20_000);
            mine("pumpkin", MiningRequirement.HAND, Blocks.PUMPKIN, Items.PUMPKIN).searched(8000);
            mine("bell", MiningRequirement.WOOD, Blocks.BELL, Items.BELL);
            mine("nether_wart", MiningRequirement.HAND, Blocks.NETHER_WART, Items.NETHER_WART).forceDimension(Dimension.NETHER);
            mine("crimson_fungus", MiningRequirement.HAND, Blocks.CRIMSON_FUNGUS, Items.CRIMSON_FUNGUS).forceDimension(Dimension.NETHER);
            mine("warped_fungus", MiningRequirement.HAND, Blocks.WARPED_FUNGUS, Items.WARPED_FUNGUS).forceDimension(Dimension.NETHER);
            mine("crimson_roots", MiningRequirement.HAND, Blocks.CRIMSON_ROOTS, Items.CRIMSON_ROOTS).forceDimension(Dimension.NETHER);
            mine("warped_roots", MiningRequirement.HAND, Blocks.WARPED_ROOTS, Items.WARPED_ROOTS).forceDimension(Dimension.NETHER);
            mine("weeping_vines", MiningRequirement.HAND, Blocks.WEEPING_VINES, Items.WEEPING_VINES).forceDimension(Dimension.NETHER);
            mine("twisting_vines", MiningRequirement.HAND, Blocks.TWISTING_VINES, Items.TWISTING_VINES).forceDimension(Dimension.NETHER);
            mine("nether_wart_block", MiningRequirement.HAND, Blocks.NETHER_WART_BLOCK, Items.NETHER_WART_BLOCK).forceDimension(Dimension.NETHER);
            mine("warped_wart_block", MiningRequirement.HAND, Blocks.WARPED_WART_BLOCK, Items.WARPED_WART_BLOCK).forceDimension(Dimension.NETHER);
            mine("shroomlight", MiningRequirement.HAND, Blocks.SHROOMLIGHT, Items.SHROOMLIGHT).forceDimension(Dimension.NETHER);
            simple("blaze_rod", Items.BLAZE_ROD, CollectBlazeRodsTask::new).plannedAs(Kind.MOB).forceDimension(Dimension.NETHER); // Not super simple tbh lmao
            //simple("quartz", Items.QUARTZ, CollectQuartzTask::new);
            mine("quartz", MiningRequirement.WOOD, Blocks.NETHER_QUARTZ_ORE, Items.QUARTZ).forceDimension(Dimension.NETHER);
            simple("cocoa_beans", Items.COCOA_BEANS, CollectCocoaBeansTask::new).searched(20_000);
            shear("cobweb", Blocks.COBWEB, Items.COBWEB).dontMineIfPresent();
            colorfulTasks("wool", color -> color.wool, (color, count) -> new CollectWoolTask(color.color, count), Kind.OTHER);
            // Misc greenery
            shear("leaves", ItemHelper.itemsToBlocks(ItemHelper.LEAVES), ItemHelper.LEAVES).dontMineIfPresent();
            for (CataloguedResource resource : woodTasks(
                    "leaves",
                    woodItems -> woodItems.leaves,
                    (woodItems, count) -> {
                        if (woodItems.isNetherWood()) {
                            // Nether "leaves" aren't sheared, they can simply be mined.
                            return new MineAndCollectTask(woodItems.leaves, count, new Block[]{Block.getBlockFromItem(woodItems.leaves)}, MiningRequirement.HAND).forceDimension(Dimension.NETHER);
                        } else {
                            return new ShearAndCollectBlockTask(woodItems.leaves, count, Block.getBlockFromItem(woodItems.leaves));
                        }
                    })
            ) {
                resource.dontMineIfPresent();
            }
            mine("bamboo", Blocks.BAMBOO, Items.BAMBOO);
            shear("vine", Blocks.VINE, Items.VINE).dontMineIfPresent();
            shear("grass", Blocks.SHORT_GRASS, Items.SHORT_GRASS).dontMineIfPresent();
            shear("lily_pad", Blocks.LILY_PAD, Items.LILY_PAD).dontMineIfPresent();
            shear("tall_grass", Blocks.TALL_GRASS, Items.TALL_GRASS).dontMineIfPresent();
            shear("fern", Blocks.FERN, Items.FERN).dontMineIfPresent();
            shear("large_fern", Blocks.LARGE_FERN, Items.LARGE_FERN).dontMineIfPresent();
            shear("dead_bush", Blocks.DEAD_BUSH, Items.DEAD_BUSH).dontMineIfPresent();
            shear("glow_lichen", Blocks.GLOW_LICHEN, Items.GLOW_LICHEN).dontMineIfPresent();
            // Flowers
            simple("flower", ItemHelper.FLOWER, CollectFlowerTask::new);
            mine("allium", Items.ALLIUM);
            mine("azure_bluet", Items.AZURE_BLUET);
            mine("blue_orchid", Items.BLUE_ORCHID);
            mine("cactus", Items.CACTUS);
            mine("cornflower", Items.CORNFLOWER);
            mine("dandelion", Items.DANDELION);
            mine("lilac", Items.LILAC);
            mine("lily_of_the_valley", Items.LILY_OF_THE_VALLEY);
            mine("orange_tulip", Items.ORANGE_TULIP);
            mine("oxeye_daisy", Items.OXEYE_DAISY);
            mine("pink_tulip", Items.PINK_TULIP);
            mine("poppy", Items.POPPY);
            mine("peony", Items.PEONY);
            mine("red_tulip", Items.RED_TULIP);
            mine("rose_bush", Items.ROSE_BUSH);
            mine("sunflower", Items.SUNFLOWER);
            mine("white_tulip", Items.WHITE_TULIP);
            // Crops
            obtained("wheat", Items.WHEAT).plannedAs(Kind.CROP).growsAs(Blocks.WHEAT).replantedWith(Items.WHEAT_SEEDS);
            crop("carrot", Items.CARROT, Blocks.CARROTS, Items.CARROT);
            crop("potato", Items.POTATO, Blocks.POTATOES, Items.POTATO);
            crop("poisonous_potato", Items.POISONOUS_POTATO, Blocks.POTATOES, Items.POTATO);
            crop("beetroot", Items.BEETROOT, Blocks.BEETROOTS, Items.BEETROOT_SEEDS);
            mine("wheat_seeds", MiningRequirement.HAND, new Block[]{Blocks.SHORT_GRASS, Blocks.TALL_GRASS}, Items.WHEAT_SEEDS);
            crop("beetroot_seeds", Items.BEETROOT_SEEDS, Blocks.BEETROOTS, Items.BEETROOT_SEEDS);


            // MATERIALS
            //mine("netherite_upgrade_smithing_template", MiningRequirement.HAND, Blocks.CHEST, Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE).forceDimension(Dimension.NETHER);
            simple("netherite_upgrade_smithing_template", Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, GetSmithingTemplateTask::new);
            alias("netherite_upgrade", "netherite_upgrade_smithing_template");
            obtained("planks", ItemHelper.PLANKS).plannedAs(Kind.CRAFT).dontMineIfPresent();
            // Per tree.
            for (CataloguedResource planks : woodTasks("planks", wood -> wood.planks, (wood, count) -> new ObtainTask(wood.prefix + "_planks", count), true)) {
                planks.plannedAs(Kind.CRAFT).dontMineIfPresent();
            }
            simple("stripped_logs", ItemHelper.STRIPPED_LOGS, CollectStrippedLogTask::new).dontMineIfPresent();
            for (CataloguedResource woodCatalogue : woodTasks("stripped_logs", wood -> wood.strippedLog,
                    (wood, count) -> new CollectStrippedLogTask(wood.strippedLog, count))) {
                woodCatalogue.dontMineIfPresent();
            }
            // crafted("stick", Items.STICK);
            obtained("stick", Items.STICK).plannedAs(Kind.CRAFT);
            smelted("stone", Items.STONE).dontMineIfPresent();
            smelted("deepslate", Items.DEEPSLATE).dontMineIfPresent();
            smelted("smooth_stone", Items.SMOOTH_STONE);
            smelted("smooth_quartz", Items.SMOOTH_QUARTZ);
            smelted("smooth_basalt", Items.SMOOTH_BASALT);
            smelted("glass", Items.GLASS).dontMineIfPresent();
            simple("iron_ingot", Items.IRON_INGOT, CollectIronIngotTask::new).plannedAs(Kind.SMELT).forceDimension(Dimension.OVERWORLD);
            smelted("copper_ingot", Items.COPPER_INGOT);
            smelted("charcoal", Items.CHARCOAL);
            smelted("brick", Items.BRICK);
            smelted("nether_brick", Items.NETHER_BRICK);
            smelted("green_dye", Items.GREEN_DYE);
            simple("gold_ingot", Items.GOLD_INGOT, CollectGoldIngotTask::new).plannedAs(Kind.SMELT).anyDimension(); // accounts for nether too
            crafted("iron_block", Items.IRON_BLOCK);
            crafted("gold_block", Items.GOLD_BLOCK);
            crafted("copper_block", Items.COPPER_BLOCK);
            crafted("raw_iron_block", Items.RAW_IRON_BLOCK);
            crafted("raw_gold_block", Items.RAW_GOLD_BLOCK);
            crafted("raw_copper_block", Items.RAW_COPPER_BLOCK);
            crafted("diamond_block", Items.DIAMOND_BLOCK);
            crafted("redstone_block", Items.REDSTONE_BLOCK);
            crafted("coal_block", Items.COAL_BLOCK);
            crafted("emerald_block", Items.EMERALD_BLOCK);
            crafted("lapis_block", Items.LAPIS_BLOCK);
            crafted("slime_block", Items.SLIME_BLOCK);
            crafted("melon", Items.MELON).dontMineIfPresent();
            crafted("glowstone", Items.GLOWSTONE).dontMineIfPresent();
            crafted("clay", Items.CLAY).dontMineIfPresent();
            smelted("netherite_scrap", Items.NETHERITE_SCRAP);
            crafted("netherite_ingot", Items.NETHERITE_INGOT);
            simple("gold_nugget", Items.GOLD_NUGGET, CollectGoldNuggetsTask::new).plannedAs(Kind.CRAFT);
            {
                String g = "gold_nugget";
                crafted("glistering_melon_slice", Items.GLISTERING_MELON_SLICE);
            }
            crafted("sugar", Items.SUGAR);
            crafted("bone_meal", Items.BONE_MEAL);
            crafted("melon_seeds", Items.MELON_SEEDS);
            crafted("bamboo_planks", Items.BAMBOO_PLANKS);
            crafted("bamboo_block", Items.BAMBOO_BLOCK);
            obtained("hay_block", Items.HAY_BLOCK).plannedAs(Kind.CRAFT).dontMineIfPresent().alsoMined(MiningRequirement.HAND, Blocks.HAY_BLOCK);
            crafted("polished_andesite", Items.POLISHED_ANDESITE);
            crafted("polished_diorite", Items.POLISHED_DIORITE);
            crafted("polished_granite", Items.POLISHED_GRANITE);
            crafted("quartz_block", Items.QUARTZ_BLOCK);
            crafted("polished_blackstone", Items.POLISHED_BLACKSTONE);
            crafted("polished_blackstone_bricks", Items.POLISHED_BLACKSTONE_BRICKS);
            crafted("polished_basalt", Items.POLISHED_BASALT);
            crafted("polished_deepslate", Items.POLISHED_DEEPSLATE);
            crafted("deepslate_bricks", Items.DEEPSLATE_BRICKS);
            crafted("deepslate_tiles", Items.DEEPSLATE_TILES);
            crafted("cut_copper", Items.CUT_COPPER);
            crafted("cut_sandstone", Items.CUT_SANDSTONE);
            crafted("cut_red_sandstone", Items.CUT_RED_SANDSTONE);
            crafted("quartz_bricks", Items.QUARTZ_BRICKS);
            crafted("quartz_pillar", Items.QUARTZ_PILLAR);
            crafted("stone_bricks", Items.STONE_BRICKS);
            crafted("mossy_stone_bricks", Items.MOSSY_STONE_BRICKS);
            crafted("mossy_cobblestone", Items.MOSSY_COBBLESTONE);
            obtained("nether_bricks", Items.NETHER_BRICKS).plannedAs(Kind.CRAFT).dontMineIfPresent().alsoMined(MiningRequirement.WOOD, Blocks.NETHER_BRICKS);
            crafted("red_nether_bricks", Items.RED_NETHER_BRICKS);
            smelted("cracked_stone_bricks", Items.CRACKED_STONE_BRICKS);
            smelted("cracked_nether_bricks", Items.CRACKED_NETHER_BRICKS);
            smelted("cracked_polished_blackstone_bricks", Items.CRACKED_POLISHED_BLACKSTONE_BRICKS);
            smelted("cracked_deepslate_bricks", Items.CRACKED_DEEPSLATE_BRICKS);
            smelted("cracked_deepslate_tiles", Items.CRACKED_DEEPSLATE_TILES);
            smelted("smooth_sandstone", Items.SMOOTH_SANDSTONE);
            smelted("smooth_red_sandstone", Items.SMOOTH_RED_SANDSTONE);
            {
                String b = "nether_brick";
                crafted("nether_brick_fence", Items.NETHER_BRICK_FENCE);
            }
            crafted("brush", Items.BRUSH);
            crafted("paper", Items.PAPER);
            crafted("book", Items.BOOK);
            crafted("writable_book", Items.WRITABLE_BOOK);
            alias("book_and_quill", "writable_book");
            crafted("bowl", Items.BOWL);
            crafted("blaze_powder", Items.BLAZE_POWDER);
            crafted("ender_eye", Items.ENDER_EYE);
            alias("eye_of_ender", "ender_eye");
            crafted("fermented_spider_eye", Items.FERMENTED_SPIDER_EYE);
            crafted("fire_charge", Items.FIRE_CHARGE);
            crafted("flower_banner_pattern", Items.FLOWER_BANNER_PATTERN);
            simple("magma_cream", Items.MAGMA_CREAM, CollectMagmaCreamTask::new).plannedAs(Kind.CRAFT);
            // Slabs + Stairs + Walls
            crafted("cobblestone_slab", Items.COBBLESTONE_SLAB);
            crafted("cobblestone_stairs", Items.COBBLESTONE_STAIRS);
            crafted("cobblestone_wall", Items.COBBLESTONE_WALL);
            crafted("stone_slab", Items.STONE_SLAB);
            crafted("stone_stairs", Items.STONE_STAIRS);
            crafted("smooth_stone_slab", Items.SMOOTH_STONE_SLAB);
            crafted("stone_brick_slab", Items.STONE_BRICK_SLAB);
            crafted("stone_brick_stairs", Items.STONE_BRICK_STAIRS);
            crafted("stone_brick_wall", Items.STONE_BRICK_WALL);
            crafted("mossy_stone_brick_slab", Items.MOSSY_STONE_BRICK_SLAB);
            crafted("mossy_stone_brick_stairs", Items.MOSSY_STONE_BRICK_STAIRS);
            crafted("mossy_stone_brick_wall", Items.MOSSY_STONE_BRICK_WALL);
            crafted("mossy_cobblestone_slab", Items.MOSSY_COBBLESTONE_SLAB);
            crafted("mossy_cobblestone_stairs", Items.MOSSY_COBBLESTONE_STAIRS);
            crafted("mossy_cobblestone_wall", Items.MOSSY_COBBLESTONE_WALL);
            crafted("andesite_slab", Items.ANDESITE_SLAB);
            crafted("andesite_stairs", Items.ANDESITE_STAIRS);
            crafted("andesite_wall", Items.ANDESITE_WALL);
            crafted("granite_slab", Items.GRANITE_SLAB);
            crafted("granite_stairs", Items.GRANITE_STAIRS);
            crafted("granite_wall", Items.GRANITE_WALL);
            crafted("diorite_slab", Items.DIORITE_SLAB);
            crafted("diorite_stairs", Items.DIORITE_STAIRS);
            crafted("diorite_wall", Items.DIORITE_WALL);
            crafted("polished_andesite_slab", Items.POLISHED_ANDESITE_SLAB);
            crafted("polished_andesite_stairs", Items.POLISHED_ANDESITE_STAIRS);
            crafted("polished_granite_slab", Items.POLISHED_GRANITE_SLAB);
            crafted("polished_granite_stairs", Items.POLISHED_GRANITE_STAIRS);
            crafted("polished_diorite_slab", Items.POLISHED_DIORITE_SLAB);
            crafted("polished_diorite_stairs", Items.POLISHED_DIORITE_STAIRS);
            crafted("sandstone_slab", Items.SANDSTONE_SLAB);
            crafted("sandstone_stairs", Items.SANDSTONE_STAIRS);
            crafted("sandstone_wall", Items.SANDSTONE_WALL);
            crafted("cut_sandstone_slab", Items.CUT_SANDSTONE_SLAB);
            crafted("smooth_sandstone_slab", Items.SMOOTH_SANDSTONE_SLAB);
            crafted("smooth_sandstone_stairs", Items.SMOOTH_SANDSTONE_STAIRS);
            crafted("red_sandstone_slab", Items.RED_SANDSTONE_SLAB);
            crafted("red_sandstone_stairs", Items.RED_SANDSTONE_STAIRS);
            crafted("red_sandstone_wall", Items.RED_SANDSTONE_WALL);
            crafted("cut_red_sandstone_slab", Items.CUT_RED_SANDSTONE_SLAB);
            crafted("smooth_red_sandstone_slab", Items.SMOOTH_RED_SANDSTONE_SLAB);
            crafted("smooth_red_sandstone_stairs", Items.SMOOTH_RED_SANDSTONE_STAIRS);
            crafted("nether_brick_slab", Items.NETHER_BRICK_SLAB);
            crafted("nether_brick_stairs", Items.NETHER_BRICK_STAIRS);
            crafted("nether_brick_wall", Items.NETHER_BRICK_WALL);
            crafted("red_nether_brick_slab", Items.RED_NETHER_BRICK_SLAB);
            crafted("red_nether_brick_stairs", Items.RED_NETHER_BRICK_STAIRS);
            crafted("red_nether_brick_wall", Items.RED_NETHER_BRICK_WALL);
            crafted("quartz_slab", Items.QUARTZ_SLAB);
            crafted("quartz_stairs", Items.QUARTZ_STAIRS);
            crafted("smooth_quartz_slab", Items.SMOOTH_QUARTZ_SLAB);
            crafted("smooth_quartz_stairs", Items.SMOOTH_QUARTZ_STAIRS);
            crafted("blackstone_slab", Items.BLACKSTONE_SLAB);
            crafted("blackstone_stairs", Items.BLACKSTONE_STAIRS);
            crafted("blackstone_wall", Items.BLACKSTONE_WALL);
            crafted("polished_blackstone_slab", Items.POLISHED_BLACKSTONE_SLAB);
            crafted("polished_blackstone_stairs", Items.POLISHED_BLACKSTONE_STAIRS);
            crafted("polished_blackstone_wall", Items.POLISHED_BLACKSTONE_WALL);
            crafted("polished_blackstone_brick_slab", Items.POLISHED_BLACKSTONE_BRICK_SLAB);
            crafted("polished_blackstone_brick_stairs", Items.POLISHED_BLACKSTONE_BRICK_STAIRS);
            crafted("polished_blackstone_brick_wall", Items.POLISHED_BLACKSTONE_BRICK_WALL);
            crafted("cut_copper_slab", Items.CUT_COPPER_SLAB);
            crafted("cut_copper_stairs", Items.CUT_COPPER_STAIRS);
            crafted("cobbled_deepslate_slab", Items.COBBLED_DEEPSLATE_SLAB);
            crafted("cobbled_deepslate_stairs", Items.COBBLED_DEEPSLATE_STAIRS);
            crafted("cobbled_deepslate_wall", Items.COBBLED_DEEPSLATE_WALL);
            crafted("polished_deepslate_slab", Items.POLISHED_DEEPSLATE_SLAB);
            crafted("polished_deepslate_stairs", Items.POLISHED_DEEPSLATE_STAIRS);
            crafted("polished_deepslate_wall", Items.POLISHED_DEEPSLATE_WALL);
            crafted("deepslate_brick_slab", Items.DEEPSLATE_BRICK_SLAB);
            crafted("deepslate_brick_stairs", Items.DEEPSLATE_BRICK_STAIRS);
            crafted("deepslate_brick_wall", Items.DEEPSLATE_BRICK_WALL);
            crafted("deepslate_tile_slab", Items.DEEPSLATE_TILE_SLAB);
            crafted("deepslate_tile_stairs", Items.DEEPSLATE_TILE_STAIRS);
            crafted("deepslate_tile_wall", Items.DEEPSLATE_TILE_WALL);
            crafted("chiseled_sandstone", Items.CHISELED_SANDSTONE);
            crafted("chiseled_red_sandstone", Items.CHISELED_RED_SANDSTONE);
            crafted("chiseled_stone_bricks", Items.CHISELED_STONE_BRICKS);
            crafted("chiseled_nether_bricks", Items.CHISELED_NETHER_BRICKS);
            crafted("chiseled_quartz_block", Items.CHISELED_QUARTZ_BLOCK);
            crafted("chiseled_deepslate", Items.CHISELED_DEEPSLATE);
            /// TOOLS
            tools("wooden", Items.WOODEN_PICKAXE, Items.WOODEN_SHOVEL, Items.WOODEN_SWORD, Items.WOODEN_AXE, Items.WOODEN_HOE);
            tools("stone", Items.STONE_PICKAXE, Items.STONE_SHOVEL, Items.STONE_SWORD, Items.STONE_AXE, Items.STONE_HOE);
            tools("iron", Items.IRON_PICKAXE, Items.IRON_SHOVEL, Items.IRON_SWORD, Items.IRON_AXE, Items.IRON_HOE);
            tools("golden", Items.GOLDEN_PICKAXE, Items.GOLDEN_SHOVEL, Items.GOLDEN_SWORD, Items.GOLDEN_AXE, Items.GOLDEN_HOE);
            tools("diamond", Items.DIAMOND_PICKAXE, Items.DIAMOND_SHOVEL, Items.DIAMOND_SWORD, Items.DIAMOND_AXE, Items.DIAMOND_HOE);
            armor("leather", Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS);
            armor("iron", Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS);
            armor("golden", Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS);
            armor("diamond", Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS);
            smith("netherite_helmet", Items.NETHERITE_HELMET, "netherite_ingot", "diamond_helmet");
            smith("netherite_chestplate", Items.NETHERITE_CHESTPLATE, "netherite_ingot", "diamond_chestplate");
            smith("netherite_leggings", Items.NETHERITE_LEGGINGS, "netherite_ingot", "diamond_leggings");
            smith("netherite_boots", Items.NETHERITE_BOOTS, "netherite_ingot", "diamond_boots");
            smith("netherite_pickaxe", Items.NETHERITE_PICKAXE, "netherite_ingot", "diamond_pickaxe");
            smith("netherite_axe", Items.NETHERITE_AXE, "netherite_ingot", "diamond_axe");
            smith("netherite_shovel", Items.NETHERITE_SHOVEL, "netherite_ingot", "diamond_shovel");
            smith("netherite_sword", Items.NETHERITE_SWORD, "netherite_ingot", "diamond_sword");
            smith("netherite_hoe", Items.NETHERITE_HOE, "netherite_ingot", "diamond_hoe");
            crafted("bow", Items.BOW);
            crafted("arrow", Items.ARROW);
            {
                String i = "iron_ingot";
                crafted("bucket", Items.BUCKET);
                crafted("flint_and_steel", Items.FLINT_AND_STEEL);
                crafted("shears", Items.SHEARS);
                crafted("iron_nugget", Items.IRON_NUGGET);
                crafted("compass", Items.COMPASS);
                crafted("shield", Items.SHIELD);
                String g = "gold_ingot";
                crafted("clock", Items.CLOCK);
            }
            simple("water_bucket", Items.WATER_BUCKET, CollectBucketLiquidTask.CollectWaterBucketTask::new).uses("bucket");
            simple("lava_bucket", Items.LAVA_BUCKET, CollectBucketLiquidTask.CollectLavaBucketTask::new).uses("bucket");
            {
                crafted("map", Items.MAP);
            }
            crafted("fishing_rod", Items.FISHING_ROD);
            crafted("carrot_on_a_stick", Items.CARROT_ON_A_STICK);
            crafted("warped_fungus_on_a_stick", Items.WARPED_FUNGUS_ON_A_STICK);
            crafted("spyglass", Items.SPYGLASS);
            crafted("glass_bottle", Items.GLASS_BOTTLE);
            {
                String l = "leather";
                crafted("leather_horse_armor", Items.LEATHER_HORSE_ARMOR);
            }
            alias("wooden_pick", "wooden_pickaxe");
            alias("stone_pick", "stone_pickaxe");
            alias("iron_pick", "iron_pickaxe");
            alias("gold_pick", "golden_pickaxe");
            alias("diamond_pick", "diamond_pickaxe");
            alias("netherite_pick", "netherite_pickaxe");
            anyVariant("boat", ItemHelper.WOOD_BOAT);
            woodCrafted("boat", woodItems -> woodItems.boat);
            crafted("lead", Items.LEAD);

            simple("honeycomb", Items.HONEYCOMB, CollectHoneycombTask::new);
            {
                crafted("honeycomb_block", Items.HONEYCOMB_BLOCK);
                crafted("candle", Items.CANDLE);
                crafted("beehive", Items.BEEHIVE);
            }

            // FURNITURE
            crafted("crafting_table", Items.CRAFTING_TABLE).dontMineIfPresent();
            crafted("smithing_table", Items.SMITHING_TABLE);
            crafted("grindstone", Items.GRINDSTONE);
            anyVariant("wooden_pressure_plate", ItemHelper.WOOD_PRESSURE_PLATE);
            woodCrafted("pressure_plate", woodItems -> woodItems.pressurePlate);
            anyVariant("wooden_button", ItemHelper.WOOD_BUTTON);
            woodCrafted("button", woodItems -> woodItems.button);
            crafted("stone_pressure_plate", Items.STONE_PRESSURE_PLATE);
            crafted("stone_button", Items.STONE_BUTTON);
            crafted("polished_blackstone_pressure_plate", Items.POLISHED_BLACKSTONE_PRESSURE_PLATE);
            crafted("polished_blackstone_button", Items.POLISHED_BLACKSTONE_BUTTON);
            anyVariant("sign", ItemHelper.WOOD_SIGN).dontMineIfPresent(); // By default, we save signs round these parts.
            woodCrafted("sign", woodItems -> woodItems.sign);
            {
                String c = "cobblestone";
                crafted("furnace", Items.FURNACE).dontMineIfPresent();
                crafted("dropper", Items.DROPPER);
                crafted("dispenser", Items.DISPENSER);
                crafted("brewing_stand", Items.BREWING_STAND);
                crafted("piston", Items.PISTON);
                crafted("observer", Items.OBSERVER);
                crafted("lever", Items.LEVER);
            }
            anyVariant("hanging_sign", ItemHelper.WOOD_HANGING_SIGN).dontMineIfPresent();
            woodCrafted("hanging_sign", woodItems -> woodItems.hangingSign);
            crafted("chest", Items.CHEST).dontMineIfPresent();
            crafted("torch", Items.TORCH);
            simple("bed", ItemHelper.BED, CollectBedTask::new).plannedAs(Kind.CRAFT);
            colorfulTasks("bed", colors -> colors.bed, (colors, count) -> RegistryCrafting.craftTask(colors.bed, count), Kind.CRAFT);
            {
                String i = "iron_ingot";
                String b = "iron_block";
                crafted("anvil", Items.ANVIL);
                crafted("cauldron", Items.CAULDRON);
                crafted("minecart", Items.MINECART);
                crafted("iron_door", Items.IRON_DOOR);
                crafted("iron_bars", Items.IRON_BARS);
                crafted("blast_furnace", Items.BLAST_FURNACE);
                crafted("iron_trapdoor", Items.IRON_TRAPDOOR);
            }
            crafted("armor_stand", Items.ARMOR_STAND);
            {
                String b = "obsidian";
                crafted("enchanting_table", Items.ENCHANTING_TABLE);
                crafted("ender_chest", Items.ENDER_CHEST).dontMineIfPresent();
            }
            {
                String b = "brick";
                crafted("decorated_pot", Items.DECORATED_POT);
                crafted("flower_pot", Items.FLOWER_POT);
                crafted("bricks", Items.BRICKS);
                crafted("brick_slab", Items.BRICK_SLAB);
                crafted("brick_stairs", Items.BRICK_STAIRS);
                crafted("brick_wall", Items.BRICK_WALL);
            }
            crafted("ladder", Items.LADDER);
            crafted("jukebox", Items.JUKEBOX);
            crafted("note_block", Items.NOTE_BLOCK);
            crafted("redstone_lamp", Items.REDSTONE_LAMP);
            crafted("bookshelf", Items.BOOKSHELF).dontMineIfPresent(); // drops books
            crafted("loom", Items.LOOM);
            {
                String g = "glass";
                crafted("glass_pane", Items.GLASS_PANE).dontMineIfPresent();
            }
            simple("carved_pumpkin", Items.CARVED_PUMPKIN, count -> new CarveThenCollectTask(Items.CARVED_PUMPKIN, count, Blocks.CARVED_PUMPKIN, Items.PUMPKIN, Blocks.PUMPKIN, Items.SHEARS)).uses("pumpkin").needsTool("shears");
            crafted("jack_o_lantern", Items.JACK_O_LANTERN);
            crafted("target", Items.TARGET);
            crafted("campfire", Items.CAMPFIRE).dontMineIfPresent(); // drops charcoal
            crafted("soul_campfire", Items.SOUL_CAMPFIRE).dontMineIfPresent(); // drops soul soil
            crafted("soul_torch", Items.SOUL_TORCH);
            {
                crafted("smoker", Items.SMOKER);
            }
            {
                String i = "iron_nugget";
                crafted("lantern", Items.LANTERN);
                crafted("soul_lantern", Items.SOUL_LANTERN);
                crafted("chain", Items.CHAIN);
            }
            {
                crafted("lodestone", Items.LODESTONE);
            }
            crafted("lightning_rod", Items.LIGHTNING_ROD);
            crafted("tinted_glass", Items.TINTED_GLASS);

            // A BUNCH OF WOODEN STUFF
            anyVariant("wooden_stairs", ItemHelper.WOOD_STAIRS);
            woodCrafted("stairs", woodItems -> woodItems.stairs);
            anyVariant("wooden_slab", ItemHelper.WOOD_SLAB);
            woodCrafted("slab", woodItems -> woodItems.slab);
            anyVariant("wooden_door", ItemHelper.WOOD_DOOR);
            woodCrafted("door", woodItems -> woodItems.door);
            anyVariant("wooden_trapdoor", ItemHelper.WOOD_TRAPDOOR);
            woodCrafted("trapdoor", woodItems -> woodItems.trapdoor);
            anyVariant("wooden_fence", ItemHelper.WOOD_FENCE);
            woodCrafted("fence", woodItems -> woodItems.fence);
            anyVariant("wooden_fence_gate", ItemHelper.WOOD_FENCE_GATE);
            woodCrafted("fence_gate", woodItems -> woodItems.fenceGate);
            {
                crafted("chiseled_bookshelf", Items.CHISELED_BOOKSHELF).dontMineIfPresent();
                crafted("barrel", Items.BARREL);
                crafted("cartography_table", Items.CARTOGRAPHY_TABLE);
                crafted("composter", Items.COMPOSTER);
                crafted("fletching_table", Items.FLETCHING_TABLE);
                crafted("lectern", Items.LECTERN);
            }            // Most people will always think "wooden door" when they say "door".
            alias("door", "wooden_door");
            alias("trapdoor", "wooden_trapdoor");
            alias("fence", "wooden_fence");
            alias("fence_gate", "wooden_fence_gate");

            crafted("heavy_weighted_pressure_plate", Items.HEAVY_WEIGHTED_PRESSURE_PLATE);
            crafted("light_weighted_pressure_plate", Items.LIGHT_WEIGHTED_PRESSURE_PLATE);

            crafted("daylight_detector", Items.DAYLIGHT_DETECTOR);
            crafted("tripwire_hook", Items.TRIPWIRE_HOOK);
            crafted("trapped_chest", Items.TRAPPED_CHEST);
            crafted("crossbow", Items.CROSSBOW);
            {
                crafted("tnt", Items.TNT);
            }
            crafted("sticky_piston", Items.STICKY_PISTON);
            crafted("redstone_torch", Items.REDSTONE_TORCH);
            crafted("repeater", Items.REPEATER);
            crafted("comparator", Items.COMPARATOR);
            {
                // Some rails
                String i = "iron_ingot";
                String g = "gold_ingot";
                crafted("rail", Items.RAIL);
                crafted("powered_rail", Items.POWERED_RAIL);
                crafted("detector_rail", Items.DETECTOR_RAIL);
                crafted("activator_rail", Items.ACTIVATOR_RAIL);
                crafted("hopper", Items.HOPPER);
            }
            crafted("painting", Items.PAINTING);
            crafted("item_frame", Items.ITEM_FRAME);
            crafted("glow_item_frame", Items.GLOW_ITEM_FRAME);
            crafted("chest_minecart", Items.CHEST_MINECART);
            crafted("furnace_minecart", Items.FURNACE_MINECART);
            crafted("hopper_minecart", Items.HOPPER_MINECART);
            crafted("tnt_minecart", Items.TNT_MINECART);
            alias("minecart_with_chest", "chest_minecart");
            alias("minecart_with_furnace", "furnace_minecart");
            alias("minecart_with_hopper", "hopper_minecart");
            alias("minecart_with_tnt", "tnt_minecart");


            /// FOOD
            mobCook("porkchop", Items.PORKCHOP, Items.COOKED_PORKCHOP, PigEntity.class, 2);
            mobCook("beef", Items.BEEF, Items.COOKED_BEEF, CowEntity.class, 2);
            mobCook("chicken", Items.CHICKEN, Items.COOKED_CHICKEN, ChickenEntity.class, 1);
            mobCook("mutton", Items.MUTTON, Items.COOKED_MUTTON, SheepEntity.class, 1.5);
            mobCook("rabbit", Items.RABBIT, Items.COOKED_RABBIT, RabbitEntity.class, 0.5);
            mobCook("salmon", Items.SALMON, Items.COOKED_SALMON, SalmonEntity.class, 1);
            mobCook("cod", Items.COD, Items.COOKED_COD, CodEntity.class, 1);
            simple("milk", Items.MILK_BUCKET, CollectMilkTask::new).uses("bucket");
            mine("apple", Blocks.OAK_LEAVES, Items.APPLE);
            smelted("baked_potato", Items.BAKED_POTATO);
            crafted("mushroom_stew", Items.MUSHROOM_STEW);
            crafted("suspicious_stew", Items.SUSPICIOUS_STEW);
            crafted("bread", Items.BREAD);
            crafted("cookie", Items.COOKIE);
            crafted("pumpkin_pie", Items.PUMPKIN_PIE);
            crafted("cake", Items.CAKE).dontMineIfPresent();
            {
                crafted("golden_carrot", Items.GOLDEN_CARROT);
                crafted("golden_apple", Items.GOLDEN_APPLE);
            }
            crafted("rabbit_stew", Items.RABBIT_STEW);
            {
                crafted("beetroot_soup", Items.BEETROOT_SOUP);
            }
        }
    }

    private static CataloguedResource put(String name, Item[] matches, Function<Integer, ResourceTask> getTask) {
        List<Item> supportedMatches = new ArrayList<>();
        for (Item item : matches) {
            if (item != Items.UNSUPPORTED) {
                supportedMatches.add(item);
            }
        }
        matches = supportedMatches.toArray(new Item[0]);

        CataloguedResource result = new CataloguedResource(matches, getTask);
        Block[] blocks = ItemHelper.itemsToBlocks(matches);
        // DEFAULT BEHAVIOUR: Mine if present & assume overworld is required!
        if (blocks.length != 0) {
            result.mineIfPresent();
        }
        result.forceDimension(Dimension.OVERWORLD);
        if (nameToResourceTask.containsKey(name)) {
            throw new IllegalStateException("Tried cataloguing " + name + " twice!");
        }
        nameToResourceTask.put(name, result);
        nameToOriginal.put(name, name);
        nameToItemMatches.put(name, matches);
        resourcesObtainable.addAll(Arrays.asList(matches));

        // If this resource is just one item, consider it collectable.
        if (matches.length == 1) {
            if (itemToResourceTask.containsKey(matches[0])) {
                throw new IllegalStateException("Tried cataloguing " + matches[0].getTranslationKey() + " twice!");
            }
            itemToResourceTask.put(matches[0], result);
        }

        return result;
    }

    // This is here so that we can use strings for item targets (optionally) and stuff like that.
    public static Item[] getItemMatches(String name) {
        if (!nameToItemMatches.containsKey(name)) {
            return new Item[0];
        }
        return nameToItemMatches.get(name);
    }

    /**
     * Catalogue name → the items it collects (e.g. "planks" → all planks).
     */
    public static Map<String, Item[]> catalogueEntries() {
        return Collections.unmodifiableMap(nameToItemMatches);
    }

    /**
     * Items that have their own catalogue entry (can be collected one by one).
     */
    public static Set<Item> directlyObtainableItems() {
        return Collections.unmodifiableSet(itemToResourceTask.keySet());
    }

    /**
     * Items whose catalogue entry only collects them outside the overworld (blackstone, netherrack, blaze rods, …).
     * Recipes prefer other alternatives for these (see {@link adris.altoclef.recipes.IngredientResolver}).
     */
    public static Set<Item> itemsOnlyOutsideOverworld() {
        Set<Item> result = new HashSet<>();
        for (Map.Entry<Item, CataloguedResource> entry : itemToResourceTask.entrySet()) {
            if (entry.getValue().forcesOtherDimensionThanOverworld()) result.add(entry.getKey());
        }
        return result;
    }

    /**
     * The blocks an entry is mined from, empty if it isn't (or not known).
     */
    public static Block[] blocksToMine(String name) {
        CataloguedResource resource = nameToResourceTask.get(name);
        return resource == null ? new Block[0] : resource._mines;
    }

    /**
     * What the planner knows about every entry. Aliases map to the info of the original entry.
     */
    public static Map<String, ResourceInfo> resourceInfos() {
        Map<CataloguedResource, ResourceInfo> infos = new IdentityHashMap<>();
        Map<String, ResourceInfo> result = new TreeMap<>();
        nameToOriginal.forEach((name, original) -> {
            CataloguedResource resource = nameToResourceTask.get(original);
            // Not in this Minecraft version.
            if (resource._targets.length == 0) return;
            result.put(name, infos.computeIfAbsent(resource, r -> r.info(original)));
        });
        return result;
    }

    /**
     * Further ways besides {@link #resourceInfos()}: standing around as a block.
     */
    public static Map<String, List<ResourceInfo>> alternativeInfos() {
        Map<String, List<ResourceInfo>> result = new TreeMap<>();
        resourceInfos().values().stream().distinct().forEach(info -> {
            CataloguedResource resource = nameToResourceTask.get(info.name());
            if (info.kind() == Kind.MINE || alternativeBlocks(info.name()).length == 0) return;
            int tier = (resource._alsoMined.length > 0 ? resource._alsoMinedWith : minimumRequirement(alternativeBlocks(info.name()))).ordinal();
            result.put(info.name(), List.of(new ResourceInfo(info.name(), info.items(), Kind.MINE, tier, null, Map.of(), List.of(), null)));
        });
        return result;
    }

    /** The blocks of {@link #alternativeInfos()}: named ones, or those that are mined if present. */
    public static Block[] alternativeBlocks(String name) {
        CataloguedResource resource = nameToResourceTask.get(name);
        if (resource == null) return new Block[0];
        if (resource._alsoMined.length > 0) return resource._alsoMined;
        // Seeds and carrots are no reason to break a field.
        return !resource._mineIfPresent ? new Block[0] : Arrays.stream(ItemHelper.itemsToBlocks(resource._targets))
                .filter(block -> !(block instanceof CropBlock)).toArray(Block[]::new);
    }

    /** What a MINE step of this entry mines: its own blocks or {@link #alternativeBlocks}. */
    public static Block[] minedBlocks(String name) {
        Block[] own = blocksToMine(name);
        return own.length > 0 ? own : alternativeBlocks(name);
    }

    /** The crops an entry is harvested from. */
    public static Block[] cropBlocks(String name) {
        CataloguedResource resource = nameToResourceTask.get(name);
        return resource == null ? new Block[0] : resource._grows;
    }

    /** What its crops are planted again with. */
    public static Item[] cropSeeds(String name) {
        CataloguedResource resource = nameToResourceTask.get(name);
        return resource == null ? new Item[0] : resource._seeds;
    }

    /** What is killed for an entry, null if only its own task knows. */
    public static Class<?> mobClass(String name) {
        CataloguedResource resource = nameToResourceTask.get(name);
        return resource == null ? null : resource._mobClass;
    }

    private static MiningRequirement minimumRequirement(Block[] blocks) {
        MiningRequirement result = MiningRequirement.DIAMOND;
        for (Block block : blocks) {
            MiningRequirement requirement = MiningRequirement.getMinimumRequirementForBlock(block);
            if (requirement.ordinal() < result.ordinal()) result = requirement;
        }
        return result;
    }

    public static boolean isObtainable(Item item) {
        return resourcesObtainable.contains(item);
    }

    public static ItemTarget getItemTarget(String name, int count) {
        return new ItemTarget(name, count);
    }

    public static CataloguedResourceTask getSquashedItemTask(ItemTarget... targets) {
        return new CataloguedResourceTask(true, targets);
    }

    public static ResourceTask getItemTask(String name, int count) {

        if (!taskExists(name)) {
            Debug.logWarning("Task " + name + " does not exist. Error possibly.");
            Debug.logStack();
            return null;
        }

        return nameToResourceTask.get(name).getResource(count);
    }

    public static ResourceTask getItemTask(Item item, int count) {
        if (!taskExists(item)) {
            Debug.logWarning("Task " + item + " does not exist. Error possibly.");
            Debug.logStack();
            return null;
        }

        return itemToResourceTask.get(item).getResource(count);
    }

    public static ResourceTask getItemTask(ItemTarget target) {
        if (target.isCatalogueItem()) {
            return getItemTask(target.getCatalogueName(), target.getTargetCount());
        } else if (target.getMatches().length == 1) {
            return getItemTask(target.getMatches()[0], target.getTargetCount());
        } else {
            return getSquashedItemTask(target);
        }
    }

    public static boolean taskExists(String name) {
        return nameToResourceTask.containsKey(name);
    }

    public static boolean taskExists(Item item) {
        return itemToResourceTask.containsKey(item);
    }

    public static Collection<String> resourceNames() {
        return nameToResourceTask.keySet();
    }

    /** Its ways are data: {@code plannedAs}, {@code alsoMined}, {@code growsAs}, recipes. */
    private static CataloguedResource obtained(String name, Item... matches) {
        return put(name, matches, count -> new ObtainTask(name, count));
    }

    private static CataloguedResource simple(String name, Item[] matches, Function<Integer, ResourceTask> getTask) {
        return put(name, matches, getTask);
    }

    private static CataloguedResource simple(String name, Item matches, Function<Integer, ResourceTask> getTask) {
        return simple(name, new Item[]{matches}, getTask);
    }

    // TODO: Do I really need this?
    //private static CataloguedResource task(Item matches, Function<Integer, ResourceTask> getTask){
    //
    //}

    private static CataloguedResource mine(String name, MiningRequirement requirement, Item[] toMine, Item... targets) {
        Block[] toMineBlocks = new Block[toMine.length];
        for (int i = 0; i < toMine.length; ++i) toMineBlocks[i] = Block.getBlockFromItem(toMine[i]);
        return mine(name, requirement, toMineBlocks, targets);
    }

    private static CataloguedResource mine(String name, MiningRequirement requirement, Block[] toMine, Item... targets) {
        return put(name, targets, count -> new MineAndCollectTask(new ItemTarget(targets, count), toMine, requirement)).planned(Kind.MINE, requirement).mines(toMine).dontMineIfPresent(); // Mining already taken care of!!
    }

    private static CataloguedResource mine(String name, MiningRequirement requirement, Block toMine, Item target) {
        return mine(name, requirement, new Block[]{toMine}, target);
    }

    private static CataloguedResource mine(String name, Block toMine, Item target) {
        return mine(name, MiningRequirement.HAND, toMine, target);
    }

    private static CataloguedResource mine(String name, Item target) {
        return mine(name, Block.getBlockFromItem(target), target);
    }

    private static CataloguedResource shear(String name, Block[] toShear, Item... targets) {
        return put(name, targets, count -> new ShearAndCollectBlockTask(new ItemTarget[]{new ItemTarget(targets, count)}, toShear)).plannedAs(Kind.SHEAR).needsTool("shears").dontMineIfPresent();
    }

    private static CataloguedResource shear(String name, Block toShear, Item... targets) {
        return shear(name, new Block[]{toShear}, targets);
    }

    /**
     * A crafted item: the recipe comes from the recipe registry (game recipes, local fallback otherwise),
     * chosen when the task is created (inventory decides between alternatives). See docs/recipe-model.md.
     */
    private static CataloguedResource crafted(String name, Item match) {
        craftedEntries.put(name, match);
        return put(name, new Item[]{match}, count -> RegistryCrafting.craftTask(match, count)).plannedAs(Kind.CRAFT);
    }

    /** Any of several items whose recipes differ only in the material (wood, colour). */
    private static CataloguedResource anyVariant(String name, Item[] matches) {
        return simple(name, matches, count -> new CraftVariantTask(matches, count)).plannedAs(Kind.CRAFT);
    }

    /**
     * Catalogue entries crafted via the recipe registry (name → item), for {@code @recipes check}.
     */
    public static Map<String, Item> craftedEntries() {
        return Collections.unmodifiableMap(craftedEntries);
    }

    /**
     * A smelted item: the furnace recipe comes from the recipe registry (the inventory decides between inputs,
     * e.g. raw copper or copper ore).
     */
    private static CataloguedResource smelted(String name, Item match) {
        smeltedEntries.put(name, match);
        return put(name, new Item[]{match}, count -> RegistryCrafting.smeltTask(match, count)).plannedAs(Kind.SMELT);
    }

    /**
     * Catalogue entries smelted via the recipe registry (name → item), for {@code @recipes check}.
     */
    public static Map<String, Item> smeltedEntries() {
        return Collections.unmodifiableMap(smeltedEntries);
    }

    private static CataloguedResource smith(String name, Item[] matches, String materials, String tool) {
        CataloguedResource result = put(name, matches, count -> new UpgradeInSmithingTableTask(new ItemTarget(tool, count), new ItemTarget(materials, count), new ItemTarget(matches, count)))
                .plannedAs(Kind.SMITH).uses(tool).uses(materials).needsStation("smithing_table");
        // Before 1.20 there is no template.
        return Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE == Items.UNSUPPORTED ? result : result.uses("netherite_upgrade_smithing_template");
    }

    private static CataloguedResource smith(String name, Item match, String materials, String tool) {
        return smith(name, new Item[]{match}, materials, tool);
    }

    /** @param perKill how many one kill brings on average, for the planner */
    private static CataloguedResource mob(String name, Item[] matches, Class<?> mobClass, double perKill) {
        return put(name, matches, count -> new KillAndLootTask(mobClass, new ItemTarget(matches, count))).plannedAs(Kind.MOB).droppedBy(mobClass, perKill);
    }

    private static CataloguedResource mob(String name, Item match, Class<?> mobClass, double perKill) {
        return mob(name, new Item[]{match}, mobClass, perKill);
    }

    private static void mobCook(String uncookedName, String cookedName, Item uncooked, Item cooked, Class<?> mobClass, double perKill) {
        mob(uncookedName, uncooked, mobClass, perKill).searched(mobClass == RabbitEntity.class ? 6000 : 0);
        smelted(cookedName, cooked);
    }

    private static void mobCook(String uncookedName, Item uncooked, Item cooked, Class<?> mobClass, double perKill) {
        mobCook(uncookedName, "cooked_" + uncookedName, uncooked, cooked, mobClass, perKill);
    }

    private static CataloguedResource crop(String name, Item[] matches, Block[] cropBlocks, Item[] cropSeeds) {
        return put(name, matches, count -> new CollectCropTask(new ItemTarget(matches, count), cropBlocks, cropSeeds)).plannedAs(Kind.CROP).dontMineIfPresent().growsAs(cropBlocks).replantedWith(cropSeeds);
    }

    public static CataloguedResource crop(String name, Item match, Block cropBlock, Item cropSeed) {
        return crop(name, new Item[]{match}, new Block[]{cropBlock}, new Item[]{cropSeed});
    }

    private static void colorfulTasks(String baseName, Function<ItemHelper.ColorfulItems, Item> getMatch, BiFunction<ItemHelper.ColorfulItems, Integer, ResourceTask> getTask, Kind kind) {
        for (DyeColor dCol : DyeColor.values()) {
            MapColor mCol = dCol.getMapColor();
            ItemHelper.ColorfulItems color = ItemHelper.getColorfulItems(mCol);
            String prefix = color.colorName;
            put(prefix + "_" + baseName, new Item[]{getMatch.apply(color)}, count -> getTask.apply(color, count)).plannedAs(kind);
        }
    }

    private static CataloguedResource[] woodTasks(Function<ItemHelper.WoodItems, String> getCatalogueName, Function<ItemHelper.WoodItems, Item> getMatch, BiFunction<ItemHelper.WoodItems, Integer, ResourceTask> getTask, boolean requireNetherForNetherStuff) {
        List<CataloguedResource> result = new ArrayList<>();
        for (WoodType woodType : WoodType.values()) {
            ItemHelper.WoodItems woodItems = ItemHelper.getWoodItems(woodType);
            Item match = getMatch.apply(woodItems);
            String cataloguedName = getCatalogueName.apply(woodItems);
            if (match == null) continue;
            boolean isNether = woodItems.isNetherWood();
            CataloguedResource t = put(cataloguedName, new Item[]{match}, count -> getTask.apply(woodItems, count));
            if (requireNetherForNetherStuff && isNether) {
                t.forceDimension(Dimension.NETHER);
            }
            result.add(t);
        }
        return result.toArray(CataloguedResource[]::new);
    }

    /** One crafted entry per wood type, recipe from the registry. */
    private static void woodCrafted(String baseName, Function<ItemHelper.WoodItems, Item> getMatch) {
        woodTasks(baseName, getMatch, (wood, count) -> RegistryCrafting.craftTask(getMatch.apply(wood), count), false, Kind.CRAFT);
    }

    private static void woodTasks(String baseName, Function<ItemHelper.WoodItems, Item> getMatch, BiFunction<ItemHelper.WoodItems, Integer, ResourceTask> getTask, boolean requireNetherForNetherStuff, Kind kind) {
        for (CataloguedResource resource : woodTasks(baseName, getMatch, getTask, requireNetherForNetherStuff)) resource.plannedAs(kind);
    }

    private static CataloguedResource[] woodTasks(String baseName, Function<ItemHelper.WoodItems, Item> getMatch, BiFunction<ItemHelper.WoodItems, Integer, ResourceTask> getTask, boolean requireNetherForNetherStuff) {
        return woodTasks(woodItem -> woodItem.prefix + "_" + baseName, getMatch, getTask, requireNetherForNetherStuff);
    }

    private static CataloguedResource[] woodTasks(String baseName, Function<ItemHelper.WoodItems, Item> getMatch, BiFunction<ItemHelper.WoodItems, Integer, ResourceTask> getTask) {
        return woodTasks(baseName, getMatch, getTask, false);
    }

    private static void tools(String toolMaterialName, Item pickaxeItem, Item shovelItem, Item swordItem, Item axeItem, Item hoeItem) {
        crafted(toolMaterialName + "_pickaxe", pickaxeItem);
        crafted(toolMaterialName + "_shovel", shovelItem);
        crafted(toolMaterialName + "_sword", swordItem);
        crafted(toolMaterialName + "_axe", axeItem);
        crafted(toolMaterialName + "_hoe", hoeItem);
    }

    private static void armor(String armorMaterialName, Item helmetItem, Item chestplateItem, Item leggingsItem, Item bootsItem) {
        crafted(armorMaterialName + "_helmet", helmetItem);
        crafted(armorMaterialName + "_chestplate", chestplateItem);
        crafted(armorMaterialName + "_leggings", leggingsItem);
        crafted(armorMaterialName + "_boots", bootsItem);
    }

    private static void alias(String newName, String original) {
        if (!nameToResourceTask.containsKey(original) || !nameToItemMatches.containsKey(original)) {
            Debug.logWarning("Invalid resource: " + original + ". Will not create alias.");
        } else {
            nameToResourceTask.put(newName, nameToResourceTask.get(original));
            nameToOriginal.put(newName, original);
            nameToItemMatches.put(newName, nameToItemMatches.get(original));
        }
    }

    private static class CataloguedResource {
        private final Item[] _targets;
        private final Function<Integer, ResourceTask> _getResource;

        private boolean _mineIfPresent;
        private boolean _forceDimension = false;
        private Dimension _targetDimension;
        // What the planner needs to know (docs/shopping-list.md); no effect on the task itself.
        private Kind _kind = Kind.OTHER;
        private MiningRequirement _requirement = MiningRequirement.HAND;
        private final Map<String, Integer> _inputs = new LinkedHashMap<>();
        private final List<String> _tools = new ArrayList<>();
        private String _station;
        private Block[] _mines = new Block[0];
        /** Also found as blocks, besides its own way (docs/procurement.md). */
        private Block[] _alsoMined = new Block[0];
        private MiningRequirement _alsoMinedWith = MiningRequirement.HAND;
        private Block[] _grows = new Block[0];
        private Item[] _seeds = new Item[0];
        private Class<?> _mobClass;
        private double _perKill = 1;
        private double _search;

        public CataloguedResource(Item[] targets, Function<Integer, ResourceTask> getResource) {
            _targets = targets;
            _getResource = getResource;
        }

        CataloguedResource plannedAs(Kind kind) {
            _kind = kind;
            return this;
        }

        CataloguedResource planned(Kind kind, MiningRequirement requirement) {
            _requirement = requirement;
            return plannedAs(kind);
        }

        CataloguedResource mines(Block... blocks) {
            _mines = blocks;
            return this;
        }

        /** Where it is found for the planner's offers, nothing else. */
        CataloguedResource alsoMined(MiningRequirement requirement, Block... blocks) {
            _alsoMined = blocks;
            _alsoMinedWith = requirement;
            return this;
        }

        CataloguedResource replantedWith(Item... seeds) {
            _seeds = seeds;
            return this;
        }

        /** Ticks to find the first one, for what isn't everywhere (jungle, desert). */
        CataloguedResource searched(double ticks) {
            _search = ticks;
            return this;
        }

        CataloguedResource droppedBy(Class<?> mobClass, double perKill) {
            _mobClass = mobClass;
            _perKill = perKill;
            return this;
        }

        CataloguedResource growsAs(Block... crops) {
            _grows = crops;
            return this;
        }

        /** One of these (catalogue name) is used up per item. */
        CataloguedResource uses(String input) {
            _inputs.merge(input, 1, Integer::sum);
            return this;
        }

        CataloguedResource needsTool(String tool) {
            _tools.add(tool);
            return this;
        }

        CataloguedResource needsStation(String station) {
            _station = station;
            return this;
        }

        ResourceInfo info(String name) {
            Set<String> items = new TreeSet<>();
            for (Item item : _targets) items.add(MinecraftItemIds.id(item));
            return new ResourceInfo(name, items, _kind, _requirement.ordinal(),
                    _forceDimension ? _targetDimension.name() : null, _inputs, _tools, _station, _perKill, _search);
        }

        public CataloguedResource mineIfPresent() {
            _mineIfPresent = true;
            return this;
        }

        public CataloguedResource dontMineIfPresent() {
            _mineIfPresent = false;
            return this;
        }

        public CataloguedResource forceDimension(Dimension dimension) {
            _forceDimension = true;
            _targetDimension = dimension;
            return this;
        }

        public CataloguedResource anyDimension() {
            _forceDimension = false;
            return this;
        }

        boolean forcesOtherDimensionThanOverworld() {
            return _forceDimension && _targetDimension != Dimension.OVERWORLD;
        }

        public ResourceTask getResource(int count) {
            ResourceTask result = _getResource.apply(count);
            if (_mineIfPresent) {
                result = result.mineIfPresent(ItemHelper.itemsToBlocks(_targets));
            }
            if (_forceDimension) {
                result = result.forceDimension(_targetDimension);
            }
            return result;
        }
    }
}
