package dev.cloudeko.engine.config.impl;

import dev.cloudeko.engine.config.internal.Reference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads one expression up to the brace that closes it. On its way it puts a CEL variable in place of each reference,
 * as a name of the config may hold a {@code -} and {@code var} is a reserved word of CEL.
 */
final class ReferenceScanner {

  private final String text;
  private final int start;
  private final Set<String> sections;
  private final StringBuilder source = new StringBuilder();
  private final Map<Reference, String> variablesByReference = new LinkedHashMap<>();

  ReferenceScanner(String text, int start, Set<String> sections) {
    this.text = text;
    this.start = start;
    this.sections = sections;
  }

  /**
   * Returns the index of the brace that closes the expression, or -1 when nothing closes it. Braces and quotes in it
   * are skipped.
   */
  int scan() {
    int depth = 0;
    int index = start;
    while (index < text.length()) {
      char character = text.charAt(index);
      if (character == '\'' || character == '"') {
        int end = skipQuoted(index, character);
        source.append(text, index, end);
        index = end;
      } else if (Character.isLetter(character) || character == '_') {
        index = readName(index);
      } else if (character == '}' && depth == 0) {
        return index;
      } else {
        depth += character == '{' ? 1 : character == '}' ? -1 : 0;
        source.append(character);
        index++;
      }
    }
    return -1;
  }

  /**
   * Returns the expression with a CEL variable in place of each reference.
   */
  String getSource() {
    return source.toString();
  }

  Map<Reference, String> getVariablesByReference() {
    return variablesByReference;
  }

  private int skipQuoted(int index, char quote) {
    String delimiter = text.startsWith(String.valueOf(quote).repeat(3), index) ? String.valueOf(quote).repeat(3)
        : String.valueOf(quote);
    int position = index + delimiter.length();
    while (position < text.length() && !text.startsWith(delimiter, position)) {
      position += text.charAt(position) == '\\' ? 2 : 1;
    }
    return Math.min(position + delimiter.length(), text.length());
  }

  private int readName(int index) {
    int end = index;
    while (end < text.length() && (Character.isLetterOrDigit(text.charAt(end)) || text.charAt(end) == '_')) {
      end++;
    }
    String root = text.substring(index, end);
    int count = switch (root) {
      case "var", "target", "self" -> 1;
      default -> sections.contains(root) ? 2 : 0;
    };
    List<String> names = new ArrayList<>();
    int position = end;
    boolean isRoot = index == start || text.charAt(index - 1) != '.';
    while (isRoot && names.size() < count && position + 1 < text.length() && text.charAt(position) == '.'
        && Character.isLetter(text.charAt(position + 1))) {
      int nameEnd = position + 1;
      while (nameEnd < text.length() && (Character.isLetterOrDigit(text.charAt(nameEnd)) || text.charAt(
          nameEnd) == '_' || text.charAt(nameEnd) == '-')) {
        nameEnd++;
      }
      names.add(text.substring(position + 1, nameEnd));
      position = nameEnd;
    }
    if (count == 0 || names.size() < count) {
      source.append(root);
      return end;
    }
    Reference reference = switch (root) {
      case "var" -> new Reference.VariableReference(names.getFirst());
      case "target" -> new Reference.TargetReference(names.getFirst());
      case "self" -> new Reference.SelfReference(names.getFirst());
      default -> new Reference.ResourceReference(root + "." + names.getFirst(), names.getLast());
    };
    source.append(variablesByReference.computeIfAbsent(reference, _ -> "_" + variablesByReference.size()));
    return position;
  }
}
