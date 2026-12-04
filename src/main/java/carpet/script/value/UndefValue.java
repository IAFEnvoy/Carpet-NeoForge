package carpet.script.value;

import carpet.script.exception.InternalExpressionException;
import com.google.gson.JsonElement;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.Tag;

public class UndefValue extends NullValue {
    public static final UndefValue UNDEF = new UndefValue();
    public static final UndefValue EOL = new UndefValue();

    private RuntimeException getError() {
        return new InternalExpressionException("variable " + this.boundVariable + " was used before initialization under 'strict' app config");
    }

    @Override
    public String getString() {
        throw this.getError();
    }

    @Override
    public String getPrettyString() {
        return "undefined";
    }

    @Override
    public boolean getBoolean() {
        throw this.getError();
    }

    @Override
    public Value clone() {
        Value value = super.clone();
        return new UndefValue();
    }

    @Override
    public boolean equals(Object o) {
        throw this.getError();
    }

    @Override
    public Value slice(long fromDesc, Long toDesc) {
        throw this.getError();
    }

    @Override
    public NumericValue opposite() {
        throw this.getError();
    }

    @Override
    public int length() {
        throw this.getError();
    }

    @Override
    public int compareTo(Value o) {
        throw this.getError();
    }

    @Override
    public Value in(Value value) {
        throw this.getError();
    }

    @Override
    public String getTypeString() {
        return "undef";
    }

    @Override
    public int hashCode() {
        throw this.getError();
    }

    @Override
    public Tag toTag(boolean force, RegistryAccess regs) {
        throw this.getError();
    }

    @Override
    public Value split(Value delimiter) {
        throw this.getError();
    }

    @Override
    public JsonElement toJson() {
        throw this.getError();
    }

    @Override
    public boolean isNull() {
        throw this.getError();
    }

    @Override
    public Value add(Value v) {
        throw this.getError();
    }

    @Override
    public Value subtract(Value v) {
        throw this.getError();
    }

    @Override
    public Value multiply(Value v) {
        throw this.getError();
    }

    @Override
    public Value divide(Value v) {
        throw this.getError();
    }

    @Override
    public double readDoubleNumber() {
        throw this.getError();
    }

    @Override
    public long readInteger() {
        throw this.getError();
    }

}
