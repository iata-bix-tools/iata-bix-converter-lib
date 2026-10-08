package com.aa.nxop.bixconverter.builder;

import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.aa.nxop.bixconverter.validation.SchemaResources;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

/** Child-element order of the bundled XSDs, used to emit schema-ordered XML. */
final class XsdStructure {

  record Child(String name, String type) {}

  private static final String XS = XMLConstants.W3C_XML_SCHEMA_NS_URI;

  private final Map<String, List<Child>> typeChildren = new HashMap<>();
  private final Map<String, List<Child>> rootChildren = new HashMap<>();

  static XsdStructure load(String schemaRef) {
    XsdStructure structure = new XsdStructure();
    structure.read(
        SchemaResources.directoryOf(schemaRef),
        schemaRef.substring(schemaRef.lastIndexOf('/') + 1),
        new HashSet<>());
    return structure;
  }

  List<Child> childrenOfRoot(String rootName) {
    return rootChildren.getOrDefault(rootName, List.of());
  }

  List<Child> childrenOfType(String typeName) {
    return typeChildren.getOrDefault(typeName, List.of());
  }

  private void read(String directory, String file, Set<String> visited) {
    if (file.startsWith("xmldsig") || !visited.add(file)) {
      return;
    }
    Document doc = parse(SchemaResources.read(directory + file));
    for (Node n = doc.getDocumentElement().getFirstChild(); n != null; n = n.getNextSibling()) {
      if (!(n instanceof Element e) || !XS.equals(e.getNamespaceURI())) {
        continue;
      }
      switch (e.getLocalName()) {
        case "import" -> {
          String location = e.getAttribute("schemaLocation");
          if (!location.isEmpty()) {
            read(directory, location.substring(location.lastIndexOf('/') + 1), visited);
          }
        }
        case "complexType" -> typeChildren.put(e.getAttribute("name"), sequenceOf(e));
        case "element" -> rootChildren.put(e.getAttribute("name"), sequenceOf(e));
        default -> {
          // other top-level declarations do not affect element order
        }
      }
    }
  }

  private static List<Child> sequenceOf(Element owner) {
    List<Child> children = new ArrayList<>();
    collect(owner, children);
    return children;
  }

  private static void collect(Element parent, List<Child> out) {
    for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
      if (!(n instanceof Element e) || !XS.equals(e.getNamespaceURI())) {
        continue;
      }
      boolean inGroup =
          "sequence".equals(parent.getLocalName()) || "choice".equals(parent.getLocalName());
      if ("element".equals(e.getLocalName()) && !e.getAttribute("name").isEmpty() && inGroup) {
        String type = e.getAttribute("type");
        out.add(new Child(e.getAttribute("name"), type.substring(type.indexOf(':') + 1)));
      } else if (!"element".equals(e.getLocalName())) {
        collect(e, out);
      }
    }
  }

  private static Document parse(byte[] content) {
    try {
      DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
      factory.setNamespaceAware(true);
      factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      factory.setXIncludeAware(false);
      factory.setExpandEntityReferences(false);
      return factory.newDocumentBuilder().parse(new ByteArrayInputStream(content));
    } catch (ParserConfigurationException | SAXException | IOException e) {
      throw new ConversionException(
          Issue.error(IssueCode.SCHEMA_RESOURCE_NOT_FOUND, "Bundled XML schema could not be read"));
    }
  }
}
