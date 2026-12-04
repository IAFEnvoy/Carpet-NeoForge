package carpet.script;

import carpet.script.value.Value;

@FunctionalInterface
public interface LazyValue {
    LazyValue FALSE = (c, t) -> Value.FALSE;
    LazyValue TRUE = (c, t) -> Value.TRUE;
    LazyValue NULL = (c, t) -> Value.NULL;
    LazyValue ZERO = (c, t) -> Value.ZERO;

    Value evalValue(Context c, Context.Type type);

    default Value evalValue(Context c) {
        return this.evalValue(c, Context.Type.NONE);
    }
}
