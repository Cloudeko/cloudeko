package dev.cloudeko.cli.output;

import java.util.ArrayList;
import java.util.List;
import org.aesh.command.invocation.CommandInvocation;

public final class TablePrinter {

  private final CommandInvocation invocation;
  private final int columns;
  private final List<List<String>> lines = new ArrayList<>();

  public TablePrinter(CommandInvocation invocation, List<String> header) {
    this.invocation = invocation;
    this.columns = header.size();
    lines.add(header);
  }

  public void addRow(List<String> row) {
    if (row.size() != columns) {
      throw new IllegalArgumentException("A row has " + row.size() + " cells, and the table has " + columns + " columns.");
    }
    lines.add(row.stream().map(cell -> cell == null ? "-" : cell).toList());
  }

  public void print() {
    int[] widths = new int[columns];
    for (List<String> line : lines) {
      for (int column = 0; column < columns; column++) {
        widths[column] = Math.max(widths[column], line.get(column).length());
      }
    }
    for (List<String> line : lines) {
      StringBuilder text = new StringBuilder();
      for (int column = 0; column < columns; column++) {
        text.append(line.get(column)).append(" ".repeat(widths[column] - line.get(column).length() + 2));
      }
      invocation.println(text.toString().stripTrailing());
    }
  }
}
