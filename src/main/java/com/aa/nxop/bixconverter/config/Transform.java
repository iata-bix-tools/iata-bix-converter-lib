package com.aa.nxop.bixconverter.config;

import java.util.Map;
import java.util.regex.Pattern;

public record Transform(
    Kind kind, int first, int second, String text, Pattern pattern, Map<String, String> mapping) {

  public enum Kind {
    TRIM,
    UPPER,
    SUBSTRING,
    PAD_LEFT,
    REPLACE,
    EXTRACT,
    MAP
  }

  public Transform {
    mapping = mapping == null ? Map.of() : Map.copyOf(mapping);
  }
}
