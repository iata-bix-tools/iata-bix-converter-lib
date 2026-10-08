package com.aa.nxop.bixconverter.config;

import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.aa.nxop.bixconverter.model.TargetFormat;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Parses and validates a YAML mapping profile into an immutable {@link MappingProfile}. */
public final class ProfileLoader {

  static final String SUPPORTED_MAJOR = "1";
  static final String SUPPORTED_RP_VERSION = "1745";
  private static final String PROFILE_SCHEMA = "config/schemas/profile.schema.json";

  public MappingProfile load(byte[] yaml) {
    JsonNode doc;
    try {
      doc = ConfigReader.readYaml(yaml);
    } catch (IOException | RuntimeException e) {
      throw new ConversionException(invalid("Profile YAML could not be parsed"));
    }
    List<String> findings = ConfigReader.validate(doc, PROFILE_SCHEMA);
    if (!findings.isEmpty()) {
      throw new ConversionException(
          withDetails(invalid("Profile does not conform to the profile schema"), findings));
    }
    checkCompatibility(doc);
    try {
      return build(doc);
    } catch (IllegalArgumentException e) {
      throw new ConversionException(
          invalid("Profile semantic validation failed: " + e.getMessage()));
    }
  }

  private static void checkCompatibility(JsonNode doc) {
    String major = doc.get("schemaVersion").asText().split("\\.")[0];
    boolean rpCompatible = false;
    for (JsonNode rp : doc.get("compatibleRpVersions")) {
      rpCompatible |= SUPPORTED_RP_VERSION.equals(rp.asText());
    }
    if (!SUPPORTED_MAJOR.equals(major) || !rpCompatible) {
      throw new ConversionException(
          Issue.error(
              IssueCode.PROFILE_VERSION_INCOMPATIBLE,
              "Profile schema or RP version is not supported by this library version"));
    }
  }

  private static MappingProfile build(JsonNode doc) {
    TargetFormat format = TargetFormat.valueOf(doc.get("targetFormat").asText().toUpperCase(Locale.ROOT));
    String pathKey = format.wireName() + "Path";
    XmlRoot root = null;
    if (format == TargetFormat.XML) {
      JsonNode xml = doc.get("xml");
      if (xml == null) {
        throw new IllegalArgumentException("xml section is required for xml profiles");
      }
      root =
          new XmlRoot(
              xml.get("rootName").asText(),
              xml.get("rootNamespace").asText(),
              xml.get("commonNamespace").asText());
    }
    List<ConstantRule> constants = new ArrayList<>();
    for (JsonNode c : doc.path("constants")) {
      constants.add(
          new ConstantRule(
              TargetPath.parse(requireText(c, pathKey)),
              c.get("value").asText(),
              dataType(c.path("dataType").asText("string"))));
    }
    Map<String, SegmentRule> segments = new LinkedHashMap<>();
    for (JsonNode s : doc.get("segments")) {
      SegmentRule rule = segmentRule(s, pathKey);
      if (segments.put(rule.code(), rule) != null) {
        throw new IllegalArgumentException("duplicate segment code " + rule.code());
      }
    }
    return new MappingProfile(
        doc.get("profile").asText(),
        doc.get("messageType").asText(),
        format,
        doc.get("schemaRef").asText(),
        doc.get("mappingVersion").asText(),
        root,
        strictness(doc.path("strictness")),
        constants,
        segments);
  }

  private static SegmentRule segmentRule(JsonNode s, String pathKey) {
    List<FieldRule> fields = new ArrayList<>();
    for (JsonNode f : s.get("fields")) {
      fields.add(fieldRule(f, pathKey));
    }
    Cardinality cardinality =
        "many".equals(s.path("cardinality").asText("one")) ? Cardinality.MANY : Cardinality.ONE;
    return new SegmentRule(
        s.get("code").asText(), cardinality, s.path("required").asBoolean(false), fields);
  }

