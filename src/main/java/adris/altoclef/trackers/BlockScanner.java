package adris.altoclef.trackers;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.diagnostics.Diagnostics;
import adris.altoclef.eventbus.EventBus;
import adris.altoclef.eventbus.events.BlockPlaceEvent;
import adris.altoclef.eventbus.events.ChunkLoadEvent;
import adris.altoclef.multiversion.blockpos.BlockPosVer;
import adris.altoclef.trackers.blacklisting.WorldLocateBlacklist;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.BaritoneHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.time.TimerGame;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

public class BlockScanner {

    private static final boolean LOG = false;
    private static final int CACHED_POSITIONS_PER_BLOCK = 40;
    /** Per chunk, block and 16 layers; more of the same are only known close by. */
    private static final int POSITIONS_PER_SECTION = 16;


    private final AltoClef mod;
    private final TimerGame rescanTimer = new TimerGame(1);

    private final HashMap<Block, HashSet<BlockPos>> trackedBlocks = new HashMap<>();
    /** Only used by the scan thread. */
    private final BlockIndex<ChunkPos, Block> index = new BlockIndex<>();
    private final HashMap<ChunkPos, Long> scannedChunks = new HashMap<>();
    /** Blocks have changed there since the last scan. */
    private final Set<ChunkPos> changedChunks = ConcurrentHashMap.newKeySet();
    private final WorldLocateBlacklist blacklist = new WorldLocateBlacklist();
    /** What the last scan found, replaced as a whole. */
    private volatile Map<Block, List<BlockPos>> scannedBlocks = Map.of();
    private Dimension scanDimension = Dimension.OVERWORLD;
    private World scanWorld = null;

    private volatile boolean scanning = false;
    private volatile boolean forceStop = false;
    private final ScanStats stats = new ScanStats();
    private final TimerGame statsTimer = new TimerGame(60);


    public BlockScanner(AltoClef mod) {
        this.mod = mod;

        EventBus.subscribe(BlockPlaceEvent.class, evt -> addBlock(evt.blockState.getBlock(), evt.blockPos));
        // Also sent again while it is loaded.
        EventBus.subscribe(ChunkLoadEvent.class, evt -> {
            if (evt.chunk != null) changedChunks.add(evt.chunk.getPos());
        });
    }


    public void addBlock(Block block, BlockPos pos) {
        if (!isBlockAtPosition(pos, block)) {
            Debug.logInternal("INVALID SET: " + block + " " + pos);
            return;
        }

        if (trackedBlocks.containsKey(block)) {
            trackedBlocks.get(block).add(pos);
        } else {
            HashSet<BlockPos> set = new HashSet<>();
            set.add(pos);

            trackedBlocks.put(block, set);
        }
    }


    public void requestBlockUnreachable(BlockPos pos, int allowedFailures) {
        blacklist.blackListItem(mod, pos, allowedFailures);
    }

    //TODO replace four with config
    public void requestBlockUnreachable(BlockPos pos) {
        blacklist.blackListItem(mod, pos, 4);
    }


    public boolean isUnreachable(BlockPos pos) {
        return blacklist.unreachable(pos);
    }

    public List<BlockPos> getKnownLocations(Block... blocks) {
        List<BlockPos> locations = new LinkedList<>();

        for (Block block : blocks) {
            if (!trackedBlocks.containsKey(block)) continue;

            locations.addAll(trackedBlocks.get(block));
        }
        locations.removeIf(this::isUnreachable);

        return locations;
    }

    /**
     * Scans a radius for the closest block of a given type .
     *
     * @param pos    The center of this radius
     * @param range  Radius to scan for
     * @param blocks What blocks to check for
     */
    public Optional<BlockPos> getNearestWithinRange(Vec3d pos, double range, Block... blocks) {
        Optional<BlockPos> nearest = getNearestBlock(pos, blocks);

        if (nearest.isEmpty() || nearest.get().isWithinDistance(pos, range)) return nearest;

        return Optional.empty();
    }

    public Optional<BlockPos> getNearestWithinRange(BlockPos pos, double range, Block... blocks) {
        return getNearestWithinRange(new Vec3d(pos.getX(), pos.getY(), pos.getZ()), range, blocks);
    }


    public boolean anyFound(Block... blocks) {
        return anyFound((block) -> true, blocks);
    }


