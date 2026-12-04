package carpet.script;

import carpet.script.exception.ExpressionException;
import carpet.script.exception.IntegrityException;
import carpet.script.exception.InternalExpressionException;
import carpet.script.value.FunctionValue;
import carpet.script.value.Value;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;
import java.util.stream.Stream;

public abstract class ScriptHost {
    private static final Map<Long, Random> randomizers = new Long2ObjectOpenHashMap<>();

    public static Thread mainThread = null;
    private final Map<Value, ThreadPoolExecutor> executorServices = new HashMap<>();
    private final Map<Value, Object> locks = new ConcurrentHashMap<>();
    private final ScriptServer scriptServer;
    protected boolean inTermination = false;
    public boolean strict;
    public Expression.LoadOverride loadOverrides;
    public Expression.@Nullable ExpressionNode root;


    public Random getRandom(long aLong) {
        if (randomizers.size() > 65536) {
            randomizers.clear();
        }
        return randomizers.computeIfAbsent(aLong, Random::new);
    }

    public boolean resetRandom(long aLong) {
        return randomizers.remove(aLong) != null;
    }

    public Path resolveScriptFile(String suffix) {
        return this.scriptServer.resolveResource(suffix);
    }

    public boolean canSynchronouslyExecute() {
        return true;
    }

    public static class ModuleData {
        Module parent;
        public final Map<String, FunctionValue> globalFunctions = new Object2ObjectOpenHashMap<>();
        public final Map<String, LazyValue> globalVariables = new Object2ObjectOpenHashMap<>();
        public final Map<String, ModuleData> functionImports = new Object2ObjectOpenHashMap<>(); // imported functions string to module
        public final Map<String, ModuleData> globalsImports = new Object2ObjectOpenHashMap<>(); // imported global variables string to module
        public final Map<String, ModuleData> futureImports = new Object2ObjectOpenHashMap<>(); // imports not known before used

        public ModuleData(Module parent, ModuleData other) {
            super();
            // imports are just pointers, but they still point to the wrong modules (point to the parent)
            this.parent = parent;
            this.globalFunctions.putAll(other.globalFunctions);
            other.globalVariables.forEach((key, value) ->
            {
                Value var = value.evalValue(null);
                Value copy = var.deepcopy();
                copy.boundVariable = var.boundVariable;
                this.globalVariables.put(key, (c, t) -> copy);
            });
        }

        public void setImportsBasedOn(ScriptHost host, ModuleData other) {
            // fixing imports
            other.functionImports.forEach((name, targetData) -> {
                this.functionImports.put(name, host.moduleData.get(targetData.parent));
            });
            other.globalsImports.forEach((name, targetData) -> {
                this.globalsImports.put(name, host.moduleData.get(targetData.parent));
            });
            other.futureImports.forEach((name, targetData) -> {
                this.futureImports.put(name, host.moduleData.get(targetData.parent));
            });

        }

        public ModuleData(Module parent) {
            this.parent = parent;
        }
    }

    protected final Map<String, ScriptHost> userHosts = new Object2ObjectOpenHashMap<>();
    private final Map<Module, ModuleData> moduleData = new HashMap<>(); // marking imports
    private final Map<String, Module> modules = new HashMap<>();

    protected ScriptHost parent;
    protected boolean perUser;
    public String user;

    public String getName() {
        return this.main == null ? null : this.main.name();
    }

    public String getVisualName() {
        return this.main == null ? "built-in default app" : this.main.name();
    }

    public boolean isDefaultApp() {
        return this.main == null;
    }

    @Nullable
    public final Module main;

    @FunctionalInterface
    public interface ErrorSnooper {
        List<String> apply(Expression expression, Token token, Context context, String message);
    }

    public ErrorSnooper errorSnooper = null;

