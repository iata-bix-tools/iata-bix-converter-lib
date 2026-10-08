package com.aa.nxop.bixconverter.parser;

import java.util.List;

public record ParsedMessage(String messageType, String changeIndicator, List<Segment> segments) {

  public ParsedMessage {
    segments = List.copyOf(segments);
  }
}
