package adris.altoclef.tasksystem.layers;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The layer of a task class, on every task class (not inherited). Checked by {@code TaskLayersTest} from the sources.
 */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.TYPE)
public @interface TaskLayer {
    Layer value();
}
