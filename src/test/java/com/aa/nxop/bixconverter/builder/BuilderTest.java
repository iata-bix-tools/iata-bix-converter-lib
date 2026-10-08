package com.aa.nxop.bixconverter.builder;

import static org.junit.jupiter.api.Assertions.*;

import com.aa.nxop.bixconverter.config.*;
import com.aa.nxop.bixconverter.mapping.Node;
import com.aa.nxop.bixconverter.mapping.TestNodes;
import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.aa.nxop.bixconverter.model.TargetFormat;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BuilderTest {

  static final String SCHEMA = "schemas/xml/IATA_Baggage_BagRQ.xsd";

  static Node child(Node parent, String name, Object scalar) {
    Node n = scalar == null ? Node.object() : TestNodes.scalar(scalar);
    parent.fields().put(name, n);
    return n;
  }

  static MappingProfile xmlProfile() {
    return new MappingProfile("p", "BSM", TargetFormat.XML, SCHEMA, "1",
        new XmlRoot("IATA_Baggage_BagRQ", "urn:root&", "urn:common"), Strictness.defaults(), List.of(), Map.of());
  }

  @Test
  void xmlBuilderOrdersByXsdAndEscapes() {
    Node root = Node.object();
    Node seg = child(root, "BagSegment", null);
    Node bag = child(seg, "Bag", null);
    Node tag = child(bag, "BagTag", null);
    child(tag, "SerialNumberID", new BigDecimal("1.50"));
    child(tag, "IssuerCode", "<&>\"'");
    tag.attributes().put("a", "x\"y");
    child(seg, "ChangeIndCode", null);

    String xml = new XmlBuilder().build(root, xmlProfile());

    assertTrue(xml.startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<ns:IATA_Baggage_BagRQ"));
    assertTrue(xml.contains("xmlns:ns=\"urn:root&amp;\""));
    assertTrue(xml.contains("<ns:BagSegment>"));
    assertTrue(xml.indexOf("<IssuerCode>") < xml.indexOf("<SerialNumberID>"), "schema order");
    assertTrue(xml.contains("&lt;&amp;&gt;&quot;&apos;"));
    assertTrue(xml.contains("<SerialNumberID>1.50</SerialNumberID>"));
    assertTrue(xml.contains("a=\"x&quot;y\""));
    assertTrue(xml.contains("<ChangeIndCode/>"));
  }

  @Test
  void xmlBuilderRepeatsArrayItems() {
    Node root = Node.object();
    Node seg = child(root, "BagSegment", null);
    Node arr = TestNodes.array();
    seg.fields().put("Exception", arr);
    for (String v : new String[] {"A", "B"}) {
      Node item = Node.object();
      child(item, "ExceptionCode", v);
      arr.items().add(item);
    }
    String xml = new XmlBuilder().build(root, xmlProfile());
    assertEquals(2, xml.split("<Exception>", -1).length - 1);
  }

  @Test
  void xmlBuilderRejectsUndeclaredElements() {
    Node root = Node.object();
    child(root, "Bogus", "x");
    var e = assertThrows(ConversionException.class, () -> new XmlBuilder().build(root, xmlProfile()));
    assertEquals(IssueCode.MAP_TARGET_PATH_INVALID, e.issues().get(0).code());
    assertEquals("/Bogus", e.issues().get(0).target().path());
  }

  @Test
  void xmlBuilderReusesStructureAcrossCalls() {
    var b = new XmlBuilder();
    Node root = Node.object();
    assertEquals(b.build(root, xmlProfile()), b.build(root, xmlProfile()));
  }

  @Test
  void jsonBuilderKeepsPrimitiveTypes() {
    Node root = Node.object();
    Node data = child(root, "data", null);
    child(data, "s", "text");
    child(data, "b", true);
    child(data, "l", 5L);
    child(data, "d", new BigDecimal("2.50"));
    Node arr = TestNodes.array();
    data.fields().put("arr", arr);
    Node item = Node.object();
    child(item, "k", "v");
    arr.items().add(item);

    var json = new JsonBuilder().build(root);

    assertTrue(json.at("/data/b").isBoolean());
    assertTrue(json.at("/data/l").isIntegralNumber());
    assertEquals(new BigDecimal("2.50"), json.at("/data/d").decimalValue());
    assertEquals("text", json.at("/data/s").asText());
    assertEquals("v", json.at("/data/arr/0/k").asText());
  }

  @Test
  void jsonBuilderRejectsAttributes() {
    Node root = Node.object();
    child(root, "a", "x").attributes().put("id", "1");
    var e = assertThrows(ConversionException.class, () -> new JsonBuilder().build(root));
    assertEquals(IssueCode.JSON_BUILD_FAILED, e.issues().get(0).code());
    assertEquals("/a", e.issues().get(0).target().path());
  }

  @Test
  void xsdStructureReadsRootAndTypes() {
    var s = XsdStructure.load(SCHEMA);
    assertEquals("BagSegment", s.childrenOfRoot("IATA_Baggage_BagRQ").get(0).name());
    assertFalse(s.childrenOfType("BagTagType").isEmpty());
    assertTrue(s.childrenOfType("Unknown").isEmpty());
    assertTrue(s.childrenOfRoot("Unknown").isEmpty());
  }

  @Test
  void xsdStructureFailsForMissingSchema() {
    assertThrows(ConversionException.class, () -> XsdStructure.load("schemas/xml/missing.xsd"));
  }
}
