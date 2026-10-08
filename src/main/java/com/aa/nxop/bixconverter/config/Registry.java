package com.aa.nxop.bixconverter.config;

import com.aa.nxop.bixconverter.model.TargetFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public record Registry(Map<String, Entry> entries) {

  public record Entry(Map<TargetFormat, String> defaults, List<RegistryProfile> profiles) {

    public Optional<RegistryProfile> find(String name) {
      return profiles.stream().filter(p -> p.name().equals(name)).findFirst();
    }
  }

  public record RegistryProfile(String name, TargetFormat targetFormat, String path) {}

  public Registry {
    entries = Map.copyOf(entries);
  }
}
