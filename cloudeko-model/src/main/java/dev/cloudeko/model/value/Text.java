package dev.cloudeko.model.value;

import dev.cloudeko.model.Location;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Text made of values, each converted to text, such as an artifact folder followed by {@code /bin/java}. A text that
 * is one value, other than a literal, keeps the type of that value. Its format has {@code %s} for each value and
 * {@code %%} for a {@code %}. Any other {@code %}, or a wrong count of {@code %s}, throws
 * {@link IllegalArgumentException}. {@code cloudeko.yaml} writes it with {@code ${...}} in place of each value that is
 * not a literal:
 *
 * <pre>{@code
 * java.getDir().concat("/bin/java")          // ${artifacts.java.dir}/bin/java
 * new Text("-Xmx%s", memory)                 // -Xmx${var.memory}
 * }</pre>
 */
public final class Text implements Value<String> {

  private static final Pattern PLACEHOLDER = Pattern.compile("%(.?)", Pattern.DOTALL);

  private final List<Value<?>> parts;
  private final Location location;

  public Text(String format, Value<?>... values) {
    List<Value<?>> read = new ArrayList<>();
    StringBuilder literal = new StringBuilder();
    Matcher matcher = PLACEHOLDER.matcher(format);
    int start = 0;
    int used = 0;
    while (matcher.find()) {
      literal.append(format, start, matcher.start());
      start = matcher.end();
      String placeholder = matcher.group(1);
      if (placeholder.equals("%")) {
        literal.append('%');
      } else if (placeholder.equals("s")) {
        addLiteral(read, literal);
        read.add(used < values.length ? values[used] : null);
        used++;
      } else {
        throw new IllegalArgumentException("The format " + format + " has a % at " + matcher.start()
            + " that is not %% or %s.");
      }
    }
    if (used != values.length) {
      throw new IllegalArgumentException("The format " + format + " has " + used + " %s for " + values.length
          + " values.");
    }
    addLiteral(read, literal.append(format.substring(start)));
    this.parts = List.copyOf(read);
    this.location = null;
  }

  public Text(List<Value<?>> parts, Location location) {
    List<Value<?>> flat = new ArrayList<>();
    parts.forEach(part -> flat.addAll(part instanceof Text text ? text.getParts() : List.of(part)));
    this.parts = List.copyOf(flat);
    this.location = location;
  }

  /**
   * @return the values, in order
   */
  public List<Value<?>> getParts() {
    return parts;
  }

  private void addLiteral(List<Value<?>> read, StringBuilder literal) {
    if (!literal.isEmpty()) {
      read.add(new Literal<>(literal.toString()));
      literal.setLength(0);
    }
  }

  @Override
  public Location getLocation() {
    return location;
  }

  /**
   * Returns the text as {@code cloudeko.yaml} writes it.
   */
  @Override
  public String toString() {
    StringBuilder text = new StringBuilder();
    parts.forEach(part -> text.append(part instanceof Literal<?> literal ? String.valueOf(literal.getValue())
        : "${" + part + "}"));
    return text.toString();
  }
}
