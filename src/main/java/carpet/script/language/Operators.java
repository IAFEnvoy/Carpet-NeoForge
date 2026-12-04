package carpet.script.language;

import carpet.script.Context;
import carpet.script.Expression;
import carpet.script.LazyValue;
import carpet.script.exception.InternalExpressionException;
import carpet.script.value.*;

import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

public class Operators {
    public static void apply(Expression expression) {
        expression.addFunction("sum", lv -> {
            int size = lv.size();
            if (size == 0) {
                return Value.NULL;
            }
            Value accumulator = lv.getFirst();
            for (Value v : lv.subList(1, size)) {
                accumulator = accumulator.add(v);
            }
            return accumulator;
        });

        expression.addFunction("difference", lv -> {
            int size = lv.size();
            if (size == 0) {
                return Value.NULL;
            }
            Value accumulator = lv.getFirst();
            for (Value v : lv.subList(1, size)) {
                accumulator = accumulator.subtract(v);
            }
            return accumulator;
        });

        expression.addFunction("product", lv -> {
            int size = lv.size();
            if (size == 0) {
                return Value.NULL;
            }
            Value accumulator = lv.getFirst();
            for (Value v : lv.subList(1, size)) {
                accumulator = accumulator.multiply(v);
            }
            return accumulator;
        });

        expression.addFunction("quotient", lv -> {
            int size = lv.size();
            if (size == 0) {
                return Value.NULL;
            }
            Value accumulator = lv.getFirst();
            for (Value v : lv.subList(1, size)) {
                accumulator = accumulator.divide(v);
            }
            return accumulator;
        });

        expression.addBinaryFunction("modulo", (v1, v2) ->
                NumericValue.asNumber(v1).mod(NumericValue.asNumber(v2)));

        expression.addBinaryFunction("exponent", (v1, v2) ->
                new NumericValue(Math.pow(NumericValue.asNumber(v1).getDouble(), NumericValue.asNumber(v2).getDouble())));

        expression.addFunction("bitwise_and", lv -> {
            int size = lv.size();
            if (size == 0) {
                return Value.NULL;
            }
            long accumulator = NumericValue.asNumber(lv.getFirst()).getLong();
            for (Value v : lv.subList(1, size)) {
                accumulator = accumulator & NumericValue.asNumber(v).getLong();
            }
            return new NumericValue(accumulator);
        });

        expression.addFunction("bitwise_xor", lv -> {
            int size = lv.size();
            if (size == 0) {
                return Value.NULL;
            }
            long accumulator = NumericValue.asNumber(lv.getFirst()).getLong();
            for (Value v : lv.subList(1, size)) {
                accumulator = accumulator ^ NumericValue.asNumber(v).getLong();
            }
            return new NumericValue(accumulator);
        });

        expression.addFunction("bitwise_or", lv -> {
            int size = lv.size();
            if (size == 0) {
                return Value.NULL;
            }
            long accumulator = NumericValue.asNumber(lv.getFirst()).getLong();
            for (Value v : lv.subList(1, size)) {
                accumulator = accumulator | NumericValue.asNumber(v).getLong();
            }
            return new NumericValue(accumulator);
        });

        // lazy cause RHS is only conditional
        expression.addLazyFunction("and", (c, t, lv) -> {
            int last = lv.size() - 1;
            if (last == -1) {
                return LazyValue.TRUE;
            }
            for (LazyValue l : lv.subList(0, last)) {
                Value val = l.evalValue(c, Context.Type.BOOLEAN);
                if (val instanceof FunctionUnpackedArgumentsValue fuav) {
                    for (Value it : fuav) {
                        if (!it.getBoolean()) {
                            return (cc, tt) -> it;
                        }
                    }
                } else {
                    if (!val.getBoolean()) {
                        return (cc, tt) -> val;
                    }
                }
            }
            return lv.get(last);
        });

        // lazy cause RHS is only conditional
        expression.addLazyFunction("or", (c, t, lv) -> {
            int last = lv.size() - 1;
            if (last == -1) {
                return LazyValue.FALSE;
            }
            for (LazyValue l : lv.subList(0, last)) {
                Value val = l.evalValue(c, Context.Type.BOOLEAN);
                if (val instanceof final FunctionUnpackedArgumentsValue fuav) {
                    for (Value it : fuav) {
                        if (it.getBoolean()) {
                            return (cc, tt) -> it;
                        }
                    }
                } else {
                    if (val.getBoolean()) {
                        return (cc, tt) -> val;
                    }
                }
            }
            return lv.get(last);
        });

        expression.addBinaryFunction("match", Value::in);

        expression.addFunction("decreasing", lv -> {
            int size = lv.size();
            if (size < 2) {
                return Value.TRUE;
            }
            Value prev = lv.getFirst();
            for (Value next : lv.subList(1, size)) {
                if (prev.compareTo(next) <= 0) {
                    return Value.FALSE;
                }
                prev = next;
            }
            return Value.TRUE;
        });

        expression.addFunction("nonincreasing", lv -> {
            int size = lv.size();
            if (size < 2) {
                return Value.TRUE;
            }
            Value prev = lv.getFirst();
            for (Value next : lv.subList(1, size)) {
                if (prev.compareTo(next) < 0) {
                    return Value.FALSE;
                }
                prev = next;
            }
            return Value.TRUE;
        });

        expression.addFunction("increasing", lv -> {
            int size = lv.size();
            if (size < 2) {
                return Value.TRUE;
            }
            Value prev = lv.getFirst();
            for (Value next : lv.subList(1, size)) {
                if (prev.compareTo(next) >= 0) {
                    return Value.FALSE;
                }
                prev = next;
            }
            return Value.TRUE;
        });

        expression.addFunction("nondecreasing", lv -> {
            int size = lv.size();
            if (size < 2) {
                return Value.TRUE;
            }
            Value prev = lv.getFirst();
            for (Value next : lv.subList(1, size)) {
                if (prev.compareTo(next) > 0) {
                    return Value.FALSE;
                }
                prev = next;
            }
            return Value.TRUE;
        });

        expression.addMathematicalBinaryIntFunction("bitwise_shift_left", (num, amount) -> num << amount);
        expression.addMathematicalBinaryIntFunction("bitwise_shift_right", (num, amount) -> num >>> amount);
        expression.addMathematicalBinaryIntFunction("bitwise_arithmetic_shift_right", (num, amount) -> num >> amount);
        expression.addMathematicalBinaryIntFunction("bitwise_roll_left", (num, amount) -> Long.rotateLeft(num, (int) amount));
        expression.addMathematicalBinaryIntFunction("bitwise_roll_right", (num, amount) -> Long.rotateRight(num, (int) amount));
        expression.addMathematicalUnaryIntFunction("bitwise_not", d -> {
            long num = (long) d;
            return ~num;
        });
        expression.addMathematicalUnaryIntFunction("bitwise_popcount", d -> (long) Long.bitCount((long) d));
        expression.addMathematicalUnaryIntFunction("double_to_long_bits", Double::doubleToLongBits);
        expression.addUnaryFunction("long_to_double_bits", v ->
                new NumericValue(Double.longBitsToDouble(NumericValue.asNumber(v).getLong())));
        expression.addFunction("equal", lv -> {
            int size = lv.size();
            if (size < 2) {
                return Value.TRUE;
            }
            Value prev = lv.getFirst();
            for (Value next : lv.subList(1, size)) {
                if (!prev.equals(next)) {
                    return Value.FALSE;
                }
                prev = next;
            }
            return Value.TRUE;
        });

        expression.addFunction("unique", lv -> {
            int size = lv.size();
            if (size < 2) {
                return Value.TRUE;
            }
            // need to order them so same obejects will be next to each other.
            lv.sort(Comparator.comparingInt(Value::hashCode));
            Value prev = lv.getFirst();
            for (Value next : lv.subList(1, size)) {
                if (prev.equals(next)) {
                    return Value.FALSE;
                }
                prev = next;
            }
            return Value.TRUE;
        });

        // lazy cause of assignment which is non-trivial
        expression.addLazyBinaryFunction("assign", (c, t, lv1, lv2) ->
        {
            Value v1 = lv1.evalValue(c, Context.LVALUE);
            Value v2 = lv2.evalValue(c);
            if (v1 instanceof final ListValue.ListConstructorValue lcv && v2 instanceof final ListValue list) {
                List<Value> ll = lcv.getItems();
                List<Value> rl = list.getItems();
                if (ll.size() < rl.size()) {
                    throw new InternalExpressionException("Too many values to unpack");
                }
                if (ll.size() > rl.size()) {
                    throw new InternalExpressionException("Too few values to unpack");
                }
                for (Value v : ll) {
                    v.assertAssignable();
                }
                Iterator<Value> li = ll.iterator();
                Iterator<Value> ri = rl.iterator();
                while (li.hasNext()) {
                    String lname = li.next().getVariable();
                    Value vval = ri.next().reboundedTo(lname);
                    expression.setAnyVariable(c, lname, (cc, tt) -> vval);
                }
                return (cc, tt) -> Value.TRUE;
            }
            if (v1 instanceof final LContainerValue lcv) {
                ContainerValueInterface container = lcv.container();
                if (container == null) {
                    return (cc, tt) -> Value.NULL;
                }
                Value address = lcv.address();
                if (!(container.put(address, v2))) {
                    return (cc, tt) -> Value.NULL;
                }
                return (cc, tt) -> v2;
            }
            v1.assertAssignable();
            String varname = v1.getVariable();
            Value copy = v2.reboundedTo(varname);
            LazyValue boundedLHS = (cc, tt) -> copy;
            expression.setAnyVariable(c, varname, boundedLHS);
            return boundedLHS;
        });

        // lazy due to assignment
        expression.addLazyBinaryFunction("append", (c, t, lv1, lv2) ->
        {
            Value v1 = lv1.evalValue(c, Context.LVALUE);
            Value v2 = lv2.evalValue(c);
            if (v1 instanceof final ListValue.ListConstructorValue lcv && v2 instanceof final ListValue list) {
                List<Value> ll = lcv.getItems();
                List<Value> rl = list.getItems();
                if (ll.size() < rl.size()) {
                    throw new InternalExpressionException("Too many values to unpack");
                }
                if (ll.size() > rl.size()) {
                    throw new InternalExpressionException("Too few values to unpack");
                }
                for (Value v : ll) {
                    v.assertAssignable();
                }
                Iterator<Value> li = ll.iterator();
                Iterator<Value> ri = rl.iterator();
                while (li.hasNext()) {
                    Value lval = li.next();
                    String lname = lval.getVariable();
                    Value result = lval.add(ri.next()).bindTo(lname);
                    expression.setAnyVariable(c, lname, (cc, tt) -> result);
                }
                return (cc, tt) -> Value.TRUE;
            }
            if (v1 instanceof final LContainerValue lcv) {
                ContainerValueInterface cvi = lcv.container();
                if (cvi == null) {
                    throw new InternalExpressionException("Failed to resolve left hand side of the += operation");
                }
                Value key = lcv.address();
                Value value = cvi.get(key);
                if (value instanceof ListValue || value instanceof MapValue) {
                    ((AbstractListValue) value).append(v2);
                    return (cc, tt) -> value;
                } else {
                    Value res = value.add(v2);
                    cvi.put(key, res);
                    return (cc, tt) -> res;
                }
            }
            v1.assertAssignable();
            String varname = v1.getVariable();
            LazyValue boundedLHS;
            if (v1 instanceof ListValue || v1 instanceof MapValue) {
                ((AbstractListValue) v1).append(v2);
                boundedLHS = (cc, tt) -> v1;
            } else {
                Value result = v1.add(v2).bindTo(varname);
                boundedLHS = (cc, tt) -> result;
            }
            expression.setAnyVariable(c, varname, boundedLHS);
            return boundedLHS;
        });

        expression.addBinaryContextFunction("swap", (c, t, v1, v2) ->
        {
            if (v1 instanceof final ListValue.ListConstructorValue lcv1 && v2 instanceof final ListValue.ListConstructorValue lcv2) {
                List<Value> ll = lcv1.getItems();
                List<Value> rl = lcv2.getItems();
                if (ll.size() < rl.size()) {
                    throw new InternalExpressionException("Too many values to unpack");
                }
                if (ll.size() > rl.size()) {
                    throw new InternalExpressionException("Too few values to unpack");
                }
                for (Value v : ll) {
                    v.assertAssignable();
                }
                for (Value v : rl) {
                    v.assertAssignable();
                }
                Iterator<Value> li = ll.iterator();
                Iterator<Value> ri = rl.iterator();
                while (li.hasNext()) {
                    Value lval = li.next();
                    Value rval = ri.next();
                    String lname = lval.getVariable();
                    String rname = rval.getVariable();
                    lval.reboundedTo(rname);
                    rval.reboundedTo(lname);
                    expression.setAnyVariable(c, lname, (cc, tt) -> rval);
                    expression.setAnyVariable(c, rname, (cc, tt) -> lval);
                }
                return Value.TRUE;
            }
            v1.assertAssignable();
            v2.assertAssignable();
            String lvalvar = v1.getVariable();
            String rvalvar = v2.getVariable();
            Value lval = v2.reboundedTo(lvalvar);
            Value rval = v1.reboundedTo(rvalvar);
            expression.setAnyVariable(c, lvalvar, (cc, tt) -> lval);
            expression.setAnyVariable(c, rvalvar, (cc, tt) -> rval);
            return lval;
        });

        expression.addUnaryFunction("opposite", v -> NumericValue.asNumber(v).opposite());

        expression.addUnaryFunction("identity", NumericValue::asNumber);

        // could be non-lazy, but who cares - its a small one.
        expression.addLazyUnaryFunction("not", (c, t, lv) ->
                lv.evalValue(c, Context.BOOLEAN).getBoolean() ? (cc, tt) -> Value.FALSE : (cc, tt) -> Value.TRUE
        ); // might need context boolean

        // lazy because of typed evaluation of the argument
        expression.addLazyUnaryFunction("unpack", (c, t, lv) ->
        {
            if (!(lv.evalValue(c, t) instanceof final AbstractListValue alv)) {
                throw new InternalExpressionException("Unable to unpack a non-list");
            }
            FunctionUnpackedArgumentsValue fuaval = new FunctionUnpackedArgumentsValue(alv.unpack());
            return (cc, tt) -> fuaval;
        });

    }
}
