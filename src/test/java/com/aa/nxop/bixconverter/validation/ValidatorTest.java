package com.aa.nxop.bixconverter.validation;

import static org.junit.jupiter.api.Assertions.*;

import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class ValidatorTest {

  static final String XSD = "schemas/xml/IATA_Baggage_BagRQ.xsd";
  static final String JSON_SCHEMA = "schemas/json/iata-baggage-bag-segment-result.v1.0.0-alpha.4.0.json";
  static final String NS = "http://www.iata.org/IATA/2015/BIX/00/IATA_Baggage_BagRQ";
  final ObjectMapper mapper = new ObjectMapper();

  @Test
  void schemaResourcesReadOnlyBundledFiles() {
    assertTrue(SchemaResources.exists(XSD));
    assertFalse(SchemaResources.exists("schemas/xml/none.xsd"));
    assertFalse(SchemaResources.exists("config/registry.yaml"));
    assertFalse(SchemaResources.exists("schemas/../config/registry.yaml"));
    assertTrue(SchemaResources.read(XSD).length > 0);
    assertEquals("schemas/xml/", SchemaResources.directoryOf(XSD));
    for (String bad : new String[] {"config/registry.yaml", "schemas/../pom.xml", "schemas/none"}) {
      var e = assertThrows(ConversionException.class, () -> SchemaResources.read(bad));
      assertEquals(IssueCode.SCHEMA_RESOURCE_NOT_FOUND, e.issues().get(0).code());
    }
  }

  @Test
  void xmlValidatorReportsFindingsAndHonoursLimit() {
    String bad = "<ns:IATA_Baggage_BagRQ xmlns:ns=\"" + NS + "\"><ns:Nope/><ns:Nope2/><ns:Nope3/></ns:IATA_Baggage_BagRQ>";
    var findings = new XmlSchemaValidator(10).validate(bad, XSD);
    assertFalse(findings.isEmpty());
    assertEquals(IssueCode.SCHEMA_VALIDATION_FAILED, findings.get(0).code());
    assertEquals(1, new XmlSchemaValidator(1).validate(bad, XSD).size());
  }

  @Test
  void xmlValidatorReportsMalformedXml() {
    var findings = new XmlSchemaValidator(5).validate("<a>", XSD);
    assertFalse(findings.isEmpty());
  }

  @Test
  void xmlValidatorRejectsDoctype() {
    String xxe = "<!DOCTYPE a [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><ns:IATA_Baggage_BagRQ xmlns:ns=\"" + NS + "\">&e;</ns:IATA_Baggage_BagRQ>";
    assertFalse(new XmlSchemaValidator(5).validate(xxe, XSD).isEmpty());
  }

  @Test
  void xmlValidatorFailsForMissingSchema() {
    var v = new XmlSchemaValidator(5);
    assertThrows(RuntimeException.class, () -> v.validate("<a/>", "schemas/xml/missing.xsd"));
  }

  @Test
  void jsonValidatorAcceptsAndRejects() throws Exception {
    var v = new JsonSchemaValidator(3);
    var bad = mapper.readTree("{\"data\": 5}");
    var findings = v.validate(bad, JSON_SCHEMA);
    assertFalse(findings.isEmpty());
    assertTrue(findings.size() <= 3);
    assertNotNull(findings.get(0).target());
    assertEquals(findings.size(), v.validate(bad, JSON_SCHEMA).size());
  }

  @Test
  void jsonValidatorFailsForMissingSchema() {
    var v = new JsonSchemaValidator(3);
    var e = assertThrows(ConversionException.class, () -> v.validate(mapper.createObjectNode(), "schemas/json/none.json"));
    assertEquals(IssueCode.SCHEMA_RESOURCE_NOT_FOUND, e.issues().get(0).code());
  }

  @Test
  void sanitizeStripsDoctypeAndEntityReferences() {
    var utf8 = java.nio.charset.StandardCharsets.UTF_8;
    String withDoctype = "<!DOCTYPE schema [\n<!ENTITY dsig 'x'>\n]><s ns=\"&dsig;\"/>";
    String out = new String(XmlSchemaValidator.sanitize(withDoctype.getBytes(utf8)), utf8);
    assertEquals("<s ns=\"http://www.w3.org/2000/09/xmldsig#\"/>", out);
    byte[] plain = "<s/>".getBytes(utf8);
    assertSame(plain, XmlSchemaValidator.sanitize(plain));
  }

  @Test
  void xmlFindingsCarryLineAndColumn() {
    var findings = new XmlSchemaValidator(5).validate("<ns:IATA_Baggage_BagRQ xmlns:ns=\"" + NS + "\"/>", XSD);
    assertFalse(findings.isEmpty());
    assertNotNull(findings.get(0).details().get("line"));
  }

  @Test
  void classpathResolverServesSiblingSchemasOnly() throws Exception {
    Class<?> type = Class.forName("com.aa.nxop.bixconverter.validation.XmlSchemaValidator$ClasspathResolver");
    var ctor = type.getDeclaredConstructor(String.class);
    ctor.setAccessible(true);
    var resolver = (org.w3c.dom.ls.LSResourceResolver) ctor.newInstance("schemas/xml/");

    assertNull(resolver.resolveResource(null, null, null, null, null));
    var input = resolver.resolveResource(null, null, null, "http://x/IATA_Baggage_CommonTypes.xsd", null);
    assertEquals("http://x/IATA_Baggage_CommonTypes.xsd", input.getSystemId());
    assertTrue(input.getByteStream().readAllBytes().length > 0);
    assertNull(input.getCharacterStream());
    assertNull(input.getStringData());
    assertNull(input.getPublicId());
    assertNull(input.getBaseURI());
    assertNull(input.getEncoding());
    assertFalse(input.getCertifiedText());
    input.setCharacterStream(null);
    input.setByteStream(null);
    input.setStringData(null);
    input.setSystemId(null);
    input.setPublicId(null);
    input.setBaseURI(null);
    input.setEncoding(null);
    input.setCertifiedText(true);
    assertThrows(ConversionException.class, () -> resolver.resolveResource(null, null, null, "http://x/missing.xsd", null));
  }
}
