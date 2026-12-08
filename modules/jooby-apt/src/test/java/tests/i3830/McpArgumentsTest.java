/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package tests.i3830;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import io.jooby.apt.ProcessorRunner;

public class McpArgumentsTest {
  @Test
  public void generatesSchemasAndConversionsForPojoArguments() throws Exception {
    new ProcessorRunner(new McpPojoArguments())
        .withMcpCode(
            source ->
                assertThat(source)
                    .containsIgnoringWhitespaces(
                        """
                        var schema_pet = schemaGenerator.generateSchema(tests.i3830.Pet.class);
                        props.put("pet", schema_pet);
                        var schema_pets = schemaGenerator.generateSchema(java.util.List.class, tests.i3830.Pet.class);
                        props.put("pets", schema_pets);
                        req.add("pets");
                        """)
                    .containsIgnoringWhitespaces(
                        """
                        return io.modelcontextprotocol.spec.McpSchema.Tool.builder("pets", this.json.convertValue(schema, java.util.Map.class)).title(null).description(null).outputSchema(null).annotations(null).build();
                        """)
                    .containsIgnoringWhitespaces(
                        """
                        var raw_pet = args.get("pet");
                        var pet = raw_pet == null || raw_pet instanceof tests.i3830.Pet ? (tests.i3830.Pet) raw_pet : this.json.convertValue(raw_pet, tests.i3830.Pet.class);
                        var raw_pets = args.get("pets");
                        if (raw_pets == null) throw new IllegalArgumentException("Missing req param: pets");
                        var pets = raw_pets == null ? null : this.json.convertValue(raw_pets, new io.modelcontextprotocol.json.TypeRef<java.util.List<tests.i3830.Pet>>() {});
                        """)
                    .doesNotContain("req.add(\"pet\")"));
  }
}
