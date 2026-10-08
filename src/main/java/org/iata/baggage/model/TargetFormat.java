package org.iata.baggage.model;

import java.util.Locale;

public enum TargetFormat {
  XML,
  JSON;

  public String wireName() {
    return name().toLowerCase(Locale.ROOT);
  }
}
