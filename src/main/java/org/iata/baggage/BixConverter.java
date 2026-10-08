package org.iata.baggage;

import org.iata.baggage.builder.JsonBuilder;
import org.iata.baggage.builder.XmlBuilder;
import org.iata.baggage.config.MappingProfile;
import org.iata.baggage.config.ProfileRepository;
import org.iata.baggage.mapping.MappedDocument;
import org.iata.baggage.mapping.MappingEngine;
import org.iata.baggage.model.ConversionException;
import org.iata.baggage.model.Issue;
import org.iata.baggage.model.IssueCode;
import org.iata.baggage.model.JsonConversionResult;
import org.iata.baggage.model.Metrics;
import org.iata.baggage.model.Severity;
import org.iata.baggage.model.TargetFormat;
import org.iata.baggage.model.XmlConversionResult;
import org.iata.baggage.parser.ParsedMessage;
import org.iata.baggage.parser.TypeBParser;
import org.iata.baggage.validation.JsonSchemaValidator;
import org.iata.baggage.validation.SchemaResources;
import org.iata.baggage.validation.XmlSchemaValidator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Thread-safe converter from RP1745 Type-B baggage messages to schema-valid BIX XML or JSON. */
public final class BixConverter {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final ConverterOptions options;
  private final ProfileRepository profiles;
  private final TypeBParser parser = new TypeBParser();
  private final MappingEngine engine;
  private final XmlBuilder xmlBuilder = new XmlBuilder();
  private final JsonBuilder jsonBuilder = new JsonBuilder();
  private final XmlSchemaValidator xmlValidator;
  private final JsonSchemaValidator jsonValidator;

  public BixConverter() {
    this(ConverterOptions.defaults());
  }

  public BixConverter(ConverterOptions options) {
    this.options = options;
    this.profiles = new ProfileRepository(options);
    this.engine = new MappingEngine(options.clock());
    this.xmlValidator = new XmlSchemaValidator(options.maxSchemaFindings());
    this.jsonValidator = new JsonSchemaValidator(options.maxSchemaFindings());
  }

  /**
   * Converts a Type-B message to schema-validated BIX XML.
   *
   * @param rawMessage the raw Type-B message text
   * @param messageType the message type, for example {@code BSM} or {@code BPM}
   * @param profileName optional registry profile name; ignored when {@code configPath} is present
   * @param configPath optional explicit mapping profile path, subject to {@link ConverterOptions}
   * @return a result carrying the payload on success, otherwise structured errors; never throws
   *     for message content problems
   */
  public XmlConversionResult convertTypeBToXml(
      String rawMessage,
      String messageType,
      Optional<String> profileName,
      Optional<Path> configPath) {
    Outcome o = run(rawMessage, messageType, profileName, configPath, TargetFormat.XML);
    return new XmlConversionResult(
        o.success(),
        o.messageType(),
        TargetFormat.XML,
        o.profileName(),
        o.profileVersion(),
        o.schemaRef(),
        o.success(),
        o.payload(),
        o.warnings(),
        o.errors(),
        o.metrics());
  }

  /**
   * Converts a Type-B message to schema-validated BIX JSON.
   *
   * @param rawMessage the raw Type-B message text
   * @param messageType the message type, for example {@code BSM} or {@code BPM}
   * @param profileName optional registry profile name; ignored when {@code configPath} is present
   * @param configPath optional explicit mapping profile path, subject to {@link ConverterOptions}
   * @return a result carrying the payload on success, otherwise structured errors; never throws
   *     for message content problems
   */
  public JsonConversionResult convertTypeBToJson(
      String rawMessage,
      String messageType,
      Optional<String> profileName,
      Optional<Path> configPath) {
    Outcome o = run(rawMessage, messageType, profileName, configPath, TargetFormat.JSON);
    return new JsonConversionResult(
        o.success(),
        o.messageType(),
        TargetFormat.JSON,
        o.profileName(),
        o.profileVersion(),
        o.schemaRef(),
        o.success(),
        o.payload(),
        o.warnings(),
        o.errors(),
        o.metrics());
  }

