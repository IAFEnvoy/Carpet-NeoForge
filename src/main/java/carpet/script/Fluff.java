package carpet.script;

import carpet.script.value.FunctionUnpackedArgumentsValue;
import carpet.script.value.Value;

import java.util.ArrayList;
import java.util.List;

public final class Fluff {
    private Fluff() {
    }

    @FunctionalInterface
    public interface TriFunction<A, B, C, R> {
        R apply(A a, B b, C c);
    }

    @FunctionalInterface
    public interface QuadFunction<A, B, C, D, R> {
        R apply(A a, B b, C c, D d);
    }

    public static List<Value> unpackArguments(List<LazyValue> arguments, Context context, Context.Type type) {
        List<Value> values = new ArrayList<>(arguments.size());
        for (LazyValue argument : arguments) {
            Value value = argument.evalValue(context, type);
            if (value instanceof FunctionUnpackedArgumentsValue unpacked) {
                values.addAll(unpacked.getItems());
            } else {
                values.add(value);
            }
        }
        return values;
    }
}
