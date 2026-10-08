package com.aa.nxop.bixconverter.config;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Slash-separated target path; a trailing "[]" marks a repeating node, "@name" an XML attribute. */
public record TargetPath(List<Step> steps, String attribute, String text) {

  private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_.-]*");

  public record Step(String name, boolean array) {}

  public TargetPath {
    steps = List.copyOf(steps);
  }

  public static TargetPath parse(String path) {
    if (path == null || path.isBlank() || path.startsWith("/") || path.endsWith("/")) {
      throw new IllegalArgumentException("invalid target path");
    }
    String[] tokens = path.split("/", -1);
    List<Step> steps = new ArrayList<>();
    String attribute = null;
    for (int i = 0; i < tokens.length; i++) {
      String token = tokens[i];
      if (token.startsWith("@")) {
        if (i != tokens.length - 1 || i == 0 || !NAME.matcher(token.substring(1)).matches()) {
          throw new IllegalArgumentException("invalid attribute segment in target path");
        }
        attribute = token.substring(1);
        continue;
      }
      boolean array = token.endsWith("[]");
      String name = array ? token.substring(0, token.length() - 2) : token;
      if (!NAME.matcher(name).matches()) {
        throw new IllegalArgumentException("invalid name segment in target path");
      }
      steps.add(new Step(name, array));
    }
    return new TargetPath(steps, attribute, path);
  }
}
