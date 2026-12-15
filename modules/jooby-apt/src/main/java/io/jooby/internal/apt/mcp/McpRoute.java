/*
 * Jooby https://jooby.io
 * Apache License Version 2.0 https://jooby.io/LICENSE.txt
 * Copyright 2014 Edgar Espina
 */
package io.jooby.internal.apt.mcp;

import static io.jooby.internal.apt.CodeBlock.clazz;
import static io.jooby.internal.apt.CodeBlock.indent;
import static io.jooby.internal.apt.CodeBlock.of;
import static io.jooby.internal.apt.CodeBlock.semicolon;
import static io.jooby.internal.apt.CodeBlock.statement;
import static io.jooby.internal.apt.CodeBlock.string;
import static io.jooby.internal.apt.CodeBlock.type;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.type.TypeKind;

import io.jooby.internal.apt.AnnotationSupport;
import io.jooby.internal.apt.MvcParameter;
import io.jooby.internal.apt.WebRoute;
import io.jooby.javadoc.JavaDocNode;
import io.jooby.javadoc.MethodDoc;

public class McpRoute extends WebRoute<McpRouter> {
  private static final Set<String> NON_UNWRAPPABLE_TYPES =
      Set.of(
          "io.jooby.Context",
          "io.jooby.StatusCode",
          "io.jooby.mcp.McpOperation",
          "com.fasterxml.jackson.databind.JsonNode",
          "tools.jackson.databind.JsonNode");

  private boolean isMcpTool = false;
  private boolean isMcpPrompt = false;
  private boolean isMcpResource = false;
  private boolean isMcpResourceTemplate = false;
  private boolean isMcpCompletion = false;

  public McpRoute(McpRouter router, ExecutableElement method) {
    super(router, method);
    checkMcpAnnotations();
  }

  private void checkMcpAnnotations() {
    if (AnnotationSupport.findAnnotationByName(this.method, "io.jooby.annotation.mcp.McpTool")
        != null) {
      this.isMcpTool = true;
    }
    if (AnnotationSupport.findAnnotationByName(this.method, "io.jooby.annotation.mcp.McpPrompt")
        != null) {
      this.isMcpPrompt = true;
    }
    if (AnnotationSupport.findAnnotationByName(this.method, "io.jooby.annotation.mcp.McpCompletion")
        != null) {
      this.isMcpCompletion = true;
    }

    var resourceAnno =
        AnnotationSupport.findAnnotationByName(this.method, "io.jooby.annotation.mcp.McpResource");
    if (resourceAnno != null) {
      String uri =
          AnnotationSupport.findAnnotationValue(resourceAnno, "uri"::equals).stream()
              .findFirst()
              .orElse("");
      if (uri.contains("{") && uri.contains("}")) {
        this.isMcpResourceTemplate = true;
      } else {
        this.isMcpResource = true;
      }
    }
  }

  public boolean isMcpTool() {
    return isMcpTool;
  }

  public boolean isMcpPrompt() {
    return isMcpPrompt;
  }

  public boolean isMcpResource() {
    return isMcpResource;
  }

  public boolean isMcpResourceTemplate() {
    return isMcpResourceTemplate;
  }

  public boolean isMcpCompletion() {
    return isMcpCompletion;
  }

  private String extractAnnotationValue(String annotationName, String attribute) {
    var annotation = AnnotationSupport.findAnnotationByName(method, annotationName);
    if (annotation == null) return null;
    return AnnotationSupport.findAnnotationValue(annotation, attribute::equals).stream()
        .findFirst()
        .filter(it -> !it.isEmpty())
        .orElse(null);
  }

  public List<String> generateMcpDefinitionMethod(boolean kt) {
    if (isMcpTool()) {
      return generateToolDefinition(kt);
    } else if (isMcpPrompt()) {
      return generatePromptDefinition(kt);
    } else if (isMcpResource() || isMcpResourceTemplate()) {
      return generateResourceDefinition(kt);
    }
    // unreachable
    return List.of();
  }

