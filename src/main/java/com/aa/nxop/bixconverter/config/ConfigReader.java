package com.aa.nxop.bixconverter.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.yaml.snakeyaml.LoaderOptions;

/** Safe YAML loading (no aliases, bounded size and depth) and bundled config-schema checks. */
final class ConfigReader {

  static final int MAX_YAML_BYTES = 1_048_576;

  private static final ObjectMapper YAML = createYamlMapper();
  private static final JsonSchemaFactory SCHEMA_FACTORY =
      JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
  private static final ConcurrentMap<String, JsonSchema> SCHEMAS = new ConcurrentHashMap<>();

  private ConfigReader() {}

  private static ObjectMapper createYamlMapper() {
    LoaderOptions options = new LoaderOptions();
    options.setMaxAliasesForCollections(0);
    options.setAllowRecursiveKeys(false);
    options.setCodePointLimit(MAX_YAML_BYTES);
    options.setNestingDepthLimit(30);
    return new ObjectMapper(YAMLFactory.builder().loaderOptions(options).build());
  }

  static JsonNode readYaml(byte[] content) throws IOException {
    if (content.length > MAX_YAML_BYTES) {
      throw new IOException("YAML document too large");
    }
    return YAML.readTree(content);
  }

  /** Returns validation findings as "path: message" strings; empty when valid. */
  static List<String> validate(JsonNode document, String bundledSchemaResource) {
    JsonSchema schema = SCHEMAS.computeIfAbsent(bundledSchemaResource, ConfigReader::loadSchema);
    List<String> findings = new ArrayList<>();
    for (ValidationMessage message : schema.validate(document)) {
      findings.add(message.getInstanceLocation() + ": " + message.getMessage());
    }
    findings.sort(String::compareTo);
    return findings;
  }

  private static JsonSchema loadSchema(String resource) {
    try (InputStream in = ConfigReader.class.getClassLoader().getResourceAsStream(resource)) {
      if (in == null) {
        throw new IllegalStateException("Bundled config schema missing: " + resource);
      }
      return SCHEMA_FACTORY.getSchema(in);
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }
}
