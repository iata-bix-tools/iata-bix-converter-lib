# Coding-Ready Specification: IATA Baggage Message Conversion Library

## Metadata

- **Status:** Draft for engineering implementation
- **Source requirement:** `Requirement Specification- IATA Baggage Message Conversion Library.docx`
- **Prepared:** 2026-10-08
- **Required deliverable variants:** Java, C#/.NET, Python
- **Source standard:** IATA RP1745 Type-B baggage messages
- **Target standard:** IATA RP1755 / BIX XML and JSON
- **Pending inputs:** Authoritative XML Schema, authoritative JSON Schema, and representative Type-B/XML/JSON sample messages

## 1. Problem Statement

Consumers need a platform-agnostic library that converts IATA Type-B baggage messages into schema-valid BIX XML or JSON without embedding airline-specific field mappings in code. The implementation must provide native SDKs for Java, C#/.NET, and Python with the same observable behavior, public contracts, configuration model, result semantics, and error taxonomy.

## 2. Goals

1. Convert supported RP1745 Type-B messages to RP1755/BIX XML.
2. Convert supported RP1745 Type-B messages to schema-conformant JSON.
3. Resolve mappings through externally maintained YAML profiles.
4. Validate every successful output against the bundled target schema before returning it.
5. Expose structured, cross-language result and error contracts.
6. Permit new message types, schema versions, and airline variants through configuration rather than engine changes, where the parser primitives already support the source syntax.
7. Achieve typical single-message conversion below 10 ms after configuration and schema resources are loaded.

## 3. Non-Goals

- XML-to-Type-B, JSON-to-Type-B, XML-to-JSON, and JSON-to-XML conversion are not part of the confirmed scope.
- Transport concerns such as HTTP endpoints, queues, Kafka, persistence, retries, or orchestration are not part of this library.
- Editing, repairing, or enriching invalid source messages from external systems is not part of the confirmed scope.
- Defining or modifying IATA standards is not part of this implementation.
- The library does not infer airline-specific mappings when a profile is absent.

## 4. Users and Scenarios

### Users

- Application developers embedding conversion into airline or airport systems.
- Integration engineers maintaining airline-specific mapping profiles.
- Test engineers validating Type-B to BIX transformations.
- Package maintainers publishing native artifacts.

### Primary scenarios

1. Convert a BSM using the bundled default XML profile.
2. Convert a BPM using an explicitly named JSON profile.
3. Convert using an explicit YAML file that overrides registry lookup.
4. Load multiple airline-specific profiles for the same message type.
5. Return a valid payload with non-fatal mapping warnings.
6. Reject an invalid source, configuration, mapping, or output with a structured error.

## 5. Confirmed Scope and Supported Message Types

The registry must support these message-type keys:

`BSM`, `BPM`, `BCM`, `BMM`, `BTM`, `BUM`, `BNS`, `BRQ`

Support for a key means the registry can resolve profiles for it. A message type is conversion-ready only when a valid target-format profile, compatible schema, and conformance fixtures are present.

## 6. Assumptions

The following are implementation assumptions and must be confirmed before release:

- Input and output strings use UTF-8 when crossing byte-oriented boundaries.
- `configPath`, when supplied, takes precedence over `profileName`.
- A profile is target-format-specific even if an entry contains both `xmlPath` and `jsonPath`.
- A missing optional source field produces no target node unless the mapping explicitly defines a default.
- Warnings do not make `success` false unless schema validation or another fatal rule fails.
- The result payload is absent on failure to prevent consumers from using unvalidated output.
- Unknown Type-B segments are warnings by default, with profile-level strict mode available only if approved.
- Duplicate segments are preserved in source order and require explicit cardinality rules in the mapping profile.

## 7. Open Questions and Implementation Impact

1. **Exact RP1745 tokenization rules and delimiters:** Blocks parser implementation and malformed-message tests.
2. **Authoritative XSD and JSON Schema versions:** Blocks final builders, validation, package resources, and compatibility tests.
3. **JSON path notation:** The source example resembles JSONPath, while the requirement also says JSON Pointer. One canonical notation must be selected.
4. **XML namespace behavior:** Prefixes, default namespace, element qualification, attribute qualification, and root element must come from the XSD.
5. **Field cardinality and repeated segment behavior:** Blocks deterministic array/list handling.
6. **Composite field decomposition:** Delimiters, fixed positions, trimming, and missing-part policy must be defined per mapping.
7. **Profile precedence when both `profileName` and `configPath` are supplied:** This draft recommends `configPath` wins and emits a warning.
8. **Default profile declaration:** Registry syntax needs an explicit `default: true` or `defaultProfile` value. First-entry-wins is prohibited.
9. **Strictness policy:** Decide whether unknown fields, unused mappings, coercion loss, and optional invalid values are warnings or fatal.
10. **Schema license and redistribution:** Must be cleared before bundling schemas in Maven, NuGet, and PyPI packages.
11. **Thread-safe cache refresh:** Confirm whether runtime reload/invalidation is required. If not, profiles are immutable after first load.
12. **Security constraints:** Maximum input size, YAML size, nesting depth, alias expansion, and allowed filesystem roots must be approved.

