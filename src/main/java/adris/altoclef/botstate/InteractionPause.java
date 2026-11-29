package adris.altoclef.botstate;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * "Baritone must not break / place right now" with several owners: it ends when the last one resumes, so nobody can
 * undo somebody else's pause. Owners that stop must resume.
 */
public class InteractionPause {

    private final Consumer<Boolean> target;
    private final Set<String> owners = new HashSet<>();

    public InteractionPause(Consumer<Boolean> target) {
        this.target = target;
    }

    public void pause(String owner) {
        owners.add(owner);
        target.accept(true);
    }

    public void resume(String owner) {
        owners.remove(owner);
        target.accept(!owners.isEmpty());
    }

    public void clear() {
        owners.clear();
        target.accept(false);
    }

    public Set<String> owners() {
        return Set.copyOf(owners);
    }
}
