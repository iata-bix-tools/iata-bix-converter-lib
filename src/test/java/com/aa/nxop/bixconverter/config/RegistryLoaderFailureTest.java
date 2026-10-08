package com.aa.nxop.bixconverter.config;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Loads RegistryLoader in an isolated class loader so a custom registry.yaml shadows the bundled one. */
class RegistryLoaderFailureTest {

  static final String HEAD = "schemaVersion: \"1.0.0\"\nregistry:\n  BSM:\n";

  /** Child-first for library classes so they see the shadowing resource directory. */
  static final class IsolatedLoader extends URLClassLoader {
    IsolatedLoader(URL[] urls, ClassLoader parent) {
      super(urls, parent);
    }

    @Override
    public java.io.InputStream getResourceAsStream(String name) {
      URL url = findResource(name);
      try {
        return url == null ? null : url.openStream();
      } catch (java.io.IOException e) {
        return null;
      }
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
      if (!name.startsWith("com.aa.nxop.bixconverter")) {
        return super.loadClass(name, resolve);
      }
      synchronized (getClassLoadingLock(name)) {
        Class<?> c = findLoadedClass(name);
        if (c == null) {
          c = findClass(name);
        }
        return c;
      }
    }
  }

  String load(Path dir, String registryYaml) throws Exception {
    Path cfg = Files.createDirectories(dir.resolve("config"));
    Files.writeString(cfg.resolve("registry.yaml"), registryYaml);
    URL classes = Path.of("target/classes").toAbsolutePath().toUri().toURL();
    try (var loader =
        new IsolatedLoader(new URL[] {dir.toUri().toURL(), classes}, getClass().getClassLoader())) {
      Object instance =
          loader
              .loadClass("com.aa.nxop.bixconverter.config.RegistryLoader")
              .getDeclaredConstructor()
              .newInstance();
      instance.getClass().getMethod("loadBundled").invoke(instance);
      return "OK";
    } catch (InvocationTargetException e) {
      return e.getCause().getMessage();
    }
  }

  @Test
  void acceptsValidRegistry(@TempDir Path dir) throws Exception {
    assertEquals(
        "OK",
        load(
            dir,
            HEAD
                + "    defaultProfiles: {xml: A}\n    profiles:\n"
                + "      - {name: A, targetFormat: xml, path: config/a.yaml}\n"));
  }

  @Test
  void rejectsUnparseableYaml(@TempDir Path dir) throws Exception {
    assertEquals("REGISTRY_LOAD_FAILED", load(dir, "a: ["));
  }

  @Test
  void rejectsSchemaViolation(@TempDir Path dir) throws Exception {
    assertEquals("REGISTRY_INVALID", load(dir, "schemaVersion: x\n"));
  }

  @Test
  void rejectsDuplicateNames(@TempDir Path dir) throws Exception {
    assertEquals(
        "REGISTRY_INVALID",
        load(
            dir,
            HEAD
                + "    profiles:\n"
                + "      - {name: A, targetFormat: xml, path: config/a.yaml}\n"
                + "      - {name: A, targetFormat: json, path: config/b.yaml}\n"));
  }

  @Test
  void rejectsPathsOutsideConfigRoot(@TempDir Path dir) throws Exception {
    for (String path : new String[] {"other/a.yaml", "config/../x.yaml", "config/dir/"}) {
      assertEquals(
          "REGISTRY_INVALID",
          load(dir, HEAD + "    profiles:\n      - {name: A, targetFormat: xml, path: " + path + "}\n"),
          path);
    }
  }

  @Test
  void rejectsUndeclaredOrWrongFormatDefault(@TempDir Path dir) throws Exception {
    assertEquals(
        "REGISTRY_INVALID", load(dir, HEAD + "    defaultProfiles: {xml: Z}\n    profiles: []\n"));
    assertEquals(
        "REGISTRY_INVALID",
        load(
            dir,
            HEAD
                + "    defaultProfiles: {json: A}\n    profiles:\n"
                + "      - {name: A, targetFormat: xml, path: config/a.yaml}\n"));
  }
}
