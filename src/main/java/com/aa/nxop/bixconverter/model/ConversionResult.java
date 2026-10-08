package com.aa.nxop.bixconverter.model;

import java.util.List;

public interface ConversionResult {

  boolean success();

  String messageType();

  TargetFormat targetFormat();

  String profile();

  String profileVersion();

  String schemaRef();

  boolean schemaValid();

  /** Serialized payload; null whenever {@link #success()} is false. */
  String payload();

  List<Issue> warnings();

  List<Issue> errors();

  Metrics metrics();
}
