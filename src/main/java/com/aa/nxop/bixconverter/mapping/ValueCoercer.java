package com.aa.nxop.bixconverter.mapping;

import com.aa.nxop.bixconverter.config.DataType;
import com.aa.nxop.bixconverter.config.Transform;
import com.aa.nxop.bixconverter.model.IssueCode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Locale-independent transforms and primitive coercions declared by a mapping profile. */
final class ValueCoercer {

  private static final String DAY_MONTH = "ddMMM";
  private static final String DAY_MONTH_TIME = "ddMMM HHmmss";
  private static final Pattern DAY_MONTH_PATTERN = Pattern.compile("^(\\d{2})([A-Za-z]{3})$");
  private static final Pattern DAY_MONTH_TIME_PATTERN =
      Pattern.compile("^(\\d{2})([A-Za-z]{3}) (\\d{2})(\\d{2})(\\d{2})$");
  private static final Pattern INTEGER_PATTERN = Pattern.compile("^[+-]?\\d{1,18}$");
  private static final Pattern DECIMAL_PATTERN = Pattern.compile("^[+-]?\\d{1,18}(\\.\\d{1,18})?$");
  private static final List<String> MONTHS =
      List.of("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC");

  private final Clock clock;

  ValueCoercer(Clock clock) {
    this.clock = clock;
  }

  String transform(String input, List<Transform> transforms) {
    String text = input;
    for (Transform t : transforms) {
      text = apply(text, t);
    }
    return text;
  }

  private static String apply(String text, Transform t) {
    return switch (t.kind()) {
      case TRIM -> text.strip();
      case UPPER -> text.toUpperCase(Locale.ROOT);
      case SUBSTRING -> substring(text, t);
      case PAD_LEFT -> padLeft(text, t);
      case REPLACE -> t.pattern().matcher(text).replaceAll(t.text());
      case EXTRACT -> extract(text, t);
      case MAP -> map(text, t);
    };
  }

  private static String substring(String text, Transform t) {
    if (t.first() < 0 || t.first() > t.second() || t.second() > text.length()) {
      throw new FieldException(
          IssueCode.MAP_COMPOSITE_DECOMPOSITION_FAILED, "Value is too short for configured range");
    }
    return text.substring(t.first(), t.second());
  }

  private static String padLeft(String text, Transform t) {
    if (text.length() >= t.first()) {
      return text;
    }
    return String.valueOf(t.text().charAt(0)).repeat(t.first() - text.length()) + text;
  }

  private static String extract(String text, Transform t) {
    Matcher m = t.pattern().matcher(text);
    if (!m.matches() || t.first() > m.groupCount() || m.group(t.first()) == null) {
      throw new FieldException(
          IssueCode.MAP_COMPOSITE_DECOMPOSITION_FAILED, "Value does not match composite layout");
    }
    return m.group(t.first());
  }

  private static String map(String text, Transform t) {
    String mapped = t.mapping().get(text);
    if (mapped == null) {
      throw new FieldException(IssueCode.MAP_TYPE_COERCION_FAILED, "Value has no configured mapping");
    }
    return mapped;
  }

  Object coerce(String text, DataType type, String format) {
    try {
      return switch (type) {
        case STRING -> text;
        case INTEGER -> integer(text);
        case DECIMAL -> decimal(text);
        case BOOLEAN -> bool(text);
        case DATE -> date(text, format);
        case DATE_TIME -> dateTime(text, format);
      };
    } catch (DateTimeException | NumberFormatException e) {
      throw coercionFailure();
    }
  }

  private static Long integer(String text) {
    if (!INTEGER_PATTERN.matcher(text).matches()) {
      throw coercionFailure();
    }
    return Long.valueOf(text);
  }

  private static BigDecimal decimal(String text) {
    if (!DECIMAL_PATTERN.matcher(text).matches()) {
      throw coercionFailure();
    }
    return new BigDecimal(text);
  }

  private static Boolean bool(String text) {
    if ("true".equals(text)) {
      return Boolean.TRUE;
    }
    if ("false".equals(text)) {
      return Boolean.FALSE;
    }
    throw coercionFailure();
  }

  private String date(String text, String format) {
    if (format == null) {
      return LocalDate.parse(text).toString();
    }
    if (DAY_MONTH.equals(format)) {
      return dayMonth(text).toString();
    }
    throw coercionFailure();
  }

  private String dateTime(String text, String format) {
    if (format == null) {
      return DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(LocalDateTime.parse(text));
    }
    if (DAY_MONTH.equals(format)) {
      return DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(dayMonth(text).atStartOfDay());
    }
    if (DAY_MONTH_TIME.equals(format)) {
      Matcher m = DAY_MONTH_TIME_PATTERN.matcher(text);
      if (!m.matches()) {
        throw coercionFailure();
      }
      LocalDate day = resolveDay(m.group(1), m.group(2));
      LocalTime time =
          LocalTime.of(
              Integer.parseInt(m.group(3)),
              Integer.parseInt(m.group(4)),
              Integer.parseInt(m.group(5)));
      return DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(day.atTime(time));
    }
    throw coercionFailure();
  }

  private LocalDate dayMonth(String text) {
    Matcher m = DAY_MONTH_PATTERN.matcher(text);
    if (!m.matches()) {
      throw coercionFailure();
    }
    return resolveDay(m.group(1), m.group(2));
  }

  /** Type-B dates carry no year: choose the candidate year closest to the clock's today. */
  private LocalDate resolveDay(String day, String monthText) {
    int month = MONTHS.indexOf(monthText.toUpperCase(Locale.ROOT)) + 1;
    if (month == 0) {
      throw coercionFailure();
    }
    int dayOfMonth = Integer.parseInt(day);
    LocalDate today = LocalDate.now(clock);
    LocalDate best = null;
    for (int year = today.getYear() - 1; year <= today.getYear() + 1; year++) {
      try {
        LocalDate candidate = LocalDate.of(year, month, dayOfMonth);
        if (best == null
            || Math.abs(ChronoUnit.DAYS.between(today, candidate))
                < Math.abs(ChronoUnit.DAYS.between(today, best))) {
          best = candidate;
        }
      } catch (DateTimeException e) {
        // not a valid date in this candidate year (e.g. 29FEB)
      }
    }
    if (best == null) {
      throw coercionFailure();
    }
    return best;
  }

  private static FieldException coercionFailure() {
    return new FieldException(IssueCode.MAP_TYPE_COERCION_FAILED, "Value cannot be coerced");
  }
}
