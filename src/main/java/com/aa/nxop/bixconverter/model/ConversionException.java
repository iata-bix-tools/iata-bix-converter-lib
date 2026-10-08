package com.aa.nxop.bixconverter.model;

import java.util.List;

public class ConversionException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final transient List<Issue> issues;

  public ConversionException(Issue issue) {
    this(List.of(issue));
  }

  public ConversionException(List<Issue> issues) {
    super(issues.isEmpty() ? "conversion failed" : issues.get(0).code().name());
    this.issues = List.copyOf(issues);
  }

  public List<Issue> issues() {
    return issues;
  }
}
