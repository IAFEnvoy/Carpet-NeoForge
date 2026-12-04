package carpet.script.value;

import carpet.script.exception.InternalExpressionException;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Locale;

import static java.lang.Math.abs;
import static java.lang.Math.signum;

public class NumericValue extends Value {
    private final double value;
    private Long longValue;
    private static final double epsilon = abs(32 * ((7 * 0.1) * 10 - 7));
    private static final MathContext displayRounding = new MathContext(12, RoundingMode.HALF_EVEN);

    public static NumericValue asNumber(Value v1, String id) {
        if (v1 instanceof NumericValue nv) {
            return nv;
        }
        throw new InternalExpressionException("Argument " + id + " has to be of a numeric type");
    }

    public static NumericValue asNumber(Value v1) {
        if (v1 instanceof NumericValue nv) {
            return nv;
        }
        throw new InternalExpressionException("Operand has to be of a numeric type");
    }

    public static <T extends Number> Value of(T value) {
        if (value == null) {
            return NULL;
        }
        if (value.doubleValue() == value.longValue()) {
            return new NumericValue(value.longValue());
        }
        if (value instanceof Float) {
            return new NumericValue(0.000_001D * Math.round(1_000_000.0D * value.doubleValue()));
        }
        return new NumericValue(value.doubleValue());
    }


    @Override
    public String getString() {
        if (this.longValue != null) {
            return Long.toString(this.getLong());
        }
        try {
            if (Double.isInfinite(this.value)) {
                return (this.value > 0) ? "INFINITY" : "-INFINITY";
            }
            if (Double.isNaN(this.value)) {
                return "NaN";
            }
            if (abs(this.value) < epsilon) {
                return (signum(this.value) < 0) ? "-0" : "0"; //zero rounding fails with big decimals
            }
            // dobules have 16 point precision, 12 is plenty to display
            return BigDecimal.valueOf(this.value).round(displayRounding).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException exc) {
            throw new InternalExpressionException("Incorrect number format for " + this.value);
        }
    }

    @Override
    public String getPrettyString() {
        return this.longValue != null || this.getDouble() == this.getLong()
                ? Long.toString(this.getLong())
                : String.format(Locale.ROOT, "%.1f..", this.getDouble());
    }

    @Override
    public boolean getBoolean() {
        return abs(this.value) > epsilon;
    }

    public double getDouble() {
        return this.value;
    }

    public float getFloat() {
        return (float) this.value;
    }

    private static long floor(double v) {
        long invValue = (long) v;
        return v < invValue ? invValue - 1 : invValue;
    }

    public long getLong() {
        return this.longValue != null ? this.longValue : Long.valueOf(floor((this.value + epsilon)));
    }

    @Override
    public Value add(Value v) {  // TODO test if definintn add(NumericVlaue) woud solve the casting
        if (v instanceof NumericValue nv) {
            return this.longValue != null && nv.longValue != null ? new NumericValue(this.longValue + nv.longValue) : new NumericValue(this.value + nv.value);
        }
        return super.add(v);
    }

    @Override
    public Value subtract(Value v) {  // TODO test if definintn add(NumericVlaue) woud solve the casting
        if (v instanceof NumericValue nv) {
            return this.longValue != null && nv.longValue != null ? new NumericValue(this.longValue - nv.longValue) : new NumericValue(this.value - nv.value);
        }
        return super.subtract(v);
    }

    @Override
    public Value multiply(Value v) {
        if (v instanceof NumericValue nv) {
            return this.longValue != null && nv.longValue != null ? new NumericValue(this.longValue * nv.longValue) : new NumericValue(this.value * nv.value);
        }
        return v instanceof ListValue ? v.multiply(this) : new StringValue(StringUtils.repeat(v.getString(), (int) this.getLong()));
    }

    @Override
    public Value divide(Value v) {
        return v instanceof NumericValue nv ? new NumericValue(this.getDouble() / nv.getDouble()) : super.divide(v);
    }

    @Override
    public Value clone() {
        return new NumericValue(this.value, this.longValue);
    }

    @Override
    public int compareTo(Value o) {
        if (o.isNull()) {
            return -o.compareTo(this);
        }
        if (o instanceof NumericValue no) {
            return this.longValue != null && no.longValue != null ? this.longValue.compareTo(no.longValue) : Double.compare(this.value, no.value);
        }
        return this.getString().compareTo(o.getString());
    }

    @Override
    public boolean equals(Object o) {
        if (o instanceof Value otherValue) {
            if (otherValue.isNull()) {
                return o.equals(this);
            }
            if (o instanceof NumericValue no) {
                if (this.longValue != null && no.longValue != null) {
                    return this.longValue.equals(no.longValue);
                }
                if (Double.isNaN(this.value) || Double.isNaN(no.value)) {
                    return false;
                }
                return !this.subtract(no).getBoolean();
            }
            return super.equals(o);
        }
        return false;
    }

    public NumericValue(double value) {
        this.value = value;
    }

    private NumericValue(double value, Long longValue) {
        this.value = value;
        this.longValue = longValue;
    }

    public NumericValue(String value) {
        BigDecimal decimal = new BigDecimal(value);
        if (decimal.stripTrailingZeros().scale() <= 0) {
            try {
                this.longValue = decimal.longValueExact();
            } catch (ArithmeticException ignored) {
            }
        }
        this.value = decimal.doubleValue();
    }

    public NumericValue(long value) {
        this.longValue = value;
        this.value = (double) value;
    }

    @Override
    public int length() {
        return Long.toString(this.getLong()).length();
    }

    @Override
    public double readDoubleNumber() {
        return this.value;
    }

    @Override
    public long readInteger() {
        return this.getLong();
    }

    @Override
    public String getTypeString() {
        return "number";
    }

    @Override
    public int hashCode() {
        // is sufficiently close to the integer value
        return this.longValue != null || abs(Math.floor(this.value + 0.5D) - this.value) < epsilon ? Long.hashCode(this.getLong()) : Double.hashCode(this.value);
    }


    public int getInt() {
        return (int) this.getLong();
    }

    @Override
    public Tag toTag(boolean force, RegistryAccess regs) {
        if (this.longValue != null) {
            if (abs(this.longValue) < Integer.MAX_VALUE - 2) {
                return IntTag.valueOf((int) (long) this.longValue);
            }
            return LongTag.valueOf(this.longValue);
        }
        long lv = this.getLong();
        if (this.value == (double) lv) {
            if (abs(this.value) < Integer.MAX_VALUE - 2) {
                return IntTag.valueOf((int) lv);
            }
            return LongTag.valueOf(this.getLong());
        } else {
            return DoubleTag.valueOf(this.value);
        }
    }

    @Override
    public JsonElement toJson() {
        if (this.longValue != null) {
            return new JsonPrimitive(this.longValue);
        }
        return this.isInteger() ? new JsonPrimitive(this.getLong()) : new JsonPrimitive(this.getDouble());
    }

    public NumericValue opposite() {
        return this.longValue != null ? new NumericValue(-this.longValue) : new NumericValue(-this.value);
    }

    public boolean isInteger() {
        return this.longValue != null || this.getDouble() == this.getLong();
    }

    public Value mod(NumericValue n2) {
        if (this.longValue != null && n2.longValue != null) {
            return new NumericValue(Math.floorMod(this.longValue, n2.longValue));
        }
        double x = this.value;
        double y = n2.value;
        if (y == 0) {
            throw new ArithmeticException("Division by zero");
        }
        return new NumericValue(x - Math.floor(x / y) * y);
    }
}