## 8. Functional Requirements

### FR-001 Public conversion APIs

Each SDK must expose two logically equivalent methods:

```text
convertTypeBToXml(rawMessage, messageType, profileName?, configPath?) -> XmlConversionResult
convertTypeBToJson(rawMessage, messageType, profileName?, configPath?) -> JsonConversionResult
```

Rules:

- `rawMessage` and `messageType` are required.
- `messageType` is normalized only according to an approved rule. Recommended: trim and uppercase ASCII.
- XML and JSON are distinct entry points.
- No API may return unvalidated output as successful.
- Language-specific exceptions may exist for catastrophic runtime failures, but all expected domain failures must be represented by the structured result contract.


### FR-001A Language-specific public surfaces

The three variants must expose equivalent public operations using idiomatic language conventions.

**Java**

```java
XmlConversionResult convertTypeBToXml(
    String rawMessage,
    String messageType,
    Optional<String> profileName,
    Optional<Path> configPath);

JsonConversionResult convertTypeBToJson(
    String rawMessage,
    String messageType,
    Optional<String> profileName,
    Optional<Path> configPath);
```

**C#/.NET**

```csharp
XmlConversionResult ConvertTypeBToXml(
    string rawMessage,
    string messageType,
    string? profileName = null,
    string? configPath = null);

JsonConversionResult ConvertTypeBToJson(
    string rawMessage,
    string messageType,
    string? profileName = null,
    string? configPath = null);
```

**Python**

```python
def convert_type_b_to_xml(
    raw_message: str,
    message_type: str,
    profile_name: str | None = None,
    config_path: str | None = None,
) -> XmlConversionResult: ...

def convert_type_b_to_json(
    raw_message: str,
    message_type: str,
    profile_name: str | None = None,
    config_path: str | None = None,
) -> JsonConversionResult: ...
```

These signatures are recommended public surfaces. Exact namespaces, package names, supported runtime versions, synchronous/asynchronous policy, and dependency choices remain release decisions and must be documented without changing contract semantics.

### FR-002 Profile resolution

Resolution order:

1. If `configPath` is non-empty, load that file.
2. Else if `profileName` is non-empty, resolve `(messageType, profileName)` through the registry.
3. Else resolve the explicit default profile for `messageType` and target format.
4. If resolution is ambiguous or absent, fail.

The resolved profile must match the requested message type and target format.

### FR-003 Type-B parsing

The parser must:

- Accept the raw message as a string.
- Identify the declared or inferred message envelope only as specified by RP1745 fixtures.
- Tokenize source content into ordered segment occurrences.
- Preserve raw segment text, segment code, parsed value, and source position.
- Distinguish malformed syntax from an unknown but syntactically valid segment.
- Avoid silently dropping data.

Recommended internal model:

```json
{
  "messageType": "BSM",
  "segments": [
    {
      "code": ".N",
      "raw": ".N/0220588615021",
      "value": "0220588615021",
      "occurrence": 1,
      "sourceIndex": 0
    }
  ]
}
```

### FR-004 Mapping execution

For each parsed segment occurrence, the engine must:

1. Locate the mapping rule by segment code and applicable occurrence/cardinality rule.
2. Parse composite subfields when configured.
3. Apply trimming and normalization only when declared.
4. Coerce to the declared target type.
5. Write the value to the configured XML or JSON target path.
6. Record field-level warnings with source code and target path.
7. Retain deterministic source order when creating repeated target values.

A profile must not execute arbitrary code, expressions, scripts, network access, or environment expansion.

### FR-005 Required fields

- `required: true` means at least one valid mapped value must be produced for that rule.
- A missing required source field is fatal.
- A present but empty required field is fatal unless the profile explicitly permits empty.
- A coercion failure on a required field is fatal.
- A coercion failure on an optional field follows the approved strictness policy. Recommended default: warning and omit the target node.

### FR-006 XML building

The XML builder must:

- Create the schema-defined root and namespace declarations.
- Create intermediate elements as required by the configured path.
- Distinguish elements from attributes.
- Preserve schema-required element order.
- Escape XML characters safely.
- Reject paths that cannot be represented under the selected schema.
- Serialize deterministically for the same input, profile, and schema version.

