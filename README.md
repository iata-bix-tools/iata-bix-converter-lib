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

## Build and test

Requires JDK 21+ and Maven 3.9+.

```bash
mvn compile          # compile
mvn test             # run unit tests (JaCoCo report in target/site/jacoco)
mvn package          # build target/iata-bix-converter-lib-0.1.0-SNAPSHOT.jar
```

## Command line tool

`org.iata.baggage.cli.BixConverterCli` calls `BixConverter` from the terminal for manual testing.
A sample message is in `samples/bsm.txt`.

```bash
# BSM -> XML from a file
mvn -q exec:java -Dexec.args="--type BSM --format xml --input samples/bsm.txt"

# BPM -> JSON from stdin, payload written to a file
sed 's/BSM/BPM/' samples/bsm.txt | \
  mvn -q exec:java -Dexec.args="-t BPM -f json -o out.json"

# explicit mapping profile restricted to a directory
mvn -q exec:java -Dexec.args="-t BSM -f xml -i samples/bsm.txt -c my/profile.yaml --allow-config-root my"
```

Options: `-t/--type`, `-f/--format xml|json`, `-i/--input` (default stdin), `-p/--profile`,
`-c/--config`, `--allow-config-root` (repeatable), `-o/--output`, `-h/--help`.
The payload goes to stdout (or `--output`); warnings, errors and a summary go to stderr.
Exit codes: `0` success, `1` conversion failed, `2` usage or I/O error.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## Known gaps
- Default profiles cover departure flows (`.F/.N/.S/.L/.P/...`); `.I`, `.O`, `.U`, `.Q`, `.R`, `.W`
  yield `TYPEB_UNKNOWN_SEGMENT` warnings, and ULD messages are unsupported.
- No BSM JSON profile (the `bag-segment-instruction` JSON schema is not in the repo).
- BCM, BMM, BTM, BUM, BNS, BRQ registry entries have no profiles yet.
