package carpet.script.language;

import carpet.script.Context;
import carpet.script.Expression;
import carpet.script.argument.FunctionArgument;
import carpet.script.exception.InternalExpressionException;
import carpet.script.value.ListValue;
import carpet.script.value.StringValue;
import carpet.script.value.Value;

import java.util.Locale;

public class Functions {
    public static void apply(Expression expression) // public just to get the javadoc right
    {
        // Compatibility API for Java modules and named script callbacks.
        expression.addContextFunction("import", -1, (c, t, lv) ->
        {
            if (lv.isEmpty()) {
                throw new InternalExpressionException("'import' needs at least a module name to import, and list of values to import");
            }
            String moduleName = lv.getFirst().getString();
            c.host.importModule(c, moduleName);
            moduleName = moduleName.toLowerCase(Locale.ROOT);
            if (lv.size() > 1) {
                c.host.importNames(c, expression.module, moduleName, lv.subList(1, lv.size()).stream().map(Value::getString).toList());
            }
            return t == Context.VOID ? Value.NULL : ListValue.wrap(c.host.availableImports(moduleName).map(StringValue::new));
        });


        expression.addContextFunction("call", -1, (context, type, args) -> {
            if (args.isEmpty()) throw new InternalExpressionException("'call' expects a function");
            FunctionArgument call = FunctionArgument.findIn(context, expression.module, args, 0, false);
            return call.function.callInContext(context, type, call.args).evalValue(context, type);
        });
    }
}
