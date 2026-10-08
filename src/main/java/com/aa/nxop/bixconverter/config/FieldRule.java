package com.aa.nxop.bixconverter.config;

import java.util.List;

public record FieldRule(
    List<Integer> parts,
    List<Transform> transforms,
    DataType type,
    String format,
    TargetPath path,
    boolean required,
    boolean allowEmpty,
    String defaultValue,
    Condition when) {

  public FieldRule {
    parts = List.copyOf(parts);
    transforms = List.copyOf(transforms);
  }
}
