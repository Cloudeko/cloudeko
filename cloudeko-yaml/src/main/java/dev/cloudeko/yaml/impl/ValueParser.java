package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Reference;
import dev.cloudeko.model.value.Select;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.model.value.ValueType;
import java.util.List;
import java.util.function.BiFunction;

final class ValueParser {

  private final TextParser texts;
  private final Resource self;

  ValueParser(TextParser texts, Resource self) {
    this.texts = texts;
    this.self = self;
  }

  Value<String> text(Node node, String name) {
    return switch (node) {
      case Node.Selection selection -> select(selection, name, this::text);
      case Node.Scalar scalar when scalar.text().contains("${") -> typed(scalar, name, ValueType.TEXT);
      case Node.Scalar scalar when scalar.value() instanceof String text -> new Literal<>(text, scalar.location());
      default -> throw new ProjectException(node.location(), name + " must be text.");
    };
  }

  Value<String> writtenText(Node node, String name) {
    return switch (node) {
      case Node.Selection selection -> select(selection, name, this::writtenText);
      case Node.Scalar scalar when scalar.text().contains("${") -> typed(scalar, name, ValueType.TEXT);
      case Node.Scalar scalar -> new Literal<>(scalar.text(), scalar.location());
      default -> throw new ProjectException(node.location(), name + " must be text.");
    };
  }

  Value<Integer> integer(Node node, String name) {
    return switch (node) {
      case Node.Selection selection -> select(selection, name, this::integer);
      case Node.Scalar scalar when scalar.text().contains("${") -> typed(scalar, name, ValueType.INTEGER);
      case Node.Scalar scalar when scalar.value() instanceof Integer number -> new Literal<>(number, scalar
          .location());
      default -> throw new ProjectException(node.location(), name + " must be an integer.");
    };
  }

  Value<List<String>> textList(Node node, String name) {
    return switch (node) {
      case Node.Selection selection -> select(selection, name, this::textList);
      case Node.Scalar scalar when scalar.text().contains("${") -> typed(scalar, name, ValueType.TEXT_LIST);
      case Node.Sequence sequence -> {
        ValueList<String> list = new ValueList<>(sequence.location());
        sequence.items().forEach(item -> list.add(text(item, name + "[" + list.getItems().size() + "]")));
        yield list;
      }
      default -> throw new ProjectException(node.location(), name + " must be a list of text.");
    };
  }

  private <T> Select<T> select(Node.Selection selection, String name, BiFunction<Node, String, Value<T>> parser) {
    Select<T> select = new Select<>(selection.location());
    selection.options().forEach(option -> select.when(option.when().toSelector(), parser.apply(option.value(), name)));
    Value<T> fallback = selection.fallback() == null ? null : parser.apply(selection.fallback(), name);
    return select.setDefault(fallback);
  }

  @SuppressWarnings("unchecked")
  private <T> Value<T> typed(Node.Scalar scalar, String name, ValueType type) {
    Text text = texts.parse(scalar.text(), scalar.location(), self);
    Value<?> single = text.getParts().size() == 1 ? text.getParts().getFirst() : text;
    if (single instanceof Reference<?> reference && reference.getType() != type) {
      throw new ProjectException(scalar.location(), name + " must be " + type.getDescription() + ", and ${"
          + reference + "} is " + reference.getType().getDescription() + ".");
    }
    if (single instanceof Text && type != ValueType.TEXT) {
      throw new ProjectException(scalar.location(), name + " must be " + type.getDescription() + ", and "
          + scalar.text() + " is text.");
    }
    return (Value<T>) (single instanceof Reference<?> && type == ValueType.TEXT ? text : single);
  }
}