### FR-007 JSON building

The JSON builder must:

- Create objects and arrays according to the mapping and JSON Schema.
- Emit JSON primitives using their declared types rather than stringifying all values.
- Handle repeated values deterministically.
- Reject incompatible path/container collisions such as treating the same node as both scalar and object.
- Serialize valid JSON with stable semantic content. Property order must not be used as a conformance requirement unless explicitly approved.

### FR-008 Schema validation

- XML output must be validated against the profile-selected bundled XSD.
- JSON output must be validated against the profile-selected bundled JSON Schema.
- Validation occurs after mapping and before success is returned.
- All useful validation findings should be collected up to a configurable safe maximum.
- A schema-invalid output is a failed conversion.
- Validation findings must include a target path or line/column where the validator provides it.

### FR-009 Registry

Recommended registry contract:

```yaml
schemaVersion: "1.0.0"
registry:
  BSM:
    defaultProfiles:
      xml: BSM_default_xml
      json: BSM_default_json
    profiles:
      - name: BSM_default_xml
        targetFormat: xml
        path: config/bsm_default_xml.yaml
      - name: BSM_default_json
        targetFormat: json
        path: config/bsm_default_json.yaml
```

Registry validation must reject duplicate names within a message type, missing defaults, duplicate defaults, unsupported formats, empty paths, and references outside approved package/configuration roots.

### FR-010 Profile contract

Recommended profile structure:

```yaml
schemaVersion: "1.0.0"
profile: BSM_default_xml
messageType: BSM
sourceStandard: RP1745
targetStandard: RP1755
targetFormat: xml
schemaRef: schemas/bix-baggage-v3.xsd
mappingVersion: "1.0.0"
compatibleRpVersions:
  - "1745"
strictness:
  unknownSegment: warning
  optionalCoercionFailure: warning
segments:
  - code: ".N"
    name: BagTagNumber
    xmlPath: "/BaggageMessage/Baggage/BagTagNumber"
    dataType: string
    required: true
    cardinality: one
```

The YAML profile schema must itself be bundled and validated before a profile enters the cache.

### FR-011 Configuration caching

- Parsed and validated profiles must be cached in memory.
- Cache identity must include enough information to avoid collisions between message type, profile name, target format, version, and explicit paths.
- Conversion must perform no file I/O after required resources are cached.
- Cached profile objects must be immutable to callers.
- Concurrent reads must be safe.
- A failed load must not poison a valid existing entry.

### FR-012 Structured result contract

Recommended common result shape:

```json
{
  "success": true,
  "messageType": "BSM",
  "targetFormat": "json",
  "profile": "BSM_default_json",
  "profileVersion": "1.0.0",
  "schemaRef": "schemas/bix-baggage-v3.schema.json",
  "schemaValid": true,
  "payload": {},
  "warnings": [],
  "errors": [],
  "metrics": {
    "durationMs": 1.7,
    "segmentCount": 8,
    "mappedFieldCount": 7,
    "warningCount": 1
  }
}
```

For XML, `payload` is a string. For JSON, SDKs may expose a native JSON object plus a serialized accessor, but cross-SDK conformance tests must compare canonical serialized JSON semantics.

### FR-013 Structured issue contract

```json
{
  "code": "MAP_REQUIRED_FIELD_MISSING",
  "severity": "error",
  "stage": "mapping",
  "message": "Required Type-B segment .N was not present.",
  "source": {
    "segmentCode": ".N",
    "occurrence": null,
    "sourceIndex": null
  },
  "target": {
    "path": "$.baggage.bagTagNumber"
  },
  "details": {},
  "cause": null
}
```

`message` is diagnostic, not a stable machine contract. Consumers must branch on `code` and `severity`.

## 9. Business Rules

| ID | Rule |
|---|---|
| BR-001 | Only a profile matching the requested `messageType` and target format may be used. |
| BR-002 | An explicit configuration path overrides registry lookup. |
| BR-003 | A default profile must be explicitly declared per message type and target format. |
| BR-004 | Every successful response must be schema-valid. |
| BR-005 | Missing or invalid required mappings fail the conversion. |
| BR-006 | Unknown source segments must never be silently treated as mapped. |
| BR-007 | Profile and registry files must be validated before use. |
| BR-008 | Mapping behavior must be deterministic for equal input, profile, schema, and SDK version. |
| BR-009 | New profiles may add new variants without code changes only when existing parser and builder primitives can express them. |
| BR-010 | Mapping and schema versions must be returned in conversion metadata. |
| BR-011 | Schema, registry, and profile version compatibility must be checked before parsing the message. |
| BR-012 | A failure returns no usable payload. |
| BR-013 | Warnings may accompany success; errors may not. |
| BR-014 | Relative resource paths are resolved from a documented package or configuration root, never the process working directory implicitly. |

