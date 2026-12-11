package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Settings chain on each kind of group as that kind: every public method {@link AbstractLightGroup} declares returning
 * the group is declared again by each kind it permits, returning that kind, so {@code owner.newKeyedGroup().lease(20)}
 * stays a {@link KeyedLightGroup}.
 */
class ChainedSettingsTest {
    /** The fewest such methods the groups have (priority, follow, lease, shadows, smooth), so a scan of none fails. */
    private static final int FEWEST_SETTINGS = 5;

    @Test
    void everySettingReturningTheGroupIsDeclaredAgainByEachKindReturningThatKind() {
        List<Method> settings = Stream.of(AbstractLightGroup.class.getDeclaredMethods())
            .filter(method -> Modifier.isPublic(method.getModifiers()))
            .filter(method -> method.getReturnType() == AbstractLightGroup.class).toList();
        assertTrue(settings.size() >= FEWEST_SETTINGS, "found " + settings);
        List<String> unchained = new ArrayList<>();
        for (Class<?> kind : AbstractLightGroup.class.getPermittedSubclasses()) {
            settings.stream().filter(setting -> !declaredAgain(kind, setting))
                .forEach(setting -> unchained.add(kind.getSimpleName() + "." + setting.getName()));
        }
        assertEquals(List.of(), unchained);
    }

    /** Whether the kind declares the setting itself, not only as the compiler's bridge, returning the kind. */
    private static boolean declaredAgain(Class<?> kind, Method setting) {
        return Stream.of(kind.getDeclaredMethods()).anyMatch(own -> !own.isBridge() && own.getReturnType() == kind
            && own.getName().equals(setting.getName())
            && Arrays.equals(own.getParameterTypes(), setting.getParameterTypes()));
    }
}
