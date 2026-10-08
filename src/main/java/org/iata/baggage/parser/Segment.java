package org.iata.baggage.parser;

import java.util.List;

public record Segment(
    String code, String raw, String value, List<String> parts, int occurrence, int sourceIndex) {

  public Segment {
    parts = List.copyOf(parts);
  }
}
