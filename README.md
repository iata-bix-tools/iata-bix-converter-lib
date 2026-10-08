# IATA Baggage Message Conversion Library (Java)

Converts RP1745 Type-B baggage messages (BSM, BPM) to schema-valid RP1755/BIX XML or JSON.
Output is validated against the bundled XSD / JSON schemas before success is returned.

```java
BixConverter converter = new BixConverter();
XmlConversionResult r =
    converter.convertTypeBToXml(rawTypeB, "BSM", Optional.empty(), Optional.empty());
if (r.success()) { String xml = r.payload(); }
```

- `convertTypeBToXml` / `convertTypeBToJson(raw, messageType, profileName, configPath)`.
- Mapping is declarative: YAML profiles in `src/main/resources/config/` listed by `registry.yaml`.
  `configPath` overrides `profileName`; explicit paths reject `..` and honour
  `ConverterOptions.allowedConfigRoots`.
- Failures return structured `Issue`s (no message content is echoed or logged).

Build and test with Java 21 (`maven.compiler.release` in `pom.xml`): `mvn test`.

## Known gaps
- Default profiles cover departure flows (`.F/.N/.S/.L/.P/...`); `.I`, `.O`, `.U`, `.Q`, `.R`, `.W`
  yield `TYPEB_UNKNOWN_SEGMENT` warnings, and ULD messages are unsupported.
- No BSM JSON profile (the `bag-segment-instruction` JSON schema is not in the repo).
- BCM, BMM, BTM, BUM, BNS, BRQ registry entries have no profiles yet.
