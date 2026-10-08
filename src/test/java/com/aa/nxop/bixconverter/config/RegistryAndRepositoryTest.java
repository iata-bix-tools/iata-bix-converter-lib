package com.aa.nxop.bixconverter.config;

import static org.junit.jupiter.api.Assertions.*;

import com.aa.nxop.bixconverter.ConverterOptions;
import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.aa.nxop.bixconverter.model.TargetFormat;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RegistryAndRepositoryTest {

  final ProfileRepository repo = new ProfileRepository(ConverterOptions.defaults());
  final List<Issue> warnings = new ArrayList<>();

  @Test
  void bundledRegistryDeclaresAllSupportedTypes() {
    var reg = new RegistryLoader().loadBundled();
    assertEquals(
        java.util.Set.of("BSM", "BPM", "BCM", "BMM", "BTM", "BUM", "BNS", "BRQ"), reg.entries().keySet());
    var bpm = reg.entries().get("BPM");
    assertEquals("BPM_default_json", bpm.defaults().get(TargetFormat.JSON));
    assertTrue(bpm.find("BPM_default_xml").isPresent());
    assertTrue(bpm.find("none").isEmpty());
    assertNull(reg.entries().get("BSM").defaults().get(TargetFormat.JSON));
  }

  @Test
  void supportsOnlyRegisteredTypes() {
    assertTrue(repo.supports("BSM"));
    assertFalse(repo.supports("XXX"));
  }

  @Test
  void defaultProfilesAreCachedInstances() {
    var a = repo.resolve("BPM", TargetFormat.JSON, null, null, warnings);
    var b = repo.resolve("BPM", TargetFormat.JSON, "  ", "", warnings);
    assertSame(a, b);
    assertTrue(warnings.isEmpty());
  }

  @Test
  void namedProfileMustMatchFormat() {
    assertEquals("BPM_default_xml", repo.resolve("BPM", TargetFormat.XML, "BPM_default_xml", null, warnings).name());
    var e = assertThrows(ConversionException.class, () -> repo.resolve("BPM", TargetFormat.JSON, "BPM_default_xml", null, warnings));
    assertEquals(IssueCode.PROFILE_FORMAT_MISMATCH, e.issues().get(0).code());
  }

  @Test
  void missingNamedOrDefaultProfileIsNotFound() {
    var e1 = assertThrows(ConversionException.class, () -> repo.resolve("BPM", TargetFormat.JSON, "zzz", null, warnings));
    assertEquals(IssueCode.PROFILE_NOT_FOUND, e1.issues().get(0).code());
    var e2 = assertThrows(ConversionException.class, () -> repo.resolve("BSM", TargetFormat.JSON, null, null, warnings));
    assertEquals(IssueCode.PROFILE_NOT_FOUND, e2.issues().get(0).code());
  }

  @Test
  void pathProfilesAreCachedAndFailedLoadDoesNotPoison(@TempDir Path dir) throws Exception {
    Path good = dir.resolve("good.yaml");
    Files.copy(Path.of("src/main/resources/config/bpm_default_json.yaml"), good);
    var first = repo.resolve("BPM", TargetFormat.JSON, null, good.toString(), warnings);
    Path bad = dir.resolve("bad.yaml");
    Files.writeString(bad, "x: [");
    assertThrows(ConversionException.class, () -> repo.resolve("BPM", TargetFormat.JSON, null, bad.toString(), warnings));
    assertSame(first, repo.resolve("BPM", TargetFormat.JSON, null, good.toString(), warnings));
  }

  @Test
  void oversizedProfileFileIsRejected(@TempDir Path dir) throws Exception {
    Path big = dir.resolve("big.yaml");
    Files.write(big, new byte[ConfigReader.MAX_YAML_BYTES + 1]);
    var e = assertThrows(ConversionException.class, () -> repo.resolve("BPM", TargetFormat.JSON, null, big.toString(), warnings));
    assertEquals(IssueCode.PROFILE_INVALID, e.issues().get(0).code());
  }

  @Test
  void directoryAndMissingPathsAreNotFound(@TempDir Path dir) {
    for (Path p : new Path[] {dir, dir.resolve("nope.yaml")}) {
      var e = assertThrows(ConversionException.class, () -> repo.resolve("BPM", TargetFormat.JSON, null, p.toString(), warnings));
      assertEquals(IssueCode.PROFILE_NOT_FOUND, e.issues().get(0).code());
    }
  }

  @Test
  void invalidPathCharactersAreNotAllowed() {
    var e = assertThrows(ConversionException.class, () -> repo.resolve("BPM", TargetFormat.JSON, null, "a\u0000b", warnings));
    assertEquals(IssueCode.CONFIG_PATH_NOT_ALLOWED, e.issues().get(0).code());
  }

  @Test
  void unreadableAllowedRootAuthorizesNothing(@TempDir Path dir) throws Exception {
    Path file = dir.resolve("p.yaml");
    Files.copy(Path.of("src/main/resources/config/bpm_default_json.yaml"), file);
    var strict = new ProfileRepository(ConverterOptions.defaults().withAllowedConfigRoots(List.of(dir.resolve("missing-root"))));
    var e = assertThrows(ConversionException.class, () -> strict.resolve("BPM", TargetFormat.JSON, null, file.toString(), warnings));
    assertEquals(IssueCode.CONFIG_PATH_NOT_ALLOWED, e.issues().get(0).code());
  }

  @Test
  void configReaderValidatesAgainstBundledSchema() throws Exception {
    var doc = ConfigReader.readYaml("schemaVersion: \"1.0.0\"\nregistry: {}\n".getBytes());
    assertNotNull(doc);
    assertFalse(ConfigReader.validate(doc, "config/schemas/profile.schema.json").isEmpty());
    assertThrows(Exception.class, () -> ConfigReader.readYaml(new byte[ConfigReader.MAX_YAML_BYTES + 1]));
    assertThrows(IllegalStateException.class, () -> ConfigReader.validate(doc, "config/schemas/missing.json"));
  }
}
