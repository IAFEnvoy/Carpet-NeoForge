package carpet.script.value;

import carpet.script.LazyValue;
import carpet.script.exception.InternalExpressionException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.*;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static java.lang.Math.abs;

public class ListValue extends AbstractListValue implements ContainerValueInterface {
    protected final List<Value> items;

    @Override
    public String getString() {
        return "[" + this.items.stream().map(Value::getString).collect(Collectors.joining(", ")) + "]";
    }

    @Override
    public String getPrettyString() {
        return this.items.size() < 8
                ? "[" + this.items.stream().map(Value::getPrettyString).collect(Collectors.joining(", ")) + "]"
                : "[" + this.items.get(0).getPrettyString() + ", " + this.items.get(1).getPrettyString() + ", ..., " + this.items.get(this.items.size() - 2).getPrettyString() + ", " + this.items.getLast().getPrettyString() + "]";
    }

    @Override
    public boolean getBoolean() {
        return !this.items.isEmpty();
    }

    @Override
    public Value clone() {
        return new ListValue(this.items);
    }

    @Override
    public Value deepcopy() {
        List<Value> copyItems = new ArrayList<>(this.items.size());
        for (Value entry : this.items) {
            copyItems.add(entry.deepcopy());
        }
        return new ListValue(copyItems);
    }

    public ListValue(Collection<? extends Value> list) {
        this.items = new ArrayList<>(list);
    }

    protected ListValue(List<Value> list) {
        this.items = list;
    }

    public static Value fromTriple(double a, double b, double c) {
        return of(new NumericValue(a), new NumericValue(b), new NumericValue(c));
    }

    public static Value fromTriple(int a, int b, int c) {
        return fromTriple((double) a, b, c);
    }


    public static ListValue wrap(Stream<Value> stream) {
        return wrap(stream.collect(Collectors.toList()));
    }

    public static ListValue wrap(List<Value> list) {
        return new ListValue(list);
    }

    public static ListValue of(Value... list) {
        return new ListValue(new ArrayList<>(Arrays.asList(list)));
    }

    public static ListValue ofNums(Number... list) {
        List<Value> valList = new ArrayList<>();
        for (Number i : list) {
            valList.add(new NumericValue(i.doubleValue()));
        }
        return new ListValue(valList);
    }

    public static LazyValue lazyEmpty() {
        Value ret = new ListValue();
        return (c, t) -> ret;
    }

    private ListValue() {
        this.items = new ArrayList<>();
    }

    @Override
    public Value add(Value other) {
        ListValue output = new ListValue();
        if (other instanceof ListValue list) {
            List<Value> otherItems = list.items;
            if (otherItems.size() == this.items.size()) {
                for (int i = 0, size = this.items.size(); i < size; i++) {
                    output.items.add(this.items.get(i).add(otherItems.get(i)));
                }
            } else {
                throw new InternalExpressionException("Cannot add two lists of uneven sizes");
            }
        } else {
            for (Value v : this.items) {
                output.items.add(v.add(other));
            }
        }
        return output;
    }

    @Override
    public void append(Value v) {
        this.items.add(v);
    }

    @Override
    public Value subtract(Value other) {
        ListValue output = new ListValue();
        if (other instanceof ListValue list) {
            List<Value> otherItems = list.items;
            if (otherItems.size() == this.items.size()) {
                for (int i = 0, size = this.items.size(); i < size; i++) {
                    output.items.add(this.items.get(i).subtract(otherItems.get(i)));
                }
            } else {
                throw new InternalExpressionException("Cannot subtract two lists of uneven sizes");
            }
        } else {
            for (Value v : this.items) {
                output.items.add(v.subtract(other));
            }
        }
        return output;
    }

    public void subtractFrom(Value v) // if I ever do -= then it wouod remove items
    {
        throw new UnsupportedOperationException(); // TODO
    }


    @Override
    public Value multiply(Value other) {
        ListValue output = new ListValue();
        if (other instanceof ListValue list) {
            List<Value> otherItems = list.items;
            if (otherItems.size() == this.items.size()) {
                for (int i = 0, size = this.items.size(); i < size; i++) {
                    output.items.add(this.items.get(i).multiply(otherItems.get(i)));
                }
            } else {
                throw new InternalExpressionException("Cannot multiply two lists of uneven sizes");
            }
        } else {
            for (Value v : this.items) {
                output.items.add(v.multiply(other));
            }
        }
        return output;
    }

