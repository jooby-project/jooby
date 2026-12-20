/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package io.jooby.i3787;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import io.jooby.StatusCode;
import io.jooby.test.MockContext;
import io.jooby.test.MockRouter;

public class Issue3787 {

  private final MockRouter router = new MockRouter(new Application()).setFullExecution(true);

  @Test
  void issue3787() {
    var ctx = new MockContext();
    router.tryError(new Application.CustomException(), ctx);
    assertEquals(StatusCode.BAD_REQUEST, ctx.getResponseCode());
  }
}
