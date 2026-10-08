package org.iata.baggage.model;

public record Metrics(double durationMs, int segmentCount, int mappedFieldCount, int warningCount) {}
