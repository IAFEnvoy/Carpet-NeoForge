package carpet.script.value;

import carpet.script.*;
import carpet.script.Module;
import carpet.script.exception.ExpressionException;
import carpet.script.exception.InternalExpressionException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiFunction;

public class FunctionValue extends Value {
    private final Expression expression;
    private final Token token;
    private final String name;
    private static final AtomicLong NEXT_ID = new AtomicLong();
    private final BiFunction<Context, List<Value>, Value> body;
    private final int arity;
    private final long id;

    public FunctionValue(Expression expression, String name, int arity, BiFunction<Context, List<Value>, Value> body) {
        this(expression, name, arity, body, NEXT_ID.getAndIncrement());
    }

    private FunctionValue(Expression expression, String name, int arity, BiFunction<Context, List<Value>, Value> body, long id) {
        this.expression = expression;
        this.token = Token.NONE;
        this.name = name;
        this.arity = arity;
        this.body = body;
        this.id = id;
    }

    @Override
    public String getString() {
        return this.name;
    }

    public Module getModule() {
        return this.expression.module;
    }

    @Override
    public String getPrettyString() {
        return this.fullName();
    }

    public String fullName() {
        return (this.name.equals("_") ? "<lambda>" : this.name) + (this.expression.module == null ? "" : "[" + this.expression.module.name() + "]");
    }

    @Override
    public boolean getBoolean() {
        return true;
    }

    @Override
    protected Value clone() throws CloneNotSupportedException {
        Value value = (Value) super.clone();
        return new FunctionValue(this.expression, this.name, this.arity, this.body, this.id);
    }

    @Override
    public int hashCode() {
        return this.name.hashCode() + (int) this.id;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof FunctionValue fv && this.name.equals(fv.name) && this.id == fv.id;
    }

    @Override
    public int compareTo(Value o) {
        if (o instanceof FunctionValue fv) {
            int nameSame = this.name.compareTo(fv.name);
            return nameSame != 0 ? nameSame : Long.compare(this.id, fv.id);
        }
        return this.getString().compareTo(o.getString());
    }

    @Override
    public double readDoubleNumber() {
        return this.arity;
    }

    @Override
    public String getTypeString() {
        return "function";
    }

    @Override
    public Value slice(long from, Long to) {
        throw new InternalExpressionException("Cannot slice a function");
    }

    public LazyValue callInContext(Context c, Context.Type type, List<Value> params) {
        try {
            Value result = this.execute(c, params, null);
            return (context, resultType) -> result;
        } catch (ExpressionException exc) {
            exc.stack.add(this);
            throw exc;
        } catch (InternalExpressionException exc) {
            exc.stack.add(this);
            throw new ExpressionException(c, this.expression, this.token, exc.getMessage(), exc.stack);
        } catch (ArithmeticException exc) {
            throw new ExpressionException(c, this.expression, this.token, "Your math is wrong, " + exc.getMessage(), Collections.singletonList(this));
        }
    }

    public Value execute(Context c, List<Value> params, @Nullable ThreadValue callingThread) {
        Context frame = c.recreate();
        if (callingThread != null) frame.setThreadContext(callingThread);
        return this.body.apply(frame, params);
    }

    public Expression getExpression() {
        return this.expression;
    }

    public Token getToken() {
        return this.token;
    }

    @Override
    public Tag toTag(boolean force, RegistryAccess regs) {
        if (!force) {
            throw new NBTSerializableValue.IncompatibleTypeException(this);
        }
        return StringTag.valueOf(this.getString());
    }
}
