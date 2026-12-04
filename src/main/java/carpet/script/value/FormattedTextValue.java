package carpet.script.value;

import carpet.script.exception.InternalExpressionException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;

public class FormattedTextValue extends StringValue {
    Component text;

    public FormattedTextValue(Component text) {
        super(null);
        this.text = text;
    }

    public static Value combine(Value left, Value right) {
        MutableComponent text;
        if (left instanceof FormattedTextValue ftv) {
            text = ftv.getText().copy();
        } else {
            if (left.isNull()) {
                return right;
            }
            text = Component.literal(left.getString());
        }

        if (right instanceof FormattedTextValue ftv) {
            text.append(ftv.getText().copy());
            return new FormattedTextValue(text);
        }
        if (right.isNull()) {
            return left;
        }
        text.append(right.getString());
        return new FormattedTextValue(text);
    }

    public static Value of(Component text) {
        return text == null ? NULL : new FormattedTextValue(text);
    }

    @Override
    public String getString() {
        return this.text.getString();
    }

    @Override
    public boolean getBoolean() {
        return !this.text.getString().isEmpty();
    }

    @Override
    public Value clone() {
        Value value = super.clone();
        return new FormattedTextValue(this.text);
    }

    @Override
    public String getTypeString() {
        return "text";
    }

    public Component getText() {
        return this.text;
    }

    @Override
    public Tag toTag(boolean force, RegistryAccess regs) {
        if (!force) {
            throw new NBTSerializableValue.IncompatibleTypeException(this);
        }
        return this.serialize(regs);
    }

    @Override
    public Value add(Value o) {
        return combine(this, o);
    }

    public Tag serialize(RegistryAccess regs) {
        return ComponentSerialization.CODEC.encodeStart(regs.createSerializationContext(NbtOps.INSTANCE), this.text).getOrThrow(InternalExpressionException::new);// text.getContents() Component.Serializer.toJson(text, regs);
    }

    public static FormattedTextValue deserialize(Tag tag, RegistryAccess regs) {
        return new FormattedTextValue(ComponentSerialization.CODEC.decode(regs.createSerializationContext(NbtOps.INSTANCE), tag).getOrThrow(InternalExpressionException::new).getFirst());
    }

    public static Component getTextByValue(Value value) {
        return (value instanceof FormattedTextValue ftv) ? ftv.getText() : Component.literal(value.getString());
    }

}
