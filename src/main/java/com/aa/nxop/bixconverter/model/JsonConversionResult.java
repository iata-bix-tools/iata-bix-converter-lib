package com.aa.nxop.bixconverter.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;

public record JsonConversionResult(
    boolean success,
    String messageType,
    TargetFormat targetFormat,
    String profile,
    String profileVersion,
    String schemaRef,
    boolean schemaValid,
    String payload,
    List<Issue> warnings,
    List<Issue> errors,
    Metrics metrics)
    implements ConversionResult {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  public JsonConversionResult {
    warnings = List.copyOf(warnings);
    errors = List.copyOf(errors);
  }

  /** Fresh JSON tree parsed from the serialized payload; null when there is no payload. */
  public JsonNode payloadTree() {
    if (payload == null) {
      return null;
    }
    try {
      return MAPPER.readTree(payload);
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }
}
