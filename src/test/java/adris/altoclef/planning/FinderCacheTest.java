package adris.altoclef.planning;

import adris.altoclef.planning.ResourceInfo.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class FinderCacheTest {

    private static final ResourceInfo COAL = ResourceInfo.of("coal", Kind.MINE, "coal"), IRON = ResourceInfo.of("raw_iron", Kind.MINE, "raw_iron");

    private final List<String> asked = new ArrayList<>();
    private final FinderCache cache = new FinderCache(way -> {
        asked.add(way.name());
        return Optional.of(new Finder.Found(asked.size(), 1));
    });

    @Test
    void remembersForAWhile() {
        cache.update(0, 0, 0, 0, 8);
        cache.find(COAL);
        cache.update(FinderCache.MAX_AGE - 1, 1, 0, 0, 8);
        assertEquals(1, cache.find(COAL).orElseThrow().cost());
        cache.update(FinderCache.MAX_AGE, 1, 0, 0, 8);
        assertEquals(2, cache.find(COAL).orElseThrow().cost());
    }

    @Test
    void asksAgainFurtherAway() {
        cache.update(0, 0, 0, 0, 8);
        cache.find(COAL);
        cache.update(5, FinderCache.MAX_MOVED, 0, 0, 8);
        cache.find(COAL);
        assertEquals(List.of("coal", "coal"), asked);
    }

    @Test
    void onlyAFewOldOnesPerPlan() {
        cache.update(0, 0, 0, 0, 0);
        cache.find(COAL);
        cache.find(IRON);
        cache.update(100, 0, 0, 0, 1);
        cache.find(COAL);
        cache.find(IRON);
        assertEquals(List.of("coal", "raw_iron", "coal"), asked);
        // the other one in the next plan
        cache.update(105, 0, 0, 0, 1);
        cache.find(COAL);
        cache.find(IRON);
        assertEquals(List.of("coal", "raw_iron", "coal", "raw_iron"), asked);
    }
}
