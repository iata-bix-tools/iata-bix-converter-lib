package com.aa.nxop.bixconverter.mapping;

import com.aa.nxop.bixconverter.config.Cardinality;
import com.aa.nxop.bixconverter.config.ConstantRule;
import com.aa.nxop.bixconverter.config.FieldRule;
import com.aa.nxop.bixconverter.config.MappingProfile;
import com.aa.nxop.bixconverter.config.Policy;
import com.aa.nxop.bixconverter.config.SegmentRule;
import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.aa.nxop.bixconverter.parser.ParsedMessage;
import com.aa.nxop.bixconverter.parser.Segment;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Applies a declarative profile to a parsed Type-B message; holds no state between calls. */
public final class MappingEngine {

  private final Clock clock;

  public MappingEngine(Clock clock) {
    this.clock = clock;
  }

  public MappedDocument map(ParsedMessage message, MappingProfile profile) {
    Run run = new Run(profile, new ValueCoercer(clock));
    run.applyConstants();
    for (Segment segment : message.segments()) {
      run.applySegment(segment);
    }
    run.checkRequiredSegments(message);
    if (!run.errors.isEmpty()) {
      List<Issue> all = new ArrayList<>(run.errors);
      all.addAll(run.warnings);
      throw new ConversionException(all);
    }
    return new MappedDocument(run.root, run.warnings, run.mappedFields);
  }

  private static final class Run {

    private final MappingProfile profile;
    private final ValueCoercer coercer;
    private final Node root = Node.object();
    private final NodeWriter writer = new NodeWriter(root);
    private final List<Issue> errors = new ArrayList<>();
    private final List<Issue> warnings = new ArrayList<>();
    private final Set<String> seenCodes = new HashSet<>();
    private int mappedFields;

    Run(MappingProfile profile, ValueCoercer coercer) {
      this.profile = profile;
      this.coercer = coercer;
    }

    void applyConstants() {
      for (ConstantRule c : profile.constants()) {
        try {
          writer.beginOccurrence();
          writer.write(c.path(), coercer.coerce(c.value(), c.type(), null));
          mappedFields++;
        } catch (FieldException e) {
          errors.add(Issue.error(e.code(), e.getMessage()).at(null, c.path().text()));
        } catch (ConversionException e) {
          errors.addAll(e.issues());
        }
      }
    }

    void applySegment(Segment segment) {
      SegmentRule rule = profile.segments().get(segment.code());
      Issue.SourceRef source =
          new Issue.SourceRef(segment.code(), segment.occurrence(), segment.sourceIndex());
      if (rule == null && segment.code().startsWith("@")) {
        return;
      }
      if (rule == null) {
        report(
            profile.strictness().unknownSegment(),
            Issue.error(IssueCode.TYPEB_UNKNOWN_SEGMENT, "Segment has no mapping rule")
                .at(source, null));
        return;
      }
      boolean first = seenCodes.add(segment.code());
      if (!first && rule.cardinality() == Cardinality.ONE) {
        report(
            profile.strictness().duplicateSegment(),
            Issue.error(IssueCode.TYPEB_DUPLICATE_SEGMENT, "Segment repeated but cardinality is one")
                .at(source, null));
        return;
      }
      writer.beginOccurrence();
      for (FieldRule field : rule.fields()) {
        applyField(segment, source, field);
      }
    }

    private void applyField(Segment segment, Issue.SourceRef source, FieldRule field) {
      String path = field.path().text();
      if (field.when() != null && !conditionHolds(segment, field)) {
        return;
      }
      String raw = rawValue(segment, field);
      try {
        if (raw == null || raw.isEmpty()) {
          handleAbsent(raw, source, field);
          return;
        }
        Object value =
            coercer.coerce(coercer.transform(raw, field.transforms()), field.type(), field.format());
        writer.write(field.path(), value);
        mappedFields++;
      } catch (FieldException e) {
        Issue issue = Issue.error(e.code(), e.getMessage()).at(source, path);
        if (field.required()) {
          errors.add(issue);
        } else {
          report(profile.strictness().optionalCoercionFailure(), issue);
        }
      } catch (ConversionException e) {
        e.issues().forEach(i -> errors.add(i.at(source, path)));
      }
    }

    private void handleAbsent(String raw, Issue.SourceRef source, FieldRule field) {
      if (field.defaultValue() != null) {
        writer.write(
            field.path(), coercer.coerce(field.defaultValue(), field.type(), field.format()));
        mappedFields++;
      } else if (raw != null && field.allowEmpty()) {
        writer.write(field.path(), raw);
        mappedFields++;
      } else if (field.required()) {
        errors.add(
            Issue.error(
                    IssueCode.MAP_REQUIRED_FIELD_MISSING, "Required Type-B field is missing or empty")
                .at(source, field.path().text()));
      }
    }

    private static boolean conditionHolds(Segment segment, FieldRule field) {
      int part = field.when().part();
      return part < segment.parts().size()
          && field.when().pattern().matcher(segment.parts().get(part)).matches();
    }

    private static String rawValue(Segment segment, FieldRule field) {
      List<String> parts = segment.parts();
      List<String> selected = new ArrayList<>();
      for (int index : field.parts()) {
        if (index >= parts.size() || parts.get(index).isEmpty()) {
          return index >= parts.size() ? null : "";
        }
        selected.add(parts.get(index));
      }
      return String.join(" ", selected);
    }

    void checkRequiredSegments(ParsedMessage message) {
      Set<String> present = new HashSet<>();
      message.segments().forEach(s -> present.add(s.code()));
      for (SegmentRule rule : profile.segments().values()) {
        if (rule.required() && !present.contains(rule.code())) {
          errors.add(
              Issue.error(
                      IssueCode.MAP_REQUIRED_FIELD_MISSING,
                      "Required Type-B segment " + rule.code() + " was not present")
                  .at(new Issue.SourceRef(rule.code(), null, null), null));
        }
      }
    }

    private void report(Policy policy, Issue issue) {
      switch (policy) {
        case ERROR -> errors.add(issue);
        case WARNING -> warnings.add(issue.asWarning());
        case IGNORE -> {
          // explicitly ignored by profile strictness
        }
      }
    }
  }
}
