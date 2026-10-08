package com.aa.nxop.bixconverter.builder;

import com.aa.nxop.bixconverter.config.MappingProfile;
import com.aa.nxop.bixconverter.config.XmlRoot;
import com.aa.nxop.bixconverter.mapping.Node;
import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Serializes a mapped document as schema-ordered, namespace-qualified, indented XML. */
public final class XmlBuilder {

  private static final String ROOT_PREFIX = "ns";
  private static final String INDENT = "  ";

  private final Map<String, XsdStructure> structures = new ConcurrentHashMap<>();

  public String build(Node root, MappingProfile profile) {
    XsdStructure structure =
        structures.computeIfAbsent(profile.schemaRef(), XsdStructure::load);
    XmlRoot xml = profile.xmlRoot();
    StringBuilder sb = new StringBuilder(1024);
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    String rootTag = ROOT_PREFIX + ":" + xml.name();
    sb.append('<').append(rootTag);
    sb.append(" xmlns=\"").append(escape(xml.commonNamespace())).append('"');
    sb.append(" xmlns:").append(ROOT_PREFIX).append("=\"").append(escape(xml.namespace())).append('"');
    sb.append(">\n");
    emitChildren(sb, root, structure.childrenOfRoot(xml.name()), structure, 1, "");
    sb.append("</").append(rootTag).append(">\n");
    return sb.toString();
  }

  private void emitChildren(
      StringBuilder sb,
      Node node,
      List<XsdStructure.Child> declared,
      XsdStructure structure,
      int depth,
      String path) {
    List<String> names = new ArrayList<>(node.fields().keySet());
    for (String name : names) {
      if (declared.stream().noneMatch(c -> c.name().equals(name))) {
        throw invalidPath(path + "/" + name);
      }
    }
    for (XsdStructure.Child decl : declared) {
      Node child = node.fields().get(decl.name());
      if (child == null) {
        continue;
      }
      String childPath = path + "/" + decl.name();
      if (child.isArray()) {
        for (Node item : child.items()) {
          emitElement(sb, decl, item, structure, depth, childPath);
        }
      } else {
        emitElement(sb, decl, child, structure, depth, childPath);
      }
    }
  }

  private void emitElement(
      StringBuilder sb,
      XsdStructure.Child decl,
      Node node,
      XsdStructure structure,
      int depth,
      String path) {
    String tag = depth == 1 ? ROOT_PREFIX + ":" + decl.name() : decl.name();
    sb.append(INDENT.repeat(depth)).append('<').append(tag);
    node.attributes()
        .forEach((k, v) -> sb.append(' ').append(k).append("=\"").append(escape(text(v))).append('"'));
    if (node.scalar() != null) {
      sb.append('>').append(escape(text(node.scalar()))).append("</").append(tag).append(">\n");
      return;
    }
    if (node.fields().isEmpty()) {
      sb.append("/>\n");
      return;
    }
    sb.append(">\n");
    emitChildren(sb, node, structure.childrenOfType(decl.type()), structure, depth + 1, path);
    sb.append(INDENT.repeat(depth)).append("</").append(tag).append(">\n");
  }

  private static String text(Object value) {
    if (value instanceof BigDecimal decimal) {
      return decimal.toPlainString();
    }
    return String.valueOf(value);
  }

  private static String escape(String value) {
    StringBuilder sb = new StringBuilder(value.length());
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      switch (c) {
        case '&' -> sb.append("&amp;");
        case '<' -> sb.append("&lt;");
        case '>' -> sb.append("&gt;");
        case '"' -> sb.append("&quot;");
        case '\'' -> sb.append("&apos;");
        default -> sb.append(c);
      }
    }
    return sb.toString();
  }

  private static ConversionException invalidPath(String path) {
    return new ConversionException(
        Issue.error(
                IssueCode.MAP_TARGET_PATH_INVALID,
                "Target path is not representable under the selected schema")
            .at(null, path));
  }
}