    @Override
    public Value divide(Value other) {
        ListValue output = new ListValue();
        if (other instanceof ListValue list) {
            List<Value> otherItems = list.items;
            if (otherItems.size() == this.items.size()) {
                for (int i = 0, size = this.items.size(); i < size; i++) {
                    output.items.add(this.items.get(i).divide(otherItems.get(i)));
                }
            } else {
                throw new InternalExpressionException("Cannot divide two lists of uneven sizes");
            }
        } else {
            for (Value v : this.items) {
                output.items.add(v.divide(other));
            }
        }
        return output;
    }

    @Override
    public int compareTo(Value o) {
        if (o instanceof ListValue ol) {
            int size = this.getItems().size();
            int otherSize = ol.getItems().size();
            if (size != otherSize) {
                return size - otherSize;
            }
            if (size == 0) {
                return 0;
            }
            for (int i = 0; i < size; i++) {
                int res = this.items.get(i).compareTo(ol.items.get(i));
                if (res != 0) {
                    return res;
                }
            }
            return 0;
        }
        return this.getString().compareTo(o.getString());
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ListValue list && this.getItems().equals(list.getItems());
    }

    public List<Value> getItems() {
        return this.items;
    }

    @Override
    public Iterator<Value> iterator() {
        return new ArrayList<>(this.items).iterator();
    } // should be thread safe

    @Override
    public List<Value> unpack() {
        return new ArrayList<>(this.items);
    }

    public void extend(List<Value> subList) {
        this.items.addAll(subList);
    }

    /**
     * Finds a proper list index >=0 and < len that correspont to the rolling index value of idx
     *
     * @param idx
     * @param len
     * @return
     */
    public static int normalizeIndex(long idx, int len) {
        if (idx >= 0 && idx < len) {
            return (int) idx;
        }
        long range = abs(idx) / len;
        idx += (range + 2) * len;
        idx = idx % len;
        return (int) idx;
    }

    public static class ListConstructorValue extends ListValue {
        public ListConstructorValue(Collection<? extends Value> list) {
            super(list);
        }
    }

    @Override
    public int length() {
        return this.items.size();
    }

    @Override
    public Value in(Value value1) {
        for (int i = 0; i < this.items.size(); i++) {
            Value v = this.items.get(i);
            if (v.equals(value1)) {
                return new NumericValue(i);
            }
        }
        return NULL;
    }

    @Override
    public Value slice(long fromDesc, Long toDesc) {
        List<Value> items = this.getItems();
        int size = items.size();
        int from = normalizeIndex(fromDesc, size);
        if (toDesc == null) {
            return new ListValue(new ArrayList<>(this.getItems().subList(from, size)));
        }
        int to = normalizeIndex(toDesc, size + 1);
        if (from > to) {
            return of();
        }
        return new ListValue(new ArrayList<>(this.getItems().subList(from, to)));
    }

    @Override
    public Value split(Value delimiter) {
        ListValue result = new ListValue();
        if (delimiter == null) {
            this.forEach(item -> result.items.add(of(item)));
            return result;
        }
        int startIndex = 0;
        int index = 0;
        for (Value val : this.items) {
            index++;
            if (val.equals(delimiter)) {
                result.items.add(new ListValue(new ArrayList<>(this.items.subList(startIndex, index - 1))));
                startIndex = index;
            }
        }
        result.items.add(new ListValue(new ArrayList<>(this.items.subList(startIndex, this.length()))));
        return result;
    }

    @Override
    public double readDoubleNumber() {
        return this.items.size();
    }

    @Override
    public boolean put(Value where, Value value, Value conditionValue) {
        String condition = conditionValue.getString();
        if (condition.equalsIgnoreCase("insert")) {
            return this.put(where, value, false, false);
        }
        if (condition.equalsIgnoreCase("extend")) {
            return this.put(where, value, false, true);
        }
        if (condition.equalsIgnoreCase("replace")) {
            return this.put(where, value, true, false);
        }
        throw new InternalExpressionException("List 'put' modifier could be either 'insert', 'replace', or extend");
    }