  private List<String> generateResourceDefinition(boolean kt) {
    List<String> buffer = new ArrayList<>();
    var method = getMethodDoc(kt);
    var methodSummary = method.map(JavaDocNode::getSummary).orElse(null);
    var methodDescription = method.map(JavaDocNode::getDescription).orElse(null);

    var uri = extractAnnotationValue("io.jooby.annotation.mcp.McpResource", "uri");
    var name =
        Optional.ofNullable(extractAnnotationValue("io.jooby.annotation.mcp.McpResource", "name"))
            .orElse(getMethodName());

    var title =
        Optional.ofNullable(extractAnnotationValue("io.jooby.annotation.mcp.McpResource", "title"))
            .orElse(methodSummary);
    var description =
        Optional.ofNullable(
                extractAnnotationValue("io.jooby.annotation.mcp.McpResource", "description"))
            .orElse(methodDescription);
    var mimeType = extractAnnotationValue("io.jooby.annotation.mcp.McpResource", "mimeType");
    var sizeStr = extractAnnotationValue("io.jooby.annotation.mcp.McpResource", "size");

    // Prepare standard arguments safely
    var titleArg = string(title);
    var descriptionArg = string(description);
    var mimeTypeArg =
        mimeType == null
            ? of(
                "io.jooby.MediaType.byFileExtension(",
                string(uri),
                ", ",
                string("text/plain"),
                ").getValue()")
            : string(mimeType);
    String sizeArg = (sizeStr == null || sizeStr.equals("-1")) ? "null" : sizeStr + "L";

    // --- NESTED ANNOTATION EXTRACTION ---
    String annotationsArg = "null";
    var annotation = parseResourceAnnotation();

    var isTemplate = isMcpResourceTemplate();
    var specType = isTemplate ? "ResourceTemplate" : "Resource";

    if (kt) {
      buffer.add(
          statement(
              indent(4),
              "private fun ",
              getMethodName(),
              specType,
              "Spec(): io.modelcontextprotocol.spec.McpSchema.",
              specType,
              " {"));

      // Build the Kotlin ResourceAnnotations object if present
      if (annotation != null) {
        buffer.add(statement(indent(6), "val audience = ", "listOf(", annotation.audience, ""));
        buffer.add(
            statement(
                indent(6),
                "val annotations = io.modelcontextprotocol.spec.McpSchema.Annotations(audience, ",
                annotation.priority,
                ", ",
                annotation.lastModified,
                ")"));
      }

      if (!isTemplate) {
        buffer.add(
            statement(
                indent(6),
                "return io.modelcontextprotocol.spec.McpSchema.Resource(",
                string(uri),
                ", ",
                string(name),
                ", ",
                titleArg,
                ", ",
                descriptionArg,
                ", ",
                mimeTypeArg,
                ", ",
                sizeArg,
                ", ",
                annotationsArg,
                ", null)"));
      } else {
        buffer.add(
            statement(
                indent(6),
                "return io.modelcontextprotocol.spec.McpSchema.ResourceTemplate(",
                string(uri),
                ", ",
                string(name),
                ", ",
                titleArg,
                ", ",
                descriptionArg,
                ", ",
                mimeTypeArg,
                ", ",
                annotationsArg,
                ", null)"));
      }
      buffer.add(statement(indent(4), "}\n"));

    } else {
      buffer.add(
          statement(
              indent(4),
              "private io.modelcontextprotocol.spec.McpSchema.",
              specType,
              " ",
              getMethodName(),
              specType,
              "Spec() {"));

      // Build the Java ResourceAnnotations object if present
      if (annotation != null) {
        annotationsArg = "annotations";

        buffer.add(
            statement(
                indent(6),
                "var audience = ",
                "java.util.List.of(",
                annotation.audience,
                ")",
                semicolon(kt)));
        buffer.add(
            statement(
                indent(6),
                "var annotations = new"
                    + " io.modelcontextprotocol.spec.McpSchema.Annotations(audience, ",
                annotation.priority,
                "D, ",
                annotation.lastModified,
                ")",
                semicolon(kt)));
      }

      if (!isTemplate) {
        buffer.add(
            statement(
                indent(6),
                "return new io.modelcontextprotocol.spec.McpSchema.Resource(",
                string(uri),
                ", ",
                string(name),
                ", ",
                titleArg,
                ", ",
                descriptionArg,
                ", ",
                mimeTypeArg,
                ", ",
                sizeArg,
                ", ",
                annotationsArg,
                ", null)",
                semicolon(kt)));
      } else {
        buffer.add(
            statement(
                indent(6),
                "return new io.modelcontextprotocol.spec.McpSchema.ResourceTemplate(",
                string(uri),
                ", ",
                string(name),
                ", ",
                titleArg,
                ", ",
                descriptionArg,
                ", ",
                mimeTypeArg,
                ", ",
                annotationsArg,
                ", null)",
                semicolon(kt)));
      }
      buffer.add(statement(indent(4), "}\n"));
    }
    return buffer;
  }

  private List<String> generatePromptDefinition(boolean kt) {
    List<String> buffer = new ArrayList<>();
    var method = getMethodDoc(kt);
    var methodSummary = method.map(JavaDocNode::getSummary).orElse(null);
    var methodDescription = method.map(JavaDocNode::getDescription).orElse(null);

    String promptName =
        Optional.ofNullable(extractAnnotationValue("io.jooby.annotation.mcp.McpPrompt", "name"))
            .orElse(getMethodName());

    String title =
        Optional.ofNullable(extractAnnotationValue("io.jooby.annotation.mcp.McpPrompt", "title"))
            .orElse(methodSummary);
    String description =
        Optional.ofNullable(
                extractAnnotationValue("io.jooby.annotation.mcp.McpPrompt", "description"))
            .orElse(methodDescription);

    if (kt) {
      buffer.add(
          statement(
              indent(4),
              "private fun ",
              getMethodName(),
              "PromptSpec(): io.modelcontextprotocol.spec.McpSchema.Prompt {"));
      buffer.add(
          statement(
              indent(6),
              "val args ="
                  + " mutableListOf<io.modelcontextprotocol.spec.McpSchema.PromptArgument>()"));
    } else {
      buffer.add(
          statement(
              indent(4),
              "private io.modelcontextprotocol.spec.McpSchema.Prompt ",
              getMethodName(),
              "PromptSpec() {"));
      buffer.add(
          statement(
              indent(6),
              "var args = new"
                  + " java.util.ArrayList<io.modelcontextprotocol.spec.McpSchema.PromptArgument>()",
              semicolon(kt)));
    }

    for (var param : getParameters(true)) {
      if (param.isMcpUnwrapped()) {
        validateUnwrappedParameter(param);
      }
      var type = param.getType().getRawType().toString();
      if (type.equals("io.modelcontextprotocol.server.McpSyncServerExchange")
          || type.equals("io.modelcontextprotocol.common.McpTransportContext")
          || type.equals("io.jooby.Context")
          || type.equals("io.jooby.mcp.McpOperation")) continue;

      var mcpName = param.getMcpName();
      var isRequired = param.isMcpArgRequired(kt);

      if (kt) {
        buffer.add(
            statement(
                indent(6),
                "args.add(io.modelcontextprotocol.spec.McpSchema.PromptArgument(",
                string(mcpName),
                ", null, ",
                String.valueOf(isRequired),
                "))"));
      } else {
        buffer.add(
            statement(
                indent(6),
                "args.add(new io.modelcontextprotocol.spec.McpSchema.PromptArgument(",
                string(mcpName),
                ", null, ",
                String.valueOf(isRequired),
                "))",
                semicolon(kt)));
      }
    }

    if (kt) {
      buffer.add(
          statement(
              indent(6),
              "return io.modelcontextprotocol.spec.McpSchema.Prompt(",
              string(promptName),
              ", ",
              string(title),
              ", ",
              string(description),
              ", args)"));
    } else {
      buffer.add(
          statement(
              indent(6),
              "return new io.modelcontextprotocol.spec.McpSchema.Prompt(",
              string(promptName),
              ", ",
              string(title),
              ", ",
              string(description),
              ", args)",
              semicolon(kt)));
    }
    buffer.add(statement(indent(4), "}\n"));
    return buffer;
  }

