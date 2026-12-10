/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package tests.i3830;

import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.google.testing.compile.JavaFileObjects;
import io.jooby.apt.JoobyProcessor;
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

  @Test
  public void generatesSchemasAndConversionsForUnwrappedArguments() throws Exception {
    new ProcessorRunner(new McpUnwrappedArguments())
        .withMcpCode(source ->
            assertThat(source)
                .containsIgnoringWhitespaces(
                    """
                    private java.util.Set<String> createPet_petKeys = java.util.Set.of();
                    private java.util.Set<String> findPets_filterKeys = java.util.Set.of();
                    """)
                .containsIgnoringWhitespaces(
                    """
                    var schema_pet = schemaGenerator.generateSchema(tests.i3830.Pet.class);
                    this.createPet_petKeys = io.jooby.mcp.McpSupport.unwrapSchema(this.json, schema_pet, schema, props, req);
                    """)
                .containsIgnoringWhitespaces(
                    """
                    var pet = io.jooby.mcp.McpSupport.convertUnwrapped(this.json, args, this.createPet_petKeys, tests.i3830.Pet.class);
                    """)
                .containsIgnoringWhitespaces(
                    """
                    if (props.containsKey("tenantId")) throw new IllegalArgumentException("Duplicate MCP tool property: tenantId");
                    props.put("tenantId", schema_tenantId);
                    req.add("tenantId");
                    var schema_filter = schemaGenerator.generateSchema(tests.i3830.McpUnwrappedArguments.Filter.class);
                    this.findPets_filterKeys = io.jooby.mcp.McpSupport.unwrapSchema(this.json, schema_filter, schema, props, req);
                    """)
                .containsIgnoringWhitespaces(
                    """
                    var filter = io.jooby.mcp.McpSupport.convertUnwrappedOrNull(this.json, args, this.findPets_filterKeys, tests.i3830.McpUnwrappedArguments.Filter.class);
                    """));
  }

  @Test
  public void rejectsInvalidMcpUnwrappedUsages() {
    assertCompilationFails(
        "tests.i3830.InvalidUnwrappedString",
        """
        package tests.i3830;
        import io.jooby.annotation.mcp.McpTool;
        import io.jooby.annotation.mcp.McpUnwrapped;
        public class InvalidUnwrappedString {
          @McpTool
          public String run(@McpUnwrapped String value) { return value; }
        }
        """,
        "@McpUnwrapped can only be applied to a non-generic POJO or record type");

    assertCompilationFails(
        "tests.i3830.InvalidUnwrappedList",
        """
        package tests.i3830;
        import java.util.List;
        import io.jooby.annotation.mcp.McpTool;
        import io.jooby.annotation.mcp.McpUnwrapped;
        public class InvalidUnwrappedList {
          @McpTool
          public String run(@McpUnwrapped List<Pet> pets) { return ""; }
        }
        """,
        "@McpUnwrapped can only be applied to a non-generic POJO or record type");

    assertCompilationFails(
        "tests.i3830.InvalidUnwrappedPrompt",
        """
        package tests.i3830;
        import io.jooby.annotation.mcp.McpPrompt;
        import io.jooby.annotation.mcp.McpUnwrapped;
        public class InvalidUnwrappedPrompt {
          @McpPrompt
          public String prompt(@McpUnwrapped Pet pet) { return pet.name(); }
        }
        """,
        "@McpUnwrapped is only supported on @McpTool parameters");

    assertCompilationFails(
        "tests.i3830.InvalidUnwrappedWithParam",
        """
        package tests.i3830;
        import io.jooby.annotation.mcp.McpParam;
        import io.jooby.annotation.mcp.McpTool;
        import io.jooby.annotation.mcp.McpUnwrapped;
        public class InvalidUnwrappedWithParam {
          @McpTool
          public String run(@McpParam @McpUnwrapped Pet pet) { return pet.name(); }
        }
        """,
        "@McpUnwrapped cannot be combined with @McpParam");
  }

  private static void assertCompilationFails(
      String className, String source, String expectedMessage) {
    assertThatThrownBy(() ->
            javac()
                .withProcessors(new JoobyProcessor())
                .compile(List.of(JavaFileObjects.forSourceString(className, source))))
        .hasMessageContaining(expectedMessage);
  }
}
