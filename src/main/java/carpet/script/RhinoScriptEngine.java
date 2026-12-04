package carpet.script;

import carpet.CarpetSettings;
import carpet.script.exception.CarpetExpressionException;
import carpet.script.exception.ExpressionException;
import carpet.script.exception.InternalExpressionException;
import carpet.script.value.*;
import carpet.utils.Messenger;
import dev.latvian.mods.rhino.*;
import dev.latvian.mods.rhino.Context;
import dev.latvian.mods.rhino.json.JsonParser;
import dev.latvian.mods.rhino.util.ClassVisibilityContext;
import dev.latvian.mods.rhino.util.DefaultValueTypeHint;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Supplier;

import static dev.latvian.mods.rhino.ScriptableObject.*;

/**
 * The only class that links to the optional Rhino mod.
 */
final class RhinoScriptEngine implements JavaScripts.Engine {
    private static final int INSTRUCTION_LIMIT = 5_000_000;
    private static final int MAX_CONTAINER_SIZE = 100_000;
    private static final int MAX_CONVERSION_DEPTH = 64;
    private static final int API_ATTRIBUTES = READONLY | PERMANENT | DONTENUM;
    private static final Set<String> POSITION_VARIABLES = Set.of("x", "y", "z", "p", "_", "_x", "_y", "_z", "_i", "_a");
    private static final Set<String> LAZY_CALLBACK_APIS = Set.of("without_updates", "scan", "volume", "in_dimension", "task_dock", "profile_expr");

    private final Map<Module, AppScope> scopes = new HashMap<>();
    private final ThreadLocal<@Nullable CarpetContext> frames = new ThreadLocal<>();

    private static final class ScriptLimit extends Error {
    }

    private static final class RhinoContext extends Context {
        private int instructions;

        private RhinoContext(ContextFactory factory) {
            super(factory);
            this.setInstructionObserverThreshold(10_000);
        }

        @Override
        public boolean visibleToScripts(String name, ClassVisibilityContext context) {
            return false;
        }

        @Override
        protected void observeInstructionCount(int count) {
            this.instructions += count;
            if (this.instructions > INSTRUCTION_LIMIT || Thread.currentThread().isInterrupted()) {
                throw new ScriptLimit();
            }
        }
    }

    private static final ContextFactory CONTEXTS = new ContextFactory() {
        @Override
        protected Context createContext() {
            return new RhinoContext(this);
        }
    };

    @Override
    public Value evaluate(CarpetExpression expression, CarpetContext frame, String code, boolean loadModule) {
        return this.withFrame(frame, () -> {
            Context cx = CONTEXTS.enter();
            Module module = expression.getExpr().module;
            AppScope app = this.scopes.computeIfAbsent(module, ignored -> this.createScope(cx, expression));
            if (!CarpetSettings.scriptsOptimization || !Objects.equals(app.lastSource, code)) {
                if (CarpetSettings.scriptsDebugging)
                    CarpetScriptServer.LOG.info("Compiling JavaScript in {}", sourceName(module));
                app.lastScript = cx.compileString(code, sourceName(module), 1, null);
                app.lastSource = code;
            }
            Object result = app.lastScript.exec(cx, app.scope);
            this.registerFunctions(cx, expression.getExpr(), frame, app, loadModule);
            return this.fromJs(cx, app, result, 0);
        });
    }

