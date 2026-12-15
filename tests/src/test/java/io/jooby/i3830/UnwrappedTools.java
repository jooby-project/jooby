/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package io.jooby.i3830;

import org.jspecify.annotations.Nullable;

import io.jooby.annotation.mcp.McpParam;
import io.jooby.annotation.mcp.McpTool;
import io.jooby.annotation.mcp.McpUnwrapped;

public class UnwrappedTools {

  public record Address(String city, String country) {}

  public record CreatePetRequest(String name, int age, Address address) {}

  public record PetFilter(String species, Integer minAge) {}

  @McpTool(name = "create_pet", description = "Creates a pet with flattened arguments")
  public CreatePetRequest createPet(@McpUnwrapped CreatePetRequest request) {
    return request;
  }

  @McpTool(name = "find_pets", description = "Finds pets using a mixed tenantId and filter")
  public String findPets(
      @McpParam(required = true) String tenantId, @McpUnwrapped @Nullable PetFilter filter) {
    return tenantId + ":" + filter;
  }
}