## 10. Data Behavior

### Null, absent, empty, and default values

- **Absent source field:** No target value unless a declared default applies.
- **Empty source value:** Distinct from absent; validate against `allowEmpty` and target schema.
- **Null JSON value:** Emit only when the mapping explicitly requests null and the JSON Schema permits it.
- **Empty XML element:** Emit only when explicitly configured and schema-valid.
- **Default:** Apply only when declared in the mapping, and record a warning or provenance entry based on approved policy.

### Type coercion

Supported primitive coercions should be explicitly limited to:

- string
- integer
- decimal
- boolean
- date
- date-time
- object/composite

Locale-dependent parsing is prohibited. Number formats, decimal separator, date patterns, timezone behavior, rounding, and overflow handling must be profile-declared or fixed by the shared contract.

### Repetitions and collisions

- Repeated source segments require `cardinality: many` or an explicit occurrence selector.
- Writing two scalar values to the same scalar target path is fatal unless an overwrite rule is explicitly approved.
- Object/scalar and array/scalar path collisions are fatal.
- Duplicate identical source segments remain distinct occurrences unless a declared deduplication rule exists.

### Determinism

The same library version, input, registry, profile, and schema resources must produce equivalent payloads, warnings, and errors across all SDKs, excluding duration and stack/cause text.

## 11. Integrations and Packaging


### Required implementation deliverables

The product must be delivered as three independently consumable, production-ready SDK variants built from one shared behavioral contract:

1. **Java SDK**
   - Published as a Maven-compatible JAR.
   - Provides idiomatic Java APIs, immutable result models, and thread-safe shared caches.
   - Includes all approved schemas, default registry entries, YAML profiles, and conformance fixtures as classpath resources.
   - Includes API documentation, package installation instructions, a runnable conversion example, and unit/integration tests.

2. **C#/.NET SDK**
   - Published as a NuGet package.
   - Provides idiomatic C# APIs, nullable-reference annotations, immutable or read-only result models, and thread-safe shared caches.
   - Includes all approved schemas, default registry entries, YAML profiles, and conformance fixtures as embedded or packaged resources.
   - Includes XML documentation, package installation instructions, a runnable conversion example, and unit/integration tests.

3. **Python SDK**
   - Published as a PyPI-compatible wheel and source distribution.
   - Provides typed Python APIs, immutable/read-only result models where practical, and thread-safe cache behavior for concurrent callers.
   - Includes all approved schemas, default registry entries, YAML profiles, and conformance fixtures as package data.
   - Includes API documentation, package installation instructions, a runnable conversion example, type information, and unit/integration tests.

### Common deliverable contents

Each variant must include:

- Source code and reproducible build configuration.
- Public API implementation for Type-B to XML and Type-B to JSON.
- Type-B parser, registry, YAML loader, profile cache, mapping engine, XML builder, JSON builder, and schema validators.
- Structured result, warning, and error models matching the shared contract.
- Bundled schemas, profile schema, default profiles, and registry.
- Automated unit, contract, integration, security, concurrency, packaging, and performance tests.
- Generated API documentation and a minimal runnable example for XML and JSON conversion.
- Third-party dependency manifest and license notices.
- CI-ready commands for build, test, package, and conformance execution.

### Cross-language parity rule

Language conventions may change naming and type syntax, but must not change behavior. The three variants must use the same:

- Message-type support and mapping semantics.
- Profile-resolution precedence.
- Stable error and warning codes.
- Required-field, coercion, cardinality, and collision rules.
- Schema-validation success criteria.
- Conformance fixtures and expected semantic outputs.
- Version-compatibility policy.


### Bundled resources

Each native package must contain:

- XML Schema resources.
- JSON Schema resources.
- YAML profile schema.
- Default registry.
- Bundled default XML and JSON profiles.
- Conformance fixture manifest.
- Version/compatibility metadata.

### Native distribution

- Java: Maven artifact.
- .NET: NuGet package.
- Python: PyPI package.

### External configuration

Consumers may provide profile files through an explicit path. The core library performs local resource loading only. Remote URLs are out of scope unless separately approved.

## 12. Error Taxonomy

