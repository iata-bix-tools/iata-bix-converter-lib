package com.aa.nxop.bixconverter.mapping;

import static org.junit.jupiter.api.Assertions.*;

import com.aa.nxop.bixconverter.config.MappingProfile;
import com.aa.nxop.bixconverter.config.ProfileLoader;
import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.aa.nxop.bixconverter.model.Severity;
import com.aa.nxop.bixconverter.parser.TypeBParser;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class MappingEngineTest {

  static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-08T12:00:00Z"), ZoneOffset.UTC);
  final MappingEngine engine = new MappingEngine(CLOCK);

  static MappingProfile profile(String strictness, String segments) {
    return profile(strictness, "", segments);
  }

  static MappingProfile profile(String strictness, String constants, String segments) {
    String yaml =
        """
        schemaVersion: "1.0.0"
        profile: T_json
        messageType: BSM
        targetFormat: json
        schemaRef: schemas/json/x.json
        mappingVersion: "1.0.0"
        compatibleRpVersions: ["1745"]
        """
            + strictness
            + constants
            + "segments:\n"
            + segments;
    return new ProfileLoader().load(yaml.getBytes(StandardCharsets.UTF_8));
  }

  MappedDocument map(MappingProfile p, String body) {
    return engine.map(new TypeBParser().parse("BSM\n" + body + "\nENDBSM", "BSM"), p);
  }

  static IssueCode firstCode(ConversionException e) {
    return e.issues().get(0).code();
  }

  @Test
  void mapsScalarsConstantsAndCountsFields() {
    var p = profile("", "constants:\n  - jsonPath: meta/v\n    value: \"7\"\n    dataType: integer\n",
        "  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a/b\n      - part: 1\n        jsonPath: a/c\n");
    var doc = map(p, ".N/X/Y");
    assertEquals(3, doc.mappedFieldCount());
    assertEquals(7L, doc.root().fields().get("meta").fields().get("v").scalar());
    assertEquals("X", doc.root().fields().get("a").fields().get("b").scalar());
    assertTrue(doc.warnings().isEmpty());
  }

  @Test
  void badConstantIsFatal() {
    var p = profile("", "constants:\n  - jsonPath: m/v\n    value: abc\n    dataType: integer\n",
        "  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n");
    var e = assertThrows(ConversionException.class, () -> map(p, ".N/X"));
    assertEquals(IssueCode.MAP_TYPE_COERCION_FAILED, firstCode(e));
  }

  @Test
  void collidingConstantIsFatal() {
    var p = profile("", "constants:\n  - jsonPath: m\n    value: a\n  - jsonPath: m/v\n    value: b\n",
        "  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n");
    var e = assertThrows(ConversionException.class, () -> map(p, ".N/X"));
    assertEquals(IssueCode.MAP_TARGET_COLLISION, firstCode(e));
  }

  @Test
  void unknownSegmentPolicies() {
    String seg = "  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n";
    var warn = map(profile("strictness:\n  unknownSegment: warning\n", seg), ".N/X\n.Q/1");
    assertEquals(IssueCode.TYPEB_UNKNOWN_SEGMENT, warn.warnings().get(0).code());
    assertEquals(Severity.WARNING, warn.warnings().get(0).severity());
    assertEquals(".Q", warn.warnings().get(0).source().segmentCode());

    var ignore = map(profile("strictness:\n  unknownSegment: ignore\n", seg), ".N/X\n.Q/1");
    assertTrue(ignore.warnings().isEmpty());

    var p = profile("strictness:\n  unknownSegment: error\n", seg);
    assertEquals(IssueCode.TYPEB_UNKNOWN_SEGMENT, firstCode(assertThrows(ConversionException.class, () -> map(p, ".N/X\n.Q/1"))));
  }

  @Test
  void duplicateSegmentPolicies() {
    String seg = "  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n";
    var p = profile("", seg);
    var e = assertThrows(ConversionException.class, () -> map(p, ".N/X\n.N/Y"));
    assertEquals(IssueCode.TYPEB_DUPLICATE_SEGMENT, firstCode(e));

    var lenient = profile("strictness:\n  duplicateSegment: warning\n", seg);
    var doc = map(lenient, ".N/X\n.N/Y");
    assertEquals("X", doc.root().fields().get("a").scalar());
    assertEquals(IssueCode.TYPEB_DUPLICATE_SEGMENT, doc.warnings().get(0).code());
  }

  @Test
  void manyCardinalityBuildsOrderedArray() {
    var p = profile("", "  - code: \".E\"\n    cardinality: many\n    fields:\n      - part: 0\n        jsonPath: ex[]/code\n"
        + "      - part: 1\n        jsonPath: ex[]/note\n");
    var doc = map(p, ".E/A/n1\n.E/B/n2\n.E/C");
    var items = doc.root().fields().get("ex").items();
    assertEquals(3, items.size());
    assertEquals("A", items.get(0).fields().get("code").scalar());
    assertEquals("n2", items.get(1).fields().get("note").scalar());
    assertNull(items.get(2).fields().get("note"));
  }

  @Test
  void scalarArraysCollectValues() {
    var p = profile("", "  - code: \".E\"\n    cardinality: many\n    fields:\n      - part: 0\n        jsonPath: names[]\n");
    var doc = map(p, ".E/A\n.E/B");
    assertEquals(2, doc.root().fields().get("names").items().size());
  }

  @Test
  void requiredSegmentMissing() {
    var p = profile("", "  - code: \".N\"\n    required: true\n    fields:\n      - part: 0\n        jsonPath: a\n"
        + "  - code: \".V\"\n    fields:\n      - part: 0\n        jsonPath: b\n");
    var e = assertThrows(ConversionException.class, () -> map(p, ".V/1"));
    assertEquals(IssueCode.MAP_REQUIRED_FIELD_MISSING, firstCode(e));
    assertEquals(".N", e.issues().get(0).source().segmentCode());
  }

  @Test
  void requiredFieldMissingOrEmpty() {
    var p = profile("", "  - code: \".N\"\n    fields:\n      - part: 1\n        jsonPath: a\n        required: true\n");
    for (String body : new String[] {".N/X", ".N/X/"}) {
      var e = assertThrows(ConversionException.class, () -> map(p, body));
      assertEquals(IssueCode.MAP_REQUIRED_FIELD_MISSING, firstCode(e));
      assertEquals("a", e.issues().get(0).target().path());
    }
  }

  @Test
  void optionalAbsentFieldProducesNothing() {
    var p = profile("", "  - code: \".N\"\n    fields:\n      - part: 1\n        jsonPath: a\n");
    var doc = map(p, ".N/X");
    assertEquals(0, doc.mappedFieldCount());
  }

  @Test
  void defaultAndAllowEmpty() {
    var p = profile("", "  - code: \".N\"\n    fields:\n"
        + "      - part: 1\n        jsonPath: d\n        default: \"5\"\n        dataType: integer\n"
        + "      - part: 2\n        jsonPath: e\n        allowEmpty: true\n");
    var doc = map(p, ".N/X//");
    assertEquals(5L, doc.root().fields().get("d").scalar());
    assertEquals("", doc.root().fields().get("e").scalar());
    assertEquals(2, doc.mappedFieldCount());
  }

  @Test
  void conditionGatesField() {
    var p = profile("", "  - code: \".J\"\n    fields:\n"
        + "      - part: 1\n        jsonPath: s\n        when: {\"part\": 0, \"pattern\": \"^S$\"}\n"
        + "      - part: 1\n        jsonPath: far\n        when: {\"part\": 9, \"pattern\": \".*\"}\n");
    assertNotNull(map(p, ".J/S/V").root().fields().get("s"));
    assertNull(map(p, ".J/R/V").root().fields().get("s"));
    assertNull(map(p, ".J/S/V").root().fields().get("far"));
  }

  @Test
  void multiPartFieldsAreJoinedWithSpace() {
    var p = profile("", "  - code: \".J\"\n    fields:\n      - parts: [0, 1]\n        jsonPath: dt\n"
        + "        format: \"ddMMM HHmmss\"\n        dataType: date-time\n"
        + "      - parts: [0, 5]\n        jsonPath: none\n");
    var doc = map(p, ".J/08OCT/123045");
    assertEquals("2026-10-08T12:30:45", doc.root().fields().get("dt").scalar());
    assertNull(doc.root().fields().get("none"));
  }

  @Test
  void multiPartWithEmptyPartIsAbsent() {
    var p = profile("", "  - code: \".J\"\n    fields:\n      - parts: [0, 1]\n        jsonPath: dt\n        required: true\n");
    var e = assertThrows(ConversionException.class, () -> map(p, ".J/08OCT/"));
    assertEquals(IssueCode.MAP_REQUIRED_FIELD_MISSING, firstCode(e));
  }

  @Test
  void optionalCoercionFailurePolicies() {
    String seg = "  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n        dataType: integer\n";
    var warn = map(profile("", seg), ".N/abc");
    assertEquals(IssueCode.MAP_TYPE_COERCION_FAILED, warn.warnings().get(0).code());
    assertNull(warn.root().fields().get("a"));

    var p = profile("strictness:\n  optionalCoercionFailure: error\n", seg);
    assertThrows(ConversionException.class, () -> map(p, ".N/abc"));

    var ignored = map(profile("strictness:\n  optionalCoercionFailure: ignore\n", seg), ".N/abc");
    assertTrue(ignored.warnings().isEmpty());
  }

  @Test
  void requiredCoercionFailureIsFatalWithPath() {
    var p = profile("", "  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n        dataType: integer\n        required: true\n");
    var e = assertThrows(ConversionException.class, () -> map(p, ".N/abc"));
    var issue = e.issues().get(0);
    assertEquals("a", issue.target().path());
    assertEquals(".N", issue.source().segmentCode());
    assertEquals(1, issue.source().occurrence());
  }

  @Test
  void targetCollisionIsFatalAndAnnotated() {
    var p = profile("", "  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n      - part: 1\n        jsonPath: a/b\n");
    var e = assertThrows(ConversionException.class, () -> map(p, ".N/X/Y"));
    assertEquals(IssueCode.MAP_TARGET_COLLISION, firstCode(e));
    assertEquals(".N", e.issues().get(0).source().segmentCode());
  }

  @Test
  void errorsAreReportedBeforeWarnings() {
    var p = profile("", "  - code: \".N\"\n    required: true\n    fields:\n      - part: 0\n        jsonPath: a\n");
    var e = assertThrows(ConversionException.class, () -> engine.map(new TypeBParser().parse("BSM\n.Q/1\nENDBSM", "BSM"), p));
    assertEquals(2, e.issues().size());
    assertEquals(Severity.ERROR, e.issues().get(0).severity());
    assertEquals(Severity.WARNING, e.issues().get(1).severity());
  }

  @Test
  void changeSegmentWithoutRuleIsSilentlySkipped() {
    var p = profile("", "  - code: \".N\"\n    fields:\n      - part: 0\n        jsonPath: a\n");
    var doc = engine.map(new TypeBParser().parse("BSM\nCHG\n.N/X\nENDBSM", "BSM"), p);
    assertTrue(doc.warnings().isEmpty());
  }

  @Test
  void issueHelpers() {
    Issue i = Issue.error(IssueCode.MAP_TARGET_COLLISION, "m");
    assertEquals(Severity.WARNING, i.asWarning().severity());
    assertNull(i.at(null, null).target());
    assertTrue(i.details().isEmpty());
  }
}
