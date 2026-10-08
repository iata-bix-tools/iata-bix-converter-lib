package com.aa.nxop.bixconverter.config;

import com.aa.nxop.bixconverter.ConverterOptions;
import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import com.aa.nxop.bixconverter.model.TargetFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Resolves and caches immutable mapping profiles; failed loads are never cached. */
public final class ProfileRepository {

  private final ConverterOptions options;
  private final ProfileLoader loader = new ProfileLoader();
  private final ConcurrentMap<ProfileKey, MappingProfile> cache = new ConcurrentHashMap<>();
  private volatile Registry registry;

  public ProfileRepository(ConverterOptions options) {
    this.options = options;
  }

  public boolean supports(String messageType) {
    return registry().entries().containsKey(messageType);
  }

  public MappingProfile resolve(
      String messageType,
      TargetFormat format,
      String profileName,
      String configPath,
      List<Issue> warnings) {
    boolean hasPath = configPath != null && !configPath.isBlank();
    boolean hasName = profileName != null && !profileName.isBlank();
    MappingProfile profile;
    if (hasPath) {
      if (hasName) {
        warnings.add(
            Issue.warning(
                IssueCode.CONFIG_ARGUMENT_CONFLICT,
                "Both profile name and configuration path supplied; configuration path used"));
      }
      profile = loadFromPath(messageType, configPath);
    } else {
      profile = loadFromRegistry(messageType, format, hasName ? profileName : null);
    }
    if (!profile.messageType().equals(messageType)) {
      throw new ConversionException(
          Issue.error(
              IssueCode.PROFILE_MESSAGE_TYPE_MISMATCH,
              "Profile message type differs from the requested message type"));
    }
    if (profile.targetFormat() != format) {
      throw formatMismatch();
    }
    return profile;
  }

  private MappingProfile loadFromRegistry(String messageType, TargetFormat format, String name) {
    Registry.Entry entry = registry().entries().get(messageType);
    Registry.RegistryProfile selected;
    if (name != null) {
      selected = entry.find(name).orElseThrow(ProfileRepository::notFound);
      if (selected.targetFormat() != format) {
        throw formatMismatch();
      }
    } else {
      String defaultName = entry.defaults().get(format);
      if (defaultName == null) {
        throw notFound();
      }
      selected = entry.find(defaultName).orElseThrow(ProfileRepository::notFound);
    }
    ProfileKey key = new ProfileKey("registry", messageType, selected.name());
    MappingProfile cached = cache.get(key);
    if (cached != null) {
      return cached;
    }
    return cache.computeIfAbsent(key, k -> loader.load(readResource(selected.path())));
  }

  private MappingProfile loadFromPath(String messageType, String configPath) {
    Path real = authorize(configPath);
    ProfileKey key = new ProfileKey("path", messageType, real.toString());
    MappingProfile cached = cache.get(key);
    if (cached != null) {
      return cached;
    }
    byte[] content;
    try {
      if (Files.size(real) > ConfigReader.MAX_YAML_BYTES) {
        throw new ConversionException(
            Issue.error(IssueCode.PROFILE_INVALID, "Profile file exceeds the size limit"));
      }
      content = Files.readAllBytes(real);
    } catch (IOException e) {
      throw notFound();
    }
    MappingProfile loaded = loader.load(content);
    MappingProfile existing = cache.putIfAbsent(key, loaded);
    return existing != null ? existing : loaded;
  }

  private Path authorize(String configPath) {
    Path path;
    try {
      path = Paths.get(configPath);
    } catch (InvalidPathException e) {
      throw notAllowed();
    }
    for (Path element : path) {
      if ("..".equals(element.toString())) {
        throw notAllowed();
      }
    }
    Path real;
    try {
      real = path.toRealPath();
    } catch (IOException e) {
      throw notFound();
    }
    if (!Files.isRegularFile(real)) {
      throw notFound();
    }
    if (!options.allowedConfigRoots().isEmpty() && !insideAllowedRoot(real)) {
      throw notAllowed();
    }
    return real;
  }

  private boolean insideAllowedRoot(Path real) {
    for (Path root : options.allowedConfigRoots()) {
      try {
        if (real.startsWith(root.toRealPath())) {
          return true;
        }
      } catch (IOException e) {
        // an unreadable root cannot authorize anything
      }
    }
    return false;
  }

  private Registry registry() {
    Registry current = registry;
    if (current == null) {
      synchronized (this) {
        current = registry;
        if (current == null) {
          current = new RegistryLoader().loadBundled();
          registry = current;
        }
      }
    }
    return current;
  }

  private byte[] readResource(String path) {
    try (InputStream in = getClass().getClassLoader().getResourceAsStream(path)) {
      if (in == null) {
        throw notFound();
      }
      return in.readNBytes(ConfigReader.MAX_YAML_BYTES + 1);
    } catch (IOException e) {
      throw notFound();
    }
  }

  private static ConversionException notFound() {
    return new ConversionException(
        Issue.error(IssueCode.PROFILE_NOT_FOUND, "Requested mapping profile was not found"));
  }

  private static ConversionException formatMismatch() {
    return new ConversionException(
        Issue.error(
            IssueCode.PROFILE_FORMAT_MISMATCH,
            "Profile target format differs from the requested conversion target"));
  }

  private static ConversionException notAllowed() {
    return new ConversionException(
        Issue.error(
            IssueCode.CONFIG_PATH_NOT_ALLOWED, "Configuration path is not permitted by policy"));
  }
}