  private List<String> generateToolDefinition(boolean kt) {
    var buffer = new ArrayList<String>();
    var method = getMethodDoc(kt);
    var methodSummary = method.map(JavaDocNode::getSummary).orElse(null);
    var methodDescription = method.map(JavaDocNode::getDescription).orElse(null);
    var methodSummaryAndDescription = method.map(JavaDocNode::getFullDescription).orElse(null);
    String toolName =
        Optional.ofNullable(extractAnnotationValue("io.jooby.annotation.mcp.McpTool", "name"))
            .orElse(getMethodName());

    // Extract the new title attribute
    String title = extractAnnotationValue("io.jooby.annotation.mcp.McpTool", "title");
    var titleArg = string(Optional.ofNullable(title).orElse(methodSummary));

    String description =
        Optional.ofNullable(
                extractAnnotationValue("io.jooby.annotation.mcp.McpTool", "description"))
            .orElse(methodDescription);

    if (kt) {
      buffer.add(
          statement(
              indent(4),
              "private fun ",
              getMethodName(),
              "ToolSpec(schemaGenerator:"
                  + " com.github.victools.jsonschema.generator.SchemaGenerator):"
                  + " io.modelcontextprotocol.spec.McpSchema.Tool {"));
      buffer.add(statement(indent(6), "val schema = java.util.LinkedHashMap<String, Any>()"));
      buffer.add(statement(indent(6), "schema.put(", string("type"), ", ", string("object"), ")"));
      buffer.add(statement(indent(6), "val props = java.util.LinkedHashMap<String, Any>()"));
      buffer.add(statement(indent(6), "schema.put(", string("properties"), ", props)"));
      buffer.add(statement(indent(6), "val req = java.util.ArrayList<String>()"));
      buffer.add(statement(indent(6), "schema.put(", string("required"), ", req)"));
    } else {
      buffer.add(
          statement(
              indent(4),
              "private io.modelcontextprotocol.spec.McpSchema.Tool ",
              getMethodName(),
              "ToolSpec(com.github.victools.jsonschema.generator.SchemaGenerator"
                  + " schemaGenerator) {"));
      buffer.add(
          statement(
              indent(6),
              "var schema = new java.util.LinkedHashMap<String, Object>()",
              semicolon(kt)));
      buffer.add(
          statement(
              indent(6),
              "schema.put(",
              string("type"),
              ", ",
              string("object"),
              ")",
              semicolon(kt)));
      buffer.add(
          statement(
              indent(6),
              "var props = new java.util.LinkedHashMap<String, Object>()",
              semicolon(kt)));
      buffer.add(
          statement(indent(6), "schema.put(", string("properties"), ", props)", semicolon(kt)));
      buffer.add(
          statement(indent(6), "var req = new java.util.ArrayList<String>()", semicolon(kt)));
      buffer.add(statement(indent(6), "schema.put(", string("required"), ", req)", semicolon(kt)));
    }

    // --- PARAMETER SCHEMA GENERATION ---
    boolean hasUnwrapped = getParameters(true).stream().anyMatch(MvcParameter::isMcpUnwrapped);
    for (var param : getParameters(true)) {
      if (param.isMcpUnwrapped()) {
        validateUnwrappedParameter(param);
        var type = param.getType().getRawType().toString();
        var javaName = param.getName();
        var fieldName = getMethodName() + "_" + javaName + "Keys";
        if (kt) {
          buffer.add(
              statement(
                  indent(6),
                  "val schema_",
                  javaName,
                  " = schemaGenerator.generateSchema(",
                  type,
                  "::class.java)"));
          buffer.add(
              statement(
                  indent(6),
                  "this.",
                  fieldName,
                  " = io.jooby.mcp.McpSupport.unwrapSchema(this.json, schema_",
                  javaName,
                  ", schema, props, req)"));
        } else {
          buffer.add(
              statement(
                  indent(6),
                  "var schema_",
                  javaName,
                  " = schemaGenerator.generateSchema(",
                  type,
                  ".class)",
                  semicolon(kt)));
          buffer.add(
              statement(
                  indent(6),
                  "this.",
                  fieldName,
                  " = io.jooby.mcp.McpSupport.unwrapSchema(this.json, schema_",
                  javaName,
                  ", schema, props, req)",
                  semicolon(kt)));
        }
        continue;
      }

      var type = param.getType().getRawType().toString();
      if (type.equals("io.modelcontextprotocol.server.McpSyncServerExchange")
          || type.equals("io.modelcontextprotocol.common.McpTransportContext")
          || type.equals("io.jooby.Context")
          || type.equals("io.jooby.mcp.McpOperation")) continue;

      var mcpName = param.getMcpName();
      var paramDescription = param.getMcpDescription();
      if (paramDescription == null) {
        paramDescription = method.map(it -> it.getParameterDoc(param.getName())).orElse("");
      }
      var schemaArguments =
          param.getType().getArguments().stream()
              .map(it -> type(kt, it.getRawType().toString()) + clazz(kt))
              .collect(java.util.stream.Collectors.joining(", "));

      if (kt) {
        buffer.add(
            statement(
                indent(6),
                "val schema_",
                mcpName,
                " = schemaGenerator.generateSchema(",
                type,
                "::class.java)"));
        if (param.getType().isParameterizedType()) {
          buffer.set(
              buffer.size() - 1,
              statement(
                  indent(6),
                  "val schema_",
                  mcpName,
                  " = schemaGenerator.generateSchema(",
                  type,
                  "::class.java, ",
                  schemaArguments,
                  ")"));
        }

        if (!paramDescription.isEmpty()) {
          buffer.add(
              statement(
                  indent(6),
                  "schema_",
                  mcpName,
                  ".put(",
                  string("description"),
                  ", ",
                  string(paramDescription),
                  ")"));
        }

        if (hasUnwrapped) {
          buffer.add(
              statement(
                  indent(6),
                  "if (props.containsKey(",
                  string(mcpName),
                  ")) throw IllegalArgumentException(",
                  string("Duplicate MCP tool property: " + mcpName),
                  ")"));
        }
        buffer.add(statement(indent(6), "props.put(", string(mcpName), ", schema_", mcpName, ")"));

        if (param.isMcpArgRequired(kt)) {
          buffer.add(statement(indent(6), "req.add(", string(mcpName), ")"));
        }
      } else {
        buffer.add(
            statement(
                indent(6),
                "var schema_",
                mcpName,
                " = schemaGenerator.generateSchema(",
                type,
                ".class)",
                semicolon(kt)));
        if (param.getType().isParameterizedType()) {
          buffer.set(
              buffer.size() - 1,
              statement(
                  indent(6),
                  "var schema_",
                  mcpName,
                  " = schemaGenerator.generateSchema(",
                  type,
                  ".class, ",
                  schemaArguments,
                  ")",
                  semicolon(kt)));
        }

        if (!paramDescription.isEmpty()) {
          buffer.add(
              statement(
                  indent(6),
                  "schema_",
                  mcpName,
                  ".put(",
                  string("description"),
                  ", ",
                  string(paramDescription),
                  ")",
                  semicolon(kt)));
        }

        if (hasUnwrapped) {
          buffer.add(
              statement(
                  indent(6),
                  "if (props.containsKey(",
                  string(mcpName),
                  ")) throw new IllegalArgumentException(",
                  string("Duplicate MCP tool property: " + mcpName),
                  ")",
                  semicolon(kt)));
        }
        buffer.add(
            statement(
                indent(6),
                "props.put(",
                string(mcpName),
                ", schema_",
                mcpName,
                ")",
                semicolon(kt)));

        if (param.isMcpArgRequired(kt)) {
          buffer.add(statement(indent(6), "req.add(", string(mcpName), ")", semicolon(kt)));
        }
      }
    }

    // --- OUTPUT SCHEMA GENERATION (RUNTIME AWARE) ---
    var outMeta = parseOutputSchemaMeta();
    boolean isEligible = hasOutputSchema();

    String outputSchemaArg = "null";

    if (outMeta.isOff() || (!isEligible && outMeta.type() == null)) {
      // Do nothing, outputSchemaArg remains "null"
    } else {
      outputSchemaArg = getMethodName() + "OutputSchema";
      String targetTypeStr =
          outMeta.type() != null ? outMeta.type() : getReturnType().getRawType().toString();

      if (kt) {
        buffer.add(
            statement(
                indent(6),
                "var ",
                outputSchemaArg,
                ": kotlin.collections.Map<String, Any>? = null"));
      } else {
        buffer.add(
            statement(
                indent(6),
                "java.util.Map<String, Object> ",
                outputSchemaArg,
                " = null",
                semicolon(kt)));
      }

      boolean needsRuntimeCheck = (outMeta.type() == null);
      String ind = indent(6);

      if (needsRuntimeCheck) {
        buffer.add(statement(indent(6), "if (this.generateOutputSchema) {"));
        ind = indent(8);
      }

      if (kt) {
        buffer.add(
            statement(
                ind,
                "val ",
                outputSchemaArg,
                "Node = schemaGenerator.generateSchema(",
                targetTypeStr,
                "::class.java)"));
        buffer.add(
            statement(
                ind,
                "val ",
                outputSchemaArg,
                "Map = this.json.convertValue(",
                outputSchemaArg,
                "Node, java.util.Map::class.java) as kotlin.collections.Map<String, Any>"));
      } else {
        buffer.add(
            statement(
                ind,
                "var ",
                outputSchemaArg,
                "Node = schemaGenerator.generateSchema(",
                targetTypeStr,
                ".class)",
                semicolon(kt)));
        buffer.add(
            statement(
                ind,
                "var ",
                outputSchemaArg,
                "Map = this.json.convertValue(",
                outputSchemaArg,
                "Node, java.util.Map.class)",
                semicolon(kt)));
      }

      // Handle ArrayOf and MapOf Schema Wrapping
      if (outMeta.schemaType() == SchemaType.ARRAY) {
        if (kt) {
          buffer.add(
              statement(
                  ind,
                  "val ",
                  outputSchemaArg,
                  "Wrapped = java.util.LinkedHashMap<String, Any>()"));
          buffer.add(statement(ind, outputSchemaArg, "Wrapped.put(\"type\", \"array\")"));
          buffer.add(
              statement(ind, outputSchemaArg, "Wrapped.put(\"items\", ", outputSchemaArg, "Map)"));
          buffer.add(statement(ind, outputSchemaArg, " = ", outputSchemaArg, "Wrapped"));
        } else {
          buffer.add(
              statement(
                  ind,
                  "var ",
                  outputSchemaArg,
                  "Wrapped = new java.util.LinkedHashMap<String, Object>()",
                  semicolon(kt)));
          buffer.add(
              statement(ind, outputSchemaArg, "Wrapped.put(\"type\", \"array\")", semicolon(kt)));
          buffer.add(
              statement(
                  ind,
                  outputSchemaArg,
                  "Wrapped.put(\"items\", ",
                  outputSchemaArg,
                  "Map)",
                  semicolon(kt)));
          buffer.add(
              statement(ind, outputSchemaArg, " = ", outputSchemaArg, "Wrapped", semicolon(kt)));
        }
      } else if (outMeta.schemaType() == SchemaType.MAP) {
        if (kt) {
          buffer.add(
              statement(
                  ind,
                  "val ",
                  outputSchemaArg,
                  "Wrapped = java.util.LinkedHashMap<String, Any>()"));
          buffer.add(statement(ind, outputSchemaArg, "Wrapped.put(\"type\", \"object\")"));
          buffer.add(
              statement(
                  ind,
                  outputSchemaArg,
                  "Wrapped.put(\"additionalProperties\", ",
                  outputSchemaArg,
                  "Map)"));
          buffer.add(statement(ind, outputSchemaArg, " = ", outputSchemaArg, "Wrapped"));
        } else {
          buffer.add(
              statement(
                  ind,
                  "var ",
                  outputSchemaArg,
                  "Wrapped = new java.util.LinkedHashMap<String, Object>()",
                  semicolon(kt)));
          buffer.add(
              statement(ind, outputSchemaArg, "Wrapped.put(\"type\", \"object\")", semicolon(kt)));
          buffer.add(
              statement(
                  ind,
                  outputSchemaArg,
                  "Wrapped.put(\"additionalProperties\", ",
                  outputSchemaArg,
                  "Map)",
                  semicolon(kt)));
          buffer.add(
              statement(ind, outputSchemaArg, " = ", outputSchemaArg, "Wrapped", semicolon(kt)));
        }
      } else {
        buffer.add(statement(ind, outputSchemaArg, " = ", outputSchemaArg, "Map", semicolon(kt)));
      }

      if (needsRuntimeCheck) {
        buffer.add(statement(indent(6), "}"));
      }
    }

    // --- NESTED ANNOTATION EXTRACTION ---
    String annotationsArg = "null";
    var toolAnnotation = parseToolAnnotation();

    if (kt) {
      if (toolAnnotation != null) {
        annotationsArg = "annotations";
        buffer.add(
            statement(
                indent(6),
                "val annotations = io.modelcontextprotocol.spec.McpSchema.ToolAnnotations(",
                methodSummaryAndDescription.isEmpty()
                    ? "null"
                    : string(methodSummaryAndDescription),
                ", ",
                toolAnnotation.readOnlyHint(),
                ", ",
                toolAnnotation.destructiveHint(),
                ", ",
                toolAnnotation.idempotentHint(),
                ", ",
                toolAnnotation.openWorldHint(),
                ", null)"));
      }

      buffer.add(
          statement(
              indent(6),
              "return io.modelcontextprotocol.spec.McpSchema.Tool.builder(",
              string(toolName),
              ", this.json.convertValue(schema, java.util.Map::class.java) as"
                  + " kotlin.collections.Map<String, Any>)",
              ".title(",
              titleArg,
              ")",
              ".description(",
              string(description),
              ")",
              ".outputSchema(",
              outputSchemaArg,
              ")",
              ".annotations(",
              annotationsArg,
              ")",
              ".build()"));

    } else {
      if (toolAnnotation != null) {
        annotationsArg = "annotations";
        buffer.add(
            statement(
                indent(6),
                "var annotations = new io.modelcontextprotocol.spec.McpSchema.ToolAnnotations(",
                methodSummaryAndDescription.isEmpty()
                    ? "null"
                    : string(methodSummaryAndDescription),
                ", ",
                toolAnnotation.readOnlyHint(),
                ", ",
                toolAnnotation.destructiveHint(),
                ", ",
                toolAnnotation.idempotentHint(),
                ", ",
                toolAnnotation.openWorldHint(),
                ", null)",
                semicolon(kt)));
      }

      buffer.add(
          statement(
              indent(6),
              "return io.modelcontextprotocol.spec.McpSchema.Tool.builder(",
              string(toolName),
              ", this.json.convertValue(schema, java.util.Map.class))",
              ".title(",
              titleArg,
              ")",
              ".description(",
              string(description),
              ")",
              ".outputSchema(",
              outputSchemaArg,
              ")",
              ".annotations(",
              annotationsArg,
              ")",
              ".build()",
              semicolon(kt)));
    }
    buffer.add(statement(indent(4), "}\n"));
    return buffer;
  }

