package com.aa.nxop.bixconverter.parser;

import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class TypeBParser {

  public static final String CHANGE_SEGMENT_CODE = "@CHANGE";

  private static final Pattern LINE_BREAK = Pattern.compile("\\r\\n|\\r|\\n");
  private static final Pattern SEGMENT_START = Pattern.compile("^\\.([A-Z0-9])(?:/(.*))?$");
  private static final Set<String> CHANGE_INDICATORS = Set.of("CHG", "DEL");

  public ParsedMessage parse(String rawMessage, String messageType) {
    String[] lines = LINE_BREAK.split(rawMessage, -1);
    List<Segment> segments = new ArrayList<>();
    Map<String, Integer> occurrences = new HashMap<>();
    String changeIndicator = null;
    boolean headerSeen = false;
    boolean ended = false;
    StringBuilder current = null;
    String currentCode = null;

    for (int i = 0; i < lines.length; i++) {
      String line = stripTrailingBlanks(lines[i]);
      if (line.isEmpty()) {
        continue;
      }
      rejectControlCharacters(line, i + 1);
      if (ended) {
        throw parseFailure("Content found after END line", i + 1);
      }
      if (!headerSeen) {
        if (!line.equals(messageType)) {
          throw parseFailure("Message header does not match declared message type", i + 1);
        }
        headerSeen = true;
      } else if (line.equals("END" + messageType)) {
        flush(segments, occurrences, currentCode, current);
        current = null;
        currentCode = null;
        ended = true;
      } else if (CHANGE_INDICATORS.contains(line) && segments.isEmpty() && current == null) {
        changeIndicator = line;
        segments.add(changeSegment(line, segments.size()));
      } else if (line.charAt(0) == '/' && current != null) {
        current.append(line);
      } else {
        var matcher = SEGMENT_START.matcher(line);
        if (!matcher.matches()) {
          throw parseFailure("Unrecognised line syntax", i + 1);
        }
        flush(segments, occurrences, currentCode, current);
        currentCode = "." + matcher.group(1);
        current = new StringBuilder(line);
      }
    }
    if (!headerSeen || !ended) {
      throw parseFailure("Message is missing header or END line", lines.length);
    }
    return new ParsedMessage(messageType, changeIndicator, segments);
  }

  private static Segment changeSegment(String indicator, int index) {
    return new Segment(CHANGE_SEGMENT_CODE, indicator, indicator, List.of(indicator), 1, index);
  }

  private static void flush(
      List<Segment> segments, Map<String, Integer> occurrences, String code, StringBuilder raw) {
    if (raw == null) {
      return;
    }
    String text = raw.toString();
    int slash = text.indexOf('/');
    String value = slash < 0 ? "" : text.substring(slash + 1);
    List<String> parts = Arrays.asList(value.split("/", -1));
    int occurrence = occurrences.merge(code, 1, Integer::sum);
    segments.add(new Segment(code, text, value, parts, occurrence, segments.size()));
  }

  private static String stripTrailingBlanks(String line) {
    int end = line.length();
    while (end > 0 && (line.charAt(end - 1) == ' ' || line.charAt(end - 1) == '\t')) {
      end--;
    }
    return line.substring(0, end);
  }

  private static void rejectControlCharacters(String line, int lineNumber) {
    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (c < 0x20 && c != '\t' || c == 0x7F) {
        throw parseFailure("Control character in message", lineNumber);
      }
    }
  }

  private static ConversionException parseFailure(String reason, int lineNumber) {
    Issue issue =
        Issue.error(IssueCode.TYPEB_PARSE_FAILED, reason + " at line " + lineNumber)
            .at(new Issue.SourceRef(null, null, lineNumber), null);
    return new ConversionException(issue);
  }
}
