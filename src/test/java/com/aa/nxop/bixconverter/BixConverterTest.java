package com.aa.nxop.bixconverter;

import static org.junit.jupiter.api.Assertions.*;

import com.aa.nxop.bixconverter.model.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BixConverterTest {

  static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-08T12:00:00Z"), ZoneOffset.UTC);
  static final String BSM =
      "BSM\n.V/1LDFW\n.F/AA1234/08OCT/LAX/Y\n.N/0001234567001\n.P/SMITH/JOHN\n"
          + ".L/ABC123\n.E/XYZ\n.S/Y/12A/C/5//N//A\nENDBSM";
  static final String BPM = BSM.replace("BSM", "BPM");

  final BixConverter converter = new BixConverter(ConverterOptions.defaults().withClock(CLOCK));

  static Optional<String> none() {
    return Optional.empty();
  }

  static Optional<Path> noPath() {
    return Optional.empty();
  }

  static IssueCode firstError(ConversionResult r) {
    return r.errors().get(0).code();
  }

  @Test
  void convertsBsmToSchemaValidXml() {
    var r = converter.convertTypeBToXml(BSM, " bsm ", none(), noPath());

    assertTrue(r.success());
    assertTrue(r.schemaValid());
    assertEquals("BSM", r.messageType());
    assertEquals(TargetFormat.XML, r.targetFormat());
    assertEquals("BSM_default_xml", r.profile());
    assertEquals("1.0.0", r.profileVersion());
    assertTrue(r.errors().isEmpty());
    assertTrue(r.payload().contains("<ns:IATA_Baggage_BagRQ"));
    assertTrue(r.payload().contains("<SerialNumberID>234567</SerialNumberID>"));
    assertTrue(r.payload().contains("<AuthorityToLoadInd>true</AuthorityToLoadInd>"));
    assertEquals(7, r.metrics().segmentCount());
    assertTrue(r.metrics().mappedFieldCount() > 10);
  }

  @Test
  void convertsBpmToSchemaValidJsonWithTypedPrimitives() {
    var r = converter.convertTypeBToJson(BPM, "BPM", none(), noPath());

    assertTrue(r.success(), () -> r.errors().toString());
    JsonNode tree = r.payloadTree();
    JsonNode security = tree.at("/data/recapInstructions/segmentSecurityControls");
    assertTrue(security.at("/authorityToLoadInd").isBoolean());
    assertTrue(security.at("/paxStatus/checkInSeqNumber").isIntegralNumber());
    assertEquals("2026-10-08T00:00:00", tree.at("/data/carryingSegment/aircraftScheduledDepDateTime").asText());
    assertEquals("JOHN", tree.at("/data/bag/owner/givenName/0").asText());
    assertEquals("XYZ", tree.at("/data/exception/0/exceptionCode").asText());
  }

  @Test
  void convertsBpmToXmlAndNamedJsonProfile() {
    var xml = converter.convertTypeBToXml(BPM, "BPM", Optional.of("BPM_default_xml"), noPath());
    var json = converter.convertTypeBToJson(BPM, "BPM", Optional.of("BPM_default_json"), noPath());
    assertTrue(xml.success(), () -> xml.errors().toString());
    assertTrue(json.success());
    assertEquals("BPM_default_json", json.profile());
  }

  @Test
  void jsonResultIsNullTreeWhenFailed() {
    var r = converter.convertTypeBToJson(BPM, "ZZZ", none(), noPath());
    assertNull(r.payloadTree());
  }

  @Test
  void jsonOutputIsDeterministic() {
    var a = converter.convertTypeBToJson(BPM, "BPM", none(), noPath());
    var b = converter.convertTypeBToJson(BPM, "BPM", none(), noPath());
    assertEquals(a.payload(), b.payload());
  }

  @Test
  void unknownSegmentIsWarningNotError() {
    var r = converter.convertTypeBToJson(BPM.replace("ENDBPM", ".Z/FOO\nENDBPM"), "BPM", none(), noPath());

    assertTrue(r.success());
    assertEquals(1, r.warnings().size());
    assertEquals(IssueCode.TYPEB_UNKNOWN_SEGMENT, r.warnings().get(0).code());
    assertEquals(Severity.WARNING, r.warnings().get(0).severity());
    assertEquals(1, r.metrics().warningCount());
  }

  @Test
  void changeIndicatorIsMappedToXml() {
    var r = converter.convertTypeBToXml(BSM.replace("BSM\n", "BSM\nCHG\n"), "BSM", none(), noPath());
    assertTrue(r.success(), () -> r.errors().toString());
    assertTrue(r.payload().contains("<ChangeIndCode>CHG</ChangeIndCode>"));
  }

  @Test
  void missingRequiredSegmentFailsWithoutPayload() {
    var r = converter.convertTypeBToXml(BSM.replace(".N/0001234567001\n", ""), "BSM", none(), noPath());

    assertFalse(r.success());
    assertFalse(r.schemaValid());
    assertNull(r.payload());
    assertEquals(IssueCode.MAP_REQUIRED_FIELD_MISSING, firstError(r));
  }

  @Test
  void malformedMessageFailsParsing() {
    var r = converter.convertTypeBToXml("BSM\n.V/1LDFW\n", "BSM", none(), noPath());
    assertEquals(IssueCode.TYPEB_PARSE_FAILED, firstError(r));
    assertEquals(0, r.metrics().segmentCount());
  }

  @Test
  void rejectsInvalidInputs() {
    assertEquals(IssueCode.MESSAGE_TYPE_REQUIRED, firstError(converter.convertTypeBToXml(BSM, null, none(), noPath())));
    assertEquals(IssueCode.MESSAGE_TYPE_REQUIRED, firstError(converter.convertTypeBToXml(BSM, "  ", none(), noPath())));
    assertEquals(IssueCode.INPUT_NULL_OR_EMPTY, firstError(converter.convertTypeBToXml(null, "BSM", none(), noPath())));
    assertEquals(IssueCode.INPUT_NULL_OR_EMPTY, firstError(converter.convertTypeBToXml("  \n", "BSM", none(), noPath())));
    assertEquals(IssueCode.MESSAGE_TYPE_UNSUPPORTED, firstError(converter.convertTypeBToXml(BSM, "ZZZ", none(), noPath())));
  }

  @Test
  void rejectsOversizedInput() {
    var small = new BixConverter(new ConverterOptions(10, 5, CLOCK, List.of()));
    assertEquals(IssueCode.INPUT_TOO_LARGE, firstError(small.convertTypeBToXml(BSM, "BSM", none(), noPath())));
  }

  @Test
  void supportedTypeWithoutProfilesIsNotFound() {
    var r = converter.convertTypeBToXml(BSM.replace("BSM", "BCM"), "BCM", none(), noPath());
    assertEquals(IssueCode.PROFILE_NOT_FOUND, firstError(r));
  }

  @Test
  void missingDefaultForFormatIsNotFound() {
    var r = converter.convertTypeBToJson(BSM, "BSM", none(), noPath());
    assertEquals(IssueCode.PROFILE_NOT_FOUND, firstError(r));
  }

  @Test
  void unknownProfileNameIsNotFound() {
    var r = converter.convertTypeBToXml(BSM, "BSM", Optional.of("nope"), noPath());
    assertEquals(IssueCode.PROFILE_NOT_FOUND, firstError(r));
  }

  @Test
  void jsonProfileOnXmlApiIsFormatMismatch() {
    var r = converter.convertTypeBToXml(BPM, "BPM", Optional.of("BPM_default_json"), noPath());
    assertEquals(IssueCode.PROFILE_FORMAT_MISMATCH, firstError(r));
  }

  @Test
  void nullOptionalsAreTolerated() {
    var r = converter.convertTypeBToXml(BSM, "BSM", null, null);
    assertTrue(r.success());
  }

  @Test
  void explicitConfigPathWinsAndWarnsOnConflict() throws IOException {
    Path profile = Path.of("src/main/resources/config/bsm_default_xml.yaml").toAbsolutePath();
    var r = converter.convertTypeBToXml(BSM, "BSM", Optional.of("other"), Optional.of(profile));

    assertTrue(r.success(), () -> r.errors().toString());
    assertEquals(1, r.warnings().size());
    assertEquals(IssueCode.CONFIG_ARGUMENT_CONFLICT, r.warnings().get(0).code());
  }

  @Test
  void configPathWithParentTraversalIsRejected() {
    var r = converter.convertTypeBToXml(BSM, "BSM", none(), Optional.of(Path.of("src/../src/main/resources/config/bsm_default_xml.yaml")));
    assertEquals(IssueCode.CONFIG_PATH_NOT_ALLOWED, firstError(r));
  }

  @Test
  void configPathOutsideAllowedRootIsRejected(@TempDir Path root) {
    var restricted = new BixConverter(ConverterOptions.defaults().withAllowedConfigRoots(List.of(root)));
    Path profile = Path.of("src/main/resources/config/bsm_default_xml.yaml").toAbsolutePath();
    var r = restricted.convertTypeBToXml(BSM, "BSM", none(), Optional.of(profile));
    assertEquals(IssueCode.CONFIG_PATH_NOT_ALLOWED, firstError(r));
  }

  @Test
  void configPathInsideAllowedRootIsAccepted(@TempDir Path root) throws IOException {
    Path copy = root.resolve("p.yaml");
    Files.copy(Path.of("src/main/resources/config/bsm_default_xml.yaml"), copy);
    var restricted = new BixConverter(ConverterOptions.defaults().withAllowedConfigRoots(List.of(root)));
    var r = restricted.convertTypeBToXml(BSM, "BSM", none(), Optional.of(copy));
    assertTrue(r.success(), () -> r.errors().toString());
    assertTrue(restricted.convertTypeBToXml(BSM, "BSM", none(), Optional.of(copy)).success());
  }

  @Test
  void missingConfigPathIsNotFound(@TempDir Path root) {
    var r = converter.convertTypeBToXml(BSM, "BSM", none(), Optional.of(root.resolve("missing.yaml")));
    assertEquals(IssueCode.PROFILE_NOT_FOUND, firstError(r));
  }

  @Test
  void profileForDifferentMessageTypeIsRejected() {
    Path profile = Path.of("src/main/resources/config/bpm_default_xml.yaml").toAbsolutePath();
    var r = converter.convertTypeBToXml(BSM, "BSM", none(), Optional.of(profile));
    assertEquals(IssueCode.PROFILE_MESSAGE_TYPE_MISMATCH, firstError(r));
  }

  @Test
  void profileWithMissingSchemaResourceIsReported(@TempDir Path dir) throws IOException {
    String yaml = Files.readString(Path.of("src/main/resources/config/bsm_default_xml.yaml"))
        .replace("schemas/xml/IATA_Baggage_BagRQ.xsd", "schemas/xml/missing.xsd");
    Path p = dir.resolve("p.yaml");
    Files.writeString(p, yaml);
    var r = converter.convertTypeBToXml(BSM, "BSM", none(), Optional.of(p));
    assertEquals(IssueCode.SCHEMA_RESOURCE_NOT_FOUND, firstError(r));
  }

  @Test
  void invalidProfileFileIsReported(@TempDir Path dir) throws IOException {
    Path p = dir.resolve("bad.yaml");
    Files.writeString(p, "not: a profile");
    var r = converter.convertTypeBToXml(BSM, "BSM", none(), Optional.of(p));
    assertEquals(IssueCode.PROFILE_INVALID, firstError(r));
  }

  @Test
  void xmlProfileMappingToUnknownElementFailsPathCheck(@TempDir Path dir) throws IOException {
    String yaml = Files.readString(Path.of("src/main/resources/config/bsm_default_xml.yaml"))
        .replace("BagSegment/Bag/Owner/Surname", "BagSegment/Bag/Owner/NoSuchElement");
    Path p = dir.resolve("p.yaml");
    Files.writeString(p, yaml);
    var r = converter.convertTypeBToXml(BSM, "BSM", none(), Optional.of(p));
    assertEquals(IssueCode.MAP_TARGET_PATH_INVALID, firstError(r));
  }

  @Test
  void schemaInvalidXmlFailsValidation(@TempDir Path dir) throws IOException {
    String yaml = Files.readString(Path.of("src/main/resources/config/bsm_default_xml.yaml"))
        .replace("BagSegment/Bag/BagTag/IssuerCode", "BagSegment/Bag/BagTag/AirlineBagRefID");
    Path p = dir.resolve("p.yaml");
    Files.writeString(p, yaml);
    var r = converter.convertTypeBToXml(BSM, "BSM", none(), Optional.of(p));
    assertFalse(r.success());
    assertEquals(IssueCode.SCHEMA_VALIDATION_FAILED, firstError(r));
    assertNull(r.payload());
    assertFalse(r.schemaValid());
  }

  @Test
  void schemaInvalidJsonFailsValidation(@TempDir Path dir) throws IOException {
    String yaml = Files.readString(Path.of("src/main/resources/config/bpm_default_json.yaml"))
        .replace("data/bag/bagTag/usageCode", "data/bag/bagTag/bogusField");
    Path p = dir.resolve("p.yaml");
    Files.writeString(p, yaml);
    var r = converter.convertTypeBToJson(BPM, "BPM", none(), Optional.of(p));
    assertFalse(r.success());
    assertEquals(IssueCode.SCHEMA_VALIDATION_FAILED, firstError(r));
    assertNotNull(r.errors().get(0).target());
  }

  @Test
  void concurrentConversionsAreEquivalent() throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(8);
    try {
      List<Callable<String>> jobs = new ArrayList<>();
      for (int i = 0; i < 32; i++) {
        jobs.add(() -> converter.convertTypeBToJson(BPM, "BPM", none(), noPath()).payload());
      }
      String expected = converter.convertTypeBToJson(BPM, "BPM", none(), noPath()).payload();
      for (Future<String> f : pool.invokeAll(jobs)) {
        assertEquals(expected, f.get());
      }
    } finally {
      pool.shutdownNow();
    }
  }
}