  private Optional<MethodDoc> getMethodDoc(boolean kt) {
    return router.getMethodDoc(getMethodName(), getRawParameterTypes(false, kt, true));
  }

  public List<String> generateMcpHandlerMethod(boolean kt) {
    String reqType = "";
    String resType = "";
    String toMethod = "";

    if (isMcpTool()) {
      reqType = "CallToolRequest";
      resType = "CallToolResult";
      toMethod = "toCallToolResult";
    } else if (isMcpPrompt()) {
      reqType = "GetPromptRequest";
      resType = "GetPromptResult";
      toMethod = "toPromptResult";
    } else if (isMcpResource() || isMcpResourceTemplate()) {
      reqType = "ReadResourceRequest";
      resType = "ReadResourceResult";
      toMethod = "toResourceResult";
    } else {
      return List.of();
    }

    List<String> buffer = new ArrayList<>();
    String handlerName = getMethodName();

    if (kt) {
      buffer.add(
          statement(
              indent(4),
              "private fun ",
              handlerName,
              "(exchange: io.modelcontextprotocol.server.McpSyncServerExchange?, transportContext:"
                  + " io.modelcontextprotocol.common.McpTransportContext, operation:"
                  + " io.jooby.mcp.McpOperation): io.modelcontextprotocol.spec.McpSchema.",
              resType,
              " {"));

      buffer.add(
          statement(indent(6), "val ctx = transportContext.get(\"CTX\") as io.jooby.Context"));
      buffer.add(
          statement(
              indent(6),
              "val req_ = operation.request(io.modelcontextprotocol.spec.McpSchema.",
              reqType,
              "::class.java)"));
    } else {
      buffer.add(
          statement(
              indent(4),
              "private io.modelcontextprotocol.spec.McpSchema.",
              resType,
              " ",
              handlerName,
              "(io.modelcontextprotocol.server.McpSyncServerExchange exchange,"
                  + " io.modelcontextprotocol.common.McpTransportContext transportContext,"
                  + " io.jooby.mcp.McpOperation operation) {"));

      buffer.add(
          statement(
              indent(6),
              "var ctx = (io.jooby.Context) transportContext.get(\"CTX\")",
              semicolon(kt)));
      buffer.add(
          statement(
              indent(6),
              "var req_ = operation.request(io.modelcontextprotocol.spec.McpSchema.",
              reqType,
              ".class)",
              semicolon(kt)));
    }

    if (isMcpTool() || isMcpPrompt()) {
      if (kt) {
        buffer.add(statement(indent(6), "val args = operation.arguments()"));
      } else {
        buffer.add(statement(indent(6), "var args = operation.arguments()", semicolon(kt)));
      }
    } else if (isMcpResource() || isMcpResourceTemplate()) {
      String uriTemplate = extractAnnotationValue("io.jooby.annotation.mcp.McpResource", "uri");
      boolean isTemplate = isMcpResourceTemplate();

      if (isTemplate) {
        if (kt) {
          buffer.add(statement(indent(6), "val uri = req_.uri()"));
          buffer.add(
              statement(
                  indent(6),
                  "val manager = io.modelcontextprotocol.util.DefaultMcpUriTemplateManager(",
                  string(uriTemplate),
                  ")"));
          buffer.add(statement(indent(6), "val args = mutableMapOf<String, Any>()"));
          buffer.add(statement(indent(6), "args.putAll(manager.extractVariableValues(uri))"));
        } else {
          buffer.add(statement(indent(6), "var uri = req_.uri()", semicolon(kt)));
          buffer.add(
              statement(
                  indent(6),
                  "var manager = new io.modelcontextprotocol.util.DefaultMcpUriTemplateManager(",
                  string(uriTemplate),
                  ")",
                  semicolon(kt)));
          buffer.add(
              statement(
                  indent(6), "var args = new java.util.HashMap<String, Object>()", semicolon(kt)));
          buffer.add(
              statement(
                  indent(6), "args.putAll(manager.extractVariableValues(uri))", semicolon(kt)));
        }
      } else {
        if (kt) {
          buffer.add(statement(indent(6), "val args = emptyMap<String, Any>()"));
        } else {
          buffer.add(
              statement(
                  indent(6),
                  "var args = java.util.Collections.<String, Object>emptyMap()",
                  semicolon(kt)));
        }
      }
    }

    buffer.add(
        statement(indent(6), kt ? "val " : "var ", "c = this.factory.apply(ctx)", semicolon(kt)));

    List<String> javaParamNames = new ArrayList<>();
    for (var param : getParameters(true)) {
      var javaName = param.getName();
      var mcpName = param.getMcpName();
      var type = param.getType().getRawType().toString();
      var isNullable = !param.isMcpArgRequired(kt);
      javaParamNames.add(javaName);

      if (param.isMcpUnwrapped()) {
        validateUnwrappedParameter(param);
        var fieldName = getMethodName() + "_" + javaName + "Keys";
        var convertMethod =
            param.isExplicitlyNullable() ? "convertUnwrappedOrNull" : "convertUnwrapped";
        if (kt) {
          buffer.add(
              statement(
                  indent(6),
                  "val ",
                  javaName,
                  " = io.jooby.mcp.McpSupport.",
                  convertMethod,
                  "(this.json, args, this.",
                  fieldName,
                  ", ",
                  type,
                  "::class.java)"));
        } else {
          buffer.add(
              statement(
                  indent(6),
                  "var ",
                  javaName,
                  " = io.jooby.mcp.McpSupport.",
                  convertMethod,
                  "(this.json, args, this.",
                  fieldName,
                  ", ",
                  type,
                  ".class)",
                  semicolon(kt)));
        }
        continue;
      }

      if (type.equals("io.jooby.Context")
          || type.equals("io.modelcontextprotocol.server.McpSyncServerExchange")
          || type.equals("io.modelcontextprotocol.common.McpTransportContext")) {
        continue;
      } else if (type.equals("io.modelcontextprotocol.spec.McpSchema." + reqType)) {
        buffer.add(statement(indent(6), kt ? "val " : "var ", javaName, " = req_", semicolon(kt)));
        continue;
      } else if (type.equals("io.jooby.mcp.McpOperation")) {
        buffer.add(
            statement(indent(6), kt ? "val " : "var ", javaName, " = operation", semicolon(kt)));
        continue;
      }

      if (kt) {
        buffer.add(
            statement(indent(6), "val raw_", javaName, " = args.get(", string(mcpName), ")"));

        if (!isNullable) {
          buffer.add(
              statement(
                  indent(6),
                  "if (raw_",
                  javaName,
                  " == null) throw IllegalArgumentException(",
                  string("Missing req param: " + mcpName),
                  ")"));
        }

        boolean isNumber = isNumber(type);

        if (isNumber) {
          String ktType = "Int";
          if (type.contains("Double") || type.equals("double")) ktType = "Double";
          else if (type.contains("Long") || type.equals("long")) ktType = "Long";
          else if (type.contains("Float") || type.equals("float")) ktType = "Float";
          else if (type.contains("Short") || type.equals("short")) ktType = "Short";
          else if (type.contains("Byte") || type.equals("byte")) ktType = "Byte";

          if (isNullable) {
            buffer.add(
                statement(
                    indent(6),
                    "val ",
                    javaName,
                    " = (raw_",
                    javaName,
                    " as? Number)?.to",
                    ktType,
                    "()"));
          } else {
            buffer.add(
                statement(
                    indent(6),
                    "val ",
                    javaName,
                    " = (raw_",
                    javaName,
                    " as Number).to",
                    ktType,
                    "()"));
          }
        } else if (type.equals("java.lang.String") || type.equals("String")) {
          buffer.add(
              statement(
                  indent(6),
                  "val ",
                  javaName,
                  " = raw_",
                  javaName,
                  isNullable ? "?.toString()" : ".toString()"));
        } else if (type.equals("boolean") || type.equals("java.lang.Boolean")) {
          buffer.add(
              statement(
                  indent(6),
                  "val ",
                  javaName,
                  " = raw_",
                  javaName,
                  " as Boolean",
                  isNullable ? "?" : ""));
        } else {
          var parameterizedType =
              param.getType().isParameterizedType()
                  ? type + param.getType().getArgumentsString(kt, true, java.util.Set.of()).trim()
                  : type;
          if (param.getType().isParameterizedType()) {
            buffer.add(
                statement(
                    indent(6),
                    "val ",
                    javaName,
                    " = if (raw_",
                    javaName,
                    " == null) null else this.json.convertValue(raw_",
                    javaName,
                    ", object : io.modelcontextprotocol.json.TypeRef<",
                    parameterizedType,
                    ">() {})"));
          } else {
            buffer.add(
                statement(
                    indent(6),
                    "val ",
                    javaName,
                    " = if (raw_",
                    javaName,
                    " == null) null else (raw_",
                    javaName,
                    " as? ",
                    type,
                    " ?: this.json.convertValue(raw_",
                    javaName,
                    ", ",
                    type,
                    "::class.java))"));
          }
        }

      } else {
        buffer.add(
            statement(
                indent(6),
                "var raw_",
                javaName,
                " = args.get(",
                string(mcpName),
                ")",
                semicolon(kt)));

        if (!isNullable) {
          buffer.add(
              statement(
                  indent(6),
                  "if (raw_",
                  javaName,
                  " == null) throw new IllegalArgumentException(",
                  string("Missing req param: " + mcpName),
                  ")",
                  semicolon(kt)));
        }

        boolean isNumber = isNumber(type);

        if (isNumber) {
          String primitiveName =
              switch (type) {
                case "double", "java.lang.Double" -> "double";
                case "long", "java.lang.Long" -> "long";
                case "float", "java.lang.Float" -> "float";
                case "short", "java.lang.Short" -> "short";
                case "byte", "java.lang.Byte" -> "byte";
                default -> "int";
              };

          buffer.add(
              statement(
                  indent(6),
                  "var ",
                  javaName,
                  " = ",
                  isNullable ? "(raw_" + javaName + " == null) ? null : " : "",
                  "((Number) raw_",
                  javaName,
                  ").",
                  primitiveName,
                  "Value()",
                  semicolon(kt)));

        } else if (type.equals("java.lang.String") || type.equals("String")) {
          buffer.add(
              statement(
                  indent(6),
                  "var ",
                  javaName,
                  " = raw_",
                  javaName,
                  " != null ? raw_",
                  javaName,
                  ".toString() : null",
                  semicolon(kt)));
        } else if (type.equals("boolean") || type.equals("java.lang.Boolean")) {
          buffer.add(
              statement(indent(6), "var ", javaName, " = (Boolean) raw_", javaName, semicolon(kt)));
        } else {
          if (param.getType().isParameterizedType()) {
            var parameterizedType =
                type + param.getType().getArgumentsString(kt, false, java.util.Set.of()).trim();
            buffer.add(
                statement(
                    indent(6),
                    "var ",
                    javaName,
                    " = raw_",
                    javaName,
                    " == null ? null : this.json.convertValue(raw_",
                    javaName,
                    ", new io.modelcontextprotocol.json.TypeRef<",
                    parameterizedType,
                    ">() {})",
                    semicolon(kt)));
          } else {
            buffer.add(
                statement(
                    indent(6),
                    "var ",
                    javaName,
                    " = raw_",
                    javaName,
                    " == null || raw_",
                    javaName,
                    " instanceof ",
                    type,
                    " ? (",
                    type,
                    ") raw_",
                    javaName,
                    " : this.json.convertValue(raw_",
                    javaName,
                    ", ",
                    type,
                    ".class)",
                    semicolon(kt)));
          }
        }
      }
    }

    var methodCall = "c." + getMethodName() + "(" + String.join(", ", javaParamNames) + ")";

    String toMethodPrefix = (isMcpResource() || isMcpResourceTemplate()) ? "req_.uri(), " : "";

    // Resolve output schema flag for Handler runtime behavior
    String toMethodSuffix = "";
    if (isMcpTool()) {
      var outMeta = parseOutputSchemaMeta();
      boolean isEligible = hasOutputSchema();

      if (outMeta.isOff() || (!isEligible && outMeta.type() == null)) {
        toMethodSuffix = ", false";
      } else if (outMeta.type() != null) {
        toMethodSuffix = ", true";
      } else {
        toMethodSuffix = ", this.generateOutputSchema";
      }
    }

    if (getReturnType().isVoid()) {
      buffer.add(statement(indent(6), methodCall, semicolon(kt)));
      if (kt) {
        buffer.add(
            statement(
                indent(6),
                "return io.jooby.mcp.McpResult(this.json).",
                toMethod,
                "(",
                toMethodPrefix,
                "null",
                toMethodSuffix,
                ")"));
      } else {
        buffer.add(
            statement(
                indent(6),
                "return new io.jooby.mcp.McpResult(this.json).",
                toMethod,
                "(",
                toMethodPrefix,
                "null",
                toMethodSuffix,
                ")",
                semicolon(kt)));
      }
    } else {
      if (kt) {
        buffer.add(statement(indent(6), "val result = ", methodCall));
        buffer.add(
            statement(
                indent(6),
                "return io.jooby.mcp.McpResult(this.json).",
                toMethod,
                "(",
                toMethodPrefix,
                "result",
                toMethodSuffix,
                ")"));
      } else {
        buffer.add(statement(indent(6), "var result = ", methodCall, semicolon(kt)));
        buffer.add(
            statement(
                indent(6),
                "return new io.jooby.mcp.McpResult(this.json).",
                toMethod,
                "(",
                toMethodPrefix,
                "result",
                toMethodSuffix,
                ")",
                semicolon(kt)));
      }
    }
    buffer.add(statement(indent(4), "}", System.lineSeparator()));

    return buffer;
  }

