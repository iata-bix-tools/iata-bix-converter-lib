package com.aa.nxop.bixconverter;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

/**
 * Runtime limits and environment for a {@link BixConverter}.
 *
 * @param maxInputChars maximum accepted raw message length
 * @param maxSchemaFindings maximum number of schema validation findings reported
 * @param clock used to infer the year of Type-B day/month dates
 * @param allowedConfigRoots when non-empty, explicit configuration paths must be inside one root
 */
public record ConverterOptions(
    int maxInputChars, int maxSchemaFindings, Clock clock, List<Path> allowedConfigRoots) {

  public ConverterOptions {
    allowedConfigRoots = List.copyOf(allowedConfigRoots);
  }

  public static ConverterOptions defaults() {
    return new ConverterOptions(1_000_000, 20, Clock.systemUTC(), List.of());
  }

  public ConverterOptions withClock(Clock newClock) {
    return new ConverterOptions(maxInputChars, maxSchemaFindings, newClock, allowedConfigRoots);
  }

  public ConverterOptions withAllowedConfigRoots(List<Path> roots) {
    return new ConverterOptions(maxInputChars, maxSchemaFindings, clock, roots);
  }
}
