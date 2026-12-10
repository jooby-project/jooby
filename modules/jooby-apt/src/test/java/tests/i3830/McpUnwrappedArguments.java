/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package tests.i3830;

import org.jspecify.annotations.Nullable;

import io.jooby.annotation.mcp.McpParam;
import io.jooby.annotation.mcp.McpServer;
import io.jooby.annotation.mcp.McpTool;
import io.jooby.annotation.mcp.McpUnwrapped;

@McpServer("unwrapped-arguments")
public class McpUnwrappedArguments {

  public record Filter(String species, Integer minAge) {}

  @McpTool
  public String createPet(@McpUnwrapped Pet pet) {
    return pet.name();
  }

  @McpTool
  public String findPets(
      @McpParam(required = true) String tenantId, @McpUnwrapped @Nullable Filter filter) {
    return tenantId + ":" + filter;
  }
}
