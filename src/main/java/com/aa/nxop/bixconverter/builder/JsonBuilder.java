package com.aa.nxop.bixconverter.builder;

import com.aa.nxop.bixconverter.mapping.Node;
import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;

/** Builds a JSON tree whose primitives keep their declared types. */
public final class JsonBuilder {

  private static final JsonNodeFactory FACTORY = JsonNodeFactory.withExactBigDecimals(true);

  public ObjectNode build(Node root) {
    ObjectNode out = FACTORY.objectNode();
    fill(out, root, "");
    return out;
  }

  private static void fill(ObjectNode target, Node node, String path) {
    node.fields()
        .forEach(
            (name, child) -> {
              String childPath = path + "/" + name;
              if (child.isArray()) {
                ArrayNode array = target.putArray(name);
                child.items().forEach(item -> array.add(value(item, childPath)));
              } else {
                target.set(name, value(child, childPath));
              }
            });
  }

  private static JsonNode value(Node node, String path) {
    if (!node.attributes().isEmpty()) {
      throw new ConversionException(
          Issue.error(IssueCode.JSON_BUILD_FAILED, "Attributes cannot be expressed in JSON")
              .at(null, path));
    }
    Object scalar = node.scalar();
    if (scalar == null) {
      ObjectNode object = FACTORY.objectNode();
      fill(object, node, path);
      return object;
    }
    if (scalar instanceof Boolean b) {
      return FACTORY.booleanNode(b);
    }
    if (scalar instanceof Long l) {
      return FACTORY.numberNode(l);
    }
    if (scalar instanceof BigDecimal d) {
      return FACTORY.numberNode(d);
    }
    return FACTORY.textNode(String.valueOf(scalar));
  }
}
