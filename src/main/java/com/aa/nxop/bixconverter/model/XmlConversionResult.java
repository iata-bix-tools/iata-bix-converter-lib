package com.aa.nxop.bixconverter.model;

import java.util.List;

public record XmlConversionResult(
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

  public XmlConversionResult {
    warnings = List.copyOf(warnings);
    errors = List.copyOf(errors);
  }
}