    public boolean anyFound(Predicate<BlockPos> isValidTest, Block... blocks) {
        for (Block block : blocks) {
            if (!trackedBlocks.containsKey(block)) continue;

            for (BlockPos pos : trackedBlocks.get(block)) {
                if (isValidTest.test(pos) && mod.getWorld().getBlockState(pos).getBlock().equals(block) && !this.isUnreachable(pos))
                    return true;
            }
        }

        return false;
    }

    public Optional<BlockPos> getNearestBlock(Block... blocks) {
        // Add juuust a little, to prevent digging down all the time/bias towards blocks BELOW the player
        return getNearestBlock(mod.getPlayer().getPos().add(0, 0.6f, 0), blocks);
    }

    public Optional<BlockPos> getNearestBlock(Vec3d pos, Block... blocks) {
        return getNearestBlock(pos, p -> true, blocks);
    }

    public Optional<BlockPos> getNearestBlock(Predicate<BlockPos> isValidTest, Block... blocks) {
        return getNearestBlock(mod.getPlayer().getPos().add(0, 0.6f, 0), isValidTest, blocks);
    }

    public Optional<BlockPos> getNearestBlock(Vec3d pos, Predicate<BlockPos> isValidTest, Block... blocks) {
        Optional<BlockPos> closest = Optional.empty();

        for (Block block : blocks) {
            Optional<BlockPos> p = getNearestBlock(block, isValidTest, pos);

            if (p.isPresent()) {
                if (closest.isEmpty()) closest = p;
                else {
                    if (BaritoneHelper.calculateGenericHeuristic(pos, WorldHelper.toVec3d(closest.get())) > BaritoneHelper.calculateGenericHeuristic(pos, WorldHelper.toVec3d(p.get()))) {
                        closest = p;
                    }
                }
            }
        }

        return closest;
    }

    public Optional<BlockPos> getNearestBlock(Block block, Vec3d fromPos) {
        return getNearestBlock(block, (pos) -> true, fromPos);
    }

    public Optional<BlockPos> getNearestBlock(Block block, Predicate<BlockPos> isValidTest, Vec3d fromPos) {
        BlockPos pos = null;
        double nearest = Double.POSITIVE_INFINITY;

        if (!trackedBlocks.containsKey(block)) {
            return Optional.empty();
        }

        for (BlockPos p : trackedBlocks.get(block)) {
            //ensure the block is there (can change upon rescan)
            if (!mod.getWorld().getBlockState(p).getBlock().equals(block)) continue;
            if (!isValidTest.test(p) || isUnreachable(p)) continue;

            double dist = BaritoneHelper.calculateGenericHeuristic(fromPos, WorldHelper.toVec3d(p));

            if (dist < nearest) {
                nearest = dist;
                pos = p;
            }
        }

        return pos != null ? Optional.of(pos) : Optional.empty();
    }

    public boolean anyFoundWithinDistance(double distance, Block... blocks) {
        return anyFoundWithinDistance(mod.getPlayer().getPos().add(0, 0.6f, 0), distance, blocks);
    }

    public boolean anyFoundWithinDistance(Vec3d pos, double distance, Block... blocks) {
        Optional<BlockPos> blockPos = getNearestBlock(blocks);
        return blockPos.map(value -> value.isWithinDistance(pos, distance)).orElse(false);
    }

    public double distanceToClosest(Block... blocks) {
        return distanceToClosest(mod.getPlayer().getPos().add(0, 0.6f, 0), blocks);
    }

    public double distanceToClosest(Vec3d pos, Block... blocks) {
        Optional<BlockPos> blockPos = getNearestBlock(blocks);
        return blockPos.map(value ->  Math.sqrt(BlockPosVer.getSquaredDistance(value, pos))).orElse(Double.POSITIVE_INFINITY);
    }

    // Checks if 'pos' one of 'blocks' block
    // Returns false if incorrect or undetermined/unsure
    public boolean isBlockAtPosition(BlockPos pos, Block... blocks) {
        if (isUnreachable(pos)) {
            return false;
        }

        if (!mod.getChunkTracker().isChunkLoaded(pos)) {
            return false;
        }

        ClientWorld world = MinecraftClient.getInstance().world;
        if (world == null) {
            return false;
        }
        try {
            for (Block block : blocks) {
                if (world.isAir(pos) && WorldHelper.isAir(block)) {
                    return true;
                }
                BlockState state = world.getBlockState(pos);
                if (state.getBlock() == block) {
                    return true;
                }
            }
            return false;
        } catch (NullPointerException e) {
            // Probably out of chunk. This means we can't judge its state.
            return false;
        }
    }

