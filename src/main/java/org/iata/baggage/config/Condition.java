package org.iata.baggage.config;

import java.util.regex.Pattern;

public record Condition(int part, Pattern pattern) {}