  void validateUnwrappedParameter(MvcParameter param) {
    if (!isMcpTool()) {
      throw new IllegalArgumentException(
          "@McpUnwrapped is only supported on @McpTool parameters: "
              + router.getTargetType().getQualifiedName()
              + "."
              + getMethodName()
              + "("
              + param.getName()
              + ")");
    }
    if (param.hasMcpParam()) {
      throw new IllegalArgumentException(
          "@McpUnwrapped cannot be combined with @McpParam: "
              + router.getTargetType().getQualifiedName()
              + "."
              + getMethodName()
              + "("
              + param.getName()
              + ")");
    }
    var typeDef = param.getType();
    var rawType = typeDef.getRawType().toString();
    var typeElement =
        context.getProcessingEnvironment().getTypeUtils().asElement(typeDef.getRawType());
    if (typeDef.isPrimitive()
        || typeDef.isParameterizedType()
        || typeDef.getType().getKind() == TypeKind.ARRAY
        || typeDef.getType().getKind() == TypeKind.TYPEVAR
        || (typeElement != null
            && (typeElement.getKind() == ElementKind.ENUM
                || typeElement.getKind() == ElementKind.ANNOTATION_TYPE))
        || rawType.startsWith("java.")
        || rawType.startsWith("io.modelcontextprotocol.")
        || NON_UNWRAPPABLE_TYPES.contains(rawType)) {
      throw new IllegalArgumentException(
          "@McpUnwrapped can only be applied to a non-generic POJO or record type, found '"
              + typeDef
              + "' on "
              + router.getTargetType().getQualifiedName()
              + "."
              + getMethodName()
              + "("
              + param.getName()
              + ")");
    }
  }