    public void reset() {
        trackedBlocks.clear();
        scannedBlocks = Map.of();
        rescanTimer.forceElapse();
        blacklist.clear();
        // Seen by a scan that is running, or else by the next one: what it knows belongs to the old world.
        forceStop = true;
    }

    public void tick() {
        if (mod.getWorld() == null || mod.getPlayer() == null) return;
        //be maximally aware of the closest blocks around you
        scanCloseBlocks();
        if (!rescanTimer.elapsed() || scanning) return;
        if (statsTimer.elapsed()) {
            statsTimer.reset();
            stats.log();
        }

        if (scanDimension != WorldHelper.getCurrentDimension() || mod.getWorld() != scanWorld) {
            if (LOG) {
                mod.log("BlockScanner: new dimension or world detected, resetting data!");
            }
            reset();
            scanWorld = mod.getWorld();
            scanDimension = WorldHelper.getCurrentDimension();
            return;
        }

        scanning = true;
        new Thread(() -> {
            try {
                rescan(mod.getModSettings().getScanRadius());
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                rescanTimer.reset();
                scanning = false;
            }
        }).start();
    }

    private void scanCloseBlocks() {
        trackedBlocks.values().forEach(Set::clear);
        for (Map.Entry<Block, List<BlockPos>> entry : scannedBlocks.entrySet()) {
            trackedBlocks.computeIfAbsent(entry.getKey(), block -> new HashSet<>()).addAll(entry.getValue());
        }

        HashMap<Block, HashSet<BlockPos>> map = new HashMap<>();

        BlockPos pos = mod.getPlayer().getBlockPos();
        World world = mod.getPlayer().getWorld();

        for (int x = pos.getX() - 8; x <= pos.getX() + 8; x++) {
            for (int y = pos.getY() - 8; y < pos.getY() + 8; y++) {
                for (int z = pos.getZ() - 8; z <= pos.getZ() + 8; z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState state = world.getBlockState(p);
                    if (world.getBlockState(p).isAir()) continue;

                    Block block = state.getBlock();

                    if (map.containsKey(block)) {
                        map.get(block).add(p);
                    } else {
                        HashSet<BlockPos> set = new HashSet<>();
                        set.add(p);
                        map.put(block, set);
                    }
                }
            }
        }

        for (Map.Entry<Block, HashSet<BlockPos>> entry : map.entrySet()) {
            getFirstFewPositions(entry.getValue(),mod.getPlayer().getPos());

            if (!trackedBlocks.containsKey(entry.getKey())) {
                trackedBlocks.put(entry.getKey(), new HashSet<>());
            }

            trackedBlocks.get(entry.getKey()).addAll(entry.getValue());
        }
    }

    private void rescan(int radius) {
        long start = System.nanoTime();
        if (forceStop) {
            forceStop = false;
            index.clear();
            scannedChunks.clear();
        }

        ChunkPos playerChunkPos = mod.getPlayer().getChunkPos();
        Vec3d playerPos = mod.getPlayer().getPos();
        World world = mod.getWorld();

        // Everything is kept until it is unloaded; what comes back starts anew.
        Predicate<ChunkPos> isLoaded = pos -> world.getChunkManager().isChunkLoaded(pos.x, pos.z);
        scannedChunks.keySet().removeIf(isLoaded.negate());
        index.keepOnly(isLoaded);
        changedChunks.removeIf(isLoaded.negate());

        List<BlockIndex.Near<ChunkPos>> inRange = new ArrayList<>();
        int[] scanned = {0};
        ChunkSweep.sweep(playerChunkPos.x, playerChunkPos.z, radius,
                (x, z) -> world.getChunkManager().isChunkLoaded(x, z), (x, z) -> {
                    ChunkPos pos = new ChunkPos(x, z);
                    inRange.add(new BlockIndex.Near<>(pos, Math.max(Math.abs(x - playerChunkPos.x), Math.abs(z - playerChunkPos.z))));
                    Long last = scannedChunks.get(pos);
                    // First not changed any more, then look: what changes meanwhile is seen next time.
                    boolean changed = changedChunks.remove(pos);
                    if (ChunkSweep.isDue(getChunkDist(pos, playerChunkPos), last == null ? -1 : world.getTime() - last, changed)) {
                        scanned[0]++;
                        scannedChunks.put(pos, world.getTime());
                        index.put(pos, scanChunk(world, pos));
                    }
                    return !forceStop;
                });

        // Another world by now, the next scan starts anew.
        if (forceStop) return;

        Map<Block, List<BlockPos>> result = new HashMap<>();
        index.nearest(inRange, CACHED_POSITIONS_PER_BLOCK,
                pos -> BaritoneHelper.calculateGenericHeuristic(playerPos, WorldHelper.toVec3d(BlockPos.fromLong(pos))),
                pos -> !isUnreachable(BlockPos.fromLong(pos))
        ).forEach((block, positions) -> result.put(block, positions.stream().map(BlockPos::fromLong).toList()));
        scannedBlocks = result;
        stats.add(inRange.size(), scanned[0], System.nanoTime() - start, index);
    }

