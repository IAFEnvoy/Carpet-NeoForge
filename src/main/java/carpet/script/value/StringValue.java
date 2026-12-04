package carpet.script.value;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jspecify.annotations.Nullable;

public class StringValue extends Value {
    public static Value EMPTY = of("");

    private final String str;

    @Override
    public String getString() {
        return this.str;
    }

    @Override
    public boolean getBoolean() {
        return this.str != null && !this.str.isEmpty();
    }

    @Override
    public Value clone() {
        return new StringValue(this.str);
    }

    public StringValue(String str) {
        this.str = str;
    }

    public static Value of(@Nullable String value) {
        return value == null ? NULL : new StringValue(value);
    }

    @Override
    public String getTypeString() {
        return "string";
    }

    @Override
    public Tag toTag(boolean force, RegistryAccess regs) {
        return StringTag.valueOf(this.str);
    }
}
