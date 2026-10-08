package com.aa.nxop.bixconverter.mapping;

import static org.junit.jupiter.api.Assertions.*;

import com.aa.nxop.bixconverter.config.DataType;
import com.aa.nxop.bixconverter.config.Transform;
import com.aa.nxop.bixconverter.model.IssueCode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ValueCoercerTest {

  final ValueCoercer c = new ValueCoercer(Clock.fixed(Instant.parse("2026-12-30T00:00:00Z"), ZoneOffset.UTC));

  static Transform t(Transform.Kind k, int a, int b, String text, Pattern p, Map<String, String> m) {
    return new Transform(k, a, b, text, p, m);
  }

  void assertFails(IssueCode code, Runnable r) {
    var e = assertThrows(FieldException.class, r::run);
    assertEquals(code, e.code());
  }

  @Test
  void simpleTransforms() {
    assertEquals("AB", c.transform("  ab ", List.of(
        t(Transform.Kind.TRIM, 0, 0, null, null, null), t(Transform.Kind.UPPER, 0, 0, null, null, null))));
    assertEquals("bc", c.transform("abcd", List.of(t(Transform.Kind.SUBSTRING, 1, 3, null, null, null))));
    assertEquals("007", c.transform("7", List.of(t(Transform.Kind.PAD_LEFT, 3, 0, "0", null, null))));
    assertEquals("777", c.transform("777", List.of(t(Transform.Kind.PAD_LEFT, 3, 0, "0", null, null))));
    assertEquals("a-b", c.transform("a b", List.of(t(Transform.Kind.REPLACE, 0, 0, "-", Pattern.compile(" "), null))));
    assertEquals("true", c.transform("Y", List.of(t(Transform.Kind.MAP, 0, 0, null, null, Map.of("Y", "true")))));
    assertEquals("12", c.transform("A12", List.of(t(Transform.Kind.EXTRACT, 1, 0, null, Pattern.compile("A(\\d+)"), null))));
  }

  @Test
  void transformFailures() {
    var sub = t(Transform.Kind.SUBSTRING, 0, 9, null, null, null);
    assertFails(IssueCode.MAP_COMPOSITE_DECOMPOSITION_FAILED, () -> c.transform("ab", List.of(sub)));
    var neg = t(Transform.Kind.SUBSTRING, -1, 1, null, null, null);
    assertFails(IssueCode.MAP_COMPOSITE_DECOMPOSITION_FAILED, () -> c.transform("ab", List.of(neg)));
    var noMatch = t(Transform.Kind.EXTRACT, 1, 0, null, Pattern.compile("A(\\d+)"), null);
    assertFails(IssueCode.MAP_COMPOSITE_DECOMPOSITION_FAILED, () -> c.transform("B1", List.of(noMatch)));
    var badGroup = t(Transform.Kind.EXTRACT, 5, 0, null, Pattern.compile("A(\\d+)"), null);
    assertFails(IssueCode.MAP_COMPOSITE_DECOMPOSITION_FAILED, () -> c.transform("A1", List.of(badGroup)));
    var nullGroup = t(Transform.Kind.EXTRACT, 2, 0, null, Pattern.compile("A(\\d+)|B(\\d+)"), null);
    assertFails(IssueCode.MAP_COMPOSITE_DECOMPOSITION_FAILED, () -> c.transform("A1", List.of(nullGroup)));
    var map = t(Transform.Kind.MAP, 0, 0, null, null, Map.of("Y", "true"));
    assertFails(IssueCode.MAP_TYPE_COERCION_FAILED, () -> c.transform("Q", List.of(map)));
  }

  @Test
  void primitives() {
    assertEquals("x", c.coerce("x", DataType.STRING, null));
    assertEquals(-12L, c.coerce("-12", DataType.INTEGER, null));
    assertEquals(new BigDecimal("1.50"), c.coerce("1.50", DataType.DECIMAL, null));
    assertEquals(Boolean.TRUE, c.coerce("true", DataType.BOOLEAN, null));
    assertEquals(Boolean.FALSE, c.coerce("false", DataType.BOOLEAN, null));
    assertEquals("2026-02-03", c.coerce("2026-02-03", DataType.DATE, null));
    assertEquals("2026-02-03T04:05:06", c.coerce("2026-02-03T04:05:06", DataType.DATE_TIME, null));
  }

  @Test
  void primitiveFailures() {
    for (Object[] bad : new Object[][] {
        {"1.5", DataType.INTEGER}, {"9999999999999999999", DataType.INTEGER}, {"1,5", DataType.DECIMAL},
        {"yes", DataType.BOOLEAN}, {"TRUE", DataType.BOOLEAN}, {"2026-13-01", DataType.DATE},
        {"nope", DataType.DATE_TIME}}) {
      assertFails(IssueCode.MAP_TYPE_COERCION_FAILED, () -> c.coerce((String) bad[0], (DataType) bad[1], null));
    }
  }

  @Test
  void dayMonthPicksNearestYear() {
    assertEquals("2027-01-02", c.coerce("02JAN", DataType.DATE, "ddMMM"));
    assertEquals("2026-12-31T00:00:00", c.coerce("31dec", DataType.DATE_TIME, "ddMMM"));
    assertEquals("2027-01-02T10:11:12", c.coerce("02JAN 101112", DataType.DATE_TIME, "ddMMM HHmmss"));
  }

  @Test
  void dayMonthFailures() {
    assertFails(IssueCode.MAP_TYPE_COERCION_FAILED, () -> c.coerce("32JAN", DataType.DATE, "ddMMM"));
    assertFails(IssueCode.MAP_TYPE_COERCION_FAILED, () -> c.coerce("01XYZ", DataType.DATE, "ddMMM"));
    assertFails(IssueCode.MAP_TYPE_COERCION_FAILED, () -> c.coerce("1JAN", DataType.DATE, "ddMMM"));
    assertFails(IssueCode.MAP_TYPE_COERCION_FAILED, () -> c.coerce("01JAN", DataType.DATE, "other"));
    assertFails(IssueCode.MAP_TYPE_COERCION_FAILED, () -> c.coerce("01JAN", DataType.DATE_TIME, "other"));
    assertFails(IssueCode.MAP_TYPE_COERCION_FAILED, () -> c.coerce("01JAN 1", DataType.DATE_TIME, "ddMMM HHmmss"));
    assertFails(IssueCode.MAP_TYPE_COERCION_FAILED, () -> c.coerce("01JAN 256100", DataType.DATE_TIME, "ddMMM HHmmss"));
  }

  @Test
  void leapDayResolvesToLeapYear() {
    var feb = new ValueCoercer(Clock.fixed(Instant.parse("2027-03-01T00:00:00Z"), ZoneOffset.UTC));
    assertEquals("2028-02-29", feb.coerce("29FEB", DataType.DATE, "ddMMM"));
  }
}