  private static boolean isNumber(String type) {
    return type.equals("int")
        || type.equals("java.lang.Integer")
        || type.equals("double")
        || type.equals("java.lang.Double")
        || type.equals("long")
        || type.equals("java.lang.Long")
        || type.equals("float")
        || type.equals("java.lang.Float")
        || type.equals("short")
        || type.equals("java.lang.Short")
        || type.equals("byte")
        || type.equals("java.lang.Byte");
  }

  private boolean hasOutputSchema() {
    var returnTypeStr = getReturnType().getRawType().toString();
    var isPrimitive =
        returnTypeStr.equals("int")
            || returnTypeStr.equals("long")
            || returnTypeStr.equals("double")
            || returnTypeStr.equals("float")
            || returnTypeStr.equals("boolean")
            || returnTypeStr.equals("byte")
            || returnTypeStr.equals("short")
            || returnTypeStr.equals("char");
    var isLangClass = returnTypeStr.startsWith("java.lang.");
    var isMcpClass = returnTypeStr.startsWith("io.modelcontextprotocol.spec.McpSchema");

    return !getReturnType().isVoid()
        && !getReturnType().is("io.jooby.StatusCode")
        && !isPrimitive
        && !isLangClass
        && !isMcpClass;
  }

  private String extractClassValue(String annotationName) {
    var annotation = AnnotationSupport.findAnnotationByName(method, annotationName);
    if (annotation == null) return null;
    var val =
        AnnotationSupport.findAnnotationValue(annotation, "value"::equals).stream()
            .findFirst()
            .orElse(null);
    if (val != null && val.endsWith(".class")) {
      return val.substring(0, val.length() - 6);
    }
    return val;
  }

