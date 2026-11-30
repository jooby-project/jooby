/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package io.jooby.internal.run;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.jboss.modules.ModuleSpec;
import org.junit.jupiter.api.Test;

public class JoobyModuleLoaderTest {
  @Test
  public void reloadSingleModule() throws Exception {
    var finder = mock(JoobySingleModuleLoader.class);
    var loader = new JoobyModuleLoader(finder);
    when(finder.findModule("app", loader)).thenAnswer(it -> ModuleSpec.build("app").create());
    when(finder.dependencies("app")).thenReturn(Set.of());

    assertSame(finder, loader.joobyModuleFinder());
    var original = loader.loadModule("app");
    loader.unload("app", original);
    var reloaded = loader.loadModule("app");

    assertNotSame(original, reloaded);
    assertNotSame(original.getClassLoader(), reloaded.getClassLoader());
  }
}
