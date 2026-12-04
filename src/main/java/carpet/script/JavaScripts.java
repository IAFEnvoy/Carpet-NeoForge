package carpet.script;

import carpet.script.exception.CarpetExpressionException;
import carpet.script.value.Value;
import net.neoforged.fml.ModList;

import java.util.List;

/**
 * Entry point that can be loaded on installations without Rhino.
 */
public final class JavaScripts {
    private JavaScripts() {
    }

    public static boolean isAvailable() {
        return ModList.get() != null && ModList.get().isLoaded("rhino");
    }

    static Engine create() {
        if (!isAvailable()) {
            throw new CarpetExpressionException("Install the Rhino mod to use Carpet scripting", null);
        }
        return new RhinoScriptEngine();
    }

    interface Engine {
        Value evaluate(CarpetExpression expression, CarpetContext context, String code, boolean loadModule);

        Value invoke(CarpetContext context, Module module, String name, List<Integer> coordinates, String arguments,
                     boolean allowExpressions);

        void validate(Module module, String code);

        List<String> globals(Module module);
    }
}
