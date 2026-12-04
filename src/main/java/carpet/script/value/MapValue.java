package carpet.script.value;

import carpet.script.exception.InternalExpressionException;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.*;
import java.util.stream.Collectors;

public class MapValue extends AbstractListValue implements ContainerValueInterface {
    private final Map<Value, Value> map;

    private MapValue() {
        this.map = new HashMap<>();
    }

    public MapValue(List<Value> kvPairs) {
        this();
        kvPairs.forEach(this::put);
    }

    public MapValue(Set<Value> keySet) {
        this();
        keySet.forEach(v -> this.map.put(v, NULL));
    }

    @Override
    public Iterator<Value> iterator() {
        return new ArrayList<>(this.map.keySet()).iterator();
    }

    @Override
    public List<Value> unpack() {
        return this.map.entrySet().stream().map(e -> ListValue.of(e.getKey(), e.getValue())).collect(Collectors.toList());
    }

    @Override
    public String getString() {
        return "{" + this.map.entrySet().stream().map(p -> p.getKey().getString() + ": " + p.getValue().getString()).collect(Collectors.joining(", ")) + "}";
    }

    @Override
    public String getPrettyString() {
        if (this.map.size() < 6) {
            return "{" + this.map.entrySet().stream().map(p -> p.getKey().getPrettyString() + ": " + p.getValue().getPrettyString()).collect(Collectors.joining(", ")) + "}";
        }
        List<Value> keys = new ArrayList<>(this.map.keySet());
        int max = keys.size();
        return "{" + keys.get(0).getPrettyString() + ": " + this.map.get(keys.get(0)).getPrettyString() + ", " +
                keys.get(1).getPrettyString() + ": " + this.map.get(keys.get(1)).getPrettyString() + ", ..., " +
                keys.get(max - 2).getPrettyString() + ": " + this.map.get(keys.get(max - 2)).getPrettyString() + ", " +
                keys.get(max - 1).getPrettyString() + ": " + this.map.get(keys.get(max - 1)).getPrettyString() + "}";
    }

    @Override
    public boolean getBoolean() {
        return !this.map.isEmpty();
    }

    @Override
    public Value clone() {
        return new MapValue(this.map);
    }

    @Override
    public Value deepcopy() {
        Map<Value, Value> copyMap = new HashMap<>();
        this.map.forEach((key, value) -> copyMap.put(key.deepcopy(), value.deepcopy()));
        return new MapValue(copyMap);
    }

    private MapValue(Map<Value, Value> other) {
        this.map = other;
    }

    public static MapValue wrap(Map<Value, Value> other) {
        return new MapValue(other);
    }

    @Override
    public Value add(Value o) {
        Map<Value, Value> newItems = new HashMap<>(this.map);
        if (o instanceof MapValue mapValue) {
            newItems.putAll(mapValue.map);
        } else if (o instanceof AbstractListValue alv) {
            for (Value value : alv) {
                newItems.put(value, NULL);
            }
        } else {
            newItems.put(o, NULL);
        }
        return wrap(newItems);
    }

    @Override
    public Value subtract(Value v) {
        throw new InternalExpressionException("Cannot subtract from a map value");
    }

    @Override
    public Value multiply(Value v) {
        throw new InternalExpressionException("Cannot multiply with a map value");
    }

    @Override
    public Value divide(Value v) {
        throw new InternalExpressionException("Cannot divide a map value");
    }

    public void put(Value v) {
        if (!(v instanceof ListValue pair)) {
            this.map.put(v, NULL);
            return;
        }
        if (pair.getItems().size() != 2) {
            throw new InternalExpressionException("Map constructor requires elements that have two items");
        }
        this.map.put(pair.getItems().get(0), pair.getItems().get(1));
    }

    @Override
    public void append(Value v) {
        this.map.put(v, NULL);
    }

    @Override
    public int compareTo(Value o) {
        throw new InternalExpressionException("Cannot compare with a map value");
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof MapValue mapValue && this.map.equals(mapValue.map);
    }

    public Map<Value, Value> getMap() {
        return this.map;
    }

    public void extend(List<Value> subList) {
        subList.forEach(this::put);
    }

    @Override
    public int length() {
        return this.map.size();
    }

    @Override
    public Value in(Value value) {
        return this.map.containsKey(value) ? value : NULL;
    }

    @Override
    public Value slice(long from, Long to) {
        throw new InternalExpressionException("Cannot slice a map value");
    }

    @Override
    public Value split(Value delimiter) {
        throw new InternalExpressionException("Cannot split a map value");
    }

    @Override
    public double readDoubleNumber() {
        return this.map.size();
    }

    @Override
    public Value get(Value v2) {
        return this.map.getOrDefault(v2, NULL);
    }

    @Override
    public boolean has(Value where) {
        return this.map.containsKey(where);
    }

    @Override
    public boolean delete(Value where) {
        return this.map.remove(where) != null;
    }

    @Override
    public boolean put(Value key, Value value) {
        return this.map.put(key, value) != null;
    }

    @Override
    public String getTypeString() {
        return "map";
    }

    @Override
    public int hashCode() {
        return this.map.hashCode();
    }

    @Override
    public Tag toTag(boolean force, RegistryAccess regs) {
        CompoundTag tag = new CompoundTag();
        this.map.forEach((k, v) ->
        {
            if (!force && !(k instanceof StringValue)) {
                throw new NBTSerializableValue.IncompatibleTypeException(k);
            }
            tag.put(k.getString(), v.toTag(force, regs));
        });
        return tag;
    }

    @Override
    public JsonElement toJson() {
        JsonObject jsonMap = new JsonObject();
        List<Value> keys = new ArrayList<>(this.map.keySet());
        Collections.sort(keys);
        keys.forEach(k -> jsonMap.add(k.getString(), this.map.get(k).toJson()));
        return jsonMap;
    }
}
