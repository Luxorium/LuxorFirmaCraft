/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import com.google.gson.Gson;
import com.google.gson.JsonParser;

/** Defines settings and creates suppliers that read the latest validated snapshot. */
public final class ConfigBuilder
{
    private final List<String> path = new ArrayList<>();
    private final Map<String, Entry<?>> entries = new LinkedHashMap<>();
    private volatile Map<String, Object> values = Map.of();
    private final List<String> comments = new ArrayList<>();

    public ConfigBuilder push(String section) { path.add(section); return this; }
    public ConfigBuilder pop() { path.removeLast(); return this; }
    public ConfigBuilder pop(int n) { while (n-- > 0) pop(); return this; }
    public ConfigBuilder swap(String section) { return pop().push(section); }
    public ConfigBuilder comment(String... text) { comments.addAll(List.of(text)); return this; }

    public Supplier<Boolean> define(String name, boolean fallback)
    {
        return add(name, fallback, raw -> {
            if (raw.equalsIgnoreCase("true")) return true;
            if (raw.equalsIgnoreCase("false")) return false;
            throw new IllegalArgumentException("Expected true or false");
        }, x -> true, "true or false");
    }
    public Supplier<Integer> define(String name, int fallback) { return define(name, fallback, Integer.MIN_VALUE, Integer.MAX_VALUE); }
    public Supplier<Integer> define(String name, int fallback, int min, int max)
    { return add(name, fallback, Integer::valueOf, x -> x >= min && x <= max, "range " + min + " to " + max); }
    public Supplier<Double> define(String name, double fallback, double min, double max)
    { return add(name, fallback, Double::valueOf, x -> Double.isFinite(x) && x >= min && x <= max, "range " + min + " to " + max); }
    public Supplier<String> define(String name, String fallback)
    { return add(name, fallback, Function.identity(), x -> true, "string"); }
    public <E extends Enum<E>> Supplier<E> define(String name, E fallback)
    { return add(name, fallback, x -> Enum.valueOf(fallback.getDeclaringClass(), x.toUpperCase(Locale.ROOT)), x -> true, "one of " + Arrays.toString(fallback.getDeclaringClass().getEnumConstants())); }
    public Supplier<List<String>> define(String name, List<String> fallback, Predicate<String> valid)
    {
        return add(name, List.copyOf(fallback), raw -> {
            var array = JsonParser.parseString(raw).getAsJsonArray();
            List<String> result = new ArrayList<>();
            array.forEach(value -> {
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("Expected strings");
                result.add(value.getAsString());
            });
            return List.copyOf(result);
        }, x -> x.stream().allMatch(valid), "JSON array of valid strings");
    }
    private <T> Supplier<T> add(String name, T fallback, Function<String, T> parse, Predicate<T> valid, String allowed)
    {
        if (!valid.test(fallback)) throw new IllegalArgumentException("Invalid default: " + name);
        String key = String.join(".", path) + "." + name;
        Entry<T> entry = new Entry<>(name, fallback, parse, valid, List.copyOf(comments), allowed);
        comments.clear();
        if (entries.putIfAbsent(key, entry) != null) throw new IllegalStateException("Duplicate config key: " + key);
        return () -> {
            @SuppressWarnings("unchecked") T value = (T) values.getOrDefault(key, fallback);
            return value;
        };
    }
    void load(Properties explicit, Properties legacy)
    {
        load(explicit, legacy, new Properties());
    }
    void load(Properties explicit, Properties legacy, Properties world)
    {
        Map<String, Object> loaded = new LinkedHashMap<>();
        entries.forEach((key, entry) -> {
            String raw = explicit.getProperty(key);
            if (raw == null) raw = legacy.getProperty(entry.name());
            if (raw != null) {
                try { loaded.put(key, entry.parseValue(raw.trim())); }
                catch (RuntimeException e) { System.getLogger("tfc-config").log(System.Logger.Level.WARNING, "Invalid config value for " + key + "; using default"); }
            }
            String override = world.getProperty(key);
            if (override != null) {
                try { loaded.put(key, entry.parseValue(override.trim())); }
                catch (RuntimeException e) { System.getLogger("tfc-config").log(System.Logger.Level.WARNING, "Invalid world config value for " + key + "; retaining instance value"); }
            }
        });
        values = Map.copyOf(loaded);
    }
    Map<String, String> snapshot()
    {
        Map<String, String> result = new LinkedHashMap<>();
        Map<String, Object> current = values;
        entries.forEach((key, entry) -> {
            Object value = current.getOrDefault(key, entry.fallback());
            result.put(key, value instanceof List<?> ? new Gson().toJson(value) : value.toString());
        });
        return Map.copyOf(result);
    }
    void reset() { values = Map.of(); }
    String template()
    {
        StringBuilder out = new StringBuilder("# Uncomment settings to override legacy files. Restart after editing.\n# Lists use JSON syntax. Keys include their upstream sections.\n");
        entries.forEach((key, entry) -> {
            out.append('\n');
            entry.comments().forEach(line -> out.append("# ").append(line).append('\n'));
            out.append("# Allowed: ").append(entry.allowed()).append('\n');
            out.append("# ").append(key).append('=').append(entry.fallback() instanceof List<?> ? new Gson().toJson(entry.fallback()) : entry.fallback()).append('\n');
        });
        return out.toString();
    }
    public static <E extends Enum<E>, V> Map<E, V> mapOf(Class<E> type, Function<E, V> factory)
    {
        Map<E, V> map = new EnumMap<>(type);
        for (E value : type.getEnumConstants()) map.put(value, factory.apply(value));
        return Map.copyOf(map);
    }
    private record Entry<T>(String name, T fallback, Function<String, T> parser, Predicate<T> validator, List<String> comments, String allowed)
    {
        T parseValue(String value)
        {
            T parsed = parser.apply(value);
            if (!validator.test(parsed)) throw new IllegalArgumentException("Out of range");
            return parsed;
        }
    }
}
