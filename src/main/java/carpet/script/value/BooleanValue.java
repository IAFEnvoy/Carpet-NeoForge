package carpet.script.value;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.Tag;

public class BooleanValue extends NumericValue {
    public static final BooleanValue FALSE = new BooleanValue(false);
    public static final BooleanValue TRUE = new BooleanValue(true);

    boolean boolValue;

    private BooleanValue(boolean boolval) {
        super(boolval ? 1L : 0L);
        this.boolValue = boolval;
    }

    public static BooleanValue of(boolean value) {
        return value ? TRUE : FALSE;
    }

    @Override
    public String getString() {
        return Boolean.toString(this.boolValue);
    }

    @Override
    public String getPrettyString() {
        return this.getString();
    }

    @Override
    public String getTypeString() {
        return "bool";
    }

    @Override
    public Value clone() {
        Value value = super.clone();
        return new BooleanValue(this.boolValue);
    }

    @Override
    public int hashCode() {
        return Boolean.hashCode(this.boolValue);
    }

    @Override
    public Tag toTag(boolean force, RegistryAccess regs) {
        return ByteTag.valueOf(this.boolValue);
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(this.boolValue);
    }

    @Override
    public boolean isInteger() {
        return true;
    }
}
