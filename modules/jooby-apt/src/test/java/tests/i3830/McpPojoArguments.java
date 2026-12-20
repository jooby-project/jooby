/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package tests.i3830;

import java.util.List;

import io.jooby.annotation.mcp.McpParam;
import io.jooby.annotation.mcp.McpServer;
import io.jooby.annotation.mcp.McpTool;

@McpServer("pojo-arguments")
public class McpPojoArguments {
  @McpTool
  public String pets(
      @McpParam(required = false) Pet pet,
      @McpParam(name = "pets", required = true) List<Pet> pets) {
    return pet + ":" + pets;
  }
}
