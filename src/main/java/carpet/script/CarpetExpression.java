package carpet.script;

import carpet.script.exception.CarpetExpressionException;
import carpet.script.value.BlockValue;
import carpet.script.value.EntityValue;
import carpet.script.value.NumericValue;
import carpet.script.value.Value;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.util.Map;

public final class CarpetExpression {
    private final CommandSourceStack source;
    private final BlockPos origin;
    private final Expression expr;
    private final String code;

    Expression getExpr() {
        return this.expr;
    }

    public CarpetExpression(@Nullable Module module, String expression, CommandSourceStack source, BlockPos origin) {
        this.origin = origin;
        this.source = source;
        this.code = expression;
        this.expr = new Expression(module, expression);
    }

    Map<String, String> apiGroups() {
        return this.expr.functionGroups();
    }

    public Value runJavaScript(CarpetScriptHost host, BlockPos pos, boolean loadModule) {
        if (host.scriptServer().stopAll) {
            throw new CarpetExpressionException("Scripting is paused (use /script resume)", null);
        }
        CarpetContext context = new CarpetContext(host, this.source, this.origin);
        setPosition(context, this.source, this.origin, pos);
        return host.scriptServer().events.handleEvents.getWhileDisabled(
                () -> host.javaScript().evaluate(this, context, this.code, loadModule));
    }

    boolean scanJavaScript(CarpetScriptHost host, BlockPos pos) {
        if (host.scriptServer().stopAll) return false;
        CarpetContext context = new CarpetContext(host, this.source, this.origin);
        setPosition(context, this.source, this.origin, pos);
        context.with("_", (c, t) -> new BlockValue(null, this.source.getLevel(), pos));
        return host.scriptServer().events.handleEvents.getWhileDisabled(
                () -> host.javaScript().evaluate(this, context, this.code, false).getBoolean());
    }

    static void setPosition(CarpetContext context, CommandSourceStack source, BlockPos origin, BlockPos pos) {
        context.with("x", (c, t) -> new NumericValue(pos.getX() - origin.getX()));
        context.with("y", (c, t) -> new NumericValue(pos.getY() - origin.getY()));
        context.with("z", (c, t) -> new NumericValue(pos.getZ() - origin.getZ()));
        Entity entity = source.getEntity();
        context.with("p", (c, t) -> entity == null ? Value.NULL : new EntityValue(entity));
    }

}