    @Override
    public boolean put(Value ind, Value value) {
        return this.put(ind, value, true, false);
    }

    private boolean put(Value ind, Value value, boolean replace, boolean extend) {
        if (ind.isNull()) {
            if (extend && value instanceof AbstractListValue) {
                ((AbstractListValue) value).iterator().forEachRemaining(this.items::add);
            } else {
                this.items.add(value);
            }
        } else {
            int numitems = this.items.size();
            if (!(ind instanceof NumericValue)) {
                return false;
            }
            int index = (int) ((NumericValue) ind).getLong();
            if (index < 0) {// only for values < 0
                index = normalizeIndex(index, numitems);
            }
            if (replace) {
                while (index >= this.items.size()) {
                    this.items.add(NULL);
                }
                this.items.set(index, value);
                return true;
            }
            while (index > this.items.size()) {
                this.items.add(NULL);
            }

            if (extend && value instanceof AbstractListValue) {
                Iterable<Value> iterable = ((AbstractListValue) value)::iterator;
                List<Value> appendix = StreamSupport.stream(iterable.spliterator(), false).toList();
                this.items.addAll(index, appendix);
                return true;
            }
            this.items.add(index, value);
        }
        return true;
    }

    @Override
    public Value get(Value value) {
        int size = this.items.size();
        return size == 0 ? NULL : this.items.get(normalizeIndex(NumericValue.asNumber(value, "'address' to a list index").getLong(), size));
    }

    @Override
    public boolean has(Value where) {
        long index = NumericValue.asNumber(where, "'address' to a list index").getLong();
        return index >= 0 && index < this.items.size();
    }

    @Override
    public boolean delete(Value where) {
        if (!(where instanceof NumericValue) || this.items.isEmpty()) {
            return false;
        }
        long index = ((NumericValue) where).getLong();
        this.items.remove(normalizeIndex(index, this.items.size()));
        return true;
    }

    @Override
    public String getTypeString() {
        return "list";
    }

    @Override
    public int hashCode() {
        return this.items.hashCode();
    }

    private enum TagTypeCompat {
        INT,
        LONG,
        DBL,
        LIST,
        MAP,
        STRING;

        private static TagTypeCompat getType(Tag tag) {
            return switch (tag) {
                case IntTag intTag -> INT;
                case LongTag longTag -> LONG;
                case DoubleTag doubleTag -> DBL;
                case ListTag tags -> LIST;
                case CompoundTag compoundTag -> MAP;
                default -> STRING;
            };
        }
    }


    @Override
    public Tag toTag(boolean force, RegistryAccess regs) {
        int argSize = this.items.size();
        if (argSize == 0) {
            return new ListTag();
        }
        ListTag tag = new ListTag();
        if (argSize == 1) {
            tag.add(this.items.getFirst().toTag(force, regs));
            return tag;
        }
        // figuring out the types
        List<Tag> tags = new ArrayList<>();
        this.items.forEach(v -> tags.add(v.toTag(force, regs)));
        Set<TagTypeCompat> cases = EnumSet.noneOf(TagTypeCompat.class);
        tags.forEach(t -> cases.add(TagTypeCompat.getType(t)));
        if (cases.size() == 1) // well, one type of items
        {
            tag.addAll(tags);
            return tag;
        }
        if (cases.contains(TagTypeCompat.LIST)
                || cases.contains(TagTypeCompat.MAP)
                || cases.contains(TagTypeCompat.STRING)) // incompatible types
        {
            if (!force) {
                throw new NBTSerializableValue.IncompatibleTypeException(this);
            }
            tags.forEach(t -> tag.add(StringTag.valueOf(t.asString().orElseThrow())));
            return tag;
        }
        // only numbers / mixed types
        tags.forEach(cases.contains(TagTypeCompat.DBL)
                ? (t -> tag.add(DoubleTag.valueOf(((NumericTag) t).doubleValue())))
                : (t -> tag.add(LongTag.valueOf(((NumericTag) t).longValue()))));
        return tag;
    }

    @Override
    public JsonElement toJson() {
        JsonArray array = new JsonArray();
        for (Value el : this.items) {
            array.add(el.toJson());
        }
        return array;
    }
}
