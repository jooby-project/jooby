/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package io.jooby.annotation.mcp;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Unwraps (flattens) a POJO or record parameter's properties directly into the top-level MCP tool
 * input schema and binds them from the top-level tool call arguments.
 *
 * <p>Useful when grouping flat tool arguments into a reusable parameter object without introducing
 * an extra wrapper key in the JSON schema.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface McpUnwrapped {}
