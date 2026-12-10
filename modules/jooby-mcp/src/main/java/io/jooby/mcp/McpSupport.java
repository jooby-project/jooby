/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package io.jooby.mcp;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import io.modelcontextprotocol.json.McpJsonMapper;

/**
 * Runtime support helpers used by APT-generated {@link McpService} classes.
 *
 * @since 4.6.1
 */
public final class McpSupport {

  private McpSupport() {}

  /**
   * Flattens an object JSON schema node into the top-level tool {@code rootSchema}, {@code
   * properties}, and {@code required} collections.
   *
   * @param json The MCP JSON mapper used to inspect the generated schema node.
   * @param schemaNode The schema node generated for the unwrapped parameter type.
   * @param rootSchema The top-level tool input schema map.
   * @param properties The top-level {@code properties} map of the tool input schema.
   * @param required The top-level {@code required} list of the tool input schema.
   * @return An unmodifiable set of top-level property names belonging to the unwrapped type.
   */
  @SuppressWarnings("unchecked")
  public static Set<String> unwrapSchema(
      McpJsonMapper json,
      @Nullable Object schemaNode,
      Map<String, Object> rootSchema,
      Map<String, Object> properties,
      List<String> required) {
    if (schemaNode == null) {
      return Set.of();
    }

    Map<String, Object> pojoSchema = json.convertValue(schemaNode, Map.class);
    if (pojoSchema == null) {
      return Set.of();
    }

    if (!"object".equals(pojoSchema.get("type")) && !pojoSchema.containsKey("properties")) {
      throw new IllegalArgumentException(
          "Cannot unwrap non-object schema of type: " + pojoSchema.get("type"));
    }

    var keys = new LinkedHashSet<String>();
    if (pojoSchema.get("properties") instanceof Map<?, ?> pojoProps) {
      for (var entry : pojoProps.entrySet()) {
        String key = String.valueOf(entry.getKey());

        if (properties.containsKey(key)) {
          throw new IllegalArgumentException("Duplicate MCP tool property: " + key);
        }

        if (entry.getValue() != null) {
          properties.put(key, entry.getValue());
        }
        keys.add(key);
      }
    }

    if (pojoSchema.get("required") instanceof List<?> pojoRequired) {
      for (var reqKey : pojoRequired) {
        String key = String.valueOf(reqKey);
        if (!required.contains(key)) {
          required.add(key);
        }
      }
    }

    if (pojoSchema.get("$defs") instanceof Map<?, ?> pojoDefs && !pojoDefs.isEmpty()) {
      var rootDefs =
          (Map<String, Object>)
              rootSchema.computeIfAbsent("$defs", k -> new LinkedHashMap<String, Object>());
      for (var entry : pojoDefs.entrySet()) {
        if (entry.getValue() != null) {
          rootDefs.putIfAbsent(String.valueOf(entry.getKey()), entry.getValue());
        }
      }
    }

    return Collections.unmodifiableSet(keys);
  }

  /**
   * Converts the subset of top-level tool arguments matching {@code keys} into an instance of
   * {@code type}.
   *
   * @param json The MCP JSON mapper.
   * @param args Top-level tool call arguments.
   * @param keys Top-level property keys belonging to the unwrapped type.
   * @param type Target POJO or record class.
   * @param <T> Target type.
   * @return Converted instance of {@code type}.
   */
  public static <T> T convertUnwrapped(
      McpJsonMapper json, @Nullable Map<String, Object> args, Set<String> keys, Class<T> type) {
    return Objects.requireNonNull(json.convertValue(filterArgs(args, keys), type));
  }

  /**
   * Converts the subset of top-level tool arguments matching {@code keys} into an instance of
   * {@code type}, or returns {@code null} if none of {@code keys} are present in {@code args}.
   *
   * @param json The MCP JSON mapper.
   * @param args Top-level tool call arguments.
   * @param keys Top-level property keys belonging to the unwrapped type.
   * @param type Target POJO or record class.
   * @param <T> Target type.
   * @return Converted instance of {@code type}, or {@code null} when no matching keys are present.
   */
  public static <T> @Nullable T convertUnwrappedOrNull(
      McpJsonMapper json, @Nullable Map<String, Object> args, Set<String> keys, Class<T> type) {
    var filtered = filterArgs(args, keys);
    if (filtered.isEmpty()) {
      return null;
    }
    return json.convertValue(filtered, type);
  }

  private static Map<String, Object> filterArgs(
      @Nullable Map<String, Object> args, Set<String> keys) {
    if (args == null || args.isEmpty() || keys.isEmpty()) {
      return Map.of();
    }
    var filtered = new LinkedHashMap<String, Object>();
    for (var key : keys) {
      if (args.containsKey(key)) {
        filtered.put(key, args.get(key));
      }
    }
    return filtered;
  }
}
