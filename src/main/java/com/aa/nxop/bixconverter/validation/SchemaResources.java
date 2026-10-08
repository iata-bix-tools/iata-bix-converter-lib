package com.aa.nxop.bixconverter.validation;

import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import java.io.IOException;
import java.io.InputStream;

/** Classpath-only access to bundled schemas; the working directory is never consulted. */
public final class SchemaResources {

  static final String ROOT = "schemas/";

  private SchemaResources() {}

  public static String directoryOf(String schemaRef) {
    return schemaRef.substring(0, schemaRef.lastIndexOf('/') + 1);
  }

  public static byte[] read(String resourcePath) {
    if (!resourcePath.startsWith(ROOT) || resourcePath.contains("..")) {
      throw notFound();
    }
    try (InputStream in =
        SchemaResources.class.getClassLoader().getResourceAsStream(resourcePath)) {
      if (in == null) {
        throw notFound();
      }
      return in.readAllBytes();
    } catch (IOException e) {
      throw notFound();
    }
  }

  public static boolean exists(String resourcePath) {
    return resourcePath.startsWith(ROOT)
        && !resourcePath.contains("..")
        && SchemaResources.class.getClassLoader().getResource(resourcePath) != null;
  }

  static ConversionException notFound() {
    return new ConversionException(
        Issue.error(IssueCode.SCHEMA_RESOURCE_NOT_FOUND, "Referenced schema resource was not found"));
  }
}
