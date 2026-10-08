package com.aa.nxop.bixconverter.model;

import java.util.Map;

public record Issue(
    IssueCode code,
    Severity severity,
    Stage stage,
    String message,
    SourceRef source,
    TargetRef target,
    Map<String, String> details) {

  public Issue {
    details = details == null ? Map.of() : Map.copyOf(details);
  }

  public record SourceRef(String segmentCode, Integer occurrence, Integer sourceIndex) {}

  public record TargetRef(String path) {}

  public static Issue error(IssueCode code, String message) {
    return new Issue(code, Severity.ERROR, code.stage(), message, null, null, null);
  }

  public static Issue warning(IssueCode code, String message) {
    return new Issue(code, Severity.WARNING, code.stage(), message, null, null, null);
  }

  public Issue at(SourceRef newSource, String targetPath) {
    return new Issue(
        code,
        severity,
        stage,
        message,
        newSource,
        targetPath == null ? null : new TargetRef(targetPath),
        details);
  }

  public Issue asWarning() {
    return new Issue(code, Severity.WARNING, stage, message, source, target, details);
  }
}
