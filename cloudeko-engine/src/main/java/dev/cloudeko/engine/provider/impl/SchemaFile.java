package dev.cloudeko.engine.provider.impl;

import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * The schema file of a section, {@code <section>.schema.json} next to this class: an object with {@code keys} and
 * {@code attributes}, two JSON Schemas, and {@code sensitive}, the names of the sensitive attributes.
 */
public final class SchemaFile {

  private final String section;

  public SchemaFile(String section) {
    this.section = section;
  }

  /**
   * @throws IllegalArgumentException when the engine has no schema file for the section
   */
  public TypeSchema read() {
    JsonObject file;
    try (InputStream input = SchemaFile.class.getResourceAsStream(section + ".schema.json")) {
      if (input == null) {
        throw new IllegalArgumentException("The engine has no schema of the section " + section + ".");
      }
      file = new JsonObject(new String(input.readAllBytes(), StandardCharsets.UTF_8));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    Set<String> sensitive = new HashSet<>();
    file.getJsonArray("sensitive").forEach(name -> sensitive.add((String) name));
    return new TypeSchema(section, file.getJsonObject("keys"), file.getJsonObject("attributes"), sensitive);
  }
}