    protected ScriptHost(@Nullable Module code, ScriptServer scriptServer, boolean perUser, ScriptHost parent, Expression.LoadOverride loadOverrides) {
        this.parent = parent;
        this.main = code;
        this.perUser = perUser;
        this.user = null;
        this.strict = false;
        this.loadOverrides = loadOverrides;
        this.scriptServer = scriptServer;
        ModuleData moduleData = new ModuleData(code);
        this.initializeModuleGlobals(moduleData);
        this.moduleData.put(code, moduleData);
        this.modules.put(code == null ? null : code.name(), code);
        mainThread = Thread.currentThread();
    }

    void initializeModuleGlobals(ModuleData md) {
    }

    public void importModule(Context c, String moduleName) {
        if (this.modules.containsKey(moduleName.toLowerCase(Locale.ROOT))) {
            return;  // aready imported
        }
        Module module = this.getModuleOrLibraryByName(moduleName);
        if (this.modules.containsKey(module.name())) {
            return;  // aready imported, once again, in case some discrepancies in names?
        }
        this.modules.put(module.name(), module);
        ModuleData data = new ModuleData(module);
        this.initializeModuleGlobals(data);
        this.moduleData.put(module, data);
        this.runModuleCode(c, module);
        //moduleData.remove(module); // we are pooped already, but doesn't hurt to clean that up.
        //modules.remove(module.getName());
        //throw new InternalExpressionException("Failed to import a module "+moduleName);
    }

    public void importNames(Context c, Module targetModule, String sourceModuleName, List<String> identifiers) {
        if (!this.moduleData.containsKey(targetModule)) {
            throw new InternalExpressionException("Cannot import to module that doesn't exist");
        }
        Module source = this.modules.get(sourceModuleName);
        ModuleData sourceData = this.moduleData.get(source);
        ModuleData targetData = this.moduleData.get(targetModule);
        if (sourceData == null || targetData == null) {
            throw new InternalExpressionException("Cannot import from module that is not imported");
        }
        for (String identifier : identifiers) {
            if (sourceData.globalFunctions.containsKey(identifier)) {
                targetData.functionImports.put(identifier, sourceData);
            } else if (sourceData.globalVariables.containsKey(identifier)) {
                targetData.globalsImports.put(identifier, sourceData);
            } else {
                targetData.futureImports.put(identifier, sourceData);
            }
        }
    }

    public Stream<String> availableImports(String moduleName) {
        Module source = this.modules.get(moduleName);
        ModuleData sourceData = this.moduleData.get(source);
        if (sourceData == null) {
            throw new InternalExpressionException("Cannot import from module that is not imported");
        }
        return Stream.concat(
                this.globalVariableNames(source, s -> s.startsWith("global_")),
                this.globalFunctionNames(source, s -> true)
        ).distinct().sorted();
    }

    protected abstract Module getModuleOrLibraryByName(String name); // this should be shell out in the executor

    protected abstract void runModuleCode(Context c, Module module); // this should be shell out in the executor

    @Nullable
    public FunctionValue getFunction(String name) {
        return this.getFunction(this.main, name);
    }

    public FunctionValue getAssertFunction(Module module, String name) {
        FunctionValue ret = this.getFunction(module, name);
        if (ret == null) {
            if (module == this.main) {
                throw new InternalExpressionException("Function '" + name + "' is not defined yet");
            } else {
                throw new InternalExpressionException("Function '" + name + "' is not defined nor visible by its name in the imported module '" + module.name() + "'");
            }
        }
        return ret;
    }

    @Nullable
    private FunctionValue getFunction(Module module, String name) {
        ModuleData local = this.getModuleData(module);
        FunctionValue ret = local.globalFunctions.get(name); // most uses would be from local scope anyways
        if (ret != null) {
            return ret;
        }
        ModuleData target = local.functionImports.get(name);
        if (target != null) {
            ret = target.globalFunctions.get(name);
            if (ret != null) {
                return ret;
            }
        }
        // not in local scope - will need to travel over import links
        target = local.futureImports.get(name);
        if (target == null) {
            return null;
        }
        target = this.findModuleDataFromFunctionImports(name, target, 0);
        if (target == null) {
            return null;
        }
        local.futureImports.remove(name);
        local.functionImports.put(name, target);
        return target.globalFunctions.get(name);
    }

