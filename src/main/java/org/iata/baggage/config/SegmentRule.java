package org.iata.baggage.config;

import java.util.List;

public record SegmentRule(
    String code, Cardinality cardinality, boolean required, List<FieldRule> fields) {

  public SegmentRule {
    fields = List.copyOf(fields);
  }
}
