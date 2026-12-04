package carpet.mixins;

import carpet.fakes.CommandDispatcherInterface;
import carpet.fakes.CommandNodeInterface;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.RootCommandNode;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = CommandDispatcher.class, remap = false)
public class CommandDispatcher_scarpetCommandsMixin<S> implements CommandDispatcherInterface {
    @Shadow
    @Final
    private RootCommandNode<S> root;

    @Override
    public void carpet$unregister(String node) {
        ((CommandNodeInterface) this.root).carpet$removeChild(node);
    }
}
