/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package io.jooby.mcp;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.modelcontextprotocol.json.McpJsonMapper;

public class McpSupportTest {

  record Pet(String name, int age) {}

  private McpJsonMapper mapper;

  @BeforeEach
  void setUp() {
    mapper = mock(McpJsonMapper.class);
  }

  @Test
  void unwrapSchemaMergesPropertiesRequiredAndDefs() {
    var rootSchema = new LinkedHashMap<String, Object>();
    var properties = new LinkedHashMap<String, Object>();
    var required = new ArrayList<String>();
    var schemaNode = new Object();

    var pojoSchema = new LinkedHashMap<String, Object>();
    pojoSchema.put("type", "object");
    pojoSchema.put(
        "properties",
        Map.of(
            "name", Map.of("type", "string"),
            "owner", Map.of("$ref", "#/$defs/Owner")));
    pojoSchema.put("required", List.of("name"));
    pojoSchema.put("$defs", Map.of("Owner", Map.of("type", "object")));

    when(mapper.convertValue(schemaNode, Map.class)).thenReturn(pojoSchema);

    var keys = McpSupport.unwrapSchema(mapper, schemaNode, rootSchema, properties, required);

    assertEquals(Set.of("name", "owner"), keys);
    assertTrue(properties.containsKey("name"));
    assertTrue(properties.containsKey("owner"));
    assertEquals(List.of("name"), required);
    assertTrue(rootSchema.get("$defs") instanceof Map<?, ?> defs && defs.containsKey("Owner"));
  }

  @Test
  void unwrapSchemaRejectsDuplicateProperty() {
    var rootSchema = new LinkedHashMap<String, Object>();
    var properties = new LinkedHashMap<String, Object>();
    properties.put("name", Map.of("type", "string"));
    var required = new ArrayList<String>();
    var schemaNode = new Object();

    when(mapper.convertValue(schemaNode, Map.class))
        .thenReturn(
            Map.of("type", "object", "properties", Map.of("name", Map.of("type", "string"))));

    var error =
        assertThrows(
            IllegalArgumentException.class,
            () -> McpSupport.unwrapSchema(mapper, schemaNode, rootSchema, properties, required));
    assertTrue(error.getMessage().contains("Duplicate MCP tool property: name"));
  }

  @Test
  void unwrapSchemaRejectsNonObjectSchema() {
    var rootSchema = new LinkedHashMap<String, Object>();
    var properties = new LinkedHashMap<String, Object>();
    var required = new ArrayList<String>();
    var schemaNode = new Object();

    when(mapper.convertValue(schemaNode, Map.class)).thenReturn(Map.of("type", "string"));

    var error =
        assertThrows(
            IllegalArgumentException.class,
            () -> McpSupport.unwrapSchema(mapper, schemaNode, rootSchema, properties, required));
    assertTrue(error.getMessage().contains("Cannot unwrap non-object schema"));
  }

  @Test
  void convertUnwrappedFiltersExtraArguments() {
    var keys = Set.of("name", "age");
    var args = Map.<String, Object>of("name", "Rex", "age", 3, "other", "ignored");
    var expected = new Pet("Rex", 3);

    when(mapper.convertValue(Map.of("name", "Rex", "age", 3), Pet.class)).thenReturn(expected);

    var actual = McpSupport.convertUnwrapped(mapper, args, keys, Pet.class);
    assertEquals(expected, actual);
  }

  @Test
  void convertUnwrappedOrNullReturnsNullWhenNoKeysMatch() {
    var keys = Set.of("name", "age");
    var args = Map.<String, Object>of("other", "value");

    var actual = McpSupport.convertUnwrappedOrNull(mapper, args, keys, Pet.class);
    assertNull(actual);
    verifyNoInteractions(mapper);
  }

  @Test
  void convertUnwrappedOrNullDeserializesWhenAnyKeyMatches() {
    var keys = Set.of("name", "age");
    var args = Map.<String, Object>of("name", "Rex", "other", "value");
    var expected = new Pet("Rex", 0);

    when(mapper.convertValue(Map.of("name", "Rex"), Pet.class)).thenReturn(expected);

    var actual = McpSupport.convertUnwrappedOrNull(mapper, args, keys, Pet.class);
    assertEquals(expected, actual);
  }
}