    @Nullable
    private ModuleData findModuleDataFromFunctionImports(String name, ModuleData source, int ttl) {
        if (ttl > 64) {
            throw new InternalExpressionException("Cannot import " + name + ", either your imports are too deep or too loopy");
        }
        if (source.globalFunctions.containsKey(name)) {
            return source;
        }
        if (source.functionImports.containsKey(name)) {
            return this.findModuleDataFromFunctionImports(name, source.functionImports.get(name), ttl + 1);
        }
        if (source.futureImports.containsKey(name)) {
            return this.findModuleDataFromFunctionImports(name, source.futureImports.get(name), ttl + 1);
        }
        return null;
    }

    public LazyValue getGlobalVariable(String name) {
        return this.getGlobalVariable(this.main, name);
    }

    public LazyValue getGlobalVariable(Module module, String name) {
        ModuleData local = this.getModuleData(module);
        LazyValue ret = local.globalVariables.get(name); // most uses would be from local scope anyways
        if (ret != null) {
            return ret;
        }
        ModuleData target = local.globalsImports.get(name);
        if (target != null) {
            ret = target.globalVariables.get(name);
            if (ret != null) {
                return ret;
            }
        }
        // not in local scope - will need to travel over import links
        target = local.futureImports.get(name);
        if (target == null) {
            return null;
        }
        target = this.findModuleDataFromGlobalImports(name, target, 0);
        if (target == null) {
            return null;
        }
        local.futureImports.remove(name);
        local.globalsImports.put(name, target);
        return target.globalVariables.get(name);
    }

    private ModuleData findModuleDataFromGlobalImports(String name, ModuleData source, int ttl) {
        if (ttl > 64) {
            throw new InternalExpressionException("Cannot import " + name + ", either your imports are too deep or too loopy");
        }
        if (source.globalVariables.containsKey(name)) {
            return source;
        }
        if (source.globalsImports.containsKey(name)) {
            return this.findModuleDataFromGlobalImports(name, source.globalsImports.get(name), ttl + 1);
        }
        if (source.futureImports.containsKey(name)) {
            return this.findModuleDataFromGlobalImports(name, source.futureImports.get(name), ttl + 1);
        }
        return null;
    }

    public void delFunctionWithPrefix(Module module, String prefix) {
        ModuleData data = this.getModuleData(module);
        data.globalFunctions.entrySet().removeIf(e -> e.getKey().startsWith(prefix));
        data.functionImports.entrySet().removeIf(e -> e.getKey().startsWith(prefix));
    }

    public void delFunction(Module module, String funName) {
        ModuleData data = this.getModuleData(module);
        data.globalFunctions.remove(funName);
        data.functionImports.remove(funName);
    }

    public void delGlobalVariableWithPrefix(Module module, String prefix) {
        ModuleData data = this.getModuleData(module);
        data.globalVariables.entrySet().removeIf(e -> e.getKey().startsWith(prefix));
        data.globalsImports.entrySet().removeIf(e -> e.getKey().startsWith(prefix));
    }

    public void delGlobalVariable(Module module, String varName) {
        ModuleData data = this.getModuleData(module);
        data.globalFunctions.remove(varName);
        data.functionImports.remove(varName);
    }

    private ModuleData getModuleData(Module module) {
        ModuleData data = this.moduleData.get(module);
        if (data == null) {
            throw new IntegrityException("Module structure changed for the app. Did you reload the app with tasks running?");
        }
        return data;
    }

    protected void assertAppIntegrity(Module module) {
        this.getModuleData(module);
    }

    public void addUserDefinedFunction(Context ctx, Module module, String name, FunctionValue fun) {
        this.getModuleData(module).globalFunctions.put(name, fun);
    }

    public void setGlobalVariable(Module module, String name, LazyValue lv) {
        this.getModuleData(module).globalVariables.put(name, lv);
    }

