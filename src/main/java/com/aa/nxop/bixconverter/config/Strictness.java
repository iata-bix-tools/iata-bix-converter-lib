package com.aa.nxop.bixconverter.config;

public record Strictness(
    Policy unknownSegment, Policy duplicateSegment, Policy optionalCoercionFailure) {

  public static Strictness defaults() {
    return new Strictness(Policy.WARNING, Policy.ERROR, Policy.WARNING);
  }
}