    @Override
    public Value invoke(CarpetContext frame, Module module, String name, List<Integer> coordinates, String arguments,
                        boolean allowExpressions) {
        return this.withFrame(frame, () -> {
            Context cx = CONTEXTS.enter();
            AppScope app = this.scopes.get(module);
            Function function = app == null ? null : app.registered.get(name);
            if (function == null || frame.host.getFunction(name) == null) {
                throw new InternalExpressionException("Unknown JavaScript function " + name);
            }
            List<Object> args = new ArrayList<>();
            if (coordinates != null) args.addAll(coordinates);
            if (!arguments.isBlank()) {
                String input = "[\n" + arguments + "\n]";
                Object parsed;
                try {
                    parsed = allowExpressions
                            ? cx.evaluateString(app.scope, input, "/script invoke " + name, 1, null)
                            : new JsonParser(app.scope).parseValue(cx, input);
                } catch (JsonParser.ParseException error) {
                    throw new InternalExpressionException("Expected comma-separated JSON arguments: " + error.getMessage());
                }
                if (!(parsed instanceof NativeArray array) || array.getLength() > MAX_CONTAINER_SIZE) {
                    throw new InternalExpressionException("Expected an array of JavaScript arguments");
                }
                for (int i = 0; i < array.getLength(); i++) {
                    Object argument = getProperty(array, i, cx);
                    args.add(argument == NOT_FOUND ? Undefined.INSTANCE : argument);
                }
            }
            return this.fromJs(cx, app, cx.callSync(function, app.scope, app.scope, args.toArray()), 0);
        });
    }

    @Override
    public void validate(Module module, String code) {
        this.withFrame(null, () -> {
            CONTEXTS.enter().compileString(code, sourceName(module), 1, null);
            return null;
        });
    }

    @Override
    public List<String> globals(Module module) {
        AppScope app = this.scopes.get(module);
        if (app == null) return List.of();
        return Arrays.stream(app.scope.getIds(CONTEXTS.enter())).map(Object::toString).sorted().toList();
    }

    private static String sourceName(Module module) {
        return module == null ? "/script run" : module.name() + ".js";
    }

    private <T> T withFrame(CarpetContext frame, Supplier<T> action) {
        CarpetContext previous = this.frames.get();
        if (!CONTEXTS.enter().hasTopCallScope()) ((RhinoContext) CONTEXTS.enter()).instructions = 0;
        if (frame != null) this.frames.set(frame);
        try {
            return action.get();
        } catch (ScriptLimit error) {
            throw new CarpetExpressionException("JavaScript instruction limit exceeded", null);
        } catch (RhinoException | InternalExpressionException error) {
            throw new CarpetExpressionException(error.getMessage(), null);
        } finally {
            if (previous == null) this.frames.remove();
            else this.frames.set(previous);
        }
    }

