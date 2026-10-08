package com.aa.nxop.bixconverter.parser;

import static org.junit.jupiter.api.Assertions.*;

import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.IssueCode;
import java.util.List;
import org.junit.jupiter.api.Test;

class TypeBParserTest {

  final TypeBParser parser = new TypeBParser();

  @Test
  void parsesSegmentsInOrderWithOccurrencesAndPositions() {
    ParsedMessage m = parser.parse("BSM\r\n.V/1LDFW\r\n.E/A\r\n.E/B  \r\nENDBSM", "BSM");

    assertEquals("BSM", m.messageType());
    assertNull(m.changeIndicator());
    List<Segment> s = m.segments();
    assertEquals(3, s.size());
    assertEquals(".V", s.get(0).code());
    assertEquals(".V/1LDFW", s.get(0).raw());
    assertEquals("1LDFW", s.get(0).value());
    assertEquals(1, s.get(1).occurrence());
    assertEquals(2, s.get(2).occurrence());
    assertEquals(2, s.get(2).sourceIndex());
    assertEquals("B", s.get(2).value());
  }

  @Test
  void splitsPartsAndKeepsEmptyOnes() {
    var s = parser.parse("BSM\n.S/Y//C\nENDBSM", "BSM").segments().get(0);
    assertEquals(List.of("Y", "", "C"), s.parts());
  }

  @Test
  void segmentWithoutValueHasEmptyValue() {
    var s = parser.parse("BSM\n.T\nENDBSM", "BSM").segments().get(0);
    assertEquals("", s.value());
  }

  @Test
  void joinsContinuationLines() {
    var s = parser.parse("BSM\n.P/SMITH\n/JOHN\nENDBSM", "BSM").segments().get(0);
    assertEquals(".P/SMITH/JOHN", s.raw());
    assertEquals(List.of("SMITH", "JOHN"), s.parts());
  }

  @Test
  void recordsChangeIndicatorAsLeadingSegment() {
    ParsedMessage m = parser.parse("BSM\nDEL\n.V/1LDFW\nENDBSM", "BSM");
    assertEquals("DEL", m.changeIndicator());
    assertEquals(TypeBParser.CHANGE_SEGMENT_CODE, m.segments().get(0).code());
    assertEquals(2, m.segments().size());
  }

  @Test
  void ignoresBlankLines() {
    assertEquals(1, parser.parse("\n\nBSM\n\n.V/X\n \nENDBSM\n", "BSM").segments().size());
  }

  @Test
  void rejectsHeaderMismatch() {
    assertParseFailure("BPM\n.V/X\nENDBSM", "BSM", 1);
  }

  @Test
  void rejectsMissingEnd() {
    assertParseFailure("BSM\n.V/X", "BSM", 2);
  }

  @Test
  void rejectsMissingHeaderOnlyBlank() {
    assertParseFailure("\n", "BSM", 2);
  }

  @Test
  void rejectsContentAfterEnd() {
    assertParseFailure("BSM\n.V/X\nENDBSM\n.E/A", "BSM", 4);
  }

  @Test
  void rejectsUnrecognisedLine() {
    assertParseFailure("BSM\nhello\nENDBSM", "BSM", 2);
  }

  @Test
  void rejectsLeadingContinuation() {
    assertParseFailure("BSM\n/JOHN\nENDBSM", "BSM", 2);
  }

  @Test
  void rejectsChangeIndicatorAfterSegments() {
    assertParseFailure("BSM\n.V/X\nCHG\nENDBSM", "BSM", 3);
  }

  @Test
  void rejectsControlCharacters() {
    assertParseFailure("BSM\n.V/X\u0001\nENDBSM", "BSM", 2);
    assertParseFailure("BSM\n.V/X\u007f\nENDBSM", "BSM", 2);
  }

  @Test
  void allowsTabs() {
    assertEquals(1, parser.parse("BSM\n.V/X\tY\nENDBSM", "BSM").segments().size());
  }

  private void assertParseFailure(String raw, String type, int line) {
    var e = assertThrows(ConversionException.class, () -> parser.parse(raw, type));
    var issue = e.issues().get(0);
    assertEquals(IssueCode.TYPEB_PARSE_FAILED, issue.code());
    assertEquals(line, issue.source().sourceIndex());
  }
}