| Code | Stage | Fatal | Condition |
|---|---|---:|---|
| `INPUT_NULL_OR_EMPTY` | input | Yes | Raw message is null/empty. |
| `INPUT_TOO_LARGE` | input | Yes | Input exceeds configured maximum. |
| `MESSAGE_TYPE_REQUIRED` | input | Yes | Message type omitted. |
| `MESSAGE_TYPE_UNSUPPORTED` | resolution | Yes | No registry entry exists. |
| `CONFIG_ARGUMENT_CONFLICT` | resolution | No | Both path and profile supplied; path wins. |
| `REGISTRY_LOAD_FAILED` | configuration | Yes | Registry cannot be loaded. |
| `REGISTRY_INVALID` | configuration | Yes | Registry fails structural rules. |
| `PROFILE_NOT_FOUND` | resolution | Yes | Named/default profile not found. |
| `PROFILE_FORMAT_MISMATCH` | resolution | Yes | Profile target format differs from API. |
| `PROFILE_MESSAGE_TYPE_MISMATCH` | resolution | Yes | Profile message type differs from request. |
| `PROFILE_VERSION_INCOMPATIBLE` | configuration | Yes | Version constraints fail. |
| `PROFILE_INVALID` | configuration | Yes | YAML profile fails schema or semantic validation. |
| `CONFIG_PATH_NOT_ALLOWED` | security | Yes | Path escapes approved roots or violates policy. |
| `TYPEB_PARSE_FAILED` | parsing | Yes | Source syntax is malformed. |
| `TYPEB_UNKNOWN_SEGMENT` | parsing | Policy | Segment is valid but unmapped. |
| `TYPEB_DUPLICATE_SEGMENT` | parsing | Policy | Duplicate violates cardinality. |
| `MAP_REQUIRED_FIELD_MISSING` | mapping | Yes | Required source field missing. |
| `MAP_COMPOSITE_DECOMPOSITION_FAILED` | mapping | Policy | Composite field cannot be split. |
| `MAP_TYPE_COERCION_FAILED` | mapping | Policy | Value cannot be coerced. |
| `MAP_TARGET_PATH_INVALID` | mapping | Yes | Target path is invalid. |
| `MAP_TARGET_COLLISION` | mapping | Yes | Incompatible writes target the same node. |
| `XML_BUILD_FAILED` | build | Yes | XML tree/serialization fails. |
| `JSON_BUILD_FAILED` | build | Yes | JSON tree/serialization fails. |
| `SCHEMA_RESOURCE_NOT_FOUND` | validation | Yes | Referenced schema absent. |
| `SCHEMA_VALIDATION_FAILED` | validation | Yes | Built payload violates schema. |
| `INTERNAL_ERROR` | runtime | Yes | Unexpected library failure. |

Expected domain errors must not require consumers to parse language-specific exception messages.

## 13. Nonfunctional Requirements

### Performance

- Typical single-message conversion: less than 10 ms after warm-up and resource loading.
- No profile or schema file I/O on the warm conversion path.
- Benchmarks must report payload class, message type, SDK/runtime version, hardware, warm-up, sample size, and percentile distribution.
- The word “typical” must be converted to an approved percentile before release. Recommended target: p95 under 10 ms for standard fixtures.

### Concurrency

- Registry and cached profiles support concurrent reads.
- Conversion state is request-local.
- Builders and validators must not leak mutable state between conversions.
- Parallel processing of the same profile must yield deterministic output.

### Security

- Use safe YAML loading with object construction and executable tags disabled.
- Limit YAML aliases, nesting, file size, and collection size.
- Prevent path traversal and unintended absolute-path access.
- XML parsing/validation must disable external entities, DTD retrieval, and unapproved network/schema imports.
- Do not log raw baggage messages or converted payloads by default.
- Sanitize errors to avoid leaking filesystem paths or message contents.
- Dependency scanning, source scanning, and package integrity checks are required in CI.

### Observability

Provide optional callbacks or adapters for:

- conversion count by message type/target/profile;
- success/failure count by stable error code;
- duration histogram;
- cache hit/miss/load failure;
- schema validation failure count;
- warning count by warning code.

The core library must not require a specific telemetry vendor.

### Versioning

- SDK packages use semantic versioning.
- Registry/profile schema uses semantic versioning.
- Profiles declare mapping version and compatible RP/schema versions.
- Breaking API or behavior changes require a major SDK version.
- Conformance fixtures are versioned with the shared design contract.

## 14. Features, User Stories, and Acceptance Criteria

### Feature F1: Cross-platform conversion APIs

**Objective:** Provide equivalent XML and JSON conversion entry points in all three SDKs.

#### Story F1-S1

As an application developer, I want to convert a raw Type-B message to XML so that my system can consume BIX XML.

**Acceptance criteria**

