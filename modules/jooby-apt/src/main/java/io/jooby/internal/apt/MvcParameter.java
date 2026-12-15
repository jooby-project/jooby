/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package io.jooby.internal.apt;

import static io.jooby.internal.apt.AnnotationSupport.NON_NULL;
import static io.jooby.internal.apt.AnnotationSupport.NULLABLE;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.VariableElement;

public class MvcParameter {
  private final WebRoute route;
  private final VariableElement parameter;
  private final Map<String, AnnotationMirror> annotations;
  private final TypeDefinition type;
  private final boolean requireBeanValidation;

  public MvcParameter(MvcContext context, WebRoute route, VariableElement parameter) {
    this.route = route;
    this.parameter = parameter;
    this.annotations = annotationMap(parameter);
    this.type =
        new TypeDefinition(context.getProcessingEnvironment().getTypeUtils(), parameter.asType());
    this.requireBeanValidation = annotations.get("jakarta.validation.Valid") != null;
  }

  public TypeDefinition getType() {
    return type;
  }

  public String getName() {
    return parameter.getSimpleName().toString();
  }

  public String getMcpName() {
    var annotation = annotations.get("io.jooby.annotation.mcp.McpParam");
    if (annotation != null) {
      var customName =
          io.jooby.internal.apt.AnnotationSupport.findAnnotationValue(annotation, "name"::equals)
              .stream()
              .findFirst()
              .orElse("");

      if (!customName.isEmpty()) {
        return customName;
      }
    }
    // Fallback to the actual Java parameter name
    return getName();
  }

  public String getMcpDescription() {
    var annotation = annotations.get("io.jooby.annotation.mcp.McpParam");
    if (annotation != null) {
      return io.jooby.internal.apt.AnnotationSupport.findAnnotationValue(
              annotation, "description"::equals)
          .stream()
          .findFirst()
          .orElse(null);
    }
    return null;
  }

  public String generateMapping(boolean kt) {
    var strategy =
        annotations.entrySet().stream()
            .flatMap(
                it -> {
                  var found = ParameterGenerator.findByAnnotation(it.getKey());
                  return found == null
                      ? Stream.empty()
                      : Stream.of(Map.entry(found, it.getValue()));
                })
            .findFirst();
    var defaultParameterName = parameter.getSimpleName().toString();
    var parameterName =
        strategy
            .map(it -> it.getKey().parameterName(it.getValue(), defaultParameterName))
            .orElse(defaultParameterName);
    var rawType = type.getRawType();
    var elementType =
        type.getArguments().isEmpty() ? rawType : type.getArguments().get(0).getRawType();
    // keep kotlin.coroutines.Continuation as main type
    var parameterType = elementType.toString();
    return switch (parameterType) {
      /* Type Injection: */
      case "io.jooby.Context" -> CodeBlock.of("ctx");
      case "io.jooby.QueryString" -> {
        if (type.is(Optional.class)) {
          yield CodeBlock.of("java.util.Optional.ofNullable(ctx.query())");
        } else {
          yield CodeBlock.of("ctx.query()");
        }
      }
      case "io.jooby.Formdata" -> CodeBlock.of("ctx.form()");
      case "io.jooby.FlashMap" -> CodeBlock.of("ctx.flash()");
      case "io.jooby.Body" -> CodeBlock.of("ctx.body()");
      case "io.jooby.Session" -> {
        if (type.is(Optional.class)) {
          yield CodeBlock.of("java.util.Optional.ofNullable(ctx.sessionOrNull())");
        } else {
          yield hasAnnotation(NULLABLE)
              ? CodeBlock.of("ctx.sessionOrNull()")
              : CodeBlock.of("ctx.session()");
        }
      }
      case "io.jooby.Route" -> CodeBlock.of("ctx.getRoute()");
      // FileUpload
      case "io.jooby.FileUpload" ->
          switch (rawType.toString()) {
            case "java.util.List" ->
                CodeBlock.of("ctx.files(", CodeBlock.string(parameterName), ")");
            case "java.util.Optional" ->
                CodeBlock.of(
                    "ctx.files(", CodeBlock.string(parameterName), ").stream().findFirst()");
            default -> CodeBlock.of("ctx.file(", CodeBlock.string(parameterName), ")");
          };
      case "java.nio.file.Path" ->
          CodeBlock.of("ctx.file(", CodeBlock.string(parameterName), ").path()");
      default -> {
        // By annotation type;
        if (strategy.isEmpty()) {
          // must be body
          yield ParameterGenerator.BodyParam.toSourceCode(
              kt, route, null, type, parameter, parameterName, isNullable(kt));
        } else {
          var paramGenerator = strategy.get().getKey();
          paramGenerator.verifyType(parameterType, parameterName, route);

          yield paramGenerator.toSourceCode(
              kt, route, strategy.get().getValue(), type, parameter, parameterName, isNullable(kt));
        }
      }
    };
  }

  public boolean isNullable(boolean kt) {
    // Any that ends with `Nullable`
    if (hasAnnotation(NULLABLE)) {
      return true;
    }
    if (hasAnnotation(NON_NULL)) {
      return false;
    }
    if (kt) {
      // TODO: review Optional arguments
      return false;
    }
    return !parameter.asType().getKind().isPrimitive();
  }

  public boolean isMcpUnwrapped() {
    return annotations.containsKey("io.jooby.annotation.mcp.McpUnwrapped");
  }

  public boolean hasMcpParam() {
    return annotations.containsKey("io.jooby.annotation.mcp.McpParam");
  }

  public boolean isExplicitlyNullable() {
    return hasAnnotation(NULLABLE);
  }

  public boolean isMcpArgRequired(boolean kt) {
    var annotation = annotations.get("io.jooby.annotation.mcp.McpParam");
    if (annotation != null) {
      return AnnotationSupport.findAnnotationValue(annotation, "required"::equals)
          .stream()
          .findFirst()
          .map(Boolean::parseBoolean)
          .orElse(!isNullable(kt));
    }
    return !isNullable(kt);
  }

  private boolean hasAnnotation(Predicate<String> predicate) {
    return annotations.keySet().stream().anyMatch(predicate);
  }

  private Map<String, AnnotationMirror> annotationMap(VariableElement parameter) {
    return Stream.of(parameter.getAnnotationMirrors(), parameter.asType().getAnnotationMirrors())
        .filter(Objects::nonNull)
        .flatMap(List::stream)
        .flatMap(
            it ->
                Stream.concat(
                    Stream.of(it),
                    annotationFromAnnotationType(it.getAnnotationType().asElement()).stream()))
        .filter(Objects::nonNull)
        .map(it -> Map.entry(it.getAnnotationType().toString(), it))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (e1, e2) -> e1));
  }

  private List<? extends AnnotationMirror> annotationFromAnnotationType(Element element) {
    return Optional.ofNullable(element.getAnnotationMirrors()).orElse(Collections.emptyList());
  }

  public boolean isRequireBeanValidation() {
    return requireBeanValidation;
  }

  public VariableElement variableElement() {
    return parameter;
  }
}
