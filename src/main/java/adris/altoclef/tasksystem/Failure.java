package adris.altoclef.tasksystem;

/**
 * A reported failure: what went wrong and which task reported it first ({@code origin}, the deepest task when a
 * failure bubbles up through {@link Task#onChildFailed}).
 */
public record Failure(FailReason reason, String detail, String origin) {
    @Override
    public String toString() {
        return reason + (detail == null || detail.isEmpty() ? "" : ": " + detail) + " (" + origin + ")";
    }
}
