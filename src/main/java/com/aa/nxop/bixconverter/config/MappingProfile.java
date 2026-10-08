package com.aa.nxop.bixconverter.config;

import com.aa.nxop.bixconverter.model.TargetFormat;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record MappingProfile(
    String name,
    String messageType,
    TargetFormat targetFormat,
    String schemaRef,
    String mappingVersion,
    XmlRoot xmlRoot,
    Strictness strictness,
    List<ConstantRule> constants,
    Map<String, SegmentRule> segments) {

  public MappingProfile {
    constants = List.copyOf(constants);
    segments = Collections.unmodifiableMap(new LinkedHashMap<>(segments));
  }
}