- Given a valid Type-B message, supported message type, valid XML profile, and bundled XSD, when conversion is invoked, then the result is successful, contains XML, identifies the profile and schema, and reports `schemaValid=true`.
- Given schema-invalid built XML, when validation runs, then conversion fails with `SCHEMA_VALIDATION_FAILED` and no usable payload.
- Given a JSON profile on the XML API, when conversion is invoked, then it fails with `PROFILE_FORMAT_MISMATCH`.

#### Story F1-S2

As an application developer, I want to convert a raw Type-B message to JSON so that my system can consume BIX JSON.

**Acceptance criteria**

- Given a valid Type-B message and JSON profile, when conversion completes, then JSON primitive types match the mapping and output validates against the selected JSON Schema.
- Given a path/container collision, when the builder applies the mappings, then conversion fails with `MAP_TARGET_COLLISION`.

### Feature F2: Configurable profile resolution

#### Story F2-S1

As an integration engineer, I want named profiles so that multiple airline variants can coexist.

**Acceptance criteria**

- Given two profiles for the same message type, when one profile name is supplied, then only that profile is used.
- Given an unknown profile name, then the result contains `PROFILE_NOT_FOUND`.
- Given no profile name or path, then the explicit target-format default is used.
- Given no default, then conversion fails and does not select the first registry entry.

#### Story F2-S2

As an integration engineer, I want an explicit configuration path so that I can test or deploy a local mapping outside the bundled registry.

**Acceptance criteria**

- Given a permitted valid path, when conversion is called, then that profile is used.
- Given both a profile name and path, then the path is used and `CONFIG_ARGUMENT_CONFLICT` is returned as a warning.
- Given path traversal or a disallowed root, then conversion fails with `CONFIG_PATH_NOT_ALLOWED`.

### Feature F3: Parsing and mapping

#### Story F3-S1

As a developer, I want ordered Type-B parsing so that repeated and composite fields can be mapped deterministically.

**Acceptance criteria**

- Given a valid fixture, then every source segment occurrence has a code, raw text, value, occurrence, and position.
- Given malformed Type-B syntax, then parsing fails with `TYPEB_PARSE_FAILED` and a source position when available.
- Given an unknown valid segment in warning mode, then conversion continues and returns `TYPEB_UNKNOWN_SEGMENT`.

#### Story F3-S2

As an integration engineer, I want declarative subfield decomposition and coercion so that composite Type-B fields map to structured targets.

**Acceptance criteria**

- Given a fully populated composite field, then configured parts map to the correct target properties.
- Given a missing required composite part, then conversion fails with `MAP_COMPOSITE_DECOMPOSITION_FAILED` or `MAP_REQUIRED_FIELD_MISSING` according to the profile rule.
- Given a coercion overflow or invalid date, then no truncated or normalized value is emitted silently.

### Feature F4: Schema-backed output

#### Story F4-S1

As a consumer, I want schema validation before success so that I never receive an invalid successful payload.

**Acceptance criteria**

- Given a conformant payload, then `schemaValid=true`.
- Given a nonconformant payload, then `success=false`, `schemaValid=false`, and validation findings identify paths where available.
- Given a missing schema resource, then conversion fails with `SCHEMA_RESOURCE_NOT_FOUND`.

### Feature F5: Configuration caching and concurrency

#### Story F5-S1

As a high-volume consumer, I want cached immutable profiles so that conversions avoid repeated YAML parsing and remain thread-safe.

**Acceptance criteria**

- Given a warmed profile, repeated conversions perform no profile file reads.
- Given concurrent calls using the same profile, all calls produce equivalent results and no shared-state corruption occurs.
- Given a failed profile load, a previously valid cached profile remains usable.

### Feature F6: Structured diagnostics

#### Story F6-S1

As a consumer, I want stable warning and error codes so that I can automate handling consistently across SDKs.

**Acceptance criteria**

- Given the same failing fixture, all SDKs return the same stable issue code, severity, stage, and relevant source/target metadata.
- Given a successful conversion with warnings, then `success=true`, `errors=[]`, and `warnings` is populated.
- Given a fatal domain error, then `success=false` and payload is absent.

### Feature F7: Native packaging and parity

#### Story F7-S1

As a package consumer, I want native artifacts with identical bundled resources so that behavior is consistent in my runtime.

**Acceptance criteria**

- Maven, NuGet, and PyPI packages contain equivalent schemas, defaults, registry, and fixture manifest.
- All SDKs pass the same conformance fixture suite.
- Public API and result-field differences are documented only where required by language conventions and do not change semantics.


### Feature F8: Three-language deliverable set

**Objective:** Produce complete Java, C#/.NET, and Python SDKs with equivalent behavior and native packaging.

