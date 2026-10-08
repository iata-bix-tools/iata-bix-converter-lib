package com.aa.nxop.bixconverter.config;

import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.aa.nxop.bixconverter.model.TargetFormat;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class RegistryLoader {

  static final String REGISTRY_RESOURCE = "config/registry.yaml";
  static final String CONFIG_ROOT = "config/";
  private static final String REGISTRY_SCHEMA = "config/schemas/registry.schema.json";

  public Registry loadBundled() {
    byte[] content;
    try (InputStream in = getClass().getClassLoader().getResourceAsStream(REGISTRY_RESOURCE)) {
      if (in == null) {
        throw new ConversionException(
            Issue.error(IssueCode.REGISTRY_LOAD_FAILED, "Bundled registry resource not found"));
      }
      content = in.readNBytes(ConfigReader.MAX_YAML_BYTES + 1);
    } catch (IOException e) {
      throw new ConversionException(
          Issue.error(IssueCode.REGISTRY_LOAD_FAILED, "Bundled registry could not be read"));
    }
    JsonNode doc;
    try {
      doc = ConfigReader.readYaml(content);
    } catch (IOException | RuntimeException e) {
      throw new ConversionException(
          Issue.error(IssueCode.REGISTRY_LOAD_FAILED, "Bundled registry could not be parsed"));
    }
    List<String> findings = ConfigReader.validate(doc, REGISTRY_SCHEMA);
    if (!findings.isEmpty()) {
      throw registryInvalid("Registry does not conform to the registry schema");
    }
    return build(doc);
  }

  private static Registry build(JsonNode doc) {
    Map<String, Registry.Entry> entries = new HashMap<>();
    doc.get("registry")
        .fields()
        .forEachRemaining(e -> entries.put(e.getKey(), entry(e.getKey(), e.getValue())));
    return new Registry(entries);
  }

  private static Registry.Entry entry(String messageType, JsonNode node) {
    List<Registry.RegistryProfile> profiles = new ArrayList<>();
    Set<String> names = new HashSet<>();
    for (JsonNode p : node.path("profiles")) {
      String name = p.get("name").asText();
      String path = p.get("path").asText();
      if (!names.add(name)) {
        throw registryInvalid("Duplicate profile name in registry for " + messageType);
      }
      if (!path.startsWith(CONFIG_ROOT) || path.contains("..") || path.endsWith("/")) {
        throw registryInvalid("Registry profile path is outside the approved root");
      }
      profiles.add(
          new Registry.RegistryProfile(
              name, TargetFormat.valueOf(p.get("targetFormat").asText().toUpperCase(Locale.ROOT)), path));
    }
    Map<TargetFormat, String> defaults = new EnumMap<>(TargetFormat.class);
    node.path("defaultProfiles")
        .fields()
        .forEachRemaining(
            d -> {
              TargetFormat format = TargetFormat.valueOf(d.getKey().toUpperCase(Locale.ROOT));
              boolean declared =
                  profiles.stream()
                      .anyMatch(
                          p -> p.name().equals(d.getValue().asText()) && p.targetFormat() == format);
              if (!declared) {
                throw registryInvalid("Default profile is not declared for " + messageType);
              }
              defaults.put(format, d.getValue().asText());
            });
    return new Registry.Entry(defaults, profiles);
  }

  private static ConversionException registryInvalid(String message) {
    return new ConversionException(Issue.error(IssueCode.REGISTRY_INVALID, message));
  }
}