    private AppScope createScope(Context cx, CarpetExpression expression) {
        ScriptableObject scope = cx.initSafeStandardObjects();
        Scriptable mc = cx.newObject(scope);
        AppScope app = new AppScope(scope, expression.getExpr());
        HashMap<String, Scriptable> groups = new HashMap<>();
        Map<String, String> apiGroups = expression.apiGroups();
        for (String groupName : apiGroups.values()) {
            groups.computeIfAbsent(groupName, key -> {
                Scriptable namespace = cx.newObject(scope);
                defineProperty(mc, key, namespace, API_ATTRIBUTES, cx);
                return namespace;
            });
        }
        apiGroups.forEach((name, groupName) -> {
            Scriptable group = groups.get(groupName);
            var function = new BaseFunction(scope, getFunctionPrototype(scope, cx)) {
                @Override
                public Object call(Context js, Scriptable ignored, Scriptable self, Object[] args) {
                    return RhinoScriptEngine.this.invokeApi(js, app, name, args);
                }
            };
            defineProperty(group, name, function, API_ATTRIBUTES, cx);
            if (!groups.containsKey(name)) defineProperty(mc, name, function, API_ATTRIBUTES, cx);
        });
        // Flat function names make existing API calls easy to move to JavaScript.
        // The same objects also expose the functions in groups, like mc.world or mc.inventory.
        defineProperty(scope, "mc", mc, API_ATTRIBUTES, cx);
        for (Map.Entry<String, String> entry : apiGroups.entrySet()) {
            String name = entry.getKey();
            if (name.equals("eval") || name.equals("import") || POSITION_VARIABLES.contains(name) || hasProperty(scope, name, cx))
                continue;
            Object function = getProperty(groups.get(entry.getValue()), name, cx);
            defineProperty(scope, name, function, DONTENUM, cx);
        }
        for (String name : POSITION_VARIABLES) {
            scope.defineProperty(name, () -> {
                CarpetContext frame = this.frames.get();
                LazyValue value = frame == null ? null : frame.getVariable(name);
                return value == null ? Undefined.INSTANCE : this.toJs(CONTEXTS.enter(), app, value.evalValue(frame), 0);
            }, null, DONTENUM);
        }

        Scriptable events = cx.newObject(scope);
        defineProperty(mc, "events", events, API_ATTRIBUTES, cx);
        this.bind(cx, app, events, "exists", args -> args.length == 1 && CarpetEventServer.Event.getEvent(
                cx.toString(args[0]), ((CarpetScriptHost) this.frame().host).scriptServer()) != null);
        this.bind(cx, app, events, "on", args -> {
            if (args.length != 2 || !(args[1] instanceof Function callback)) {
                throw new InternalExpressionException("mc.events.on expects an event name and a function");
            }
            CarpetContext frame = this.frame();
            String event = cx.toString(args[0]);
            CarpetScriptServer server = ((CarpetScriptHost) frame.host).scriptServer();
            if (CarpetEventServer.Event.byName.containsKey(event)) {
                server.events.addBuiltInEvent(event, frame.host, this.callback(cx, app, event + "$" + app.nextCallback++, callback), null);
            } else {
                return server.events.handleCustomEvent(event, (CarpetScriptHost) frame.host, this.callback(cx, app, event, callback), null);
            }
            return true;
        });
        this.bind(cx, app, events, "off", args -> args.length == 1 && ((CarpetScriptHost) this.frame().host).scriptServer().events
                .removeBuiltInEvent(cx.toString(args[0]), (CarpetScriptHost) this.frame().host));
        Scriptable console = cx.newObject(scope);
        defineProperty(scope, "console", console, API_ATTRIBUTES, cx);
        for (String level : List.of("log", "info", "warn", "error")) {
            this.bind(cx, app, console, level, args -> {
                String line = String.join(" ", Arrays.stream(args).map(cx::toString).toList());
                if (level.equals("error") || level.equals("warn"))
                    CarpetScriptServer.LOG.warn("[{}] {}", sourceName(app.expression.module), line);
                else CarpetScriptServer.LOG.info("[{}] {}", sourceName(app.expression.module), line);
                Messenger.m(this.frame().source(), "w " + line);
                return Undefined.INSTANCE;
            });
        }
        if (expression.getExpr().module != null) {
            Scriptable module = cx.newObject(scope);
            defineProperty(scope, "module", module, API_ATTRIBUTES, cx);
            Scriptable exports = cx.newObject(scope);
            putProperty(module, "exports", exports, cx);
            defineProperty(scope, "exports", exports, API_ATTRIBUTES, cx);
            this.bind(cx, app, scope, "require", args -> {
                if (args.length != 1) throw new InternalExpressionException("require expects one module name");
                String name = cx.toString(args[0]);
                CarpetContext frame = this.frame();
                CarpetScriptHost host = (CarpetScriptHost) frame.host;
                Module dependency;
                try {
                    dependency = host.importJavaScriptModule(frame, name);
                } catch (CarpetExpressionException error) {
                    throw new InternalExpressionException(error.getMessage());
                }
                AppScope imported = this.scopes.get(dependency);
                return getProperty((Scriptable) getProperty(imported.scope, "module", cx), "exports", cx);
            });
        }
        return app;
    }

    private void bind(Context cx, AppScope app, Scriptable target, String name, java.util.function.Function<Object[], Object> action) {
        defineProperty(target, name, new BaseFunction(app.scope, getFunctionPrototype(app.scope, cx)) {
            @Override
            public Object call(Context context, Scriptable ignored, Scriptable self, Object[] args) {
                try {
                    return action.apply(args);
                } catch (InternalExpressionException error) {
                    throw Context.reportRuntimeError(error.getMessage(), context);
                }
            }
        }, API_ATTRIBUTES, cx);
    }