#### Story F8-S1

As a Java consumer, I want a Maven-compatible SDK so that I can embed the converter in a JVM application.

**Acceptance criteria**

- Given a clean Java consumer project, when the produced artifact is added through its documented Maven coordinates, then both conversion APIs compile and run without local source-tree resources.
- Given the shared conformance suite, when it is run against Java, then all required fixtures produce the expected semantic payloads and issue codes.
- Given package inspection, then required schemas, default profiles, registry resources, API documentation, and license notices are present.

#### Story F8-S2

As a C# consumer, I want a NuGet SDK so that I can embed the converter in a .NET application.

**Acceptance criteria**

- Given a clean .NET consumer project, when the produced NuGet package is installed, then both conversion APIs compile and run with nullable-reference analysis enabled.
- Given the shared conformance suite, when it is run against C#/.NET, then all required fixtures produce the expected semantic payloads and issue codes.
- Given package inspection, then required schemas, default profiles, registry resources, XML documentation, and license notices are present.

#### Story F8-S3

As a Python consumer, I want a PyPI-compatible package so that I can embed the converter in a Python application.

**Acceptance criteria**

- Given a clean virtual environment, when the wheel is installed, then both typed conversion APIs import and run without access to the source repository.
- Given the shared conformance suite, when it is run against Python, then all required fixtures produce the expected semantic payloads and issue codes.
- Given package inspection, then required package data, type information, API documentation, examples, and license notices are present.

#### Story F8-S4

As a product owner, I want release parity across all three variants so that consumers receive the same functional behavior regardless of language.

**Acceptance criteria**

- Given the same input, profile, and schema version, when all three variants convert it, then canonical XML or semantic JSON output is equivalent.
- Given the same invalid fixture, when all three variants process it, then stable issue code, severity, stage, source metadata, and target path are equivalent.
- Given a release candidate, when parity checks fail in any variant, then none of the three production packages is considered release-ready.

## 15. Implementation Guidance

### Recommended core pipeline

```text
Validate arguments
  -> Resolve registry/profile
  -> Load and validate immutable profile from cache
  -> Parse Type-B to ordered intermediate representation
  -> Apply mapping rules to a target-neutral node model
  -> Build XML or JSON
  -> Validate against selected bundled schema
  -> Return structured result, warnings, and metrics
```

### Shared design contract repository

Maintain language-neutral artifacts in one source of truth:

- JSON Schema for result and issue objects.
- YAML profile JSON Schema.
- Registry JSON Schema.
- Error code catalog.
- Conformance fixture manifest.
- Expected semantic outputs and expected issues.
- Version compatibility matrix.

Generate language DTOs when practical, but do not generate mapping behavior independently in each SDK without shared conformance tests.

### Internal interfaces

```text
TypeBParser.parse(rawMessage, messageType) -> ParsedMessage
ProfileResolver.resolve(messageType, targetFormat, profileName?, configPath?) -> MappingProfile
MappingEngine.map(parsedMessage, profile) -> MappedDocument + issues
XmlBuilder.build(mappedDocument, profile) -> string
JsonBuilder.build(mappedDocument, profile) -> JSON value
SchemaValidator.validate(payload, schemaRef) -> ValidationReport
```

### Configuration validation phases

1. YAML syntax validation.
2. Profile-schema validation.
3. Semantic validation: unique codes/rules, valid target path syntax, supported types, valid cardinality.
4. Compatibility validation: message type, target format, mapping version, RP version, schema reference.
5. Security validation: allowed path and resource limits.

## 16. Testing Guidance

### Test pyramid

#### Unit tests

- Tokenization of every supported delimiter and segment form.
- Repeated segments and source positions.
- Composite decomposition with all missing-part combinations.
- Type coercion success, boundaries, overflow, malformed values, date/timezone cases.
- XML path creation and attribute handling.
- JSON object/array creation and collision detection.
- Registry/profile validation and precedence.
- Error code construction and payload suppression.

#### Contract tests

- Validate registry and profiles against bundled schemas.
- Validate result and issue objects against shared JSON Schemas.
- Confirm each package contains the same resource hashes or approved equivalent resources.
- Confirm public API signatures and nullability/optional parameter semantics.

#### Golden fixture tests

For every message type and target format, provide:

- minimal valid message;
- full valid message;
- repeated-field message;
- optional-field omissions;
- unknown segment;
- missing required segment;
- malformed segment;
- invalid composite part;
- coercion boundary and failure;
- schema-invalid mapping result;
- airline-specific profile variant.

Compare XML canonically, not by raw whitespace. Compare JSON semantically, not by property order.

#### Cross-SDK conformance tests

