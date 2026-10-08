package com.aa.nxop.bixconverter.config;

import static org.junit.jupiter.api.Assertions.*;

import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.aa.nxop.bixconverter.model.TargetFormat;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ProfileLoaderTest {

  static final String HEAD =
      "schemaVersion: \"1.0.0\"\nprofile: P\nmessageType: BSM\ntargetFormat: json\n"
          + "schemaRef: schemas/json/x.json\nmappingVersion: \"2.0.0\"\ncompatibleRpVersions: [\"1745\"]\n";
  static final String SEG = "segments:\n  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n";

  final ProfileLoader loader = new ProfileLoader();

  MappingProfile load(String yaml) {
    return loader.load(yaml.getBytes(StandardCharsets.UTF_8));
  }

  IssueCode failure(String yaml) {
    return assertThrows(ConversionException.class, () -> load(yaml)).issues().get(0).code();
  }

  @Test
  void loadsMinimalJsonProfileWithDefaults() {
    var p = load(HEAD + SEG);
    assertEquals("P", p.name());
    assertEquals("2.0.0", p.mappingVersion());
    assertEquals(TargetFormat.JSON, p.targetFormat());
    assertNull(p.xmlRoot());
    assertEquals(Policy.WARNING, p.strictness().unknownSegment());
    assertEquals(Policy.ERROR, p.strictness().duplicateSegment());
    var rule = p.segments().get(".N");
    assertEquals(Cardinality.ONE, rule.cardinality());
    assertFalse(rule.required());
    assertEquals(DataType.STRING, rule.fields().get(0).type());
    assertThrows(UnsupportedOperationException.class, () -> p.segments().clear());
  }

  @Test
  void loadsAllTransformKindsAndStrictness() {
    var p = load(HEAD
        + "strictness:\n  unknownSegment: ignore\n  duplicateSegment: warning\n  optionalCoercionFailure: error\n"
        + "constants:\n  - jsonPath: m/v\n    value: \"1\"\n    dataType: decimal\n"
        + "segments:\n  - code: \".N\"\n    cardinality: many\n    required: true\n    fields:\n"
        + "      - part: 0\n        jsonPath: a\n        transforms:\n          - trim\n          - upper\n"
        + "          - {substring: [0, 2]}\n          - {padLeft: {length: 3}}\n"
        + "          - {replace: {pattern: \"a\", with: \"b\"}}\n          - {extract: {pattern: \"(a)\"}}\n"
        + "          - {map: {a: b}}\n");
    assertEquals(Policy.IGNORE, p.strictness().unknownSegment());
    assertEquals(Policy.WARNING, p.strictness().duplicateSegment());
    assertEquals(Policy.ERROR, p.strictness().optionalCoercionFailure());
    assertEquals(DataType.DECIMAL, p.constants().get(0).type());
    var rule = p.segments().get(".N");
    assertEquals(Cardinality.MANY, rule.cardinality());
    assertTrue(rule.required());
    var kinds = rule.fields().get(0).transforms().stream().map(Transform::kind).toList();
    assertEquals(7, kinds.size());
    assertEquals("0", rule.fields().get(0).transforms().get(3).text());
  }

  @Test
  void loadsXmlProfileWithRoot() {
    var p = load(HEAD.replace("json", "xml") + "xml:\n  rootName: R\n  rootNamespace: urn:r\n  commonNamespace: urn:c\n"
        + "segments:\n  - code: \".N\"\n    fields:\n      - part: 0\n        xmlPath: a/@id\n");
    assertEquals("R", p.xmlRoot().name());
    assertEquals("urn:c", p.xmlRoot().commonNamespace());
  }

  @Test
  void xmlProfileWithoutRootIsInvalid() {
    assertEquals(IssueCode.PROFILE_INVALID, failure(HEAD.replace("json", "xml")
        + "segments:\n  - code: \".N\"\n    fields:\n      - part: 0\n        xmlPath: a\n"));
  }

  @Test
  void loadsDataTypeWithDashAndFormat() {
    var p = load(HEAD + "segments:\n  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n"
        + "        dataType: date-time\n        format: ddMMM\n");
    var f = p.segments().get(".N").fields().get(0);
    assertEquals(DataType.DATE_TIME, f.type());
    assertEquals("ddMMM", f.format());
  }

  @Test
  void rejectsUnparseableYaml() {
    assertEquals(IssueCode.PROFILE_INVALID, failure("a: [unclosed"));
  }

  @Test
  void rejectsYamlAliases() {
    assertEquals(IssueCode.PROFILE_INVALID, failure("a: &x [1]\nb: *x\n"));
  }

  @Test
  void rejectsSchemaViolationsWithDetails() {
    var e = assertThrows(ConversionException.class, () -> load("profile: x\n"));
    assertEquals(IssueCode.PROFILE_INVALID, e.issues().get(0).code());
    assertFalse(e.issues().get(0).details().isEmpty());
  }

  @Test
  void rejectsIncompatibleVersions() {
    assertEquals(IssueCode.PROFILE_VERSION_INCOMPATIBLE, failure((HEAD + SEG).replace("\"1.0.0\"\nprofile", "\"2.0.0\"\nprofile")));
    assertEquals(IssueCode.PROFILE_VERSION_INCOMPATIBLE, failure((HEAD + SEG).replace("[\"1745\"]", "[\"1800\"]")));
  }

  @Test
  void rejectsSemanticErrors() {
    assertEquals(IssueCode.PROFILE_INVALID, failure(HEAD + SEG + "  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: b\n"));
    assertEquals(IssueCode.PROFILE_INVALID, failure(HEAD + "segments:\n  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: /bad\n"));
    assertEquals(IssueCode.PROFILE_INVALID, failure(HEAD + "segments:\n  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n        transforms: [{extract: {pattern: \"(\"}}]\n"));
  }

  @Test
  void rejectsUnknownTransform() {
    String yaml = HEAD + "segments:\n  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n        transforms: [reverse]\n";
    assertEquals(IssueCode.PROFILE_INVALID, failure(yaml));
  }
}
