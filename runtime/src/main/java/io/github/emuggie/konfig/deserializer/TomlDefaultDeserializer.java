package io.github.emuggie.konfig.deserializer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.tomlj.TomlArray;
import org.tomlj.TomlTable;

public final class TomlDefaultDeserializer implements TomlDeserializer<Object> {

    public static final TomlDefaultDeserializer INSTANCE = new TomlDefaultDeserializer();

    private TomlDefaultDeserializer() {
    }

    @Override
    public Object deserialize(Object value) {
        if (value instanceof TomlTable table) {
            return deserialize(table.toMap());
        }
        if (value instanceof TomlArray array) {
            return deserialize(array.toList());
        }
        if (value instanceof Map<?, ?> mapping) {
            Map<String, Object> result = new LinkedHashMap<>();
            mapping.forEach((key, item) -> result.put(String.valueOf(key), deserialize(item)));
            return result;
        }
        if (value instanceof List<?> items) {
            List<Object> result = new ArrayList<>(items.size());
            items.forEach(item -> result.add(deserialize(item)));
            return result;
        }
        return value;
    }
}