    public Stream<String> globalVariableNames(Module module, Predicate<String> predicate) {
        return Stream.concat(Stream.concat(
                this.getModuleData(module).globalVariables.keySet().stream(),
                this.getModuleData(module).globalsImports.keySet().stream()
        ), this.getModuleData(module).futureImports.keySet().stream().filter(s -> s.startsWith("global_"))).filter(predicate);
    }

    public Stream<String> globalFunctionNames(Module module, Predicate<String> predicate) {
        return Stream.concat(Stream.concat(
                this.getModuleData(module).globalFunctions.keySet().stream(),
                this.getModuleData(module).functionImports.keySet().stream()
        ), this.getModuleData(module).futureImports.keySet().stream().filter(s -> !s.startsWith("global_"))).filter(predicate);
    }

    public ScriptHost retrieveForExecution(String /*Nullable*/ user) {
        if (!this.perUser) {
            return this;
        }
        ScriptHost oldUserHost = this.userHosts.get(user);
        if (oldUserHost != null) {
            return oldUserHost;
        }
        ScriptHost userHost = this.duplicate();
        userHost.user = user;
        this.setupUserHost(userHost);
        this.userHosts.put(user, userHost);
        return userHost;
    }

    protected void setupUserHost(ScriptHost host) {
        // adding imports
        host.modules.putAll(this.modules);
        this.moduleData.forEach((key, value) -> host.moduleData.put(key, new ModuleData(key, value)));
        // fixing imports
        host.moduleData.forEach((module, data) -> data.setImportsBasedOn(host, this.moduleData.get(data.parent)));
        host.root = this.root;
    }

    public synchronized void handleExpressionException(String msg, ExpressionException exc) {
        System.out.println(msg + ": " + exc);
    }

    protected abstract ScriptHost duplicate();

    public Object getLock(Value name) {
        return this.locks.computeIfAbsent(name, n -> new Object());
    }

    public ThreadPoolExecutor getExecutor(Value pool) {
        if (this.inTermination) {
            return null;
        }
        return this.executorServices.computeIfAbsent(pool, v -> (ThreadPoolExecutor) Executors.newCachedThreadPool());
    }

    public int taskCount() {
        return this.executorServices.values().stream().map(ThreadPoolExecutor::getActiveCount).reduce(0, Integer::sum);
    }

    public int taskCount(Value pool) {
        return this.executorServices.containsKey(pool) ? this.executorServices.get(pool).getActiveCount() : 0;
    }

    public void onClose() {
        this.inTermination = true;
        this.executorServices.values().forEach(ThreadPoolExecutor::shutdown);
        for (ScriptHost uh : this.userHosts.values()) {
            uh.onClose();
        }
        if (this.taskCount() > 0) {
            this.executorServices.values().forEach(e -> {
                ExecutorService stopper = Executors.newSingleThreadExecutor();
                stopper.submit(() -> {
                    try {
                        // Wait a while for existing tasks to terminate
                        if (!e.awaitTermination(1500, TimeUnit.MILLISECONDS)) {
                            e.shutdownNow(); // Cancel currently executing tasks
                            // Wait a while for tasks to respond to being cancelled
                            if (!e.awaitTermination(1500, TimeUnit.MILLISECONDS)) {
                                CarpetScriptServer.LOG.error("Failed to stop app's thread");
                            }
                        }
                    } catch (InterruptedException ie) {
                        // (Re-)Cancel if current thread also interrupted
                        e.shutdownNow();
                        // Preserve interrupt status
                        Thread.currentThread().interrupt();
                    }
                    stopper.shutdown();
                    stopper.shutdownNow();
                });
            });
        }
    }

    public void setPerPlayer(boolean isPerUser) {
        this.perUser = isPerUser;
    }

    public boolean isPerUser() {
        return this.perUser;
    }

    public Set<String> getUserList() {
        return this.userHosts.keySet();
    }


    public void resetErrorSnooper() {
        this.errorSnooper = null;
    }

    public ScriptServer scriptServer() {
        return this.scriptServer;
    }
}