Execute the same fixture manifest against Java, C#/.NET, and Python. Compare:

- success;
- message type and target format;
- profile and schema identifiers;
- canonical payload;
- warning/error codes, severity, stage, and paths;
- mapped and source segment counts.

Exclude duration and stack/cause text from equality.

#### Property and fuzz testing

- Random segment order where the standard permits it.
- Duplicate, unknown, truncated, oversized, and deeply nested inputs.
- YAML alias bombs, large collections, malicious tags, path traversal, and invalid Unicode.
- XML entity and external schema retrieval attempts.
- Random concurrency schedules over shared cached profiles.

#### Performance tests

- Cold profile load benchmark.
- Warm single-message benchmark by message type and target.
- Cache-hit benchmark.
- Parallel conversion benchmark at approved thread counts.
- Memory retention test across many profiles and messages.
- p50, p95, p99 latency and throughput.

#### Packaging tests

Install artifacts into clean sample projects for each package manager and verify bundled schema/profile discovery without source-tree paths.

### Definition of done for a message type/profile

A message type/profile is done only when:

1. Profile and schema references validate.
2. Positive and negative fixtures exist for XML and/or JSON as applicable.
3. All three SDKs pass the shared fixture manifest.
4. Output passes authoritative schema validation.
5. Error/warning parity is demonstrated.
6. Warm performance and concurrency targets pass.
7. Package-resource tests pass.
8. Open questions affecting that profile are resolved.

## 17. Traceability Summary

| Source requirement | Specification coverage |
|---|---|
| Two Type-B conversion APIs | FR-001, F1 |
| Bundled XSD and JSON Schema | FR-008, Section 11, F4 |
| YAML mapping configuration | FR-004, FR-010, F3 |
| Named profiles and defaults | FR-002, FR-009, F2 |
| Registry by message type | FR-009 |
| Schema validation before return | FR-008, BR-004, F4 |
| Structured cross-language errors | FR-012, FR-013, Section 12, F6 |
| Java/C#/.NET/Python parity | Section 13, F7 |
| Extensibility without code changes | Goals, BR-009 |
| Typical conversion below 10 ms | Section 13, performance tests |
| Cached parsed profiles | FR-011, F5 |
| Concurrent read safety | FR-011, Section 13, F5 |
| Semantic versioning | Section 13 |
| Native package distribution | Section 11, F7 |
| Three implementation variants | FR-001A, Section 11 required deliverables, F8 |

## 18. Source Notes

- Primary source: `Requirement Specification- IATA Baggage Message Conversion Library.docx`.
- Related enterprise material was located for RP1745, RP1755/BIX, a 1745-to-XML mapping workbook, SDK governance, sample messages, and BIX best-practice work. Those materials should be treated as validation inputs, not silently merged into normative behavior, until authoritative schemas and sample fixtures are supplied and reviewed.
- The BIX best-practice work explicitly calls for worked examples derived from RP1745/RP1745A, XML common-library serialization guidance, JSON introduction, and published working samples. These are aligned with the conformance-fixture approach in this specification.

## 19. Required Inputs Before Coding Can Be Considered Complete

1. Authoritative XSD files and version identifiers.
2. Authoritative JSON Schema files and version identifiers.
3. Type-B, XML, and JSON paired samples for each in-scope message type.
4. RP1745 parsing grammar details required by the samples.
5. Mapping rules for required/optional fields, cardinality, composites, defaults, and strictness.
6. Approved XML namespace and JSON path conventions.
7. Approved security limits and external configuration root policy.
8. Schema redistribution approval.
9. Approved performance percentile and benchmark environment.
10. Decision on cache reload/invalidation behavior.

## 20. Release Artifact Checklist

### Java

- Maven project and reproducible build.
- Library JAR, sources JAR, and API documentation artifact.
- Packaged schemas, registry, and default YAML profiles.
- Automated tests and shared conformance runner adapter.
- Runnable XML and JSON examples.

### C#/.NET

- .NET solution/project and reproducible build.
- NuGet package with symbols and XML documentation.
- Embedded or packaged schemas, registry, and default YAML profiles.
- Automated tests and shared conformance runner adapter.
- Runnable XML and JSON examples.

### Python

- Python project and reproducible build.
- Wheel and source distribution with package data and type information.
- Packaged schemas, registry, and default YAML profiles.
- Automated tests and shared conformance runner adapter.
- Runnable XML and JSON examples.

### Release gate

A release is complete only when all three variants build from clean environments, pass their native test suites, pass the same shared conformance fixture manifest, contain the required resources and documentation, and satisfy the approved security, concurrency, packaging, and performance criteria.