  private record Outcome(
      boolean success,
      String messageType,
      String profileName,
      String profileVersion,
      String schemaRef,
      String payload,
      List<Issue> warnings,
      List<Issue> errors,
      Metrics metrics) {}

  private Outcome run(
      String rawMessage,
      String messageType,
      Optional<String> profileName,
      Optional<Path> configPath,
      TargetFormat format) {
    long start = System.nanoTime();
    String type = messageType == null ? null : messageType.trim().toUpperCase(Locale.ROOT);
    List<Issue> warnings = new ArrayList<>();
    List<Issue> errors = new ArrayList<>();
    MappingProfile profile = null;
    ParsedMessage parsed = null;
    MappedDocument mapped = null;
    String payload = null;
    try {
      validateInput(rawMessage, type);
      if (!profiles.supports(type)) {
        throw new ConversionException(
            Issue.error(IssueCode.MESSAGE_TYPE_UNSUPPORTED, "Message type is not supported"));
      }
      profile =
          profiles.resolve(
              type,
              format,
              profileName == null ? null : profileName.orElse(null),
              configPath == null ? null : configPath.map(Path::toString).orElse(null),
              warnings);
      if (!SchemaResources.exists(profile.schemaRef())) {
        throw new ConversionException(
            Issue.error(
                IssueCode.SCHEMA_RESOURCE_NOT_FOUND, "Referenced schema resource was not found"));
      }
      parsed = parser.parse(rawMessage, type);
      mapped = engine.map(parsed, profile);
      warnings.addAll(mapped.warnings());
      payload = format == TargetFormat.XML ? buildXml(mapped, profile) : buildJson(mapped, profile);
    } catch (ConversionException e) {
      payload = null;
      split(e.issues(), warnings, errors);
    } catch (RuntimeException e) {
      payload = null;
      errors.add(
          Issue.error(
              IssueCode.INTERNAL_ERROR, "Unexpected failure: " + e.getClass().getSimpleName()));
    }
    boolean success = errors.isEmpty() && payload != null;
    Metrics metrics =
        new Metrics(
            (System.nanoTime() - start) / 1_000_000.0,
            parsed == null ? 0 : parsed.segments().size(),
            mapped == null ? 0 : mapped.mappedFieldCount(),
            warnings.size());
    return new Outcome(
        success,
        type,
        profile == null ? null : profile.name(),
        profile == null ? null : profile.mappingVersion(),
        profile == null ? null : profile.schemaRef(),
        success ? payload : null,
        warnings,
        errors,
        metrics);
  }

  private void validateInput(String rawMessage, String type) {
    if (type == null || type.isEmpty()) {
      throw new ConversionException(
          Issue.error(IssueCode.MESSAGE_TYPE_REQUIRED, "Message type is required"));
    }
    if (rawMessage == null || rawMessage.isBlank()) {
      throw new ConversionException(
          Issue.error(IssueCode.INPUT_NULL_OR_EMPTY, "Raw message is null or empty"));
    }
    if (rawMessage.length() > options.maxInputChars()) {
      throw new ConversionException(
          Issue.error(IssueCode.INPUT_TOO_LARGE, "Raw message exceeds the configured maximum"));
    }
  }

  private String buildXml(MappedDocument mapped, MappingProfile profile) {
    String xml = xmlBuilder.build(mapped.root(), profile);
    failOnFindings(xmlValidator.validate(xml, profile.schemaRef()));
    return xml;
  }

  private String buildJson(MappedDocument mapped, MappingProfile profile) {
    ObjectNode tree = jsonBuilder.build(mapped.root());
    failOnFindings(jsonValidator.validate(tree, profile.schemaRef()));
    try {
      return MAPPER.writeValueAsString(tree);
    } catch (JsonProcessingException e) {
      throw new ConversionException(
          Issue.error(IssueCode.JSON_BUILD_FAILED, "JSON serialization failed"));
    }
  }

  private static void failOnFindings(List<Issue> findings) {
    if (!findings.isEmpty()) {
      throw new ConversionException(findings);
    }
  }

  private static void split(List<Issue> issues, List<Issue> warnings, List<Issue> errors) {
    for (Issue issue : issues) {
      (issue.severity() == Severity.WARNING ? warnings : errors).add(issue);
    }
  }
}