    /** A block is another one now. Called from the client thread. */
    public void onBlockChanged(BlockPos pos) {
        changedChunks.add(new ChunkPos(pos));
    }

    private int getChunkDist(ChunkPos pos1, ChunkPos pos2) {
        return Math.abs(pos1.x - pos2.x) + Math.abs(pos1.z - pos2.z);
    }


    //TODO rename
    private void getFirstFewPositions(HashSet<BlockPos> set, Vec3d playerPos) {
        Queue<BlockPos> queue = new PriorityQueue<>(Comparator.comparingDouble((pos) -> -BaritoneHelper.calculateGenericHeuristic(playerPos, WorldHelper.toVec3d(pos))));

        for (BlockPos pos : set) {
            queue.add(pos);

            if (queue.size() > CACHED_POSITIONS_PER_BLOCK) {
                queue.poll();
            }
        }

        set.clear();

        for (int i = 0; i < CACHED_POSITIONS_PER_BLOCK && !queue.isEmpty(); i++) {
            set.add(queue.poll());
        }
    }

    private Map<Block, long[]> scanChunk(World world, ChunkPos chunkPos) {
        WorldChunk chunk = world.getChunk(chunkPos.x, chunkPos.z);
        Map<Block, long[]> found = new HashMap<>();
        Map<Block, Integer> counts = new HashMap<>();
        Map<Block, Integer> inSection = new HashMap<>();
        int bottom = world.getBottomY();
        int[] tops = new int[16 * 16];
        int top = bottom;
        for (int i = 0; i < tops.length; i++) {
            // Only air above.
            tops[i] = Math.min(world.getTopY(Heightmap.Type.WORLD_SURFACE, chunkPos.getStartX() + (i & 15), chunkPos.getStartZ() + (i >> 4)) + 1,
                    world.getTopY());
            top = Math.max(top, tops[i]);
        }
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int y = bottom; y < top; y++) {
            if ((y & 15) == 0) inSection.clear();
            for (int i = 0; i < tops.length; i++) {
                if (y >= tops[i]) continue;
                pos.set(chunkPos.getStartX() + (i & 15), y, chunkPos.getStartZ() + (i >> 4));
                BlockState state = chunk.getBlockState(pos);
                if (state.isAir()) continue;
                Block block = state.getBlock();
                if (inSection.merge(block, 1, Integer::sum) > POSITIONS_PER_SECTION) continue;
                int count = counts.merge(block, 1, Integer::sum);
                long[] positions = found.get(block);
                if (positions == null || positions.length < count) {
                    positions = positions == null ? new long[8] : Arrays.copyOf(positions, positions.length * 2);
                    found.put(block, positions);
                }
                positions[count - 1] = pos.asLong();
            }
        }
        found.replaceAll((block, positions) -> Arrays.copyOf(positions, counts.get(block)));
        return found;
    }

    /** For the decision log: what scanning costs. Written by the scan thread, read between scans. */
    private static final class ScanStats {
        private int scans;
        private int known;
        private int scanned;
        private long nanos;
        private long longest;
        private int chunksKept;
        private long positionsKept;

        void add(int known, int scanned, long nanos, BlockIndex<?, ?> index) {
            chunksKept = index.size();
            positionsKept = index.positions();
            scans++;
            this.known = known;
            this.scanned += scanned;
            this.nanos += nanos;
            longest = Math.max(longest, nanos);
        }

        void log() {
            if (scans == 0) return;
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("scans", scans);
            fields.put("chunksInRange", known);
            fields.put("chunksScanned", scanned);
            fields.put("msPerScan", nanos / 1_000_000 / scans);
            fields.put("msLongest", longest / 1_000_000);
            fields.put("microsPerChunk", scanned == 0 ? 0 : nanos / 1_000 / scanned);
            fields.put("chunksKept", chunksKept);
            fields.put("positionsKept", positionsKept);
            Diagnostics.note("block_scan", "Block scan: " + scanned + " chunks in " + scans + " scans", fields);
            scans = scanned = 0;
            nanos = longest = 0;
        }
    }


}