    private CarpetContext frame() {
        return Objects.requireNonNull(this.frames.get(), "No active Carpet script call");
    }

    private void registerFunctions(Context cx, Expression expression, CarpetContext frame, AppScope app,
                                   boolean loadModule) {
        Map<String, Function> functions = new LinkedHashMap<>();
        this.collectFunctions(cx, app.scope, functions);
        Object module = getProperty(app.scope, "module", cx);
        if (module instanceof Scriptable scriptModule && getProperty(scriptModule, "exports", cx) instanceof Scriptable exports) {
            this.collectFunctions(cx, exports, functions);
        }
        Function config = functions.remove("__config");
        app.callbacks.keySet().retainAll(functions.values());
        functions.forEach((name, function) -> app.callbacks.computeIfAbsent(function, key -> this.callback(cx, app, name, key)));
        if (loadModule && config != null) {
            this.registerFunction(cx, expression, frame, app, "__config", config);
        }
        functions.forEach((name, function) -> this.registerFunction(cx, expression, frame, app, name, function));
    }

    private void collectFunctions(Context cx, Scriptable scope, Map<String, Function> functions) {
        for (Object id : scope.getIds(cx)) {
            if (id instanceof String name && getProperty(scope, name, cx) instanceof Function function) {
                functions.put(name, function);
            }
        }
    }

    private void registerFunction(Context cx, Expression expression, CarpetContext frame, AppScope app,
                                  String name, Function function) {
        if (app.registered.put(name, function) != function) {
            frame.host.addUserDefinedFunction(frame, expression.module, name,
                    app.callbacks.computeIfAbsent(function, key -> this.callback(cx, app, name, key)));
        }
    }

    private FunctionValue callback(Context cx, AppScope app, String name, Function function) {
        int length = (int) cx.toNumber(getProperty(function, "length", cx));
        return new FunctionValue(app.expression, name, length, (context, arguments) -> {
            CarpetContext callbackFrame = (CarpetContext) context;
            return this.withFrame(callbackFrame, () -> {
                Context js = CONTEXTS.enter();
                Object[] converted = arguments.stream().map(argument -> this.toJs(js, app, argument, 0)).toArray();
                return this.fromJs(js, app, js.callSync(function, app.scope, app.scope, converted), 0);
            });
        });
    }

    private Object invokeApi(Context cx, AppScope app, String name, Object[] args) {
        Expression.RegisteredFunction function = app.expression.getFunction(name);
        if (function.arity() >= 0 && function.arity() != args.length) {
            throw Context.reportRuntimeError(name + " expects " + function.arity() + " arguments", cx);
        }
        CarpetContext frame = this.frame();
        try {
            List<LazyValue> values = new ArrayList<>(args.length);
            for (int index = 0; index < args.length; index++) {
                Object argument = args[index];
                if (argument instanceof Function callback && index == args.length - 1
                        && LAZY_CALLBACK_APIS.contains(name)) {
                    values.add((context, type) -> this.withFrame((CarpetContext) context,
                            () -> this.fromJs(cx, app, cx.callSync(callback, app.scope, app.scope, new Object[0]), 0)));
                } else {
                    Value value = this.fromJs(cx, app, argument, 0);
                    values.add((context, type) -> value);
                }
            }
            return this.toJs(cx, app, app.expression.invokeFunction(function, frame, values), 0);
        } catch (InternalExpressionException | ExpressionException | CarpetExpressionException e) {
            throw Context.reportRuntimeError(e.getMessage(), cx);
        }
    }

