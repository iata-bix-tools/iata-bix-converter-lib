package org.iata.baggage.cli;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.iata.baggage.BixConverter;
import org.iata.baggage.ConverterOptions;
import org.iata.baggage.model.ConversionResult;
import org.iata.baggage.model.Issue;

/** Command line front end for manually exercising {@link BixConverter}. */
public final class BixConverterCli {

  static final int EXIT_OK = 0;
  static final int EXIT_CONVERSION_FAILED = 1;
  static final int EXIT_USAGE = 2;

  private static final String USAGE =
      """
      Usage: bix-converter --type <BSM|BPM|...> --format <xml|json> [options]

      Options:
        -t, --type <type>          Message type (required)
        -f, --format <xml|json>    Target format (required)
        -i, --input <file>         Type-B message file; omit or use '-' to read stdin
        -p, --profile <name>       Registry profile name
        -c, --config <file>        Explicit YAML mapping profile (overrides --profile)
            --allow-config-root <dir>
                                   Restrict --config to this directory (repeatable)
        -o, --output <file>        Write payload to a file instead of stdout
        -h, --help                 Show this help

      Payload goes to stdout (or --output); warnings, errors and a summary go to stderr.
      Exit codes: 0 success, 1 conversion failed, 2 usage or I/O error.
      """;

  private BixConverterCli() {}

  public static void main(String[] args) {
    System.exit(run(args, System.in, System.out, System.err));
  }

  static int run(String[] args, InputStream in, PrintStream out, PrintStream err) {
    Arguments parsed;
    try {
      parsed = Arguments.parse(args);
    } catch (IllegalArgumentException e) {
      err.println("Error: " + e.getMessage());
      err.print(USAGE);
      return EXIT_USAGE;
    }
    if (parsed.help) {
      out.print(USAGE);
      return EXIT_OK;
    }
    try {
      String raw = readInput(parsed.input, in);
      ConverterOptions options =
          ConverterOptions.defaults().withAllowedConfigRoots(parsed.allowedRoots);
      ConversionResult result = convert(new BixConverter(options), raw, parsed);
      report(result, err);
      if (!result.success()) {
        return EXIT_CONVERSION_FAILED;
      }
      writePayload(result.payload(), parsed.output, out);
      return EXIT_OK;
    } catch (IOException e) {
      err.println("Error: I/O failure (" + e.getClass().getSimpleName() + ")");
      return EXIT_USAGE;
    }
  }

  private static ConversionResult convert(BixConverter converter, String raw, Arguments a) {
    Optional<String> profile = Optional.ofNullable(a.profile);
    Optional<Path> config = Optional.ofNullable(a.config);
    if ("xml".equals(a.format)) {
      return converter.convertTypeBToXml(raw, a.type, profile, config);
    }
    return converter.convertTypeBToJson(raw, a.type, profile, config);
  }

  private static String readInput(Path input, InputStream in) throws IOException {
    if (input == null) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
    return Files.readString(input, StandardCharsets.UTF_8);
  }

  private static void writePayload(String payload, Path output, PrintStream out)
      throws IOException {
    if (output == null) {
      out.println(payload);
    } else {
      Files.writeString(output, payload, StandardCharsets.UTF_8);
    }
  }

  private static void report(ConversionResult r, PrintStream err) {
    r.warnings().forEach(i -> err.println(describe(i)));
    r.errors().forEach(i -> err.println(describe(i)));
    err.printf(
        "%s %s -> %s: profile=%s, segments=%d, mapped=%d, warnings=%d, errors=%d, %.2f ms%n",
        r.success() ? "OK" : "FAILED",
        r.messageType(),
        r.targetFormat(),
        r.profile(),
        r.metrics().segmentCount(),
        r.metrics().mappedFieldCount(),
        r.warnings().size(),
        r.errors().size(),
        r.metrics().durationMs());
  }

  private static String describe(Issue i) {
    StringBuilder sb =
        new StringBuilder(i.severity().toString()).append(' ').append(i.code());
    if (i.source() != null && i.source().segmentCode() != null) {
      sb.append(" segment=").append(i.source().segmentCode());
    }
    if (i.target() != null && i.target().path() != null) {
      sb.append(" target=").append(i.target().path());
    }
    return sb.append(": ").append(i.message()).toString();
  }

  private static final class Arguments {
    String type;
    String format;
    Path input;
    Path output;
    Path config;
    String profile;
    boolean help;
    final List<Path> allowedRoots = new ArrayList<>();

    static Arguments parse(String[] args) {
      Arguments a = new Arguments();
      for (int i = 0; i < args.length; i++) {
        String flag = args[i];
        if ("-h".equals(flag) || "--help".equals(flag)) {
          a.help = true;
          return a;
        }
        String value = i + 1 < args.length ? args[i + 1] : null;
        if (!a.apply(flag, value)) {
          throw new IllegalArgumentException("Unknown option: " + flag);
        }
        i++;
      }
      if (a.type == null || a.format == null) {
        throw new IllegalArgumentException("--type and --format are required");
      }
      if (!"xml".equals(a.format) && !"json".equals(a.format)) {
        throw new IllegalArgumentException("--format must be 'xml' or 'json'");
      }
      return a;
    }

    private boolean apply(String flag, String value) {
      switch (flag) {
        case "-t", "--type" -> type = require(flag, value);
        case "-f", "--format" -> format = require(flag, value).toLowerCase(java.util.Locale.ROOT);
        case "-p", "--profile" -> profile = require(flag, value);
        case "-c", "--config" -> config = Path.of(require(flag, value));
        case "-o", "--output" -> output = Path.of(require(flag, value));
        case "--allow-config-root" -> allowedRoots.add(Path.of(require(flag, value)));
        case "-i", "--input" -> {
          String v = require(flag, value);
          input = "-".equals(v) ? null : Path.of(v);
        }
        default -> {
          return false;
        }
      }
      return true;
    }

    private static String require(String flag, String value) {
      if (value == null) {
        throw new IllegalArgumentException("Missing value for " + flag);
      }
      return value;
    }
  }
}