  private OutputSchemaMeta parseOutputSchemaMeta() {
    if (AnnotationSupport.findAnnotationByName(
            method, "io.jooby.annotation.mcp.McpOutputSchema.Off")
        != null) {
      return new OutputSchemaMeta(true, null, SchemaType.NONE);
    }

    String fromType = extractClassValue("io.jooby.annotation.mcp.McpOutputSchema.From");
    if (fromType != null) return new OutputSchemaMeta(false, fromType, SchemaType.FROM);

    String arrayType = extractClassValue("io.jooby.annotation.mcp.McpOutputSchema.ArrayOf");
    if (arrayType != null) return new OutputSchemaMeta(false, arrayType, SchemaType.ARRAY);

    String mapType = extractClassValue("io.jooby.annotation.mcp.McpOutputSchema.MapOf");
    if (mapType != null) return new OutputSchemaMeta(false, mapType, SchemaType.MAP);

    return new OutputSchemaMeta(false, null, SchemaType.NONE);
  }

  private McpAnnotation parseResourceAnnotation() {
    String rawAnnotations =
        extractAnnotationValue("io.jooby.annotation.mcp.McpResource", "annotations");

    boolean hasAnnotations = rawAnnotations != null && rawAnnotations.contains("priority=");

    if (!hasAnnotations) {
      return null;
    }

    var audienceList = new ArrayList<String>();
    var annotationMap =
        Map.of(
            "USER",
            "io.modelcontextprotocol.spec.McpSchema.Role.USER",
            "ASSISTANT",
            "io.modelcontextprotocol.spec.McpSchema.Role.ASSISTANT");
    for (var entry : annotationMap.entrySet()) {
      if (rawAnnotations.contains(entry.getKey())) {
        audienceList.add(entry.getValue());
      }
    }
    if (audienceList.isEmpty()) {
      audienceList.add(annotationMap.get("USER"));
    }
    var priority = rawAnnotations.replaceAll(".*priority=([0-9.]+).*", "$1");
    var lastMod =
        rawAnnotations.contains("lastModified=")
            ? string(rawAnnotations.replaceAll(".*lastModified=\"([^\"]+)\".*", "$1"))
            : "null";

    return new McpAnnotation(String.join(", ", audienceList), lastMod.toString(), priority);
  }

