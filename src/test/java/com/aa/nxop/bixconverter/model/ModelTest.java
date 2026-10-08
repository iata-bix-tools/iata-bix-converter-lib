package com.aa.nxop.bixconverter.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModelTest {

  @Test
  void conversionExceptionMessageAndImmutability() {
    var issue = Issue.error(IssueCode.INTERNAL_ERROR, "x");
    assertEquals("INTERNAL_ERROR", new ConversionException(issue).getMessage());
    assertEquals("conversion failed", new ConversionException(List.<Issue>of()).getMessage());
    assertThrows(UnsupportedOperationException.class, () -> new ConversionException(issue).issues().add(issue));
  }

  @Test
  void resultsCopyIssueLists() {
    var warnings = new ArrayList<Issue>();
    var r = new XmlConversionResult(true, "BSM", TargetFormat.XML, "p", "1", "s", true, "<a/>", warnings, List.of(), new Metrics(1, 2, 3, 0));
    warnings.add(Issue.warning(IssueCode.TYPEB_UNKNOWN_SEGMENT, "w"));
    assertTrue(r.warnings().isEmpty());
    var j = new JsonConversionResult(true, "BSM", TargetFormat.JSON, "p", "1", "s", true, "{\"a\":1}", warnings, List.of(), new Metrics(1, 2, 3, 0));
    assertEquals(1, j.warnings().size());
    assertEquals(1, j.payloadTree().get("a").asInt());
  }

  @Test
  void malformedJsonPayloadIsUnchecked() {
    var j = new JsonConversionResult(true, "BSM", TargetFormat.JSON, "p", "1", "s", true, "{bad", List.of(), List.of(), new Metrics(0, 0, 0, 0));
    assertThrows(java.io.UncheckedIOException.class, j::payloadTree);
  }

  @Test
  void targetFormatWireNames() {
    assertEquals("xml", TargetFormat.XML.wireName());
    assertEquals("json", TargetFormat.JSON.wireName());
  }

  @Test
  void issueCodesMapToStages() {
    assertEquals(Stage.PARSING, IssueCode.TYPEB_PARSE_FAILED.stage());
    assertEquals(Stage.SECURITY, IssueCode.CONFIG_PATH_NOT_ALLOWED.stage());
    assertEquals(Stage.VALIDATION, IssueCode.SCHEMA_VALIDATION_FAILED.stage());
  }
}
