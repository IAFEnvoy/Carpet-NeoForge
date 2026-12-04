package carpet.script;

import carpet.script.Fluff.QuadFunction;
import carpet.script.Fluff.TriFunction;
import carpet.script.api.*;
import carpet.script.exception.*;
import carpet.script.language.*;
import carpet.script.language.Threading;
import carpet.script.value.NumericValue;
import carpet.script.value.Value;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.*;
import java.util.stream.Collectors;

public final class Expression {
    private final String expression;

    String getCodeString() {
        return this.expression;
    }

    @Nullable
    public final Module module;

    public String getModuleName() {
        return this.module == null ? "system chat" : this.module.name();
    }

    private final Map<String, RegisteredFunction> functions = new Object2ObjectOpenHashMap<>();
    private String group = "util";

    record RegisteredFunction(String group, int arity,
                              TriFunction<Context, Context.Type, List<LazyValue>, LazyValue> body) {
    }

    Map<String, String> functionGroups() {
        return this.functions.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().group()));
    }

    RegisteredFunction getFunction(String name) {
        return this.functions.get(name);
    }

    private void registerApi(String group, Consumer<Expression> register) {
        this.group = group;
        register.accept(this);
    }

    public List<String> getExpressionSnippet(Token token) {
        String code = this.getCodeString();
        List<String> output = new ArrayList<>(getExpressionSnippetLeftContext(token, code, 1));
        List<String> context = getExpressionSnippetContext(token, code);
        output.add(context.get(0) + " HERE>> " + context.get(1));
        output.addAll(getExpressionSnippetRightContext(token, code, 1));
        return output;
    }

    private static List<String> getExpressionSnippetLeftContext(Token token, String expr, int contextsize) {
        List<String> output = new ArrayList<>();
        String[] lines = expr.split("\n");
        if (lines.length == 1) {
            return output;
        }
        for (int lno = token.lineno - 1; lno >= 0 && output.size() < contextsize; lno--) {
            output.add(lines[lno]);
        }
        Collections.reverse(output);
        return output;
    }

    private static List<String> getExpressionSnippetContext(Token token, String expr) {
        List<String> output = new ArrayList<>();
        String[] lines = expr.split("\n");
        if (lines.length > 1) {
            output.add(lines[token.lineno].substring(0, token.linepos));
            output.add(lines[token.lineno].substring(token.linepos));
        } else {
            output.add(expr.substring(Math.max(0, token.pos - 40), token.pos));
            output.add(expr.substring(token.pos, Math.min(token.pos + 1 + 40, expr.length())));
        }
        return output;
    }

    private static List<String> getExpressionSnippetRightContext(Token token, String expr, int contextsize) {
        List<String> output = new ArrayList<>();
        String[] lines = expr.split("\n");
        if (lines.length == 1) {
            return output;
        }
        for (int lno = token.lineno + 1; lno < lines.length && output.size() < contextsize; lno++) {
            output.add(lines[lno]);
        }
        return output;
    }


    private static RuntimeException handleCodeException(Context c, RuntimeException exc, Expression e, Token token) {
        switch (exc) {
            case ExitStatement exitStatement -> {
                return exc;
            }
            case IntegrityException integrityException -> {
                return exc;
            }
            case final InternalExpressionException iee -> {
                return iee.promote(c, e, token);
            }
            case ArithmeticException arithmeticException -> {
                return new ExpressionException(c, e, token, "Your math is wrong, " + exc.getMessage());
            }
            case ResolvedException resolvedException -> {
                return exc;
            }
            default -> {
            }
        }
        // unexpected really - should be caught earlier and converted to InternalExpressionException
        CarpetScriptServer.LOG.error("Unexpected exception while running a script API call", exc);
        return new ExpressionException(c, e, token, "Internal error (please report this issue to Carpet) while evaluating: " + exc);
    }

    public void addUnaryFunction(String name, Function<Value, Value> function) {
        this.addContextFunction(name, 1, (context, type, args) -> function.apply(args.getFirst()));
    }

    public void addBinaryFunction(String name, BiFunction<Value, Value, Value> function) {
        this.addContextFunction(name, 2, (context, type, args) -> function.apply(args.getFirst(), args.get(1)));
    }

    public void addFunction(String name, Function<List<Value>, Value> function) {
        this.addContextFunction(name, -1, (context, type, args) -> function.apply(args));
    }

    public void addBinaryContextFunction(String name, QuadFunction<Context, Context.Type, Value, Value, Value> function) {
        this.addLazyFunction(name, 2, (context, type, args) -> {
            Value result = function.apply(context, type, args.get(0).evalValue(context), args.get(1).evalValue(context));
            return (frame, resultType) -> result;
        });
    }

    public void addMathematicalUnaryFunction(String name, DoubleUnaryOperator fun) {
        this.addUnaryFunction(name, (v) -> new NumericValue(fun.applyAsDouble(NumericValue.asNumber(v).getDouble())));
    }

    public void addMathematicalUnaryIntFunction(String name, DoubleToLongFunction fun) {
        this.addUnaryFunction(name, (v) -> new NumericValue(fun.applyAsLong(NumericValue.asNumber(v).getDouble())));
    }

    public void addMathematicalBinaryIntFunction(String name, LongBinaryOperator fun) {
        this.addBinaryFunction(name, (w, v) ->
                new NumericValue(fun.applyAsLong(NumericValue.asNumber(w).getLong(), NumericValue.asNumber(v).getLong())));
    }

    public void addMathematicalBinaryFunction(String name, DoubleBinaryOperator fun) {
        this.addBinaryFunction(name, (w, v) ->
                new NumericValue(fun.applyAsDouble(NumericValue.asNumber(w).getDouble(), NumericValue.asNumber(v).getDouble())));
    }


    public void addLazyFunction(String name, int arity, TriFunction<Context, Context.Type, List<LazyValue>, LazyValue> function) {
        this.functions.put(name, new RegisteredFunction(this.group, arity, function));
    }

    public void addLazyFunction(String name, TriFunction<Context, Context.Type, List<LazyValue>, LazyValue> function) {
        this.addLazyFunction(name, -1, function);
    }

    public void addLazyUnaryFunction(String name, TriFunction<Context, Context.Type, LazyValue, LazyValue> function) {
        this.addLazyFunction(name, 1, (context, type, args) -> function.apply(context, type, args.getFirst()));
    }

    public void addLazyBinaryFunction(String name, QuadFunction<Context, Context.Type, LazyValue, LazyValue, LazyValue> function) {
        this.addLazyFunction(name, 2, (context, type, args) -> function.apply(context, type, args.getFirst(), args.get(1)));
    }

    public void addContextFunction(String name, int arity, TriFunction<Context, Context.Type, List<Value>, Value> function) {
        this.addTypedContextFunction(name, arity, Context.NONE, function);
    }

    public void addTypedContextFunction(String name, int arity, Context.Type argumentType,
                                        TriFunction<Context, Context.Type, List<Value>, Value> function) {
        this.addLazyFunction(name, arity, (context, type, args) -> {
            List<Value> values = Fluff.unpackArguments(args, context, argumentType);
            if (arity >= 0 && values.size() != arity) {
                throw new InternalExpressionException(name + " expects " + arity + " arguments, got " + values.size());
            }
            Value result = function.apply(context, type, values);
            return (frame, resultType) -> result;
        });
    }

    Value invokeFunction(RegisteredFunction function, Context context, List<LazyValue> arguments) {
        return this.evaluatePartial(() -> {
            if (ScriptHost.mainThread != Thread.currentThread() && Thread.currentThread().isInterrupted()) {
                throw new InternalExpressionException("Thread interrupted");
            }
            try {
                return function.body().apply(context, Context.NONE, arguments);
            } catch (RuntimeException error) {
                throw handleCodeException(context, error, this, Token.NONE);
            }
        }, context, Context.NONE);
    }

    public void setAnyVariable(Context c, String name, LazyValue lv) {
        if (name.startsWith("global_")) {
            c.host.setGlobalVariable(this.module, name, lv);
        } else {
            c.setVariable(name, lv);
        }
    }

    public LazyValue getOrSetAnyVariable(Context c, String name) {
        LazyValue variable;
        if (!name.startsWith("global_")) {
            variable = c.getVariable(name);
            if (variable != null) {
                return variable;
            }
        }
        variable = c.host.getGlobalVariable(this.module, name);
        if (variable != null) {
            return variable;
        }
        variable = (_c, _t) -> _c.host.strict ? Value.UNDEF.reboundedTo(name) : Value.NULL.reboundedTo(name);
        this.setAnyVariable(c, name, variable);
        return variable;
    }

    Expression(@Nullable Module module, String expression) {
        this.module = module;
        this.expression = this.stripExpression(expression);
        Operators.apply(this);
        ControlFlow.apply(this);
        Functions.apply(this);
        Arithmetic.apply(this);
        Sys.apply(this);
        Threading.apply(this);
        Loops.apply(this);
        DataStructures.apply(this);
        this.registerApi("world", WorldAccess::apply);
        this.registerApi("entities", Entities::apply);
        this.registerApi("inventory", Inventories::apply);
        this.registerApi("world", BlockIterators::apply);
        this.registerApi("server", Auxiliary::apply);
        this.registerApi("tasks", carpet.script.api.Threading::apply);
        this.registerApi("scoreboard", Scoreboards::apply);
        this.registerApi("server", Monitoring::apply);
    }

    private String stripExpression(String expression) {
        return expression.stripTrailing().replaceAll("\\r\\n?", "\n").replaceAll("\\t", "   ");
    }


    public Value evaluatePartial(Supplier<LazyValue> exprProvider, Context c, Context.Type expectedType) {
        try {
            return exprProvider.get().evalValue(c, expectedType);
        } catch (ContinueStatement | BreakStatement exc) {
            throw new ExpressionException(c, this, "Control flow functions such as continue or break can only be used in loops.");
        } catch (ExitStatement exit) {
            return exit.retval == null ? Value.NULL : exit.retval;
        } catch (StackOverflowError ignored) {
            throw new ExpressionException(c, this, "Your thoughts are too deep");
        } catch (InternalExpressionException exc) {
            throw new ExpressionException(c, this, "Your expression result is incorrect: " + exc.getMessage());
        } catch (ArithmeticException exc) {
            throw new ExpressionException(c, this, "The final result is incorrect: " + exc.getMessage());
        }
    }

}
