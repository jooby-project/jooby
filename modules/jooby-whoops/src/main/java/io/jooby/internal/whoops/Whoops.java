/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package io.jooby.internal.whoops;

import static io.jooby.ErrorHandler.errorMessage;
import static io.jooby.internal.whoops.Utils.mapOf;
import static io.jooby.internal.whoops.Utils.multimap;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiConsumer;

import org.slf4j.Logger;

import io.jooby.Context;
import io.jooby.ErrorHandler;
import io.jooby.MediaType;
import io.jooby.Route;
import io.jooby.Session;
import io.jooby.StatusCode;
import io.pebbletemplates.pebble.PebbleEngine;
import io.pebbletemplates.pebble.attributes.methodaccess.NoOpMethodAccessValidator;
import io.pebbletemplates.pebble.loader.ClasspathLoader;

public class Whoops implements ErrorHandler {

  public static class Result {
    private boolean skip;
    private String html;
    private Throwable cause;

    public Result(boolean skip) {
      this.skip = skip;
    }

    public static Result skip() {
      return new Result(true);
    }

    public static Result success(String html) {
      return new Result(false).html(html);
    }

    public static Result failure(Throwable cause) {
      return new Result(false).cause(cause);
    }

    public void handle(BiConsumer<String, Throwable> consumer) {
      if (!skip) {
        consumer.accept(html, cause);
      }
    }

    private Result cause(Throwable cause) {
      this.cause = cause;
      return this;
    }

    private Result html(String html) {
      this.html = html;
      return this;
    }
  }

  private final PebbleEngine engine;

  private final SourceLocator locator;

  private final Logger log;

  public Whoops(Path basedir, Logger log) {
    this.engine = engine();
    this.locator = new SourceLocator(basedir);
    this.log = log;
  }

  @Override
  public void apply(Context ctx, Throwable cause, StatusCode code) {
    if (ctx.accept(MediaType.html)) {
      render(ctx, cause, code)
          .handle(
              (html, failure) -> {
                if (failure == null) {
                  // Handle the exception
                  log.error(errorMessage(ctx, code), cause);
                  ctx.setResponseType(MediaType.html).setResponseCode(code).send(html);
                } else {
                  // most probably its a bug in whoops: log it and move to next error handler
                  log.error("whoops resulted in exception", failure);
                }
              });
    }
  }

  public Result render(Context ctx, Throwable cause, StatusCode code) {
    try {
      List<Frame> frames = Frame.toFrames(locator, cause);

      if (frames.isEmpty()) {
        return Result.skip();
      }
      StringWriter stacktrace = new StringWriter();
      cause.printStackTrace(new PrintWriter(stacktrace));

      Map<String, Object> model = new HashMap<>();
      String cpath = ctx.getContextPath();
      if (cpath.equals("/")) {
        cpath = "";
      }
      model.put("stylesheet", cpath + "/whoops/css/whoops.base.css");
      model.put("prismCss", cpath + "/whoops/css/prism.css");
      model.put("clipboard", cpath + "/whoops/js/clipboard.min.js");
      model.put("zepto", cpath + "/whoops/js/zepto.min.js");
      model.put("prism", cpath + "/whoops/js/prism.js");
      model.put("javascript", cpath + "/whoops/js/whoops.base.js");

      model.put("frames", frames);
      model.put("cause", cause);
      model.put("causeName", Arrays.asList(cause.getClass().getName().split("\\.")));
      model.put("stacktrace", stacktrace.toString());
      model.put("code", code);
      model.put("title", cause.getClass().getSimpleName() + " - Whoops!");
      model.put("hasFrameTabs", true); // Or false if you only ever show one list
      model.put("activeFramesTab", "application"); // "application" or "all"
      long appFramesCount = frames.stream().filter(Frame::isApplication).count();
      model.put("appFramesCount", appFramesCount);

      List<String> previousMessages = new ArrayList<>();
      var current = cause.getCause();
      while (current != null) {
        previousMessages.add(
            Optional.ofNullable(current.getMessage()).orElse(current.getClass().getName()));
        current = current.getCause();
      }
      model.put("previousMessages", previousMessages);

      // environment
      model.put("env", environment(ctx, code));

      StringWriter writer = new StringWriter();
      engine.getTemplate("layout").evaluate(writer, model);
      return Result.success(writer.toString());
    } catch (Exception x) {
      return Result.failure(x);
    }
  }

  private Map<String, Object> environment(Context ctx, StatusCode statusCode) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("Response", mapOf("code", statusCode));

    map.put(
        "Request",
        mapOf(
            "path", ctx.getRequestPath(),
            "headers", multimap(ctx.header().toMultimap()),
            "path", ctx.pathMap(),
            "query", multimap(ctx.query().toMultimap()),
            "form", multimap(ctx.form().toMultimap()),
            "attributes", ctx.getAttributes()));
    map.put(
        "Session",
        Optional.ofNullable(ctx.sessionOrNull())
            .map(Session::toMap)
            .orElse(Collections.emptyMap()));

    Route route = ctx.getRoute();
    map.put(
        "Route",
        mapOf(
            "method", route.getMethod(),
            "pattern", route.getPattern(),
            "attributes", route.getAttributes(),
            "consumes", route.getConsumes(),
            "produces", route.getProduces()));
    return map;
  }

  static PebbleEngine engine() {
    ClasspathLoader loader = new ClasspathLoader();
    loader.setPrefix("io/jooby/whoops/views");
    loader.setSuffix(".html");
    return new PebbleEngine.Builder()
        .methodAccessValidator(NoOpMethodAccessValidator.builder().build())
        .loader(loader)
        .build();
  }
}