  private McpToolAnnotation parseToolAnnotation() {
    String rawAnnotations =
        extractAnnotationValue("io.jooby.annotation.mcp.McpTool", "annotations");

    if (rawAnnotations == null || rawAnnotations.isEmpty()) {
      return null;
    }

    // Default values matching the @McpAnnotations interface
    String readOnlyHint = "false";
    String destructiveHint = "true";
    String idempotentHint = "false";
    String openWorldHint = "true";

    if (rawAnnotations.contains("readOnlyHint=")) {
      readOnlyHint = rawAnnotations.replaceAll(".*readOnlyHint=(true|false).*", "$1");
    }
    if (rawAnnotations.contains("destructiveHint=")) {
      destructiveHint = rawAnnotations.replaceAll(".*destructiveHint=(true|false).*", "$1");
    }
    if (rawAnnotations.contains("idempotentHint=")) {
      idempotentHint = rawAnnotations.replaceAll(".*idempotentHint=(true|false).*", "$1");
    }
    if (rawAnnotations.contains("openWorldHint=")) {
      openWorldHint = rawAnnotations.replaceAll(".*openWorldHint=(true|false).*", "$1");
    }

    return new McpToolAnnotation(readOnlyHint, destructiveHint, idempotentHint, openWorldHint);
  }

  private record McpToolAnnotation(
      String readOnlyHint, String destructiveHint, String idempotentHint, String openWorldHint) {}

  private record McpAnnotation(String audience, String lastModified, String priority) {}

  private enum SchemaType {
    NONE,
    FROM,
    ARRAY,
    MAP
  }

  private record OutputSchemaMeta(boolean isOff, String type, SchemaType schemaType) {}
}
