package carpet.script;

import carpet.script.value.Value;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

public class CarpetContext extends Context {
    private CommandSourceStack source;
    private final BlockPos origin;

    public CarpetContext(CarpetScriptHost host, CommandSourceStack source) {
        this(host, source, BlockPos.ZERO);
    }

    public CarpetContext(ScriptHost host, CommandSourceStack source, BlockPos origin) {
        super(host);
        this.source = source;
        this.origin = origin;
    }

    @Override
    public CarpetContext duplicate() {
        return new CarpetContext(this.host, this.source, this.origin);
    }

    @Override
    protected void initialize() {
        super.initialize();
        this.variables.put("_x", (c, t) -> Value.ZERO);
        this.variables.put("_y", (c, t) -> Value.ZERO);
        this.variables.put("_z", (c, t) -> Value.ZERO);
    }

    public MinecraftServer server() {
        return this.source.getServer();
    }

    public ServerLevel level() {
        return this.source.getLevel();
    }

    public RegistryAccess registryAccess() {
        return this.level().registryAccess();
    }

    public <T> Registry<T> registry(ResourceKey<? extends Registry<? extends T>> resourceKey) {
        return this.registryAccess().lookupOrThrow(resourceKey);
    }

    public CommandSourceStack source() {
        return this.source;
    }

    public BlockPos origin() {
        return this.origin;
    }

    public void swapSource(CommandSourceStack source) {
        this.source = source;
    }
}
