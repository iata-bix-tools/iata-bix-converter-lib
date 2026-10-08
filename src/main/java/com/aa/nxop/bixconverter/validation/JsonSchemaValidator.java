package com.aa.nxop.bixconverter.validation;

import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.aa.nxop.bixconverter.model.Severity;
import com.fasterxml.jackson.databind.JsonNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class JsonSchemaValidator {

  private static final String IATA_SCHEMA_PREFIX = "https://standards-test.developer.iata.org/";

  private static final JsonSchemaFactory FACTORY =
      JsonSchemaFactory.getInstance(
          SpecVersion.VersionFlag.V202012,
          builder ->
              builder.schemaMappers(
                  mappers -> mappers.mapPrefix(IATA_SCHEMA_PREFIX, "classpath:schemas/json/")));

  private final int maxFindings;
  private final Map<String, JsonSchema> schemas = new ConcurrentHashMap<>();

  public JsonSchemaValidator(int maxFindings) {
    this.maxFindings = maxFindings;
  }

  /** Returns validation findings; empty when the document conforms. */
  public List<Issue> validate(JsonNode document, String schemaRef) {
    JsonSchema schema = schemas.get(schemaRef);
    if (schema == null) {
      if (!SchemaResources.exists(schemaRef)) {
        throw SchemaResources.notFound();
      }
      schema =
          schemas.computeIfAbsent(
              schemaRef, ref -> FACTORY.getSchema(SchemaLocation.of("classpath:" + ref)));
    }
    List<ValidationMessage> messages = new ArrayList<>(schema.validate(document));
    messages.sort(
        java.util.Comparator.comparing((ValidationMessage m) -> m.getInstanceLocation().toString())
            .thenComparing(ValidationMessage::getMessage));
    List<Issue> findings = new ArrayList<>();
    for (ValidationMessage m : messages) {
      if (findings.size() >= maxFindings) {
        break;
      }
      findings.add(
          new Issue(
              IssueCode.SCHEMA_VALIDATION_FAILED,
              Severity.ERROR,
              IssueCode.SCHEMA_VALIDATION_FAILED.stage(),
              m.getMessage(),
              null,
              new Issue.TargetRef(m.getInstanceLocation().toString()),
              null));
    }
    return findings;
  }
}