    private Object toJs(Context cx, AppScope app, Value value, int depth) {
        if (depth > MAX_CONVERSION_DEPTH) throw new InternalExpressionException("Script value is nested too deeply");
        if (value == null || value.isNull()) return null;
        switch (value) {
            case BooleanValue bool -> {
                return bool.getBoolean();
            }
            case NumericValue number -> {
                return number.getDouble();
            }
            case StringValue string -> {
                return string.getString();
            }
            case ListValue list -> {
                if (list.length() > MAX_CONTAINER_SIZE) throw new InternalExpressionException("List is too large");
                return cx.newArray(app.scope, list.getItems().stream().map(item -> this.toJs(cx, app, item, depth + 1)).toArray());
            }
            case MapValue map when map.getMap().keySet().stream().allMatch(StringValue.class::isInstance) -> {
                if (map.length() > MAX_CONTAINER_SIZE) throw new InternalExpressionException("Map is too large");
                Scriptable result = cx.newObject(app.scope);
                map.getMap().forEach((key, item) -> defineProperty(result, key.getString(), this.toJs(cx, app, item, depth + 1), EMPTY, cx));
                return result;
            }
            default -> {
            }
        }
        return new ApiValue(cx, app.scope, value);
    }

    private Value fromJs(Context cx, AppScope app, Object value, int depth) {
        if (depth > MAX_CONVERSION_DEPTH)
            throw new InternalExpressionException("Circular or deeply nested JavaScript value");
        if (value == null || value == NOT_FOUND || Undefined.isUndefined(value)) return Value.NULL;
        switch (value) {
            case ApiValue wrapped -> {
                return wrapped.value;
            }
            case Boolean bool -> {
                return BooleanValue.of(bool);
            }
            case Number number -> {
                return NumericValue.of(number);
            }
            case CharSequence string -> {
                return StringValue.of(string.toString());
            }
            case Function function -> {
                FunctionValue registered = app.callbacks.get(function);
                return registered == null ? this.callback(cx, app, "callback$" + app.nextCallback++, function) : registered;
            }
            case NativeArray array -> {
                if (array.getLength() > MAX_CONTAINER_SIZE) throw new InternalExpressionException("Array is too large");
                List<Value> items = new ArrayList<>((int) array.getLength());
                for (int index = 0; index < array.getLength(); index++) {
                    items.add(this.fromJs(cx, app, getProperty(array, index, cx), depth + 1));
                }
                return ListValue.wrap(items);
            }
            case NativeObject object -> {
                Map<Value, Value> items = new LinkedHashMap<>();
                Object[] keys = object.getIds(cx);
                if (keys.length > MAX_CONTAINER_SIZE)
                    throw new InternalExpressionException("Object has too many properties");
                for (Object key : keys) {
                    Object item = key instanceof Number index ? getProperty(object, index.intValue(), cx) : getProperty(object, key.toString(), cx);
                    items.put(StringValue.of(key.toString()), this.fromJs(cx, app, item, depth + 1));
                }
                return MapValue.wrap(items);
            }
            default -> {
            }
        }
        throw new InternalExpressionException("Unsupported JavaScript value: " + cx.toString(value));
    }

    private static final class AppScope {
        private final ScriptableObject scope;
        private final Expression expression;
        private final Map<Function, FunctionValue> callbacks = new IdentityHashMap<>();
        private final Map<String, Function> registered = new HashMap<>();
        private int nextCallback;
        private String lastSource;
        private Script lastScript;

        private AppScope(ScriptableObject scope, Expression expression) {
            this.scope = scope;
            this.expression = expression;
        }
    }

    private static final class ApiValue extends NativeObject {
        private final Value value;

        private ApiValue(Context cx, Scriptable scope, Value value) {
            super(cx.factory);
            this.value = value;
            this.setPrototype(getObjectPrototype(scope, cx));
            this.setParentScope(scope);
            this.defineProperty(cx, "type", value.getTypeString(), READONLY | PERMANENT);
        }

        @Override
        public Object getDefaultValue(Context cx, DefaultValueTypeHint hint) {
            return this.value.getString();
        }
    }
}
