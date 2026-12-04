package carpet.script.argument;

import carpet.script.Context;
import carpet.script.Module;
import carpet.script.ScriptHost;
import carpet.script.command.CommandArgument;
import carpet.script.exception.InternalExpressionException;
import carpet.script.value.FunctionValue;
import carpet.script.value.ListValue;
import carpet.script.value.Value;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;

public class FunctionArgument extends Argument {
    public final FunctionValue function;
    public final List<Value> args;

    private FunctionArgument(@Nullable FunctionValue function, int offset, List<Value> args) {
        super(offset);
        this.function = function;
        this.args = args;
    }

    /**
     * @param c         context
     * @param module    module
     * @param params    list of params
     * @param offset    offset where to start looking for functional argument
     * @param allowNone none indicates no function present, otherwise it will croak
     * @return argument data
     */
    public static FunctionArgument findIn(
            Context c,
            Module module,
            List<Value> params,
            int offset,
            boolean allowNone) {
        Value functionValue = params.get(offset);
        if (functionValue.isNull()) {
            if (allowNone) {
                return new FunctionArgument(null, offset + 1, Collections.emptyList());
            }
            throw new InternalExpressionException("function argument cannot be null");
        }
        if (!(functionValue instanceof FunctionValue)) {
            String name = functionValue.getString();
            functionValue = c.host.getAssertFunction(module, name);
        }
        return new FunctionArgument((FunctionValue) functionValue, params.size(), params.subList(offset + 1, params.size()));
    }

    public static FunctionArgument fromCommandSpec(ScriptHost host, Value funSpec) throws CommandSyntaxException {
        FunctionValue function;
        List<Value> args = Collections.emptyList();
        if (!(funSpec instanceof ListValue)) {
            funSpec = ListValue.of(funSpec);
        }
        List<Value> params = ((ListValue) funSpec).getItems();
        if (params.isEmpty()) {
            throw CommandArgument.error("Function has empty spec");
        }
        Value first = params.getFirst();
        if (first instanceof FunctionValue) {
            function = (FunctionValue) first;
        } else {
            String name = first.getString();
            function = host.getFunction(name);
            if (function == null) {
                throw CommandArgument.error("Function " + name + " is not defined yet");
            }
        }
        if (params.size() > 1) {
            args = params.subList(1, params.size());
        }
        return new FunctionArgument(function, 0, args);
    }
}