  private static FieldRule fieldRule(JsonNode f, String pathKey) {
    List<Integer> parts = new ArrayList<>();
    if (f.has("part")) {
      parts.add(f.get("part").asInt());
    } else if (f.has("parts")) {
      f.get("parts").forEach(p -> parts.add(p.asInt()));
    } else {
      throw new IllegalArgumentException("field needs part or parts");
    }
    List<Transform> transforms = new ArrayList<>();
    for (JsonNode t : f.path("transforms")) {
      transforms.add(transform(t));
    }
    Condition when = null;
    if (f.has("when")) {
      when = new Condition(f.get("when").get("part").asInt(), compile(f.get("when").get("pattern").asText()));
    }
    return new FieldRule(
        parts,
        transforms,
        dataType(f.path("dataType").asText("string")),
        f.has("format") ? f.get("format").asText() : null,
        TargetPath.parse(requireText(f, pathKey)),
        f.path("required").asBoolean(false),
        f.path("allowEmpty").asBoolean(false),
        f.has("default") ? f.get("default").asText() : null,
        when);
  }

  private static Transform transform(JsonNode t) {
    if (t.isTextual()) {
      return switch (t.asText()) {
        case "trim" -> new Transform(Transform.Kind.TRIM, 0, 0, null, null, null);
        case "upper" -> new Transform(Transform.Kind.UPPER, 0, 0, null, null, null);
        default -> throw new IllegalArgumentException("unknown transform " + t.asText());
      };
    }
    if (t.size() != 1) {
      throw new IllegalArgumentException("transform object must have exactly one key");
    }
    String name = t.fieldNames().next();
    JsonNode arg = t.get(name);
    return switch (name) {
      case "substring" -> new Transform(
          Transform.Kind.SUBSTRING, arg.get(0).asInt(), arg.get(1).asInt(), null, null, null);
      case "padLeft" -> new Transform(
          Transform.Kind.PAD_LEFT,
          arg.path("length").asInt(),
          0,
          arg.path("char").asText("0"),
          null,
          null);
      case "replace" -> new Transform(
          Transform.Kind.REPLACE,
          0,
          0,
          arg.path("with").asText(""),
          compile(arg.path("pattern").asText()),
          null);
      case "extract" -> new Transform(
          Transform.Kind.EXTRACT,
          arg.path("group").asInt(1),
          0,
          null,
          compile(arg.path("pattern").asText()),
          null);
      case "map" -> new Transform(Transform.Kind.MAP, 0, 0, null, null, stringMap(arg));
      default -> throw new IllegalArgumentException("unknown transform " + name);
    };
  }

  private static Map<String, String> stringMap(JsonNode node) {
    Map<String, String> map = new LinkedHashMap<>();
    node.fields().forEachRemaining(e -> map.put(e.getKey(), e.getValue().asText()));
    return map;
  }

  private static Pattern compile(String regex) {
    try {
      return Pattern.compile(regex);
    } catch (PatternSyntaxException e) {
      throw new IllegalArgumentException("invalid regular expression");
    }
  }

  private static Strictness strictness(JsonNode node) {
    Strictness d = Strictness.defaults();
    return new Strictness(
        policy(node, "unknownSegment", d.unknownSegment()),
        policy(node, "duplicateSegment", d.duplicateSegment()),
        policy(node, "optionalCoercionFailure", d.optionalCoercionFailure()));
  }

  private static Policy policy(JsonNode node, String field, Policy fallback) {
    return node.has(field) ? Policy.valueOf(node.get(field).asText().toUpperCase(Locale.ROOT)) : fallback;
  }

  private static DataType dataType(String text) {
    return DataType.valueOf(text.toUpperCase(Locale.ROOT).replace('-', '_'));
  }

  private static String requireText(JsonNode node, String field) {
    if (!node.hasNonNull(field)) {
      throw new IllegalArgumentException("missing " + field);
    }
    return node.get(field).asText();
  }

  private static Issue invalid(String message) {
    return Issue.error(IssueCode.PROFILE_INVALID, message);
  }

  private static Issue withDetails(Issue issue, List<String> findings) {
    Map<String, String> details = new LinkedHashMap<>();
    int limit = Math.min(findings.size(), 20);
    for (int i = 0; i < limit; i++) {
      details.put("finding" + (i + 1), findings.get(i));
    }
    return new Issue(
        issue.code(), issue.severity(), issue.stage(), issue.message(), null, null, details);
  }
}
