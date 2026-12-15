/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package i4066

import io.jooby.annotation.mcp.McpParam
import io.jooby.annotation.mcp.McpTool
import io.jooby.annotation.mcp.McpUnwrapped
import io.jooby.i3830.UnwrappedTools

class KtUnwrappedTools {
  data class Address(val city: String?, val country: String?)

  data class CreatePetRequest(val name: String?, val age: Int, val address: UnwrappedTools.Address?)

  data class PetFilter(val species: String?, val minAge: Int?)

  @McpTool(name = "create_pet", description = "Creates a pet with flattened arguments")
  fun createPet(@McpUnwrapped request: CreatePetRequest?): CreatePetRequest? {
    return request
  }

  @McpTool(name = "find_pets", description = "Finds pets using a mixed tenantId and filter")
  fun findPets(
    @McpParam(required = true) tenantId: String?,
    @McpUnwrapped filter: PetFilter?,
  ): String {
    return "$tenantId:$filter"
  }
}
