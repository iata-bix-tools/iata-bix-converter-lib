package com.aa.nxop.bixconverter.validation;

import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import org.w3c.dom.ls.LSInput;
import org.w3c.dom.ls.LSResourceResolver;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

public final class XmlSchemaValidator {

  private static final String DSIG_NAMESPACE = "http://www.w3.org/2000/09/xmldsig#";

  private final int maxFindings;
  private final Map<String, Schema> schemas = new ConcurrentHashMap<>();

  public XmlSchemaValidator(int maxFindings) {
    this.maxFindings = maxFindings;
  }

  /** Returns validation findings; empty when the document conforms. */
  public List<Issue> validate(String xml, String schemaRef) {
    Schema schema = schemas.get(schemaRef);
    if (schema == null) {
      schema = schemas.computeIfAbsent(schemaRef, XmlSchemaValidator::compile);
    }
    List<Issue> findings = new ArrayList<>();
    try {
      Validator validator = schema.newValidator();
      validator.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      validator.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
      validator.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
      validator.setErrorHandler(new Collector(findings, maxFindings));
      validator.validate(new StreamSource(new StringReader(xml)));
    } catch (StopValidation e) {
      // finding limit reached
    } catch (SAXException | IOException e) {
      if (findings.isEmpty()) {
        findings.add(finding("XML document could not be validated", null, null));
      }
    }
    return findings;
  }

  private static Schema compile(String schemaRef) {
    try {
      SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
      factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
      factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
      String directory = SchemaResources.directoryOf(schemaRef);
      factory.setResourceResolver(new ClasspathResolver(directory));
      byte[] main = sanitize(SchemaResources.read(schemaRef));
      return factory.newSchema(new StreamSource(new ByteArrayInputStream(main), schemaRef));
    } catch (SAXException e) {
      throw new ConversionException(
          Issue.error(IssueCode.SCHEMA_RESOURCE_NOT_FOUND, "Bundled XML schema could not be compiled"));
    }
  }

  /** Drops the DOCTYPE of the W3C xmldsig schema so no external DTD is ever requested. */
  static byte[] sanitize(byte[] content) {
    String text = new String(content, StandardCharsets.UTF_8);
    if (!text.contains("<!DOCTYPE")) {
      return content;
    }
    text = text.replaceAll("(?s)<!DOCTYPE.*?\\]>", "").replace("&dsig;", DSIG_NAMESPACE);
    return text.getBytes(StandardCharsets.UTF_8);
  }

  private static Issue finding(String message, Integer line, Integer column) {
    Map<String, String> details = new java.util.LinkedHashMap<>();
    if (line != null) {
      details.put("line", String.valueOf(line));
      details.put("column", String.valueOf(column));
    }
    return new Issue(
        IssueCode.SCHEMA_VALIDATION_FAILED,
        com.aa.nxop.bixconverter.model.Severity.ERROR,
        IssueCode.SCHEMA_VALIDATION_FAILED.stage(),
        message,
        null,
        null,
        details);
  }

  private static final class StopValidation extends SAXException {
    private static final long serialVersionUID = 1L;
  }

  private static final class Collector implements ErrorHandler {
    private final List<Issue> findings;
    private final int max;

    Collector(List<Issue> findings, int max) {
      this.findings = findings;
      this.max = max;
    }

    @Override
    public void warning(SAXParseException e) {
      // schema warnings do not affect validity
    }

    @Override
    public void error(SAXParseException e) throws SAXException {
      record(e);
      if (findings.size() >= max) {
        throw new StopValidation();
      }
    }

    @Override
    public void fatalError(SAXParseException e) throws SAXException {
      record(e);
      throw e;
    }

    private void record(SAXParseException e) {
      findings.add(finding(e.getMessage(), e.getLineNumber(), e.getColumnNumber()));
    }
  }

  private static final class ClasspathResolver implements LSResourceResolver {
    private final String directory;

    ClasspathResolver(String directory) {
      this.directory = directory;
    }

    @Override
    public LSInput resolveResource(
        String type, String namespaceURI, String publicId, String systemId, String baseURI) {
      if (systemId == null) {
        return null;
      }
      String fileName = systemId.substring(systemId.lastIndexOf('/') + 1);
      byte[] content = sanitize(SchemaResources.read(directory + fileName));
      return new BytesInput(content, systemId);
    }
  }

  private static final class BytesInput implements LSInput {
    private final byte[] content;
    private final String systemId;

    BytesInput(byte[] content, String systemId) {
      this.content = content;
      this.systemId = systemId;
    }

    @Override
    public InputStream getByteStream() {
      return new ByteArrayInputStream(content);
    }

    @Override
    public String getSystemId() {
      return systemId;
    }

    @Override
    public java.io.Reader getCharacterStream() {
      return null;
    }

    @Override
    public void setCharacterStream(java.io.Reader characterStream) {}

    @Override
    public void setByteStream(InputStream byteStream) {}

    @Override
    public String getStringData() {
      return null;
    }

    @Override
    public void setStringData(String stringData) {}

    @Override
    public void setSystemId(String systemId) {}

    @Override
    public String getPublicId() {
      return null;
    }

    @Override
    public void setPublicId(String publicId) {}

    @Override
    public String getBaseURI() {
      return null;
    }

    @Override
    public void setBaseURI(String baseURI) {}

    @Override
    public String getEncoding() {
      return null;
    }

    @Override
    public void setEncoding(String encoding) {}

    @Override
    public boolean getCertifiedText() {
      return false;
    }

    @Override
    public void setCertifiedText(boolean certifiedText) {}
  }
}
